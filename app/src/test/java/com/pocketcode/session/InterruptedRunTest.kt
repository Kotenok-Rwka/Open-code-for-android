package com.pocketcode.session

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

/**
 * Метка «ход не закончен»: переживает сохранение (по ней после смерти процесса ход
 * подхватывают) и снимается, когда ход завершён — в том числе по «Стоп».
 */
class InterruptedRunTest {
    private fun data(id: String, updatedAt: Long, unfinished: Boolean) = SessionData(
        id = id,
        title = "Задача",
        updatedAt = updatedAt,
        items = listOf(UiItem.User("доделай работу", ts = updatedAt)),
        history = emptyList(),
        unfinished = unfinished,
    )

    private fun meta(id: String, updatedAt: Long, unfinished: Boolean = true, pinned: Boolean = false) =
        SessionMeta(id, id, updatedAt, pinned = pinned, unfinished = unfinished)

    @Test fun markSurvivesSave() = runBlocking {
        val dir = Files.createTempDirectory("sessions").toFile()
        SessionStore(dir).save(data("a", 1_000L, unfinished = true))

        // Новый экземпляр хранилища — как новый процесс: читаем только то, что на диске.
        val fresh = SessionStore(dir)
        assertTrue(fresh.load("a")!!.unfinished)
        assertTrue(fresh.list().single().unfinished)
    }

    @Test fun stopClearsMarkAndKeepsChat() = runBlocking {
        val dir = Files.createTempDirectory("sessions").toFile()
        val store = SessionStore(dir)
        store.save(data("a", 1_000L, unfinished = true))

        // «Стоп»: тот же чат сохраняется уже с running = false, то есть без метки.
        store.save(store.load("a")!!.copy(unfinished = false))

        val fresh = SessionStore(dir)
        assertFalse(fresh.load("a")!!.unfinished)
        assertFalse(fresh.list().single().unfinished)
        assertEquals("доделай работу", (fresh.load("a")!!.items.single() as UiItem.User).text)
        assertNull(interruptedSession(fresh.list(), 2_000L))
    }

    @Test fun picksNewestUnfinished() {
        val hour = 3_600_000L
        val now = 100 * hour
        val list = listOf(
            meta("fresh", now - 60_000L),
            // Закреплённый, но старый чат не должен заслонять свежий.
            meta("stale", now - 30 * hour, pinned = true),
            meta("done", now - hour, unfinished = false),
        )
        assertEquals("fresh", interruptedSession(list, now)?.id)
    }

    @Test fun ignoresOldFinishedAndEmpty() {
        val hour = 3_600_000L
        val now = 100 * hour
        assertNull(interruptedSession(listOf(meta("stale", now - 30 * hour, pinned = true)), now))
        assertNull(interruptedSession(listOf(meta("done", now, unfinished = false)), now))
        assertNull(interruptedSession(emptyList(), now))
    }
}
