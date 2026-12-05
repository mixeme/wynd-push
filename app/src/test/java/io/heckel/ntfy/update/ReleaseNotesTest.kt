package io.heckel.ntfy.update

import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseNotesTest {
    @Test
    fun stripsInlineMarkdown() {
        val text = "Новая иконка **в стиле Wynd**, файл `wynd-push.apk`."
        assertEquals(
            "Новая иконка в стиле Wynd, файл wynd-push.apk.",
            ReleaseNotes.plain(text)
        )
    }

    /** Строку о двух APK экран обновления не показывает: файл он выбирает сам. */
    @Test
    fun dropsAssetNote() {
        val notes = "- Новая иконка\n- Баннер обновления"
        val note = "\n\nУстанавливать нужно **`wynd-push.apk`**. Файл `wynd-push-unsigned.apk` — тот же APK до подписи; установить его нельзя."
        assertEquals(notes, ReleaseNotes.plain(notes + note))
    }

    /** Похожий, но обычный абзац пользователя не выбрасываем. */
    @Test
    fun keepsParagraphAboutInstallingWithoutUnsigned() {
        val text = "Устанавливать нужно только на телефон с Android 8 или новее."
        assertEquals(text, ReleaseNotes.plain(text))
    }

    /** GitHub переносит строки с отступом; на экране это выглядело центрированием. */
    @Test
    fun stripsWrappedLineIndentation() {
        val text = "- Приложение больше не называет себя ntfy:\n" +
            "  оно везде «Wynd Push» — строка версии,\n" +
            "  описание UnifiedPush."
        assertEquals(
            "- Приложение больше не называет себя ntfy:\n" +
                "оно везде «Wynd Push» — строка версии,\n" +
                "описание UnifiedPush.",
            ReleaseNotes.plain(text)
        )
    }

    @Test
    fun keepsPlainText() {
        assertEquals(
            "Новая иконка: лоток с двумя листами.",
            ReleaseNotes.plain("Новая иконка: лоток с двумя листами.")
        )
    }

    @Test
    fun showsLinkAsTextAndAddress() {
        assertEquals(
            "Подробности (ссылка (https://example/1)).",
            ReleaseNotes.plain("Подробности ([ссылка](https://example/1)).")
        )
    }

    @Test
    fun emptyStaysEmpty() {
        assertEquals("", ReleaseNotes.plain(""))
    }

    /** «Что нового» в настройках показывает раздел установленной версии. */
    @Test
    fun picksTheInstalledVersionSection() {
        val notes = """
            # Что нового в Wynd Push

            ## 0.1.4

            - Приложение везде «Wynd Push».

            ## 0.1.3

            - Баннер обновления больше не остаётся.
        """.trimIndent()
        assertEquals(
            "- Приложение везде «Wynd Push».",
            ReleaseNotes.currentVersion(notes, "0.1.4")
        )
        assertEquals(
            "- Баннер обновления больше не остаётся.",
            ReleaseNotes.currentVersion(notes, "0.1.3")
        )
    }

    @Test
    fun unknownVersionHasNoNotes() {
        assertEquals("", ReleaseNotes.currentVersion("## 0.1.4\n\n- Текст", "0.2.0"))
    }
}
