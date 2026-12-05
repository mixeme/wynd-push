package io.heckel.ntfy.update

/**
 * Заметки выпуска приходят из тела GitHub-релиза как есть: там допустим
 * Markdown (в 0.1.1 — `**` и обратные кавычки), а экран обновления —
 * обычный TextView. Снимаем инлайн-разметку, не меняя текст по смыслу
 * (C205).
 */
object ReleaseNotes {
    private val link = Regex("\\[([^\\]]+)]\\(([^)]+)\\)")
    private val bold = Regex("\\*\\*(.+?)\\*\\*")
    private val code = Regex("`([^`]+)`")
    private val paragraphSplit = Regex("\\n\\s*\\n")

    /**
     * «Подпись» дописывает к описанию выпуска абзац о двух APK: рядом с
     * подписанным лежит unsigned для проверки удостоверения сборки. Экран
     * обновления сам качает подписанный файл, и выбирать пользователю нечего,
     * поэтому такой абзац не показываем — даже если выпуск подписан старой
     * версией инструмента, которая эту строку ещё добавляла.
     */
    private fun isAssetNote(paragraph: String): Boolean {
        val text = paragraph.trim()
        return text.startsWith("Устанавливать нужно") && text.contains("unsigned")
    }

    fun plain(text: String): String = text
        .split(paragraphSplit)
        .filterNot(::isAssetNote)
        // GitHub переносит длинные строки тела релиза с отступом в два
        // пробела. TextView рисует такой отступ как есть, и заметки выглядят
        // выровненными по центру. Снимаем отступы у каждой строки; порядок
        // строк и пустые строки между абзацами сохраняются.
        .joinToString("\n\n") { paragraph ->
            paragraph.lines().joinToString("\n") { it.trim() }
        }
        .replace(link, "$1 ($2)")
        .replace(bold, "$1")
        .replace(code, "$1")

    private val versionHeading = Regex("(?m)^##\\s+(\\S+)\\s*$")

    /**
     * Раздел `## <version>` из whatsnew.md — заметки установленной версии
     * для строки «Что нового» в настройках. Раздела с такой версией нет —
     * пустая строка.
     */
    fun currentVersion(text: String, version: String): String {
        var start = -1
        var end = text.length
        for (match in versionHeading.findAll(text)) {
            if (start >= 0) {
                end = match.range.first
                break
            }
            if (match.groupValues[1] == version) {
                start = match.range.last + 1
            }
        }
        if (start < 0) return ""
        return plain(text.substring(start, end)).trim()
    }
}
