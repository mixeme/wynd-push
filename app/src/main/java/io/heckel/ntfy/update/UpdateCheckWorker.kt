package io.heckel.ntfy.update

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.heckel.ntfy.app.Application
import io.heckel.ntfy.util.Log
import java.util.concurrent.TimeUnit

/**
 * Периодическая проверка обновления (C230).
 *
 * Раньше GitHub спрашивали один раз в `Application.onCreate`; резидентный
 * доставщик неделями не перезапускался и новых выпусков не замечал.
 * WorkManager переживает и смерть процесса, и doze, и не требует, чтобы
 * приложение было открыто.
 */
class UpdateCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? Application ?: return Result.failure()
        val store = UpdateStore(app)
        return try {
            val release = UpdateChecker.check()
            if (release != null) { store.save(release); if (io.heckel.ntfy.BuildConfig.FLAVOR == "standard") UpdateNotifier.notifyIfNew(applicationContext, release) } else store.clear()
            Result.success()
        } catch (error: Exception) {
            Log.d(TAG, "Periodic update check skipped: ${error.message}")
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "WyndPushUpdate"
        private const val WORK_NAME = "update-check"

        /** Поставить периодическую проверку; повторный вызов не плодит копий. */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(
                UpdateThrottle.BACKGROUND_INTERVAL_MILLIS, TimeUnit.MILLISECONDS
            ).setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            ).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request
            )
        }
    }
}
