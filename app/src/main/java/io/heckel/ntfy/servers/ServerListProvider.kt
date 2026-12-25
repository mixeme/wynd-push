package io.heckel.ntfy.servers

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle

/**
 * Read-only list of known push servers plus one write call.
 *
 * Other applications (Wynd) may query it without a permission; insert,
 * update and delete always fail. The active flag is a convenience snapshot:
 * switching still requires the user's confirmation in the deliverer. The
 * `bind` call stores a per-instance server for the caller's own UnifiedPush
 * token; it does not change the active address or other instances.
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

    /**
     * Binds [ServerListContract.EXTRA_ADDRESS] to the UnifiedPush instance
     * [ServerListContract.EXTRA_INSTANCE]. Only the named token is affected;
     * the address is validated by [ServerBindings]. A malformed call changes
     * nothing and returns `bound=false`. `changed` reports a replaced
     * address, so the app repeats registration only when the login's server
     * really moved.
     */
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method != METHOD_BIND) return null
        val current = context ?: return null
        val token = extras?.getString(EXTRA_INSTANCE).orEmpty()
        val address = extras?.getString(EXTRA_ADDRESS).orEmpty()
        val bindings = ServerBindings.from(current)
        val caller = callingPackage
        if (caller != null && ServerBindings.isWyndInstance(caller, token)) {
            val result = bindings.bindInstance(caller, token, address)
            return Bundle().apply {
                putBoolean(RESULT_BOUND, result != null)
                putBoolean(RESULT_CHANGED, result?.changed == true)
                putBoolean(ServerListContract.RESULT_MAPPED, result?.mapped == true)
            }
        }
        val result = bindings.bindResult(token, address)
        return Bundle().apply {
            putBoolean(RESULT_BOUND, result != null)
            putBoolean(RESULT_CHANGED, result?.changed == true)
        }
    }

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
        const val METHOD_BIND = ServerListContract.METHOD_BIND
        const val EXTRA_INSTANCE = ServerListContract.EXTRA_INSTANCE
        const val EXTRA_ADDRESS = ServerListContract.EXTRA_ADDRESS
        const val RESULT_BOUND = ServerListContract.RESULT_BOUND
        const val RESULT_CHANGED = ServerListContract.RESULT_CHANGED
    }
}
