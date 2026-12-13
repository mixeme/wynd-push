package io.heckel.ntfy.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.heckel.ntfy.R
import io.heckel.ntfy.ui.UpdateActivity
import io.heckel.ntfy.util.Log
import io.heckel.ntfy.util.isDarkThemeOn

object UpdateNotifier {
    private const val CHANNEL_ID = "updates"
    private const val CHANNEL_NAME = "Обновления"
    private const val NOTIFICATION_ID = 1001

    fun notifyIfNew(context: Context, release: ReleaseInfo) {
        val store = UpdateStore(context)
        if (store.lastNotifiedVersionCode() == release.versionCode) return
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return

        // Показываем системный пуш только если приложение не на переднем плане.
        if ((context.applicationContext as? io.heckel.ntfy.app.Application)?.isForeground == true) {
            return
        }

        createChannel(context)
        val intent = Intent(context, UpdateActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_announcement_orange_24dp)
            .setContentTitle("Wynd Push ${release.version}")
            .setContentText("Вышла новая версия. Нажмите, чтобы обновить.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            store.markNotified(release.versionCode)
        } catch (e: SecurityException) {
            Log.w("UpdateNotifier", "Notification permission denied", e)
        }
    }

    private fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_HIGH
            )
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }
}
