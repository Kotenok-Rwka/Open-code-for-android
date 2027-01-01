package com.pocketcode.ui

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * OpenCode 2 (основная версия, 1.x остаётся запасной). Ставится в свою папку и держит свои настройки, вход и беседы
 * в /root/.oc2, поэтому установка 1.x и её беседы не меняются: выключил переключатель — работает 1.x.
 *
 * Отличия 2.x, учтённые здесь: пакет @opencode/cli-linux-*, вход хранится в базе (ключи передаются переменными
 * окружения), права задаются списком "permissions" в конфиге, а не переменной OPENCODE_PERMISSION,
 * фоновый сервер в proot не нужен и отключается.
 */
object OpenCode2 {
    const val DIR = "/usr/local/oc2"
    const val HOME = "/root/.oc2"
    /** Папка настроек 2.x внутри Linux: XDG_CONFIG_HOME=$HOME/config. */
    const val CONFIG_DIR = "/root/.oc2/config/opencode"
    /** Правила PocketCode для OpenCode 2, подключаются через "instructions" в opencode.json. */
    const val INSTRUCTIONS_FILE = "/root/.oc2/config/opencode/pocketcode.md"
    /**
     * Бесплатный поиск без ключа. Платный встроенный поиск OpenCode (хостинг) при нулевом балансе отвечает HTTP 402.
     * По умолчанию TinyFish: бесплатный Exa требует прямого IPv4 и на мобильной сети, IPv6 или через прокси
     * отвечает HTTP 403. TinyFish без ключа работает и в мобильных сетях.
     */
    const val SEARCH_PROVIDER = "tinyfish"
    val SEARCH_PROVIDERS = listOf("tinyfish", "exa", "tavily", "parallel", "firecrawl")
    const val FALLBACK_VERSION = "2.6.4"
    const val MIN_FREE_KB = 450000

    /** Версия из вывода `opencode --version` («opencode v2.6.1» → «2.6.1»). */
    fun parseVersion(out: String): String? = Regex("(\\d+\\.\\d+\\.\\d+)").find(out)?.groupValues?.get(1)

