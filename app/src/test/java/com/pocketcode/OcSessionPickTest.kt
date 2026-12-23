package com.pocketcode

import com.pocketcode.ui.OcSessionPick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OcSessionPickTest {
    @Test
    fun takesFirstSessionFromList() {
        val raw = """[{"id":"ses_abc123","title":"Починить бота","time":{"updated":1}},{"id":"ses_old","title":"Старая"}]"""
        val f = OcSessionPick.latest(raw)!!
        assertEquals("ses_abc123", f.id)
        assertEquals("Починить бота", f.title)
    }

    @Test
    fun ignoresTerminalServiceLines() {
        val raw = "[{\"id\":\"ses_1x\",\"title\":\"\"}]\n[код выхода: 0]"
        val f = OcSessionPick.latest(raw)!!
        assertEquals("ses_1x", f.id)
        assertEquals("", f.title)
    }

    @Test
    fun returnsNullWhenNothingToTake() {
        assertNull(OcSessionPick.latest(""))
        assertNull(OcSessionPick.latest("[]"))
        assertNull(OcSessionPick.latest("opencode: command not found"))
        assertNull(OcSessionPick.latest("[{\"title\":\"без id\"}]"))
    }

    @Test
    fun rejectsIdsThatCouldBreakShellQuoting() {
        assertNull(OcSessionPick.latest("[{\"id\":\"ses_1'; rm -rf /\",\"title\":\"x\"}]"))
        assertNull(OcSessionPick.latest("[{\"id\":\"a b\",\"title\":\"x\"}]"))
    }

    @Test
    fun readsV261ListWithoutTitleAndFindsTitleById() {
        val raw = """[{"id":"ses_d7b7819d0ffeBwV0T4ma0Lhs2C","title":"Greeting","updated":1797519834529,"created":1797519828658,"projectId":"p","directory":"/work"},{"id":"ses_test123","updated":1797519786238,"created":1797519783410,"projectId":"p","directory":"/work"}]"""
        val f = OcSessionPick.latest(raw)!!
        assertEquals("ses_d7b7819d0ffeBwV0T4ma0Lhs2C", f.id)
        assertEquals("Greeting", f.title)
        assertEquals("Greeting", OcSessionPick.titleFor(raw, "ses_d7b7819d0ffeBwV0T4ma0Lhs2C"))
        assertNull(OcSessionPick.titleFor(raw, "ses_test123"))
        assertNull(OcSessionPick.titleFor(raw, "ses_nope"))
    }

    @Test
    fun buildsExportCommandForBothVersions() {
        assertEquals("opencode session export --standalone 'ses_abc'", OcSessionPick.exportCommand(true, "ses_abc"))
        assertEquals("opencode export 'ses_abc'", OcSessionPick.exportCommand(false, "ses_abc"))
        assertEquals("ses_abcrm-rf", OcSessionPick.safeId("ses_abc'; rm -rf /"))
    }

    @Test
    fun markdownShowsUserAndModelFromV2Export() {
        val raw = """{"messages":[{"type":"user","text":"привет"},{"type":"assistant","content":[{"type":"text","text":"да"},{"type":"tool","name":"read"}]}]}"""
        val texts = OcSessionPick.v2Texts(kotlinx.serialization.json.Json.parseToJsonElement(raw))
        val md = OcSessionPick.markdown("Беседа", texts)
        assertTrue(md.contains("## 🧑 Вы\n\nпривет"))
        assertTrue(md.contains("## 🤖 Модель\n\nда"))
        assertTrue(md.contains("## 🤖 Модель\n\n🔧 read"))
    }

    @Test
    fun detectsMissingSession() {
        assertTrue(OcSessionPick.isMissing("NotFoundError: Session not found: ses_abc"))
        assertTrue(OcSessionPick.isMissing("Error: session ses_abc not found"))
        // неверная модель и текст инструмента не должны сбрасывать беседу
        assertFalse(OcSessionPick.isMissing("ProviderModelNotFoundError: model x not found"))
        assertFalse(OcSessionPick.isMissing("sessionID=ses_abc model x not found"))
        assertFalse(OcSessionPick.isMissing("ECONNRESET"))
    }
}
