package com.pocketcode

import com.pocketcode.video.GenPresets
import com.pocketcode.video.toon.SubChunk
import com.pocketcode.video.toon.ToonAi
import com.pocketcode.video.toon.ToonCharacter
import com.pocketcode.video.toon.ToonLooks
import com.pocketcode.video.toon.ToonScript
import com.pocketcode.video.toon.ToonTimeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ToonAiTest {
    private fun plan(text: String) = ToonScript.parse(text).let { sc ->
        sc to ToonTimeline.build(sc, List(sc.lines.size) { null }, sc.lines.map { it.sub }, null, "")
    }

    @Test
    fun scenesCoverWholeTimelineWithoutGaps() {
        val text = """
            Название: Мотель
            Сцена: ночь
            Маша: Нам нужен номер до утра.
            Админ: Свободен только один.
            Маша: А что с ним не так?
            Админ: В нём живёт призрак.
            Маша: Беру!
            Админ: Как хотите.
            Маша: Где ключи?
        """.trimIndent()
        val (_, p) = plan(text)
        val scenes = ToonAi.scenes(p, maxSec = 6.0)
        assertTrue(scenes.size >= 2)
        assertEquals(0.0, scenes.first().start, 0.001)
        assertEquals(p.total, scenes.last().end, 0.001)
        for (i in 0 until scenes.size - 1) {
            assertEquals(scenes[i].end, scenes[i + 1].start, 0.001)
            assertTrue(scenes[i].end - scenes[i].start <= 6.0 + 0.001)
        }
        val linesTotal = scenes.sumOf { it.lines.size }
        assertEquals(p.clips.size, linesTotal)
        assertTrue(scenes.all { it.lines.isNotEmpty() })
    }

    @Test
    fun sceneChangeStartsNewScene() {
        val text = """
            Название: Дорога
            Сцена: комната
            Маша: Я дома.
            Сцена: город
            Маша: Улица пустая.
        """.trimIndent()
        val (_, p) = plan(text)
        val scenes = ToonAi.scenes(p, maxSec = 30.0)
        assertEquals(2, scenes.size)
    }

    @Test
    fun durationRoundsUpToAllowed() {
        assertEquals(8, ToonAi.pickDuration(6.2, GenPresets.SEEDANCE_FAL))
        assertEquals(15, ToonAi.pickDuration(99.0, GenPresets.SEEDANCE_FAL))
        assertEquals(10, ToonAi.pickDuration(6.2, GenPresets.WAN_FAL))
        assertEquals(7, ToonAi.pickDuration(6.2, GenPresets.OMNI_GEMINI))
        assertEquals(4, ToonAi.pickDuration(0.1, GenPresets.SEEDANCE_FAL))
    }

    @Test
    fun promptDescribesHeroesAndAction() {
        val text = """
            Название: Мотель
            Сцена: ночь
            Маша: Нам нужен номер!
            Админ: Свободен один.
        """.trimIndent()
        val (sc, p) = plan(text)
        val scene = ToonAi.scenes(p).first()
        val cast = mapOf(
            "Маша" to ToonCharacter("Маша", ToonLooks.of("Маша", 0)),
            "Админ" to ToonCharacter("Админ", ToonLooks.of("Админ", 1)),
        )
        val prompt = ToonAi.prompt(scene, sc, listOf("Маша", "Админ"), cast, "2D мультфильм", 1)
        assertTrue(prompt.contains("Название") || prompt.contains("Мотель"))
        assertTrue(prompt.contains("Маша —"))
        assertTrue(prompt.contains("Админ —"))
        assertTrue(prompt.contains("ночь"))
        assertTrue(prompt.contains("Маша: Нам нужен номер!"))
        assertTrue(prompt.contains("9:16"))
        assertTrue(prompt.contains("Без надписей"))
    }

    @Test
    fun srtFormatsTimes() {
        val s = ToonAi.srt(listOf(SubChunk("Привет", 0.0, 1.5), SubChunk("Как дела?", 1.5, 61.25)))
        assertTrue(s.startsWith("1\n00:00:00,000 --> 00:00:01,500\nПривет\n\n"))
        assertTrue(s.contains("2\n00:00:01,500 --> 00:01:01,250\nКак дела?"))
    }
}
