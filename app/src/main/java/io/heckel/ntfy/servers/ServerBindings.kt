package io.heckel.ntfy.servers

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import io.heckel.ntfy.db.Repository

/**
 * Push server bound to one UnifiedPush instance (connector token).
 *
 * UnifiedPush registers one endpoint per app instance. Wynd uses one instance
 * per account + server (the token is a hash of both), so binding the address
 * to the token lets each login use the server its Wynd server advertises
 * instead of the deliverer's default. The binding affects only the named
 * token: the token is chosen by the app, and the address is validated by
 * [ServerAddress] (https, public host, no path or query).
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