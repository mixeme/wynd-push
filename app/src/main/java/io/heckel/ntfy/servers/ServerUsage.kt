package io.heckel.ntfy.servers

import io.heckel.ntfy.db.Subscription

/**
 * Сколько приложений используют каждый сервер.
 *
 * Приложением считается distinct `upAppId` среди подписок UnifiedPush:
 * у приложения может быть несколько тем на одном сервере, а ручные подписки
 * ntfy в счёт не идут — они не приложения-получатели.
 */
object ServerUsage {
    fun byServer(subscriptions: List<Subscription>): Map<String, Int> =
        subscriptions
            .filter { it.upAppId != null }
            .groupBy { it.baseUrl }
            .mapValues { (_, list) -> list.mapNotNull { it.upAppId }.distinct().size }
}
