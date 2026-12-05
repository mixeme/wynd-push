package io.heckel.ntfy.up

import io.heckel.ntfy.db.Repository
import io.heckel.ntfy.db.Subscription
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class AppRegistrationTest {
    private class MemorySubscriptionStore(
        val items: MutableList<Subscription>,
        private val failIds: Set<Long> = emptySet()
    ) : AppRegistration.SubscriptionStore {
        override suspend fun list(): List<Subscription> = items.toList()
        override suspend fun remove(subscription: Subscription) {
            if (subscription.id in failIds) throw IllegalStateException("db failure")
            items.removeAll { it.id == subscription.id }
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
    fun removesOnlyTheAppSubscriptions() = runBlocking {
        val store = MemorySubscriptionStore(
            mutableListOf(
                subscription(1, "https://a.example", "up1", "com.example.one", "token-1"),
                subscription(2, "https://b.example", "up2", "com.example.one", "token-2"),
                subscription(3, "https://a.example", "up3", "com.example.two", "token-3"),
                subscription(4, "https://a.example", "manual")
            )
        )
        val unregistered = mutableListOf<String>()
        var changed = 0
        val registration = AppRegistration(
            subscriptions = store,
            onUnregistered = { _, token -> unregistered += token },
            onChanged = { changed++ }
        )

        val result = registration.remove("com.example.one")

        assertEquals(2, result.removed)
        assertEquals(0, result.failed)
        assertEquals(listOf("token-1", "token-2"), unregistered)
        assertEquals(1, changed)
        assertEquals(listOf(3L, 4L), store.items.map { it.id })
    }

    /** Сбой удаления одной подписки не мешает остальным и виден в итоге. */
    @Test
    fun reportsFailedRemovals() = runBlocking {
        val store = MemorySubscriptionStore(
            mutableListOf(
                subscription(1, "https://a.example", "up1", "com.example.one", "token-1"),
                subscription(2, "https://b.example", "up2", "com.example.one", "token-2")
            ),
            failIds = setOf(1)
        )
        val unregistered = mutableListOf<String>()
        var changed = 0
        val registration = AppRegistration(
            subscriptions = store,
            onUnregistered = { _, token -> unregistered += token },
            onChanged = { changed++ }
        )

        val result = registration.remove("com.example.one")

        assertEquals(1, result.removed)
        assertEquals(1, result.failed)
        assertEquals(listOf("token-2"), unregistered)
        assertEquals(1, changed)
        assertEquals(listOf(1L), store.items.map { it.id })
    }

    @Test
    fun unknownAppChangesNothing() = runBlocking {
        val store = MemorySubscriptionStore(
            mutableListOf(subscription(1, "https://a.example", "up1", "com.example.one", "token-1"))
        )
        var changed = 0
        val registration = AppRegistration(
            subscriptions = store,
            onUnregistered = { _, _ -> throw AssertionError("must not unregister") },
            onChanged = { changed++ }
        )

        val result = registration.remove("com.example.unknown")

        assertEquals(0, result.removed)
        assertEquals(0, result.failed)
        assertEquals(0, changed)
        assertEquals(1, store.items.size)
    }
}
