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
import io.heckel.ntfy.ui.Colors
import io.heckel.ntfy.util.isDarkThemeOn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Exported confirmation screen for the Wynd contract.
 *
 * Any app can start this screen, but nothing changes until the user taps the
 * button: the address is checked here again and either stored as a known
 * server or activated with a full UnifiedPush re-registration.
 */
class ServerConfirmActivity : AppCompatActivity() {
    private lateinit var knownServers: KnownServers
    private lateinit var switcher: ServerSwitcher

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
            actionButton.setOnClickListener { activate(address) }
        }
    }

    private fun ensure(address: String) {
        knownServers.ensure(address)
        Toast.makeText(this, getString(R.string.server_confirm_added), Toast.LENGTH_LONG).show()
        finishWithResult(address)
    }

    private fun activate(address: String) {
        val context = applicationContext
        lifecycleScope.launch(Dispatchers.IO) {
            val result = switcher.activate(address)
            runOnUiThread {
                val message = when (result.error) {
                    ServerSwitcher.Error.INVALID_ADDRESS -> R.string.server_confirm_invalid
                    ServerSwitcher.Error.PARTIAL -> R.string.server_confirm_partial
                    null -> R.string.server_confirm_changed
                }
                Toast.makeText(context, getString(message), Toast.LENGTH_LONG).show()
                finishWithResult(address)
            }
        }
    }

    private fun finishWithResult(address: String) {
        setResult(RESULT_OK, Intent().putExtra(ServerListContract.EXTRA_ADDRESS, address))
        finish()
    }
}
