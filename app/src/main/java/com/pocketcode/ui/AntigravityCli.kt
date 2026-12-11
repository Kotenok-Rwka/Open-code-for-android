package com.pocketcode.ui

/**
 * Google Antigravity CLI (`agy`) — терминальная версия Antigravity.
 *
 * Это бета-функция: официальный клиент рассчитан на Linux с glibc, в proot на телефоне его
 * никто не проверял. Поэтому перед включением режима показываем предупреждение, а установка
 * идёт отдельной кнопкой в Терминале, чтобы ошибки было видно.
 *
 * Важное про доступ:
 * - Antigravity работает не во всех странах. В России и других неподдерживаемых странах
 *   нужен хороший VPN с выходом в поддерживаемой стране. Обычный «хороший для нейросетей» DNS
 *   сам по себе не помогает: Google смотрит на страну Google-аккаунта и адрес входа.
 * - Бесплатный аккаунт тоже работает, но выбора модели там нет: Antigravity сам берёт
 *   модель по умолчанию. Список моделей (`agy models`) шире с подпиской Google AI Pro/Ultra.
 */
object AntigravityCli {
    const val TITLE = "Antigravity CLI (бета)"

    /** Показывается перед включением режима и перед установкой. */
    val WARNING = """
        Это бета-функция, а не готовый режим. На телефоне её ещё не проверяли, поэтому она может не запуститься или вести себя непредсказуемо. Если всё пойдёт хорошо — отлично.

        Включай только с хорошим VPN, если ты в России или другой стране, где Google Antigravity не поддерживается. Без VPN вход и запросы, скорее всего, не пройдут. Обход страны аккаунта может нарушать правила Google.

        Бесплатный аккаунт Google тоже работает, но выбора модели там нет: Antigravity берёт модель по умолчанию. С подпиской Google AI Pro/Ultra список моделей шире.

        Обычный DNS, который хорошо работает для нейросетей, ограничение не обходит: Google проверяет страну аккаунта и адрес, с которого ты входишь. VPN с выходом в поддерживаемой стране работает, но надёжнее — ключ Gemini API (modelProvider: gemini в настройках CLI).

        Официальный установщик — это bash-скрипт. На Alpine bash часто нет, поэтому установщик ставит его сам. Если agy всё равно не запускается, попробуй apk add gcompat или переключи Linux на Ubuntu в «Проекты → Linux» (скачивается отдельно).
    """.trimIndent()

    /**
     * Ставит официальный CLI через установщик с antigravity.google и кладёт `agy` в /usr/local/bin,
     * чтобы команда работала в Терминале и в режиме Antigravity. В конце печатает
     * «код установки: 0» или «код установки: 1».
     */
    fun command(): String = SCRIPT.replace('§', '$')

    /** Одно событие потока `agy --output-format stream-json`. */
    data class Event(
        val conversationId: String? = null,
        val textDelta: String = "",
        val answer: String? = null,
        val error: String? = null,
    )

    /**
     * Разбирает одну строку NDJSON. Возвращает null для строк, которые событиями не являются
     * (служебный текст, сообщения об ошибках).
     */
    fun parseEvent(line: String): Event? {
        val t = line.trim()
        if (!t.startsWith("{")) return null
        val o = runCatching { org.json.JSONObject(t) }.getOrNull() ?: return null
        val topId = o.optString("conversation_id").takeIf { it.isNotBlank() }
        return when (o.optString("event")) {
            "init" -> Event(conversationId = topId)
            "step_update" -> {
                val s = o.optJSONObject("step_update")
                Event(
                    conversationId = s?.optString("conversation_id")?.takeIf { it.isNotBlank() } ?: topId,
                    textDelta = s?.optString("text_delta").orEmpty(),
                )
            }
            "result" -> {
                val r = o.optJSONObject("result") ?: return Event(conversationId = topId)
                Event(
                    conversationId = r.optString("conversation_id").takeIf { it.isNotBlank() } ?: topId,
                    answer = r.optString("response"),
                    error = r.optString("error").takeIf { it.isNotBlank() },
                )
            }
            else -> null
        }
    }

    /** Модель из `agy models`: slug для `--model` и подпись для списка. */
    data class Model(val id: String, val name: String)

    /**
     * Разбирает вывод `agy models`: одна модель на строку, slug и подпись через табуляцию
     * (например, «gemini-3.8-flash-high<TAB>Gemini 3.8 Flash (High)»).
     * Строки без табуляции (прогресс «Fetching available models…», ошибка входа) пропускаем.
     */
    fun parseModels(output: String): List<Model> {
        val out = ArrayList<Model>()
        for (line in output.lineSequence()) {
            val parts = line.trim().split('\t').map { it.trim() }
            if (parts.size < 2) continue
            val id = parts[0]
            val name = parts[1]
            if (id.isEmpty() || name.isEmpty() || id.length > 80 || name.length > 80) continue
            if (!id.all { it.isLetterOrDigit() || it in "-_./:" }) continue
            if (out.none { it.id == id }) out += Model(id, name)
        }
        return out
    }

