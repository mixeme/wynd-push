package io.heckel.ntfy.servers

import android.net.Uri
import io.heckel.ntfy.BuildConfig

/**
 * Public, read-only contract between Wynd Push and the Wynd app.
 *
 * The list and the active address are read through a ContentProvider. Changes
 * (`ensure`, `activate`) are made by an exported confirmation screen after the
 * user taps a button; the provider itself cannot be written to. The action and
 * extra names are reserved here for that screen and for the Wynd side.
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

    fun contentUri(): Uri = Uri.Builder()
        .scheme("content")
        .authority(BuildConfig.APPLICATION_ID + AUTHORITY_SUFFIX)
        .appendPath(PATH_SERVERS)
        .build()
}
