package com.pocketcode

import com.pocketcode.ui.SKIP_ANSWER
import com.pocketcode.ui.parseQuestionCards
import com.pocketcode.ui.questionAnswerText
import com.pocketcode.ui.questionChoiceText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuestionCardsTest {
    @Test
    fun parsesQuestionsWithOptions() {
        val text = """
            Подскажи, какой стек выбрать.
            QUESTIONS
            TAG: Платформы
            Q: Что важнее?
            - Быстрый MVP
              Меньше времени на запуск
            - Гибкость
              Больше контроля
            - Другое
            /QUESTIONS
        """.trimIndent()
        val parsed = parseQuestionCards(text)
        assertNotNull(parsed)
        assertEquals("Подскажи, какой стек выбрать.", parsed!!.cleanText)
        assertEquals(1, parsed.questions.size)
        assertEquals("Что важнее?", parsed.questions[0].question)
        assertEquals("Платформы", parsed.questions[0].tag)
        assertEquals(3, parsed.questions[0].options.size)
        assertEquals("Больше контроля", parsed.questions[0].options[1].description)
        assertTrue(questionAnswerText(listOf("Что важнее?" to "Гибкость")).contains("Гибкость"))
    }

    @Test
    fun parsesRussianQuestionWord() {
        val parsed = parseQuestionCards("ВОПРОСЫ\nВопрос: Что важнее?\nA: Скорость\nB: Качество\n/QUESTIONS")
        assertNotNull(parsed)
        assertEquals(1, parsed!!.questions.size)
        assertEquals("Что важнее?", parsed.questions[0].question)
        assertEquals(2, parsed.questions[0].options.size)
    }

    @Test
    fun parsesSeveralQuestionsAndRussianTag() {
        val text = """
            ВОПРОСЫ
            Q: Стек?
            A: Kotlin
            A: Java
            Q: Среда?
            1. Android
            2. Desktop
            /ВОПРОСЫ
        """.trimIndent()
        val parsed = parseQuestionCards(text)
        assertNotNull(parsed)
        assertEquals(2, parsed!!.questions.size)
        assertEquals(2, parsed.questions[0].options.size)
        assertEquals("Android", parsed.questions[1].options[0].label)
    }

    @Test
    fun parsesSeveralQuestionBlocksIntoOneCard() {
        val text = """
            Нужно уточнить пару вещей.
            QUESTIONS
            TAG: Стек
            Q: Язык?
            - Kotlin
            - Java
            /QUESTIONS
            И ещё одно.
            ВОПРОСЫ
            Q: Среда?
            - Android
            - Desktop
            /QUESTIONS
        """.trimIndent()
        val parsed = parseQuestionCards(text)
        assertNotNull(parsed)
        assertEquals(2, parsed!!.questions.size)
        assertEquals("Язык?", parsed.questions[0].question)
        assertEquals("Стек", parsed.questions[0].tag)
        assertEquals("Среда?", parsed.questions[1].question)
        assertTrue(parsed.cleanText.contains("Нужно уточнить"))
        assertTrue(parsed.cleanText.contains("И ещё одно."))
        assertFalse(parsed.cleanText.contains("QUESTIONS"))
        assertFalse(parsed.cleanText.contains("ВОПРОСЫ"))
    }

    @Test
    fun ignoresPlainText() {
        assertNull(parseQuestionCards("Какой стек выбрать?"))
    }

    @Test
    fun questionAllowsSeveralChosenOptionsAndCustomText() {
        assertEquals("Гибкость, Скорость", questionChoiceText(listOf("Гибкость", "Скорость"), ""))
        assertEquals("Гибкость, свой вариант", questionChoiceText(listOf("Гибкость"), " свой вариант "))
        assertEquals("только текст", questionChoiceText(emptyList(), "только текст"))
        assertEquals("", questionChoiceText(emptyList(), "  "))
    }

    @Test
    fun skippedQuestionIsNotSentAsChoice() {
        val text = questionAnswerText(listOf("Стек?" to SKIP_ANSWER, "Среда?" to "Android"))
        assertFalse(text.contains(SKIP_ANSWER))
        assertTrue(text.contains("Среда? → Android"))
        assertEquals(
            "Вопросы из карточки пропущены — действуй по своему усмотрению.",
            questionAnswerText(listOf("Стек?" to SKIP_ANSWER)),
        )
    }
}
