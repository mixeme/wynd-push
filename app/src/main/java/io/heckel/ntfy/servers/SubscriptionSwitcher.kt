package io.heckel.ntfy.servers

import android.content.Context
import io.heckel.ntfy.db.Repository
import io.heckel.ntfy.db.Subscription
import io.heckel.ntfy.up.Distributor
import io.heckel.ntfy.up.UpSync
import io.heckel.ntfy.up.UpTopic
import io.heckel.ntfy.util.topicUrlUp
import kotlinx.coroutines.sync.withLock

/**
 * Moves a chosen part of the UnifiedPush subscriptions to another server
 * (redesign, 04.12.2026).
 *
 * Unlike [ServerSwitcher], which switches the whole deliverer, this class
 * touches only the subscriptions the caller selects: an app's own
 * subscriptions when the user picks another server for that app, or every
 * subscription of an address that is being deleted. Other apps keep their
 * server. Each moved subscription gets a new topic on the new server, and
 * the app receives the new endpoint through NEW_ENDPOINT.
 */
class SubscriptionSwitcher(
    private val subscriptions: ServerSwitcher.SubscriptionStore,
    private val endpointSender: ServerSwitcher.EndpointSender,
    private val newTopic: () -> String = { UpTopic.new() },
    private val onMoved: (String, String, String) -> Unit = { _, _, _ -> }
) {
    data class Result(
        val updated: Int,
        val failed: Int,
        /** The address is not a public HTTPS server; nothing was changed. */
        val invalid: Boolean
    )

    /**
     * Moves the UnifiedPush subscriptions matching [filter] to [address].
     * Subscriptions already on that address and manual subscriptions are
     * left alone.
     */
    suspend fun switch(address: String, filter: (Subscription) -> Boolean): Result =
        UpSync.mutex.withLock { moveLocked(address, filter) }

    /**
     * The body of [switch] without taking [UpSync.mutex].
     *
     * [io.heckel.ntfy.up.BroadcastReceiver] already holds that lock while it
     * handles REGISTER, and the lock is not reentrant. Moving one instance
     * there (its server changed in the app) must reuse exactly the same
     * rules as the manual switch: new topic, old endpoint replaced, other
     * subscriptions untouched.
     */
    suspend fun moveLocked(address: String, filter: (Subscription) -> Boolean): Result {
        val normalized = ServerAddress.normalize(address)
            ?: return Result(0, 0, invalid = true)

        val targets = subscriptions.list().filter { subscription ->
            subscription.upAppId != null &&
                // C243: у подписки, созданной до права токена (C229), токена нет.
                // Такую строку всё равно переводим: приложение перерегистрируется
                // (REGISTER) и получит endpoint на новом сервере.
                subscription.baseUrl != normalized &&
                filter(subscription)
        }

        var updated = 0
        var failed = 0
        targets.forEach { subscription ->
            val appId = subscription.upAppId ?: return@forEach
            val connectorToken = subscription.upConnectorToken
            val topic = newTopic()
            val changed = subscription.copy(
                baseUrl = normalized,
                topic = topic,
                instant = true,
                lastNotificationId = null
            )
            try {
                subscriptions.update(changed)
                updated++
            } catch (_: Exception) {
                failed++
                return@forEach
            }
            if (connectorToken == null) return@forEach
            onMoved(appId, connectorToken, normalized)
            try {
                endpointSender.send(appId, connectorToken, topicUrlUp(normalized, topic))
            } catch (_: Exception) {
                // The app can recover: a repeated REGISTER returns the stored endpoint.
            }
        }

        return Result(updated, failed, invalid = false)
    }

    companion object {
        fun from(context: Context, repository: Repository): SubscriptionSwitcher {
            return SubscriptionSwitcher(
                subscriptions = object : ServerSwitcher.SubscriptionStore {
                    override suspend fun list(): List<Subscription> = repository.getSubscriptions()
                    override suspend fun update(subscription: Subscription) = repository.updateSubscription(subscription)
                },
                endpointSender = object : ServerSwitcher.EndpointSender {
                    override fun send(appId: String, connectorToken: String, endpoint: String) {
                        Distributor(context).sendEndpoint(appId, connectorToken, endpoint)
                    }
                },
                onMoved = { appId, token, address -> ServerBindings.from(context).rememberAddress(appId, token, address) }
            )
        }
    }
}
