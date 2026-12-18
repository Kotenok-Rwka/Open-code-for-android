package com.pocketcode.ui

/**
 * Разбор лога OpenCode (`--print-logs --log-level ERROR`). OpenCode 1.x при отказе сервера (429, лимит) ждёт
 * столько, сколько велел сервер (хоть часы), и не печатает ничего: ошибка попадает только в лог. Без этого разбора
 * приложение показывало вечное «запускается / думает».
 */
object OcErrLog {
    enum class Kind { LIMIT, RATE, AUTH, OTHER }
    class Problem(val kind: Kind, val text: String)

    /** Молчание после строки с ошибкой, после которого запуск останавливается (секунды). */
    const val RATE_WAIT_SEC = 90L
    const val OTHER_WAIT_SEC = 180L
    /** Молчание посреди работы без всяких ошибок, после которого запуск считается зависшим. */
    const val STALL_SEC = 900L

    private val head = Regex("^\\s*(timestamp=\\S+|level=(DEBUG|INFO|WARN|ERROR)\\b|(DEBUG|INFO|WARN|ERROR)\\s+\\d{4}-)")
    private val small = Regex("\\bsmall=\"?true\\b|\\bagent=\"?title\\b")
    private val body = Regex("requestBodyValues.*?(?=statusCode|responseBody|$)")
    private val message = Regex("AI_\\w*Error: ([^\"\\\\\\n]{1,200})|\"message\"\\s*:\\s*\"([^\"\\\\]{1,200})|cause=\"([^\"\\\\]{1,200})")

    fun isLogLine(line: String): Boolean = head.containsMatchIn(line)

    /** Ошибка запроса к модели из строки лога; null — строка не об этом (или это фоновое придумывание названия беседы). */
    fun problem(line: String): Problem? {
        if (!isLogLine(line) || !line.contains("ERROR")) return null
        if (!line.contains("stream error") && !line.contains("AI_APICallError") && !line.contains("AI_RetryError") && !line.contains("Failed to drain Session")) return null
        if (small.containsMatchIn(line)) return null
        // В ошибку вложен весь отправленный запрос (с кодом пользователя): по нему причину искать нельзя
        val s = body.replace(line, "")
        fun has(p: String) = Regex(p, RegexOption.IGNORE_CASE).containsMatchIn(s)
        val kind = when {
            has("FreeUsageLimitError|GoUsageLimitError|free usage|usage limit|quota.?exhausted|insufficient_quota") -> Kind.LIMIT
            has("statusCode\\W{0,4}429|rate.?limit|too many requests") -> Kind.RATE
            has("statusCode\\W{0,4}40[13]|invalid.{0,10}api.?key|unauthorized|FreeTierError") -> Kind.AUTH
            else -> Kind.OTHER
        }
        val m = message.find(s)
        val text = m?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }?.substringBefore("\\n") ?: "запрос к модели не прошёл"
        return Problem(kind, text.trim())
    }

    /** Пора ли останавливать запуск: [idleSec] — сколько секунд нет вывода, [kind] — последняя ошибка после него. */
    fun shouldStop(kind: Kind?, idleSec: Long, gotOutput: Boolean): Boolean = when (kind) {
        Kind.LIMIT, Kind.AUTH -> true
        Kind.RATE -> idleSec >= RATE_WAIT_SEC
        Kind.OTHER -> idleSec >= OTHER_WAIT_SEC
        null -> gotOutput && idleSec >= STALL_SEC
    }

    /** Хвост строки прогресса: сколько идёт задача, сколько шагов и токенов уже потрачено. */
    fun progress(totalSec: Long, steps: Int, tokIn: Int, tokOut: Int): String {
        val time = if (totalSec >= 60) "${totalSec / 60} мин ${totalSec % 60} с" else "$totalSec с"
        val tok = if (steps > 0) "шагов $steps · токены: вход $tokIn, выход $tokOut" else "токены появятся после первого шага"
        return "\nвсего $time · $tok"
    }

    fun limitHelp(): String =
        "\n\n💡 Это отказ сервера моделей, а не поломка. Бесплатный лимит OpenCode считает его сервис — по аккаунту и сети (IP). " +
            "Вход в аккаунт и повторный вход этот лимит не сбрасывают: если он кончился, он останется и с входом. " +
            "Что помогает: подождать сброс, включить или выключить VPN, сменить сеть, перейти на платный тариф OpenCode Go или баланс Zen, " +
            "выбрать платную модель или подключить ключ другого провайдера («Настройки OpenCode» → «Ключ OpenCode»). " +
            "Ещё можно включить режим «До конца»: приложение само переберёт все модели и остановится, только когда ошибка будет у всех."
}
