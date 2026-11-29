package io.heckel.ntfy.servers

import io.heckel.ntfy.db.Repository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KnownServersTest {
    private class MemoryStore : KnownServers.Store {
        val values = mutableMapOf<String, String>()
        override fun getString(key: String): String? = values[key]
        override fun putString(key: String, value: String) {
            values[key] = value
        }
        override fun remove(key: String) {
            values.remove(key)
        }
    }

    @Test
    fun ensureAddsNormalizedAddressOnce() {
        val store = MemoryStore()
        val servers = KnownServers(store)

        assertEquals("https://push.example.net", servers.ensure("push.example.net"))
        servers.ensure("https://push.example.net/")
        assertEquals(listOf("https://push.example.net"), servers.list())
    }

    @Test
    fun activateSetsDefaultAndReturnsPrevious() {
        val store = MemoryStore()
        val servers = KnownServers(store)
        servers.ensure("https://old.example.net")
        servers.activate("https://old.example.net")

        assertEquals("https://old.example.net", servers.activate("new.example.net"))
        assertEquals("https://new.example.net", servers.active())
        assertEquals(listOf("https://old.example.net", "https://new.example.net"), servers.list())
        assertEquals("https://new.example.net", store.values[Repository.SHARED_PREFS_DEFAULT_BASE_URL])
    }

    @Test
    fun invalidAddressDoesNotChangeAnything() {
        val store = MemoryStore()
        val servers = KnownServers(store)

        assertNull(servers.ensure("http://push.example.net"))
        assertNull(servers.activate("https://127.0.0.1"))
        assertEquals(emptyList<String>(), servers.list())
        assertNull(servers.active())
    }

    @Test
    fun legacyActiveAddressIsKept() {
        val store = MemoryStore()
        store.values[Repository.SHARED_PREFS_UNIFIED_PUSH_BASE_URL] = "https://legacy.example.net"
        val servers = KnownServers(store)

        assertEquals("https://legacy.example.net", servers.active())
        assertEquals(listOf("https://legacy.example.net"), servers.list())
    }

    @Test
    fun removeDropsInactiveAddressOnly() {
        val store = MemoryStore()
        val servers = KnownServers(store)
        servers.ensure("https://one.example.net")
        servers.ensure("https://two.example.net")
        servers.activate("https://one.example.net")

        assertTrue(servers.remove("two.example.net"))
        assertEquals(listOf("https://one.example.net"), servers.list())

        assertFalse(servers.remove("https://one.example.net"))
        assertEquals("https://one.example.net", servers.active())
        assertFalse(servers.remove("https://unknown.example.net"))
    }
}
