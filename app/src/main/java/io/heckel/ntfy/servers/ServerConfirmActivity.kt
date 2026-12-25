package io.heckel.ntfy.servers

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.IntentCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import io.heckel.ntfy.R
import io.heckel.ntfy.db.Repository
import io.heckel.ntfy.service.SubscriberServiceManager
import io.heckel.ntfy.ui.Colors
import io.heckel.ntfy.util.isDarkThemeOn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Exported confirmation screen for the Wynd contract.
 *
 * Any app can start this screen, but nothing changes until the user taps the
 * button: the address is checked here again and either stored as a known
 * server or activated.
 *
 * Исключение — этап B (план 76): вызов из Wynd (пакет и подпись,
 * [TrustedCaller]) применяется сразу, без экрана.
 *
 * ACTIVATE belongs to the app that opened the screen (multi-server model,
 * 04.12.2026): only that app's subscriptions move to the address, other apps
 * keep their server, and the address becomes the default for new
 * connections. When the calling app is unknown, the whole deliverer switches
 * as before.
 */
class ServerConfirmActivity : AppCompatActivity() {
    private lateinit var knownServers: KnownServers
    private lateinit var switcher: ServerSwitcher
    private lateinit var appSwitcher: SubscriptionSwitcher

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val action = intent.action
        val address = ServerAddress.normalize(intent.getStringExtra(ServerListContract.EXTRA_ADDRESS))
        val instanceExtra = intent.getStringExtra(ServerListContract.EXTRA_INSTANCE)
        val activate = when (action) {
            ServerListContract.ACTION_ACTIVATE -> true
            ServerListContract.ACTION_ENSURE -> false
            else -> null
        }
        if (address == null || activate == null) {
            finish()
            return
        }

        val repository = Repository.getInstance(this)
        knownServers = KnownServers.from(this)
        switcher = ServerSwitcher.from(this, repository)
        appSwitcher = SubscriptionSwitcher.from(this, repository)

        // Этап B (план 76): вызов из Wynd — пакет и подпись — применяется без
        // экрана подтверждения. Идентичность берётся только из
        // getCallingPackage(): её ставит система по UID вызывающего, extra
        // подделать нельзя.
        val callingPackage = callingPackage
        val trusted = TrustedCaller(TrustedCaller.pinnedCertificates(this))
            .isTrusted(callingPackage, ::packageSignatures)
        if (trusted) {
            applyTrusted(address, activate, callingPackage, instanceExtra)
            return
        }

        setContentView(R.layout.activity_server_confirm)

        val darkMode = isDarkThemeOn(this)
        val toolbarLayout = findViewById<View>(R.id.server_confirm_app_bar)
        toolbarLayout.setBackgroundColor(Colors.statusBarNormal(this, false, darkMode))
        val toolbar = findViewById<MaterialToolbar>(R.id.server_confirm_toolbar)
        val toolbarTextColor = Colors.toolbarTextColor(this, false, darkMode)
        toolbar.setTitleTextColor(toolbarTextColor)
        toolbar.setNavigationIconTint(toolbarTextColor)
        toolbar.setNavigationOnClickListener { finish() }
        WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars =
            Colors.shouldUseLightStatusBar(false, darkMode)

