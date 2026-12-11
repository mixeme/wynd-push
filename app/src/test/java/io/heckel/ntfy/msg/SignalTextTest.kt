package io.heckel.ntfy.msg

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Тесты разбора сигнала Wynd для экрана «Уведомления приложения» (C231).
 *
 * Без этих правил экран показывал сырой base64-блоб вместо читаемого
 * заголовка и текста — JSON-сигнал внутри UnifiedPush-сообщения не
 * разбирался.
 */
class SignalTextTest {

    @Test
    fun `parse extracts title and body from JSON signal`() {
        val (title, body) = SignalText.parse("""{"type":"post","title":"Новый комментарий","body":"Привет!"}""")
        assertEquals("Новый комментарий", title)
        assertEquals("Привет!", body)
    }

    @Test
    fun `parse returns empty for non-JSON text`() {
        val (title, body) = SignalText.parse("just plain text")
        assertEquals("", title)
        assertEquals("", body)
    }

    @Test
    fun `parse returns empty for blank input`() {
        val (title, body) = SignalText.parse("")
        assertEquals("", title)
        assertEquals("", body)
    }

    @Test
    fun `parse handles missing fields gracefully`() {
        val (title, body) = SignalText.parse("""{"type":"test"}""")
        assertEquals("", title)
        assertEquals("", body)
    }

    @Test
    fun `display shows signal title when ntfy title is blank`() {
        val (shownTitle, shownBody) = SignalText.display(
            rawTitle = "",
            rawMessage = "base64blob",
            decoded = """{"type":"post","title":"Комментарий от Алисы","body":"Как дела?"}"""
        )
        assertEquals("Комментарий от Алисы", shownTitle)
        assertEquals("Как дела?", shownBody)
    }

    @Test
    fun `display keeps ntfy title and shows decoded as body when title is set`() {
        val (shownTitle, shownBody) = SignalText.display(
            rawTitle = "Wynd",
            rawMessage = "base64blob",
            decoded = """{"type":"post","title":"Новый пост","body":"Текст поста"}"""
        )
        assertEquals("Wynd", shownTitle)
        // При установленном ntfy title телом становится расшифрованное сообщение
        assertEquals("""{"type":"post","title":"Новый пост","body":"Текст поста"}""", shownBody)
    }

    @Test
    fun `display falls back to decoded text when no title anywhere`() {
        val (shownTitle, shownBody) = SignalText.display(
            rawTitle = "",
            rawMessage = "raw",
            decoded = "Просто текст уведомления"
        )
        assertEquals("Просто текст уведомления", shownTitle)
        assertEquals("", shownBody)
    }

    @Test
    fun `display does not duplicate title in body`() {
        // Когда заголовок и расшифровка совпадают — тело пустое.
        val (shownTitle, shownBody) = SignalText.display(
            rawTitle = "",
            rawMessage = "",
            decoded = "Заголовок"
        )
        assertEquals("Заголовок", shownTitle)
        assertEquals("", shownBody)
    }

    @Test
    fun `display uses signal body when title comes from signal`() {
        val (shownTitle, shownBody) = SignalText.display(
            rawTitle = "",
            rawMessage = "base64",
            decoded = """{"type":"post","title":"Новый пост","body":"Содержимое"}"""
        )
        assertEquals("Новый пост", shownTitle)
        assertEquals("Содержимое", shownBody)
    }
}