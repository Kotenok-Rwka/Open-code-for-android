package com.pocketcode.ui

import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile

/**
 * Патч AI Unlocker (https://github.com/confeden/Antigravity) для Antigravity CLI (`agy`).
 *
 * AI Unlocker снимает клиентскую проверку доступности аккаунта: в бинарнике `agy` строка
 * `ineligible` (и `ineligible_tiers`) переименовывается в `inexigible` той же длины, поэтому
 * смещения в файле не меняются и патч обратим. Так же делает `patch_binary.rs` в AI Unlocker.
 *
 * Серверную ошибку «User location is not supported» патч не снимает: нужен VPN с выходом в
 * поддерживаемой стране или свой прокси. Локальный прокси и встроенные выходы AI Unlocker —
 * часть ПК-версии (x86-64) и в открытый код не входят, на телефоне их нет.
 */
object AgUnlocker {
    const val LINK = "https://github.com/confeden/Antigravity"

    /** Что делает патч и чего он не делает. Показывается в Терминале и в окне «Регион». */
    val NOTE = """
        Патч AI Unlocker (github.com/confeden/Antigravity) — это только замена одной строки в бинарнике agy: ineligible → inexigible (длина файла не меняется, патч обратим и повторяется после обновления agy). Настроек у патча нет: он отключает только клиентскую проверку доступности аккаунта (ошибка «Eligibility check failed…»).
        Серверную ошибку «User location is not supported» / «UNSUPPORTED_LOCATION» патч не снимает: Google проверяет IP выхода (IPv4 и IPv6) и страну аккаунта при каждом запросе. Локальный прокси и встроенный выход AI Unlocker есть только в ПК-версии для x86-64, на телефоне их нет.
        Если задан «HTTP-прокси для OpenCode и терминала», agy идёт через него, а не через VPN — прокси должен быть в поддерживаемой стране. Проверить патч, прокси и IP: Терминал → «Antigravity: проверка».
    """.trimIndent()

    private val FROM = "ineligible".toByteArray(Charsets.US_ASCII)
    private val TO = "inexigible".toByteArray(Charsets.US_ASCII)

    sealed class Result {
        data class Patched(val count: Int) : Result()
        object AlreadyPatched : Result()
        object SignatureMissing : Result()
        data class Failed(val reason: String) : Result()
    }

    private fun match(buf: ByteArray, at: Int, pat: ByteArray): Boolean {
        if (at < 0 || at + pat.size > buf.size) return false
        for (k in pat.indices) if (buf[at + k] != pat[k]) return false
        return true
    }

    /**
     * Меняет в файле все `ineligible` на `inexigible`, не меняя размер файла.
     * Читает кусками по 1 МБ с запасом в 9 байт, чтобы совпадение на границе куска не потерялось.
     * Если `ineligible` уже нет, а `inexigible` есть — считает, что патч уже стоит.
     */
    fun patchFile(file: File): Result {
        if (!file.isFile) return Result.Failed("Файл не найден: ${file.path}")
        if (FROM.size != TO.size) return Result.Failed("Строки патча разной длины")
        var patched = 0
        var already = 0
        val buf = ByteArray(1 shl 20)
        var carry = 0
        var base = 0L
        return try {
            FileInputStream(file).use { inp ->
                RandomAccessFile(file, "rw").use { out ->
                    while (true) {
                        val n = inp.read(buf, carry, buf.size - carry)
                        if (n < 0) break
                        val total = carry + n
                        val limit = total - FROM.size + 1
                        var i = 0
                        while (i < limit) {
                            if (match(buf, i, FROM)) {
                                out.seek(base + i)
                                out.write(TO)
                                patched++
                                i += FROM.size
                            } else if (match(buf, i, TO)) {
                                already++
                                i += TO.size
                            } else {
                                i++
                            }
                        }
                        val keep = minOf(FROM.size - 1, total)
                        System.arraycopy(buf, total - keep, buf, 0, keep)
                        base += total - keep
                        carry = keep
                    }
                }
            }
            when {
                patched > 0 -> Result.Patched(patched)
                already > 0 -> Result.AlreadyPatched
                else -> Result.SignatureMissing
            }
        } catch (e: Throwable) {
            Result.Failed(e.message ?: e.toString())
        }
    }
}
