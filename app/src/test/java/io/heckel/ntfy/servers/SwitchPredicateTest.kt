package io.heckel.ntfy.servers

import io.heckel.ntfy.db.Repository
import io.heckel.ntfy.db.Subscription
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C229: смена сервера одного входа Wynd не должна переводить подписки
 * остальных входов. Fallback по upAppId допустим только когда вход не назван.
 */
class SwitchPredicateTest {
    private class MemorySubscriptionStore(
        val items: MutableList<Subscription>
    ) : ServerSwitcher.SubscriptionStore {
        override suspend fun list(): List<Subscription> = items.toList()
        override suspend fun update(subscription: Subscription) {
            items[items.indexOfFirst { it.id == subscription.id }] = subscription
        }
    }

    private class RecordingSender : ServerSwitcher.EndpointSender {
        val sent = mutableListOf<String>()
        override fun send(appId: String, connectorToken: String, endpoint: String) {
            sent += connectorToken
        }
    }

    private fun subscription(id: Long, baseUrl: String, token: String?) = Subscription(
        id = id,
        baseUrl = baseUrl,
        topic = "up$id",
        instant = true,
        mutedUntil = 0,
        minPriority = Repository.MIN_PRIORITY_USE_GLOBAL,
        autoDelete = Repository.AUTO_DELETE_USE_GLOBAL,
        insistent = Repository.INSISTENT_MAX_PRIORITY_USE_GLOBAL,
        lastNotificationId = null,
        icon = null,
        upAppId = "mixeme.wynd",
        upConnectorToken = token,
        displayName = null,
        dedicatedChannels = false
    )

    @Test
    fun namedInstanceMovesOnlyItsOwnSubscription() = runBlocking {
        val store = MemorySubscriptionStore(
            mutableListOf(
                subscription(1, "https://push.wynd.mixfed.ru", "instance-prod"),
                subscription(2, "https://push.wynd.mixfed.ru", "instance-wynd2"),
                subscription(3, "https://push.wynd.mixfed.ru", null)
            )
        )
        val sender = RecordingSender()
        val switcher = SubscriptionSwitcher(
            subscriptions = store,
            endpointSender = sender,
            newTopic = { "upnew" }
        )

        val result = switcher.switch("push.wynd2.mixfed.ru", selectSwitchPredicate("instance-wynd2", "mixeme.wynd"))

        assertEquals(1, result.updated)
        assertEquals(0, result.failed)
        assertEquals("https://push.wynd2.mixfed.ru", store.items[1].baseUrl)
        assertEquals("https://push.wynd.mixfed.ru", store.items[0].baseUrl)
        assertEquals("https://push.wynd.mixfed.ru", store.items[2].baseUrl)
        assertEquals(listOf("instance-wynd2"), sender.sent)
    }

    @Test
    fun unknownInstanceMovesNothingInsteadOfAllCallerSubscriptions() = runBlocking {
        val store = MemorySubscriptionStore(
            mutableListOf(
                subscription(1, "https://push.wynd.mixfed.ru", "instance-prod"),
                subscription(2, "https://push.wynd.mixfed.ru", "instance-wynd2")
            )
        )
        val sender = RecordingSender()
        val switcher = SubscriptionSwitcher(
            subscriptions = store,
            endpointSender = sender,
            newTopic = { "upnew" }
        )

        val result = switcher.switch("push.wynd2.mixfed.ru", selectSwitchPredicate("instance-missing", "mixeme.wynd"))

        assertEquals(0, result.updated)
        assertEquals(0, result.failed)
        assertTrue(sender.sent.isEmpty())
        assertEquals("https://push.wynd.mixfed.ru", store.items[0].baseUrl)
        assertEquals("https://push.wynd.mixfed.ru", store.items[1].baseUrl)
    }

    @Test
    fun unnamedInstanceFallsBackToAllCallerSubscriptions() = runBlocking {
        val store = MemorySubscriptionStore(
            mutableListOf(
                subscription(1, "https://push.wynd.mixfed.ru", "instance-prod"),
                subscription(2, "https://push.wynd.mixfed.ru", null)
            )
        )
        val sender = RecordingSender()
        val switcher = SubscriptionSwitcher(
            subscriptions = store,
            endpointSender = sender,
            newTopic = { "upnew" }
        )

        val result = switcher.switch("push.wynd2.mixfed.ru", selectSwitchPredicate("", "mixeme.wynd"))

        assertEquals(2, result.updated)
        assertEquals("https://push.wynd2.mixfed.ru", store.items[0].baseUrl)
        assertEquals("https://push.wynd2.mixfed.ru", store.items[1].baseUrl)
        assertEquals(listOf("instance-prod"), sender.sent)
    }
}
