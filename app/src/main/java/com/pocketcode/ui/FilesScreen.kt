package com.pocketcode.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import com.pocketcode.ui.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val MAX_EDIT_BYTES = 1_000_000L

/** Служебные файлы и папки сборки, которые по умолчанию скрыты в списке. */
private val EXTRA_FILES = setOf(
    ".git", ".gradle", ".idea", ".cache", ".pocketcode", "node_modules", "build", "dist",
    "__pycache__", "venv", ".venv", "target",
)

private sealed class Loaded {
    data class Text(val content: String) : Loaded()
    data class Refused(val reason: String) : Loaded()
}

private fun loadFile(f: File): Loaded {
    if (f.length() > MAX_EDIT_BYTES) return Loaded.Refused("Файл слишком большой для редактора (больше 1 МБ).")
    val bytes = f.readBytes()
    if (bytes.any { it == 0.toByte() }) return Loaded.Refused("Это не текстовый файл.")
    return Loaded.Text(String(bytes, Charsets.UTF_8))
}

private fun humanSize(n: Long): String = when {
    n < 1024 -> "$n Б"
    n < 1024 * 1024 -> "${n / 1024} КБ"
    else -> "${n / (1024 * 1024)} МБ"
}

/** Просмотр и правка файлов текущего проекта. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesScreen(
    root: File,
    projectName: String,
    onBack: () -> Unit,
    onStartHere: (File) -> Unit,
    /** Проверка синтаксиса текста: (имя файла, текст) -> результат. */
    checker: (suspend (String, String) -> String)? = null,
    /** Меняется снаружи, чтобы список файлов обновился (например, пока агент работает). */
    refreshKey: Int = 0,
) {
    val scope = rememberCoroutineScope()
    var dir by remember { mutableStateOf(root) }
    var tick by remember { mutableIntStateOf(0) }
    var entries by remember { mutableStateOf<List<File>>(emptyList()) }
    var message by remember { mutableStateOf<String?>(null) }

    var editing by remember { mutableStateOf<File?>(null) }
    var editorValue by remember { mutableStateOf(TextFieldValue("")) }
    var original by remember { mutableStateOf("") }
    var confirmLeave by remember { mutableStateOf(false) }
    var previewFile by remember { mutableStateOf<File?>(null) }
    var showVersions by remember { mutableStateOf(false) }
    var toRename by remember { mutableStateOf<File?>(null) }
    var renameTo by remember { mutableStateOf("") }
    var showSearch by remember { mutableStateOf(false) }
    var findText by remember { mutableStateOf("") }
    var replaceText by remember { mutableStateOf("") }
    var matchRange by remember { mutableStateOf<IntRange?>(null) }
    var checkResult by remember { mutableStateOf<String?>(null) }
    var defs by remember { mutableStateOf<List<Triple<File, Int, String>>?>(null) }
    var pendingLine by remember { mutableStateOf<Int?>(null) }
    val vScroll = rememberScrollState()
    val density = LocalDensity.current
    val dark = isSystemInDarkTheme()
    val text = editorValue.text

    var toDelete by remember { mutableStateOf<File?>(null) }
    var newKind by remember { mutableStateOf<String?>(null) } // "file" | "dir"
    var newName by remember { mutableStateOf("") }

    var showExtra by remember { mutableStateOf(false) }
    var loaded by remember(dir) { mutableStateOf(false) }
    LaunchedEffect(dir, tick, refreshKey) {
        entries = withContext(Dispatchers.IO) {
            (dir.listFiles() ?: emptyArray())
                .sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() }))
        }
        loaded = true
    }

    fun rel(f: File): String = f.relativeTo(root).path.ifEmpty { "." }

    val context = androidx.compose.ui.platform.LocalContext.current
    fun openMedia(f: File): Boolean {
        val ext = f.extension.lowercase()
        if (ext !in setOf(
                "png", "jpg", "jpeg", "webp", "gif", "bmp", "heic", "svg",
                "mp4", "mkv", "webm", "3gp", "mov",
                "mp3", "wav", "ogg", "m4a", "flac", "aac", "opus",
            )) return false
        runCatching {
            val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".fileprovider", f)
            val mime = when (ext) {
                "png", "jpg", "jpeg", "webp", "gif", "bmp", "heic" -> "image/*"
                "svg" -> "image/svg+xml"
                "mp4", "mkv", "webm", "3gp", "mov" -> "video/*"
                else -> "audio/*"
            }
            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(android.content.Intent.createChooser(intent, "Открыть в:")) 
        }.onFailure { message = "Нет приложения для просмотра: ${it.message}" }
        return true
    }

    fun openExternal(f: File): Boolean {
        return runCatching {
            val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".fileprovider", f)
            val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase())
                ?: "application/octet-stream"
            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(android.content.Intent.createChooser(intent, "Открыть в:"))
        }.isSuccess
    }

    fun open(f: File) {
        if (openMedia(f)) return
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { loadFile(f) } }
            r.onSuccess {
                when (it) {
                    is Loaded.Text -> {
                        editorValue = TextFieldValue(it.content)
                        original = it.content
                        editing = f
                        message = null
                        showSearch = false
                        matchRange = null
                    }
                    is Loaded.Refused -> {
                        // сами открыть не можем — предлагаем сторонний файловый менеджер/просмотрщик
                        if (!openExternal(f)) message = "${f.name}: ${it.reason} (и нет приложения, которое может открыть)"
                    }
                }
            }.onFailure { message = "Не удалось открыть: ${it.message}" }
        }
    }

    fun save() {
        val f = editing ?: return
        val content = text
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    com.pocketcode.tools.SafeFiles.rememberOriginal(f)
                    require(com.pocketcode.tools.SafeFiles.atomicWrite(f, content)) { "не удалось записать файл" }
                }
            }
            r.onSuccess {
                original = content
                message = "Сохранено"
                if (checker != null && f.extension.lowercase() in setOf("py", "json", "xml", "svg", "js", "sh")) {
                    checkResult = withContext(Dispatchers.IO) { runCatching { checker(f.name, content) }.getOrElse { "не удалось проверить" } }
                }
            }.onFailure { message = "Не удалось сохранить: ${it.message}" }
        }
    }

    fun wordAtCursor(): String {
        val pos = editorValue.selection.start.coerceIn(0, text.length)
        var s = pos
        var e = pos
        fun isId(c: Char) = c.isLetterOrDigit() || c == '_'
        while (s > 0 && isId(text[s - 1])) s--
        while (e < text.length && isId(text[e])) e++
        return text.substring(s, e)
    }

    fun findDefinitions() {
        val w = wordAtCursor()
        if (w.length < 2) { message = "Поставь курсор на имя функции, класса или переменной."; return }
        scope.launch {
            val found = withContext(Dispatchers.IO) {
                val skip = setOf(".git", "node_modules", "build", "dist", "__pycache__", ".gradle", ".idea", "venv", ".venv", "target")
                val def = Regex("""\b(def|class|function|fun|func|interface|struct|enum|trait|type|object|const|val|var|let)\s+${Regex.escape(w)}\b|\b${Regex.escape(w)}\s*[:=]\s*(function|\(|async)""")
                val out = mutableListOf<Triple<File, Int, String>>()
                root.walkTopDown().onEnter { it == root || it.name !in skip }.forEach { f ->
                    if (out.size >= 30 || !f.isFile || f.length() > 400_000) return@forEach
                    runCatching {
                        f.useLines { seq ->
                            seq.forEachIndexed { i, line -> if (def.containsMatchIn(line) && out.size < 30) out += Triple(f, i + 1, line.trim().take(120)) }
                        }
                    }
                }
                out
            }
            if (found.isEmpty()) message = "Определение «$w» не найдено" else defs = found
        }
    }

    fun findNext() {
        val q = findText
        if (q.isEmpty()) return
        val from = (matchRange?.last?.plus(1)) ?: 0
        var idx = text.indexOf(q, from, ignoreCase = true)
        if (idx < 0) idx = text.indexOf(q, 0, ignoreCase = true)
        if (idx < 0) {
            matchRange = null
            message = "Не найдено: $q"
            return
        }
        matchRange = idx until idx + q.length
        message = null
        val line = text.substring(0, idx).count { it == '\n' }
        val px = with(density) { 18.sp.toPx() }
        scope.launch { vScroll.animateScrollTo((line * px - 120).coerceAtLeast(0f).toInt()) }
    }

    fun closeEditor() {
        editing = null
        showSearch = false
        matchRange = null
        confirmLeave = false
        checkResult = null
        tick++
    }

    fun goUp() {
        if (editing != null) {
            if (text != original) confirmLeave = true else closeEditor()
        } else if (dir.canonicalPath != root.canonicalPath) {
            dir.parentFile?.let { dir = it }
            message = null
        } else {
            onBack()
        }
    }

    if (previewFile != null) {
        PreviewScreen(previewFile!!, onBack = { previewFile = null })
        return
    }
    LaunchedEffect(editing, pendingLine) {
        val line = pendingLine
        if (editing != null && line != null) {
            val px = with(density) { 18.sp.toPx() }
            vScroll.scrollTo(((line - 1) * px - 120).coerceAtLeast(0f).toInt())
            pendingLine = null
        }
    }
    defs?.let { list ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { defs = null },
            title = { Text("Определения (${list.size})") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    list.forEach { (f, line, src) ->
                        TextButton(onClick = {
                            defs = null
                            checkResult = null
                            pendingLine = line
                            if (editing?.canonicalPath == f.canonicalPath) {
                                // тот же файл: только прокрутка
                                scope.launch { pendingLine = null; vScroll.animateScrollTo(((line - 1) * with(density) { 18.sp.toPx() } - 120).coerceAtLeast(0f).toInt()) }
                            } else open(f)
                        }) { Text("${f.relativeTo(root).path}:$line\n$src", fontFamily = FontFamily.Monospace, fontSize = 11.sp) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { defs = null }) { Text("Закрыть") } },
        )
    }
    androidx.activity.compose.BackHandler { goUp() }

    Scaffold(
        topBar = {
          androidx.compose.foundation.layout.Column {
            AppTopBar(
                title = {
                    Text(
                        editing?.name ?: ("📁 $projectName/" + rel(dir).removePrefix(".")),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = { androidx.compose.material3.IconButton(onClick = { goUp() }) { androidx.compose.material3.Icon(com.pocketcode.ui.backIcon(), contentDescription = "Назад") } },
                actions = {
                    if (editing != null) {
                        TextButton(onClick = { save() }, enabled = text != original) { Text("Сохранить") }
                    } else {
                        TextButton(onClick = { newKind = "file"; newName = "" }) { Text("+ Файл") }
                        TextButton(onClick = { newKind = "dir"; newName = "" }) { Text("+ Папка") }
                    }
                },
            )
            if (editing != null) {
                val ext = editing!!.extension.lowercase()
                androidx.compose.foundation.layout.Row(
                    Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 8.dp),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp),
                ) {
                    TextButton(onClick = { showVersions = true }) { Text("Версии") }
                    TextButton(onClick = { showSearch = !showSearch }) { Text("Поиск") }
                    TextButton(onClick = { findDefinitions() }) { Text("Определение") }
                    if (checker != null) {
                        TextButton(onClick = {
                            val f = editing!!
                            scope.launch {
                                checkResult = withContext(Dispatchers.IO) { runCatching { checker(f.name, text) }.getOrElse { "не удалось проверить: ${it.message}" } }
                            }
                        }) { Text("Проверить") }
                    }
                    if (ext == "html" || ext == "htm" || ext == "svg") {
                        TextButton(onClick = {
                            save()
                            previewFile = editing
                        }) { Text("Просмотр") }
                    }
                }
            }
          }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            message?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
            checkResult?.let {
                Text(
                    "Проверка: $it",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (it.startsWith("OK") || it.startsWith("скобки")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            if (editing != null) {
                if (showSearch) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = findText,
                                onValueChange = { findText = it; matchRange = null },
                                label = { Text("Найти") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { findNext() }, enabled = findText.isNotEmpty()) { Text("Дальше") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = replaceText,
                                onValueChange = { replaceText = it },
                                label = { Text("Заменить на") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = {
                                    val n = Regex(Regex.escape(findText), RegexOption.IGNORE_CASE).findAll(text).count()
                                    if (n > 0) {
                                        editorValue = TextFieldValue(
                                            text.replace(Regex(Regex.escape(findText), RegexOption.IGNORE_CASE), Regex.escapeReplacement(replaceText)),
                                        )
                                        matchRange = null
                                    }
                                    message = "Заменено: $n"
                                },
                                enabled = findText.isNotEmpty(),
                            ) { Text("Все") }
                        }
                    }
                }
                val lines = remember(text) { text.count { it == '\n' } + 1 }
                val numbers = remember(lines) { (1..lines).joinToString("\n") }
                val ext = editing!!.extension.lowercase()
                val style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurface)
                Row(Modifier.fillMaxSize().verticalScroll(vScroll)) {
                    Text(
                        numbers,
                        style = style.copy(color = MaterialTheme.colorScheme.outline),
                        textAlign = TextAlign.End,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                    Box(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                        BasicTextField(
                            value = editorValue,
                            onValueChange = { editorValue = it; matchRange = null },
                            textStyle = style,
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            visualTransformation = remember(ext, dark, matchRange) { CodeTransformation(ext, dark, matchRange) },
                            modifier = Modifier.defaultMinSize(minWidth = 240.dp, minHeight = 300.dp).padding(end = 16.dp),
                        )
                    }
                }
            } else if (!loaded) {
                SkeletonRows()
            } else {
                if (dir.canonicalPath != root.canonicalPath) {
                    TextButton(onClick = { onStartHere(dir) }, modifier = Modifier.padding(horizontal = 8.dp)) {
                        Text("Начать работу в этой папке")
                    }
                }
                val visible = if (showExtra) entries else entries.filterNot { it.name.startsWith(".") || it.name in EXTRA_FILES }
                if (entries.isEmpty()) {
                    Text("Папка пуста.", modifier = Modifier.padding(16.dp))
                } else if (visible.isEmpty()) {
                    Text("В папке только служебные файлы и папки сборки — они скрыты по умолчанию.", modifier = Modifier.padding(16.dp))
                    TextButton(onClick = { showExtra = true }, modifier = Modifier.padding(horizontal = 8.dp)) {
                        Text("Показать лишние файлы (${entries.size})")
                    }
                } else {
                    if (entries.size > visible.size || showExtra) {
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (showExtra) "Показаны все файлы, включая служебные (.git, build, node_modules…)."
                                else "Скрыты лишние служебные файлы (.git, build, node_modules…).",
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(onClick = { showExtra = !showExtra }) { Text(if (showExtra) "Скрыть" else "Показать") }
                        }
                    }
                    LazyColumn(Modifier.fillMaxSize()) {
                    items(visible, key = { it.absolutePath }) { f ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { if (f.isDirectory) { dir = f; message = null } else open(f) }
                                .padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    (if (f.isDirectory) "📁 " else "📄 ") + f.name,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (f.isFile) {
                                    Text(humanSize(f.length()), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            TextButton(onClick = { toRename = f; renameTo = f.name }) { Text("Имя") }
                            TextButton(onClick = { toDelete = f }) { Text("Удалить") }
                        }
                        HorizontalDivider()
                    }
                    }
                }
            }
        }
    }

    if (showVersions && editing != null) {
        val f = editing!!
        val versions = com.pocketcode.tools.SafeFiles.history(f)
        AlertDialog(
            onDismissRequest = { showVersions = false },
            title = { Text("Версии файла") },
            text = {
                androidx.compose.foundation.layout.Column(
                    Modifier.verticalScroll(rememberScrollState()),
                ) {
                    if (versions.isEmpty()) Text("Версий пока нет: они появляются после сохранения правок.", style = MaterialTheme.typography.bodySmall)
                    versions.forEach { v ->
                        var showDiff by remember { mutableStateOf(false) }
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { showDiff = !showDiff }, modifier = Modifier.weight(1f)) {
                                    Text("${java.text.SimpleDateFormat("dd.MM HH:mm", java.util.Locale.getDefault()).format(java.util.Date(v.at))} · ${v.hash.take(8)}", style = MaterialTheme.typography.bodySmall)
                                }
                                TextButton(onClick = {
                                    com.pocketcode.tools.SafeFiles.restore(f, v.file)
                                    val restored = f.readText(Charsets.UTF_8)
                                    editorValue = TextFieldValue(restored)
                                    original = restored
                                    showVersions = false
                                    message = "Версия восстановлена"
                                }) { Text("Вернуть") }
                            }
                            if (showDiff) {
                                Text(
                                    com.pocketcode.tools.lineDiff(v.file.readText(Charsets.UTF_8), f.readText(Charsets.UTF_8)),
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(horizontal = 8.dp),
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showVersions = false }) { Text("Закрыть") } },
        )
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("Выйти без сохранения?") },
            text = { Text("В файле есть несохранённые изменения.") },
            confirmButton = { TextButton(onClick = { closeEditor() }) { Text("Выйти") } },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Остаться") } },
        )
    }

    toRename?.let { f ->
        AlertDialog(
            onDismissRequest = { toRename = null },
            title = { Text("Переименовать") },
            text = {
                OutlinedTextField(value = renameTo, onValueChange = { renameTo = it }, singleLine = true)
            },
            confirmButton = {
                TextButton(
                    enabled = renameTo.isNotBlank() && renameTo != f.name,
                    onClick = {
                        val name = renameTo.trim()
                        toRename = null
                        if (name.contains('/') || name.contains('\\')) {
                            message = "Имя не должно содержать / или \\"
                        } else {
                            val target = File(f.parentFile, name)
                            message = when {
                                target.exists() -> "«$name» уже существует"
                                f.renameTo(target) -> null
                                else -> "Не удалось переименовать"
                            }
                            tick++
                        }
                    },
                ) { Text("Готово") }
            },
            dismissButton = { TextButton(onClick = { toRename = null }) { Text("Отмена") } },
        )
    }

    toDelete?.let { f ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Удалить «${f.name}»?") },
            text = { Text(if (f.isDirectory) "Папка будет удалена вместе со всем содержимым." else "Файл будет удалён без возможности восстановления.") },
            confirmButton = {
                TextButton(onClick = {
                    toDelete = null
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            runCatching { if (f.isDirectory) f.deleteRecursively() else f.delete() }.getOrDefault(false)
                        }
                        message = if (ok) null else "Не удалось удалить ${f.name}"
                        tick++
                    }
                }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Отмена") } },
        )
    }

    newKind?.let { kind ->
        AlertDialog(
            onDismissRequest = { newKind = null },
            title = { Text(if (kind == "dir") "Новая папка" else "Новый файл") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("Имя") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newName.isNotBlank(),
                    onClick = {
                        val name = newName.trim()
                        newKind = null
                        if (name.contains('/') || name.contains('\\') || name == "." || name == "..") {
                            message = "Имя не должно содержать / или \\"
                            return@TextButton
                        }
                        val target = File(dir, name)
                        scope.launch {
                            val err = withContext(Dispatchers.IO) {
                                runCatching {
                                    when {
                                        target.exists() -> "«$name» уже существует"
                                        kind == "dir" -> if (target.mkdirs()) null else "Не удалось создать папку"
                                        else -> { target.createNewFile(); null }
                                    }
                                }.getOrElse { it.message }
                            }
                            message = err
                            tick++
                            if (err == null && kind == "file") open(target)
                        }
                    },
                ) { Text("Создать") }
            },
            dismissButton = { TextButton(onClick = { newKind = null }) { Text("Отмена") } },
        )
    }
}
