package io.heckel.ntfy.ui

import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.content.res.AppCompatResources
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.heckel.ntfy.R
import io.heckel.ntfy.db.Repository
import io.heckel.ntfy.servers.KnownServers
import io.heckel.ntfy.servers.ServerSwitcher
import io.heckel.ntfy.servers.ServerUsage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Экран «Серверы» редизайна (кадры приняты 04.12.2026).
 *
 * Модель: сервер по умолчанию для новых подключений, у каждого адреса видно,
 * сколько приложений им пользуются. Ручное добавление остаётся.
 *
 * Нажатие по строке открывает лист действий (кроме сервера по умолчанию).
 * «Сделать сервером по умолчанию» меняет только выбор для новых подключений:
 * существующие подписки остаются на своих серверах. «Удалить сервер» у
 * неиспользуемого просто убирает адрес; у используемого сначала переносит
 * его приложения на сервер по умолчанию, поэтому уведомления не теряются.
 */
class ServerListActivity : AppCompatActivity(), DefaultServerFragment.DefaultServerDialogListener {
    private lateinit var repository: Repository
    private lateinit var knownServers: KnownServers
    private lateinit var switcher: ServerSwitcher
    private var usage: Map<String, Int> = emptyMap()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.screen_servers)
        repository = Repository.getInstance(this)
        knownServers = KnownServers.from(this)
        switcher = ServerSwitcher.from(this, repository)
        findViewById<MaterialToolbar>(R.id.design_servers_toolbar)
            .setNavigationOnClickListener { finish() }
        loadUsage()
    }

    override fun onResume() {
        super.onResume()
        loadUsage()
    }

    /** Использование считается по подпискам UnifiedPush: distinct upAppId на адрес. */
    private fun loadUsage() {
        lifecycleScope.launch {
            val subscriptions = withContext(Dispatchers.IO) { repository.getSubscriptions() }
            usage = ServerUsage.byServer(subscriptions)
            render()
        }
    }

    private fun render() {
        val list = findViewById<LinearLayout>(R.id.design_servers_list)
        list.removeAllViews()
        val default = knownServers.active()
        knownServers.list().forEach { address ->
            addServerRow(list, address, usage[address] ?: 0, address == default)
        }
        addAddRow(list)
    }

    private fun addServerRow(
        container: LinearLayout,
        address: String,
        apps: Int,
        isDefault: Boolean
    ) {
        val row = layoutInflater.inflate(R.layout.item_server, container, false)
        row.findViewById<TextView>(R.id.design_server_address).text = address
        row.findViewById<TextView>(R.id.design_server_status).text = statusText(apps)
        setIcon(
            row.findViewById(R.id.design_server_icon),
            if (isDefault) R.drawable.ic_wynd_check else R.drawable.ic_wynd_server,
            if (isDefault) R.attr.colorPrimary else R.attr.colorOnSurfaceVariant
        )
        row.setOnClickListener {
            // У сервера по умолчанию листа нет: решение владельца 04.12.2026.
            if (!isDefault) showServerSheet(address, apps)
        }
        container.addView(row)
    }

    /** «используется: N приложений» или «не используется». */
    private fun statusText(apps: Int): String = if (apps > 0) {
        resources.getQuantityString(R.plurals.server_used_apps, apps, apps)
    } else {
        getString(R.string.server_row_unused)
    }

    private fun addAddRow(container: LinearLayout) {
        val row = layoutInflater.inflate(R.layout.item_server, container, false)
        val title = row.findViewById<TextView>(R.id.design_server_address)
        title.text = getString(R.string.server_list_add_title)
        title.setTextColor(MaterialColors.getColor(row, R.attr.colorPrimary, Color.BLACK))
        row.findViewById<View>(R.id.design_server_status).visibility = View.GONE
        setIcon(row.findViewById(R.id.design_server_icon), R.drawable.ic_wynd_plus, R.attr.colorPrimary)
        row.setOnClickListener {
            DefaultServerFragment
                .newInstance("")
                .show(supportFragmentManager, DefaultServerFragment.TAG)
        }
        container.addView(row)
    }

    private fun showServerSheet(address: String, apps: Int) {
        val default = knownServers.active()
        val sheet = BottomSheetDialog(this, R.style.ThemeOverlay_Wynd_BottomSheetDialog)
        val content = layoutInflater.inflate(R.layout.server_action_sheet, null)
        content.findViewById<TextView>(R.id.server_sheet_title).text = address

        val deleteRow = content.findViewById<View>(R.id.server_sheet_delete)
        val deleteSummary = content.findViewById<TextView>(R.id.server_sheet_delete_summary)
        when {
            apps > 0 && default != null -> deleteSummary.text =
                resources.getQuantityString(R.plurals.server_sheet_delete_switch, apps, apps, default)
            apps > 0 -> {
                // Без сервера по умолчанию переносить некуда.
                deleteSummary.text = getString(R.string.server_sheet_delete_no_default)
                deleteRow.isEnabled = false
                deleteRow.alpha = 0.6f
            }
            else -> deleteSummary.text = getString(R.string.server_sheet_delete_summary)
        }

        content.findViewById<View>(R.id.server_sheet_make_default).setOnClickListener {
            sheet.dismiss()
            makeDefault(address)
        }
        if (deleteRow.isEnabled) {
            deleteRow.setOnClickListener {
                sheet.dismiss()
                confirmDelete(address, apps)
            }
        }
        content.findViewById<View>(R.id.server_sheet_cancel).setOnClickListener { sheet.dismiss() }
        sheet.setContentView(content)
        sheet.show()
    }

    /** Меняет только выбор для новых подключений; подписки не перерегистрируются. */
    private fun makeDefault(address: String) {
        knownServers.activate(address)
        render()
        toast(R.string.server_list_switch_done)
    }

    private fun confirmDelete(address: String, apps: Int) {
        val default = knownServers.active()
        val message = if (apps > 0 && default != null) {
            resources.getQuantityString(R.plurals.server_delete_used_message, apps, apps, default)
        } else {
            getString(R.string.server_delete_unused_message, address)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.server_list_delete_title)
            .setMessage(message)
            .setPositiveButton(R.string.server_list_delete) { _, _ -> delete(address, apps) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun delete(address: String, apps: Int) {
        if (apps == 0) {
            val removed = knownServers.remove(address)
            loadUsage()
            toast(if (removed) R.string.server_list_deleted else R.string.server_list_delete_active)
            return
        }
        val default = knownServers.active() ?: return
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { switcher.moveSubscriptions(address, default) }
            when (result.error) {
                ServerSwitcher.Error.PARTIAL -> toast(R.string.server_list_switch_partial)
                ServerSwitcher.Error.INVALID_ADDRESS -> toast(R.string.server_list_invalid)
                null -> {
                    val removed = knownServers.remove(address)
                    loadUsage()
                    toast(if (removed) R.string.server_list_deleted else R.string.server_list_delete_active)
                }
            }
        }
    }

    override fun onDefaultServerUpdated(dialog: DialogFragment, url: String) {
        if (url.isEmpty()) return
        val address = knownServers.ensure(url)
        toast(if (address == null) R.string.server_list_invalid else R.string.server_list_added)
        loadUsage()
    }

    /** Значок Wynd (линия 1.6) с цветом темы, как в принятых кадрах. */
    private fun setIcon(view: View, resId: Int, colorAttr: Int) {
        val image = view as ImageView
        val drawable = AppCompatResources.getDrawable(this, resId)?.mutate() ?: return
        drawable.setTint(MaterialColors.getColor(view, colorAttr, Color.BLACK))
        image.setImageDrawable(drawable)
    }

    private fun toast(message: Int) {
        Toast.makeText(this, getString(message), Toast.LENGTH_LONG).show()
    }
}
