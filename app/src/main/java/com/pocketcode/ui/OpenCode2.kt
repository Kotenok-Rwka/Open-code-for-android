package com.pocketcode.ui

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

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

    /**
     * Конфиг с правами: чтение .env разрешено, вне проекта — всё (allowAll) или только /tmp и [granted].
     * Поиск переключён на [websearch] (по умолчанию бесплатный TinyFish): встроенный платный поиск OpenCode
     * при нулевом балансе отвечает HTTP 402, а бесплатный Exa на мобильной сети отвечает HTTP 403.
     * Подключаются и правила из [instructions].
     */
    fun config(allowAll: Boolean, granted: List<String>, custom: JsonObject? = null, websearch: String = SEARCH_PROVIDER): String {
        fun rule(action: String, resource: String, effect: String) =
            "{\"action\":\"$action\",\"resource\":\"" + resource.replace("\\", "").replace("\"", "") + "\",\"effect\":\"$effect\"}"
        val rules = mutableListOf(rule("read", "*.env", "allow"), rule("read", "*.env.*", "allow"))
        rules += rule("external_directory", "*", if (allowAll) "allow" else "ask")
        if (!allowAll) (listOf("/tmp", "/tmp/*") + granted.flatMap { it.split(", ") }).distinct().forEach { rules += rule("external_directory", it, "allow") }
        val own = providers(custom)
        val search = websearch.trim().lowercase().takeIf { it in SEARCH_PROVIDERS } ?: SEARCH_PROVIDER
        return "{\"\$schema\":\"https://opencode.ai/config.json\",\"permissions\":[" + rules.joinToString(",") + "]" +
            ",\"websearch\":{\"provider\":\"$search\"}" +
            ",\"instructions\":[\"$INSTRUCTIONS_FILE\"]" +
            (if (own.isEmpty()) "" else ",\"providers\":$own") + "}"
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
До 3 вопросов, 2-4 варианта, на языке пользователя. Приложение сразу покажет карточку, а ответ придёт следующим сообщением. Спрашивай только когда без ответа можно сделать не то; «продолжить?» не спрашивай.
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
