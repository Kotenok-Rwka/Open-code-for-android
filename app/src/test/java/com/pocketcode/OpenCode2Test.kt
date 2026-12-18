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
    fun defaultKeepsOldInstallWorking() {
        assertTrue(OpenCode2.use(null, v2Installed = false, v1Installed = false))
        assertTrue(!OpenCode2.use(null, v2Installed = false, v1Installed = true))
        assertTrue(OpenCode2.use(null, v2Installed = true, v1Installed = true))
        assertTrue(!OpenCode2.use("0", v2Installed = true, v1Installed = false))
    }

    @Test
    fun customProviderIsConvertedWithoutKeyInFile() {
        val v1 = Json.parseToJsonElement("{\"my\":{\"options\":{\"baseURL\":\"https://a/v1\",\"apiKey\":\"secret\"},\"models\":{\"m\":{}}}}") as kotlinx.serialization.json.JsonObject
        val cfg = OpenCode2.config(false, listOf("/a/*, /b/*"), v1)
        Json.parseToJsonElement(cfg)
        assertTrue(cfg.contains("\"providers\"") && cfg.contains("PC_KEY_MY") && !cfg.contains("secret"))
        assertTrue(cfg.contains("\"/b/*\""))
        assertEquals("export PC_KEY_MY='secret'; ", OpenCode2.customKeyEnv(v1))
    }

    @Test
    fun readsV2Export() {
        val raw = "{\"messages\":[{\"type\":\"user\",\"text\":\"привет\"},{\"type\":\"assistant\",\"content\":[{\"type\":\"text\",\"text\":\"да\"},{\"type\":\"tool\",\"name\":\"read\"}]}]}"
        val got = com.pocketcode.ui.OcSessionPick.v2Texts(Json.parseToJsonElement(raw))
        assertEquals(listOf("user" to "привет", "assistant" to "да", "assistant" to "🔧 read"), got)
    }

    @Test
    fun configIsValidJson() {
        Json.parseToJsonElement(OpenCode2.config(false, listOf("/etc/a\"b")))
        assertTrue(OpenCode2.config(true, emptyList()).contains("\"resource\":\"*\",\"effect\":\"allow\""))
    }

    @Test
    fun freeWebSearchAndInstructionsAreInConfig() {
        val obj = Json.parseToJsonElement(OpenCode2.config(true, emptyList())) as kotlinx.serialization.json.JsonObject
        val ws = obj["websearch"] as kotlinx.serialization.json.JsonObject
        assertEquals("tinyfish", (ws["provider"] as kotlinx.serialization.json.JsonPrimitive).content)
        val ins = obj["instructions"] as kotlinx.serialization.json.JsonArray
        assertEquals(OpenCode2.INSTRUCTIONS_FILE, (ins.first() as kotlinx.serialization.json.JsonPrimitive).content)
        assertTrue(OpenCode2.config(true, emptyList(), null, "tavily").contains("\"websearch\":{\"provider\":\"tavily\"}"))
        // чужое или неизвестное значение не попадает в конфиг: остаётся бесплатный TinyFish
        assertTrue(OpenCode2.config(true, emptyList(), null, "bad\"provider").contains("\"provider\":\"tinyfish\""))
    }

    @Test
    fun instructionsGiveQuestionCardAndWebSearchRules() {
        val s = OpenCode2.instructions()
        assertTrue(s.contains("`question`") && s.contains("Не вызывай"))
        assertTrue(s.contains("`websearch`") && s.contains("TinyFish"))
        assertTrue(s.contains("Unable to fetch") && s.contains("curl"))
        val parsed = com.pocketcode.ui.parseQuestionCards(s)
        assertNotNull(parsed)
        assertEquals(1, parsed!!.questions.size)
        assertEquals(2, parsed.questions[0].options.size)
    }

    @Test
    fun warnsOnlyForFreeModelWithLogin() {
        assertNotNull(OpenCode2.freeModelWarning(listOf("opencode"), ""))
        assertNotNull(OpenCode2.freeModelWarning(listOf("opencode-go"), "opencode/big-pickle"))
        assertNull(OpenCode2.freeModelWarning(listOf("opencode-go"), "opencode-go/kimi"))
        assertNull(OpenCode2.freeModelWarning(emptyList(), ""))
    }

    @Test
    fun parsesAndComparesVersions() {
        assertEquals("2.6.1", OpenCode2.parseVersion("opencode v2.6.1"))
        assertNull(OpenCode2.parseVersion(""))
        assertTrue(OpenCode2.isOlder("2.4.4", "2.6.1"))
        assertTrue(OpenCode2.isOlder("2.6.0", "2.6.1"))
        assertTrue(!OpenCode2.isOlder("2.6.1", "2.6.1"))
        assertTrue(!OpenCode2.isOlder("2.7.0", "2.6.1"))
        assertEquals("2.6.1", OpenCode2.latestFromRegistry("{\"name\":\"x\",\"version\":\"2.6.1\"}"))
        assertNull(OpenCode2.latestFromRegistry("{\"version\":\"3.0.0\"}"))
        assertEquals("cli-linux-arm64", OpenCode2.packageName("aarch64", false))
        assertEquals("cli-linux-arm64-musl", OpenCode2.packageName("arm64", true))
        assertEquals("cli-linux-x64", OpenCode2.packageName("x86_64", false))
        assertNull(OpenCode2.packageName("armv7l", false))
    }

    @Test
    fun updateBannerShowsForOldVersions() {
        assertEquals("2.6.2", OpenCode2.bannerKey(true, false, "2.6.1", "2.6.2", true))
        assertNull(OpenCode2.bannerKey(true, false, "2.6.2", "2.6.2", true))
        assertNull(OpenCode2.bannerKey(true, false, "", "2.6.2", true))
        assertEquals("1.x", OpenCode2.bannerKey(false, true, "", "2.6.2", true))
        assertNull(OpenCode2.bannerKey(false, true, "", "2.6.2", false))
        assertNull(OpenCode2.bannerKey(false, false, "", "2.6.2", true))
        assertTrue(OpenCode2.bannerText(true, "2.6.1", "2.6.2").contains("2.6.1"))
        assertTrue(OpenCode2.bannerText(false, "", "2.6.2").contains("1.x"))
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
