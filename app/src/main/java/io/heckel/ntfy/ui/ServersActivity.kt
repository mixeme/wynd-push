package io.heckel.ntfy.ui

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.AttrRes
import androidx.annotation.DrawableRes
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.content.res.AppCompatResources
import androidx.lifecycle.lifecycleScope
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.heckel.ntfy.R
import io.heckel.ntfy.db.Repository
import io.heckel.ntfy.service.SubscriberServiceManager
import io.heckel.ntfy.servers.KnownServers
import io.heckel.ntfy.servers.SubscriptionSwitcher
import io.heckel.ntfy.util.Log
import io.heckel.ntfy.util.shortUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Экран «Серверы» (редизайн 03.12.2026).
 *
 * Сервер приходит от Wynd автоматически и привязывается к подписке; ручное
 * добавление остаётся. Единственного «активного» адреса нет — есть сервер по
 * умолчанию для новых подключений и число приложений, которые используют
 * каждый адрес. Изменения идут через те же классы, что и подтверждение для
 * Wynd: [KnownServers] и [SubscriptionSwitcher].
 */
class ServersActivity : AppCompatActivity() {
    private lateinit var repository: Repository
    private lateinit var knownServers: KnownServers
    private lateinit var list: LinearLayout
    private val switcher by lazy { SubscriptionSwitcher.from(this, repository) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.screen_servers)

        Log.init(this)

        repository = Repository.getInstance(this)
        knownServers = KnownServers.from(this)

        WyndBars.apply(this)
        findViewById<MaterialToolbar>(R.id.design_servers_toolbar).setNavigationOnClickListener { finish() }

        list = findViewById(R.id.design_servers_list)
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    /** Адрес → пакеты приложений, чьи подписки идут через этот адрес. */
    private suspend fun usage(): Map<String, Set<String>> =
        repository.getSubscriptions()
            .filter { it.upAppId != null }
            .groupBy { it.baseUrl }
            .mapValues { (_, subscriptions) -> subscriptions.mapNotNull { it.upAppId }.toSet() }

    private fun reload() {
        lifecycleScope.launch(Dispatchers.IO) {
            val usage = usage()
            withContext(Dispatchers.Main) { bind(usage) }
        }
    }

    private fun bind(usage: Map<String, Set<String>>) {
        list.removeAllViews()
        val default = knownServers.active()
        val addresses = knownServers.list()
        if (addresses.isEmpty()) {
            addEmpty()
        }
        addresses.forEach { address ->
            val apps = usage[address].orEmpty().size
            val isDefault = address == default
            addServer(address, status(apps), isDefault) { showServerSheet(address, apps, default) }
        }
        addAddServer()
    }

    /**
     * «используется: 1 приложение». Слово «по умолчанию» не дублируем:
     * его показывает галочка, а вторая строка должна помещаться в одну.
     */
    private fun status(apps: Int): String =
        if (apps > 0) resources.getQuantityString(R.plurals.server_used_apps, apps, apps)
        else getString(R.string.server_row_unused)

    private fun addServer(address: String, status: String, isDefault: Boolean, onClick: () -> Unit) {
        val row = layoutInflater.inflate(R.layout.item_server, list, false)
        row.findViewById<TextView>(R.id.design_server_address).text = shortUrl(address)
        row.findViewById<TextView>(R.id.design_server_status).text = status
        setIcon(
            row.findViewById(R.id.design_server_icon),
            if (isDefault) R.drawable.ic_wynd_check else R.drawable.ic_wynd_server,
            if (isDefault) R.attr.colorPrimary else R.attr.colorOnSurfaceVariant
        )
        // У сервера по умолчанию листа нет (решение владельца 04.12.2026).
        if (isDefault) {
            row.isClickable = false
            row.background = null
        } else {
            row.setOnClickListener { onClick() }
        }
        list.addView(row)
    }

    private fun addAddServer() {
        val row = layoutInflater.inflate(R.layout.item_server, list, false)
        val title = row.findViewById<TextView>(R.id.design_server_address)
        title.text = getString(R.string.server_list_add_title)
        title.setTextColor(MaterialColors.getColor(row, R.attr.colorPrimary, Color.BLACK))
        row.findViewById<TextView>(R.id.design_server_status).visibility = View.GONE
        setIcon(row.findViewById(R.id.design_server_icon), R.drawable.ic_wynd_plus, R.attr.colorPrimary)
        row.setOnClickListener { startActivity(Intent(this, AddServerActivity::class.java)) }
        list.addView(row)
    }

