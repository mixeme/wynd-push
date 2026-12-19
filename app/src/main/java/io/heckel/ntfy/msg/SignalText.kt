package io.heckel.ntfy.msg

import com.google.gson.JsonParser
import com.google.gson.JsonSyntaxException

/**
 * Текст уведомления для показа в приложении (C231).
 *
 * UnifiedPush присылает тело байтами: после расшифровки это JSON-сигнал
 * Wynd (`title`, `body`). Экран «Уведомления приложения» раньше показывал
 * сырой base64-блоб, потому что брал `notification.message` как есть —
 * теперь заголовок и текст вынимаются отсюда.
 *
 * Разбор отделён от экрана, чтобы правило (какой заголовок показывать,
 * что считать текстом) проверялось обычным тестом без Android. Используем
 * Gson, а не org.json: org.json в среде юнит-тестов Android заглушён и
 * бросает UnsupportedOperationException.
 */
object SignalText {
    /**
     * C241*: содержимое без расшифровки скрываем — в списке вместо сырого
     * шифротекста заглушка. Заглушку передаёт экран (ресурс в unit-тестах
     * недоступен).
     */
    fun display(rawTitle: String, rawMessage: String, decoded: String, placeholder: String): Pair<String, String> {
        val signal = parse(decoded)
        val readable = signal.first.isNotBlank() || signal.second.isNotBlank() || isReadableText(decoded)
        val title = rawTitle.ifBlank { signal.first }
        val body = when {
            rawTitle.isNotBlank() -> decoded
            signal.second.isNotBlank() -> signal.second
            else -> ""
        }
        val shownTitle = title.ifBlank { decoded.ifBlank { rawMessage } }
        val shownBody = if (shownTitle == body) "" else body
        if (!readable) {
            // Нечитаемое содержимое (шифротекст) — скрываем, заглушка вместо него.
            return Pair(rawTitle.ifBlank { placeholder }, "")
        }
        return Pair(shownTitle, shownBody)
    }

    /** Текст читается человеком: без управляющих символов и замен U+FFFD. */
    fun isReadableText(text: String): Boolean {
        if (text.isBlank()) return false
        for (code in text) {
            if (code == '\uFFFD') return false
            val type = Character.getType(code.code.toInt())
            if (type == Character.CONTROL.toInt() || type == Character.FORMAT.toInt() ||
                type == Character.PRIVATE_USE.toInt() || type == Character.UNASSIGNED.toInt()
            ) return false
        }
        return true
    }

    fun parse(decoded: String): Pair<String, String> {
        if (decoded.isBlank()) return Pair("", "")
        return try {
            val obj = JsonParser.parseString(decoded).asJsonObject
            Pair(
                obj.get("title")?.asString ?: "",
                obj.get("body")?.asString ?: ""
            )
        } catch (_: Exception) {
            Pair("", "")
        }
    }
}

