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
    fun findsNoConnection() {
        val f = OcStartWatch.findings("DIAG net=000\nDIAG mem=2000\nDIAG disk=5000\nDIAG ver=1.2.3\nDIAG db=4096\nDIAG wal=0")
        assertEquals(1, f.size)
        assertTrue(f[0].contains("VPN"))
    }

    @Test
    fun findsLowMemoryAndBrokenInstall() {
        val f = OcStartWatch.findings("DIAG net=200\nDIAG mem=150\nDIAG disk=5000\nDIAG ver=пусто\nDIAG db=4096\nDIAG wal=0")
        assertEquals(2, f.size)
        assertTrue(f.any { it.contains("150 МБ") })
        assertTrue(f.any { it.contains("Установить OpenCode") })
    }

    @Test
    fun healthyShowsLogTail() {
        val f = OcStartWatch.findings("DIAG net=200\nDIAG mem=2000\nDIAG disk=5000\nDIAG ver=1.2.3\nDIAG db=4096\nDIAG wal=0\nLOG ERROR x failed")
        assertEquals(1, f.size)
        assertTrue(f[0].contains("ERROR x failed"))
    }

    @Test
    fun stalledMessageListsFindingsOrSaysNone() {
        assertTrue(OcStartWatch.stalledMessage(listOf("причина А")).contains("• причина А"))
        assertTrue(OcStartWatch.stalledMessage().contains("Явной причины"))
        assertTrue(OcStartWatch.stalledMessage().contains("5 минут"))
    }

    @Test
    fun diagScriptHasNoLeftoverPlaceholdersAndParses() {
        assertTrue(!OcStartWatch.DIAG_SCRIPT.contains("§"))
        val p = try { ProcessBuilder("sh", "-n", "-c", OcStartWatch.DIAG_SCRIPT).redirectErrorStream(true).start() } catch (e: Exception) { return }
        assertEquals(p.inputStream.bufferedReader().readText(), 0, p.waitFor())
    }
}
