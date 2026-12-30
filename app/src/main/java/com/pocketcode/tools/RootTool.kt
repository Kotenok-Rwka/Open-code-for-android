package com.pocketcode.tools

import com.pocketcode.phone.shizuku.ShizukuShell
import kotlinx.serialization.json.JsonObject
import java.io.File

/** Команды от root (su) на этом телефоне, вне песочницы приложения. Если su нет, пробуем Shizuku. */
class RootShell {
    suspend fun run(command: String, cwd: File, timeoutSec: Long): String {
        val dir = if (cwd.isDirectory) cwd else File("/")
        var suOut: String? = null
        var suFailed = false
        if (com.pocketcode.phone.helper.RootShell.su() != null) {
            try {
                val pb = ProcessBuilder("su", "-c", command)
                    .directory(dir)
                    .redirectErrorStream(true)
                suOut = runProcess(pb, timeoutSec)
                suFailed = looksDenied(suOut)
            } catch (e: Exception) {
                suFailed = true
            }
        } else {
            suFailed = true
        }
        if (!suFailed && suOut != null) return suOut
        if (ShizukuShell.hasPermission()) {
            val out = ShizukuShell.run(command, dir, timeoutSec)
            val who = if (ShizukuShell.isRoot()) "root" else "shell"
            return if (suOut != null && suOut.isNotBlank()) out + "\n(su недоступен, выполнено через Shizuku: $who)"
            else out + "\n(выполнено через Shizuku: $who)"
        }
        return suOut ?: "su не найден, а Shizuku не разрешён. Открой «Ещё → Root и доступ к данным» → Shizuku и нажми «Разрешить Shizuku»."
    }

    /** Похоже ли, что su не дал доступ (нет бинарника, отказ, неверный uid). */
    private fun looksDenied(out: String): Boolean {
        val t = out.lowercase()
        return t.contains("not found") || t.contains("no such file") || t.contains("permission denied") ||
            t.contains("access denied") || t.contains("not allowed") || t.contains("operation not permitted") ||
            t.startsWith("su недоступен")
    }

    /** Проверка: есть ли su или Shizuku и выдан ли доступ приложению. */
    suspend fun check(): String = try {
        run("id", File("/"), 30)
    } catch (e: Exception) {
        "su недоступен: ${e.message}"
    }
}

class RootTool(private val ws: Workspace, private val root: RootShell) : Tool {
    override val name = "root"
    override val description =
        "Выполняет команду от root (su) на ЭТОМ телефоне, вне песочницы приложения: можно читать и менять системные файлы. Если su нет, команда идёт через Shizuku (shell или root). " +
            "Каждый вызов подтверждает пользователь. Используй только когда без root нельзя, не трогай ничего за пределами задачи, " +
            "для работы с файлами проекта root не нужен."
    override val schema = objSchema(
        Prop("command", "string", "Команда для su -c"),
        Prop("timeout_sec", "integer", "Таймаут в секундах (по умолчанию 60, максимум 300)", required = false),
    )

    override val alwaysAsk: Boolean get() = true
    override fun needsApproval(input: JsonObject) = true
    override fun describe(input: JsonObject) = "ROOT $ " + input.str("command").orEmpty()

    override suspend fun run(input: JsonObject): String {
        val timeout = (input.int("timeout_sec") ?: 60).coerceIn(1, 300).toLong()
        return root.run(input.need("command"), ws.root, timeout)
    }
}
