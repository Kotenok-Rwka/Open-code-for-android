package com.pocketcode.ui

import java.io.File
import java.io.RandomAccessFile

/**
 * Ход сборки, которую агент запустил в Linux фоновой задачей agy. agy пишет вывод каждой
 * фоновой команды в `~/.gemini/antigravity-cli/brain/<беседа>/.system_generated/tasks/task-N.log`.
 * PocketCode читает хвост этого лога и показывает, сколько задач Gradle уже прошло,
 * примерный процент и остаток времени — без процентов агент видит только «работает».
 */
data class BuildProgress(
    val tasks: Int,
    val lastTask: String,
    val percent: Int,
    val done: Boolean,
    val failed: Boolean,
    val error: String,
    val etaSec: Long?,
)

object AntigravityBuild {
    /** Сколько байт лога читаем с конца: задач и ошибок хватает, память не растёт. */
    const val MAX_BYTES = 96_000

    private val TASK_RE = Regex("""^>\s*Task\s+(\S+)""")
    private val ERROR_RE = Regex("""(?:^e:\s|error:|FAILURE:|What went wrong)""")
    private val ID_RE = Regex("""[A-Za-z0-9][A-Za-z0-9_-]{0,80}""")
    /** Задачи, которые действительно собирают APK/AAB (а не тесты и проверки). */
    private val APK_TASK_RE = Regex("""^>\s*Task\s+\S*(?i:assemble|bundle|package|sign|apk)\S*""")
    /** Задачи тестов и проверок: их вывод — не сборка APK. */
    private val TEST_TASK_RE = Regex("""^>\s*Task\s+\S*(?i:test|lint|connected|jacoco)\S*""")
    private val CMD_APK_RE = Regex("""(?i)(assemble|bundle|package|sign|apk)\w*""")
    private val CMD_TEST_RE = Regex("""(?i)(test|check|lint|connected|jacoco)\w*""")

    /** Есть ли в логе признаки сборки Gradle (а не, например, запуска тестов или сервера). */
    fun looksLikeBuild(text: String): Boolean {
        if (text.isEmpty()) return false
        return text.contains("> Task :") || text.contains("BUILD SUCCESSFUL") || text.contains("BUILD FAILED") ||
            text.contains("Starting a Gradle Daemon") || text.contains("Welcome to Gradle") ||
            text.contains("Gradle Daemon")
    }

