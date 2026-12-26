package com.pocketcode.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.platform.UriHandler
import com.pocketcode.AppLog

/**
 * Безопасное открытие ссылок из чата.
 * Ссылки на локальные файлы (file:// и обычные пути) не отдаём другим приложениям:
 * Android запрещает передавать file-адреса через Intent и роняет приложение.
 */
object SafeLinks {
    private val SCHEMES = listOf("http://", "https://", "mailto:", "tel:")

    fun allowed(url: String): Boolean {
        val u = url.trim()
        return SCHEMES.any { u.startsWith(it, ignoreCase = true) }
    }

    fun handler(context: Context): UriHandler = object : UriHandler {
        override fun openUri(uri: String) {
            val u = uri.trim()
            if (!allowed(u)) {
                AppLog.log("LINK", "Ссылка не открыта: $u")
                return
            }
            runCatching {
                val i = Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(i)
            }.onFailure { AppLog.log("LINK", "Не удалось открыть ссылку: ${it.message}") }
        }
    }
}
