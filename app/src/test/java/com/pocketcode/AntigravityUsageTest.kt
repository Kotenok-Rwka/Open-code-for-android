package com.pocketcode

import com.pocketcode.ui.AntigravityUsage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AntigravityUsageTest {
    private val sample = """
        Gemini Models	Weekly Limit Remaining	81%	2026-12-13T05:29:58Z
        Gemini Models	Five Hour Limit Remaining	100%	2026-12-10T06:11:18Z
        Claude and GPT models	Weekly Limit Remaining	17%	2026-12-10T23:10:04Z
        Claude and GPT models	Five Hour Limit Remaining	100%	1970-01-01T00:00:00Z
    """.trimIndent()

    @Test
    fun parsesGroupsAndWindows() {
        val g = AntigravityUsage.parse(sample)
        assertEquals(2, g.size)
        assertEquals("Gemini", g[0].shortName)
        assertEquals(listOf("5h", "week"), g[0].limits.map { it.window })
        assertEquals(100, g[0].limits[0].remaining)
        assertEquals(81, g[0].limits[1].remaining)
        assertEquals("Claude/GPT", g[1].shortName)
        assertEquals(17, g[1].limits[1].remaining)
    }

    @Test
    fun summaryCombinesGroupsWithFiveHourFirst() {
        val g = AntigravityUsage.parse(sample)
        assertEquals(
            listOf("5ч: Gemini 100% · Claude/GPT 100%", "нед: Gemini 81% · Claude/GPT 17%"),
            AntigravityUsage.summaryLines(g),
        )
        assertTrue(AntigravityUsage.low(g))
        assertFalse(AntigravityUsage.low(g.take(1)))
    }

    @Test
    fun resetTextOnlyWhenNeeded() {
        val now = 1_765_000_000_000L // 2025-12-06
        // 100% — сброс не показываем, даже если дата задана.
        assertEquals("", AntigravityUsage.resetText("2026-12-13T05:29:58Z", 100, now))
        // 1970 — agy не сообщил время сброса.
        assertEquals("", AntigravityUsage.resetText("1970-01-01T00:00:00Z", 17, now))
        val t = AntigravityUsage.resetText("2026-12-13T05:29:58Z", 81, now)
        assertTrue(t.startsWith("сброс через"))
        assertTrue(t.contains("дн"))
    }

    @Test
    fun garbageGivesEmptyList() {
        assertTrue(AntigravityUsage.parse("hello\nworld").isEmpty())
        assertTrue(AntigravityUsage.parse("Gemini Models\tWeekly Limit Remaining\tnan\t").isEmpty())
    }

    @Test
    fun detailListsGroups() {
        val d = AntigravityUsage.detail(AntigravityUsage.parse(sample), 1_765_000_000_000L)
        assertTrue(d.contains("Gemini Models"))
        assertTrue(d.contains("Claude and GPT models"))
        assertTrue(d.contains("осталось 81%"))
    }
}
