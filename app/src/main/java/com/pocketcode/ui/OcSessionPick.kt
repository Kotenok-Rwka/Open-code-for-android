package com.pocketcode.ui

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Чистая логика выбора беседы OpenCode: без Android, чтобы проверять юнит-тестами. */
object OcSessionPick {
    class Found(val id: String, val title: String)

    private val idRx = Regex("[A-Za-z0-9_\\-]{3,80}")
    // Только явное «беседа не найдена»: иначе текст инструмента или лога со словом session сбрасывал беседу
    private val missingRx = Regex("(?i)(session\\s+not\\s+found|session\\s+[A-Za-z0-9_-]{3,80}\\s+not\\s+found|notfounderror:\\s*session)")

    /** Самая свежая беседа из вывода `opencode session list --format json -n 1`; null, если разобрать нельзя. */
    fun latest(raw: String): Found? {
        val text = raw.lines().filterNot { it.trim().startsWith("[код выхода") || it.trim().startsWith("[таймаут") }.joinToString("\n")
        val start = text.indexOf('[')
        if (start < 0) return null
        val arr = try { Json.parseToJsonElement(text.substring(start)) as? JsonArray } catch (e: Exception) { null } ?: return null
        val first = arr.firstOrNull() as? JsonObject ?: return null
        val id = (first["id"] as? JsonPrimitive)?.content?.trim().orEmpty()
        if (!idRx.matches(id)) return null
        val title = (first["title"] as? JsonPrimitive)?.content.orEmpty().trim()
        return Found(id, title)
    }

    /** Название беседы с этим id из вывода `opencode session list --format json`; null, если не нашлось. */
    fun titleFor(raw: String, id: String): String? {
        val text = raw.lines().filterNot { it.trim().startsWith("[код выхода") || it.trim().startsWith("[таймаут") }.joinToString("\n")
        val start = text.indexOf('[')
        if (start < 0) return null
        val arr = try { Json.parseToJsonElement(text.substring(start)) as? JsonArray } catch (e: Exception) { null } ?: return null
        val o = arr.filterIsInstance<JsonObject>().firstOrNull { (it["id"] as? JsonPrimitive)?.content == id } ?: return null
        return (o["title"] as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() }
    }

    /** Переписка из `opencode session export` 2.x: пары «роль — текст»; пусто, если формат другой. */
    fun v2Texts(tree: JsonElement): List<Pair<String?, String>> {
        val out = mutableListOf<Pair<String?, String>>()
        fun text(o: JsonObject, key: String) = (o[key] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
        fun walk(el: JsonElement) {
            if (el is JsonArray) el.forEach { walk(it) }
            if (el !is JsonObject) return
            val content = el["content"] as? JsonArray
            when {
                text(el, "type") == "user" && text(el, "text").isNotBlank() -> out += "user" to text(el, "text")
                text(el, "type") == "assistant" && content != null -> content.filterIsInstance<JsonObject>().forEach { p ->
                    if (text(p, "type") == "text" && text(p, "text").isNotBlank()) out += "assistant" to text(p, "text")
                    if (text(p, "type") == "tool") out += "assistant" to "🔧 " + text(p, "name").ifBlank { "инструмент" }
                }
                else -> el.values.forEach { walk(it) }
            }
        }
        walk(tree)
        return out
    }

    /** Текст беседы в Markdown: заголовок и пары «роль — текст» (из любого разбора экспорта). */
    fun markdown(title: String, texts: List<Pair<String?, String>>): String {
        val sb = StringBuilder("# Беседа OpenCode: $title\n\n")
        for ((role, t) in texts) sb.append(if (role == "user") "## 🧑 Вы\n\n" else "## 🤖 Модель\n\n").append(t).append("\n\n")
        return sb.toString()
    }

    /** Ответ OpenCode говорит, что беседы с таким id нет (например, он сбросил свою базу). */
    fun isMissing(out: String): Boolean = missingRx.containsMatchIn(out)

    /** Безопасный id для подстановки в команду оболочки: только буквы, цифры, _ и -. */
    fun safeId(id: String): String = id.replace("'", "").replace(Regex("[^A-Za-z0-9_-]"), "")

    /** Команда экспорта беседы: у OpenCode 2 она в `session export`, у 1.x — `export`. */
    fun exportCommand(oc2: Boolean, safeId: String): String =
        (if (oc2) "opencode session export --standalone" else "opencode export") + " '$safeId'"
}
