package com.pocketcode

import com.pocketcode.llm.ModelCapabilityProbe
import com.pocketcode.llm.ReasoningSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelCapabilityTest {
    private val flyBody = """
        {"data":[
          {"id":"claude-sonnet-5-5","object":"model","created":1626777600,"owned_by":"anthropic","supported_endpoint_types":["anthropic","openai"]},
          {"id":"deepseek-v4.1-flash-1214-free","object":"model","created":1626777600,"owned_by":"deepseek","supported_endpoint_types":["openai"]}
        ]}
    """.trimIndent()

    @Test
    fun missingFieldsStayUnknownInsteadOfNo() {
        val info = ModelCapabilityProbe.parse(flyBody, "some-unknown-model")
        // Модели нет в списке — это ошибка поиска, а не «нет»
        assertNull(info.reasoning)
        assertNull(info.reasoningEffort)
        assertNull(info.vision)
        assertNull(info.tools)
        assertTrue(info.raw.contains("не найдена"))
    }

    @Test
    fun minimalModelEntryDoesNotTurnIntoNo() {
        val body = """{"data":[{"id":"some-unknown-model","object":"model","owned_by":"custom","supported_endpoint_types":["openai"]}]}"""
        val info = ModelCapabilityProbe.parse(body, "some-unknown-model")
        assertNull(info.reasoning)
        assertNull(info.reasoningEffort)
        assertNull(info.vision)
        assertNull(info.tools)
        assertTrue(info.summary.contains("не сообщается"))
    }

    @Test
    fun deepSeekV4GetsKnownCapabilitiesWhenProviderIsSilent() {
        val info = ModelCapabilityProbe.parse(flyBody, "deepseek-v4.1-flash-1214-free")
        assertEquals(true, info.reasoning)
        assertEquals(true, info.reasoningEffort)
        assertEquals(true, info.vision)
        assertEquals(true, info.tools)
        assertTrue(info.summary.contains("reasoning=да"))
        assertTrue(info.summary.contains("effort=да"))
        assertTrue(info.summary.contains("vision=да"))
        assertTrue(info.summary.contains("tools=да"))
    }

    @Test
    fun explicitProviderFieldsAreUsed() {
        val body = """
            {"data":[{"id":"m-full","supported_parameters":["reasoning","reasoning_effort","tools"],
              "architecture":{"input_modalities":["text","image"]}}]}
        """.trimIndent()
        val info = ModelCapabilityProbe.parse(body, "m-full")
        assertEquals(true, info.reasoning)
        assertEquals(true, info.reasoningEffort)
        assertEquals(true, info.vision)
        assertEquals(true, info.tools)

        val textOnly = """
            {"data":[{"id":"m-text","supported_parameters":["tools"],"capabilities":["tools"],
              "architecture":{"input_modalities":["text"]}}]}
        """.trimIndent()
        val noVision = ModelCapabilityProbe.parse(textOnly, "m-text")
        assertEquals(false, noVision.reasoning)
        assertEquals(false, noVision.reasoningEffort)
        assertEquals(false, noVision.vision)
        assertEquals(true, noVision.tools)
    }

    @Test
    fun deepSeekUsesAcceptedEffortValues() {
        val base = "https://api.flyrouter.ai/v1"
        val model = "deepseek-v4.1-flash-1214-free"
        assertEquals("max", ReasoningSpec(true, 3, "auto").fields(model, base)["reasoning_effort"])
        assertEquals("high", ReasoningSpec(true, 2, "auto").fields(model, base)["reasoning_effort"])
        assertEquals("none", ReasoningSpec(false, 3, "auto").fields(model, base)["reasoning_effort"])
        assertEquals("medium", ReasoningSpec(true, 1, "deepseek").fields(model, base)["reasoning_effort"])
        assertTrue(ReasoningSpec(true, 3, "auto").fields("deepseek-r1", base).isEmpty())
        assertTrue(ReasoningSpec(true, 3, "auto").supported(model, base))
    }
}
