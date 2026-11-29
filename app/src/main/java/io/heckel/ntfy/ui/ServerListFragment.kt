package io.heckel.ntfy.ui

import android.graphics.Color
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.widget.Toast
import androidx.appcompat.content.res.AppCompatResources
import androidx.lifecycle.lifecycleScope
import androidx.preference.Preference
import androidx.preference.PreferenceScreen
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.heckel.ntfy.R
import io.heckel.ntfy.db.Repository
import io.heckel.ntfy.servers.KnownServers
import io.heckel.ntfy.servers.ServerSwitcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Known push servers and the active one.
 *
 * The screen only shows [KnownServers]; every change goes through the same
 * classes the exported confirmation screen uses. Switching re-registers all
 * UnifiedPush subscriptions, so it always asks first and says so.
 */
class ServerListFragment : BasePreferenceFragment() {
    private lateinit var repository: Repository
    private lateinit var knownServers: KnownServers
    private lateinit var switcher: ServerSwitcher

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.server_preferences, rootKey)
        repository = Repository.getInstance(requireActivity())
        knownServers = KnownServers.from(requireContext())
        switcher = ServerSwitcher.from(requireContext(), repository)
        reload()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupLongPress()
    }

    /**
     * Deletion is rare, so it lives on a long press; the visible tap is the
     * switch question with two buttons. Without this a third button would
     * make the dialog stack its buttons and take half the screen.
     */
    private fun setupLongPress() {
        val recycler = listView ?: return
        var longPressed = false
        val detector = GestureDetector(requireContext(), object : GestureDetector.SimpleOnGestureListener() {
            override fun onLongPress(e: MotionEvent) {
                longPressed = true
                val child = recycler.findChildViewUnder(e.x, e.y) ?: return
                val position = recycler.getChildAdapterPosition(child)
                if (position == RecyclerView.NO_POSITION) return
                // The screen is a flat list: adapter position == preference index.
                if (position < 0 || position >= preferenceScreen.preferenceCount) return
                val preference = preferenceScreen.getPreference(position) ?: return
                val address = preference.title?.toString() ?: return
                if (!knownServers.list().contains(address)) return
                if (address == knownServers.active()) {
                    toast(R.string.server_list_delete_active)
                } else {
                    askToDelete(address)
                }
            }
        })
        recycler.addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
            override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                    longPressed = false
                }
                detector.onTouchEvent(e)
                // Swallow the tap that follows a long press: no switch question.
                return longPressed
            }
        })
    }

    fun reload() {
        val screen: PreferenceScreen = preferenceScreen
        screen.removeAll()

        val active = knownServers.active()
        val addresses = knownServers.list()
        if (addresses.isEmpty()) {
            val empty = Preference(screen.context)
            empty.title = getString(R.string.server_list_empty)
            empty.isSelectable = false
            screen.addPreference(empty)
        } else {
            addresses.forEach { address ->
                screen.addPreference(serverPreference(address, address == active))
            }
        }

        val add = Preference(screen.context)
        add.title = getString(R.string.server_list_add_title)
        add.summary = getString(R.string.server_list_add_summary)
        add.icon = themedIcon(R.drawable.ic_wynd_plus, R.attr.colorPrimary)
        add.onPreferenceClickListener = Preference.OnPreferenceClickListener {
            DefaultServerFragment
                .newInstance("")
                .show(parentFragmentManager, DefaultServerFragment.TAG)
            true
        }
        screen.addPreference(add)
    }

    private fun serverPreference(address: String, active: Boolean): Preference {
        val preference = Preference(preferenceScreen.context)
        preference.title = address
        preference.summary = if (active) {
            getString(R.string.server_list_active)
        } else {
            getString(R.string.server_list_inactive)
        }
        preference.icon = if (active) {
            themedIcon(R.drawable.ic_wynd_check, R.attr.colorPrimary)
        } else {
            themedIcon(R.drawable.ic_wynd_server, R.attr.colorOnSurfaceVariant)
        }
        preference.onPreferenceClickListener = Preference.OnPreferenceClickListener {
            if (active) {
                toast(R.string.server_list_already_active)
            } else {
                askToSwitch(address)
            }
            true
        }
        return preference
    }

    /** Wynd line icon (24 px, stroke 1.6) tinted with a theme color attribute. */
    private fun themedIcon(resId: Int, colorAttr: Int): Drawable? {
        val drawable = AppCompatResources.getDrawable(requireContext(), resId)?.mutate() ?: return null
        drawable.setTint(MaterialColors.getColor(requireContext(), colorAttr, Color.BLACK))
        return drawable
    }

    /** Called by the settings activity after the "add server" dialog returns. */
    fun addAddress(raw: String) {
        val address = knownServers.ensure(raw)
        reload()
        toast(if (address == null) R.string.server_list_invalid else R.string.server_list_added)
    }

    private fun askToSwitch(address: String) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.server_list_switch_title)
            .setMessage(getString(R.string.server_list_switch_message, address))
            .setPositiveButton(R.string.server_list_switch_confirm) { _, _ -> switchTo(address) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun switchTo(address: String) {
        val context = requireContext().applicationContext
        lifecycleScope.launch(Dispatchers.IO) {
            val result = switcher.activate(address)
            activity?.runOnUiThread {
                reload()
                val message = when (result.error) {
                    ServerSwitcher.Error.INVALID_ADDRESS -> R.string.server_list_invalid
                    ServerSwitcher.Error.PARTIAL -> R.string.server_list_switch_partial
                    null -> if (result.previous == result.active) {
                        R.string.server_list_already_active
                    } else {
                        R.string.server_list_switch_done
                    }
                }
                Toast.makeText(context, getString(message), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun askToDelete(address: String) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.server_list_delete_title)
            .setMessage(getString(R.string.server_list_delete_message, address))
            .setPositiveButton(R.string.server_list_delete) { _, _ -> delete(address) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun delete(address: String) {
        val removed = knownServers.remove(address)
        reload()
        toast(if (removed) R.string.server_list_deleted else R.string.server_list_already_active)
    }

    private fun toast(message: Int) {
        Toast.makeText(requireContext(), getString(message), Toast.LENGTH_LONG).show()
    }
}
