package io.heckel.ntfy.servers

import android.net.Uri
import io.heckel.ntfy.BuildConfig

/**
 * Public contract between Wynd Push and the Wynd app.
 *
 * The list and the active address are read through a ContentProvider. Global
 * changes (`ensure`, `activate`) are made by an exported confirmation screen
 * after the user taps a button. The provider also accepts one call,
 * [METHOD_BIND]: it stores the push server for the caller's own UnifiedPush
 * instance (the app instance is mapped to the connector UUID), so each Wynd login can use the
 * server its Wynd server advertises. The binding changes no other instance
 * and no global address; the provider still rejects insert/update/delete.
 */
object ServerListContract {
    const val AUTHORITY_SUFFIX = ".servers"
    const val PATH_SERVERS = "servers"

    const val COLUMN_ADDRESS = "address"
    const val COLUMN_ACTIVE = "active"

    const val MIME_DIR = "vnd.android.cursor.dir/vnd.mixeme.wynd.server"

    const val ACTION_ENSURE = "mixeme.wynd.push.action.ENSURE_SERVER"
    const val ACTION_ACTIVATE = "mixeme.wynd.push.action.ACTIVATE_SERVER"
    const val EXTRA_ADDRESS = "mixeme.wynd.push.extra.ADDRESS"

    /** Provider call: bind [EXTRA_ADDRESS] to the UnifiedPush instance [EXTRA_INSTANCE]. */
    const val METHOD_BIND = "bind"
    const val EXTRA_INSTANCE = "mixeme.wynd.push.extra.INSTANCE"
    const val RESULT_BOUND = "bound"
    const val RESULT_MAPPED = "mapped"

    /**
     * Whether the call replaced a different address. The app repeats
     * registration for that instance only when the login's server really
     * moved; writing the same address on every sync stays a no-op.
     */
    const val RESULT_CHANGED = "changed"

    fun contentUri(): Uri = Uri.Builder()
        .scheme("content")
        .authority(BuildConfig.APPLICATION_ID + AUTHORITY_SUFFIX)
        .appendPath(PATH_SERVERS)
        .build()
}
