package com.pocketcode

import com.pocketcode.ui.AntigravityCli
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AntigravityModelsTest {
    @Test
    fun parsesSlugAndName() {
        val out = listOf(
            "Fetching available models...",
            "gemini-3.8-flash-high\tGemini 3.8 Flash (High)",
            "  gemini-3.8-pro-low  \t  Gemini 3.8 Pro (Low)  ",
            "Error: Please sign in to view available models.",
        ).joinToString("\n")
        val models = AntigravityCli.parseModels(out)
        assertEquals(listOf("gemini-3.8-flash-high", "gemini-3.8-pro-low"), models.map { it.id })
        assertEquals(listOf("Gemini 3.8 Flash (High)", "Gemini 3.8 Pro (Low)"), models.map { it.name })
    }

    @Test
    fun skipsLinesWithoutTab() {
        val out = "Fetching available models…\nError: Please sign in to view available models.\n\n"
        assertTrue(AntigravityCli.parseModels(out).isEmpty())
    }

    @Test
    fun keepsFirstOfDuplicates() {
        val out = "a-model\tFirst\na-model\tSecond\nb-model\tOther\n"
        assertEquals(
            listOf(AntigravityCli.Model("a-model", "First"), AntigravityCli.Model("b-model", "Other")),
            AntigravityCli.parseModels(out),
        )
    }

    @Test
    fun emptyOutputHasNoModels() {
        assertTrue(AntigravityCli.parseModels("").isEmpty())
    }
}
