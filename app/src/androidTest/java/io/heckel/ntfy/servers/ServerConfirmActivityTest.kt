package io.heckel.ntfy.servers

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.heckel.ntfy.R
import io.heckel.ntfy.db.Repository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Контракт экрана подтверждения (план 76, шаг 6; реестр §38).
 *
 * Экран exported: чужое приложение открывает его, но настройка не меняется
 * до нажатия; Wynd получает список через provider и переключает адрес
 * после подтверждения. Проверяется на устройстве/эмуляторе: доступность
 * экрана, неизменность до нажатия, перевод активного адреса после нажатия.
 * Переключение подписок (NEW_ENDPOINT) покрыто модульными тестами
 * [ServerSwitcherTest] и [SubscriptionSwitcherTest]; здесь подписок нет.
 */
@RunWith(AndroidJUnit4::class)
class ServerConfirmActivityTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val address = "push.example.net"
    private val normalized = "https://push.example.net"

    @Before
    fun cleanState() {
        context.getSharedPreferences(Repository.SHARED_PREFS_ID, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    private fun servers(): KnownServers = KnownServers.from(context)

    private fun intent(action: String, withAddress: Boolean = true, referrer: Uri? = null): Intent {
        val intent = Intent(context, ServerConfirmActivity::class.java).setAction(action)
        if (withAddress) {
            intent.putExtra(ServerListContract.EXTRA_ADDRESS, address)
        }
        referrer?.let { intent.putExtra(Intent.EXTRA_REFERRER, it) }
        return intent
    }

    private fun waitDestroyed(scenario: ActivityScenario<*>) {
        val deadline = SystemClock.elapsedRealtime() + 10_000
        while (SystemClock.elapsedRealtime() < deadline) {
            if (scenario.state == Lifecycle.State.DESTROYED) return
            SystemClock.sleep(100)
        }
        assertTrue("Экран не закрылся за 10 секунд", scenario.state == Lifecycle.State.DESTROYED)
    }

    private fun waitUntil(message: String, timeoutMs: Long = 10_000, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            if (condition()) return
            SystemClock.sleep(100)
        }
        assertTrue(message, condition())
    }

    @Test
    fun missingAddressFinishesWithoutChanges() {
        val scenario = ActivityScenario.launchActivityForResult<ServerConfirmActivity>(
            intent(ServerListContract.ACTION_ACTIVATE, withAddress = false)
        )
        waitDestroyed(scenario)
        assertEquals(Activity.RESULT_CANCELED, scenario.result.resultCode)
        assertNull(servers().active())
    }

    @Test
    fun unknownActionFinishesWithoutChanges() {
        val scenario = ActivityScenario.launchActivityForResult<ServerConfirmActivity>(
            intent("mixeme.wynd.push.action.UNKNOWN")
        )
        waitDestroyed(scenario)
        assertNull(servers().active())
    }

    @Test
    fun cancelKeepsEverythingUnchanged() {
        servers().ensure("old.example.net")

        val scenario = ActivityScenario.launchActivityForResult<ServerConfirmActivity>(
            intent(ServerListContract.ACTION_ACTIVATE)
        )
        // Экран открыт, настройка ещё не тронута.
        onView(withId(R.id.server_confirm_action)).check(matches(isDisplayed()))
        assertNull(servers().active())
        assertEquals(listOf("https://old.example.net"), servers().list())

        onView(withId(R.id.server_confirm_cancel)).perform(click())
        waitDestroyed(scenario)
        assertNull(servers().active())
        assertEquals(listOf("https://old.example.net"), servers().list())
    }

    @Test
    fun confirmSwitchesActiveServerAfterTap() {
        val scenario = ActivityScenario.launchActivityForResult<ServerConfirmActivity>(
            intent(ServerListContract.ACTION_ACTIVATE)
        )
        // Экран показывает нормализованный адрес (как его хранит доставщик).
        onView(withId(R.id.server_confirm_address)).check(matches(withText(normalized)))
        assertNull(servers().active())

        onView(withId(R.id.server_confirm_action)).perform(click())
        waitUntil("Активный адрес не сменился после подтверждения") {
            servers().active() == normalized
        }
        waitDestroyed(scenario)
        assertEquals(Activity.RESULT_OK, scenario.result.resultCode)
        assertEquals(
            normalized,
            scenario.result.resultData?.getStringExtra(ServerListContract.EXTRA_ADDRESS)
        )
        assertEquals(listOf(normalized), servers().list())
    }

    @Test
    fun confirmForCallingAppBecomesItsDefault() {
        val caller = Uri.parse("android-app://ru.mixeme.wynd")
        val scenario = ActivityScenario.launchActivityForResult<ServerConfirmActivity>(
            intent(ServerListContract.ACTION_ACTIVATE, referrer = caller)
        )
        onView(withId(R.id.server_confirm_action)).perform(click())

        waitUntil("Адрес вызывающего приложения не стал активным") {
            servers().active() == normalized
        }
        waitDestroyed(scenario)
    }

    @Test
    fun ensureAddsAddressWithoutSwitching() {
        val scenario = ActivityScenario.launchActivityForResult<ServerConfirmActivity>(
            intent(ServerListContract.ACTION_ENSURE)
        )
        onView(withId(R.id.server_confirm_action)).perform(click())

        waitUntil("Адрес не добавлен в известные") {
            servers().list().contains(normalized)
        }
        waitDestroyed(scenario)
        assertEquals(Activity.RESULT_OK, scenario.result.resultCode)
        assertNull("ENSURE не должен менять активный сервер", servers().active())
    }

    @Test
    fun alreadyActiveAddressOffersCloseOnly() {
        servers().activate(address)

        // Без реферера вызывающий неизвестен, и активный адрес уже стоит:
        // экран предлагает только закрыть, ничего не переключая.
        val scenario = ActivityScenario.launchActivityForResult<ServerConfirmActivity>(
            intent(ServerListContract.ACTION_ACTIVATE)
        )
        onView(withId(R.id.server_confirm_heading)).check(
            matches(withText(R.string.server_confirm_activate_heading))
        )
        onView(withId(R.id.server_confirm_text)).check(
            matches(withText(R.string.server_confirm_already_active))
        )
        onView(withId(R.id.server_confirm_action)).check(
            matches(withText(R.string.server_confirm_close))
        )
        onView(withId(R.id.server_confirm_action)).perform(click())
        waitDestroyed(scenario)
        assertEquals(normalized, servers().active())
    }
}