    /** true, если установленная версия старше [latest] (сравнение по числам). */
    fun isOlder(installed: String, latest: String): Boolean {
        fun parts(v: String) = v.split('.').mapNotNull { it.toIntOrNull() }
        val a = parts(installed); val b = parts(latest)
        if (a.isEmpty() || b.isEmpty()) return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
            if (x != y) return x < y
        }
        return false
    }

    /** Последняя версия 2.x из ответа реестра npm (`.../latest`). */
    fun latestFromRegistry(json: String): String? =
        Regex("\"version\"\\s*:\\s*\"(2\\.\\d+\\.\\d+)\"").find(json)?.groupValues?.get(1)

    /** Пакет npm для этой архитектуры и libc; null — архитектура без сборки OpenCode 2 (например, 32-битный ARM). */
    fun packageName(arch: String, musl: Boolean): String? {
        val base = when (arch) {
            "aarch64", "arm64" -> "cli-linux-arm64"
            "x86_64", "amd64" -> "cli-linux-x64"
            else -> return null
        }
        return base + if (musl) "-musl" else ""
    }

    /**
     * Ключ плашки «обновить OpenCode»: для какой версии её уже скрыли.
     * null — плашку не показывать (всё свежее или OpenCode 2 для этого устройства не выпускается).
     */
    fun bannerKey(v2Installed: Boolean, v1Installed: Boolean, v2Version: String, latest: String, v2Available: Boolean): String? = when {
        v2Installed -> if (v2Version.isNotBlank() && isOlder(v2Version, latest)) latest else null
        v1Installed && v2Available -> "1.x"
        else -> null
    }

    /** Текст плашки обновления OpenCode. */
    fun bannerText(v2Installed: Boolean, v2Version: String, latest: String): String =
        if (v2Installed) "Установлен OpenCode $v2Version, а уже вышла версия $latest."
        else "Установлен старый OpenCode 1.x. Доступно обновление до OpenCode $latest."

    /** Начало любой команды opencode в режиме 2.x. */
    const val ENV = "export PATH=$DIR:\"\$PATH\" XDG_DATA_HOME=$HOME/data XDG_CONFIG_HOME=$HOME/config " +
        "XDG_CACHE_HOME=$HOME/cache XDG_STATE_HOME=$HOME/state OPENCODE_LOG_LEVEL=ERROR; "

    private val keyVars = mapOf(
        "opencode" to "OPENCODE_API_KEY", "opencode-go" to "OPENCODE_API_KEY", "anthropic" to "ANTHROPIC_API_KEY",
        "openai" to "OPENAI_API_KEY", "openrouter" to "OPENROUTER_API_KEY", "deepseek" to "DEEPSEEK_API_KEY",
        "google" to "GOOGLE_GENERATIVE_AI_API_KEY", "groq" to "GROQ_API_KEY",
        // ключи провайдеров веб-поиска (websearch), если пользователь сохранил их через «Ключ OpenCode»
        "exa" to "EXA_API_KEY", "tinyfish" to "TINYFISH_API_KEY", "tavily" to "TAVILY_API_KEY",
        "parallel" to "PARALLEL_API_KEY", "firecrawl" to "FIRECRAWL_API_KEY",
    )

    /**
     * Переменные с ключами из сохранённых в приложении ([keys]: провайдер → ключ). У Zen и Go переменная одна,
     * поэтому берётся ключ провайдера выбранной модели [model].
     */
    fun keyEnv(keys: Map<String, String>, model: String): String {
        val chosen = model.substringBefore('/', "")
        val out = LinkedHashMap<String, String>()
        for ((provider, key) in keys.entries.sortedBy { if (it.key == chosen) 1 else 0 }) {
            val name = keyVars[provider] ?: continue
            if (key.isNotBlank()) out[name] = key
        }
        return out.entries.joinToString("") { "export ${it.key}='${it.value.replace("'", "")}'; " }
    }

    /** Что считать выбранным, если пользователь переключатель не трогал: у кого стоит только 1.x, тот не ломается. */
    fun use(choice: String?, v2Installed: Boolean, v1Installed: Boolean): Boolean = when (choice) {
        "1" -> true
        "0" -> false
        else -> v2Installed || !v1Installed
    }

    private fun envName(id: String) = "PC_KEY_" + id.uppercase().replace(Regex("[^A-Z0-9]"), "_")

    private fun options(p: kotlinx.serialization.json.JsonElement) = (p as? JsonObject)?.get("options") as? JsonObject

    private fun str(o: JsonObject?, key: String) = (o?.get(key) as? JsonPrimitive)?.content.orEmpty()

    /** Свои провайдеры из конфига 1.x ("provider") в формате 2.x ("providers"). Ключи в файл не пишутся. */
    fun providers(v1: JsonObject?): JsonObject = JsonObject(
        v1.orEmpty().mapNotNull { (id, p) ->
            val url = str(options(p), "baseURL")
            if (url.isEmpty()) return@mapNotNull null
            val out = linkedMapOf<String, kotlinx.serialization.json.JsonElement>(
                "name" to JsonPrimitive(id),
                "package" to JsonPrimitive("@opencode/ai/providers/openai-compatible"),
                "settings" to JsonObject(mapOf("baseURL" to JsonPrimitive(url))),
                "models" to ((p as JsonObject)["models"] as? JsonObject ?: JsonObject(emptyMap())),
            )
            if (str(options(p), "apiKey").isNotEmpty()) out["env"] = JsonArray(listOf(JsonPrimitive(envName(id))))
            id to JsonObject(out)
        }.toMap(),
    )

    /** Ключи своих провайдеров переменными окружения, имена те же, что в [providers]. */
    fun customKeyEnv(v1: JsonObject?): String = v1.orEmpty().entries.joinToString("") { (id, p) ->
        val key = str(options(p), "apiKey")
        if (key.isEmpty()) "" else "export ${envName(id)}='${key.replace("'", "")}'; "
    }

    /** MCP-сервер из настроек: local (команда запуска) или remote (адрес). */
    data class Mcp(val name: String, val kind: String, val target: String)
    /** Своя команда OpenCode (слэш-команда): имя, описание, текст-шаблон. */
    data class Cmd(val name: String, val description: String, val template: String)

    /** Проверка MCP-сервера: null — всё верно, иначе текст ошибки. */
    fun mcpError(name: String, kind: String, target: String): String? {
        val n = name.trim()
        if (n.isEmpty() || !Regex("[A-Za-z0-9._-]+").matches(n)) return "Имя: латиница, цифры, точка, дефис."
        val t = target.trim()
        if (t.isEmpty()) return if (kind == "remote") "Укажи адрес сервера (https://…)." else "Укажи команду запуска."
        if (t.contains('\n') || t.contains('|') || t.contains('¦')) return "Нельзя перевод строки и символы | и ¦."
        if (kind == "remote" && !t.startsWith("http://") && !t.startsWith("https://")) return "Адрес должен начинаться с http:// или https://."
        return null
    }

    /** Разбор команды запуска MCP на аргументы: кавычки сохраняют пробелы внутри. */
    fun splitArgs(s: String): List<String> {
        val out = mutableListOf<String>(); val cur = StringBuilder(); var q: Char? = null; var has = false
        for (c in s) {
            when {
                q != null -> if (c == q) q = null else cur.append(c)
                c == '\'' || c == '"' -> { q = c; has = true }
                c.isWhitespace() -> if (cur.isNotEmpty() || has) { out += cur.toString(); cur.clear(); has = false }
                else -> cur.append(c)
            }
        }
        if (cur.isNotEmpty() || has) out += cur.toString()
        return out
    }

    /** Список MCP-серверов из сохранённой строки «имя|тип|команда или адрес» через ¦. */
    fun parseMcp(raw: String): List<Mcp> = raw.split('¦').mapNotNull { line ->
        val p = line.split('|', limit = 3)
        if (p.size < 3 || p[0].isBlank() || p[1].isBlank() || p[2].isBlank()) null else Mcp(p[0].trim(), p[1].trim(), p[2].trim())
    }

    /** Проверка доп. настроек JSON OpenCode: null — всё верно (или пусто), иначе текст ошибки. */
    fun extraJsonError(text: String): String? {
        val t = text.trim()
        if (t.isEmpty()) return null
        val el = runCatching { Json.parseToJsonElement(t) }.getOrNull() ?: return "Это не JSON: проверь скобки, кавычки и запятые."
        if (el !is JsonObject) return "Нужен объект JSON: начни с { и закончи }."
        return null
    }

    /** Buffer встроенного сжатия OpenCode в процентах окна модели (1..99) или null, если поле пустое/неверное. */
    fun compactBufferPercent(input: String?): Int? {
        val s = input.orEmpty().trim().removeSuffix("%").trim()
        if (s.isEmpty() || s.length > 2 || !s.all { it.isDigit() }) return null
        return s.toIntOrNull()?.takeIf { it in 1..99 }
    }

    /**
     * Блок compaction для opencode.json. Это свободное место в конце окна, а не точка сжатия:
     * buffer "20%" значит «сжатие при заполнении на 80%». auto — переключатель встроенного сжатия;
     * при выключенном auto buffer не пишется. Другие ключи compaction из доп. JSON (keep, background)
     * остаются. Если поле buffer заполнено — auto и buffer задаёт приложение. Если поле buffer
     * пустое, auto и buffer из доп. JSON сохраняются; без них auto берётся из переключателя,
     * а buffer не пишется (действует запас OpenCode по умолчанию). Выключенный переключатель
     * всегда пишет auto=false и убирает buffer.
     */
    fun compactionConfig(auto: Boolean, bufferPercent: String?, extra: JsonObject? = null): JsonObject {
        val out = LinkedHashMap<String, JsonElement>()
        extra?.forEach { (k, v) -> out[k] = v }
        if (!auto) {
            out["auto"] = JsonPrimitive(false)
            out.remove("buffer")
            return JsonObject(out)
        }
        val p = compactBufferPercent(bufferPercent)
        if (p != null) {
            out["auto"] = JsonPrimitive(true)
            out["buffer"] = JsonPrimitive("$p%")
        } else if (out["auto"] == null) {
            out["auto"] = JsonPrimitive(true)
        }
        return JsonObject(out)
    }

    /** Модель с вариантом: «провайдер/модель#вариант» (если вариант ещё не указан). */
    fun modelWithVariant(model: String, variant: String): String {
        val m = model.trim()
        val v = variant.trim().replace("#", "").replace(" ", "")
        if (m.isEmpty() || v.isEmpty() || m.contains('#')) return m
        return "$m#$v"
    }

    /** Флаг выбора агента для `opencode run`: build, plan или свой агент из конфига. */
    fun agentArgs(agent: String): String {
        val a = agent.trim()
        if (a.isEmpty() || !Regex("[A-Za-z0-9._-]+").matches(a)) return ""
        return " --agent '$a'"
    }

    /** Имена агентов оркестратора, которые приложение пишет в opencode.json. */
    val ORCH_AGENTS = listOf("planner", "executor")

    /** Модель агента оркестратора: «провайдер/модель» с необязательным «#вариант». null — пусто или недопустимые символы. */
    fun orchModel(v: String): String? {
        val m = v.trim()
        if (m.isEmpty() || m.length > 120 || !m.contains('/')) return null
        if (!Regex("[A-Za-z0-9._/:@#-]+").matches(m)) return null
        return m
    }

    /**
     * Агенты оркестратора для opencode.json: planner (читает и планирует, файлы не меняет) и executor
     * (выполняет план и меняет файлы). Модели берутся из полей «планировщик» и «исполнитель»;
     * пустое поле — агент не добавляется. null — оба поля пустые или недопустимые.
     */
    fun orchestratorAgents(planner: String, executor: String): JsonObject? {
        val out = LinkedHashMap<String, JsonElement>()
        orchModel(planner)?.let { m ->
            out["planner"] = buildJsonObject {
                put("description", "Планировщик PocketCode: изучает проект и строит план, файлы не меняет")
                put("mode", "all")
                put("model", m)
                put("system", "Ты планировщик. Изучи проект и составь пошаговый план решения задачи. Не меняй файлы.")
                put("permissions", buildJsonArray {
                    add(buildJsonObject { put("action", "edit"); put("resource", "*"); put("effect", "deny") })
                })
            }
        }
        orchModel(executor)?.let { m ->
            out["executor"] = buildJsonObject {
                put("description", "Исполнитель PocketCode: выполняет план и меняет файлы проекта")
                put("mode", "all")
                put("model", m)
                put("system", "Ты исполнитель. Выполни задачу и план, меняй файлы проекта и проверяй результат.")
            }
        }
        return if (out.isEmpty()) null else JsonObject(out)
    }

    /** Свои команды из доп. JSON (поле commands), чтобы PocketCode мог их так же разворачивать. */
    fun extraCommands(extraJson: String): List<Cmd> {
        val o = runCatching { Json.parseToJsonElement(extraJson.trim()) as? JsonObject }.getOrNull() ?: return emptyList()
        val c = o["commands"] as? JsonObject ?: return emptyList()
        return c.mapNotNull { (k, v) ->
            val vo = v as? JsonObject ?: return@mapNotNull null
            val t = str(vo, "template")
            if (t.isBlank()) null else Cmd(k, str(vo, "description"), t)
        }
    }

    /**
     * Шаблон своей команды: $ARGUMENTS — все аргументы строкой, $1, $2… — по словам (кавычки группируют слова,
     * старший номер забирает остаток). Если заполнителей нет, аргументы добавляются в конец через пустую строку.
     */
    fun expandCommandTemplate(template: String, argsLine: String): String {
        val args = splitArgs(argsLine)
        val posRe = Regex("""\$(\d+)""")
        val maxPos = posRe.findAll(template).mapNotNull { it.groupValues[1].toIntOrNull() }.filter { it > 0 }.maxOrNull() ?: 0
        var hasArg = false
        val out = Regex("\\\$ARGUMENTS|\\\$(\\d+)").replace(template) { m ->
            if (m.value == "\$ARGUMENTS") {
                hasArg = true
                argsLine
            } else {
                val n = m.groupValues[1].toIntOrNull() ?: return@replace m.value
                if (n <= 0) return@replace m.value
                hasArg = true
                if (n == maxPos) args.drop(n - 1).joinToString(" ") else args.getOrElse(n - 1) { "" }
            }
        }
        return (if (!hasArg && argsLine.isNotBlank()) out.trimEnd() + "\n\n" + argsLine else out).trim()
    }

    /** «/review src/a.ts» → текст по шаблону своей команды; null — это не наша команда. */
    fun expandCommand(text: String, commands: List<Cmd>): String? {
        val t = text.trim()
        if (!t.startsWith("/")) return null
        val head = t.takeWhile { !it.isWhitespace() }
        val name = head.drop(1).trim().lowercase()
        if (name.isEmpty()) return null
        val cmd = commands.firstOrNull { it.name.trim().removePrefix("/").lowercase() == name } ?: return null
        if (cmd.template.isBlank()) return null
        return expandCommandTemplate(cmd.template, t.drop(head.length).trim())
    }

    /**
     * Конфиг с правами: чтение .env разрешено, вне проекта — всё (allowAll) или только /tmp и [granted].
     * Поиск переключён на [websearch] (по умолчанию бесплатный TinyFish): встроенный платный поиск OpenCode
     * при нулевом балансе отвечает HTTP 402, а бесплатный Exa на мобильной сети отвечает HTTP 403.
     * Подключаются правила из [instructions], MCP-серверы [mcp], плагины [plugins], команды [commands]
     * и доп. настройки из [extraJson] (agents, skills, compaction и т.п.): поля, которые ведёт приложение
     * (permissions, websearch, instructions), из доп. JSON не перезаписываются.
     * Встроенное автосжатие задают [compactAuto] и [compactBuffer] (buffer — свободное место в % окна);
     * при пустом buffer auto и buffer из compaction в доп. JSON сохраняются.
     */
    fun config(
        allowAll: Boolean, granted: List<String>, custom: JsonObject? = null, websearch: String = SEARCH_PROVIDER,
        mcp: List<Mcp> = emptyList(), plugins: List<String> = emptyList(),
        commands: List<Cmd> = emptyList(), extraJson: String = "",
        orchPlanner: String = "", orchExecutor: String = "",
        compactAuto: Boolean = true, compactBuffer: String? = null,
    ): String {
        fun rule(action: String, resource: String, effect: String) = buildJsonObject {
            put("action", action)
            put("resource", resource.replace("\\", "").replace("\"", ""))
            put("effect", effect)
        }
        val rules = buildJsonArray {
            add(rule("read", "*.env", "allow")); add(rule("read", "*.env.*", "allow"))
            add(rule("external_directory", "*", if (allowAll) "allow" else "ask"))
            if (!allowAll) (listOf("/tmp", "/tmp/*") + granted.flatMap { it.split(", ") }).distinct().forEach { add(rule("external_directory", it, "allow")) }
        }
        val own = providers(custom)
        val search = websearch.trim().lowercase().takeIf { it in SEARCH_PROVIDERS } ?: SEARCH_PROVIDER
        val base = linkedMapOf<String, JsonElement>(
            "\$schema" to JsonPrimitive("https://opencode.ai/config.json"),
            "permissions" to rules,
            "websearch" to buildJsonObject { put("provider", search) },
            "instructions" to buildJsonArray { add(JsonPrimitive(INSTRUCTIONS_FILE)) },
        )
        val extra = if (extraJsonError(extraJson) == null) (runCatching { Json.parseToJsonElement(extraJson.trim()) as? JsonObject }.getOrNull()) else null
        val managed = setOf("\$schema", "permissions", "websearch", "instructions")
        extra?.forEach { (k, v) -> if (k !in managed) base[k] = v }
        val extraProviders = base["providers"] as? JsonObject
        val prov = when {
            own.isEmpty() -> extraProviders ?: JsonObject(emptyMap())
            extraProviders == null -> own
            else -> JsonObject(extraProviders + own)
        }
        if (prov.isNotEmpty()) base["providers"] = prov
        if (mcp.isNotEmpty()) {
            val old = base["mcp"] as? JsonObject
            val oldServers = old?.get("servers") as? JsonObject ?: JsonObject(emptyMap())
            val servers = LinkedHashMap<String, JsonElement>(oldServers)
            for (m in mcp) {
                servers[m.name] = if (m.kind == "remote") buildJsonObject { put("type", "remote"); put("url", m.target) }
                else buildJsonObject { put("type", "local"); put("command", buildJsonArray { splitArgs(m.target).forEach { add(JsonPrimitive(it)) } }) }
            }
            base["mcp"] = JsonObject((old ?: JsonObject(emptyMap())) + mapOf("servers" to JsonObject(servers)))
        }
        if (plugins.isNotEmpty()) {
            val arr = (base["plugins"] as? JsonArray ?: JsonArray(emptyList())).toMutableList()
            plugins.map { it.trim() }.filter { it.isNotEmpty() }.forEach { p -> if (arr.none { it == JsonPrimitive(p) }) arr += JsonPrimitive(p) }
            base["plugins"] = JsonArray(arr)
        }
        if (commands.isNotEmpty()) {
            val old = base["commands"] as? JsonObject ?: JsonObject(emptyMap())
            val m = LinkedHashMap<String, JsonElement>(old)
            for (c in commands) m[c.name] = buildJsonObject { put("description", c.description); put("template", c.template) }
            base["commands"] = JsonObject(m)
        }
        // Агенты оркестратора planner и executor: добавляются к agents из доп. JSON и заменяют одноимённых
        val orch = orchestratorAgents(orchPlanner, orchExecutor)
        if (orch != null) {
            val oldAgents = base["agents"] as? JsonObject ?: JsonObject(emptyMap())
            base["agents"] = JsonObject(oldAgents + orch)
        }
        // Встроенное автосжатие OpenCode: переключатель и buffer из настроек важнее доп. JSON
        base["compaction"] = compactionConfig(compactAuto, compactBuffer, base["compaction"] as? JsonObject)
        return JsonObject(base).toString()
    }

    /**
     * Правила PocketCode для OpenCode 2. В `opencode run` встроенный инструмент question отменяется:
     * ответить ему некому, и модель получает ошибку. Поэтому вопросы идут карточками PocketCode
     * (блок QUESTIONS), а поиск настроен на бесплатный TinyFish, а не на платный хостинг OpenCode.
     */
    fun instructions(): String = """
# PocketCode

- Инструмент `question` в этом запуске не работает: ответить на него некому, вызов падает с ошибкой. Не вызывай его.
- Нужно уточнить у пользователя — напиши в конце ответа блок без обёртки ``` и без текста после него:
QUESTIONS
TAG: тема
Q: вопрос
- вариант
- вариант
/QUESTIONS
До 3 вопросов, 2-4 варианта, на языке пользователя. Приложение сразу покажет карточку, пользователь может выбрать один или несколько вариантов, а ответ придёт следующим сообщением. Спрашивай только когда без ответа можно сделать не то; «продолжить?» не спрашивай.
- `websearch` работает через бесплатный TinyFish. Если поиск вернул ошибку (HTTP 402, 401, 403, 429), не повторяй тот же запрос: открой известный адрес через `webfetch` или скажи пользователю, чего не хватает.
- `webfetch` при любой неудаче пишет только «Unable to fetch <адрес>» и скрывает причину (404, 403, таймаут, блокировка сайта). Не повторяй тот же адрес через `webfetch`. Если страница нужна, возьми её через `shell`: `curl -sL --max-time 30 -A 'Mozilla/5.0' '<адрес>' | head -c 60000` — curl в Linux работает. Если и curl не дал страницу, возьми другой источник или скажи пользователю, что сайт не отдаёт страницу.
""".trimIndent()

    private val SCRIPT = """
echo "=== OpenCode 2: установка ==="
fail() { echo "ОШИБКА: §*"; echo "код установки: 1"; exit 1; }
case "§(uname -m)" in
  aarch64|arm64) A=arm64 ;;
  x86_64|amd64) A=x64 ;;
  *) fail "процессор §(uname -m) не поддерживается" ;;
esac
M=""
if [ -f /etc/alpine-release ] || ldd --version 2>&1 | grep -qi musl; then M="-musl"; fi
B=""
if [ "§A" = x64 ] && [ -z "§M" ] && ! grep -qw avx2 /proc/cpuinfo 2>/dev/null; then B="-baseline"; fi
if [ "§A" = x64 ] && [ -n "§M" ] && ! grep -qw avx2 /proc/cpuinfo 2>/dev/null; then echo "   AVX2 нет, а musl-сборки без AVX2 нет: пробую обычную musl"; fi
P="cli-linux-§A§B§M"
for D in /tmp /usr/local; do
  F=§(df -Pk "§D" 2>/dev/null | awk 'NR==2{print §4}')
  if [ -n "§F" ] && [ "§F" -lt @MINFREE@ ] 2>/dev/null; then fail "мало места в §D: свободно §((F / 1024)) МБ, нужно §((@MINFREE@ / 1024)) МБ"; fi
done
echo ">> системные пакеты"
if command -v apt-get >/dev/null 2>&1; then
  apt-get -o APT::Sandbox::User=root update -qq >/dev/null 2>&1
  DEBIAN_FRONTEND=noninteractive apt-get -o APT::Sandbox::User=root install -y --no-install-recommends curl ca-certificates tar gzip libstdc++6 libgcc-s1 >/dev/null 2>&1
elif command -v apk >/dev/null 2>&1; then
  apk add --no-cache curl ca-certificates tar gzip libstdc++ libgcc >/dev/null 2>&1
fi
T=/tmp/oc2-install
mkdir -p "§T" @DIR@ || fail "не создаётся папка"
DONE=0
for R in https://registry.npmjs.org https://registry.npmmirror.com; do
  U="§R/@opencode/§P"
  V=§(curl -fsSL --connect-timeout 15 --max-time 60 "§U/latest" 2>/dev/null | grep -o '"version"[: ]*"2\.[^"]*"' | head -n 1 | cut -d'"' -f4)
  [ -n "§V" ] || V="@FALLBACK@"
  S=§(curl -fsSL --connect-timeout 15 --max-time 60 "§U/§V" 2>/dev/null | grep -o '"shasum"[: ]*"[0-9a-f]*"' | head -n 1 | cut -d'"' -f4)
  echo ">> скачиваю OpenCode §V (около 120 МБ), источник §R"
  N=0
  while [ "§N" -lt 3 ]; do
    N=§((N + 1))
    curl -fL --connect-timeout 20 --max-time 400 --speed-limit 2048 --speed-time 60 -C - "§U/-/§P-§V.tgz" -o "§T/§P-§V.tgz" >/dev/null 2>&1 && break
    echo "   загрузка прервалась (попытка §N из 3)"
  done
  if [ -n "§S" ] && [ "§(sha1sum "§T/§P-§V.tgz" 2>/dev/null | cut -d' ' -f1)" != "§S" ]; then
    echo "   файл не скачался или повреждён"; rm -f "§T/§P-§V.tgz"; continue
  fi
  echo ">> распаковываю"
  tar -tzf "§T/§P-§V.tgz" 2>/dev/null | grep -q 'package/bin/opencode' || { echo "   в архиве нет программы"; rm -f "§T/§P-§V.tgz"; continue; }
  # при обновлении старый бинарник занимает ~260 МБ: убираем его до распаковки, иначе не хватит места
  rm -f @DIR@/opencode @DIR@/.opencode.new
  tar -xzf "§T/§P-§V.tgz" -O package/bin/opencode > @DIR@/.opencode.new 2>/dev/null
  [ -s @DIR@/.opencode.new ] || { echo "   в архиве нет программы"; rm -f "§T/§P-§V.tgz"; continue; }
  chmod 755 @DIR@/.opencode.new
  mv -f @DIR@/.opencode.new @DIR@/opencode
  DONE=1
  break
done
rm -rf "§T" @DIR@/.opencode.new
[ "§DONE" = 1 ] || fail "не удалось скачать, проверь интернет или VPN"
@ENV@
W=§(timeout 120 @DIR@/opencode --version 2>&1 | head -n 1)
case "§W" in
  *2.*) echo "   запускается: §W" ;;
  *) fail "не запускается: §W" ;;
esac
# без общего фонового сервера: в proot он умирает вместе с командой и следующая ждёт его впустую
timeout 60 @DIR@/opencode service set disabled true 2>&1 | head -n 3
echo "код установки: 0"
""".trimIndent()

    fun installCommand(): String = SCRIPT.replace('§', '$')
        .replace("@ENV@", ENV)
        .replace("@DIR@", DIR)
        .replace("@FALLBACK@", FALLBACK_VERSION)
        .replace("@MINFREE@", MIN_FREE_KB.toString())

    /** Разбор `opencode auth list --standalone --format json`: только сохранённые входы (type=credential), пары провайдер — подпись. */
    fun parseAuthList(raw: String): List<Pair<String, String>> {
        val t = raw.trim()
        val s = t.indexOf('[').let { if (it >= 0) t.substring(it) else t }
        val arr = runCatching { kotlinx.serialization.json.Json.parseToJsonElement(s) as? JsonArray }.getOrNull() ?: return emptyList()
        val out = mutableListOf<Pair<String, String>>()
        for (el in arr) {
            val o = el as? JsonObject ?: continue
            val id = str(o, "id").ifBlank { str(o, "name") }
            if (id.isBlank()) continue
            val conns = o["connections"] as? JsonArray ?: continue
            for (c in conns) {
                val co = c as? JsonObject ?: continue
                if (str(co, "type") != "credential") continue
                out += id to str(co, "label").ifBlank { str(co, "id") }.ifBlank { "вход" }
            }
        }
        return out
    }

    /** JSON для `opencode auth import`: один ключ провайдера (OpenCode 2 хранит входы в своей базе). */
    fun keyImportJson(provider: String, key: String, id: String): String = JsonArray(listOf(JsonObject(linkedMapOf(
        "id" to JsonPrimitive(id),
        "integrationID" to JsonPrimitive(provider),
        "label" to JsonPrimitive("PocketCode"),
        "active" to JsonPrimitive(true),
        "value" to JsonObject(mapOf("type" to JsonPrimitive("key"), "key" to JsonPrimitive(key))),
    )))).toString()

    /** Порядок перебора моделей в режиме «работать до конца»: выбранная, запасная, остальные из списка. */
    fun modelOrder(current: String, fallback: String, all: List<String>): List<String> {
        val out = LinkedHashSet<String>()
        out += current.trim()
        if (fallback.isNotBlank()) out += fallback.trim()
        all.forEach { if (it.isNotBlank()) out += it.trim() }
        if (out.isEmpty()) out += ""
        return out.toList()
    }

    /** Короткая подпись модели для сообщений. */
    fun modelLabel(model: String): String = model.trim().ifEmpty { "по умолчанию" }

    /** Пора остановить режим «До конца» и спросить пользователя: слишком много автопродолжений без изменений или всего. */
    fun tryLoopStop(noChange: Int, total: Int, maxNoChange: Int, maxTotal: Int): Boolean =
        (maxNoChange > 0 && noChange >= maxNoChange) || (maxTotal > 0 && total >= maxTotal)

    /** Текст по умолчанию, который приложение отправляет модели после её ответа в режиме «До конца». */
    const val KEEP_GOING_DEFAULT = "Продолжай работу над задачей. Не останавливайся, даже если кажется, что всё готово: проверь результат, найди недоделанное и заверши задачу полностью."

    /** Текст продолжения: свой из настроек или стандартный, если пусто. */
    fun keepGoingPrompt(custom: String): String = custom.trim().ifEmpty { KEEP_GOING_DEFAULT }

    /**
     * Ответ модели без разметки, регистра и лишних пробелов — так сравнение находит одинаковые ответы,
     * даже если модель поменяла звёздочки, пробелы или регистр.
     */
    fun normalizeAnswer(text: String): String = text
        .replace(Regex("```[\\s\\S]*?```"), " ")
        .replace(Regex("[#*_`>\\-]+"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .lowercase()

    /** true, если новый ответ модели повторяет предыдущий (приводит к зацикливанию). */
    fun repeatedAnswer(prevNorm: String, nextText: String): Boolean {
        val n = normalizeAnswer(nextText)
        return n.isNotEmpty() && n == prevNorm
    }

    /** Текст остановки «До конца»: свой из настроек ({n} — число повторов) или стандартный. */
    fun loopStopMessage(custom: String, count: Int, repeated: Boolean): String {
        val def = if (repeated) "🛑 Режим «До конца» остановлен: модель повторила один и тот же ответ $count раз(а) подряд — похоже на зацикливание. Напиши, что делать дальше, или измени настройки в «Настройки OpenCode»."
        else "🛑 Режим «До конца» остановлен и спрашивает тебя: модель уже $count раз(а) подряд продолжила работу, но файлы в проекте не изменились — похоже на зацикливание. Продолжить? Напиши «продолжай», уточни задачу или измени настройки в «Настройки OpenCode»."
        return custom.trim().ifEmpty { def }.replace("{n}", count.toString())
    }

    /** Предупреждение: вход есть, но модель бесплатная (или не выбрана) — её лимит от входа не меняется. */
    fun freeModelWarning(providers: List<String>, model: String): String? {
        if (providers.none { it == "opencode" || it == "opencode-go" }) return null
        val m = model.lowercase()
        val free = m.isEmpty() || (m.startsWith("opencode/") && (m.contains("free") || m.contains("big-pickle")))
        if (!free) return null
        return "⚠ Вход в OpenCode есть, но " + (if (m.isEmpty()) "модель не выбрана (может взяться бесплатная)" else "выбрана бесплатная модель «$model»") +
            ". У бесплатных моделей свой лимит, вход его не увеличивает. Для подписки Go выбери модель opencode-go/…, для баланса Zen — платную opencode/…."
    }
}
