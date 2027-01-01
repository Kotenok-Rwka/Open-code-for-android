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
    fun parsesV2AuthListAndBuildsImport() {
        val raw = "[{\"id\":\"opencode\",\"name\":\"OpenCode\",\"connections\":[{\"type\":\"credential\",\"id\":\"cred_1\",\"label\":\"default\"},{\"type\":\"env\",\"name\":\"OPENCODE_API_KEY\"}]},{\"id\":\"envonly\",\"name\":\"E\",\"connections\":[{\"type\":\"env\",\"name\":\"X\"}]}]"
        assertEquals(listOf("opencode" to "default"), OpenCode2.parseAuthList(raw))
        assertTrue(OpenCode2.parseAuthList("\u043d\u0435 json").isEmpty())
        val js = OpenCode2.keyImportJson("opencode", "sk-a'b\"c", "cred_pc_1")
        val arr = Json.parseToJsonElement(js) as kotlinx.serialization.json.JsonArray
        val o = arr[0] as kotlinx.serialization.json.JsonObject
        assertEquals("opencode", (o["integrationID"] as kotlinx.serialization.json.JsonPrimitive).content)
        assertEquals(true, (o["active"] as kotlinx.serialization.json.JsonPrimitive).content.toBoolean())
        val value = o["value"] as kotlinx.serialization.json.JsonObject
        assertEquals("key", (value["type"] as kotlinx.serialization.json.JsonPrimitive).content)
        assertEquals("sk-a'b\"c", (value["key"] as kotlinx.serialization.json.JsonPrimitive).content)
    }

    @Test
    fun modelOrderStartsFromChosenThenFallbackThenAll() {
        assertEquals(listOf("a/1", "b/2", "c/3"), OpenCode2.modelOrder("a/1", "b/2", listOf("a/1", "c/3", "b/2")))
        assertEquals(listOf("a/1"), OpenCode2.modelOrder("a/1", "", emptyList()))
        assertEquals(listOf(""), OpenCode2.modelOrder("", "", emptyList()))
        assertEquals("\u043f\u043e \u0443\u043c\u043e\u043b\u0447\u0430\u043d\u0438\u044e", OpenCode2.modelLabel(""))
    }

    @Test
    fun tryLoopGuardStopsAfterNoChangeOrTotalLimit() {
        assertTrue(OpenCode2.tryLoopStop(3, 3, 3, 20))
        assertTrue(!OpenCode2.tryLoopStop(2, 2, 3, 20))
        assertTrue(OpenCode2.tryLoopStop(0, 20, 3, 20))
        assertTrue(!OpenCode2.tryLoopStop(9, 9, 0, 0))
        assertTrue(OpenCode2.tryLoopStop(5, 5, 0, 5))
        assertTrue(!OpenCode2.tryLoopStop(1, 4, 3, 20))
    }

    @Test
    fun limitHelpExplainsAccountDoesNotResetFreeLimit() {
        val s = com.pocketcode.ui.OcErrLog.limitHelp()
        assertTrue(s.contains("\u0432\u0445\u043e\u0434") && s.contains("\u043d\u0435 \u0441\u0431\u0440\u0430\u0441\u044b\u0432\u0430"))
        assertTrue(s.contains("IP"))
    }

    @Test
    fun extraFeaturesGoToConfig() {
        val mcp = listOf(
            OpenCode2.Mcp("ctx", "remote", "https://mcp.example/mcp"),
            OpenCode2.Mcp("loc", "local", "npx -y \"my server\" --x"),
        )
        val cmds = listOf(OpenCode2.Cmd("review", "Проверить", "Проверь код"))
        val extra = "{\"agents\":{\"reviewer\":{\"description\":\"x\"}},\"permissions\":[{\"action\":\"edit\",\"resource\":\"*\",\"effect\":\"allow\"}]}"
        val cfg = OpenCode2.config(false, emptyList(), null, "tinyfish", mcp, listOf("p1", "p1"), cmds, extra)
        val o = Json.parseToJsonElement(cfg) as kotlinx.serialization.json.JsonObject
        assertNotNull(o["agents"])
        // права из доп. JSON не перезаписывают правила PocketCode
        assertTrue(cfg.contains("\"resource\":\"*\",\"effect\":\"ask\"") && !cfg.contains("\"action\":\"edit\""))
        val servers = (o["mcp"] as kotlinx.serialization.json.JsonObject)["servers"] as kotlinx.serialization.json.JsonObject
        val ctx = servers["ctx"] as kotlinx.serialization.json.JsonObject
        assertEquals("remote", (ctx["type"] as kotlinx.serialization.json.JsonPrimitive).content)
        assertEquals("https://mcp.example/mcp", (ctx["url"] as kotlinx.serialization.json.JsonPrimitive).content)
        val loc = servers["loc"] as kotlinx.serialization.json.JsonObject
        assertEquals(listOf("npx", "-y", "my server", "--x"), (loc["command"] as kotlinx.serialization.json.JsonArray).map { (it as kotlinx.serialization.json.JsonPrimitive).content })
        assertEquals(1, (o["plugins"] as kotlinx.serialization.json.JsonArray).size)
        val cmd = (o["commands"] as kotlinx.serialization.json.JsonObject)["review"] as kotlinx.serialization.json.JsonObject
        assertEquals("Проверь код", (cmd["template"] as kotlinx.serialization.json.JsonPrimitive).content)
        // плохой JSON просто пропускается, конфиг остаётся верным
        Json.parseToJsonElement(OpenCode2.config(true, emptyList(), null, "tinyfish", emptyList(), emptyList(), emptyList(), "{bad"))
        assertNull(OpenCode2.extraJsonError(""))
        assertNull(OpenCode2.extraJsonError("{\"a\":1}"))
        assertNotNull(OpenCode2.extraJsonError("{bad"))
        assertNotNull(OpenCode2.extraJsonError("[1,2]"))
    }

    @Test
    fun builtInCompactionGoesToConfig() {
        assertEquals(20, OpenCode2.compactBufferPercent("20"))
        assertEquals(20, OpenCode2.compactBufferPercent(" 20% "))
        assertNull(OpenCode2.compactBufferPercent(""))
        assertNull(OpenCode2.compactBufferPercent("0"))
        assertNull(OpenCode2.compactBufferPercent("100"))
        assertNull(OpenCode2.compactBufferPercent("abc"))

        fun comp(auto: Boolean, buf: String?, extra: String = ""): kotlinx.serialization.json.JsonObject {
            val cfg = OpenCode2.config(true, emptyList(), null, "tinyfish", emptyList(), emptyList(), emptyList(), extra, "", "", auto, buf)
            return (Json.parseToJsonElement(cfg) as kotlinx.serialization.json.JsonObject)["compaction"] as kotlinx.serialization.json.JsonObject
        }

        val on = comp(true, "20")
        assertEquals("true", (on["auto"] as kotlinx.serialization.json.JsonPrimitive).content)
        assertEquals("20%", (on["buffer"] as kotlinx.serialization.json.JsonPrimitive).content)

        // пустое поле без доп. JSON — buffer не пишется, работает запас OpenCode по умолчанию
        val def = comp(true, "")
        assertEquals("true", (def["auto"] as kotlinx.serialization.json.JsonPrimitive).content)
        assertNull(def["buffer"])

        // выключенное автосжатие: auto=false, buffer не нужен
        val off = comp(false, "20")
        assertEquals("false", (off["auto"] as kotlinx.serialization.json.JsonPrimitive).content)
        assertNull(off["buffer"])

        // пустое поле buffer: auto и buffer из доп. JSON сохраняются, keep тоже на месте
        val merged = comp(true, "", "{\"compaction\":{\"keep\":{\"tokens\":8000},\"auto\":false,\"buffer\":\"30%\"}}")
        assertEquals("false", (merged["auto"] as kotlinx.serialization.json.JsonPrimitive).content)
        assertEquals("30%", (merged["buffer"] as kotlinx.serialization.json.JsonPrimitive).content)
        val keep = merged["keep"] as kotlinx.serialization.json.JsonObject
        assertEquals("8000", (keep["tokens"] as kotlinx.serialization.json.JsonPrimitive).content)

        // пустое поле и только auto в JSON: сохраняется auto из JSON
        val jsonAuto = comp(true, "", "{\"compaction\":{\"auto\":false}}")
        assertEquals("false", (jsonAuto["auto"] as kotlinx.serialization.json.JsonPrimitive).content)
        assertNull(jsonAuto["buffer"])

        // заполненное поле buffer перекрывает auto и buffer из доп. JSON, keep остаётся
        val over = comp(true, "20", "{\"compaction\":{\"keep\":{\"tokens\":8000},\"auto\":false,\"buffer\":\"30%\"}}")
        assertEquals("true", (over["auto"] as kotlinx.serialization.json.JsonPrimitive).content)
        assertEquals("20%", (over["buffer"] as kotlinx.serialization.json.JsonPrimitive).content)

        // выключенный переключатель важнее доп. JSON
        val offJson = comp(false, "", "{\"compaction\":{\"auto\":true,\"buffer\":\"30%\"}}")
        assertEquals("false", (offJson["auto"] as kotlinx.serialization.json.JsonPrimitive).content)
        assertNull(offJson["buffer"])
    }

    @Test
    fun orchestratorAgentsGoToConfig() {
        val extra = "{\"agents\":{\"reviewer\":{\"description\":\"x\"},\"planner\":{\"description\":\"old\"}}}"
        val cfg = OpenCode2.config(true, emptyList(), null, "tinyfish", emptyList(), emptyList(), emptyList(), extra, "opencode/model-a", "openai/gpt-5#high")
        val o = Json.parseToJsonElement(cfg) as kotlinx.serialization.json.JsonObject
        val agents = o["agents"] as kotlinx.serialization.json.JsonObject
        assertNotNull(agents["reviewer"])
        val planner = agents["planner"] as kotlinx.serialization.json.JsonObject
        assertEquals("opencode/model-a", (planner["model"] as kotlinx.serialization.json.JsonPrimitive).content)
        assertEquals("all", (planner["mode"] as kotlinx.serialization.json.JsonPrimitive).content)
        assertTrue(planner.containsKey("permissions"))
        val exec = agents["executor"] as kotlinx.serialization.json.JsonObject
        assertEquals("openai/gpt-5#high", (exec["model"] as kotlinx.serialization.json.JsonPrimitive).content)
        // неверные модели отбрасываются; без моделей агентов в конфиге нет
        val bad = Json.parseToJsonElement(OpenCode2.config(true, emptyList(), null, "tinyfish", emptyList(), emptyList(), emptyList(), "", "bad; rm -rf /", "  ")) as kotlinx.serialization.json.JsonObject
        assertNull(bad["agents"])
        val one = Json.parseToJsonElement(OpenCode2.config(true, emptyList(), null, "tinyfish", emptyList(), emptyList(), emptyList(), "", "", "openrouter/a/b")) as kotlinx.serialization.json.JsonObject
        val ag1 = one["agents"] as kotlinx.serialization.json.JsonObject
        assertNull(ag1["planner"])
        assertNotNull(ag1["executor"])
        assertEquals(listOf("planner", "executor"), OpenCode2.ORCH_AGENTS)
        assertEquals("opencode/m#high", OpenCode2.orchModel(" opencode/m#high "))
        assertNull(OpenCode2.orchModel("no-slash"))
    }

    @Test
    fun agentVariantAndMcpHelpers() {
        assertEquals("openai/gpt#high", OpenCode2.modelWithVariant("openai/gpt", "high"))
        assertEquals("openai/gpt#low", OpenCode2.modelWithVariant("openai/gpt#low", "high"))
        assertEquals("openai/gpt", OpenCode2.modelWithVariant("openai/gpt", ""))
        assertEquals("", OpenCode2.modelWithVariant("", "high"))
        assertEquals("", OpenCode2.agentArgs(""))
        assertEquals(" --agent 'plan'", OpenCode2.agentArgs("plan"))
        assertEquals("", OpenCode2.agentArgs("bad name; rm"))
        assertEquals(listOf("a", "b c"), OpenCode2.splitArgs("a 'b c'"))
        assertEquals(listOf(OpenCode2.Mcp("s", "remote", "https://x")), OpenCode2.parseMcp("s|remote|https://x"))
        assertNull(OpenCode2.mcpError("ctx", "remote", "https://mcp.example/mcp"))
        assertNotNull(OpenCode2.mcpError("имя", "local", "npx x"))
        assertNotNull(OpenCode2.mcpError("ctx", "remote", "ftp://x"))
        assertNotNull(OpenCode2.mcpError("ctx", "local", ""))
    }

    @Test
    fun customCommandsExpandInPocketCode() {
        val cmds = listOf(
            OpenCode2.Cmd("review", "", "Review \$ARGUMENTS now"),
            OpenCode2.Cmd("check", "", "Check \$1. Focus on \$2."),
            OpenCode2.Cmd("explain", "", "Explain this code clearly."),
        )
        assertEquals("Review src/a.ts now", OpenCode2.expandCommand("/review src/a.ts", cmds))
        assertEquals("Check src/a.ts. Focus on error handling.", OpenCode2.expandCommand("/CHECK src/a.ts \"error handling\"", cmds))
        assertEquals("Explain this code clearly.\n\nsrc/cache.ts", OpenCode2.expandCommand("/explain src/cache.ts", cmds))
        assertEquals("A one two three", OpenCode2.expandCommandTemplate("A \$1 \$2", "one two three"))
        assertNull(OpenCode2.expandCommand("/unknown x", cmds))
        assertNull(OpenCode2.expandCommand("review x", cmds))
        assertNull(OpenCode2.expandCommand("/", cmds))
        val extra = "{\"commands\":{\"audit\":{\"description\":\"d\",\"template\":\"Audit \$ARGUMENTS.\"}}}"
        assertEquals("Audit core now.", OpenCode2.expandCommand("/audit core now", OpenCode2.extraCommands(extra)))
        assertTrue(OpenCode2.extraCommands("{bad").isEmpty())
    }

    @Test
    fun repeatedAnswersAreDetectedAndStopped() {
        val a = "Задача в этой среде завершена. Нужна ручная браузерная проверка."
        val n = OpenCode2.normalizeAnswer(a)
        assertTrue(OpenCode2.repeatedAnswer(n, "  Задача в этой среде завершена.\nНужна ручная браузерная проверка.  "))
        assertTrue(OpenCode2.repeatedAnswer(OpenCode2.normalizeAnswer("**Готово**"), "готово"))
        assertTrue(!OpenCode2.repeatedAnswer(n, "Задача завершена частично: осталось проверить сборку."))
        assertTrue(!OpenCode2.repeatedAnswer("", "   "))
        assertEquals(OpenCode2.KEEP_GOING_DEFAULT, OpenCode2.keepGoingPrompt("  "))
        assertEquals("Сделай ещё", OpenCode2.keepGoingPrompt(" Сделай ещё "))
        assertTrue(OpenCode2.loopStopMessage("", 2, true).contains("2"))
        assertEquals("Стоп после 4", OpenCode2.loopStopMessage("Стоп после {n}", 4, true))
    }

    @Test
    fun focusLinesShowLatestOutputAndActivity() {
        val items = listOf(
            com.pocketcode.session.UiItem.User("задача"),
            com.pocketcode.session.UiItem.Assistant("строка 1\nстрока 2"),
        )
        assertEquals(listOf("строка 1", "строка 2"), com.pocketcode.ui.focusLines(items, false))
        assertEquals(listOf("строка 1", "строка 2"), com.pocketcode.ui.focusLines(items, false, maxLines = 2))
        val withTool = items + com.pocketcode.session.UiItem.Tool("shell", "npm test", null, false)
        assertEquals(listOf("строка 1", "строка 2", "🔧 shell: npm test …"), com.pocketcode.ui.focusLines(withTool, true))
        assertTrue(com.pocketcode.ui.focusLines(emptyList(), true).single().contains("OpenCode"))
        assertTrue(com.pocketcode.ui.focusLines(emptyList(), false).isEmpty())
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
