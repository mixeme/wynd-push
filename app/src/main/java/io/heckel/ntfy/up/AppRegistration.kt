package io.heckel.ntfy.up

import android.content.Context
import io.heckel.ntfy.db.Repository
import io.heckel.ntfy.db.Subscription
import io.heckel.ntfy.service.SubscriberServiceManager
import kotlinx.coroutines.sync.withLock

/**
 * Снимает приложение с доставки Wynd Push — действие «Удалить из Wynd Push»
 * в листе приложения (кадры и тексты приняты 04.12.2026).
 *
 * Удаляет все подписки UnifiedPush приложения и отправляет ему UNREGISTERED:
 * приложение узнаёт, что endpoint больше не действует. Само приложение
 * остаётся на телефоне; при следующей регистрации получит новый endpoint.
 */
class AppRegistration(
    private val subscriptions: SubscriptionStore,
    private val onUnregistered: (appId: String, connectorToken: String) -> Unit,
    private val onChanged: () -> Unit
) {
    interface SubscriptionStore {
        suspend fun list(): List<Subscription>
        suspend fun remove(subscription: Subscription)
    }

    data class Result(val removed: Int, val failed: Int)

    suspend fun remove(appId: String): Result = UpSync.mutex.withLock {
        val targets = subscriptions.list().filter {
            it.upAppId == appId && it.upConnectorToken != null
        }
        var removed = 0
        var failed = 0
        targets.forEach { subscription ->
            val connectorToken = subscription.upConnectorToken ?: return@forEach
            try {
                subscriptions.remove(subscription)
                removed++
            } catch (_: Exception) {
                failed++
                return@forEach
            }
            try {
                onUnregistered(appId, connectorToken)
            } catch (_: Exception) {
                // Приложение может не ответить; регистрация уже удалена.
            }
        }
        if (removed > 0) onChanged()
        Result(removed, failed)
    }

    companion object {
        fun from(context: Context, repository: Repository): AppRegistration {
            return AppRegistration(
                subscriptions = object : SubscriptionStore {
                    override suspend fun list(): List<Subscription> =
                        repository.getSubscriptions()

                    override suspend fun remove(subscription: Subscription) =
                        repository.removeSubscription(subscription)
                },
                onUnregistered = { appId, connectorToken ->
                    Distributor(context).sendUnregistered(appId, connectorToken)
                },
                onChanged = { SubscriberServiceManager.refresh(context) }
            )
        }
    }
}
