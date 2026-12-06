package io.heckel.ntfy.update

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * C225: экран должен узнать о найденном обновлении сразу после проверки.
 *
 * Проверка идёт в фоне (`Application.onCreate`), а баннер рисуется по
 * `UpdateStore.available()`. Без уведомления о записи баннер появлялся только
 * при следующем `onResume` — на холодном запуске его не было.
 */
@RunWith(AndroidJUnit4::class)
class UpdateStoreListenerTest {
    private fun release(code: Long = 999_009) = ReleaseInfo(
        version = "9.9.9",
        versionCode = code,
        apkUrl = "https://example.com/wynd-push.apk",
        pageUrl = "https://example.com/release",
        sha256 = null,
        notes = null
    )

    @Test
    fun saveNotifiesRegisteredListenerAndAvailableSeesIt() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = UpdateStore(context)
        val latch = CountDownLatch(1)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            latch.countDown()
        }

        store.clear()
        store.listen(listener)
        try {
            store.save(release())
            // apply() уведомляет слушателей на главном потоке; тест ждёт с
            // запасом, чтобы не зависеть от загрузки устройства.
            assertTrue("listener did not fire after save", latch.await(5, TimeUnit.SECONDS))
            assertEquals("9.9.9", store.available()?.version)
            assertEquals(999_009L, store.available()?.versionCode)
        } finally {
            store.unlisten(listener)
            store.clear()
        }
    }

    @Test
    fun clearNotifiesRegisteredListener() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = UpdateStore(context)
        val latch = CountDownLatch(1)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            latch.countDown()
        }

        store.save(release())
        store.listen(listener)
        try {
            store.clear()
            assertTrue("listener did not fire after clear", latch.await(5, TimeUnit.SECONDS))
            assertNull(store.available())
        } finally {
            store.unlisten(listener)
            store.clear()
        }
    }

    @Test
    fun unlistenStopsNotifications() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = UpdateStore(context)
        val latch = CountDownLatch(1)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            latch.countDown()
        }

        store.clear()
        store.listen(listener)
        store.unlisten(listener)
        store.save(release())
        try {
            // После unlisten вызова быть не должно: ждём коротко и проверяем,
            // что счётчик не сработал.
            assertFalse("listener fired after unlisten", latch.await(1, TimeUnit.SECONDS))
        } finally {
            store.clear()
        }
    }
}
