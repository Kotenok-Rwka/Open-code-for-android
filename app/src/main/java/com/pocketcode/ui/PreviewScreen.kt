package com.pocketcode.ui

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.pocketcode.AppLog
import com.pocketcode.ui.Text
import java.io.File

/** Внешняя ссылка: в превью показываем «Копировать» и «В браузере». */
fun isHttpUrl(url: String) = url.startsWith("http://") || url.startsWith("https://")

/** Просмотр HTML-страницы проекта прямо в приложении. */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PreviewScreen(file: File, onBack: () -> Unit) = PreviewScreen(Uri.fromFile(file).toString(), file.name, onBack)

/**
 * Встроенный просмотр страницы. Настройки WebView разрешают локальным страницам грузить файлы и модули
 * (иначе 3D- и JS-проекты из file:// давали ошибку CORS), а ошибка загрузки показывается текстом
 * с понятной подсказкой, а не пустым экраном.
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PreviewScreen(url: String, title: String, onBack: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var web by remember { mutableStateOf<WebView?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }
    var loadedKey by remember { mutableStateOf(0) }
    BackHandler {
        val w = web
        if (w != null && w.canGoBack()) w.goBack() else onBack()
    }
    Scaffold(
        topBar = {
            AppTopBar(
                title = { Text(title, maxLines = 1) },
                navigationIcon = { androidx.compose.material3.IconButton(onClick = onBack) { androidx.compose.material3.Icon(com.pocketcode.ui.backIcon(), contentDescription = "Назад") } },
                actions = {
                    if (isHttpUrl(url)) {
                        TextButton(onClick = {
                            val cm = ctx.getSystemService(ClipboardManager::class.java)
                            cm?.setPrimaryClip(ClipData.newPlainText("Ссылка", url))
                        }) { Text("Копировать") }
                        TextButton(onClick = {
                            val i = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                            ctx.startActivity(Intent.createChooser(i, "Открыть в браузере"))
                        }) { Text("В браузере") }
                    }
                    TextButton(onClick = { error = null; web?.reload() }) { Text("Обновить") }
                },
            )
        },
    ) { padding ->
        androidx.compose.foundation.layout.Column(Modifier.padding(padding).fillMaxSize()) {
            error?.let { msg ->
                Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                    androidx.compose.foundation.layout.Row(
                        Modifier.padding(start = 12.dp, end = 4.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    ) {
                        Text(
                            "Не удалось открыть страницу: $msg",
                            modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            color = androidx.compose.material3.MaterialTheme.colorScheme.onErrorContainer,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                        TextButton(onClick = { error = null; reloadKey++ }) { Text("Повторить") }
                    }
                }
            }
            AndroidView(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        setBackgroundColor(AndroidColor.TRANSPARENT)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.allowFileAccess = true
                        settings.allowContentAccess = true
                        @Suppress("DEPRECATION")
                        settings.allowFileAccessFromFileURLs = true
                        @Suppress("DEPRECATION")
                        settings.allowUniversalAccessFromFileURLs = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.setSupportZoom(true)
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false
                        webChromeClient = object : WebChromeClient() {
                            override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                                if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                                    AppLog.log("PREVIEW", "JS ошибка ${m.sourceId()}:${m.lineNumber()}: ${m.message()}")
                                }
                                return true
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView?, u: String?, favicon: android.graphics.Bitmap?) {
                                error = null
                            }
                            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, err: WebResourceError?) {
                                if (request?.isForMainFrame != true) return
                                val base = (err?.description?.toString() ?: "ошибка загрузки") + (err?.errorCode?.let { " (код $it)" } ?: "")
                                error = base + when {
                                    url.startsWith("file://") -> "\nФайл не открылся. Проверь, что он есть в папке проекта."
                                    url.startsWith("http://localhost") || url.startsWith("http://127.0.0.1") ->
                                        "\nСервер проекта не отвечает. Запусти его в Терминале или фоновой командой и повтори."
                                    else -> ""
                                }
                            }
                            override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, res: android.webkit.WebResourceResponse?) {
                                if (request?.isForMainFrame != true) return
                                error = "HTTP ${res?.statusCode ?: "?"} ${res?.reasonPhrase.orEmpty()}".trim()
                            }
                        }
                        loadUrl(url)
                        web = this
                    }
                },
                update = { w ->
                    if (loadedKey != reloadKey) {
                        loadedKey = reloadKey
                        w.loadUrl(url)
                    }
                },
                onRelease = { it.destroy() },
            )
        }
    }
}
