package io.heckel.ntfy.ui

import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.AttrRes
import androidx.annotation.DrawableRes
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.google.android.material.color.MaterialColors
import io.heckel.ntfy.BuildConfig
import io.heckel.ntfy.R

/**
 * Предпросмотр базовых экранов редизайна (только debug-сборка).
 *
 * Зачем отдельная активность: базовые кадры нужно снять до того, как
 * поведение многосерверности реализовано. Активность раздувает те же
 * layout-файлы, которые пойдут в настоящие экраны (`screen_apps`,
 * `screen_servers`, `screen_settings`), и подставляет данные. Это настоящий
 * рендер приложения, а не эскиз; в release-сборку активность не входит.
 *
 * Запуск:
 *   adb shell am start -n mixeme.wynd.push.debug/io.heckel.ntfy.ui.DesignPreviewActivity \
 *       --es screen apps|servers|settings
 */
class DesignPreviewActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        when (intent.getStringExtra(EXTRA_SCREEN)) {
            SCREEN_SERVERS -> {
                setContentView(R.layout.screen_servers)
                bindServers()
            }
            SCREEN_SETTINGS -> {
                setContentView(R.layout.screen_settings)
                bindSettings()
            }
            else -> {
                setContentView(R.layout.screen_apps)
                bindApps()
            }
        }
        applySystemBars()
    }

    /** Базовый кадр главного экрана: один сервер по умолчанию и одно приложение. */
    private fun bindApps() {
        findViewById<TextView>(R.id.design_apps_server_address).text = STUB_SERVER
        val list = findViewById<LinearLayout>(R.id.design_apps_list)
        addApp(list, STUB_APP_NAME, appDetail(STUB_SERVER, subscriptions = 1))
    }

    private fun addApp(container: LinearLayout, name: String, detail: String) {
        val row = layoutInflater.inflate(R.layout.item_app, container, false)
        row.findViewById<TextView>(R.id.design_app_name).text = name
        row.findViewById<TextView>(R.id.design_app_detail).text = detail
        container.addView(row)
    }

    /** «push.wynd.mixfed.ru · 1 подписка» — сервер и число подписок приложения. */
    private fun appDetail(server: String, subscriptions: Int): String {
        val count = resources.getQuantityString(
            R.plurals.apps_subscriptions, subscriptions, subscriptions
        )
        return getString(R.string.apps_item_detail, server, count)
    }

    /** Базовый кадр «Серверы»: адрес по умолчанию, неиспользуемый адрес, добавление. */
    private fun bindServers() {
        val list = findViewById<LinearLayout>(R.id.design_servers_list)
        addServer(list, STUB_SERVER, usedStatus(1), isDefault = true)
        addServer(list, STUB_SERVER_2, getString(R.string.server_row_unused), isDefault = false)
        addAddServer(list)
    }

    /**
     * «используется: 1 приложение». Слово «по умолчанию» не дублируем:
     * его показывает галочка, а вторая строка должна помещаться в одну.
     */
    private fun usedStatus(apps: Int): String =
        resources.getQuantityString(R.plurals.server_used_apps, apps, apps)

    private fun addServer(
        container: LinearLayout,
        address: String,
        status: String,
        isDefault: Boolean
    ) {
        val row = layoutInflater.inflate(R.layout.item_server, container, false)
        row.findViewById<TextView>(R.id.design_server_address).text = address
        row.findViewById<TextView>(R.id.design_server_status).text = status
        setIcon(
            row.findViewById(R.id.design_server_icon),
            if (isDefault) R.drawable.ic_wynd_check else R.drawable.ic_wynd_server,
            if (isDefault) R.attr.colorPrimary else R.attr.colorOnSurfaceVariant
        )
        container.addView(row)
    }

    private fun addAddServer(container: LinearLayout) {
        val row = layoutInflater.inflate(R.layout.item_server, container, false)
        val title = row.findViewById<TextView>(R.id.design_server_address)
        title.text = getString(R.string.server_list_add_title)
        title.setTextColor(MaterialColors.getColor(row, R.attr.colorPrimary, Color.BLACK))
        row.findViewById<TextView>(R.id.design_server_status).visibility = View.GONE
        setIcon(row.findViewById(R.id.design_server_icon), R.drawable.ic_wynd_plus, R.attr.colorPrimary)
        container.addView(row)
    }

    /** Базовый кадр настроек: три раздела и живые подписи. */
    private fun bindSettings() {
        findViewById<TextView>(R.id.design_settings_servers_summary).text =
            resources.getQuantityString(
                R.plurals.settings_servers_summary, 1, 1, STUB_SERVER
            )
        findViewById<TextView>(R.id.design_settings_version_summary).text =
            BuildConfig.VERSION_NAME
    }

    /** Значок Wynd (линия 1.6) с цветом темы, как в утверждённых кадрах 29.11. */
    private fun setIcon(view: View, @DrawableRes res: Int, @AttrRes colorAttr: Int) {
        val image = view as ImageView
        val drawable = AppCompatResources.getDrawable(view.context, res)?.mutate() ?: return
        drawable.setTint(MaterialColors.getColor(view, colorAttr, Color.BLACK))
        image.setImageDrawable(drawable)
    }

    /**
     * Светлые системные полосы на бумаге. Настоящие экраны делают то же через
     * Colors.statusBarNormal; здесь достаточно базового светлого состояния.
     */
    private fun applySystemBars() {
        val background = ContextCompat.getColor(this, R.color.md_theme_background)
        window.statusBarColor = background
        window.navigationBarColor = background
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
    }

    companion object {
        const val EXTRA_SCREEN = "screen"
        const val SCREEN_APPS = "apps"
        const val SCREEN_SERVERS = "servers"
        const val SCREEN_SETTINGS = "settings"

        // Подставные данные для кадров: настоящих подписок в предпросмотре нет.
        private const val STUB_SERVER = "push.wynd.mixfed.ru"
        private const val STUB_SERVER_2 = "push.wynd2.mixfed.ru"
        private const val STUB_APP_NAME = "Wynd"
    }
}