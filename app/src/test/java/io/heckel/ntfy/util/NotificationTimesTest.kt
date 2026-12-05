package io.heckel.ntfy.util

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Подпись времени в объединённом списке уведомлений: границы календарного дня
 * и формат «ЧЧ:мм». Часовой пояс передаётся явно, поэтому тест не зависит
 * от машины и от перехода на летнее время.
 */
class NotificationTimesTest {
    private val utc = TimeZone.getTimeZone("UTC")

    /** Сегодняшнее уведомление показывает время, а не «вчера». */
    @Test
    fun todayUsesClock() {
        val now = utcMillis(2026, Calendar.DECEMBER, 5, 15, 0)
        val timestamp = utcMillis(2026, Calendar.DECEMBER, 5, 14, 32) / 1000
        assertEquals(NotificationDay.TODAY, notificationDay(timestamp, now, utc))
        assertEquals("14:32", notificationClock(timestamp, utc, Locale.US))
    }

    /** 23:59 и 00:01 следующего дня — разные календарные дни, а не «сегодня». */
    @Test
    fun midnightSplitsDays() {
        val now = utcMillis(2026, Calendar.DECEMBER, 6, 0, 1)
        val timestamp = utcMillis(2026, Calendar.DECEMBER, 5, 23, 59) / 1000
        assertEquals(NotificationDay.YESTERDAY, notificationDay(timestamp, now, utc))
    }

    /** Вчерашний день через границу месяца. */
    @Test
    fun yesterdayAcrossMonthBoundary() {
        val now = utcMillis(2026, Calendar.MARCH, 1, 0, 30)
        val timestamp = utcMillis(2026, Calendar.FEBRUARY, 28, 23, 30) / 1000
        assertEquals(NotificationDay.YESTERDAY, notificationDay(timestamp, now, utc))
    }

    /** Всё старше вчерашнего — короткая дата, а не «вчера». */
    @Test
    fun olderThanYesterday() {
        val now = utcMillis(2026, Calendar.DECEMBER, 5, 12, 0)
        val timestamp = utcMillis(2026, Calendar.DECEMBER, 3, 12, 0) / 1000
        assertEquals(NotificationDay.EARLIER, notificationDay(timestamp, now, utc))
    }

    /**
     * День перехода на летнее время в Europe/Berlin (29.03.2026, сутки 23 часа):
     * вчерашнее уведомление остаётся вчерашним, разница в миллисекундах
     * на границу дня не влияет.
     */
    @Test
    fun yesterdayAcrossDstChange() {
        val zone = TimeZone.getTimeZone("Europe/Berlin")
        val now = localMillis(zone, 2026, Calendar.MARCH, 30, 12, 0)
        val timestamp = localMillis(zone, 2026, Calendar.MARCH, 29, 12, 0) / 1000
        assertEquals(NotificationDay.YESTERDAY, notificationDay(timestamp, now, zone))
    }

    private fun utcMillis(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int
    ): Long = localMillis(utc, year, month, day, hour, minute)

    private fun localMillis(
        zone: TimeZone,
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int
    ): Long {
        return Calendar.getInstance(zone).apply {
            clear()
            set(year, month, day, hour, minute, 0)
        }.timeInMillis
    }
}