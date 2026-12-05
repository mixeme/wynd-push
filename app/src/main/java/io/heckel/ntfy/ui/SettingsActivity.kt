package io.heckel.ntfy.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.heckel.ntfy.BuildConfig
import io.heckel.ntfy.R
import io.heckel.ntfy.db.Repository
import io.heckel.ntfy.servers.KnownServers
import io.heckel.ntfy.update.ReleaseNotes
import io.heckel.ntfy.util.Log
import io.heckel.ntfy.util.copyToClipboard
import io.heckel.ntfy.util.formatDateShort
import io.heckel.ntfy.util.shortUrl

/**
 * Настройки после редизайна (03.12.2026).
 *
 * Три раздела: доставка (серверы и отключение уведомлений), внешний вид
 * (тема) и «О приложении». Приоритеты, вложения, автоудаление, канал,
 * пользователи, язык, резервные копии и «Дополнительно» убраны вместе
 * с наследием ntfy.
 */
class SettingsActivity : AppCompatActivity(), NotificationFragment.NotificationSettingsListener {
    private lateinit var repository: Repository
    private lateinit var knownServers: KnownServers
    private lateinit var serversSummary: TextView
    private lateinit var muteSummary: TextView
    private lateinit var themeSummary: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.screen_settings)

        Log.init(this)
        Log.d(TAG, "Create $this")

        repository = Repository.getInstance(this)
        knownServers = KnownServers.from(this)

        WyndBars.apply(this)
        findViewById<MaterialToolbar>(R.id.design_settings_toolbar).setNavigationOnClickListener { finish() }

        serversSummary = findViewById(R.id.design_settings_servers_summary)
        muteSummary = findViewById(R.id.design_settings_mute_summary)
        themeSummary = findViewById(R.id.design_settings_theme_summary)

        findViewById<View>(R.id.design_settings_servers_row).setOnClickListener {
            startActivity(Intent(this, ServersActivity::class.java))
        }
        findViewById<View>(R.id.design_settings_mute_row).setOnClickListener { onMuteClick() }
        findViewById<View>(R.id.design_settings_theme_row).setOnClickListener { chooseTheme() }
        findViewById<View>(R.id.design_settings_version_row).setOnClickListener {
            copyToClipboard(this, "Wynd Push version", versionText())
        }
        findViewById<View>(R.id.design_settings_whats_new_row).setOnClickListener { showWhatsNew() }
        findViewById<View>(R.id.design_settings_license_row).setOnClickListener { showLicense() }
    }

    override fun onResume() {
        super.onResume()
        bind()
    }

    private fun versionText(): String =
        getString(R.string.settings_about_version_format, BuildConfig.VERSION_NAME, BuildConfig.FLAVOR)

    /** Живые подписи строк: серверы, состояние уведомлений, тема и версия. */
    private fun bind() {
        val addresses = knownServers.list()
        val default = knownServers.active()
        serversSummary.text = if (default == null) {
            getString(R.string.main_server_not_set)
        } else {
            resources.getQuantityString(
                R.plurals.settings_servers_summary, addresses.size, addresses.size, shortUrl(default)
            )
        }
        muteSummary.text = when (val mutedUntil = repository.getGlobalMutedUntil()) {
            Repository.MUTED_UNTIL_SHOW_ALL -> getString(R.string.settings_notifications_muted_until_show_all)
            Repository.MUTED_UNTIL_FOREVER -> getString(R.string.settings_notifications_muted_until_forever)
            else -> getString(R.string.settings_notifications_muted_until_x, formatDateShort(mutedUntil))
        }
        themeSummary.text = getString(
            when (repository.getDarkMode()) {
                AppCompatDelegate.MODE_NIGHT_NO -> R.string.settings_theme_light
                AppCompatDelegate.MODE_NIGHT_YES -> R.string.settings_theme_dark
                else -> R.string.settings_theme_system
            }
        )
        findViewById<TextView>(R.id.design_settings_version_summary).text = versionText()
    }

    /** Пока уведомления показываются — выбор срока отключения; иначе возвращаем их. */
    private fun onMuteClick() {
        if (repository.getGlobalMutedUntil() == Repository.MUTED_UNTIL_SHOW_ALL) {
            NotificationFragment().show(supportFragmentManager, NotificationFragment.TAG)
        } else {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.settings_notifications_muted_until_title)
                .setMessage(muteSummary.text)
                .setPositiveButton(R.string.notification_dialog_show_all) { _, _ ->
                    onNotificationMutedUntilChanged(Repository.MUTED_UNTIL_SHOW_ALL)
                }
                .setNegativeButton(R.string.server_confirm_cancel, null)
                .show()
        }
    }

    private fun chooseTheme() {
        val modes = listOf(
            AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
            AppCompatDelegate.MODE_NIGHT_NO,
            AppCompatDelegate.MODE_NIGHT_YES
        )
        val labels = listOf(
            R.string.settings_theme_system,
            R.string.settings_theme_light,
            R.string.settings_theme_dark
        )
        val checked = modes.indexOf(repository.getDarkMode()).coerceAtLeast(0)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.settings_theme_title)
            .setSingleChoiceItems(labels.map { getString(it) }.toTypedArray(), checked) { dialog, which ->
                applyTheme(modes[which])
                dialog.dismiss()
            }
            .setNegativeButton(R.string.server_confirm_cancel, null)
            .show()
    }

    private fun applyTheme(mode: Int) {
        repository.setDarkMode(mode)
        AppCompatDelegate.setDefaultNightMode(mode)
        bind()
    }

    /** Заметки установленной версии — тот же файл, что уходит в описание выпуска. */
    private fun showWhatsNew() {
        try {
            val notes = assets.open(WHATSNEW_ASSET).bufferedReader().use { it.readText() }
            val version = BuildConfig.VERSION_NAME.removeSuffix("-debug")
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.settings_whats_new)
                .setMessage(ReleaseNotes.currentVersion(notes, version))
                .setPositiveButton(R.string.server_confirm_close, null)
                .show()
        } catch (e: Exception) {
            Log.w(TAG, "Release notes are not bundled", e)
        }
    }

    private fun showLicense() {
        try {
            val license = assets.open(LICENSE_ASSET).bufferedReader().use { it.readText() }
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.settings_license)
                .setMessage(license)
                .setPositiveButton(R.string.server_confirm_close, null)
                .show()
        } catch (e: Exception) {
            Log.w(TAG, "License text is not bundled", e)
        }
    }

    override fun onNotificationMutedUntilChanged(mutedUntilTimestamp: Long) {
        repository.setGlobalMutedUntil(mutedUntilTimestamp)
        bind()
        when (mutedUntilTimestamp) {
            0L -> toast(R.string.notification_dialog_enabled_toast_message)
            1L -> toast(R.string.notification_dialog_muted_forever_toast_message)
            else -> toast(getString(R.string.notification_dialog_muted_until_toast_message, formatDateShort(mutedUntilTimestamp)))
        }
    }

    private fun toast(message: Int) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    companion object {
        private const val TAG = "NtfySettingsActivity"
        private const val WHATSNEW_ASSET = "whatsnew.md"
        private const val LICENSE_ASSET = "LICENSE"
    }
}
