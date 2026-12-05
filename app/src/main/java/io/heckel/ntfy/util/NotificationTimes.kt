package io.heckel.ntfy.util

import android.content.Context
import io.heckel.ntfy.R
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Подпись времени в объединённом списке уведомлений приложения.
 *
 * Принятый кадр 05.12.2026 показывает три вида: «14:32» для сегодняшних,
 * «вчера» для вчерашних и короткую дату для более старых. Календарный день
 * считается в часовом поясе устройства: уведомление в 23:59 и следующее
 * в 00:01 — разные дни, даже если между ними минуты. Сравнение по
 * YEAR/DAY_OF_YEAR выбрано вместо разницы в миллисекундах, потому что в дни
 * перехода на летнее время сутки длятся 23 или 25 часов.
 */
enum class NotificationDay {
    TODAY,
    YESTERDAY,
    EARLIER
}

/**
 * Календарный день уведомления относительно [nowMillis].
 *
 * [zone] — параметр для тестов: на устройстве берётся пояс по умолчанию.
 */
fun notificationDay(
    timestampSecs: Long,
    nowMillis: Long,
    zone: TimeZone = TimeZone.getDefault()
): NotificationDay {
    val then = calendar(timestampSecs * 1000L, zone)
    val now = calendar(nowMillis, zone)
    val yesterday = calendar(nowMillis, zone).apply { add(Calendar.DAY_OF_YEAR, -1) }
    return when {
        sameDay(then, now) -> NotificationDay.TODAY
        sameDay(then, yesterday) -> NotificationDay.YESTERDAY
        else -> NotificationDay.EARLIER
    }
}

/** Время «ЧЧ:мм» в поясе [zone]; формат 24-часовой, как в принятом кадре. */
fun notificationClock(
    timestampSecs: Long,
    zone: TimeZone = TimeZone.getDefault(),
    locale: Locale = Locale.getDefault()
): String {
    val format = SimpleDateFormat("HH:mm", locale)
    format.timeZone = zone
    return format.format(Date(timestampSecs * 1000L))
}

/** Готовая подпись для строки уведомления: время, «вчера» или короткая дата. */
fun formatNotificationTime(
    context: Context,
    timestampSecs: Long,
    nowMillis: Long = System.currentTimeMillis(),
    zone: TimeZone = TimeZone.getDefault()
): String {
    return when (notificationDay(timestampSecs, nowMillis, zone)) {
        NotificationDay.TODAY -> notificationClock(timestampSecs, zone)
        NotificationDay.YESTERDAY -> context.getString(R.string.main_item_date_yesterday)
        NotificationDay.EARLIER -> {
            val format = DateFormat.getDateInstance(DateFormat.SHORT)
            format.timeZone = zone
            format.format(Date(timestampSecs * 1000L))
        }
    }
}

private fun calendar(millis: Long, zone: TimeZone): Calendar {
    return Calendar.getInstance(zone).apply { timeInMillis = millis }
}

private fun sameDay(a: Calendar, b: Calendar): Boolean {
    return a.get(Calendar.ERA) == b.get(Calendar.ERA) &&
        a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
        a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
}