package io.heckel.ntfy.ui

import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.appbar.MaterialToolbar
import io.heckel.ntfy.R
import io.heckel.ntfy.update.NewsSeen
import io.heckel.ntfy.update.ReleaseNotes
import io.heckel.ntfy.util.Log

class WhatsNewActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_whats_new)
        Log.init(this)
        WyndBars.apply(this)
        findViewById<MaterialToolbar>(R.id.whats_new_toolbar).setNavigationOnClickListener { finish() }
        val container = findViewById<LinearLayout>(R.id.whats_new_container)
        val notesText = try {
            assets.open("whatsnew.md").bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            Log.w(TAG, "Release notes are not bundled", e)
            ""
        }
        val versions = ReleaseNotes.allVersions(notesText)
        for (entry in versions) {
            val title = TextView(this).apply {
                text = "Wynd Push ${entry.version}"
                setTextAppearance(R.style.TextAppearance_Wynd_TitleMedium)
                setPadding(0, 24, 0, 8)
            }
            container.addView(title)
            val body = TextView(this).apply {
                text = entry.notes
                setTextAppearance(R.style.TextAppearance_Wynd_BodyMedium)
                setPadding(0, 0, 0, 16)
            }
            container.addView(body)
        }
        val latest = ReleaseNotes.latestVersion(notesText)
        if (latest.isNotEmpty()) NewsSeen.markSeen(this, latest)
    }

    companion object {
        private const val TAG = "WyndPushWhatsNew"
    }
}
