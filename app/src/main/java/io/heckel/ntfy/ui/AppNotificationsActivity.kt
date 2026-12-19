package io.heckel.ntfy.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.appbar.MaterialToolbar
import io.heckel.ntfy.R
import io.heckel.ntfy.app.Application
import io.heckel.ntfy.db.Notification
import io.heckel.ntfy.db.Repository
import io.heckel.ntfy.db.Subscription
import io.heckel.ntfy.msg.SignalText
import io.heckel.ntfy.util.Log
import io.heckel.ntfy.util.decodeMessage
import io.heckel.ntfy.util.formatNotificationTime
import io.heckel.ntfy.util.shortUrl
import kotlinx.coroutines.launch

/**
 * Уведомления приложения (решение владельца 05.12.2026).
 *
 * Показывается из листа приложения на «Приложениях» — один объединённый
 * список всех подписок приложения, по времени, без групп и без действий:
 * переход в подробности уведомления и удаление — отдельным решением позже.
 * Сервер в строке виден только при нескольких серверах: при одном адресе
 * он повторял бы подзаголовок.
 *
 * Экран — настоящая активность, а не предпросмотр: данные берутся из Room
 * по пакету приложения (`subscription.upAppId`) и обновляются подпиской на
 * LiveData, поэтому новые уведомления появляются без перезахода.
 */
class AppNotificationsActivity : AppCompatActivity() {
    private lateinit var repository: Repository
    private lateinit var toolbar: MaterialToolbar
    private lateinit var subtitle: TextView
    private lateinit var list: LinearLayout
    private lateinit var empty: View
    private var appId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.screen_app_notifications)

        Log.init(this) // Init logs in all entry points
        repository = (application as Application).repository
        WyndBars.apply(this)

        toolbar = findViewById(R.id.design_notifications_toolbar)
        toolbar.setNavigationOnClickListener { finish() }
        subtitle = findViewById(R.id.design_notifications_subtitle)
        list = findViewById(R.id.design_notifications_list)
        empty = findViewById(R.id.design_notifications_empty)

        // Без пакета экран бессмысленен: открывать его можно только из листа
        // приложения, где пакет известен.
        appId = intent.getStringExtra(EXTRA_APP_ID)
        val app = appId
        if (app.isNullOrBlank()) {
            finish()
            return
        }
        toolbar.title = appLabel(app)

        lifecycleScope.launch {
            // Подписки приложения — единственная связь между пакетом и
            // уведомлениями: у ntfy нет отдельного «приложения», есть темы
            // с upAppId.
            val subscriptions = repository.getSubscriptions().filter { it.upAppId == app }
            bindSubtitle(subscriptions)
            if (subscriptions.isEmpty()) {
                showEmpty(true)
                return@launch
            }
            repository.getNotificationsLiveData(subscriptions.map { it.id }).observe(this@AppNotificationsActivity) {
                bindNotifications(it, subscriptions)
            }
        }
    }

    /** «push.wynd.mixfed.ru · 1 подписка» — адрес (адреса) и число подписок. */
    private fun bindSubtitle(subscriptions: List<Subscription>) {
        val count = subscriptions.size
        val countText = resources.getQuantityString(R.plurals.app_sheet_subscriptions, count, count)
        val servers = subscriptions.map { it.baseUrl }.distinct().joinToString(", ") { shortUrl(it) }
        subtitle.text = getString(R.string.app_notifications_subtitle_address, servers, countText)
        subtitle.visibility = View.VISIBLE
    }

    private fun bindNotifications(notifications: List<Notification>, subscriptions: List<Subscription>) {
        val multipleServers = subscriptions.map { it.baseUrl }.distinct().size > 1
        val byId = subscriptions.associateBy { it.id }

        list.removeAllViews()
        showEmpty(notifications.isEmpty())
        notifications.forEach { notification ->
            val row = layoutInflater.inflate(R.layout.item_app_notification, list, false)
            val title = row.findViewById<TextView>(R.id.design_notification_title)
            val text = row.findViewById<TextView>(R.id.design_notification_text)
            val server = row.findViewById<TextView>(R.id.design_notification_server)
            val time = row.findViewById<TextView>(R.id.design_notification_time)
            val icon = row.findViewById<ImageView>(R.id.design_notification_icon)

            // UnifiedPush-сигнал приходит байтовым телом (base64): внутри —
            // JSON с title/body. Показываем расшифрованные поля, иначе в
            // списке виден сырой base64-блоб (C231). Шифротекст без
            // расшифровки скрываем заглушкой (C241*).
            val decoded = decodeMessage(notification)
            val placeholder = getString(R.string.notification_ciphertext_placeholder)
            val (shownTitle, shownBody) = SignalText.display(notification.title, notification.message, decoded, placeholder)
            title.text = shownTitle.ifBlank { shownBody }
            text.text = if (shownTitle.isBlank()) "" else shownBody
            text.visibility = if (text.text.isBlank()) View.GONE else View.VISIBLE

            time.text = formatNotificationTime(this, notification.timestamp)

            val subscription = byId[notification.subscriptionId]
            if (multipleServers && subscription != null) {
                server.text = shortUrl(subscription.baseUrl)
                server.visibility = View.VISIBLE
            } else {
                server.visibility = View.GONE
            }

            // У всех строк один и тот же нейтральный колокол: значок
            // приложения уже стоит в заголовке экрана, а значок уведомления
            // из ntfy может быть произвольной картинкой.
            icon.setImageResource(R.drawable.ic_notifications_white_24dp)
            list.addView(row)
        }
    }

    private fun showEmpty(show: Boolean) {
        list.visibility = if (show) View.GONE else View.VISIBLE
        empty.visibility = if (show) View.VISIBLE else View.GONE
    }

    /** Имя приложения из пакета; для удалённого приложения остаётся сам пакет. */
    private fun appLabel(appId: String): String {
        return try {
            packageManager.getApplicationInfo(appId, 0).loadLabel(packageManager).toString().ifBlank { appId }
        } catch (_: Exception) {
            appId
        }
    }

    companion object {
        private const val EXTRA_APP_ID = "io.heckel.ntfy.extra.APP_ID"

        fun intent(context: Context, appId: String): Intent {
            return Intent(context, AppNotificationsActivity::class.java)
                .putExtra(EXTRA_APP_ID, appId)
        }
    }
}