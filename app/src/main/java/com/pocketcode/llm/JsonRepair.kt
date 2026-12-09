package com.pocketcode.llm

/**
 * Чинит типичный мусор в аргументах вызова инструмента у слабых моделей: текст вокруг JSON,
 * висячие запятые. Оборванный поток НЕ достраивает: иначе недописанный write_file молча
 * запишет половину файла. Безопасно вызывать только после того, как обычный разбор не удался.
 */
object JsonRepair {
    fun sanitize(raw: String): String {
        val text = raw.trim()
        if (text.isEmpty()) return "{}"
        // Болтовня до объекта: «Конечно! {"path": ...}»
        val start = text.indexOf('{')
        if (start < 0) return text
        // Конец первого СБАЛАНСИРОВАННОГО объекта, с учётом строк и экранирования:
        // lastIndexOf('}') не годится, он может попасть внутрь строки с содержимым файла.
        var depth = 0
        var inStr = false
        var esc = false
        var end = -1
        for (i in start until text.length) {
            val ch = text[i]
            when {
                esc -> esc = false
                inStr && ch == '\\' -> esc = true
                ch == '"' -> inStr = !inStr
                !inStr && ch == '{' -> depth++
                !inStr && ch == '}' -> {
                    depth--
                    if (depth == 0) {
                        end = i
                        break
                    }
                }
            }
        }
        // Обрыв (незакрытая строка или скобка): возвращаем как есть, пусть разбор честно упадёт.
        if (end < 0) return text.substring(start)
        return Regex(""",\s*([}\]])""").replace(text.substring(start, end + 1), "$1")
    }
}
