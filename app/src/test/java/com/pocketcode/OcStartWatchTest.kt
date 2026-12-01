package com.pocketcode

import com.pocketcode.ui.OcStartWatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OcStartWatchTest {
    @Test
    fun silentStartGetsHintOnlyAfterThreshold() {
        assertEquals("", OcStartWatch.liveTail(false, 10, ""))
        assertTrue(OcStartWatch.liveTail(false, OcStartWatch.HINT_SEC, "").contains("нет ответа"))
    }

    @Test
    fun noHintOnceOutputArrived() {
        assertEquals("", OcStartWatch.liveTail(true, 900, ""))
        assertEquals(" · читаю файл", OcStartWatch.liveTail(true, 900, "читаю файл"))
    }

    @Test
    fun stalledMessageExplainsAndGivesSteps() {
        val m = OcStartWatch.stalledMessage()
        assertTrue(m.contains("5 минут"))
        assertTrue(m.contains("Установить OpenCode"))
        assertTrue(m.contains("VPN"))
    }
}
