package io.heckel.ntfy.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateThrottleTest {
    @Test
    fun firstCheckAlwaysRuns() {
        // Ни разу не проверяли — проверяем немедленно.
        assertTrue(UpdateThrottle.shouldCheck(0, 1_000_000, UpdateThrottle.RESUME_INTERVAL_MILLIS))
    }

    @Test
    fun resumeCheckWaitsAnHour() {
        val hour = UpdateThrottle.RESUME_INTERVAL_MILLIS
        // 59 минут — рано, ровно час — пора.
        assertFalse(UpdateThrottle.shouldCheck(1_000_000, 1_000_000 + hour - 1, hour))
        assertTrue(UpdateThrottle.shouldCheck(1_000_000, 1_000_000 + hour, hour))
    }

    @Test
    fun backgroundCheckWaitsTwelveHours() {
        val halfDay = UpdateThrottle.BACKGROUND_INTERVAL_MILLIS
        assertFalse(UpdateThrottle.shouldCheck(1_000_000, 1_000_000 + halfDay - 1, halfDay))
        assertTrue(UpdateThrottle.shouldCheck(1_000_000, 1_000_000 + halfDay, halfDay))
    }

    @Test
    fun clockSkewStillChecks() {
        // Перевод часов назад не должен замораживать проверки навсегда.
        assertTrue(UpdateThrottle.shouldCheck(2_000_000, 1_000_000, UpdateThrottle.RESUME_INTERVAL_MILLIS))
    }
}
