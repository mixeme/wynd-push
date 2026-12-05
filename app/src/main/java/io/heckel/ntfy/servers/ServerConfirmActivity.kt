package io.heckel.ntfy.servers

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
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
        val activate = when (action) {
            ServerListContract.ACTION_ACTIVATE -> true
            ServerListContract.ACTION_ENSURE -> false
            else -> null
        }
        if (address == null || activate == null) {
            finish()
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

        val repository = Repository.getInstance(this)
        knownServers = KnownServers.from(this)
        switcher = ServerSwitcher.from(this, repository)
        appSwitcher = SubscriptionSwitcher.from(this, repository)
        // Приложение, открывшее экран: его подписки и переводит ACTIVATE.
        val caller = referrer?.host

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
            actionButton.setOnClickListener { activate(address, caller) }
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
    private fun activate(address: String, caller: String?) {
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
                val result = appSwitcher.switch(address) { it.upAppId == caller }
                when {
                    result.invalid -> R.string.server_confirm_invalid
                    result.failed > 0 -> R.string.server_confirm_partial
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
}
