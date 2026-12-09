package com.pocketcode

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Скачивание большого файла с докачкой. Раньше APK-обновление и голоса качались одним запросом: на мобильной сети
 * соединение «замирало» (байты шли по капле или не шли совсем), и загрузка висела бесконечно без ошибки.
 * Теперь у каждой попытки есть порог скорости и таймаут чтения; оборвавшаяся попытка продолжается с места обрыва
 * (заголовок Range), а после всех попыток показывается понятная ошибка.
 */
object ResumableDownload {
    const val MAX_ATTEMPTS = 6

    /** Если за это окно пришло меньше [STALL_MIN_BYTES], соединение считается зависшим и рвётся. */
    const val STALL_WINDOW_MS = 45_000L
    const val STALL_MIN_BYTES = 16L * 1024

    enum class Start { APPEND, RESTART, DONE, RETRY, FAIL }

    /** Заголовок Range для продолжения, если часть файла уже есть. */
    fun rangeHeader(have: Long): String? = if (have > 0) "bytes=$have-" else null

    /** Что делать по коду ответа: дописать файл, начать заново, файл уже целый, повторить позже или сдаться. */
    fun decide(code: Int, have: Long, expected: Long): Start = when {
        code == 206 && have > 0 -> Start.APPEND
        code == 416 && have > 0 && expected > 0 && have == expected -> Start.DONE
        code == 416 -> Start.RESTART
        code in 200..299 -> Start.RESTART
        code == 408 || code == 429 || code >= 500 -> Start.RETRY
        else -> Start.FAIL
    }

    fun isStalled(bytesInWindow: Long, windowMs: Long): Boolean = windowMs >= STALL_WINDOW_MS && bytesInWindow < STALL_MIN_BYTES

    /** Пауза перед следующей попыткой: 2, 4, 8… секунд, но не больше 20. */
    fun backoffMs(attempt: Int): Long = (2000L shl (attempt - 1).coerceIn(0, 4)).coerceAtMost(20_000L)

    /** Общий размер из ответа 206 («bytes 100-199/1000» → 1000) или -1. */
    fun totalFromContentRange(header: String?): Long = header?.substringAfterLast('/', "")?.trim()?.toLongOrNull() ?: -1L

    /** Начало диапазона из ответа 206 («bytes 100-199/1000» → 100) или -1. */
    fun startFromContentRange(header: String?): Long =
        header?.trim()?.removePrefix("bytes")?.trim()?.substringBefore('-')?.trim()?.toLongOrNull() ?: -1L

    class HttpFail(val code: Int) : IOException("код $code")

    /**
     * Качает [target]. [request] строит запрос для попытки (заголовки авторизации и т.п.), Range добавляется здесь.
     * Уже лежащий [target] (недокачанный в прошлый раз) продолжается. [expected] — ожидаемый размер, 0 если неизвестен.
     * Ошибки — исключением с понятным текстом. Должна вызываться в Dispatchers.IO.
     */
    suspend fun fetch(
        baseClient: OkHttpClient,
        request: () -> Request.Builder,
        target: File,
        expected: Long,
        onProgress: (Long, Long) -> Unit,
        onRetry: (attempt: Int, reason: String) -> Unit = { _, _ -> },
    ) {
        val client = baseClient.newBuilder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
        var lastReason = ""
        var total = expected
        for (attempt in 1..MAX_ATTEMPTS) {
            currentCoroutineContext().ensureActive()
            if (expected > 0 && target.length() > expected) target.delete()
            val have = if (target.exists()) target.length() else 0L
            if (expected > 0 && have == expected) return
            try {
                val b = request()
                rangeHeader(have)?.let { b.header("Range", it) }
                client.newCall(b.build()).execute().use { resp ->
                    when (decide(resp.code, have, expected)) {
                        Start.DONE -> return
                        Start.FAIL -> error("Не удалось скачать (код ${resp.code})")
                        Start.RETRY -> throw HttpFail(resp.code)
                        Start.APPEND, Start.RESTART -> Unit
                    }
                    if (resp.code == 416) {
                        target.delete()
                        throw IOException("сервер не принял докачку, начинаю заново")
                    }
                    val append = resp.code == 206 && have > 0
                    if (append) {
                        val start = startFromContentRange(resp.header("Content-Range"))
                        // Сервер обязан продолжить ровно с нашего места; иначе файл соберётся из чужих кусков.
                        if (start >= 0 && start != have) {
                            target.delete()
                            throw IOException("сервер отдал не тот диапазон, начинаю заново")
                        }
                    }
                    val body = resp.body ?: throw IOException("пустой ответ")
                    var done = if (append) have else 0L
                    val len = body.contentLength()
                    total = when {
                        append -> totalFromContentRange(resp.header("Content-Range")).takeIf { it > 0 } ?: (if (len > 0) have + len else expected)
                        len > 0 -> len
                        else -> expected
                    }
                    var shown = 0L
                    var windowStart = System.currentTimeMillis()
                    var windowBytes = 0L
                    body.byteStream().use { input ->
                        FileOutputStream(target, append).use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                done += n
                                windowBytes += n
                                val now = System.currentTimeMillis()
                                if (isStalled(windowBytes, now - windowStart)) throw IOException("скорость упала почти до нуля")
                                if (now - windowStart >= STALL_WINDOW_MS) {
                                    windowStart = now
                                    windowBytes = 0
                                }
                                if (done - shown > 1024 * 1024) {
                                    shown = done
                                    onProgress(done, total)
                                }
                            }
                        }
                    }
                    if (total > 0 && done < total) throw IOException("соединение закрылось раньше времени")
                    onProgress(done, total)
                }
                return
            } catch (e: IllegalStateException) {
                throw e
            } catch (e: IOException) {
                lastReason = when (e) {
                    is HttpFail -> "сервер ответил ${e.message}"
                    is java.net.SocketTimeoutException -> "нет ответа от сервера"
                    is java.net.UnknownHostException -> "нет интернета или сайт недоступен"
                    else -> e.message ?: e.javaClass.simpleName
                }
                if (attempt < MAX_ATTEMPTS) {
                    onRetry(attempt + 1, lastReason)
                    delay(backoffMs(attempt))
                }
            }
        }
        val got = if (target.exists()) target.length() else 0L
        error(
            "Загрузка обрывалась $MAX_ATTEMPTS раз ($lastReason). Скачано ${formatSize(got)}" +
                (if (total > 0) " из ${formatSize(total)}" else "") +
                ". Проверь интернет (при блокировках включи VPN) и нажми ещё раз — загрузка продолжится с этого места.",
        )
    }

    /** Чистит папку загрузок, оставляя только недокачанный [keep], чтобы его можно было продолжить. */
    fun prepareDir(dir: File, keep: File) {
        dir.mkdirs()
        dir.listFiles()?.forEach { if (it.name != keep.name) it.deleteRecursively() }
    }
}
