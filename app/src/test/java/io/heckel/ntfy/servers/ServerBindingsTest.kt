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
    fun reportsChangeOnlyWhenTheAddressReallyMoves() {
        val bindings = ServerBindings(MemoryStore())
        val first = bindings.bindResult("token-1", "https://Push.Example.net/")
        assertEquals("https://push.example.net", first?.address)
        assertEquals("первая привязка — смена", true, first?.changed)

        // Мост пишет адрес входа на каждой синхронизации: та же строка
        // не должна считаться переездом, иначе ручной выбор сервера у
        // приложения откатывался бы при каждом проходе.
        assertEquals(false, bindings.bindResult("token-1", "https://push.example.net")?.changed)
        assertEquals(true, bindings.bindResult("token-1", "https://push2.example.net")?.changed)
        assertEquals(false, bindings.bindResult("token-1", "https://push2.example.net/")?.changed)

        val other = bindings.bindResult("token-2", "https://push2.example.net")
        assertEquals(true, other?.changed)
    }

    @Test
    fun invalidAddressIsNotAChange() {
        val bindings = ServerBindings(MemoryStore())
        bindings.bind("token-1", "https://push.example.net")
        assertNull(bindings.bindResult("token-1", "http://push.example.net"))
        assertEquals("https://push.example.net", bindings.forToken("token-1"))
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

    @Test
    fun mapsActualConnectorTokensAndKeepsExistingManualAddresses() {
        val bindings = ServerBindings(MemoryStore())
        val first = "a".repeat(64)
        val second = "b".repeat(64)
        val app = "mixeme.wynd"
        val declared = "https://push.example.net"
        val other = "https://other.example.net"
        assertEquals(ServerBindings.InstanceBindResult(false, false), bindings.bindInstance(app, first, declared))
        assertEquals(ServerBindings.InstanceBindResult(false, false), bindings.bindInstance(app, second, other))
        assertEquals(other, bindings.attachInstance(app, "Wynd:$first", "actual-uuid-a", other))
        assertEquals(other, bindings.attachInstance(app, "Wynd:$second", "actual-uuid-b", null))
        assertEquals("actual-uuid-a", bindings.connectorToken(app, first))
        assertEquals("actual-uuid-b", bindings.connectorToken(app, second))
        assertNull(bindings.connectorToken("mixeme.wynd.debug", first))
        assertEquals(ServerBindings.InstanceBindResult(false, true), bindings.bindInstance(app, first, declared))
        bindings.rememberAddress(app, "actual-uuid-a", declared)
        assertEquals(declared, bindings.attachInstance(app, "Wynd:$first", "actual-uuid-a", declared))
        assertEquals(other, bindings.attachInstance(app, "Wynd:$second", "actual-uuid-b", other))
        assertEquals(ServerBindings.InstanceBindResult(true, true), bindings.bindInstance(app, first, other))
        assertEquals(other, bindings.attachInstance(app, "Wynd:$first", "actual-uuid-a", declared))
        bindings.forgetInstanceToken(app, "actual-uuid-a")
        assertNull(bindings.connectorToken(app, first))
        assertEquals("actual-uuid-b", bindings.connectorToken(app, second))
    }

}