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
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.heckel.ntfy.BuildConfig
import io.heckel.ntfy.R
import io.heckel.ntfy.update.ReleaseNotes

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
                val used = !intent.getBooleanExtra(EXTRA_UNUSED, false)
                setContentView(R.layout.screen_servers)
                bindServers(secondUsed = used)
                showServerSheet(unused = !used)
            }
            SCREEN_DELETE_CONFIRM -> {
                setContentView(R.layout.screen_servers)
                bindServers(secondUsed = true)
                showDeleteConfirm()
            }
            SCREEN_APPS_SHEET -> {
                setContentView(R.layout.screen_apps)
                bindApps()
                showAppSheet()
            }
            SCREEN_APPS_SERVER_SHEET -> {
                setContentView(R.layout.screen_apps)
                bindApps()
                showServerPicker()
            }
            SCREEN_APPS_DELETE_CONFIRM -> {
                setContentView(R.layout.screen_apps)
                bindApps()
                showAppDeleteConfirm()
            }
            SCREEN_APPS_ICONS -> {
                setContentView(R.layout.screen_apps)
                bindAppsIcons()
            }
            SCREEN_APP_NOTIFICATIONS -> {
                setContentView(R.layout.screen_app_notifications)
                bindAppNotifications(intent.getStringExtra(EXTRA_SUBTITLE))
            }
            SCREEN_UPDATE_NOTES -> {
                setContentView(R.layout.activity_update)
                bindUpdateNotes()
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

    /**
     * Родные значки приложений: у «Wynd Push» — иконка установленного пакета,
     * у «Element» — запасной общий значок (пакета на стенде нет).
     */
    private fun bindAppsIcons() {
        findViewById<TextView>(R.id.design_apps_server_address).text = STUB_SERVER
        val list = findViewById<LinearLayout>(R.id.design_apps_list)
        addApp(list, "Wynd Push", appDetail(STUB_SERVER, 1), BuildConfig.APPLICATION_ID)
        addApp(list, "Element", appDetail(STUB_SERVER, 2))
    }

    private fun addApp(
        container: LinearLayout,
        name: String,
        detail: String,
        iconPackage: String? = null
    ) {
        val row = layoutInflater.inflate(R.layout.item_app, container, false)
        row.findViewById<TextView>(R.id.design_app_name).text = name
        row.findViewById<TextView>(R.id.design_app_detail).text = detail
        val icon = row.findViewById<ImageView>(R.id.design_app_icon)
        // Родная иконка установленного приложения: PackageManager отдаёт её
        // без разрешений. Общий круглый значок с подложкой нужен только
        // запасному варианту (приложение удалено).
        val native = iconPackage?.let { pkg ->
            runCatching { packageManager.getApplicationIcon(pkg) }.getOrNull()
        }
        if (native != null) {
            icon.setImageDrawable(native)
            icon.background = null
            icon.setPadding(0, 0, 0, 0)
            icon.imageTintList = null
        }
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

    /** Базовый кадр «Серверы»: адрес по умолчанию, второй адрес, добавление. */
    private fun bindServers(secondUsed: Boolean = false) {
        val list = findViewById<LinearLayout>(R.id.design_servers_list)
        addServer(list, STUB_SERVER, usedStatus(1), isDefault = true)
        addServer(
            list, STUB_SERVER_2,
            if (secondUsed) usedStatus(2) else getString(R.string.server_row_unused),
            isDefault = false
        )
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
        content.findViewById<TextView>(R.id.server_sheet_delete_summary).text =
            if (unused) {
                getString(R.string.server_sheet_delete_summary)
            } else {
                resources.getQuantityString(
                    R.plurals.server_sheet_delete_switch, 2, 2, STUB_SERVER
                )
            }
        content.findViewById<View>(R.id.server_sheet_cancel).setOnClickListener { sheet.dismiss() }
        sheet.setContentView(content)
        sheet.show()
    }

    /**
     * Подтверждение удаления используемого сервера: приложения переезжают на
     * сервер по умолчанию. Адрес удаляемого в тексте не называем — решение
     * владельца 04.12.2026 («предложение про wynd2 убрать»).
     */
    private fun showDeleteConfirm() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.server_list_delete_title)
            .setMessage(
                resources.getQuantityString(
                    R.plurals.server_delete_used_message, 2, 2, STUB_SERVER
                )
            )
            .setPositiveButton(R.string.server_list_delete, null)
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /**
     * Лист действий приложения: «Сменить сервер» с текущим адресом в подписи.
     * Выбор сервера открывается вторым листом.
     */
    private fun showAppSheet() {
        val sheet = BottomSheetDialog(this, R.style.ThemeOverlay_Wynd_BottomSheetDialog)
        val content = layoutInflater.inflate(R.layout.app_action_sheet, null)
        content.findViewById<TextView>(R.id.app_sheet_title).text = STUB_APP_NAME
        content.findViewById<TextView>(R.id.app_sheet_current_server).text =
            getString(R.string.app_sheet_current, STUB_SERVER)
        // В кадре у приложения одна подписка; список уведомлений — объединённый.
        content.findViewById<TextView>(R.id.app_sheet_notifications_summary).text =
            resources.getQuantityString(R.plurals.app_sheet_subscriptions, 1, 1)
        content.findViewById<View>(R.id.app_sheet_notifications).setOnClickListener {
            sheet.dismiss()
        }
        content.findViewById<View>(R.id.app_sheet_change_server).setOnClickListener {
            sheet.dismiss()
            showServerPicker()
        }
        content.findViewById<View>(R.id.app_sheet_cancel).setOnClickListener { sheet.dismiss() }
        sheet.setContentView(content)
        sheet.show()
    }

    /**
     * Второй лист: выбор сервера для приложения. Текущий отмечен галочкой;
     * нажатие выбирает сервер (в предпросмотре поведение не подключено).
     */
    private fun showServerPicker() {
        val sheet = BottomSheetDialog(this, R.style.ThemeOverlay_Wynd_BottomSheetDialog)
        val content = layoutInflater.inflate(R.layout.server_pick_sheet, null)
        content.findViewById<TextView>(R.id.server_pick_title).text =
            getString(R.string.app_server_sheet_title, STUB_APP_NAME)
        val list = content.findViewById<LinearLayout>(R.id.server_pick_list)
        listOf(STUB_SERVER to true, STUB_SERVER_2 to false).forEach { (address, current) ->
            val row = layoutInflater.inflate(R.layout.item_server, list, false)
            row.findViewById<TextView>(R.id.design_server_address).text = address
            row.findViewById<View>(R.id.design_server_status).visibility = View.GONE
            setIcon(
                row.findViewById(R.id.design_server_icon),
                if (current) R.drawable.ic_wynd_check else R.drawable.ic_wynd_server,
                if (current) R.attr.colorPrimary else R.attr.colorOnSurfaceVariant
            )
            list.addView(row)
        }
        content.findViewById<View>(R.id.server_pick_cancel).setOnClickListener { sheet.dismiss() }
        sheet.setContentView(content)
        sheet.show()
    }

    /**
     * Подтверждение удаления приложения из Wynd Push: снимается подписка,
     * само приложение остаётся на телефоне. Это разные действия, и текст
     * говорит только о первом.
     */
    private fun showAppDeleteConfirm() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.app_delete_title)
            .setMessage(getString(R.string.app_delete_message, STUB_APP_NAME))
            .setPositiveButton(R.string.server_list_delete, null)
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /**
     * Экран обновления с настоящим телом релиза 0.1.4. Проверяем, что
     * заметки выпуска больше не выглядят выровненными по центру: GitHub
     * переносит строки с отступом в два пробела, ReleaseNotes его снимает.
     */
    private fun bindUpdateNotes() {
        findViewById<TextView>(R.id.update_heading).text =
            getString(R.string.update_heading, "0.1.4")
        findViewById<TextView>(R.id.update_notes).apply {
            text = ReleaseNotes.plain(STUB_UPDATE_NOTES)
            visibility = View.VISIBLE
        }
        findViewById<MaterialButton>(R.id.update_action).setText(R.string.update_download)
    }

    /**
     * Экран уведомлений приложения: объединённый список подписок.
     * Вариант подзаголовка выбирается extra `subtitle`: address, count, none.
     */
    private fun bindAppNotifications(subtitle: String?) {
        val toolbar = findViewById<MaterialToolbar>(R.id.design_notifications_toolbar)
        toolbar.title = "Wynd Push"
        toolbar.setNavigationOnClickListener { finish() }

        val subtitleView = findViewById<TextView>(R.id.design_notifications_subtitle)
        val count = resources.getQuantityString(R.plurals.app_sheet_subscriptions, 1, 1)
        when (subtitle) {
            SUBTITLE_NONE -> subtitleView.visibility = View.GONE
            SUBTITLE_COUNT -> subtitleView.text = count
            else -> subtitleView.text =
                getString(R.string.app_notifications_subtitle_address, STUB_SERVER, count)
        }

        val list = findViewById<LinearLayout>(R.id.design_notifications_list)
        addNotification(list, "Новая запись в круге", "Аня добавила запись «Наш дом»", "14:32")
        addNotification(list, "Отклик", "Боб отметил вашу запись", "13:05")
        addNotification(list, "Новый участник", "В круг «Семья» вступил гость", "вчера")
    }

    private fun addNotification(
        container: LinearLayout,
        title: String,
        text: String,
        time: String
    ) {
        val row = layoutInflater.inflate(R.layout.item_app_notification, container, false)
        row.findViewById<TextView>(R.id.design_notification_title).text = title
        row.findViewById<TextView>(R.id.design_notification_text).text = text
        row.findViewById<TextView>(R.id.design_notification_time).text = time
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
        const val SCREEN_DELETE_CONFIRM = "server-delete-confirm"
        const val SCREEN_APPS_SHEET = "apps-sheet"
        const val SCREEN_APPS_SERVER_SHEET = "apps-server-sheet"
        const val SCREEN_APPS_DELETE_CONFIRM = "app-delete-confirm"
        const val SCREEN_APPS_ICONS = "apps-icons"
        const val SCREEN_APP_NOTIFICATIONS = "app-notifications"
        const val EXTRA_SUBTITLE = "subtitle"
        const val SUBTITLE_ADDRESS = "address"
        const val SUBTITLE_COUNT = "count"
        const val SUBTITLE_NONE = "none"
        const val SCREEN_UPDATE_NOTES = "update-notes"
        const val EXTRA_UNUSED = "unused"

        // Подставные данные для кадров: настоящих подписок в предпросмотре нет.
        private const val STUB_SERVER = "push.wynd.mixfed.ru"
        private const val STUB_SERVER_2 = "push.wynd2.mixfed.ru"
        private const val STUB_APP_NAME = "Wynd"
        private const val STUB_APP_NAME_2 = "Element"
        private const val STUB_UPDATE_VERSION = "0.1.5"

        // Настоящее тело релиза 0.1.4: строки перенесены с отступом в два
        // пробела; ReleaseNotes снимает отступ — это и проверяет кадр.
        private const val STUB_UPDATE_NOTES =
            "- Приложение больше не называет себя ntfy: в «Настройках» и в «О программе»\n" +
                "  оно везде «Wynd Push» — строка версии, описание UnifiedPush, будильники\n" +
                "  и предупреждения о сервере.\n\n" +
                "Устанавливать нужно **`wynd-push.apk`**. Файл `wynd-push-unsigned.apk` — " +
                "тот же APK до подписи, для проверки удостоверения сборки; установить его нельзя."
    }
}