package io.heckel.ntfy.servers

import io.heckel.ntfy.db.Repository
import io.heckel.ntfy.db.Subscription
import org.junit.Assert.assertEquals
import org.junit.Test

class ServerUsageTest {
    private fun subscription(
        id: Long,
        baseUrl: String,
        topic: String,
        appId: String? = null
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
        upConnectorToken = appId?.let { "token-$id" },
        displayName = null,
        dedicatedChannels = false
    )

    /** Две темы одного приложения на сервере — это одно приложение. */
    @Test
    fun countsDistinctAppsPerServer() {
        val usage = ServerUsage.byServer(
            listOf(
                subscription(1, "https://a.example", "up1", "com.example.one"),
                subscription(2, "https://a.example", "up2", "com.example.one"),
                subscription(3, "https://a.example", "up3", "com.example.two"),
                subscription(4, "https://b.example", "up4", "com.example.one")
            )
        )
        assertEquals(2, usage["https://a.example"])
        assertEquals(1, usage["https://b.example"])
    }

    /** Ручная подписка ntfy не приложение-получатель и в счёт не идёт. */
    @Test
    fun ignoresManualSubscriptions() {
        val usage = ServerUsage.byServer(
            listOf(
                subscription(1, "https://a.example", "manual"),
                subscription(2, "https://a.example", "up1", "com.example.one")
            )
        )
        assertEquals(1, usage["https://a.example"])
    }

    @Test
    fun emptyListGivesEmptyMap() {
        assertEquals(emptyMap<String, Int>(), ServerUsage.byServer(emptyList()))
    }
}
