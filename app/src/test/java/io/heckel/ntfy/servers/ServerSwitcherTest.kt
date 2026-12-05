package io.heckel.ntfy.servers

import io.heckel.ntfy.db.Repository
import io.heckel.ntfy.db.Subscription
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerSwitcherTest {
    private class MemoryKnownStore : KnownServers.Store {
        val values = mutableMapOf<String, String>()
        override fun getString(key: String): String? = values[key]
        override fun putString(key: String, value: String) {
            values[key] = value
        }
        override fun remove(key: String) {
            values.remove(key)
        }
    }

    private class MemorySubscriptionStore(
        val items: MutableList<Subscription>,
        private val failIds: Set<Long> = emptySet()
    ) : ServerSwitcher.SubscriptionStore {
        override suspend fun list(): List<Subscription> = items.toList()
        override suspend fun update(subscription: Subscription) {
            if (subscription.id in failIds) throw IllegalStateException("db failure")
            val index = items.indexOfFirst { it.id == subscription.id }
            items[index] = subscription
        }
    }

    private class RecordingSender : ServerSwitcher.EndpointSender {
        data class Sent(val appId: String, val connectorToken: String, val endpoint: String)
        val sent = mutableListOf<Sent>()
        override fun send(appId: String, connectorToken: String, endpoint: String) {
            sent += Sent(appId, connectorToken, endpoint)
        }
    }

    private fun subscription(
        id: Long,
        baseUrl: String,
        topic: String,
        appId: String? = null,
        connectorToken: String? = null
    ) = Subscription(
        id = id,
        baseUrl = baseUrl,
        topic = topic,
        instant = appId != null,
        mutedUntil = 0,
        minPriority = Repository.MIN_PRIORITY_USE_GLOBAL,
        autoDelete = Repository.AUTO_DELETE_USE_GLOBAL,
        insistent = Repository.INSISTENT_MAX_PRIORITY_USE_GLOBAL,
        lastNotificationId = "last",
        icon = null,
        upAppId = appId,
        upConnectorToken = connectorToken,
        displayName = null,
        dedicatedChannels = false
    )

    @Test
    fun switchesOnlyUnifiedPushSubscriptions() = runBlocking {
        val known = KnownServers(MemoryKnownStore())
        known.ensure("old.example.net")
        known.activate("old.example.net")
        val store = MemorySubscriptionStore(
            mutableListOf(
                subscription(1, "https://old.example.net", "upold", "com.example.app", "token-1"),
                subscription(2, "https://new.example.net", "upnew", "com.example.other", "token-2"),
                subscription(3, "https://old.example.net", "manual")
            )
        )
        val sender = RecordingSender()
        var changed = 0
        var counter = 0
        val switcher = ServerSwitcher(
            subscriptions = store,
            knownServers = known,
            endpointSender = sender,
            onSubscriptionsChanged = { changed++ },
            newTopic = { "up${counter++}" }
        )

        val result = switcher.activate("https://new.example.net")

        assertEquals("https://old.example.net", result.previous)
        assertEquals("https://new.example.net", result.active)
        assertEquals(1, result.updated)
        assertEquals(0, result.failed)
        assertNull(result.error)
        assertEquals(1, changed)

        assertEquals("https://new.example.net", store.items[0].baseUrl)
        assertEquals("up0", store.items[0].topic)
        assertNull(store.items[0].lastNotificationId)
        assertEquals("https://new.example.net/up0?up=1", sender.sent.single().endpoint)
        assertEquals("com.example.app", sender.sent.single().appId)
        assertEquals("token-1", sender.sent.single().connectorToken)

        assertEquals("https://new.example.net", store.items[1].baseUrl)
        assertEquals("upnew", store.items[1].topic)
        assertEquals("https://old.example.net", store.items[2].baseUrl)
        assertEquals("manual", store.items[2].topic)
    }

    @Test
    fun invalidAddressChangesNothing() = runBlocking {
        val known = KnownServers(MemoryKnownStore())
        known.ensure("old.example.net")
        known.activate("old.example.net")
        val store = MemorySubscriptionStore(
            mutableListOf(subscription(1, "https://old.example.net", "upold", "com.example.app", "token"))
        )
        val sender = RecordingSender()
        val switcher = ServerSwitcher(
            subscriptions = store,
            knownServers = known,
            endpointSender = sender,
            onSubscriptionsChanged = { throw AssertionError("must not refresh") }
        )

        val result = switcher.activate("http://old.example.net")

        assertEquals(ServerSwitcher.Error.INVALID_ADDRESS, result.error)
        assertEquals("https://old.example.net", result.active)
        assertEquals(0, result.updated)
        assertEquals(0, result.failed)
        assertEquals(emptyList<RecordingSender.Sent>(), sender.sent)
        assertEquals("upold", store.items[0].topic)
    }

    @Test
    fun activeAddressIsANoOp() = runBlocking {
        val known = KnownServers(MemoryKnownStore())
        known.ensure("old.example.net")
        known.activate("old.example.net")
        val store = MemorySubscriptionStore(
            mutableListOf(subscription(1, "https://old.example.net", "upold", "com.example.app", "token"))
        )
        val sender = RecordingSender()
        val switcher = ServerSwitcher(
            subscriptions = store,
            knownServers = known,
            endpointSender = sender,
            onSubscriptionsChanged = { throw AssertionError("must not refresh") }
        )

        val result = switcher.activate("https://old.example.net")

        assertEquals("https://old.example.net", result.active)
        assertEquals(0, result.updated)
        assertEquals(0, result.failed)
        assertNull(result.error)
        assertEquals(emptyList<RecordingSender.Sent>(), sender.sent)
    }

    @Test
    fun databaseFailureKeepsPreviousServer() = runBlocking {
        val known = KnownServers(MemoryKnownStore())
        known.ensure("old.example.net")
        known.activate("old.example.net")
        val store = MemorySubscriptionStore(
            mutableListOf(subscription(1, "https://old.example.net", "upold", "com.example.app", "token")),
            failIds = setOf(1)
        )
        val sender = RecordingSender()
        var changed = 0
        val switcher = ServerSwitcher(
            subscriptions = store,
            knownServers = known,
            endpointSender = sender,
            onSubscriptionsChanged = { changed++ }
        )

        val result = switcher.activate("https://new.example.net")

        assertEquals(ServerSwitcher.Error.PARTIAL, result.error)
        assertEquals("https://old.example.net", result.active)
        assertEquals(0, result.updated)
        assertEquals(1, result.failed)
        assertEquals(0, changed)
        assertEquals(emptyList<RecordingSender.Sent>(), sender.sent)
        assertEquals("https://old.example.net", store.items[0].baseUrl)
    }

    @Test
    fun switchesServerWithNoSubscriptions() = runBlocking {
        val known = KnownServers(MemoryKnownStore())
        val switcher = ServerSwitcher(
            subscriptions = MemorySubscriptionStore(mutableListOf()),
            knownServers = known,
            endpointSender = RecordingSender(),
            onSubscriptionsChanged = { throw AssertionError("must not refresh") }
        )

        val result = switcher.activate("new.example.net")

        assertEquals("https://new.example.net", result.active)
        assertEquals(0, result.updated)
        assertEquals(0, result.failed)
        assertNull(result.error)
    }

    /**
     * Удаление используемого сервера: его подписки переезжают на сервер по
     * умолчанию, ручные подписки и подписки других серверов не трогаются,
     * сам сервер по умолчанию не меняется.
     */
    @Test
    fun movesSubscriptionsOfOneServerOnly() = runBlocking {
        val known = KnownServers(MemoryKnownStore())
        known.ensure("default.example.net")
        known.activate("default.example.net")
        known.ensure("old.example.net")
        known.ensure("other.example.net")
        val store = MemorySubscriptionStore(
            mutableListOf(
                subscription(1, "https://old.example.net", "upold", "com.example.app", "token-1"),
                subscription(2, "https://old.example.net", "manual"),
                subscription(3, "https://other.example.net", "upother", "com.example.other", "token-3"),
                subscription(4, "https://default.example.net", "updefault", "com.example.third", "token-4")
            )
        )
        val sender = RecordingSender()
        var changed = 0
        var counter = 0
        val switcher = ServerSwitcher(
            subscriptions = store,
            knownServers = known,
            endpointSender = sender,
            onSubscriptionsChanged = { changed++ },
            newTopic = { "up${counter++}" }
        )

        val result = switcher.moveSubscriptions("https://old.example.net", "https://default.example.net")

        assertEquals("https://default.example.net", result.active)
        assertEquals(1, result.updated)
        assertEquals(0, result.failed)
        assertNull(result.error)
        assertEquals(1, changed)

        assertEquals("https://default.example.net", store.items[0].baseUrl)
        assertEquals("up0", store.items[0].topic)
        assertNull(store.items[0].lastNotificationId)
        assertEquals("https://default.example.net/up0?up=1", sender.sent.single().endpoint)
        assertEquals("com.example.app", sender.sent.single().appId)

        assertEquals("https://old.example.net", store.items[1].baseUrl)
        assertEquals("manual", store.items[1].topic)
        assertEquals("https://other.example.net", store.items[2].baseUrl)
        assertEquals("upother", store.items[2].topic)
        assertEquals("https://default.example.net", store.items[3].baseUrl)
        assertEquals("updefault", store.items[3].topic)
        assertEquals("https://default.example.net", known.active())
    }

    /** Сбой записи: ничего не переносится, дефолт не меняется, итог PARTIAL. */
    @Test
    fun movePartialFailureChangesNothing() = runBlocking {
        val known = KnownServers(MemoryKnownStore())
        known.ensure("default.example.net")
        known.activate("default.example.net")
        known.ensure("old.example.net")
        val store = MemorySubscriptionStore(
            mutableListOf(subscription(1, "https://old.example.net", "upold", "com.example.app", "token")),
            failIds = setOf(1)
        )
        val sender = RecordingSender()
        var changed = 0
        val switcher = ServerSwitcher(
            subscriptions = store,
            knownServers = known,
            endpointSender = sender,
            onSubscriptionsChanged = { changed++ }
        )

        val result = switcher.moveSubscriptions("https://old.example.net", "https://default.example.net")

        assertEquals(ServerSwitcher.Error.PARTIAL, result.error)
        assertEquals(0, result.updated)
        assertEquals(1, result.failed)
        assertEquals(0, changed)
        assertEquals(emptyList<RecordingSender.Sent>(), sender.sent)
        assertEquals("https://old.example.net", store.items[0].baseUrl)
        assertEquals("https://default.example.net", known.active())
    }

    @Test
    fun moveToSameServerIsANoOp() = runBlocking {
        val known = KnownServers(MemoryKnownStore())
        known.ensure("old.example.net")
        known.activate("old.example.net")
        val store = MemorySubscriptionStore(
            mutableListOf(subscription(1, "https://old.example.net", "upold", "com.example.app", "token"))
        )
        val switcher = ServerSwitcher(
            subscriptions = store,
            knownServers = known,
            endpointSender = RecordingSender(),
            onSubscriptionsChanged = { throw AssertionError("must not refresh") }
        )

        val result = switcher.moveSubscriptions("https://old.example.net", "https://old.example.net")

        assertEquals(0, result.updated)
        assertEquals(0, result.failed)
        assertNull(result.error)
        assertEquals("upold", store.items[0].topic)
    }

    /**
     * «Сменить сервер» у приложения: переезжают только его подписки,
     * остальные приложения, ручные подписки и дефолт не меняются.
     */
    @Test
    fun moveAppChangesOnlyThatApp() = runBlocking {
        val known = KnownServers(MemoryKnownStore())
        known.ensure("default.example.net")
        known.activate("default.example.net")
        known.ensure("old.example.net")
        known.ensure("other.example.net")
        val store = MemorySubscriptionStore(
            mutableListOf(
                subscription(1, "https://old.example.net", "up1", "com.example.one", "token-1"),
                subscription(2, "https://old.example.net", "up2", "com.example.one", "token-2"),
                subscription(3, "https://old.example.net", "up3", "com.example.two", "token-3"),
                subscription(4, "https://old.example.net", "manual")
            )
        )
        val sender = RecordingSender()
        var changed = 0
        var counter = 0
        val switcher = ServerSwitcher(
            subscriptions = store,
            knownServers = known,
            endpointSender = sender,
            onSubscriptionsChanged = { changed++ },
            newTopic = { "up${counter++}" }
        )

        val result = switcher.moveApp("com.example.one", "https://other.example.net")

        assertEquals(2, result.updated)
        assertEquals(0, result.failed)
        assertNull(result.error)
        assertEquals(1, changed)

        assertEquals("https://other.example.net", store.items[0].baseUrl)
        assertEquals("up0", store.items[0].topic)
        assertEquals("https://other.example.net", store.items[1].baseUrl)
        assertEquals("up1", store.items[1].topic)
        assertEquals("https://other.example.net/up0?up=1", sender.sent[0].endpoint)
        assertEquals("https://other.example.net/up1?up=1", sender.sent[1].endpoint)

        assertEquals("https://old.example.net", store.items[2].baseUrl)
        assertEquals("up3", store.items[2].topic)
        assertEquals("https://old.example.net", store.items[3].baseUrl)
        assertEquals("manual", store.items[3].topic)
        assertEquals("https://default.example.net", known.active())
    }

    @Test
    fun moveAppToSameServerIsANoOp() = runBlocking {
        val known = KnownServers(MemoryKnownStore())
        known.ensure("old.example.net")
        known.activate("old.example.net")
        val store = MemorySubscriptionStore(
            mutableListOf(subscription(1, "https://old.example.net", "upold", "com.example.one", "token"))
        )
        val switcher = ServerSwitcher(
            subscriptions = store,
            knownServers = known,
            endpointSender = RecordingSender(),
            onSubscriptionsChanged = { throw AssertionError("must not refresh") }
        )

        val result = switcher.moveApp("com.example.one", "https://old.example.net")

        assertEquals(0, result.updated)
        assertEquals(0, result.failed)
        assertNull(result.error)
        assertEquals("upold", store.items[0].topic)
    }
}
