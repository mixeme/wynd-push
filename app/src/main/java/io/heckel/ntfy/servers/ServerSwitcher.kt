package io.heckel.ntfy.servers

import android.content.Context
import io.heckel.ntfy.db.Repository
import io.heckel.ntfy.db.Subscription
import io.heckel.ntfy.service.SubscriberServiceManager
import io.heckel.ntfy.up.Distributor
import io.heckel.ntfy.up.UpSync
import io.heckel.ntfy.up.UpTopic
import io.heckel.ntfy.util.topicUrlUp
import kotlinx.coroutines.sync.withLock

/**
 * Switches the active push server and re-registers every UnifiedPush
 * subscription with its app.
 *
 * Manual ntfy subscriptions keep their server: they belong to a specific
 * server, while UnifiedPush endpoints are issued by this deliverer and must
 * follow the active server. The new endpoint goes to the app through the
 * distributor; the old topic is left on the old server without a subscriber.
 */
class ServerSwitcher(
    private val subscriptions: SubscriptionStore,
    private val knownServers: KnownServers,
    private val endpointSender: EndpointSender,
    private val onSubscriptionsChanged: () -> Unit,
    private val newTopic: () -> String = { UpTopic.new() }
) {
    interface SubscriptionStore {
        suspend fun list(): List<Subscription>
        suspend fun update(subscription: Subscription)
    }

    interface EndpointSender {
        fun send(appId: String, connectorToken: String, endpoint: String)
    }

    data class Result(
        val active: String?,
        val previous: String?,
        val updated: Int,
        val failed: Int,
        val error: Error?
    )

    enum class Error {
        INVALID_ADDRESS,
        PARTIAL
    }

    suspend fun activate(address: String): Result = UpSync.mutex.withLock {
        activateLocked(address)
    }

    private suspend fun activateLocked(address: String): Result {
        val normalized = ServerAddress.normalize(address)
            ?: return Result(knownServers.active(), null, 0, 0, Error.INVALID_ADDRESS)

        val previous = knownServers.active()
        if (previous == normalized) {
            return Result(normalized, previous, 0, 0, null)
        }

        val targets = subscriptions.list().filter { subscription ->
            subscription.upAppId != null &&
                subscription.upConnectorToken != null &&
                subscription.baseUrl != normalized
        }

        var updated = 0
        var failed = 0
        targets.forEach { subscription ->
            val appId = subscription.upAppId ?: return@forEach
            val connectorToken = subscription.upConnectorToken ?: return@forEach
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
            try {
                endpointSender.send(appId, connectorToken, topicUrlUp(normalized, topic))
            } catch (_: Exception) {
                // The app can recover: a repeated REGISTER returns the stored endpoint.
            }
        }

        if (failed == 0) {
            knownServers.activate(normalized)
            if (updated > 0) {
                onSubscriptionsChanged()
            }
        }

        return Result(
            active = knownServers.active(),
            previous = previous,
            updated = updated,
            failed = failed,
            error = if (failed == 0) null else Error.PARTIAL
        )
    }

    companion object {
        fun from(context: Context, repository: Repository): ServerSwitcher {
            return ServerSwitcher(
                subscriptions = object : SubscriptionStore {
                    override suspend fun list(): List<Subscription> = repository.getSubscriptions()
                    override suspend fun update(subscription: Subscription) {
                        repository.updateSubscription(subscription)
                        val appId = subscription.upAppId
                        val token = subscription.upConnectorToken
                        if (appId != null && token != null) {
                            ServerBindings.from(context).rememberAddress(appId, token, subscription.baseUrl)
                        }
                    }
                },
                knownServers = KnownServers.from(context),
                endpointSender = object : EndpointSender {
                    override fun send(appId: String, connectorToken: String, endpoint: String) {
                        Distributor(context).sendEndpoint(appId, connectorToken, endpoint)
                    }
                },
                onSubscriptionsChanged = { SubscriberServiceManager.refresh(context) }
            )
        }
    }
}
