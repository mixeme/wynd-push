package io.heckel.ntfy.servers

import io.heckel.ntfy.db.Repository
import io.heckel.ntfy.db.Subscription
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Перевод части подписок на другой сервер: смена сервера у приложения
 * (вариант B) и удаление используемого адреса (вариант A).
 */
class SubscriptionSwitcherTest {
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
    fun movesOnlyTheSelectedApp() = runBlocking {
        val store = MemorySubscriptionStore(
            mutableListOf(
                subscription(1, "https://old.example.net", "upold", "com.example.app", "token-1"),
                subscription(2, "https://old.example.net", "upother", "com.example.other", "token-2"),
                subscription(3, "https://old.example.net", "manual")
            )
        )
        val sender = RecordingSender()
        val switcher = SubscriptionSwitcher(subscriptions = store, endpointSender = sender, newTopic = { "upnew" })

        val result = switcher.switch("new.example.net") { it.upAppId == "com.example.app" }

        assertEquals(1, result.updated)
        assertEquals(0, result.failed)
        assertFalse(result.invalid)

        assertEquals("https://new.example.net", store.items[0].baseUrl)
        assertEquals("upnew", store.items[0].topic)
        assertEquals(null, store.items[0].lastNotificationId)
        assertEquals("https://new.example.net/upnew?up=1", sender.sent.single().endpoint)
        assertEquals("com.example.app", sender.sent.single().appId)
        assertEquals("token-1", sender.sent.single().connectorToken)

        // Другое приложение и ручная подписка остаются на прежнем адресе.
        assertEquals("https://old.example.net", store.items[1].baseUrl)
        assertEquals("upother", store.items[1].topic)
        assertEquals("https://old.example.net", store.items[2].baseUrl)
        assertEquals("manual", store.items[2].topic)
    }

    @Test
    fun movesEverySubscriptionOfTheDeletedAddress() = runBlocking {
        val store = MemorySubscriptionStore(
            mutableListOf(
                subscription(1, "https://gone.example.net", "up1", "com.example.app", "token-1"),
                subscription(2, "https://gone.example.net", "up2", "com.example.app", "token-2"),
                subscription(3, "https://default.example.net", "up3", "com.example.other", "token-3")
            )
        )
        val sender = RecordingSender()
        var counter = 0
        val switcher = SubscriptionSwitcher(subscriptions = store, endpointSender = sender, newTopic = { "up${counter++}" })

        val result = switcher.switch("default.example.net") { it.baseUrl == "https://gone.example.net" }

        assertEquals(2, result.updated)
        assertEquals(0, result.failed)
        assertEquals("https://default.example.net", store.items[0].baseUrl)
        assertEquals("https://default.example.net", store.items[1].baseUrl)
        assertEquals("https://default.example.net", store.items[2].baseUrl)
        assertEquals("up3", store.items[2].topic)
        assertEquals(2, sender.sent.size)
    }

    @Test
    fun subscriptionsAlreadyOnTheAddressAreLeftAlone() = runBlocking {
        val store = MemorySubscriptionStore(
            mutableListOf(subscription(1, "https://same.example.net", "upold", "com.example.app", "token"))
        )
        val sender = RecordingSender()
        val switcher = SubscriptionSwitcher(subscriptions = store, endpointSender = sender)

        val result = switcher.switch("same.example.net") { true }

        assertEquals(0, result.updated)
        assertEquals(0, result.failed)
        assertTrue(sender.sent.isEmpty())
        assertEquals("upold", store.items[0].topic)
    }

    @Test
    fun invalidAddressChangesNothing() = runBlocking {
        val store = MemorySubscriptionStore(
            mutableListOf(subscription(1, "https://old.example.net", "upold", "com.example.app", "token"))
        )
        val sender = RecordingSender()
        val switcher = SubscriptionSwitcher(subscriptions = store, endpointSender = sender)

        val result = switcher.switch("http://old.example.net") { true }

        assertTrue(result.invalid)
        assertEquals(0, result.updated)
        assertEquals(0, result.failed)
        assertTrue(sender.sent.isEmpty())
        assertEquals("upold", store.items[0].topic)
    }

    @Test
    fun databaseFailureIsReportedAndNoEndpointIsSent() = runBlocking {
        val store = MemorySubscriptionStore(
            mutableListOf(subscription(1, "https://old.example.net", "upold", "com.example.app", "token")),
            failIds = setOf(1)
        )
        val sender = RecordingSender()
        val switcher = SubscriptionSwitcher(subscriptions = store, endpointSender = sender)

        val result = switcher.switch("new.example.net") { true }

        assertEquals(0, result.updated)
        assertEquals(1, result.failed)
        assertTrue(sender.sent.isEmpty())
        assertEquals("https://old.example.net", store.items[0].baseUrl)
    }

