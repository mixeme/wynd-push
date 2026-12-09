package io.heckel.ntfy.update

/**
 * Решает, пора ли снова спрашивать GitHub о новой версии.
 *
 * Проверка обновления стоит сетевого запроса и идёт в фоне при старте
 * процесса; пока доставщик резидентно живёт в памяти, без троттлинга
 * новый выпуск замечался бы только через перезапуск (C230), а без
 * ограничения частоты — долбил бы GitHub при каждом разворачивании.
 */
object UpdateThrottle {
    /** Фоновая проверка при старте процесса и затем раз в 12 часов. */
    const val BACKGROUND_INTERVAL_MILLIS = 12L * 60 * 60 * 1000

    /** Проверка при возврате на главный экран — не чаще раза в час. */
    const val RESUME_INTERVAL_MILLIS = 60L * 60 * 1000

    /** Проверять, если ещё ни разу не проверяли или прошло не меньше [intervalMillis]. */
    fun shouldCheck(lastCheckMillis: Long, nowMillis: Long, intervalMillis: Long): Boolean =
        lastCheckMillis <= 0 || nowMillis < lastCheckMillis ||
                nowMillis - lastCheckMillis >= intervalMillis
}