    private fun addEmpty() {
        val row = layoutInflater.inflate(R.layout.item_server, list, false)
        row.findViewById<TextView>(R.id.design_server_address).text = getString(R.string.server_list_empty)
        row.findViewById<TextView>(R.id.design_server_status).visibility = View.GONE
        row.findViewById<View>(R.id.design_server_icon).visibility = View.GONE
        row.isClickable = false
        row.background = null
        list.addView(row)
    }

    /**
     * Лист действий сервера (решение владельца 04.12.2026): открывается по
     * нажатию на строку, отдельная строка «Отмена», «Удалить» красный.
     * У используемого адреса подпись говорит, сколько приложений переедет
     * на сервер по умолчанию.
     */
    private fun showServerSheet(address: String, apps: Int, default: String?) {
        val sheet = BottomSheetDialog(this, R.style.ThemeOverlay_Wynd_BottomSheetDialog)
        val content = layoutInflater.inflate(R.layout.server_action_sheet, null)
        content.findViewById<TextView>(R.id.server_sheet_title).text = shortUrl(address)
        content.findViewById<TextView>(R.id.server_sheet_delete_summary).text =
            if (apps == 0 || default == null) {
                getString(R.string.server_sheet_delete_summary)
            } else {
                resources.getQuantityString(R.plurals.server_sheet_delete_switch, apps, apps, shortUrl(default))
            }
        content.findViewById<View>(R.id.server_sheet_make_default).setOnClickListener {
            sheet.dismiss()
            makeDefault(address)
        }
        content.findViewById<View>(R.id.server_sheet_delete).setOnClickListener {
            sheet.dismiss()
            if (apps == 0 || default == null) {
                deleteUnused(address)
            } else {
                confirmDeleteUsed(address, apps, default)
            }
        }
        content.findViewById<View>(R.id.server_sheet_cancel).setOnClickListener { sheet.dismiss() }
        sheet.setContentView(content)
        sheet.show()
    }

    /** Сервер по умолчанию для новых подключений; существующие подписки не меняются. */
    private fun makeDefault(address: String) {
        knownServers.activate(address)
        reload()
    }

    private fun deleteUnused(address: String) {
        val removed = knownServers.remove(address)
        toast(if (removed) R.string.server_list_deleted else R.string.server_list_delete_active)
        reload()
    }

    /**
     * Удаление используемого сервера (вариант A, решение владельца
     * 04.12.2026): приложения переезжают на сервер по умолчанию и продолжат
     * получать уведомления, затем адрес исчезает из списка. Адрес
     * удаляемого в тексте не называем.
     */
    private fun confirmDeleteUsed(address: String, apps: Int, default: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.server_list_delete_title)
            .setMessage(
                resources.getQuantityString(R.plurals.server_delete_used_message, apps, apps, shortUrl(default))
            )
            .setPositiveButton(R.string.server_list_delete) { _, _ -> deleteUsed(address, default) }
            .setNegativeButton(R.string.server_confirm_cancel, null)
            .show()
    }

    private fun deleteUsed(address: String, default: String) {
        val context = applicationContext
        lifecycleScope.launch(Dispatchers.IO) {
            // Сначала переводим подписки: адрес убираем, только если ни одно
            // приложение не осталось на нём.
            val result = switcher.switch(default) { it.baseUrl == address }
            val moved = !result.invalid && result.failed == 0
            if (moved) {
                knownServers.remove(address)
                SubscriberServiceManager.refresh(context)
            }
            withContext(Dispatchers.Main) {
                toast(
                    when {
                        result.invalid -> R.string.server_confirm_invalid
                        !moved -> R.string.server_confirm_partial
                        else -> R.string.server_list_deleted
                    }
                )
                reload()
            }
        }
    }

    private fun toast(message: Int) {
        Toast.makeText(this, getString(message), Toast.LENGTH_LONG).show()
    }

    /** Wynd line icon (24 px, stroke 1.6) tinted with a theme color attribute. */
    private fun setIcon(view: View, @DrawableRes res: Int, @AttrRes colorAttr: Int) {
        val image = view as ImageView
        val drawable = AppCompatResources.getDrawable(view.context, res)?.mutate() ?: return
        drawable.setTint(MaterialColors.getColor(view, colorAttr, Color.BLACK))
        image.setImageDrawable(drawable)
    }

    companion object {
        private const val TAG = "NtfyServersActivity"
    }
}
