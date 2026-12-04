package com.pocketcode.ui

/**
 * Сторож запуска OpenCode. Если процесс не вывел ни одной строки (ни ответа, ни ошибки), раньше в чате вечно
 * тикало «запускается · N с» и казалось, что агент работает. Теперь через [HINT_SEC] показывается подсказка,
 * а через [KILL_SEC] процесс останавливается и пользователь видит ошибку с причинами и что делать.
 * Работает только пока не пришло ни одной строки: долгое «думает» после первого вывода это не трогает.
 */
object OcStartWatch {
    const val HINT_SEC = 120L
    const val KILL_SEC = 300L

    fun liveTail(gotOutput: Boolean, idleSec: Long, detail: String): String = when {
        detail.isNotBlank() -> " · " + detail.take(70)
        !gotOutput && idleSec >= HINT_SEC -> " · нет ответа, возможно завис (стоп через ${(KILL_SEC - idleSec).coerceAtLeast(0)} с)"
        else -> ""
    }

    /** Скрипт для Linux: печатает строки «DIAG ключ=значение» и последние строки лога OpenCode. */
    val DIAG_SCRIPT: String = """
H=§{XDG_DATA_HOME:-/root/.local/share}/opencode
C=§(curl -s -o /dev/null -m 10 -w '%{http_code}' https://opencode.ai/ 2>/dev/null); echo "DIAG net=§{C:-000}"
echo "DIAG mem=§(awk '/MemAvailable/ {print int(§2/1024)}' /proc/meminfo 2>/dev/null)"
echo "DIAG disk=§(df -Pk /root 2>/dev/null | awk 'NR==2{print int(§4/1024)}')"
V=§(timeout 20 opencode --version 2>&1 | head -n 1); echo "DIAG ver=§{V:-пусто}"
echo "DIAG db=§(ls -l §H/opencode.db 2>/dev/null | awk '{print §5}')"
echo "DIAG wal=§(ls §H/opencode.db-wal 2>/dev/null | wc -l)"
L=§(ls -t §H/log/*.log 2>/dev/null | head -n 1)
[ -n "§L" ] && tail -n 4 "§L" | cut -c1-240 | sed 's/^/LOG /'
true
""".trimIndent().replace('§', '$')

    /** Разбор вывода [DIAG_SCRIPT] в список находок: самое вероятное первым. Пустой список — явных причин не видно. */
    fun findings(out: String): List<String> {
        val kv = out.lines().filter { it.startsWith("DIAG ") }.associate {
            val t = it.removePrefix("DIAG ").split("=", limit = 2)
            t[0] to t.getOrElse(1) { "" }.trim()
        }
        val res = mutableListOf<String>()
        val net = kv["net"].orEmpty()
        if (net.isNotEmpty() && (net == "000" || net.startsWith("5") && net != "500")) res += "Нет связи с opencode.ai (ответ «$net»): сервер моделей не достаётся. Включи VPN (добавь PocketCode в список приложений VPN) или смени сеть."
        val mem = kv["mem"]?.toLongOrNull()
        if (mem != null && mem in 1..399) res += "Свободной памяти всего $mem МБ: OpenCode не успевает стартовать. Закрой другие приложения."
        val disk = kv["disk"]?.toLongOrNull()
        if (disk != null && disk < 200) res += "В Linux почти нет места (свободно $disk МБ): базе OpenCode некуда писать. Освободи память телефона."
        val ver = kv["ver"].orEmpty()
        if (ver == "пусто" || ver.contains("not found", true) || ver.contains("Illegal", true) || ver.contains("Segmentation", true)) res += "Сам `opencode --version` не отвечает («$ver»): установка повреждена. ☰ → Терминал → «Установить OpenCode»."
        if ((kv["wal"]?.toIntOrNull() ?: 0) > 0 && (kv["db"]?.toLongOrNull() ?: 0L) == 0L) res += "База OpenCode пустая, но есть журнал записи: она повреждена после аварийной остановки. Помогает переустановка OpenCode."
        val log = out.lines().filter { it.startsWith("LOG ") }.map { it.removePrefix("LOG ") }
        if (log.isNotEmpty() && res.isEmpty()) res += "Последние строки лога OpenCode:\n" + log.joinToString("\n")
        return res
    }

    fun stalledMessage(found: List<String> = emptyList()): String =
        "OpenCode целых ${KILL_SEC / 60} минут не выдал ни строки, поэтому я его остановил: он завис при запуске, это не работа.\n\n" +
            if (found.isNotEmpty()) "Проверил и нашёл:\n" + found.joinToString("\n") { "• $it" }
            else "Явной причины проверка не нашла (сеть, память, место и версия в порядке). Попробуй другую модель в «Диалоги OpenCode» или перезапусти приложение."
}
