package io.heckel.ntfy.app

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import io.heckel.ntfy.BuildConfig
import io.heckel.ntfy.db.Repository
import io.heckel.ntfy.servers.KnownServers
import io.heckel.ntfy.service.SubscriberServiceManager
import io.heckel.ntfy.update.UpdateCheckWorker
import io.heckel.ntfy.update.UpdateChecker
import io.heckel.ntfy.update.UpdateStore
import io.heckel.ntfy.update.UpdateNotifier
import io.heckel.ntfy.update.UpdateThrottle
import io.heckel.ntfy.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class Application : Application() {
    val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile var foregroundActivities: Int = 0
    val isForeground: Boolean get() = foregroundActivities > 0

    val repository by lazy {
        val repository = Repository.getInstance(applicationContext)
        if (repository.getRecordLogs()) {
            Log.setRecord(true)
        }
        repository
    }

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(a: android.app.Activity, b: android.os.Bundle?) {}
            override fun onActivityStarted(a: android.app.Activity) { foregroundActivities++ }
            override fun onActivityResumed(a: android.app.Activity) {}
            override fun onActivityPaused(a: android.app.Activity) {}
            override fun onActivityStopped(a: android.app.Activity) { if (foregroundActivities > 0) foregroundActivities-- }
            override fun onActivitySaveInstanceState(a: android.app.Activity, b: android.os.Bundle) {}
            override fun onActivityDestroyed(a: android.app.Activity) {}
        })
        registerNetworkCallback()
        ioScope.launch {
            // Migrate servers that existed before the known-address list.
            val known = KnownServers.from(this@Application)
            repository.getSubscriptions().forEach { known.ensure(it.baseUrl) }
        }
        // The GitHub build updates itself; the Play build updates through the store.
        if (BuildConfig.FLAVOR == "standard") {
            scheduleUpdateCheck(UpdateThrottle.BACKGROUND_INTERVAL_MILLIS)
            // C230: доставщик живёт резидентно, поэтому разовую проверку при
            // старте дополняем периодической через WorkManager — она переживёт
            // и смерть процесса, и doze.
            UpdateCheckWorker.schedule(this)
        }
    }

    /**
     * Проверить GitHub на новую версию, если с прошлой проверки прошло не
     * меньше [intervalMillis]. Вызывается при старте процесса (C230: пока
     * проверка была только здесь, резидентный доставщик не замечал новых
     * выпусков, пока его не перезапустишь) и из главного экрана при
     * возврате (не чаще раза в час).
     */
    fun scheduleUpdateCheck(intervalMillis: Long) {
        ioScope.launch {
            val now = System.currentTimeMillis()
            val prefs = getSharedPreferences(PREFS_UPDATES, MODE_PRIVATE)
            val last = prefs.getLong(PREF_LAST_CHECK, 0)
            if (!UpdateThrottle.shouldCheck(last, now, intervalMillis)) return@launch
            val store = UpdateStore(this@Application)
            try {
                // C204: найденный выпуск сохраняем, а отсутствие нового —
                // очищаем. Иначе после установки в store остаётся прежнее
                // предложение, и баннер «Вышла версия» висит вечно.
                val release = UpdateChecker.check()
                prefs.edit().putLong(PREF_LAST_CHECK, System.currentTimeMillis()).apply()
                if (release != null) {
                    store.save(release)
                    if (BuildConfig.FLAVOR == "standard") UpdateNotifier.notifyIfNew(this@Application, release)
                } else store.clear()
            } catch (error: Exception) {
                Log.d(TAG, "Update check skipped: ${error.message}")
            }
        }
    }

    private fun registerNetworkCallback() {
        val connectivityManager = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        connectivityManager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            // If there's already a default network at registration time, registerDefaultNetworkCallback
            // will deliver an initial onAvailable for it. That's not a real transition, so skip the
            // first onAvailable in that case to avoid a spurious reconnect on every cold start.
            private var skipInitialAvailable = connectivityManager.activeNetwork != null

            override fun onAvailable(network: Network) {
                if (skipInitialAvailable) {
                    skipInitialAvailable = false
                    Log.d(TAG, "Skipping initial onAvailable for pre-existing default network ($network)")
                    return
                }
                // Force reconnect of all WebSocket/JSON connections so they're rebound to the new
                // default network. This catches Wi-Fi <-> cellular handoffs and similar transitions
                // where the underlying socket is bound to a network that's no longer the default.
                // Without this, broken connections would only be detected via the (potentially
                // long) ping/pong timeout.
                Log.i(TAG, "Default network available ($network); forcing reconnect of all connections")
                ioScope.launch {
                    repository.getSubscriptions()
                        .map { it.baseUrl }
                        .distinct()
                        .forEach { repository.incrementConnectionForceReconnectVersion(it) }
                    SubscriberServiceManager.refresh(this@Application)
                }
            }
            override fun onLost(network: Network) {
                // Once we've observed a loss, any subsequent onAvailable is a real transition.
                skipInitialAvailable = false
                Log.i(TAG, "Default network lost ($network); refreshing subscriber service")
                SubscriberServiceManager.refresh(this@Application)
            }
        })
    }

    companion object {
        private const val TAG = "NtfyApplication"
        const val PREFS_UPDATES = "Update"
        const val PREF_LAST_CHECK = "lastCheckMillis"
    }
}
