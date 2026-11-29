package io.heckel.ntfy.servers

import android.content.Context
import io.heckel.ntfy.db.Repository

/**
 * Known push-server addresses and the active one.
 *
 * The list is deliberately separate from subscriptions: an address stays
 * known after its last notification topic is removed, so Wynd can offer to
 * switch back to it. The active address is the same `DefaultBaseURL` value
 * the rest of the app already uses.
 *
 * No UI lives here. The exported confirmation screen and the settings list
 * are separate screens and are added after their frames are approved.
 */
class KnownServers(private val store: Store) {
    interface Store {
        fun getString(key: String): String?
        fun putString(key: String, value: String)
        fun remove(key: String)
    }

    fun list(): List<String> {
        val stored = store.getString(KEY_SERVERS)
            .orEmpty()
            .lineSequence()
            .mapNotNull { ServerAddress.normalize(it) }
        val active = active()
        return (stored + listOfNotNull(active)).distinct().toList()
    }

    fun active(): String? {
        val raw = store.getString(Repository.SHARED_PREFS_DEFAULT_BASE_URL)
            ?: store.getString(Repository.SHARED_PREFS_UNIFIED_PUSH_BASE_URL)
        return ServerAddress.normalize(raw)
    }

    /** Adds a normalized address to the list without changing the active one. */
    fun ensure(address: String): String? {
        val normalized = ServerAddress.normalize(address) ?: return null
        val current = list()
        if (normalized !in current) {
            store.putString(KEY_SERVERS, (current + normalized).joinToString("\n"))
        }
        return normalized
    }

    /**
     * Removes [address] from the list. The active address cannot be removed:
     * another server must be activated first. Returns true when the list
     * changed.
     */
    fun remove(address: String): Boolean {
        val normalized = ServerAddress.normalize(address) ?: return false
        if (normalized == active()) return false
        val current = list()
        if (normalized !in current) return false
        store.putString(KEY_SERVERS, current.filter { it != normalized }.joinToString("\n"))
        return true
    }

    /**
     * Makes [address] active. Returns the previously active address, or null
     * if the address is invalid. The caller asks the user before switching and
     * re-registers UnifiedPush subscriptions afterwards.
     */
    fun activate(address: String): String? {
        val normalized = ensure(address) ?: return null
        val previous = active()
        store.putString(Repository.SHARED_PREFS_DEFAULT_BASE_URL, normalized)
        store.remove(Repository.SHARED_PREFS_UNIFIED_PUSH_BASE_URL)
        return previous
    }

    private class SharedPreferencesStore(private val preferences: android.content.SharedPreferences) : Store {
        override fun getString(key: String): String? = preferences.getString(key, null)
        override fun putString(key: String, value: String) {
            preferences.edit().putString(key, value).apply()
        }
        override fun remove(key: String) {
            preferences.edit().remove(key).apply()
        }
    }

    companion object {
        const val KEY_SERVERS = "KnownServerAddresses"

        fun from(context: Context): KnownServers {
            val preferences = context.getSharedPreferences(Repository.SHARED_PREFS_ID, Context.MODE_PRIVATE)
            return KnownServers(SharedPreferencesStore(preferences))
        }
    }
}
