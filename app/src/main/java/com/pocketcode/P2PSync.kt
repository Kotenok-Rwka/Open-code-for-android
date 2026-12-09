package com.pocketcode

import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.util.concurrent.TimeUnit

/** Обмен снимками между двумя телефонами в одной Wi-Fi сети без ПК. */
object P2PSync {
    const val PORT = 8877
    @Volatile private var server: ServerSocket? = null
    @Volatile var lastPacket: String = ""
        private set

    /** Код сопряжения: приёмник без него пакеты не принимает. Показывается на экране. */
    @Volatile private var secret: String = ""
    val pairCode: String get() = secret

    // 8 символов без похожих (0/o, 1/l/i) — перебор по сети становится нереальным.
    private const val CODE_ALPHABET = "23456789abcdefghjkmnpqrstuvwxyz"
    private fun newSecret(): String = buildString {
        repeat(8) { append(CODE_ALPHABET[kotlin.random.Random.nextInt(CODE_ALPHABET.length)]) }
    }

    // Неудачные попытки по IP: не больше 20 в минуту, иначе код можно перебрать.
    private val badAttempts = java.util.concurrent.ConcurrentHashMap<String, LongArray>()

    /** Кто читает принятые пакеты (чат). Вызывается из сетевого потока. */
    @Volatile var onPacket: ((String) -> Unit)? = null

    fun localIp(): String = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && !it.isLoopbackAddress && it.isSiteLocalAddress }
            ?.hostAddress.orEmpty()
    }.getOrDefault("")

    fun isRunning(): Boolean = server?.isClosed == false

    fun start(): Boolean {
        if (isRunning()) return true
        secret = newSecret()
        val ok = runCatching {
            server = ServerSocket(PORT, 4, InetAddress.getByName("0.0.0.0")).apply { soTimeout = 500 }
        }.isSuccess
        if (!ok) return false
        Thread {
            while (!Thread.currentThread().isInterrupted) {
                val s = try { server?.accept() } catch (_: java.net.SocketTimeoutException) { continue } catch (_: Exception) { break } ?: break
                s.use { sock ->
                    runCatching {
                        sock.soTimeout = 5000
                        val input = java.io.BufferedInputStream(sock.getInputStream())
                        fun line(): String {
                            val sb = StringBuilder()
                            while (true) {
                                val c = input.read()
                                if (c < 0 || c == '\n'.code) break
                                if (c != '\r'.code) sb.append(c.toChar())
                            }
                            return sb.toString()
                        }
                        line() // строка запроса
                        var len = 0
                        var token = ""
                        while (true) {
                            val h = line()
                            if (h.isEmpty()) break
                            if (h.startsWith("Content-Length:", ignoreCase = true)) len = h.substringAfter(':').trim().toIntOrNull() ?: 0
                            if (h.startsWith("X-PocketCode-Token:", ignoreCase = true)) token = h.substringAfter(':').trim().lowercase()
                        }
                        // Без кода в той же Wi-Fi сети любой мог бы подсунуть агенту свою задачу.
                        val want = secret
                        val authorized = want.isEmpty() ||
                            java.security.MessageDigest.isEqual(token.toByteArray(), want.toByteArray())
                        val ip = runCatching { sock.inetAddress?.hostAddress.orEmpty() }.getOrDefault("")
                        if (!authorized) {
                            val now = System.currentTimeMillis()
                            val tooMany = synchronized(badAttempts) {
                                val rec = badAttempts[ip]
                                if (rec == null || now - rec[1] > 60_000) {
                                    badAttempts[ip] = longArrayOf(1, now); false
                                } else {
                                    rec[0] += 1; rec[0] > 20
                                }
                            }
                            val body = (if (tooMany) "{\"ok\":false,\"error\":\"too many attempts\"}"
                                        else "{\"ok\":false,\"error\":\"bad token\"}").toByteArray()
                            val reason = if (tooMany) "429 Too Many Requests" else "401 Unauthorized"
                            sock.getOutputStream().write(
                                "HTTP/1.1 $reason\r\nContent-Type: application/json\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray() + body,
                            )
                            return@runCatching
                        }
                        synchronized(badAttempts) { badAttempts.remove(ip) }
                        len = len.coerceIn(0, 2_000_000)
                        val buf = ByteArray(len)
                        var got = 0
                        while (got < len) {
                            val n = input.read(buf, got, len - got)
                            if (n < 0) break
                            got += n
                        }
                        if (got > 0) {
                            val packet = String(buf, 0, got, Charsets.UTF_8)
                            lastPacket = packet
                            onPacket?.invoke(packet)
                        }
                        val body = "{\"ok\":true}".toByteArray()
                        sock.getOutputStream().write(
                            "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray() + body,
                        )
                    }
                }
            }
        }.apply { isDaemon = true; name = "pocketcode-p2p" }.start()
        return true
    }

    fun stop() {
        runCatching { server?.close() }
        server = null
        secret = ""
    }

    suspend fun send(host: String, payload: String, code: String = ""): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(host.matches(Regex("""[0-9.]+"""))) { "Некорректный IP" }
            val client = Net.client.newBuilder().callTimeout(20, TimeUnit.SECONDS).build()
            val req = Request.Builder().url("http://$host:$PORT/sync")
                // Код на экране в нижнем регистре: ввод «ABC…» не должен ломать сопряжение.
                .apply { if (code.isNotBlank()) header("X-PocketCode-Token", code.trim().lowercase()) }
                .post(payload.toByteArray().toRequestBody("application/json".toMediaType())).build()
            client.newCall(req).execute().use { if (it.isSuccessful) "Отправлено" else error("HTTP ${it.code}") }
        }
    }
}
