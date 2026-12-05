package io.heckel.ntfy.servers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Привязка push-сервера к UnifiedPush-instance (многосерверность, 05.12.2026):
 * адрес нормализуется, чужой или испорченный вход ничего не меняет, а при
 * регистрации привязка важнее адреса доставщика по умолчанию.
 */
class ServerBindingsTest {
    private class MemoryStore : ServerBindings.Store {
        val values = mutableMapOf<String, String>()
        override fun getString(key: String): String? = values[key]
        override fun putString(key: String, value: String) {
            values[key] = value
        }
    }

    @Test
    fun bindsAndNormalizesAddress() {
        val bindings = ServerBindings(MemoryStore())
        assertEquals(
            "https://push.example.net",
            bindings.bind("token-1", "https://Push.Example.net/")
        )
        assertEquals("https://push.example.net", bindings.forToken("token-1"))
    }

    @Test
    fun replacesTheBinding() {
        val bindings = ServerBindings(MemoryStore())
        bindings.bind("token-1", "https://push.example.net")
        bindings.bind("token-1", "https://push2.example.net")
        assertEquals("https://push2.example.net", bindings.forToken("token-1"))
    }

    @Test
    fun rejectsInvalidAddress() {
        val bindings = ServerBindings(MemoryStore())
        assertNull(bindings.bind("token-1", "http://push.example.net"))
        assertNull(bindings.bind("token-1", "https://localhost"))
        assertNull(bindings.forToken("token-1"))
    }

    @Test
    fun rejectsInvalidToken() {
        val bindings = ServerBindings(MemoryStore())
        assertNull(bindings.bind("", "https://push.example.net"))
        assertNull(bindings.bind("bad\ntoken", "https://push.example.net"))
        assertNull(bindings.forToken("bad\ntoken"))
    }

    @Test
    fun removesTheBinding() {
        val bindings = ServerBindings(MemoryStore())
        bindings.bind("token-1", "https://push.example.net")
        bindings.remove("token-1")
        assertNull(bindings.forToken("token-1"))
    }

    @Test
    fun registrationPrefersTheBoundServer() {
        assertEquals(
            "https://bound.example.net",
            registrationBaseUrl(
                bound = "https://bound.example.net",
                default = "https://default.example.net",
                fallback = "https://legacy.example.net"
            )
        )
        assertEquals(
            "https://default.example.net",
            registrationBaseUrl(null, "https://default.example.net", "https://legacy.example.net")
        )
        assertEquals(
            "https://legacy.example.net",
            registrationBaseUrl(null, null, "https://legacy.example.net")
        )
        assertNull(registrationBaseUrl(null, null, null))
    }

    @Test
    fun survivesBrokenStorage() {
        val store = MemoryStore()
        store.values[ServerBindings.KEY] = "not json"
        val bindings = ServerBindings(store)
        assertNull(bindings.forToken("token-1"))
        assertEquals(
            "https://push.example.net",
            bindings.bind("token-1", "https://push.example.net")
        )
        assertEquals("https://push.example.net", bindings.forToken("token-1"))
    }
}