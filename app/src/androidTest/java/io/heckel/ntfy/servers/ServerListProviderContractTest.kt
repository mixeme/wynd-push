package io.heckel.ntfy.servers

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.heckel.ntfy.db.Repository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Контракт read-only списка серверов (план 76, шаг 6; реестр §38).
 * Wynd читает адреса и признак активного через ContentProvider без
 * разрешения; запись в список невозможна ни снаружи, ни изнутри.
 */
@RunWith(AndroidJUnit4::class)
class ServerListProviderContractTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun cleanState() {
        context.getSharedPreferences(Repository.SHARED_PREFS_ID, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun queryListsKnownServersWithActiveFlag() {
        val known = KnownServers.from(context)
        known.ensure("old.example.net")
        known.activate("push.example.net")

        context.contentResolver.query(ServerListContract.contentUri(), null, null, null, null).use { cursor ->
            assertNotNull(cursor)
            val activeFlags = mutableMapOf<String, Int>()
            while (cursor!!.moveToNext()) {
                val address = cursor.getString(cursor.getColumnIndexOrThrow(ServerListContract.COLUMN_ADDRESS))
                activeFlags[address] = cursor.getInt(cursor.getColumnIndexOrThrow(ServerListContract.COLUMN_ACTIVE))
            }
            assertEquals(
                mapOf(
                    "https://old.example.net" to 0,
                    "https://push.example.net" to 1
                ),
                activeFlags
            )
        }
    }

    @Test
    fun queryReturnsNothingForForeignPath() {
        val foreign: Uri = ServerListContract.contentUri().buildUpon().appendPath("other").build()
        assertNull(context.contentResolver.query(foreign, null, null, null, null))
    }

    @Test
    fun emptyListGivesEmptyCursor() {
        context.contentResolver.query(ServerListContract.contentUri(), null, null, null, null).use { cursor ->
            assertNotNull(cursor)
            assertEquals(0, cursor!!.count)
        }
    }

    @Test
    fun insertIsRejected() {
        assertThrows(UnsupportedOperationException::class.java) {
            context.contentResolver.insert(ServerListContract.contentUri(), ContentValues())
        }
    }

    @Test
    fun updateIsRejected() {
        assertThrows(UnsupportedOperationException::class.java) {
            context.contentResolver.update(
                ServerListContract.contentUri(),
                ContentValues(),
                null,
                null
            )
        }
    }

    @Test
    fun deleteIsRejected() {
        assertThrows(UnsupportedOperationException::class.java) {
            context.contentResolver.delete(ServerListContract.contentUri(), null, null)
        }
    }
}
