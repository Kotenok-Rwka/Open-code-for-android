package com.pocketcode.phone.shizuku

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import rikka.shizuku.Shizuku
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Команды через Shizuku: отдельное приложение Shizuku запускается по беспроводной отладке (uid shell, 2000)
 * или от root (uid 0) и даёт выполнять `sh -c` от своего имени. Если su на телефоне нет, это заменяет root
 * для большинства команд. API 12.2.0 выбран намеренно: в нём публичный `newProcess` и он работает
 * со всеми версиями Shizuku (11, 12, 13).
 */
object ShizukuShell {
    /** Пакет приложения Shizuku. */
    const val PACKAGE = "moe.shizuku.privileged.api"
    const val REQUEST_CODE = 4512
    private const val MAX_OUTPUT = 60_000

    /** Служба Shizuku запущена и отвечает. */
    fun ping(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    /** Приложение Shizuku установлено на телефоне. */
    fun installed(context: Context): Boolean =
        runCatching { context.packageManager.getPackageInfo(PACKAGE, 0) }.isSuccess

    /** PocketCode разрешён в Shizuku. */
    fun hasPermission(): Boolean =
        ping() && runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false)

    /** uid службы Shizuku: 0 — root, 2000 — shell, иначе null. */
    fun uid(): Int? = runCatching { if (ping()) Shizuku.getUid() else null }.getOrNull()

    /** Версия Shizuku-службы (для диагностики); null — недоступна. */
    fun version(): Int? = runCatching { if (ping()) Shizuku.getVersion() else null }.getOrNull()

    /** Shizuku запущен от root: команды пойдут от uid 0. */
    fun isRoot(): Boolean = uid() == 0

    /**
     * Просит у Shizuku доступ для PocketCode. Окно подтверждения показывает само приложение Shizuku,
     * результат приходит в [Shizuku.OnRequestPermissionResultListener]. true — запрос отправлен.
     */
    fun requestPermission(): Boolean = runCatching {
        if (!ping()) return false
        if (hasPermission()) return true
        Shizuku.requestPermission(REQUEST_CODE)
        true
    }.getOrDefault(false)

    /** Открывает приложение Shizuku (или его страницу в магазине, если ссылки на запуск нет). */
    fun openShizuku(context: Context) {
        runCatching {
            val launch = context.packageManager.getLaunchIntentForPackage(PACKAGE)
            if (launch != null) {
                context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } else {
                val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$PACKAGE"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try {
                    context.startActivity(market)
                } catch (e: Exception) {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/RikkaApps/Shizuku/releases"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            }
        }
    }

    /** Строка состояния для экранов «Root и Android» и «Диагностика». */
    fun statusLine(context: Context): String = when {
        !installed(context) && !ping() -> "Shizuku не установлен"
        !ping() -> "Shizuku установлен, но служба не запущена"
        !hasPermission() -> "Shizuku работает, доступ для PocketCode не выдан"
        isRoot() -> "Shizuku работает от root (uid 0)"
        else -> "Shizuku работает от shell (uid ${uid() ?: 2000})"
    }

    /** Запуск `sh -c <command>` через Shizuku; [cwd] — рабочая папка. */
    fun newProcess(command: String, cwd: String? = null): Process =
        Shizuku.newProcess(arrayOf("sh", "-c", command), null, cwd)

    /**
     * Блокирующий запуск команды через Shizuku с таймаутом; stderr слит в stdout.
     * Вызывать с потока ввода-вывода. Возвращает вывод и строку с кодом выхода.
     */
    fun run(command: String, cwd: File? = null, timeoutSec: Long = 60): String {
        if (!ping()) return "Shizuku не запущен: открой приложение Shizuku и включи службу (по отладке или root)."
        if (!hasPermission()) return "PocketCode не разрешён в Shizuku: нажми «Разрешить Shizuku» и подтверди доступ."
        val dir = (cwd ?: File("/")).let { if (it.isDirectory) it.absolutePath else "/" }
        val process = runCatching { newProcess(command, dir) }.getOrElse {
            return "Shizuku: не удалось запустить команду: ${it.message}"
        }
        runCatching { process.outputStream.close() }
        val out = StringBuilder()
        val reader = Thread {
            runCatching {
                process.inputStream.bufferedReader().use { r ->
                    val buf = CharArray(4096)
                    while (true) {
                        val n = r.read(buf)
                        if (n < 0) break
                        if (out.length < MAX_OUTPUT) out.append(buf, 0, n)
                    }
                }
            }
        }.apply { isDaemon = true; start() }
        val exited = runCatching { process.waitFor(timeoutSec, TimeUnit.SECONDS) }.getOrDefault(false)
        if (!exited) runCatching { process.destroy() }
        runCatching { reader.join(2000) }
        val text = synchronized(out) { out.toString() }.trimEnd()
        val code = if (exited) runCatching { process.exitValue() }.getOrNull() else null
        return buildString {
            append(text)
            if (isNotEmpty()) append('\n')
            append(if (code == null) "[таймаут ${timeoutSec} с, процесс остановлен]" else "[код выхода: $code]")
        }
    }
}
