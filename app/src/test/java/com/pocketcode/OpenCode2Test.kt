package com.pocketcode

import com.pocketcode.ui.OpenCode2
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenCode2Test {
    @Test
    fun keysGoToEnvironmentAndChosenProviderWins() {
        val keys = mapOf("opencode-go" to "go", "opencode" to "zen", "unknown" to "x")
        assertEquals("export OPENCODE_API_KEY='go'; ", OpenCode2.keyEnv(keys, "opencode-go/m"))
        assertEquals("export OPENCODE_API_KEY='zen'; ", OpenCode2.keyEnv(keys, "opencode/m"))
        assertEquals("", OpenCode2.keyEnv(emptyMap(), ""))
    }

    @Test
    fun configIsValidJson() {
        Json.parseToJsonElement(OpenCode2.config(false, listOf("/etc/a\"b")))
        assertTrue(OpenCode2.config(true, emptyList()).contains("\"resource\":\"*\",\"effect\":\"allow\""))
    }

    @Test
    fun warnsOnlyForFreeModelWithLogin() {
        assertNotNull(OpenCode2.freeModelWarning(listOf("opencode"), ""))
        assertNotNull(OpenCode2.freeModelWarning(listOf("opencode-go"), "opencode/big-pickle"))
        assertNull(OpenCode2.freeModelWarning(listOf("opencode-go"), "opencode-go/kimi"))
        assertNull(OpenCode2.freeModelWarning(emptyList(), ""))
    }

    @Test
    fun installScriptHasValidSyntax() {
        val s = OpenCode2.installCommand()
        assertTrue(!s.contains("§") && !s.contains("@DIR@") && !s.contains("@ENV@"))
        val p = try { ProcessBuilder("sh", "-n", "-c", s).redirectErrorStream(true).start() } catch (e: Exception) { return }
        val out = p.inputStream.bufferedReader().readText()
        assertEquals(out, 0, p.waitFor())
    }
}
