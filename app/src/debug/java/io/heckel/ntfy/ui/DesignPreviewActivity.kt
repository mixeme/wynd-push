package io.heckel.ntfy.ui

import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.AttrRes
import androidx.annotation.DrawableRes
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.view.WindowInsetsControllerCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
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
        // Тёмная тема для кадров: предпросмотр следует системной теме, но на
        // части прошивок системного переключателя нет. Extra делает тему
        // независимой от устройства.
        if (intent.getStringExtra(EXTRA_THEME) == THEME_DARK) {
            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
        } else {
            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        }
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
            SCREEN_APPS_EMPTY -> {
                setContentView(R.layout.screen_apps)
                bindAppsEmpty(noServer = true)
            }
            SCREEN_APPS_EMPTY_SERVER -> {
                setContentView(R.layout.screen_apps)
                bindAppsEmpty(noServer = false)
            }
            SCREEN_APPS_MULTI -> {
                setContentView(R.layout.screen_apps)
                bindAppsMulti()
            }
            SCREEN_APPS_PROBLEM -> {
                setContentView(R.layout.screen_apps)
                bindApps()
                findViewById<View>(R.id.design_apps_problem).visibility = View.VISIBLE
            }
            SCREEN_APPS_UPDATE -> {
                setContentView(R.layout.screen_apps)
                bindApps()
                showUpdateBanner()
            }
            SCREEN_CONFIRM_ENSURE -> {
                setContentView(R.layout.activity_server_confirm)
                bindConfirm(activate = false)
            }
            SCREEN_CONFIRM_ACTIVATE -> {
                setContentView(R.layout.activity_server_confirm)
                bindConfirm(activate = true)
            }
            SCREEN_ADD_SERVER -> setContentView(R.layout.screen_add_server)
            SCREEN_SERVERS_SHEET -> {
                setContentView(R.layout.screen_servers)
                bindServers()
                showServerSheet(unused = intent.getBooleanExtra(EXTRA_UNUSED, false))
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

    /**
     * Пустые состояния: сервера нет совсем или сервер есть, а приложений нет.
     * Разница только в строке сервера; список скрыт, показано объяснение.
     */
    private fun bindAppsEmpty(noServer: Boolean) {
        val label = findViewById<TextView>(R.id.design_apps_server_label)
        val address = findViewById<TextView>(R.id.design_apps_server_address)
        if (noServer) {
            label.text = getString(R.string.main_server_not_set)
            address.text = getString(R.string.main_server_choose)
            address.setTextColor(
                MaterialColors.getColor(address, R.attr.colorPrimary, Color.BLACK)
            )
        } else {
            address.text = STUB_SERVER
        }
        findViewById<View>(R.id.design_apps_list).visibility = View.GONE
        findViewById<View>(R.id.design_apps_empty).visibility = View.VISIBLE
        // В пустом состоянии два блока текста: заголовок и объединённый абзац.
        // Отдельный футер здесь дублировал бы вторую половину абзаца.
        findViewById<View>(R.id.design_apps_footer).visibility = View.GONE
    }

    /** Два приложения на разных серверах: видимая многосерверность. */
    private fun bindAppsMulti() {
        findViewById<TextView>(R.id.design_apps_server_address).text = STUB_SERVER
        val list = findViewById<LinearLayout>(R.id.design_apps_list)
        addApp(list, STUB_APP_NAME, appDetail(STUB_SERVER, subscriptions = 1))
        addApp(list, STUB_APP_NAME_2, appDetail(STUB_SERVER_2, subscriptions = 2))
    }

    /** Баннер обновления: версия подставная, как в кадрах 30.11. */
    private fun showUpdateBanner() {
        findViewById<TextView>(R.id.design_apps_update_text).text =
            getString(R.string.main_banner_update_text, STUB_UPDATE_VERSION)
        findViewById<View>(R.id.design_apps_update).visibility = View.VISIBLE
    }

    /**
     * Подтверждения ENSURE/ACTIVATE. Это настоящий экран приложения
     * (`activity_server_confirm`); в предпросмотре подставлены адрес и новые
     * тексты. Предупреждение о перерегистрации скрыто: в модели с несколькими
     * серверами ACTIVATE относится к приложению-вызывающему.
     */
    private fun bindConfirm(activate: Boolean) {
        findViewById<TextView>(R.id.server_confirm_address).text = STUB_SERVER
        findViewById<TextView>(R.id.server_confirm_heading).setText(
            if (activate) R.string.server_confirm_activate_heading
            else R.string.server_confirm_ensure_heading
        )
        findViewById<TextView>(R.id.server_confirm_text).setText(
            if (activate) R.string.server_confirm_activate_text_app
            else R.string.server_confirm_ensure_text
        )
        findViewById<TextView>(R.id.server_confirm_warning).visibility = View.GONE
        findViewById<MaterialButton>(R.id.server_confirm_action).setText(
            if (activate) R.string.server_confirm_activate_button
            else R.string.server_confirm_ensure_button
        )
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

    /**
     * Лист действий сервера — решение владельца 04.12.2026: открывается
     * нажатием по строке, отдельная строка «Отмена», «Удалить» красным,
     * у сервера по умолчанию листа нет.
     *
     * Кадр показывает два состояния: неиспользуемый адрес (обе строки) и
     * используемый (только «Сделать сервером по умолчанию»). Строка
     * «Удалить» есть только у неиспользуемого — удаление другого сервера
     * сломало бы доставку приложений, которые им пользуются.
     */
    private fun showServerSheet(unused: Boolean) {
        val sheet = BottomSheetDialog(this, R.style.ThemeOverlay_Wynd_BottomSheetDialog)
        val content = layoutInflater.inflate(R.layout.server_action_sheet, null)
        content.findViewById<TextView>(R.id.server_sheet_title).text = STUB_SERVER_2
        if (!unused) {
            content.findViewById<View>(R.id.server_sheet_delete).visibility = View.GONE
        }
        content.findViewById<View>(R.id.server_sheet_cancel).setOnClickListener { sheet.dismiss() }
        sheet.setContentView(content)
        sheet.show()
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
     * Системные полосы по теме. На бумаге — тёмные значки, в тёмной теме —
     * светлые; цвет берём из атрибута, чтобы ночные ресурсы учитывались.
     */
    private fun applySystemBars() {
        val background = MaterialColors.getColor(
            window.decorView, android.R.attr.colorBackground, Color.TRANSPARENT
        )
        window.statusBarColor = background
        window.navigationBarColor = background
        val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }

    companion object {
        const val EXTRA_SCREEN = "screen"
        const val EXTRA_THEME = "theme"
        const val THEME_DARK = "dark"
        const val SCREEN_APPS = "apps"
        const val SCREEN_SERVERS = "servers"
        const val SCREEN_SETTINGS = "settings"
        const val SCREEN_APPS_EMPTY = "apps-empty"
        const val SCREEN_APPS_EMPTY_SERVER = "apps-empty-server"
        const val SCREEN_APPS_MULTI = "apps-multi"
        const val SCREEN_APPS_PROBLEM = "apps-problem"
        const val SCREEN_APPS_UPDATE = "apps-update"
        const val SCREEN_CONFIRM_ENSURE = "confirm-ensure"
        const val SCREEN_CONFIRM_ACTIVATE = "confirm-activate"
        const val SCREEN_ADD_SERVER = "add-server"
        const val SCREEN_SERVERS_SHEET = "servers-sheet"
        const val EXTRA_UNUSED = "unused"

        // Подставные данные для кадров: настоящих подписок в предпросмотре нет.
        private const val STUB_SERVER = "push.wynd.mixfed.ru"
        private const val STUB_SERVER_2 = "push.wynd2.mixfed.ru"
        private const val STUB_APP_NAME = "Wynd"
        private const val STUB_APP_NAME_2 = "Element"
        private const val STUB_UPDATE_VERSION = "0.1.5"
    }
}