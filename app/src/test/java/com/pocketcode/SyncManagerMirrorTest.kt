package com.pocketcode

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SyncManagerMirrorTest {
    private fun manager(root: File) = SyncManager(File(root, "work")) { File(root, it) }

    @Test
    fun mirrorCopiesChangesAndDeletesStaleFiles() {
        val root = kotlin.io.path.createTempDirectory().toFile()
        val src = File(root, "src").apply { mkdirs() }
        val dst = File(root, "dst").apply { mkdirs() }
        File(src, "a.txt").apply { writeText("new"); setLastModified(1_000_000L) }
        File(src, "sub/b.txt").apply { parentFile?.mkdirs(); writeText("b") }
        File(dst, "a.txt").apply { writeText("old"); setLastModified(2_000_000L) }
        File(dst, "stale.txt").writeText("gone")

        manager(root).mirror(src, dst)

        assertEquals("new", File(dst, "a.txt").readText())
        assertEquals("b", File(dst, "sub/b.txt").readText())
        assertFalse(File(dst, "stale.txt").exists())
    }

    @Test
    fun mirrorKeepsFilesItCannotSync() {
        val root = kotlin.io.path.createTempDirectory().toFile()
        val src = File(root, "src").apply { mkdirs() }
        val dst = File(root, "dst").apply { mkdirs() }
        File(src, "small.txt").writeText("from-work")
        // В рабочей копии этого файла нет: он больше лимита и не синхронизируется.
        val big = File(dst, "big.bin")
        big.writeBytes(ByteArray(5 * 1024 * 1024 + 1))

        manager(root).mirror(src, dst)

        assertTrue("крупный файл не должен удаляться синхронизацией", big.exists())
        assertEquals(5 * 1024 * 1024 + 1, big.length())
    }

    @Test
    fun mirrorKeepsConflictCopies() {
        val root = kotlin.io.path.createTempDirectory().toFile()
        val src = File(root, "src").apply { mkdirs() }
        val dst = File(root, "dst").apply { mkdirs() }
        File(src, "a.txt").writeText("incoming")
        File(dst, "a.txt").writeText("local")

        manager(root).mirror(src, dst)

        assertEquals("incoming", File(dst, "a.txt").readText())
        val conflict = File(dst, "a.txt.conflict-local")
        assertTrue("локальная версия должна сохраняться рядом", conflict.exists())
        assertEquals("local", conflict.readText())
    }

    @Test
    fun claimNextTakesEachTaskOnce() = kotlinx.coroutines.runBlocking {
        val root = kotlin.io.path.createTempDirectory().toFile()
        val m = manager(root)
        val a = m.addTask("proj", "первая", "phone-a")
        val b = m.addTask("proj", "вторая", "phone-a")

        val got = mutableSetOf<String?>()
        repeat(3) { got += m.claimNext("executor")?.id }

        assertEquals(setOf(a.id, b.id, null), got)
    }

    @Test
    fun staleRunningTaskIsClaimedAgainAndShownAsTimeout() = kotlinx.coroutines.runBlocking {
        val root = kotlin.io.path.createTempDirectory().toFile()
        val m = manager(root)
        val t = m.addTask("proj", "долгая", "phone-a")
        m.writeState(RemoteState(t.id, "running", "", "phone-a"))

        // Свежий running не перехватываем: задача ещё может выполняться.
        assertEquals(null, m.claimNext("phone-b"))

        // Исполнитель «закрылся»: состояние не обновлялось дольше lease.
        val f = File(root, "work/remote/outbox/${t.id}.json")
        f.writeText(f.readText().replace(Regex("\"updated\":\\s*\\d+"), "\"updated\": 1"))

        assertEquals("timeout", m.rows().single().state?.status)
        assertEquals(t.id, m.claimNext("phone-b")?.id)
    }

    @Test
    fun mirrorDoesNotOverwriteNewerOversizedFileWithStaleCopy() {
        val root = kotlin.io.path.createTempDirectory().toFile()
        val src = File(root, "src").apply { mkdirs() }
        val dst = File(root, "dst").apply { mkdirs() }
        val stale = File(src, "data.bin").apply { writeBytes(ByteArray(10)) }
        val fresh = File(dst, "data.bin").apply { writeBytes(ByteArray(5 * 1024 * 1024 + 1)) }
        stale.setLastModified(1_000_000L)
        fresh.setLastModified(2_000_000L)

        manager(root).mirror(src, dst)

        assertEquals(5 * 1024 * 1024 + 1, fresh.length())
    }
}
