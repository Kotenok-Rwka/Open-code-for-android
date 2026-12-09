package com.pocketcode

import com.pocketcode.ResumableDownload.Start
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ResumableDownloadTest {
    @Test
    fun rangeOnlyWhenPartOfFileExists() {
        assertNull(ResumableDownload.rangeHeader(0))
        assertEquals("bytes=1024-", ResumableDownload.rangeHeader(1024))
    }

    @Test
    fun decidesByResponseCode() {
        assertEquals(Start.APPEND, ResumableDownload.decide(206, 500, 1000))
        // сервер не умеет Range и отдал файл целиком — начинаем заново, а не дописываем в хвост
        assertEquals(Start.RESTART, ResumableDownload.decide(200, 500, 1000))
        assertEquals(Start.RESTART, ResumableDownload.decide(200, 0, 1000))
        assertEquals(Start.DONE, ResumableDownload.decide(416, 1000, 1000))
        assertEquals(Start.RESTART, ResumableDownload.decide(416, 700, 1000))
        assertEquals(Start.RETRY, ResumableDownload.decide(503, 0, 1000))
        assertEquals(Start.RETRY, ResumableDownload.decide(429, 0, 1000))
        assertEquals(Start.FAIL, ResumableDownload.decide(404, 0, 1000))
        assertEquals(Start.FAIL, ResumableDownload.decide(403, 0, 1000))
    }

    @Test
    fun stallDetectedOnlyAfterFullWindow() {
        assertFalse(ResumableDownload.isStalled(0, 10_000))
        assertTrue(ResumableDownload.isStalled(1000, ResumableDownload.STALL_WINDOW_MS))
        assertFalse(ResumableDownload.isStalled(1_000_000, ResumableDownload.STALL_WINDOW_MS))
    }

    @Test
    fun backoffGrowsButIsCapped() {
        assertEquals(2000L, ResumableDownload.backoffMs(1))
        assertEquals(4000L, ResumableDownload.backoffMs(2))
        assertEquals(20_000L, ResumableDownload.backoffMs(10))
    }

    @Test
    fun totalFromContentRange() {
        assertEquals(83177789L, ResumableDownload.totalFromContentRange("bytes 1000-83177788/83177789"))
        assertEquals(-1L, ResumableDownload.totalFromContentRange("bytes 0-99/*"))
        assertEquals(-1L, ResumableDownload.totalFromContentRange(null))
    }

    @Test
    fun startFromContentRange() {
        assertEquals(1000L, ResumableDownload.startFromContentRange("bytes 1000-83177788/83177789"))
        assertEquals(0L, ResumableDownload.startFromContentRange("bytes 0-99/100"))
        assertEquals(-1L, ResumableDownload.startFromContentRange("garbage"))
        assertEquals(-1L, ResumableDownload.startFromContentRange(null))
    }

    @Test
    fun prepareDirKeepsPartialFileOnly() {
        val dir = Files.createTempDirectory("dl").toFile()
        val keep = File(dir, "a.apk").apply { writeText("part") }
        File(dir, "old.apk").writeText("x")
        ResumableDownload.prepareDir(dir, keep)
        assertTrue(keep.exists())
        assertEquals(listOf("a.apk"), dir.list()!!.toList())
        dir.deleteRecursively()
    }
}
