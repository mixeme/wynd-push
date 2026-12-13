package io.heckel.ntfy.update

import android.content.Context
import android.content.SharedPreferences
import io.heckel.ntfy.BuildConfig

/**
 * The newest release found by [UpdateChecker], kept between launches so the
 * main screen can show the banner without a network request on every resume.
 */
class UpdateStore(context: Context) {
    private val prefs = context.getSharedPreferences("Update", Context.MODE_PRIVATE)

    /**
     * C225: проверка обновлений идёт в фоне (`Application.onCreate`), а экран
     * читает store в `onResume` — на холодном запуске баннер не успевал
     * появиться, если проверка заканчивалась позже. Слушатель prefs будит
     * экран сразу после [save]/[clear], не дожидаясь следующего `onResume`.
     */
    fun listen(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun unlisten(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    fun available(): ReleaseInfo? {
        val version = prefs.getString(KEY_VERSION, null) ?: return null
        val code = prefs.getLong(KEY_CODE, 0)
        // C204: сохранённое предложение живёт между запусками и после
        // установки устаревает. Показываем баннер, только если сохранённая
        // версия новее установленной; иначе телефон предлагал бы ту же
        // версию и после обновления, и после перезапуска.
        if (!shouldShow(code, BuildConfig.VERSION_CODE.toLong())) return null
        val apkUrl = prefs.getString(KEY_APK_URL, null) ?: return null
        val pageUrl = prefs.getString(KEY_PAGE_URL, null) ?: return null
        return ReleaseInfo(
            version = version,
            versionCode = code,
            apkUrl = apkUrl,
            pageUrl = pageUrl,
            sha256 = prefs.getString(KEY_SHA256, null),
            notes = prefs.getString(KEY_NOTES, null)
        )
    }

    fun save(release: ReleaseInfo) {
        prefs.edit()
            .putString(KEY_VERSION, release.version)
            .putLong(KEY_CODE, release.versionCode)
            .putString(KEY_APK_URL, release.apkUrl)
            .putString(KEY_PAGE_URL, release.pageUrl)
            .putString(KEY_SHA256, release.sha256)
            .putString(KEY_NOTES, release.notes)
            .apply()
    }

    fun clear() {
        prefs.edit().remove(KEY_VERSION).remove(KEY_CODE).remove(KEY_APK_URL)
            .remove(KEY_PAGE_URL).remove(KEY_SHA256).remove(KEY_NOTES).apply()
    }

    fun lastNotifiedVersionCode(): Long = prefs.getLong(KEY_NOTIFIED, 0L)
    fun markNotified(code: Long) {
        prefs.edit().putLong(KEY_NOTIFIED, code).apply()
    }

    internal companion object {
        const val KEY_VERSION = "version"
        const val KEY_CODE = "versionCode"
        const val KEY_APK_URL = "apkUrl"
        const val KEY_PAGE_URL = "pageUrl"
        const val KEY_SHA256 = "sha256"
        const val KEY_NOTES = "notes"
        const val KEY_NOTIFIED = "notifiedVersionCode"

        /**
         * Баннер обновления нужен только для версии новее установленной.
         * Отдельная чистая функция — её проверяет UpdateStoreTest (C204).
         */
        fun shouldShow(storedCode: Long, currentCode: Long): Boolean = storedCode > currentCode
    }
}