    /**
     * Разбирает лог Gradle: число задач, последнюю задачу, оценку процента, ETA и ошибку.
     * Возвращает null, если это не сборка APK: лог тестов, проверок или обычной команды Gradle
     * без задачи сборки APK не считается. apkCommand — в командной строке сейчас идёт сборка
     * (assemble/bundle/package), нужен для ранних стадий, пока задача assemble ещё не выведена.
     * testCommand — сейчас идёт запуск тестов: такой лог сборкой APK не считаем.
     */
    fun parse(text: String, elapsedSec: Long = 0, apkCommand: Boolean = false, testCommand: Boolean = false): BuildProgress? {
        if (testCommand) return null
        if (!looksLikeBuild(text)) return null
        var tasks = 0
        var last = ""
        val seen = HashSet<String>()
        var done = false
        var failed = false
        var error = ""
        var sawApk = false
        var sawTest = false
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val m = TASK_RE.find(line)
            if (m != null) {
                if (APK_TASK_RE.containsMatchIn(line)) sawApk = true
                if (TEST_TASK_RE.containsMatchIn(line)) sawTest = true
                val name = m.groupValues[1].trimEnd('.', ',')
                if (seen.add(name)) tasks++
                last = name
                continue
            }
            if (line.contains("BUILD SUCCESSFUL")) { done = true; continue }
            if (line.contains("BUILD FAILED")) { failed = true; continue }
            if (error.isEmpty() && ERROR_RE.containsMatchIn(line)) error = line.take(160)
        }
        if (sawTest) return null
        if (!sawApk && !apkCommand) return null
        if (failed) done = false
        val pct = if (done) 100 else estimatePercent(last, tasks)
        val eta = if (!done && !failed && elapsedSec >= 30 && pct in 5..95) elapsedSec * (100 - pct) / pct else null
        return BuildProgress(tasks, last, pct, done, failed, error, eta)
    }

    /** Оценка готовности 0..99: по стадии Gradle из имени последней задачи и по числу задач. */
    fun estimatePercent(lastTask: String, tasks: Int): Int {
        if (tasks <= 0 && lastTask.isBlank()) return 0
        val stage = stagePercent(lastTask)
        val creep = if (tasks > 0) (4 + tasks / 15).coerceAtMost(92) else 0
        return maxOf(stage, creep).coerceIn(0, 99)
    }

    /** Стадия сборки по имени последней задачи Gradle: чистка → ресурсы → компиляция → DEX → пакет. */
    private fun stagePercent(task: String): Int {
        val t = task.lowercase()
        return when {
            t.contains("clean") -> 2
            t.contains("prebuild") -> 4
            t.contains("generate") && (t.contains("resource") || t.contains("asset") ||
                t.contains("manifest") || t.contains("buildconfig") || t.contains("resval")) -> 10
            t.contains("merge") && (t.contains("resource") || t.contains("asset") ||
                t.contains("manifest") || t.contains("native") || t.contains("jni")) -> 16
            t.contains("compile") || t.contains("kotlin") || t.contains("javac") ||
                t.contains("kapt") || t.contains("ksp") -> 38
            t.contains("dex") || t.contains("desugar") || t.contains("transform") -> 62
            t.contains("package") || t.contains("sign") || t.contains("zip") -> 82
            t.contains("assemble") || t.contains("bundle") -> 94
            else -> 0
        }
    }

    /** Короткая строка прогресса сборки для экрана агента. */
    fun line(p: BuildProgress, elapsedSec: Long): String {
        val el = AntigravityCli.elapsed(elapsedSec)
        val head = when {
            p.done -> "🔨 сборка APK: готово"
            p.failed -> "🔨 сборка APK: ошибка"
            else -> "🔨 сборка APK: ≈${p.percent}%"
        }
        val parts = ArrayList<String>()
        parts += head
        if (p.tasks > 0) parts += "задач ${p.tasks}"
        if (!p.done && !p.failed) {
            parts += "идёт $el"
            p.etaSec?.let { parts += "осталось ≈" + AntigravityCli.elapsed(it) }
        } else {
            parts += el
        }
        var s = parts.joinToString(" · ")
        if (!p.done && !p.failed && p.lastTask.isNotBlank()) s += "\n   " + p.lastTask.take(90)
        if (p.failed && p.error.isNotBlank()) s += "\n   " + p.error.take(140)
        return s
    }

    /** Папка беседы agy (brain/<id>): по id из потока, иначе самая свежая. */
    fun brainDir(linuxHome: File, conversationId: String? = null): File {
        val brain = File(linuxHome, ".gemini/antigravity-cli/brain")
        val id = conversationId?.trim().orEmpty()
        if (id.isNotEmpty() && ID_RE.matches(id)) return File(brain, id)
        val newest = brain.listFiles { f -> f.isDirectory }?.maxByOrNull { it.lastModified() }
        return newest ?: File(brain, "none")
    }

    /** Папка фоновых задач беседы agy. */
    fun tasksDir(linuxHome: File, conversationId: String? = null): File =
        File(brainDir(linuxHome, conversationId), ".system_generated/tasks")

    /** Самый свежий лог фоновой задачи, изменённый не раньше notBeforeMs; null — логов нет. */
    fun newestTaskLog(linuxHome: File, conversationId: String?, notBeforeMs: Long): File? {
        val logs = tasksDir(linuxHome, conversationId)
            .listFiles { f -> f.isFile && f.name.startsWith("task-") && f.name.endsWith(".log") } ?: return null
        return logs.filter { it.lastModified() >= notBeforeMs }.maxByOrNull { it.lastModified() }
    }

    /** Хвост файла (последние maxBytes) как строка UTF-8; пустая строка при ошибке. */
    fun tail(file: File, maxBytes: Int = MAX_BYTES): String = runCatching {
        val len = file.length()
        if (len <= 0) return ""
        val from = (len - maxBytes).coerceAtLeast(0)
        val bytes = RandomAccessFile(file, "r").use { raf ->
            raf.seek(from)
            val buf = ByteArray((len - from).coerceAtMost(maxBytes.toLong()).toInt())
            raf.readFully(buf)
            buf
        }
        val text = String(bytes, Charsets.UTF_8)
        // Начало могло попасть в середину строки или символа — отбрасываем первый обрывок.
        if (from > 0) text.substringAfter('\n', text) else text
    }.getOrDefault("")

    /** Прогресс сборки APK из свежего лога фоновой задачи agy; null — нет лога или это не сборка. */
    fun readProgress(
        linuxHome: File,
        conversationId: String?,
        notBeforeMs: Long,
        elapsedSec: Long,
        apkCommand: Boolean = false,
        testCommand: Boolean = false,
    ): BuildProgress? {
        val f = newestTaskLog(linuxHome, conversationId, notBeforeMs) ?: return null
        return parse(tail(f), elapsedSec, apkCommand, testCommand)
    }

    /**
     * Идёт ли сборка APK прямо сейчас: лог задачи обновлялся недавно, а завершения
     * (BUILD SUCCESSFUL/FAILED) в нём ещё нет. Тогда молчание agy — это ожидание сборки.
     */
    fun buildFresh(
        linuxHome: File,
        conversationId: String?,
        notBeforeMs: Long,
        nowMs: Long,
        apkCommand: Boolean = false,
        testCommand: Boolean = false,
    ): Boolean {
        val f = newestTaskLog(linuxHome, conversationId, notBeforeMs) ?: return false
        if (nowMs - f.lastModified() > 180_000) return false
        val p = parse(tail(f), 0, apkCommand, testCommand) ?: return false
        return !p.done && !p.failed
    }

    /**
     * Что за команда Gradle выполняется сейчас, по командной строке процессов под нашим uid:
     * "apk" — сборка APK (assemble/bundle/package), "test" — тесты и проверки, "" — неизвестно.
     * Нужно, чтобы не показывать «сборка APK» на запуске тестов и не держать порог молчания
     * из-за чужого или старого процесса Gradle.
     */
    fun commandHint(): String = runCatching {
        var apk = false
        var test = false
        val proc = File("/proc")
        proc.list()?.forEach { name ->
            if (name.isEmpty() || !name.all(Char::isDigit)) return@forEach
            val cmd = runCatching {
                File(proc, "$name/cmdline").readBytes().toString(Charsets.UTF_8).replace('\u0000', ' ')
            }.getOrNull() ?: return@forEach
            val low = cmd.lowercase()
            if (!low.contains("gradle") && !low.contains("aapt2") && !low.contains("desugar") && !low.contains("d8 ")) return@forEach
            if (CMD_APK_RE.containsMatchIn(low)) apk = true
            if (CMD_TEST_RE.containsMatchIn(low)) test = true
        }
        when {
            apk -> "apk"
            test -> "test"
            else -> ""
        }
    }.getOrDefault("")
}