    /**
     * Приёмник REGISTER уже держит UpSync.mutex, поэтому переезд одного
     * instance идёт через moveLocked. Правила прежние: новая тема, прежняя
     * тема другого входа того же приложения не меняется.
     */
    @Test
    fun movesOnlyTheNamedInstanceWithoutTakingTheLock() = runBlocking {
        val store = MemorySubscriptionStore(
            mutableListOf(
                subscription(1, "https://old.example.net", "upone", "com.example.app", "token-1"),
                subscription(2, "https://old.example.net", "uptwo", "com.example.app", "token-2")
            )
        )
        val sender = RecordingSender()
        val switcher = SubscriptionSwitcher(subscriptions = store, endpointSender = sender, newTopic = { "upnew" })

        val result = switcher.moveLocked("https://new.example.net") {
            it.upConnectorToken == "token-1"
        }

        assertEquals(1, result.updated)
        assertEquals(0, result.failed)
        assertFalse(result.invalid)
        assertEquals("https://new.example.net", store.items[0].baseUrl)
        assertEquals("upnew", store.items[0].topic)
        // Второй вход того же приложения остаётся на старом сервере.
        assertEquals("https://old.example.net", store.items[1].baseUrl)
        assertEquals("uptwo", store.items[1].topic)
        assertEquals("https://new.example.net/upnew?up=1", sender.sent.single().endpoint)
    }

    @Test
    fun oldSubscriptionWithoutTokenIsMovedByAppIdFallback() = runBlocking {
        // Старая подписка (до права токена, C229): upConnectorToken == null.
        val store = MemorySubscriptionStore(
            mutableListOf(
                subscription(1, "https://old.example.net", "upold", "com.example.app", null)
            )
        )
        val sender = RecordingSender()
        val switcher = SubscriptionSwitcher(subscriptions = store, endpointSender = sender)
        // Прямой фильтр по instance токену ничего не находит.
        val byToken = switcher.switch("https://new.example.net") { s: Subscription -> s.upConnectorToken == "some-token" }
        assertEquals(0, byToken.updated)
        assertEquals("https://old.example.net", store.items[0].baseUrl)

        // Fallback по appId переводит подписку.
        val byAppId = switcher.switch("https://new.example.net") { s: Subscription -> s.upAppId == "com.example.app" }
        assertEquals(1, byAppId.updated)
        assertEquals(0, byAppId.failed)
        assertFalse(byAppId.invalid)
        assertEquals("https://new.example.net", store.items[0].baseUrl)
        assertNotNull(store.items[0].topic)
        assertNotEquals("upold", store.items[0].topic)
        // Токена нет — endpoint не отправляли, приложение перерегистрируется.
        assertTrue(sender.sent.isEmpty())
    }

    @Test
    fun otherInstancesConnectorTokenIsNotMoved() = runBlocking {
        // Два входа одного приложения с разными токенами.
        val store = MemorySubscriptionStore(
            mutableListOf(
                subscription(1, "https://old.example.net", "upone", "com.example.app", "token-1"),
                subscription(2, "https://old.example.net", "uptwo", "com.example.app", "token-2")
            )
        )
        val sender = RecordingSender()
        val switcher = SubscriptionSwitcher(subscriptions = store, endpointSender = sender)
        val result = switcher.switch("https://new.example.net") { it.upConnectorToken == "token-1" }
        assertEquals(1, result.updated)
        assertEquals("https://new.example.net", store.items[0].baseUrl)
        assertEquals("uptwo", store.items[1].topic)
        assertEquals("https://old.example.net", store.items[1].baseUrl)
    }

    @Test
    fun noMatchingSubscriptionMeansNothingMoved() = runBlocking {
        val store = MemorySubscriptionStore(
            mutableListOf(subscription(1, "https://old.example.net", "upold", "com.example.app", "token"))
        )
        val sender = RecordingSender()
        val switcher = SubscriptionSwitcher(subscriptions = store, endpointSender = sender)
        val result = switcher.switch("https://new.example.net") { it.upAppId == "com.other.app" }
        assertEquals(0, result.updated)
        assertEquals(0, result.failed)
        assertFalse(result.invalid)
        assertEquals("https://old.example.net", store.items[0].baseUrl)
        assertTrue(sender.sent.isEmpty())
    }
}