    // Знак § вместо $, чтобы не экранировать каждую строку скрипта.
    private val SCRIPT = """
echo "=== Google Antigravity CLI (бета): установка ==="
LINK=/usr/local/bin
MINFREE=1024000
say() { echo ""; echo ">> §*"; }
fail() { echo ""; echo "ОШИБКА: §*"; echo "код установки: 1"; exit 1; }
free_kb() { df -Pk "§1" 2>/dev/null | awk 'NR==2{print §4}'; }
ARCH=§(uname -m)
case "§ARCH" in
  aarch64|arm64) ;;
  x86_64|amd64) ;;
  *) fail "процессор §ARCH не поддерживается: нужен arm64 или x64." ;;
esac
F=§(free_kb /usr/local)
[ -n "§F" ] || F=§(free_kb /tmp)
if [ -n "§F" ] && [ "§F" -lt "§MINFREE" ] 2>/dev/null; then
  fail "мало места: свободно §((F / 1024)) МБ, а для установки нужно около 800 МБ (сам agy весит 323 МБ). Освободи место и нажми кнопку ещё раз."
fi
say "1/4 сеть, bash и пакеты"
if ! command -v curl >/dev/null 2>&1; then
  if command -v apt-get >/dev/null 2>&1; then
    export DEBIAN_FRONTEND=noninteractive
    apt-get -o APT::Sandbox::User=root update -qq >/dev/null 2>&1
    apt-get -o APT::Sandbox::User=root install -y --no-install-recommends curl ca-certificates >/dev/null 2>&1
  elif command -v apk >/dev/null 2>&1; then
    apk add --no-cache curl ca-certificates >/dev/null 2>&1
  fi
fi
command -v curl >/dev/null 2>&1 || fail "в системе нет curl."
# Установщик antigravity.google — скрипт для bash (set -o pipefail), обычный sh его не выполнит
if ! command -v bash >/dev/null 2>&1; then
  echo "   bash не найден, ставлю его для установщика"
  if command -v apk >/dev/null 2>&1; then
    apk add --no-cache bash >/tmp/agy-apk.log 2>&1 || true
  elif command -v apt-get >/dev/null 2>&1; then
    export DEBIAN_FRONTEND=noninteractive
    apt-get -o APT::Sandbox::User=root install -y --no-install-recommends bash >/dev/null 2>&1 || true
  fi
fi
command -v bash >/dev/null 2>&1 || fail "нет bash, а установщик Antigravity требует bash. Поставь: apk add bash (Alpine) или apt-get install -y bash (Ubuntu)."
# CLI есть и под glibc, и под musl; в Alpine (musl) ставим слой совместимости на всякий случай
if [ -f /etc/alpine-release ] && command -v apk >/dev/null 2>&1; then
  apk add --no-cache gcompat libstdc++ >/tmp/agy-apk.log 2>&1 || true
fi
say "2/4 скачиваю установщик с antigravity.google"
export PATH="§HOME/.local/bin:§PATH"
curl -fsSL --connect-timeout 20 --max-time 600 https://antigravity.google/cli/install.sh | bash -s --
RC=§?
if [ "§RC" != 0 ]; then
  echo "   установщик вернул код §RC"
  echo "   В России и других неподдерживаемых странах без хорошего VPN установка часто не проходит."
  echo "   Включи VPN и нажми кнопку ещё раз."
  fail "установка Antigravity CLI не удалась."
fi
say "3/4 кладу agy в §LINK"
mkdir -p "§LINK" 2>/dev/null || true
B="§HOME/.local/bin/agy"
[ -f "§B" ] || B=§(command -v agy)
if [ -z "§B" ] || [ ! -f "§B" ]; then
  fail "после установки не нашёл файл agy. Проверь вывод установщика выше."
fi
if ! ( : > "§LINK/.agy-write" ) 2>/dev/null; then fail "нет прав писать в §LINK."; fi
rm -f "§LINK/.agy-write"
if ! ln -sf "§B" "§LINK/agy" 2>/dev/null; then
  cp -f "§B" "§LINK/agy" 2>/dev/null || fail "не смог положить agy в §LINK."
fi
chmod 755 "§LINK/agy" 2>/dev/null || true
say "4/4 проверяю запуск"
if command -v timeout >/dev/null 2>&1; then
  V=§(timeout 90 "§LINK/agy" --version 2>&1 | head -n 1)
else
  V=§("§LINK/agy" --version 2>&1 | head -n 1)
fi
case "§V" in
  *[0-9]*) echo "   запускается: §V" ;;
  *) fail "agy не запускается: §V. В Alpine попробуй: apk add gcompat libstdc++. Если не помогло — эта сборка на телефоне не работает, это бета." ;;
esac
echo ""
echo "Antigravity CLI установлен: §LINK/agy"
echo "Дальше: «Antigravity: войти» (agy login --no-browser) и включи режим Antigravity в чате."
echo "код установки: 0"
""".trimIndent()
}
