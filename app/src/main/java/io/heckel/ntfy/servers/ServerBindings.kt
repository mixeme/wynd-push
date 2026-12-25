package io.heckel.ntfy.servers

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import io.heckel.ntfy.db.Repository

/**
 * Push server bound to one UnifiedPush instance.
 *
 * UnifiedPush registers one endpoint per app instance. Wynd uses one instance
 * per account + server (a hash of both). The connector separately allocates a
 * UUID, which is announced together with the app instance on REGISTER. The
 * binding affects only that app and instance; [ServerAddress] validates its address.
 *
 * A binding is written before the app's registration reaches the deliverer;
 * [io.heckel.ntfy.up.BroadcastReceiver] uses it when it creates the
 * subscription. The provider call is the contract: see [ServerListContract].
 */
class ServerBindings(
    private val store: Store,
    private val gson: Gson = Gson()
) {
    interface Store {
        fun getString(key: String): String?
        fun putString(key: String, value: String)
    }

    /**
     * Stored address plus whether it differs from the previous one.
     *
     * The bridge writes the login's server on every sync, so "changed" is
     * what tells the app that the login really moved. Only a real change
     * needs the subscription moved: a repeated write of the same address
     * must not undo a server the user picked for this app by hand.
     */
    data class BindResult(val address: String, val changed: Boolean)

    /** Stores the normalized address for [token]; null if either is invalid. */
    fun bind(token: String, address: String): String? = bindResult(token, address)?.address

    /** Same as [bind], and reports whether the address actually changed. */
    fun bindResult(token: String, address: String): BindResult? {
        if (!validToken(token)) return null
        val normalized = ServerAddress.normalize(address) ?: return null
        val current = read() ?: mutableMapOf()
        val previous = current[token]
        current[token] = normalized
        write(current)
        return BindResult(normalized, normalized != previous)
    }

    fun forToken(token: String): String? {
        if (!validToken(token)) return null
        return read()?.get(token)
    }

    fun remove(token: String) {
        val current = read() ?: mutableMapOf()
        if (current.remove(token) != null) write(current)
    }

    /** The app instance is stable; UnifiedPush allocates a different connector UUID. */
    data class InstanceBinding(val declared: String?, val token: String?, val effective: String?)
    data class InstanceBindResult(val changed: Boolean, val mapped: Boolean)

    fun bindInstance(appId: String, instance: String, address: String): InstanceBindResult? = synchronized(instanceLock) {
        if (!isWyndInstance(appId, instance)) return@synchronized null
        val records = readInstances() ?: return@synchronized null
        val old = records[instanceKey(appId, instance)]
        if (address.isBlank()) return@synchronized InstanceBindResult(false, old?.token != null)
        val normalized = ServerAddress.normalize(address) ?: return@synchronized null
        val changed = old?.declared != normalized
        records[instanceKey(appId, instance)] = InstanceBinding(
            normalized, old?.token, if (changed) normalized else old?.effective
        )
        writeInstances(records)
        // Migration of a current registration establishes the mapping without replacing its endpoint.
        InstanceBindResult(changed && old?.token != null, old?.token != null)
    }

    /** Map the REGISTER message to the actual connector UUID. Preserve an existing endpoint on migration. */
    fun attachInstance(appId: String, message: String?, token: String, currentAddress: String?): String? = synchronized(instanceLock) {
        val instance = message?.takeIf { it.startsWith("Wynd:") }?.removePrefix("Wynd:") ?: return@synchronized null
        if (!isWyndInstance(appId, instance) || !validToken(token)) return@synchronized null
        val records = readInstances() ?: return@synchronized null
        val key = instanceKey(appId, instance)
        val old = records[key]
        val effective = if (old?.token == null && currentAddress != null) currentAddress
            else old?.effective ?: old?.declared
        records[key] = InstanceBinding(old?.declared, token, effective)
        writeInstances(records)
        effective
    }

    fun connectorToken(appId: String?, instance: String?): String? = synchronized(instanceLock) {
        if (appId == null || instance == null || !isWyndInstance(appId, instance)) return@synchronized null
        readInstances()?.get(instanceKey(appId, instance))?.token
    }

    /** A manual move becomes the effective address until the Wynd server advertises a different one. */
    fun rememberAddress(appId: String, token: String, address: String) = synchronized(instanceLock) {
        val records = readInstances() ?: return@synchronized
        val key = records.entries.find { it.key.startsWith("$appId:") && it.value.token == token }?.key ?: return@synchronized
        val binding = records.getValue(key)
        records[key] = binding.copy(effective = address)
        writeInstances(records)
    }

    fun forgetInstanceToken(appId: String, token: String) = synchronized(instanceLock) {
        val records = readInstances() ?: return@synchronized
        val key = records.entries.find { it.key.startsWith("$appId:") && it.value.token == token }?.key ?: return@synchronized
        records[key] = records.getValue(key).copy(token = null)
        writeInstances(records)
    }

    private fun readInstances(): MutableMap<String, InstanceBinding>? {
        val raw = store.getString(INSTANCE_KEY) ?: return mutableMapOf()
        return try {
            val type = object : TypeToken<Map<String, InstanceBinding>>() {}.type
            gson.fromJson<Map<String, InstanceBinding>>(raw, type)?.toMutableMap()
        } catch (_: Exception) { null }
    }

    private fun writeInstances(records: Map<String, InstanceBinding>) = store.putString(INSTANCE_KEY, gson.toJson(records))

    private fun instanceKey(appId: String, instance: String) = "$appId:$instance"

    private fun read(): MutableMap<String, String>? {
        val raw = store.getString(KEY) ?: return mutableMapOf()
        return try {
            val type = object : TypeToken<Map<String, String>>() {}.type
            gson.fromJson<Map<String, String>>(raw, type)?.toMutableMap()
        } catch (_: Exception) {
            // Битый JSON привязок — не молча отдаём сервер по умолчанию:
            // регистрация ушла бы на чужой адрес. Возвращаем null,
            // вызывающий должен отклонить регистрацию с INTERNAL_ERROR (P2 #6).
            null
        }
    }

    private fun write(bindings: Map<String, String>) {
        store.putString(KEY, gson.toJson(bindings))
    }

    private fun validToken(token: String): Boolean =
        token.isNotBlank() && token.length <= 256 && !token.contains('\n') && !token.contains('\r')

    private class SharedPreferencesStore(
        private val preferences: android.content.SharedPreferences
    ) : Store {
        override fun getString(key: String): String? = preferences.getString(key, null)

        override fun putString(key: String, value: String) {
            preferences.edit().putString(key, value).apply()
        }
    }

    companion object {
        const val KEY = "BoundServerAddresses"
        private const val INSTANCE_KEY = "BoundWyndInstances"
        private val instanceLock = Any()
        private val instancePattern = Regex("[0-9a-f]{64}")

        fun isWyndInstance(appId: String, instance: String): Boolean =
            (appId == "mixeme.wynd" || appId == "mixeme.wynd.debug") && instancePattern.matches(instance)

        fun from(context: Context): ServerBindings {
            val preferences = context.getSharedPreferences(
                Repository.SHARED_PREFS_ID,
                Context.MODE_PRIVATE
            )
            return ServerBindings(SharedPreferencesStore(preferences))
        }
    }
}

/**
 * Address for a new subscription: the instance binding, then the deliverer's
 * default, then the legacy baked-in address (manual ntfy setups). Kept apart
 * from [ServerBindings] so the precedence is covered by a plain test.
 */
fun registrationBaseUrl(bound: String?, default: String?, fallback: String?): String? =
    bound ?: default ?: fallback