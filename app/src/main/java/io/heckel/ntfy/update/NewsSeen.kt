package io.heckel.ntfy.update

import android.content.Context
import android.content.SharedPreferences

/**
 * Отметка о просмотре «Что нового» — аналог wynd:news-read в основном Wynd.
 * Хранится локально: список версий живёт в бандленном whatsnew.md, а отметка —
 * на устройстве.
 */
object NewsSeen {
    private const val PREFS = "News"
    private const val KEY_SEEN = "seenVersion"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Версия, которую человек уже видел (или пусто). */
    fun seenVersion(context: Context): String = prefs(context).getString(KEY_SEEN, "").orEmpty()

    /** Есть непросмотренная запись — свежая версия отличается от просмотренной. */
    fun hasUnseen(context: Context, latestVersion: String): Boolean =
        latestVersion.isNotEmpty() && seenVersion(context) != latestVersion

    /** Отметить свежую запись просмотренной. */
    fun markSeen(context: Context, version: String) {
        prefs(context).edit().putString(KEY_SEEN, version).apply()
    }
}