        // Приложение, открывшее экран: его подписки и переводит ACTIVATE.
        // Системный callingPackage, затем сырой extra реферера — не
        // getReferrer(): тот никогда не возвращает null — без extra он строит
        // android-app://<свой пакет>, и «неизвестный вызывающий»
        // (переключение всего доставщика) становился недостижимым, а ветка
        // «уже активен» — мёртвой (реестр §38).
        val referrerExtra = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_REFERRER, Uri::class.java)
            ?: intent.getStringExtra(Intent.EXTRA_REFERRER_NAME)?.let(Uri::parse)
        val caller = callingPackage ?: referrerExtra?.host

        val headingView = findViewById<TextView>(R.id.server_confirm_heading)
        val addressView = findViewById<TextView>(R.id.server_confirm_address)
        val textView = findViewById<TextView>(R.id.server_confirm_text)
        val warningView = findViewById<TextView>(R.id.server_confirm_warning)
        val actionButton = findViewById<MaterialButton>(R.id.server_confirm_action)
        findViewById<MaterialButton>(R.id.server_confirm_cancel).setOnClickListener { finish() }

        val previous = knownServers.active()
        addressView.text = address
        if (!activate) {
            headingView.setText(R.string.server_confirm_ensure_heading)
            textView.setText(R.string.server_confirm_ensure_text)
            actionButton.setText(R.string.server_confirm_ensure_button)
            actionButton.setOnClickListener { ensure(address) }
        } else if (caller != null) {
            // Подписки вызывающего приложения могут стоять и на другом адресе,
            // поэтому «уже используется» здесь не решается одним адресом.
            headingView.setText(R.string.server_confirm_activate_heading)
            textView.setText(R.string.server_confirm_activate_text_app)
            actionButton.setText(R.string.server_confirm_activate_button)
            actionButton.setOnClickListener { activate(address, caller, instanceExtra) }
        } else if (previous == address) {
            headingView.setText(R.string.server_confirm_activate_heading)
            textView.setText(R.string.server_confirm_already_active)
            actionButton.setText(R.string.server_confirm_close)
            actionButton.setOnClickListener { finish() }
        } else {
            headingView.setText(R.string.server_confirm_activate_heading)
            textView.setText(R.string.server_confirm_activate_text)
            if (previous != null) {
                warningView.visibility = View.VISIBLE
            }
            actionButton.setText(R.string.server_confirm_activate_button)
            actionButton.setOnClickListener { activate(address, null) }
        }
    }

    /**
     * Доверенный вызов из Wynd: тот же итог, что у кнопок, без экрана и
     * тостов. Wynd перечитывает состояние сам и объясняет результат своими
     * подсказками; при частичном сбое подписки доделывает повтор.
     */
    private fun applyTrusted(address: String, activate: Boolean, caller: String?, instanceExtra: String?) {
        val context = applicationContext
        lifecycleScope.launch(Dispatchers.IO) {
            if (!activate) {
                knownServers.ensure(address)
            } else if (caller != null) {
                val result = switchKnownOrFallback(address, instanceExtra, caller)
                if (!result.invalid && result.failed == 0 &&
                    (result.updated > 0 || instanceExtra.isNullOrBlank() || knownServers.active() == null)) {
                    knownServers.activate(address)
                }
            } else {
                switcher.activate(address)
            }
            SubscriberServiceManager.refresh(context)
            runOnUiThread { finishWithResult(address) }
        }
    }

    /** Подписи пакета для проверки доверия; null, если пакета нет. */
    private fun packageSignatures(pkg: String): Array<ByteArray>? = try {
        @Suppress("DEPRECATION")
        packageManager.getPackageInfo(pkg, PackageManager.GET_SIGNATURES)
            .signatures
            ?.map { it.toByteArray() }
            ?.toTypedArray()
    } catch (_: Exception) {
        null
    }

    private fun ensure(address: String) {
        knownServers.ensure(address)
        Toast.makeText(this, getString(R.string.server_confirm_added), Toast.LENGTH_LONG).show()
        finishWithResult(address)
    }

    /**
     * Известное приложение — переводим только его подписки и делаем адрес
     * сервером по умолчанию. Неизвестное — прежний путь, переключение всего
     * доставщика.
     */
    private fun activate(address: String, caller: String?, instanceExtra: String? = null) {
        val context = applicationContext
        lifecycleScope.launch(Dispatchers.IO) {
            val message: Int? = if (caller == null) {
                val result = switcher.activate(address)
                when (result.error) {
                    ServerSwitcher.Error.INVALID_ADDRESS -> R.string.server_confirm_invalid
                    ServerSwitcher.Error.PARTIAL -> R.string.server_confirm_partial
                    null -> R.string.server_confirm_changed
                }
            } else {
                val result = switchKnownOrFallback(address, instanceExtra, caller)
                when {
                    result.invalid -> R.string.server_confirm_invalid
                    result.failed > 0 -> R.string.server_confirm_partial
                    result.updated == 0 && knownServers.active() != null -> R.string.server_confirm_not_found
                    else -> {
                        knownServers.activate(address)
                        null
                    }
                }
            }
            SubscriberServiceManager.refresh(context)
            runOnUiThread {
                if (message != null) {
                    Toast.makeText(context, getString(message), Toast.LENGTH_LONG).show()
                }
                finishWithResult(address)
            }
        }
    }

    private fun finishWithResult(address: String) {
        setResult(RESULT_OK, Intent().putExtra(ServerListContract.EXTRA_ADDRESS, address))
        finish()
    }

    /**
     * C243 + C229: смена сервера уведомлений из Wynd передаёт `instanceExtra`
     * (instance выбранного входа), поэтому переводим только его подписку.
     *
     * Раньше при `updated == 0` срабатывал fallback по `upAppId == caller` —
     * он двигал **все** подписки всех входов Wynd (C229, живой прогон OPPO
     * 23.12: 4 подписки, включая вход прода). Для старых подписок без токена
     * (C243) fallback нужен только тогда, когда вход не назван: тогда
     * `instanceExtra` пуст, и переводим подписки вызывающего приложения.
     * Когда вход назван, но подписка не найдена, возвращаем `updated == 0`:
     * Wynd покажет «не найдено» и перерегистрирует этот вход заново.
     */
    private suspend fun switchKnownOrFallback(
        address: String,
        instanceExtra: String?,
        caller: String?
    ): SubscriptionSwitcher.Result {
        val token = ServerBindings.from(this).connectorToken(caller, instanceExtra) ?: instanceExtra
        return appSwitcher.switch(address, selectSwitchPredicate(token, caller))
    }
}

/**
 * Фильтр подписок для смены сервера из Wynd: если вход назван (`instanceExtra`),
 * двигаем только его подписку; если нет — подписки вызывающего приложения.
 * Вынесен из Activity, чтобы правило C229 проверялось модульным тестом.
 */
fun selectSwitchPredicate(
    instanceExtra: String?,
    caller: String?
): (io.heckel.ntfy.db.Subscription) -> Boolean = when {
    instanceExtra != null && instanceExtra.isNotBlank() -> { s -> s.upAppId == caller && s.upConnectorToken == instanceExtra }
    else -> { s -> s.upAppId == caller }
}
