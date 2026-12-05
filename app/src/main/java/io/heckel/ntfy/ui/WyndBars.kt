package io.heckel.ntfy.ui

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Color
import androidx.core.view.WindowInsetsControllerCompat
import com.google.android.material.color.MaterialColors

/**
 * Системные полосы экранов редизайна — тот же приём, что в предпросмотре,
 * с которого снимались кадры: полосы окрашиваются в цвет фона, значки тёмные
 * на бумаге и светлые в тёмной теме.
 *
 * `enableEdgeToEdge()` здесь не подходит: на Android до 15 он кладёт на
 * панель навигации светлую вуаль, и она отличается от бумажной на принятых
 * кадрах. На Android 15+ система рисует окно от края до края сама, и за
 * полосами оказывается фон разметки.
 */
object WyndBars {
    // Цвета полос устарели на Android 15+: там окно рисуется от края до края
    // и задание цвета ни на что не влияет; на более старых версиях нужны.
    @Suppress("DEPRECATION")
    fun apply(activity: Activity) {
        val background = MaterialColors.getColor(
            activity.window.decorView, android.R.attr.colorBackground, Color.TRANSPARENT
        )
        activity.window.statusBarColor = background
        activity.window.navigationBarColor = background
        val dark = (activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        WindowInsetsControllerCompat(activity.window, activity.window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
}
