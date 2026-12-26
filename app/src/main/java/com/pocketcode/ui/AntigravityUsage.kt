package com.pocketcode.ui

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Лимиты Antigravity из вывода `agy usage`.
 * Строки таблицы: «группа», «название лимита», «остаток %», «время сброса» (через табуляцию).
 */
object AntigravityUsage {
    data class Limit(val window: String, val remaining: Int, val resetAt: String)
    data class Group(val name: String, val shortName: String, val limits: List<Limit>)

    private fun order(window: String): Int = if (window == "week") 1 else 0

    fun parse(output: String): List<Group> {
        val byName = LinkedHashMap<String, MutableList<Limit>>()
        for (raw in output.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || !line.contains('\t')) continue
            val cells = line.split('\t').map { it.trim() }
            if (cells.size < 3) continue
            val pct = cells[2].removeSuffix("%").trim().toIntOrNull() ?: continue
            val label = cells[1].lowercase(Locale.ROOT)
            val window = when {
                label.contains("week") || label.contains("недел") -> "week"
                label.contains("five") || label.contains("hour") || label.contains("5") || label.contains("час") -> "5h"
                else -> continue
            }
            val reset = cells.getOrNull(3).orEmpty()
            byName.getOrPut(cells[0]) { ArrayList() }.add(Limit(window, pct.coerceIn(0, 100), reset))
        }
        return byName.map { (name, limits) ->
            Group(name, shortName(name), limits.sortedBy { order(it.window) })
        }
    }

    fun shortName(name: String): String {
        val n = name.lowercase(Locale.ROOT)
        return when {
            n.contains("gemini") -> "Gemini"
            n.contains("claude") || n.contains("gpt") -> "Claude/GPT"
            else -> name
        }
    }

    fun windowName(window: String): String = if (window == "week") "нед" else "5ч"

    private fun fullWindowName(window: String): String =
        if (window == "week") "Недельный лимит" else "5-часовой лимит"

    /** Короткая строка группы для плашки: «5ч 100% · нед 81%». */
    fun line(g: Group): String =
        g.limits.joinToString(" · ") { "${windowName(it.window)} ${it.remaining}%" }

    /** Короткая строка всех групп в одну строку. */
    fun label(groups: List<Group>): String =
        groups.joinToString("  |  ") { "${it.shortName}: ${line(it)}" }

    /** Есть ли лимит, которого осталось мало (20% и меньше). */
    fun low(groups: List<Group>, threshold: Int = 20): Boolean =
        groups.any { g -> g.limits.any { it.remaining <= threshold } }

    /** Когда сброс: ISO-время из agy → «сброс через 4 ч». Пусто, если время не задано или лимит полон. */
    fun resetText(iso: String, remaining: Int, now: Long = System.currentTimeMillis()): String {
        if (iso.isBlank() || remaining >= 100) return ""
        val t = try {
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }.parse(iso)?.time
        } catch (e: Exception) {
            null
        } ?: return ""
        // 1970-01-01 — время сброса agy не сообщил (лимит не расходовался).
        if (t <= 20_000_000_000L) return ""
        val left = t - now
        if (left <= 0) return ""
        val mins = left / 60_000
        return when {
            mins >= 48 * 60 -> "сброс через ${mins / (24 * 60)} дн"
            mins >= 60 -> "сброс через ${mins / 60} ч"
            else -> "сброс через ${mins.coerceAtLeast(1)} мин"
        }
    }

    /** Строка одного лимита для окна с подробностями. */
    fun limitLine(l: Limit, now: Long = System.currentTimeMillis()): String =
        fullWindowName(l.window) + ": осталось " + l.remaining + "%" +
            resetText(l.resetAt, l.remaining, now).let { if (it.isEmpty()) "" else " ($it)" }

    /** Подробный текст для настроек: группы и лимиты построчно. */
    fun detail(groups: List<Group>, now: Long = System.currentTimeMillis()): String =
        groups.joinToString("\n") { g ->
            g.name + "\n" + g.limits.joinToString("\n") { "  • " + limitLine(it, now) }
        }
}
