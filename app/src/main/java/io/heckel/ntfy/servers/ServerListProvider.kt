package io.heckel.ntfy.servers

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri

/**
 * Read-only list of known push servers.
 *
 * Other applications (Wynd) may query it without a permission; insert,
 * update and delete always fail. The active flag is a convenience snapshot:
 * switching still requires the user's confirmation in the deliverer.
 */
class ServerListProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<String>?,
        selection: String?,
        selectionArgs: Array<String>?,
        sortOrder: String?
    ): Cursor? {
        if (uri.path != "/$PATH_SERVERS") return null
        val context = context ?: return null
        val known = KnownServers.from(context)
        val active = known.active()
        val cursor = MatrixCursor(arrayOf(COLUMN_ADDRESS, COLUMN_ACTIVE))
        known.list().forEach { address ->
            cursor.addRow(arrayOf<Any>(address, if (address == active) 1 else 0))
        }
        return cursor
    }

    override fun getType(uri: Uri): String = MIME_DIR

    override fun insert(uri: Uri, values: ContentValues?): Uri? =
        throw UnsupportedOperationException("Server list is read-only")

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?): Int =
        throw UnsupportedOperationException("Server list is read-only")

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int =
        throw UnsupportedOperationException("Server list is read-only")

    private companion object {
        const val PATH_SERVERS = ServerListContract.PATH_SERVERS
        const val COLUMN_ADDRESS = ServerListContract.COLUMN_ADDRESS
        const val COLUMN_ACTIVE = ServerListContract.COLUMN_ACTIVE
        const val MIME_DIR = ServerListContract.MIME_DIR
    }
}
