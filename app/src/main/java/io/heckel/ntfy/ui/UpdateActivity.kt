package io.heckel.ntfy.ui

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.progressindicator.LinearProgressIndicator
import io.heckel.ntfy.R
import io.heckel.ntfy.update.ReleaseInfo
import io.heckel.ntfy.update.ReleaseNotes
import io.heckel.ntfy.update.UpdateChecker
import io.heckel.ntfy.update.UpdateStore
import io.heckel.ntfy.util.Log
import io.heckel.ntfy.util.isDarkThemeOn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Downloads the release APK, verifies it and opens the system installer.
 *
 * The Play build never opens this screen: it is reachable only from the
 * update banner, which exists in the standard build.
 */
class UpdateActivity : AppCompatActivity() {
    private lateinit var release: ReleaseInfo
    private lateinit var action: MaterialButton
    private lateinit var status: TextView
    private lateinit var progress: LinearProgressIndicator
    private var downloading = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val available = UpdateStore(this).available()
        if (available == null) {
            finish()
            return
        }
        release = available

        setContentView(R.layout.activity_update)

        val darkMode = isDarkThemeOn(this)
        val toolbarLayout = findViewById<View>(R.id.update_app_bar)
        toolbarLayout.setBackgroundColor(Colors.statusBarNormal(this, false, darkMode))
        val toolbar = findViewById<MaterialToolbar>(R.id.update_toolbar)
        val toolbarTextColor = Colors.toolbarTextColor(this, false, darkMode)
        toolbar.setTitleTextColor(toolbarTextColor)
        toolbar.setNavigationIconTint(toolbarTextColor)
        toolbar.setNavigationOnClickListener { finish() }
        WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars =
            Colors.shouldUseLightStatusBar(false, darkMode)

        val heading = findViewById<TextView>(R.id.update_heading)
        val notes = findViewById<TextView>(R.id.update_notes)
        status = findViewById(R.id.update_status)
        progress = findViewById(R.id.update_progress)
        action = findViewById(R.id.update_action)

        heading.text = getString(R.string.update_heading, release.version)
        val body = release.notes?.trim().orEmpty()
        if (body.isNotEmpty()) {
            // C205: тело релиза может содержать инлайн-Markdown; TextView его
            // не разбирает, поэтому показываем очищенный текст.
            notes.text = ReleaseNotes.plain(body)
            notes.visibility = View.VISIBLE
        }

        refreshAction()
        action.setOnClickListener {
            if (downloading) return@setOnClickListener
            if (!UpdateChecker.canInstall(this)) {
                UpdateChecker.openInstallPermission(this)
                return@setOnClickListener
            }
            startDownload()
        }
    }

    override fun onResume() {
        super.onResume()
        if (::action.isInitialized && !downloading) refreshAction()
    }

    /** «Разрешить установку» until the phone allows installing from this app. */
    private fun refreshAction() {
        if (!UpdateChecker.canInstall(this)) {
            action.setText(R.string.update_allow)
            status.setText(R.string.update_permission_hint)
            status.visibility = View.VISIBLE
        } else {
            action.setText(R.string.update_download)
            status.visibility = View.GONE
        }
    }

    private fun startDownload() {
        downloading = true
        action.isEnabled = false
        progress.visibility = View.VISIBLE
        progress.isIndeterminate = true
        status.setText(R.string.update_verifying)
        status.visibility = View.VISIBLE

        val context = applicationContext
        lifecycleScope.launch {
            try {
                val apk = UpdateChecker.download(context, release) { done, total ->
                    if (total > 0) runOnUiThread {
                        progress.isIndeterminate = false
                        progress.max = 100
                        progress.setProgressCompat(((done * 100) / total).toInt(), true)
                        status.text = getString(R.string.update_downloading, ((done * 100) / total).toInt())
                    }
                }
                withContext(Dispatchers.Main) {
                    status.setText(R.string.update_installing)
                    UpdateChecker.install(this@UpdateActivity, apk)
                    finish()
                }
            } catch (error: Exception) {
                Log.w("WyndPushUpdate", "Update failed", error)
                withContext(Dispatchers.Main) {
                    downloading = false
                    progress.visibility = View.GONE
                    status.setText(R.string.update_error)
                    action.isEnabled = true
                }
            }
        }
    }
}
