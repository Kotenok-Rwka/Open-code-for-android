package com.pocketcode

import com.pocketcode.ui.OcErrLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OcErrLogTest {
    private val pre = "timestamp=2026-12-03T10:00:00Z level=ERROR message=\"stream error\" providerID=opencode small=false "

    @Test
    fun limitIsFoundInBothLogFormats() {
        val p = OcErrLog.problem(pre + "error.error=\"AI_APICallError: Monthly usage limit reached. Resets in 3 days.\"")!!
        assertEquals(OcErrLog.Kind.LIMIT, p.kind)
        assertTrue(p.text.startsWith("Monthly usage limit"))
        val old = "ERROR 2026-12-03T10:00:00 +5ms service=llm error={\"name\":\"AI_APICallError\",\"responseBody\":\"FreeUsageLimitError\"} stream error"
        assertEquals(OcErrLog.Kind.LIMIT, OcErrLog.problem(old)!!.kind)
    }

    @Test
    fun rateAuthAndOther() {
        assertEquals(OcErrLog.Kind.RATE, OcErrLog.problem(pre + "error=\"AI_APICallError: Rate limit exceeded\"")!!.kind)
        assertEquals(OcErrLog.Kind.AUTH, OcErrLog.problem(pre + "statusCode=401 error=x")!!.kind)
        assertEquals(OcErrLog.Kind.OTHER, OcErrLog.problem(pre + "error=\"AI_APICallError: Bad gateway\"")!!.kind)
    }

    @Test
    fun ignoresTitleRequestsRequestBodyAndOrdinaryText() {
        assertNull(OcErrLog.problem(pre.replace("small=false", "small=true") + "error=\"rate limit\""))
        val echo = pre + "error={\"requestBodyValues\":{\"text\":\"почини usage limit\"},\"statusCode\":502}"
        assertEquals(OcErrLog.Kind.OTHER, OcErrLog.problem(echo)!!.kind)
        assertNull(OcErrLog.problem("Ошибка stream error: usage limit"))
        assertFalse(OcErrLog.isLogLine("{\"type\":\"text\"}"))
    }

    @Test
    fun readsV2DrainError() {
        val line = "timestamp=2026-12-17T15:14:52.417Z level=ERROR run=2e372e57 message=\"Failed to drain Session\" cause=\"SessionRunnerModel.ModelUnavailableError: Model unavailable: opencode/x\\n    at <anonymous>\" role=server sessionID=ses_x"
        val p = OcErrLog.problem(line)!!
        assertEquals(OcErrLog.Kind.OTHER, p.kind)
        assertTrue(p.text.contains("Model unavailable"))
        val limit = "timestamp=2026-12-17T15:14:52.417Z level=ERROR message=\"Failed to drain Session\" cause=\"FreeUsageLimitError: Free usage limit reached\""
        assertEquals(OcErrLog.Kind.LIMIT, OcErrLog.problem(limit)!!.kind)
    }

    @Test
    fun whenToStop() {
        assertTrue(OcErrLog.shouldStop(OcErrLog.Kind.LIMIT, 0, false))
        assertFalse(OcErrLog.shouldStop(OcErrLog.Kind.RATE, 30, false))
        assertTrue(OcErrLog.shouldStop(OcErrLog.Kind.RATE, OcErrLog.RATE_WAIT_SEC, false))
        assertFalse(OcErrLog.shouldStop(null, OcErrLog.STALL_SEC, false))
        assertTrue(OcErrLog.shouldStop(null, OcErrLog.STALL_SEC, true))
    }

    @Test
    fun progressShowsTokens() {
        assertTrue(OcErrLog.progress(65, 0, 0, 0).contains("после первого шага"))
        assertTrue(OcErrLog.progress(65, 2, 10, 20).contains("1 мин 5 с · шагов 2 · токены: вход 10, выход 20"))
    }
}
