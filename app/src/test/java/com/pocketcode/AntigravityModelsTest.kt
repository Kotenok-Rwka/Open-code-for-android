package com.pocketcode

import com.pocketcode.ui.AgUnlocker
import com.pocketcode.ui.AntigravityCli
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AntigravityModelsTest {
    @Test
    fun parsesSlugAndName() {
        val out = listOf(
            "Fetching available models...",
            "gemini-3.8-flash-high\tGemini 3.8 Flash (High)",
            "  gemini-3.8-pro-low  \t  Gemini 3.8 Pro (Low)  ",
            "Error: Please sign in to view available models.",
        ).joinToString("\n")
        val models = AntigravityCli.parseModels(out)
        assertEquals(listOf("gemini-3.8-flash-high", "gemini-3.8-pro-low"), models.map { it.id })
        assertEquals(listOf("Gemini 3.8 Flash (High)", "Gemini 3.8 Pro (Low)"), models.map { it.name })
    }

    @Test
    fun skipsLinesWithoutTab() {
        val out = "Fetching available models…\nError: Please sign in to view available models.\n\n"
        assertTrue(AntigravityCli.parseModels(out).isEmpty())
    }

    @Test
    fun parsesSpacedColumnsAndAnsiCodes() {
        val out = listOf(
            "\u001B[32mFetching available models...\u001B[0m",
            "gemini-4-neon-high      Gemini 4 Neon (High)",
            "\u001B[2Kgemini-4-neon-low\tGemini 4 Neon (Low)\u001B[0m",
        ).joinToString("\r\n")
        val models = AntigravityCli.parseModels(out)
        assertEquals(listOf("gemini-4-neon-high", "gemini-4-neon-low"), models.map { it.id })
        assertEquals(listOf("Gemini 4 Neon (High)", "Gemini 4 Neon (Low)"), models.map { it.name })
    }

    @Test
    fun parsesModelsFromJsonOutput() {
        val json = """{"conversation_id":"","status":"SUCCESS","response":"gemini-4-neon-high\tGemini 4 Neon (High)\n","command":{"name":"models","data":{"models":[{"id":"gemini-4-neon-high","label":"Gemini 4 Neon (High)"}]}}}"""
        val models = AntigravityCli.parseModelsJson(json)
        assertEquals(listOf(AntigravityCli.Model("gemini-4-neon-high", "Gemini 4 Neon (High)")), models)
        assertTrue(AntigravityCli.parseModelsJson("not json").isEmpty())
        val responseOnly = """{"status":"SUCCESS","response":"gemini-4-neon-low\tGemini 4 Neon (Low)\n"}"""
        assertEquals(listOf("gemini-4-neon-low"), AntigravityCli.parseModelsJson(responseOnly).map { it.id })
    }

    @Test
    fun hidesProgressLineAndShowsRealError() {
        val out = "Fetching available models...\nError: permission denied when loading model catalog\n"
        assertEquals("Error: permission denied when loading model catalog", AntigravityCli.modelsFailureNote(out))
        assertEquals("", AntigravityCli.modelsFailureNote("Fetching available models...\n"))
        assertEquals("\u001B[31mError: no models available\u001B[0m".let { AntigravityCli.modelsFailureNote(it) }, "Error: no models available")
    }

    @Test
    fun keepsFirstOfDuplicates() {
        val out = "a-model\tFirst\na-model\tSecond\nb-model\tOther\n"
        assertEquals(
            listOf(AntigravityCli.Model("a-model", "First"), AntigravityCli.Model("b-model", "Other")),
            AntigravityCli.parseModels(out),
        )
    }

    @Test
    fun emptyOutputHasNoModels() {
        assertTrue(AntigravityCli.parseModels("").isEmpty())
    }

    @Test
    fun findsLoginUrlAndDropsTrailingPunctuation() {
        val out = listOf(
            "Open this URL in your browser:",
            "https://accounts.google.com/o/oauth2/v2/auth?client_id=abc&scope=openid",
            "Then paste the code here:",
        ).joinToString("\n")
        assertEquals(
            "https://accounts.google.com/o/oauth2/v2/auth?client_id=abc&scope=openid",
            AntigravityCli.urlFrom(out),
        )
        assertEquals("https://example.com/a", AntigravityCli.urlFrom("(see https://example.com/a)."))
        assertEquals(null, AntigravityCli.urlFrom("no links here"))
    }

    @Test
    fun readsAccountEmailFromLoginStatus() {
        assertEquals("user@gmail.com", AntigravityCli.statusEmail("Signed in as user@gmail.com\n"))
        assertEquals("a.b+c@googlemail.com", AntigravityCli.statusEmail("Email: a.b+c@googlemail.com."))
        assertNull(AntigravityCli.statusEmail("Error: not signed in; run 'agy login' to sign in"))
    }

    @Test
    fun loginCommandLogsOutBeforeSignIn() {
        val cmd = AntigravityCli.loginCommand()
        assertTrue(cmd.contains("agy logout"))
        assertTrue(cmd.indexOf("agy logout") < cmd.indexOf("agy login --no-browser"))
    }

    @Test
    fun autoCompactSettingControlsEnv() {
        assertEquals("", AntigravityCli.autoCompactEnv(true))
        val off = AntigravityCli.autoCompactEnv(false)
        assertTrue(off.contains("AGY_CLI_AUTO_COMPACT_OVERRIDE=100%"))
        assertEquals("", AntigravityCli.autoCompactEnv(true, ""))
        assertEquals("", AntigravityCli.autoCompactEnv(true, "0"))
        assertEquals("", AntigravityCli.autoCompactEnv(true, "101"))
        assertEquals("", AntigravityCli.autoCompactEnv(true, "abc"))
        assertTrue(AntigravityCli.autoCompactEnv(true, "50").contains("AGY_CLI_AUTO_COMPACT_OVERRIDE=50%"))
        assertTrue(AntigravityCli.autoCompactEnv(true, "50%").contains("AGY_CLI_AUTO_COMPACT_OVERRIDE=50%"))
        assertTrue(AntigravityCli.autoCompactEnv(false, "50").contains("AGY_CLI_AUTO_COMPACT_OVERRIDE=100%"))
        assertEquals(50, AntigravityCli.compactThresholdPercent("50"))
        assertNull(AntigravityCli.compactThresholdPercent(""))
        assertNull(AntigravityCli.compactThresholdPercent("0"))
        assertNull(AntigravityCli.compactThresholdPercent("101"))
    }

    @Test
    fun warnsOnlyWhenInstalledAgyIsOlderThanOverrideSupport() {
        assertFalse(AntigravityCli.supportsAutoCompactOverride("1.5.14"))
        assertTrue(AntigravityCli.supportsAutoCompactOverride("1.5.15"))
        assertTrue(AntigravityCli.supportsAutoCompactOverride("1.5.20"))
        assertTrue(AntigravityCli.supportsAutoCompactOverride("1.10.0"))
        assertTrue(AntigravityCli.supportsAutoCompactOverride(""))
        assertTrue(AntigravityCli.supportsAutoCompactOverride(null))
        val warn = AntigravityCli.autoCompactOldVersionWarning("1.5.14")
        assertTrue(warn.contains("1.5.14") && warn.contains("1.5.15"))
    }

    @Test
    fun explainsThirdPartyLimit() {
        val msg = "5-hour third-party usage limit reached. Switch to Gemini models or wait for your limit to reset. Resets in 4h57m55s."
        val hint = AntigravityCli.thirdPartyLimitHint(msg)
        assertEquals(AntigravityCli.LIMIT_HINT, hint)
        assertTrue(hint!!.contains("Gemini"))
        assertEquals(null, AntigravityCli.thirdPartyLimitHint("network timeout"))
        assertEquals(AntigravityCli.LIMIT_HINT, AntigravityCli.thirdPartyLimitHint("Weekly usage limit reached for claude"))
    }

    @Test
    fun explainsRegionAndCpuErrors() {
        assertEquals(AntigravityCli.REGION_HINT, AntigravityCli.regionHint("PERMISSION_DENIED (code 403) reason: UNSUPPORTED_LOCATION"))
        assertEquals(AntigravityCli.REGION_HINT, AntigravityCli.regionHint("Your current account is not eligible ... not currently available in your location"))
        assertEquals(AntigravityCli.REGION_HINT, AntigravityCli.regionHint("User location is not supported for the API use"))
        assertEquals(null, AntigravityCli.regionHint("network timeout"))
        assertTrue(AntigravityCli.immHint("bash: line 240: 31853 Illegal instruction")?.contains("qemu-aarch64") == true)
        assertEquals(null, AntigravityCli.immHint("all good"))
    }

    @Test
    fun distinguishesClientEligibilityFromServerRegion() {
        val client = "Eligibility check failed: Your current account is not eligible for Antigravity, because it is not currently available in your location."
        assertEquals(AntigravityCli.CLIENT_HINT, AntigravityCli.clientEligibilityHint(client))
        assertEquals(null, AntigravityCli.regionHint(client))
        assertTrue(AntigravityCli.clientEligibilityHint("server_oauth.go:133] Account ineligible: Your current account is not eligible for Antigravity") != null)
        val server = "PERMISSION_DENIED (code 403) reason: UNSUPPORTED_LOCATION message: Your current account is not eligible for Gemini Code Assist for individuals because it is not currently available in your location."
        assertEquals(null, AntigravityCli.clientEligibilityHint(server))
        assertEquals(AntigravityCli.REGION_HINT, AntigravityCli.regionHint(server))
    }

    @Test
    fun checkCommandShowsPatchProxyAndIp() {
        val cmd = AntigravityCli.checkCommand()
        assertTrue(cmd.contains("inexigible") && cmd.contains("ipinfo.io"))
        assertTrue(cmd.contains("curl -4") && cmd.contains("curl -6"))
        assertTrue(!cmd.contains("§"))
    }

    @Test
    fun updateCommandRemovesOldBinaryAndShowsVersionBeforeAfter() {
        val install = AntigravityCli.command()
        val update = AntigravityCli.updateCommand()
        assertTrue(install.contains("установка") && install.contains("Antigravity CLI установлен"))
        assertFalse(install.contains("было:") || install.contains("UPDATE"))
        assertTrue(update.contains("обновление") && update.contains("Antigravity CLI обновлён"))
        assertTrue(update.contains("rm -f") && update.contains("/usr/local/libexec/agy"))
        assertTrue(update.contains("было: ") && update.contains("→ стало: "))
        assertTrue(update.contains("install.sh"))
        // Обёртка, ссылка и пометка патча ставятся заново.
        assertTrue(update.contains("PCWRAP") && update.contains("agy-unlocker.stamp"))
        // Старый agy сохраняется в копию до конца установки и возвращается при ошибке.
        assertTrue(update.contains(".agy-backup") && update.contains("restore_old"))
        assertTrue(update.contains("cp -a ") && update.contains("BACKUP/ready"))
        assertTrue(update.contains("if command -v restore_old"))
        assertTrue(update.contains("rm -rf /usr/local/libexec/.agy-backup"))
        // На Alpine установщик Google не работает (нужен glibc) — обе команды говорят об этом до скачивания.
        assertTrue(install.contains("/etc/alpine-release") && install.contains("glibc"))
        assertTrue(update.contains("/etc/alpine-release") && update.contains("Ubuntu"))
        assertFalse(install.contains("gcompat") || install.contains("сборка под musl"))
        assertFalse(update.contains("§") || update.contains("§TITLE§"))
    }

    @Test
    fun regionReportShowsIpCountryForIpv4AndIpv6() {
        val v4 = """{"ip":"203.0.113.5","city":"Frankfurt","region":"Hesse","country":"DE","org":"AS64500 Hosting"}"""
        val v6 = """{"ip":"2001:db8::1","city":"Moscow","region":"Moscow","country":"RU","org":"AS64501 ISP"}"""
        assertTrue(AntigravityCli.parseIpInfo(v4)!!.contains("203.0.113.5"))
        assertTrue(AntigravityCli.parseIpInfo(v4)!!.contains("(DE)"))
        assertTrue(AntigravityCli.parseIpInfo(v4)!!.contains("Frankfurt"))
        val cmd = AntigravityCli.ipCommand()
        assertTrue(cmd.contains("curl -4") && cmd.contains("curl -6") && cmd.contains("@@IPv4"))
        val report = AntigravityCli.ipReport("@@IPv4\n$v4\n@@IPv6\n$v6\n")
        assertTrue(report.contains("IPv4: 203.0.113.5") && report.contains("(DE)"))
        assertTrue(report.contains("IPv6: 2001:db8::1") && report.contains("(RU)"))
        val failed = AntigravityCli.ipReport("@@IPv4\ncurl: (7) Failed to connect\n@@IPv6\n")
        assertTrue(failed.contains("curl: (7)") && failed.contains("не удалось проверить"))
    }

    @Test
    fun regionNoteNamesEveryCheck() {
        val note = AntigravityCli.REGION_NOTE
        assertTrue(note.contains("policies.google.com/terms"))
        assertTrue(note.contains("pay.google.com"))
        assertTrue(note.contains("age-verification"))
        assertTrue(note.contains("IP"))
    }

    @Test
    fun unlockerPatchRenamesIneligibleInPlace() {
        val f = java.io.File.createTempFile("agy-patch", ".bin")
        try {
            val src = ByteArray(1024) { 0x7f } + "xxineligibleyyineligible_tierszz".toByteArray() + byteArrayOf(0, 1, 2)
            f.writeBytes(src)
            assertEquals(AgUnlocker.Result.Patched(2), AgUnlocker.patchFile(f))
            val out = f.readBytes()
            assertEquals(src.size, out.size)
            val text = String(out, Charsets.ISO_8859_1)
            assertTrue(text.contains("xxinexigibleyyinexigible_tierszz"))
            assertTrue(!text.contains("ineligible"))
            assertEquals(AgUnlocker.Result.AlreadyPatched, AgUnlocker.patchFile(f))
            assertEquals(src.size.toLong(), f.length())
        } finally {
            f.delete()
        }
    }

    @Test
    fun unlockerPatchHandlesChunkBoundaryAndMissingSignature() {
        val f = java.io.File.createTempFile("agy-patch-edge", ".bin")
        try {
            val head = ByteArray((1 shl 20) - 5) { 'a'.code.toByte() }
            val data = head + "ineligible".toByteArray() + " tail".toByteArray()
            f.writeBytes(data)
            assertEquals(AgUnlocker.Result.Patched(1), AgUnlocker.patchFile(f))
            assertEquals(data.size.toLong(), f.length())
            val text = String(f.readBytes(), Charsets.ISO_8859_1)
            assertTrue(text.endsWith("inexigible tail"))
            val empty = java.io.File.createTempFile("agy-patch-none", ".bin")
            try {
                empty.writeText("no signature here")
                assertEquals(AgUnlocker.Result.SignatureMissing, AgUnlocker.patchFile(empty))
            } finally {
                empty.delete()
            }
        } finally {
            f.delete()
        }
    }

    @Test
    fun recognizesVerificationRequired() {
        assertTrue(AntigravityCli.verifyHint("Verification Required")?.contains("VALIDATION_REQUIRED") == true)
        assertTrue(AntigravityCli.verifyHint("""{"error":{"details":[{"reason":"VALIDATION_REQUIRED"}]}}""") != null)
        assertTrue(AntigravityCli.verifyHint("Eligibility check failed: Verify your account to continue.") != null)
        assertEquals(null, AntigravityCli.verifyHint("network timeout"))
    }

    @Test
    fun readsVerificationLinkFromJsonAndPlainText() {
        val json = """{"reason":"VALIDATION_REQUIRED","metadata":{"validation_url":"https://accounts.google.com/signin/continue?sarp=1\u0026continue=https%3A%2F%2Fx\u0026plt=AKgn"}}"""
        assertEquals(
            "https://accounts.google.com/signin/continue?sarp=1&continue=https%3A%2F%2Fx&plt=AKgn",
            AntigravityCli.validationUrl(json),
        )
        val escaped = """{"details":"{\"reason\":\"VALIDATION_REQUIRED\",\"metadata\":{\"validation_url\":\"https://accounts.google.com/v?a=1\\u0026b=2\""""
        assertEquals("https://accounts.google.com/v?a=1&b=2", AntigravityCli.validationUrl(escaped))
        assertEquals(
            "https://accounts.google.com/new",
            AntigravityCli.validationUrl("""{"reasonCode":"VALIDATION_REQUIRED","validationUrl":"https://accounts.google.com/new"}"""),
        )
        assertEquals(
            "https://accounts.google.com/v?a=1&b=2",
            AntigravityCli.validationUrl("{Reason:VALIDATION_REQUIRED Metadata:{ValidationURL:https://accounts.google.com/v?a=1&b=2 UIMessage:}}"),
        )
        assertEquals(null, AntigravityCli.validationUrl("""{"validation_url_link_text":"Verify your account"}"""))
    }

    @Test
    fun rejectsNonGoogleVerificationLinks() {
        assertEquals(null, AntigravityCli.validationUrl("""{"reason":"VALIDATION_REQUIRED","validation_url":"https://accounts.google.com.evil.example/x"}"""))
        assertEquals(null, AntigravityCli.validationUrl("""{"reason":"VALIDATION_REQUIRED","validation_url":"https://accounts.google.com@evil.example/x"}"""))
        assertEquals(null, AntigravityCli.validationUrl("""{"reason":"VALIDATION_REQUIRED","validation_url":"http://accounts.google.com/x"}"""))
    }

    @Test
    fun findsVerificationLinkInNewestAgyLog() {
        val home = java.io.File.createTempFile("agy-home", "").apply { delete(); mkdirs() }
        try {
            val dir = java.io.File(home, ".gemini/antigravity-cli/log").apply { mkdirs() }
            val old = java.io.File(dir, "cli-1.log")
            old.writeText("""E0925 11:00:00.000000 1 x.go:1] {"reason":"VALIDATION_REQUIRED","validation_url":"https://accounts.google.com/old"}""")
            old.setLastModified(1_000_000L)
            val fresh = java.io.File(dir, "cli-2.log")
            fresh.writeText("""E0925 11:58:00.000000 1 x.go:1] {"reason":"VALIDATION_REQUIRED","metadata":{"validation_url":"https://accounts.google.com/signin/continue?sarp=1\u0026plt=AKgn"}}""")
            val now = fresh.lastModified() + 1000
            assertEquals(
                "https://accounts.google.com/signin/continue?sarp=1&plt=AKgn",
                AntigravityCli.verificationUrlFromLogs(home, now = now),
            )
            assertEquals(null, AntigravityCli.verificationUrlFromLogs(home, now = now, maxAgeMs = 1L))
        } finally {
            home.deleteRecursively()
        }
    }

    @Test
    fun parsesToolStepsAndResultDone() {
        val tool = AntigravityCli.parseEvent("""{"event":"step_update","step_update":{"conversation_id":"c1","step_index":4,"state":"ACTIVE","step_type":"tool","tool_name":"run_command","tool_info":{"name":"run_command","parameters":{"CommandLine":"ls -la"}}}}""")!!
        assertEquals("c1", tool.conversationId)
        assertEquals("tool", tool.stepType)
        assertEquals("run_command", tool.toolName)
        assertEquals("ls -la", tool.toolDetail)
        assertEquals("", tool.textDelta)
        assertTrue(AntigravityCli.progressLine(tool.toolName, tool.toolDetail).contains("run_command — ls -la"))
        // Текст берётся только с шагов agent_response, не с остальных.
        val agent = AntigravityCli.parseEvent("""{"event":"step_update","step_update":{"step_index":2,"state":"ACTIVE","step_type":"agent_response","text_delta":"Hel"}}""")!!
        assertEquals("Hel", agent.textDelta)
        assertTrue(!agent.done)
        val other = AntigravityCli.parseEvent("""{"event":"step_update","step_update":{"step_index":3,"state":"DONE","step_type":"checkpoint","text_delta":"x"}}""")!!
        assertEquals("", other.textDelta)
        val ok = AntigravityCli.parseEvent("""{"event":"result","result":{"conversation_id":"c1","status":"SUCCESS","response":"Готово"}}""")!!
        assertTrue(ok.done)
        assertEquals("Готово", ok.answer)
        assertEquals(null, ok.error)
        val bad = AntigravityCli.parseEvent("""{"event":"result","result":{"status":"ERROR","response":"","error":"boom"}}""")!!
        assertTrue(bad.done)
        assertEquals("boom", bad.error)
        val failed = AntigravityCli.parseEvent("""{"event":"result","result":{"status":"FAILURE","response":"region blocked"}}""")!!
        assertEquals("region blocked", failed.error)
    }

    @Test
    fun nonSuccessResultWithErrorTextInResponseGoesToErrorBranch() {
        // Статус не SUCCESS, текст ошибки в response, код выхода 0: это ошибка, а не ответ.
        val ev = AntigravityCli.parseEvent("""{"event":"result","result":{"status":"ERROR","response":"PERMISSION_DENIED (code 403) reason: UNSUPPORTED_LOCATION"}}""")!!
        assertTrue(ev.done)
        assertEquals("PERMISSION_DENIED (code 403) reason: UNSUPPORTED_LOCATION", ev.error)
        assertTrue(AntigravityCli.runFailed(ev.answer.orEmpty(), 0, ev.error))
        assertEquals(AntigravityCli.REGION_HINT, AntigravityCli.regionHint(ev.answer.orEmpty()))
        // Обычный успешный ответ и пустой ответ без ошибки.
        val ok = AntigravityCli.parseEvent("""{"event":"result","result":{"status":"SUCCESS","response":"Готово"}}""")!!
        assertEquals(false, AntigravityCli.runFailed(ok.answer.orEmpty(), 0, ok.error))
        assertEquals(true, AntigravityCli.runFailed("", 0, null))
        assertEquals(true, AntigravityCli.runFailed("Готово", 1, null))
    }

    @Test
    fun runFlagsAutoApproveToolsAndFallbackForOldAgy() {
        // Без --print-timeout: с ним agy обрывал сборку на 10 минутах и убивал фоновые задачи.
        assertTrue(AntigravityCli.RUN_FLAGS.contains("--dangerously-skip-permissions"))
        assertFalse(AntigravityCli.RUN_FLAGS.contains("--print-timeout"))
        assertEquals("--dangerously-skip-permissions", AntigravityCli.RUN_FLAGS.trim())
        assertTrue(AntigravityCli.unknownRunFlag("flag provided but not defined: -print-timeout"))
        assertTrue(AntigravityCli.unknownRunFlag("unknown flag --dangerously-skip-permissions"))
        assertEquals(false, AntigravityCli.unknownRunFlag("PERMISSION_DENIED (code 403) reason: UNSUPPORTED_LOCATION"))
        // Старый agy: убираем только тот флаг, который он не знает.
        assertEquals(AntigravityCli.RUN_FLAGS, AntigravityCli.nextRunFlags(AntigravityCli.LEGACY_RUN_FLAGS, "flag provided but not defined: -print-timeout"))
        assertEquals("", AntigravityCli.nextRunFlags(AntigravityCli.RUN_FLAGS, "unknown flag: --dangerously-skip-permissions"))
        assertEquals("", AntigravityCli.nextRunFlags(AntigravityCli.RUN_FLAGS, "unknown flag: --dangerously-skip-permissions"))
        assertEquals(AntigravityCli.RUN_FLAGS, AntigravityCli.nextRunFlags(AntigravityCli.RUN_FLAGS, "network error"))
        assertEquals(AntigravityCli.RUN_FLAGS, AntigravityCli.nextRunFlags(AntigravityCli.LEGACY_RUN_FLAGS, "Error: unknown argument --print-timeout"))
        assertEquals("", AntigravityCli.nextRunFlags("", "flag provided but not defined: -print-timeout"))
    }

    @Test
    fun parsesInitAndPrintTimeoutFromAgy() {
        // Реальный случай со скриншота: agy остановился по print timeout, фоновые задачи убиты.
        val init = AntigravityCli.parseEvent("""{"event":"init","conversation_id":"c1","init":{"cwd":"/work","tools":["run_command","write_to_file"],"permission_mode":"always-proceed"}}""")!!
        assertEquals("c1", init.conversationId)
        assertEquals("/work", init.cwd)
        assertEquals("always-proceed", init.permissionMode)
        assertEquals(2, init.toolsCount)
        val raw = "[agy] print timeout after 10m0s with 1 background task(s) still running; terminating them\n" +
            "AGY_ERROR: {\"short_error\":\"print timeout after 10m0s while the agent was waiting on 1 background task(s)\"}"
        assertTrue(AntigravityCli.printTimeoutHint(raw)!!.contains("print-timeout"))
        assertNull(AntigravityCli.printTimeoutHint("network error"))
        assertTrue(AntigravityCli.printTimeoutHint("""{"event":"result","result":{"status":"SUCCESS","response":"часть","finished_reason":"print_timeout"}}""") != null)
        val done = AntigravityCli.parseEvent("""{"event":"result","result":{"status":"SUCCESS","response":"Готово","finished_reason":""}}""")!!
        assertEquals("", done.finishedReason)
        assertNull(AntigravityCli.printTimeoutHint("Готово"))
        // Служебные строки agy не попадают в шаги как мусор, а дают понятную подпись.
        assertEquals("⏳ ждёт фоновую задачу агента…", AntigravityCli.serviceNote("root agent idle; waiting for 1 background task(s) to finish"))
        assertEquals("⏹ фоновые задачи остановлены", AntigravityCli.serviceNote("terminating 1 background task(s) on exit"))
        assertEquals("⏱ лимит времени agy истёк", AntigravityCli.serviceNote("AGY_ERROR: {\"short_error\":\"print timeout after 10m0s\"}"))
        assertEquals("⚠️ ошибка agy", AntigravityCli.serviceNote("error: something failed"))
        assertNull(AntigravityCli.serviceNote("обычная строка"))
    }

    @Test
    fun keepsStreamedAnswerWhenResultResponseIsEmpty() {
        // Реальный случай: ответ уже пришёл в потоке (agent_response), а в result.response пусто.
        assertEquals("Готово", AntigravityCli.pickAnswer("", "Готово", "", true))
        assertEquals("из потока", AntigravityCli.pickAnswer(null, "из потока", "сырой текст", false))
        assertEquals("из result", AntigravityCli.pickAnswer("из result", "из потока", "", true))
        assertEquals("сырой текст", AntigravityCli.pickAnswer("", "", "сырой текст", true))
        assertEquals("", AntigravityCli.pickAnswer("", "", "ошибка", false))
    }

    @Test
    fun parsesStepMetaUsageSubagentAndDenied() {
        val step = AntigravityCli.parseEvent("""{"event":"step_update","step_update":{"step_index":7,"state":"DONE","step_type":"agent_response","text_delta":"Hi","duration_seconds":2.5,"usage":{"input_tokens":100,"output_tokens":20,"thinking_tokens":7}}}""")!!
        assertEquals(7, step.stepIndex)
        assertEquals(2.5, step.durationSeconds, 0.001)
        assertEquals(100, step.inputTokens)
        assertEquals(20, step.outputTokens)
        assertEquals(7, step.thinkingTokens)
        val sub = AntigravityCli.parseEvent("""{"event":"step_update","step_update":{"step_type":"subagent","state":"DONE","tool_name":"invoke_subagent","subagent_info":{"subagents":[{"type_name":"research","role":"Alpha"}]}}}""")!!
        assertTrue(sub.toolDetail.contains("research") && sub.toolDetail.contains("Alpha"))
        val denied = AntigravityCli.parseEvent("""{"event":"result","result":{"status":"SUCCESS","response":"","denied_actions":[{"action":"command","display_name":"RunCommand"}]}}""")!!
        assertEquals(listOf("command"), denied.deniedActions)
        assertTrue(AntigravityCli.deniedHint(denied.deniedActions)!!.contains("command"))
        val textField = AntigravityCli.parseEvent("""{"event":"step_update","step_update":{"state":"ACTIVE","step_type":"agent_response","text":"кусок"}}""")!!
        assertEquals("кусок", textField.textDelta)
        val cached = AntigravityCli.parseEvent("""{"event":"step_update","step_update":{"state":"DONE","step_type":"agent_response","usage":{"input_tokens":1200,"cache_read_tokens":11800,"output_tokens":50}}}""")!!
        assertEquals(11800, cached.cacheReadTokens)
        assertEquals(13000, AntigravityCli.contextTokens(cached.inputTokens, cached.cacheReadTokens, cached.cacheWriteTokens))
        assertEquals("13 000", AntigravityCli.tokens(13000))
        assertEquals("1 048 576", AntigravityCli.tokens(1_048_576))
    }

    @Test
    fun explainsToolStepsInPlainWords() {
        assertEquals("запускает команду", AntigravityCli.describeTool("run_command"))
        assertEquals("читает файл", AntigravityCli.describeTool("view_file"))
        assertEquals("пишет файл", AntigravityCli.describeTool("write_to_file"))
        assertEquals("ищет в файлах", AntigravityCli.describeTool("grep_search"))
        assertEquals("ищет в интернете", AntigravityCli.describeTool("search_web"))
        assertEquals("", AntigravityCli.describeTool(""))
        assertEquals("работает инструментом", AntigravityCli.describeTool("custom_tool"))
        assertTrue(AntigravityCli.describeStep("checkpoint").contains("сжимает"))
        val line = AntigravityCli.toolLine("✅", "view_file", "/work/a.py", " · 1.2 с")
        assertTrue(line.contains("читает файл") && line.contains("view_file — /work/a.py") && line.endsWith("1.2 с"))
        assertTrue(AntigravityCli.progressLine("run_command", "ls -la").contains("запускает команду"))
    }

    @Test
    fun parsesAgentsAndDropsUnknownExtraFlags() {
        val out = listOf("Error: not signed in", "reviewer\tReviewer — code review", "helper", "helper\tDup").joinToString("\n")
        assertEquals(listOf("reviewer", "helper"), AntigravityCli.parseAgents(out))
        val flags = AntigravityCli.RUN_FLAGS + "--effort high --agent reviewer --settings '{\"modelProvider\":\"gemini\"}' "
        val noEffort = AntigravityCli.nextRunFlags(flags, "Error: unknown flag: --effort")
        assertTrue(noEffort.contains("--agent reviewer") && !noEffort.contains("--effort"))
        val noAgent = AntigravityCli.nextRunFlags(flags, "flag provided but not defined: -agent")
        assertTrue(noAgent.contains("--effort high") && !noAgent.contains("--agent"))
        val noSettings = AntigravityCli.nextRunFlags(flags, "unknown flag: --settings")
        assertTrue(noSettings.contains("--effort high") && !noSettings.contains("--settings"))
        assertEquals("45 с", AntigravityCli.elapsed(45))
        assertEquals("2 мин 10 с", AntigravityCli.elapsed(130))
        assertEquals("1 ч 5 мин", AntigravityCli.elapsed(3900))
    }

    @Test
    fun buildsSessionSettingsForOrchestratorAndExtras() {
        // Без настроек строка не нужна: agy возьмёт свои settings.json.
        assertEquals(null, AntigravityCli.sessionSettings())
        val empty = AntigravityCli.sessionSettings(geminiProvider = true)
        assertTrue(empty != null && empty.contains("\"modelProvider\":\"gemini\"") && !empty.contains("orchestrator"))
        val json = AntigravityCli.sessionSettings(
            geminiProvider = true,
            planner = "gemini-4-neon-high",
            executor = "Orchestrator (Neon)",
            showThinking = true,
            allowNonWorkspace = true,
            verbosity = "high",
            g1Credits = true,
        )!!
        val o = org.json.JSONObject(json)
        assertEquals("gemini", o.optString("modelProvider"))
        assertEquals("gemini-4-neon-high", o.optJSONObject("orchestrator")?.optString("planner"))
        assertEquals("Orchestrator (Neon)", o.optJSONObject("orchestrator")?.optString("executor"))
        assertEquals(true, o.optBoolean("showThinking"))
        assertEquals(true, o.optBoolean("allowNonWorkspaceAccess"))
        assertEquals("high", o.optString("verbosity"))
        assertEquals(true, o.optBoolean("useG1Credits"))
        // Неизвестная подробность и опасные символы в модели не попадают в --settings.
        assertEquals(null, AntigravityCli.sessionSettings(planner = "x'; rm -rf /", verbosity = "max"))
        // Старый agy: --mode тоже убирается по ошибке о неизвестном флаге.
        val flags = AntigravityCli.RUN_FLAGS + "--mode plan --sandbox --agent reviewer "
        val noMode = AntigravityCli.nextRunFlags(flags, "unknown flag: --mode")
        assertTrue(!noMode.contains("--mode") && noMode.contains("--sandbox") && noMode.contains("--agent reviewer"))
        assertEquals("только план", AntigravityCli.modeLabel("plan"))
        assertEquals("кратко", AntigravityCli.verbosityLabel("low"))
    }

    @Test
    fun unlockerNoteNamesSourceAndLimits() {
        assertTrue(AgUnlocker.NOTE.contains("github.com/confeden/Antigravity"))
        assertTrue(AgUnlocker.LINK.startsWith("https://github.com/confeden/Antigravity"))
        assertTrue(AgUnlocker.NOTE.contains("inexigible"))
        assertTrue(AgUnlocker.NOTE.contains("VPN"))
    }

    @Test
    fun updateChecksSpaceBeforeBackupAndRecoversInterruptedUpdate() {
        val install = AntigravityCli.command()
        val update = AntigravityCli.updateCommand()
        // Место проверяется до резервной копии; для обновления порог больше (копия + новый agy).
        val spaceAt = update.indexOf("мало места")
        val backupAt = update.indexOf("mkdir -p \"\$BACKUP\"")
        assertTrue(spaceAt > 0 && backupAt > 0 && spaceAt < backupAt)
        assertTrue(install.contains("MINFREE=1024000") && update.contains("MINFREE=2048000"))
        assertTrue(update.contains("для обновления нужно около 1600 МБ") && install.contains("для установки нужно около 1000 МБ"))
        // Копия от сорванного обновления возвращается и в начале следующего обновления.
        assertTrue(update.contains("копию старого agy от прерванного обновления"))
        assertTrue(update.indexOf("restore_old()") < update.indexOf("mkdir -p \"\$BACKUP\""))
        // И при запуске приложения отдельной командой.
        val rec = AntigravityCli.recoverCommand()
        assertTrue(rec.contains(".agy-backup") && rec.contains("BACKUP/ready") && rec.contains("cp -a") && rec.contains("rm -rf"))
        assertFalse(rec.contains("§"))
        // «Antigravity: проверка» показывает копию и свободное место.
        val check = AntigravityCli.checkCommand()
        assertTrue(check.contains(".agy-backup/ready") && check.contains("свободно в /usr/local"))
    }

    @Test
    fun readsLatestVersionFromManifestAndCompares() {
        val man = """{"version":"1.6.4","url":"https://example/x.tar.gz"}"""
        assertEquals("1.6.4", AntigravityCli.latestVersion(man))
        assertEquals(null, AntigravityCli.latestVersion("not json"))
        assertEquals(null, AntigravityCli.latestVersion("""{"version":""}"""))
        assertEquals("1.6.4", AntigravityCli.parseVersion("agy version 1.6.4 (linux/arm64)"))
        assertTrue(AntigravityCli.newerVersion("1.6.3", "1.6.4"))
        assertTrue(AntigravityCli.newerVersion("1.6.9", "1.7.0"))
        assertFalse(AntigravityCli.newerVersion("1.6.4", "1.6.4"))
        assertFalse(AntigravityCli.newerVersion("1.7.0", "1.6.4"))
        assertFalse(AntigravityCli.newerVersion(null, "1.6.4"))
        assertFalse(AntigravityCli.newerVersion("1.6.4", null))
        assertTrue(AntigravityCli.MANIFEST_URL.endsWith("/manifests/linux_arm64.json"))
    }

    @Test
    fun detectsUnknownModelAndAuthTimeoutErrors() {
        // Реальный случай со скриншота: сохранённая модель пропала из agy после смены аккаунта.
        val err = "invalid model selection (--model \"gemini-pro-orchestrator-neon\" --effort \"\"): " +
            "model gemini-pro-orchestrator-neon is not recognized as a known model or custom model in settings"
        assertTrue(AntigravityCli.unknownModel(err))
        assertTrue(AntigravityCli.unknownModelHint(err, "gemini-pro-orchestrator-neon")!!.contains("gemini-pro-orchestrator-neon"))
        assertFalse(AntigravityCli.unknownModel("PERMISSION_DENIED (code 403) reason: UNSUPPORTED_LOCATION"))
        assertNull(AntigravityCli.unknownModelHint("network error", "x"))
        // Истёкший вход: agy не дождался подтверждения, хотя login --status мог ещё показывать вход.
        val auth = AntigravityCli.authTimedOutHint("Error: timed out waiting for authentication")
        assertTrue(auth != null && auth.contains("Antigravity: войти"))
        assertTrue(AntigravityCli.authTimedOutHint("Fetching available models...\nError: Please sign in to view available models.") != null)
        assertTrue(AntigravityCli.authTimedOutHint("Error: unauthenticated") != null)
        assertNull(AntigravityCli.authTimedOutHint("invalid model selection"))
        assertNull(AntigravityCli.authTimedOutHint("network timeout"))
    }

    @Test
    fun detectsVideoTasksAndExplainsFfmpegFrames() {
        assertTrue(AntigravityCli.isVideoTask("Посмотри SVID_20261227_170343_1.mp4 и скажи, что там"))
        assertTrue(AntigravityCli.isVideoTask("Прочитай видео из папки скрины"))
        assertTrue(AntigravityCli.isVideoTask("Извлеки кадры из ролика"))
        assertTrue(AntigravityCli.isVideoTask("Use ffmpeg to inspect video"))
        assertFalse(AntigravityCli.isVideoTask("Почини сборку APK"))
        assertTrue(AntigravityCli.VIDEO_HINT.contains("ffmpeg"))
        assertTrue(AntigravityCli.VIDEO_HINT.contains("read_file"))
        assertTrue(AntigravityCli.VIDEO_HINT.contains("fps=1/5"))
    }

    @Test
    fun idleChoicesAndWarningSplit() {
        assertEquals(listOf(30, 60, 120, 480, 0), AntigravityCli.IDLE_CHOICES)
        assertEquals("30 мин", AntigravityCli.idleLabel(30))
        assertEquals("1 ч", AntigravityCli.idleLabel(60))
        assertEquals("8 ч", AntigravityCli.idleLabel(480))
        assertEquals("без предела", AntigravityCli.idleLabel(0))
        assertTrue(AntigravityCli.WARNING_INTRO.contains("VPN"))
        assertFalse(AntigravityCli.WARNING.contains("бета", ignoreCase = true))
        assertTrue(AntigravityCli.WARNING_REST.contains("VPN"))
        assertEquals(AntigravityCli.WARNING_INTRO + "\n\n" + AntigravityCli.WARNING_REST, AntigravityCli.WARNING)
    }
}
