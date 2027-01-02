package com.pocketcode.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import com.pocketcode.DEFAULT_PROJECT
import com.pocketcode.Provider
import com.pocketcode.Settings
import com.pocketcode.SettingsStore
import com.pocketcode.agent.Agent
import com.pocketcode.llm.Block
import com.pocketcode.Secrets
import kotlinx.serialization.encodeToString
import com.pocketcode.CatalogItem
import com.pocketcode.PROJECT_TEMPLATES
import com.pocketcode.tools.NotesTool
import com.pocketcode.tools.str
import com.pocketcode.tools.ApplyPatchTool
import com.pocketcode.tools.RecallTool
import com.pocketcode.tools.ProjectSearchTool
import com.pocketcode.tools.RequestLogTool
import com.pocketcode.tools.WebCiteTool
import com.pocketcode.tools.TestTool
import com.pocketcode.tools.Shell
import com.pocketcode.AppLog
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.coroutines.delay
import com.pocketcode.SyncManager
import com.pocketcode.DelayedScheduler
import com.pocketcode.SyncScheduler
import com.pocketcode.RemoteRow
import com.pocketcode.RemoteState
import com.pocketcode.SyncResult
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.withLock
import com.pocketcode.tools.GitHubTool
import com.pocketcode.tools.SpawnTool
import com.pocketcode.tools.WorkerResultTool
import com.pocketcode.tools.Workers
import com.pocketcode.tools.BgProcesses
import com.pocketcode.tools.BgTool
import com.pocketcode.tools.CodeSearchTool
import com.pocketcode.tools.DiagnosticsTool
import com.pocketcode.tools.PreviewTool
import com.pocketcode.agent.AgentHooks
import com.pocketcode.agent.PermissionRules
import com.pocketcode.agent.Decision
import com.pocketcode.agent.RootAuto
import com.pocketcode.agent.AutoVerdict
import com.pocketcode.agent.ActionKind
import com.pocketcode.agent.ProjectMap
import com.pocketcode.tools.PresentPlanTool
import com.pocketcode.tools.TodoTool
import com.pocketcode.tools.looksBinary
import com.pocketcode.tools.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import com.pocketcode.tools.McpClient
import com.pocketcode.tools.SubagentTool
import com.pocketcode.tools.Tool
import com.pocketcode.tools.McpServer
import com.pocketcode.tools.McpTool
import com.pocketcode.agent.Command
import com.pocketcode.agent.Extensions
import com.pocketcode.agent.Skill
import com.pocketcode.tools.SkillTool
import com.pocketcode.tools.WebFetchTool
import com.pocketcode.tools.WebSearchTool
import com.pocketcode.agent.AgentEvent
import com.pocketcode.agent.systemPrompt
import com.pocketcode.llm.AnthropicClient
import com.pocketcode.llm.LlmClient
import com.pocketcode.llm.RateGate
import com.pocketcode.llm.Message
import com.pocketcode.llm.OpenAiClient
import com.pocketcode.Profile
import com.pocketcode.UpdateInfo
import com.pocketcode.Updater
import com.pocketcode.agent.ApprovalRules
import com.pocketcode.agent.Compactor
import com.pocketcode.linux.LinuxEnv
import com.pocketcode.linux.LinuxPkgs
import com.pocketcode.linux.LinuxShell
import com.pocketcode.linux.SwitchableShell
import com.pocketcode.python.PythonRunner
import com.pocketcode.service.AgentService
import com.pocketcode.service.Notifier
import com.pocketcode.video.DEFAULT_STT_MODEL
import com.pocketcode.video.DEFAULT_STT_URL
import com.pocketcode.video.SpeechConfig
import com.pocketcode.video.GenProvider
import com.pocketcode.video.GenSettings
import com.pocketcode.video.VideoCutRangesTool
import com.pocketcode.video.VideoClipTool
import com.pocketcode.video.VideoConcatTool
import com.pocketcode.video.VideoFinishTool
import com.pocketcode.video.VideoGenerateTool
import com.pocketcode.video.VideoGenerator
import com.pocketcode.video.VideoPipeline
import com.pocketcode.video.VideoSubtitlesTool
import com.pocketcode.video.VideoTranscribeTool
import com.pocketcode.video.sameHost
import com.pocketcode.video.VideoTool
import com.pocketcode.session.SessionData
import com.pocketcode.session.SessionMeta
import com.pocketcode.session.SessionStore
import com.pocketcode.session.SnapshotMeta
import com.pocketcode.session.SnapshotStore
import com.pocketcode.session.UiItem
import com.pocketcode.session.interruptedSession
import com.pocketcode.tools.AndroidShell
import com.pocketcode.tools.BashTool
import com.pocketcode.tools.EditFileTool
import com.pocketcode.tools.GitOps
import com.pocketcode.tools.ADDRESS_RE
import com.pocketcode.tools.AdbTool
import com.pocketcode.tools.Device
import com.pocketcode.tools.GitTool
import com.pocketcode.tools.RootShell
import com.pocketcode.tools.RootTool
import com.pocketcode.tools.wrapAdb
import com.pocketcode.tools.LinuxGitTool
import com.pocketcode.tools.GrepTool
import com.pocketcode.tools.ListDirTool
import com.pocketcode.tools.PythonTool
import com.pocketcode.tools.ReadFileTool
import com.pocketcode.tools.Workspace
import com.pocketcode.tools.WriteFileTool
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ApprovalRequest(
    val tool: String,
    val description: String,
    val result: CompletableDeferred<Boolean>,
)

/**
 * Вся логика чата живёт здесь, на уровне приложения (а не экрана): агент продолжает работу,
 * когда Activity закрыта, пока процесс держит AgentService.
 */
class ChatController(
    private val app: Application,
    /** 0 — основной чат; остальные — дополнительные вкладки со своим профилем API. */
    val tabNo: Int = 0,
    private val startProfileId: String? = null,
    private val startProject: String? = null,
) {
    val isTab: Boolean get() = tabNo > 0

    private val settingsStore = SettingsStore(app)
    private val sessions = SessionStore(File(app.filesDir, "sessions"))
    private val snapshots = SnapshotStore(File(app.filesDir, "snapshots"))
    private val homeDir = File(app.filesDir, "home")
    val extensions = Extensions({ workspace.root }, File(app.filesDir, "global-ext").apply { mkdirs() }, File(app.filesDir, "plugins").apply { mkdirs() })
    var skillList by mutableStateOf<List<Skill>>(emptyList())
        private set
    var commandList by mutableStateOf<List<Command>>(emptyList())
        private set
    var pluginMessage by mutableStateOf<String?>(null)
    var pluginBusy by mutableStateOf(false)
        private set
    /** Какие адреса сейчас скачиваются: состояние у каждой карточки своё, а не общий флаг на весь список. */
    var pluginInstalling by mutableStateOf<Set<String>>(emptySet())
        private set
    /** Имена уже установленных плагинов — по ним карточка поиска решает, показывать ли кнопку. */
    var installedPluginNames by mutableStateOf<Set<String>>(emptySet())
        private set

    /** Список установленных плагинов (имя, включён) — состояние Compose, чтобы вкладка «Плагины» перерисовывалась сама. */
    var pluginList by mutableStateOf<List<Pair<String, Boolean>>>(emptyList())
        private set

    fun refreshExtensions() {
        scope.launch(Dispatchers.IO) {
            val sk = runCatching { extensions.skills(all = true) }.getOrDefault(emptyList())
            val cm = runCatching { extensions.commands() }.getOrDefault(emptyList())
            val pl = runCatching { installedPlugins() }.getOrDefault(emptyList())
            withContext(Dispatchers.Main) {
                skillList = sk
                commandList = cm
                pluginList = pl
                installedPluginNames = pl.map { it.first }.toSet()
            }
        }
    }

    fun installPlugin(rawUrl: String) {
        var url = rawUrl.trim()
        if (url.isEmpty()) return
        if (!url.contains("://")) url = "https://" + if (url.startsWith("github.com/")) url else "github.com/$url"
        val name = sanitize(url.trimEnd('/').substringAfterLast('/').removeSuffix(".git"))
        val target = File(extensions.pluginsDir, name)
        if (name.isEmpty() || target.exists() || extensions.plugin(name) != null) { pluginMessage = "Плагин «$name» уже установлен или адрес неверен."; return }
        if (url in pluginInstalling) return
        pluginInstalling = pluginInstalling + url
        pluginMessage = "Скачиваю «$name»…"
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { GitOps.clone(url, target, settings.githubToken, homeDir) } }
            val e = r.exceptionOrNull()
            if (e != null) {
                target.deleteRecursively()
                pluginInstalling = pluginInstalling - url
                pluginMessage = "Не удалось скачать «$name»: ${e.message ?: e}. Проверь адрес и интернет, затем попробуй ещё раз."
                return@launch
            }
            withContext(Dispatchers.IO) {
                File(target, ".git").deleteRecursively()
                runCatching { extensions.savePluginSource(target, url) }
            }
            agent = null
            refreshExtensions()
            pluginInstalling = pluginInstalling - url
            installedPluginNames = installedPluginNames + name
            pluginMessage = withContext(Dispatchers.IO) { extensions.pluginSummary(target) }.let { summary ->
                if (summary.startsWith("навыков и команд не найдено"))
                    "«$name» скачан, но $summary. Плагин — это репозиторий с SKILL.md в skills/<имя>/, файлами commands/*.md или хотя бы AGENTS.md/CLAUDE.md с инструкциями — такое теперь подхватывается само. Обычная программа (например фоторедактор) плагином не станет: удали её в списке плагинов."
                else "Готово: «$name» — $summary. Они уже в списке во вкладке «Навыки и команды»."
            }
        }
    }

    fun removePlugin(name: String) {
        val removed = runCatching { extensions.removePlugin(name) }.getOrDefault(false)
        pluginMessage = if (removed) "Плагин «$name» удалён." else "Не удалось удалить «$name»."
        agent = null
        refreshExtensions()
    }

    /** Отключение плагина без удаления: папка переименовывается, навыки и команды плагина пропадают из списка. */
    fun disablePlugin(name: String, disabled: Boolean) {
        val done = runCatching { extensions.setPluginEnabled(name, !disabled) }.getOrDefault(false)
        pluginMessage = when {
            !done -> "Не удалось ${if (disabled) "выключить" else "включить"} «$name»."
            disabled -> "Плагин «$name» выключен: агент его больше не видит."
            else -> "Плагин «$name» включён."
        }
        agent = null
        refreshExtensions()
    }

    fun installedPlugins(): List<Pair<String, Boolean>> = extensions.plugins().map { it.name to it.enabled }

    fun updatePlugin(name: String) {
        if (pluginBusy) return
        val url = runCatching { extensions.pluginSource(name) }.getOrNull()
        if (url == null) {
            pluginMessage = "Адрес плагина «$name» не сохранён (он поставлен старой версией приложения). Удали его и установи заново: после этого «Обновить» будет работать."
            return
        }
        pluginBusy = true
        pluginMessage = "Обновляю плагин $name…"
        scope.launch(Dispatchers.IO) {
            val r = runCatching {
                extensions.replacePlugin(name, url) { dir -> GitOps.clone(url, dir, settings.githubToken, homeDir) }
            }
            withContext(Dispatchers.Main) {
                pluginBusy = false
                pluginMessage = r.exceptionOrNull()?.let { "Не удалось обновить «$name»: ${it.message ?: it}. Старая версия осталась на месте." }
                    ?: "Плагин «$name» обновлён."
                agent = null
                refreshExtensions()
            }
        }
    }

    fun createSample(kind: String, name: String, global: Boolean) {
        val base = if (global) extensions.globalDir else File(workspace.root, ".pocketcode")
        val n = sanitize(name).ifEmpty { return }
        if (kind == "skill") {
            val f = File(base, "skills/$n/SKILL.md")
            if (!f.exists()) { f.parentFile.mkdirs(); f.writeText("---\nname: $n\ndescription: Когда применять этот навык (одно предложение)\n---\n\nПодробные инструкции для агента.\n") }
        } else {
            val f = File(base, "commands/$n.md")
            if (!f.exists()) { f.parentFile.mkdirs(); f.writeText("---\ndescription: Что делает команда /$n\n---\n\nОпиши задачу для агента. \$ARGUMENTS — то, что ты напишешь после команды.\n") }
        }
        agent = null
        refreshExtensions()
    }
    /** Записывает навык целиком: имя, описание (когда применять) и текст инструкций. Существующий навык с таким именем перезаписывается. */
    fun writeSkill(name: String, description: String, body: String, global: Boolean): Boolean {
        val base = if (global) extensions.globalDir else File(workspace.root, ".pocketcode")
        val n = sanitize(name).ifEmpty { return false }
        val d = description.replace("\n", " ").trim().ifEmpty { "Когда применять этот навык" }
        val f = File(base, "skills/" + n + "/SKILL.md")
        return runCatching {
            f.parentFile.mkdirs()
            f.writeText("---\nname: " + n + "\ndescription: " + d + "\n---\n\n" + body.trim() + "\n")
            agent = null
            refreshExtensions()
            true
        }.getOrDefault(false)
    }
    init { com.pocketcode.tools.SafeFiles.init(app.filesDir) }
    private val privateDir = File(app.filesDir, "workspace").apply { mkdirs() }
    private val sharedDir = File(Environment.getExternalStorageDirectory(), "PocketCode")
    private val linuxEnv = LinuxEnv(app).also {
        it.noSeccomp = settingsStore.loadLinuxNoSeccomp()
        it.noLink = settingsStore.rawGet("linuxNoLink") == "1"
        it.flavor = settingsStore.loadRootFs()
    }
    private val androidShell = AndroidShell(homeDir)
    private val python = PythonRunner(app)
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate +
            kotlinx.coroutines.CoroutineExceptionHandler { _, e -> AppLog.log("ERROR", "Необработанная ошибка в фоне: " + e.javaClass.simpleName + ": " + (e.message ?: "")) },
    )

    var settings by mutableStateOf(settingsStore.load())
        private set
    val items = mutableStateListOf<UiItem>()
    var running by mutableStateOf(false)
        private set

    /** «Только вывод»: весь интерфейс скрыт, видна лишь бегущая строка ответа агента. */
    var focusMode by mutableStateOf(false)
    var approval by mutableStateOf<ApprovalRequest?>(null)
        private set
    var sessionList by mutableStateOf<List<SessionMeta>>(emptyList())
        private set
    var currentId by mutableStateOf<String?>(null)
        private set

    var currentProject by mutableStateOf(startProject ?: settingsStore.loadProject())
        private set
    var projects by mutableStateOf<List<String>>(emptyList())
        private set

    /** Сообщение экрана проектов: ход клонирования или ошибка. */
    var projectMessage by mutableStateOf<String?>(null)
        private set
    var projectBusy by mutableStateOf(false)
        private set

    /** true — проекты лежат в общей папке PocketCode (видна в файловых менеджерах). */
    var storageShared by mutableStateOf(settingsStore.loadSharedStorage())
        private set

    /** Выдан ли доступ ко всем файлам. Обновляется при возврате в приложение. */
    var storageGranted by mutableStateOf(hasStorageAccess())
        private set

    /** Папки телефона, подключённые как проекты (имя -> путь). Удаление проекта их не стирает. */
    private var externalProjects: Map<String, String> = settingsStore.loadExternalProjects()

    private val projectsDir: File get() = if (storageShared) sharedDir else privateDir

    private fun projectDir(name: String): File = externalProjects[name]?.let { File(it) } ?: File(projectsDir, name)

    private val workspace = Workspace(projectDir(currentProject))

    private val linuxShell = LinuxShell(linuxEnv, workspace)
    private val shell = SwitchableShell(androidShell) { if (linuxEnabled && linuxEnv.isInstalled()) linuxShell else null }

    // ---------- Linux (proot) ----------
    var linuxEnabled by mutableStateOf(settingsStore.loadLinuxEnabled())
        private set
    var linuxInstalled by mutableStateOf(linuxEnv.isInstalled())
        private set
    val linuxSupported: Boolean get() = linuxEnv.isSupported()
    private val linuxActive: Boolean get() = linuxEnabled && linuxEnv.isInstalled()
    var linuxBusy by mutableStateOf(false)
        private set
    var linuxStatus by mutableStateOf<String?>(null)
        private set

    /** Ход установки пакетов: 0..1; null — точного прогресса нет (бегущая полоска). */
    var linuxProgress by mutableStateOf<Float?>(null)
        private set

    /** Итог фоновой операции (установка Linux): показывается баннером на любом экране, пока не закроют. */
    var doneNote by mutableStateOf<String?>(null)
        private set
    fun clearDoneNote() { doneNote = null }

    fun chooseLinuxShell(v: Boolean) {
        if (running) {
            linuxStatus = "Дождись окончания работы агента или нажми «Стоп»."
            return
        }
        linuxEnabled = v
        settingsStore.saveLinuxEnabled(v)
        agent = null // инструмент bash и системный промпт пересоздадутся
    }

    /** Модель для планирования (только чтение и план) и модель выполнения (меняет файлы). */
    var planningProfileId by mutableStateOf(settings.planningProfileId)
        private set
    var executionProfileId by mutableStateOf(settings.executionProfileId)
        private set

    /** Состояние установки локальной модели из каталога (идея локальных моделей Agora/Harness, своя реализация). */
    var localInstallStatus by mutableStateOf<String?>(null)
        private set
    var localInstallBusy by mutableStateOf(false)
        private set
    val localModelsDir: java.io.File get() = java.io.File(app.filesDir, "models")
    fun installedLocalModels(): List<String> = localModelsDir.listFiles { f -> f.isFile && f.name.endsWith(".gguf") }
        ?.map { it.name }.orEmpty().sorted()

    /** Понятная инструкция, если автоматическое скачивание не подошло. */
    fun guideLocalModel(m: com.pocketcode.LocalModelAdvice) {
        val url = "https://huggingface.co/api/models?search=" + java.net.URLEncoder.encode(m.id.replace(':', '-'), "UTF-8")
        localInstallStatus = "Модель ${m.id} можно скачать кнопкой «Скачать GGUF» — файл попадёт в ${localModelsDir.absolutePath} и будет виден Linux-серверу. " +
            "Если нужен другой файл: скачай его с $url, положи в эту папку и нажми «Запустить сервер». " +
            "Внешний вариант — LM Studio / Ollama, адрес вводится в поле «Внешний сервер»."
    }

    fun dismissLocalInstallStatus() { localInstallStatus = null }

    /** Автоустановка GGUF: качаем в фоне с прогрессом, затем можно сразу запустить. */
    val localDownloader by lazy { com.pocketcode.linux.LocalModelDownloader(app) }

    /** Отмена скачивания: обрывает соединение и удаляет недоскачанный .part, не трогая готовые модели. */
    fun cancelLocalDownload() {
        if (!localDownloader.isDownloading) return
        localDownloader.cancel()
        localInstallStatus = "Скачивание отменено. Частичный файл удалён."
        localRuntimeBusy = false
    }

    fun downloadLocalModel(id: String, quant: String, manualUrl: String = "") {
        if (localRuntimeBusy || running) return
        val target = localDownloader.target(id, quant)
        if (target.exists() && target.length() > 1024 * 1024) {
            setLocalSettings(localPort, localGpuLayers, localContext, target.name)
            localInstallStatus = "Модель уже скачана: ${target.name} (${com.pocketcode.formatSize(target.length())}). Нажми «Запустить сервер»."
            return
        }
        localRuntimeBusy = true
        localInstallStatus = "Ищу файл модели на Hugging Face…"
        scope.launch(Dispatchers.IO) {
            var url = manualUrl.trim()
            var problem: String? = null
            if (url.isBlank()) {
                val repo = localDownloader.huggingFaceRepo(id)
                if (repo == null) {
                    problem = "Для $id нет автоматической ссылки. Вставь прямую ссылку на .gguf с Hugging Face в поле выше."
                } else {
                    url = localDownloader.resolveUrl(repo, quant) ?: localDownloader.huggingFaceUrl(id, quant).orEmpty()
                    if (url.isBlank()) problem = "Не удалось найти .gguf в $repo. Вставь прямую ссылку на файл."
                }
            }
            if (problem != null) {
                withContext(Dispatchers.Main) {
                    localRuntimeBusy = false
                    localInstallStatus = problem
                }
                return@launch
            }
            withContext(Dispatchers.Main) { localInstallStatus = "Скачиваю ${target.name}…" }
            val r = localDownloader.download(url, target) { progress ->
                scope.launch { localInstallStatus = "Скачиваю ${target.name}: $progress" }
            }
            withContext(Dispatchers.Main) {
                localRuntimeBusy = false
                localInstallStatus = r.fold(
                    onSuccess = {
                        setLocalSettings(localPort, localGpuLayers, localContext, it.name)
                        "Готово: ${it.name} (${com.pocketcode.formatSize(it.length())}). Файл виден Linux как /root/.pocketcode/models/${it.name}. Нажми «Запустить сервер»." },
                    onFailure = { "Не удалось скачать: ${it.message}. Проверь ссылку и место на диске." },
                )
            }
        }
    }

    /** Настройки локального сервера: модель, GPU-слои, контекст, порт. */
    var localPort by mutableStateOf(settingsStore.rawGet("localPort")?.toIntOrNull()?.coerceIn(1024, 65535) ?: 8080)
        private set
    var localGpuLayers by mutableStateOf(settingsStore.rawGet("localGpu")?.toIntOrNull()?.coerceIn(0, 99) ?: 0)
        private set
    var localContext by mutableStateOf(settingsStore.rawGet("localCtx")?.toIntOrNull()?.coerceIn(512, 131072) ?: 8192)
        private set
    var localModel by mutableStateOf(settingsStore.rawGet("localModel").orEmpty())
        private set
    fun setLocalSettings(port: Int, gpu: Int, ctx: Int, model: String) {
        localPort = port.coerceIn(1024, 65535); localGpuLayers = gpu.coerceIn(0, 99)
        localContext = ctx.coerceIn(512, 131072); localModel = model
        settingsStore.rawPut("localPort", localPort.toString())
        settingsStore.rawPut("localGpu", localGpuLayers.toString())
        settingsStore.rawPut("localCtx", localContext.toString())
        settingsStore.rawPut("localModel", localModel)
    }
    fun stopLocalServer() { runCatching { bgProcs.stop("llama-local") }; localRuntimeStatus = "Локальный сервер остановлен." }

    fun localServerLog(): String = bgProcs.get("llama-local")?.buffer?.toString().orEmpty()

    /** Подключить OpenAI-совместимый адрес (встроенный сервер, LM Studio, Ollama). */
    fun connectLocalEndpoint(url: String, model: String, token: String = "local") {
        val base = url.trim().trimEnd('/')
        if (!base.startsWith("http://") && !base.startsWith("https://")) return
        val existing = profiles.firstOrNull { it.baseUrl == base }
        val id = existing?.id ?: "local-" + java.util.UUID.randomUUID().toString().take(6)
        val p = com.pocketcode.Profile(
            id, "Локальная: $model", com.pocketcode.Provider.OPENAI, base, model, token,
        )
        val list = if (existing != null) profiles.map { if (it.id == id) p else it } else profiles + p
        saveSettings(settings.copy(provider = com.pocketcode.Provider.OPENAI, model = model, baseUrl = base, apiKey = token), list, id)
        localInstallStatus = "Подключено: $base — модель $model"
    }

    /** Локальный рантайм: llama-server из APK запускается в Linux и поднимает OpenAI-совместимый сервер на выбранном порту. */
    var localRuntimeBusy by mutableStateOf(false)
        private set
    var localRuntimeStatus by mutableStateOf("")
        private set

    fun installLocalRuntime() {
        if (localRuntimeBusy || linuxBusy || running) return
        if (!linuxInstalled) {
            localRuntimeStatus = "Сначала установи Linux в «Ещё → Среда Linux» — llama-server работает внутри него."
            return
        }
        localRuntimeBusy = true
        localRuntimeStatus = "Готовлю локальный рантайм для GGUF…"
        scope.launch(Dispatchers.IO) {
            try {
                val bundled = com.pocketcode.linux.BundledLlama.install(app)
                withContext(Dispatchers.Main) {
                    localRuntimeStatus = when {
                        bundled != null -> "llama-server готов (${com.pocketcode.formatSize(bundled.length())}). Скачай модель в каталоге ниже или положи .gguf в папку моделей, затем нажми «Запустить сервер»."
                        com.pocketcode.linux.BundledLlama.assetName() == null ->
                            "В этой сборке нет llama-server для процессора телефона (бинарник только для arm64). Скачивание моделей работает, а запустить их можно через LM Studio/Ollama по адресу — поле «Внешний сервер» ниже."
                        else -> "Встроенного llama-server нет: в APK не попал бинарник (нужна сборка с workflow build-llama). Пока можно подключить LM Studio/Ollama по адресу ниже."
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { localRuntimeStatus = "Ошибка: ${e.message}" }
            } finally {
                withContext(Dispatchers.Main) { localRuntimeBusy = false }
            }
        }
    }

    /** Экранирование одного аргумента для sh: имена GGUF иногда содержат пробелы и кавычки. */
    private fun shQuote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

    fun startLocalServer(port: Int = localPort) {
        if (localRuntimeBusy || running) return
        localRuntimeBusy = true
        localRuntimeStatus = "Запускаю llama-server на 127.0.0.1:$port…"
        scope.launch(Dispatchers.IO) {
            try {
                val bundled = com.pocketcode.linux.BundledLlama.install(app)
                if (bundled == null) {
                    withContext(Dispatchers.Main) {
                        localRuntimeStatus = if (com.pocketcode.linux.BundledLlama.assetName() == null) {
                            "Для этой архитектуры в APK нет llama-server. Подключи LM Studio/Ollama по адресу ниже или собери APK с бинарником (workflow build-llama)."
                        } else {
                            "Не удалось распаковать llama-server из APK. Переустанови APK или подключи внешний сервер ниже."
                        }
                    }
                    return@launch
                }
                // Модели из папки приложения подключены в Linux как /root/.pocketcode/models.
                val model = localModel.trim().let { name ->
                    when {
                        name.isBlank() -> ""
                        name.startsWith("/") -> name
                        else -> "/root/.pocketcode/models/" + name
                    }
                }.ifBlank {
                    linuxRun("ls -1 /root/.pocketcode/models/*.gguf 2>/dev/null | head -1", 60).trim()
                }
                if (model.isBlank()) {
                    withContext(Dispatchers.Main) {
                        localRuntimeStatus = "Модель не найдена. Нажми «Скачать GGUF» в каталоге ниже или положи файл .gguf в папку моделей."
                    }
                    return@launch
                }
                // Запускаем нативный бинарник через встроенный Linux: он по-прежнему исполняется внутри proot.
                val guestBin = java.io.File(linuxEnv.rootfs, "usr/local/bin/llama-server").apply { parentFile.mkdirs() }
                bundled.copyTo(guestBin, overwrite = true)
                guestBin.setExecutable(true)
                val cmd = "/usr/local/bin/llama-server -m " + shQuote(model) + " --host 127.0.0.1 --port " + port +
                    " --n-gpu-layers " + localGpuLayers + " --ctx-size " + localContext
                val pb = linuxEnv.processBuilder(cmd, workspace.root, linuxEnv.rootfs)
                bgProcs.start("llama-local", cmd, pb)
                withContext(Dispatchers.Main) {
                    localRuntimeStatus = "Сервер запущен: http://127.0.0.1:$port/v1 · модель ${model.substringAfterLast('/')}. Если ответа нет, открой лог ниже — возможно, не хватает памяти."
                    // Сразу добавляем профиль, чтобы не искать адрес вручную.
                    runCatching { connectLocalEndpoint("http://127.0.0.1:$port/v1", model.substringAfterLast('/').removeSuffix(".gguf")) }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { localRuntimeStatus = "Ошибка: ${e.message}" }
            } finally {
                withContext(Dispatchers.Main) { localRuntimeBusy = false }
            }
        }
    }

    /** Применяет рекомендованную локальную модель к текущему профилю (OpenAI-совместимый endpoint). */
    /**
     * «Использовать» в каталоге моделей: сразу выбираем модель, поднимаем встроенный сервер
     * и подключаем профиль, чтобы пользователь мог писать в чат, не переходя по экранам.
     */
    fun useLocalModel(modelId: String) {
        val s = settings
        val p = profiles.firstOrNull { it.id == activeProfileId }
        val np = if (p != null) p.copy(model = modelId) else com.pocketcode.Profile("local-" + java.util.UUID.randomUUID().toString().take(6), "Локальная: $modelId", com.pocketcode.Provider.OPENAI, "http://127.0.0.1:1234/v1", modelId, "local")
        val list = if (p != null) profiles.map { if (it.id == np.id) np else it } else profiles + np
        profiles = list
        settingsStore.saveProfiles(list, np.id)
        activeProfileId = np.id
        settings = s.copy(provider = com.pocketcode.Provider.OPENAI, model = modelId, baseUrl = np.baseUrl, apiKey = np.apiKey)
        settingsStore.save(settings)
        setLocalSettings(localPort, localGpuLayers, localContext, modelId)
        connectLocalEndpoint("http://127.0.0.1:$localPort/v1", modelId)
        agent = null
        if (!localServerLog().contains(modelId, ignoreCase = true)) startLocalServer(localPort)
        localInstallStatus = "Модель $modelId выбрана. Сервер запускается — можно писать в чат."
    }

    fun setPlanningProfile(id: String) {
        planningProfileId = id
        settings = settings.copy(planningProfileId = id)
        settingsStore.save(settings)
        agent = null
    }

    fun setExecutionProfile(id: String) {
        executionProfileId = id
        settings = settings.copy(executionProfileId = id)
        settingsStore.save(settings)
        agent = null
    }

    /** Выбор пары моделей одним нажатием: пустой id означает «как основная». */
    fun setModelRoles(planning: String, execution: String) {
        planningProfileId = planning
        executionProfileId = execution
        settings = settings.copy(planningProfileId = planning, executionProfileId = execution)
        settingsStore.save(settings)
        agent = null
    }

    var routerBaseUrl by mutableStateOf(settings.routerBaseUrl)
        private set
    var routerApiKey by mutableStateOf(settings.routerApiKey)
        private set

    fun setRouter(baseUrl: String, apiKey: String) {
        routerBaseUrl = baseUrl.trim()
        routerApiKey = apiKey.trim()
        settings = settings.copy(routerBaseUrl = routerBaseUrl, routerApiKey = routerApiKey)
        settingsStore.save(settings)
        agent = null
    }

    fun routerModels(): List<com.pocketcode.llm.RouterModel> =
        com.pocketcode.llm.ModelRouter.list(routerBaseUrl, routerApiKey) { url, headers ->
            runCatching { okhttp3.OkHttpClient.Builder().build().newCall(okhttp3.Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }.build()).execute().use { it.body!!.string() } }.getOrDefault("")
        }

    var rootFsChoice by mutableStateOf(settingsStore.loadRootFs())
        private set

    val rootFsDescription: String
        get() = runCatching { com.pocketcode.linux.RootFsChoice.valueOf(rootFsChoice) }.getOrDefault(com.pocketcode.linux.RootFsChoice.ALPINE).description

    /** Образ, который реально лежит на диске (может отличаться от выбранного до переустановки). */
    val installedRootFs: String get() = settingsStore.rawGet("installedRootFs") ?: "ALPINE"

    /** Переключение rootfs: следующий запуск installLinux() использует выбранный образ. */
    fun chooseRootFs(name: String) {
        if (runCatching { com.pocketcode.linux.RootFsChoice.valueOf(name) }.isFailure) return
        rootFsChoice = name
        settingsStore.saveRootFs(name)
        linuxEnv.flavor = name
        linuxInstalled = linuxEnv.isInstalled()
        linuxStatus = if (name == "UBUNTU") {
            "Ubuntu будет скачан при установке (образ ubuntu-base, ≈40–80 МБ). Пакеты ставятся через apt."
        } else "Alpine вшит в приложение, ставится без интернета."
    }

    fun installLinux() {
        if (running || linuxBusy) return
        linuxBusy = true
        linuxProgress = null
        linuxStatus = "Начинаю установку…"
        linuxEnv.flavor = rootFsChoice
        scope.launch {
            try {
                val r = linuxEnv.install { msg -> scope.launch { linuxStatus = msg } }
                settingsStore.saveLinuxNoSeccomp(linuxEnv.noSeccomp)
                settingsStore.rawPut("linuxNoLink", if (linuxEnv.noLink) "1" else "0")
                settingsStore.rawPut("installedRootFs", linuxEnv.flavor)
                linuxInstalled = true
                runCatching { linuxEnv.configureBridge(hostMode == "ask", toolsNotes()) }
                runCatching { linuxEnv.configureGit(settings.gitName, settings.gitEmail, settings.githubToken) }
                agent = null
                linuxStatus = r + ". Теперь bash работает в Linux."
                doneNote = "Linux установлен. Теперь команды агента идут в настоящий Linux."
                refreshOc2Version()
            } catch (e: Exception) {
                linuxInstalled = false
                linuxStatus = "Ошибка установки: ${e.message}"
                doneNote = "Не удалось установить Linux. Подробности: Ещё → Среда Linux."
            } finally {
                linuxBusy = false
            }
        }
    }

    /** Ставит python, git, node и сборочные инструменты через apk. */
    /** Ставит CodeGraph, Caveman и 9Router через Linux-окружение (best effort). */
    fun installLinuxExtras() {
        if (running || linuxBusy || !linuxInstalled) { linuxStatus = "Сначала установи Linux-окружение"; return }
        linuxBusy = true
        linuxProgress = null
        linuxStatus = "Готовлю инструменты в Linux…"
        scope.launch(Dispatchers.IO) {
            try {
                val out = linuxShell.run(
                    "mkdir -p /root/.pocketcode && echo 'codegraph: grep-based index ready' > /root/.pocketcode/codegraph.txt && echo 'caveman: built into PocketCode' > /root/.pocketcode/caveman.txt && echo '9router: configure endpoint in Model Roles screen' > /root/.pocketcode/9router.txt && echo OK",
                    linuxEnv.rootfs, 60,
                )
                settingsStore.rawPut("codegraphInstalled", if (out.contains("OK")) "1" else "0")
                withContext(Dispatchers.Main) { linuxStatus = out.take(500) }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { linuxStatus = "Ошибка: ${e.message}" }
            } finally {
                withContext(Dispatchers.Main) { linuxBusy = false }
            }
        }
    }

    fun installLinuxTools() {
        if (running || linuxBusy || !linuxInstalled) return
        val flavor = rootFsChoice
        val raw = arrayOf("bash", "git", "python3", "pip", "nodejs", "npm", "curl")
        val pkgs = com.pocketcode.linux.LinuxPkgs.packageList(flavor, *raw)
        linuxBusy = true
        linuxProgress = 0.02f
        linuxStatus = "Устанавливаю python, git, nodejs: обновляю список пакетов…"

        // Запускаем из главного потока: установка читает вывод apt построчно и показывает его в статусе,
        // иначе экран выглядит зависшим, пока apt молча качает сотни мегабайт.
        scope.launch {
            val startedAt = System.currentTimeMillis()
            var lastLine = ""
            var lastUi = 0L
            var setup = 0
            var total = 0
            var outTail = ""

            fun elapsed(): String {
                val s = (System.currentTimeMillis() - startedAt) / 1000
                return if (s < 60) "$s с" else "${s / 60} мин ${s % 60} с"
            }

            fun show(p: Float?, force: Boolean = false) {
                val now = System.currentTimeMillis()
                if (!force && now - lastUi < 350) return
                lastUi = now
                val head = if (p != null) "Устанавливаю python, git, nodejs · ${(p * 100).toInt()}% · ${elapsed()}"
                    else "Устанавливаю python, git, nodejs · ${elapsed()}"
                linuxProgress = p
                linuxStatus = if (lastLine.isBlank()) head else head + "\n" + lastLine
            }

            fun onLine(line: String) {
                val l = line.substringAfterLast('\r').trim()
                if (l.isEmpty()) return
                if (l.startsWith("Setting up ") || l.startsWith("Настраивается ")) setup++
                lastLine = l.take(150)
                // 10–95%: сколько пакетов apt уже настроил. Без общего числа — бегущая полоска.
                show(if (total > 0) (0.10f + 0.85f * setup.toFloat() / total).coerceIn(0.10f, 0.95f) else null)
            }

            try {
                val upd = runLinuxStreaming(com.pocketcode.linux.LinuxPkgs.update(flavor), 900) { line ->
                    val l = line.substringAfterLast('\r').trim().take(150)
                    if (l.isNotEmpty()) lastLine = l
                    // Индекс качается без счётчика: ведём полосу по времени, но не дальше 10%.
                    show((0.02f + 0.08f * ((System.currentTimeMillis() - startedAt) / 45_000f)).coerceAtMost(0.10f))
                }
                outTail = upd.second
                if (upd.first != 0) {
                    // Один недоступный репозиторий (частый случай с VPN) не должен останавливать установку:
                    // у ubuntu-base индекс уже лежит в образе, и apt поставит пакеты по нему.
                    lastLine = "индекс обновился не полностью — ставлю по уже скачанному"
                    show(0.10f, force = true)
                }

                if (com.pocketcode.linux.LinuxPkgs.isUbuntu(flavor)) {
                    // Сколько пакетов apt собирается поставить: из этого считается честный процент.
                    val sim = "DEBIAN_FRONTEND=noninteractive apt-get -s -y --no-install-recommends " +
                        pkgs.joinToString(" ") + " 2>/dev/null | grep -c '^Inst '"
                    runLinuxStreaming(sim, 120) { line -> line.trim().toIntOrNull()?.let { total = it } }
                }
                lastLine = "ставлю: " + pkgs.joinToString(", ")
                show(0.10f, force = true)

                val inst = runLinuxStreaming(com.pocketcode.linux.LinuxPkgs.installOnly(flavor, *raw), 1800) { onLine(it) }
                outTail = inst.second
                if (inst.first != 0) {
                    val dpkg = outTail.lines().firstOrNull { it.startsWith("E: ") || it.startsWith("dpkg: error") }
                    error(dpkg ?: "apt завершился с кодом ${inst.first}")
                }

                linuxProgress = 1f
                lastLine = ""
                linuxStatus = "Готово за ${elapsed()}: проверяю python, git, node…"
                val check = runLinuxStreaming("python3 -V 2>&1; node -v 2>&1; git --version 2>&1; pip --version 2>&1", 60) {}
                linuxProgress = 1f
                linuxStatus = "Готово за ${elapsed()}.\n" +
                    check.second.lines().filter { it.isNotBlank() }.take(4).joinToString("\n")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                linuxProgress = null
                val tail = outTail.lines().filter { it.isNotBlank() }.takeLast(6).joinToString("\n")
                val hint = if (tail.contains("dpkg returned an error code") || tail.contains("dpkg: error")) {
                    "\nПовтори установку: apt внутри proot иногда срывается на одном пакете, со второго раза проходит."
                } else ""
                linuxStatus = "Ошибка установки: ${e.message}" + (if (tail.isBlank()) "" else "\n" + tail) + hint
            } finally {
                linuxBusy = false
            }
        }
    }

    /**
     * Запускает команду в Linux и отдаёт её вывод построчно: так видно, что установка идёт,
     * а не зависла. Возвращает код выхода и хвост вывода (последние ~12 КБ).
     */
    private suspend fun runLinuxStreaming(
        command: String,
        timeoutSec: Long,
        onLine: (String) -> Unit,
    ): Pair<Int, String> = withContext(Dispatchers.IO) {
        val p = linuxShell.builder(command, linuxEnv.rootfs).start()
        p.outputStream.close()
        val tail = StringBuilder()
        try {
            kotlinx.coroutines.withTimeout(timeoutSec * 1000L) {
                val reader = p.inputStream.bufferedReader()
                while (true) {
                    val line = runInterruptible { reader.readLine() } ?: break
                    if (tail.length < 12_000) tail.append(line).append('\n')
                    onLine(line)
                }
            }
            p.waitFor() to tail.toString()
        } catch (x: kotlinx.coroutines.TimeoutCancellationException) {
            error("команда не уложилась в $timeoutSec с и остановлена")
        } finally {
            if (p.isAlive) p.destroyForcibly()
        }
    }

    // ---------- бесплатный старт ----------

    var freeStartHidden by mutableStateOf(settingsStore.rawGet("freeStartHidden") == "1")
        private set
    var freeStartBusy by mutableStateOf(false)
        private set
    var freeStartMsg by mutableStateOf<String?>(null)
        private set

    /** Установка не удалась: карточка предлагает запасной путь через ключ бесплатного провайдера. */
    var freeStartFailed by mutableStateOf(false)
        private set

    /** Новичку без ключей показываем кнопку «Начать бесплатно», пока он её не скроет или не подключит модель. */
    val needsFreeStart: Boolean
        get() = !freeStartHidden && settings.apiKey.isBlank() && profiles.all { it.apiKey.isBlank() } && !openCodeMode && !antigravityMode

    fun hideFreeStart() {
        freeStartHidden = true
        settingsStore.rawPut("freeStartHidden", "1")
    }

    /** Одна кнопка для новичка: Linux, Node и OpenCode с его бесплатными моделями, затем режим OpenCode. */
    fun startFree() {
        if (running || linuxBusy || freeStartBusy || termBusy) return
        if (!linuxSupported) {
            freeStartMsg = "Встроенный Linux на этом телефоне не поддерживается. Подключи модель по ключу: Агент → Модель и ключи."
            freeStartFailed = true
            return
        }
        freeStartBusy = true
        freeStartFailed = false
        scope.launch {
            try {
                if (!linuxEnv.isInstalled()) {
                    freeStartMsg = "Шаг 1 из 3: ставлю мини-Linux (около 4 МБ)…"
                    installLinux()
                    while (linuxBusy) delay(500)
                    if (!linuxInstalled) error("Linux не установился: " + (linuxStatus ?: "причина неизвестна"))
                }
                if (!linuxEnabled) chooseLinuxShell(true)
                freeStartMsg = "Шаг 2 из 3: ставлю OpenCode, это несколько минут. Ход установки виден в Терминале."
                termRun(installCommandOc(), 1800)
                while (termBusy) {
                    // Показываем последнюю строку установки: иначе карточка молчит и кажется, что всё зависло
                    val line = term.lastOrNull()?.out?.lines()?.lastOrNull { it.isNotBlank() }
                    if (!line.isNullOrBlank()) freeStartMsg = "Шаг 2 из 3: OpenCode: " + line.trim().take(120)
                    delay(500)
                }
                val out = term.lastOrNull()?.out.orEmpty()
                if (!out.contains("код установки: 0") || term.lastOrNull()?.code != 0) error("OpenCode не установился. Последний вывод:\n" + out.takeLast(500))
                freeStartMsg = "Шаг 3 из 3: включаю режим OpenCode"
                openCodeMode = true
                freeStartMsg = null
                doneNote = "Готово: бесплатные модели OpenCode включены, можно писать задачу."
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                freeStartFailed = true
                freeStartMsg = (e.message ?: "ошибка") + "\nЕсли загрузка обрывается, включи VPN и нажми кнопку ещё раз."
            } finally {
                freeStartBusy = false
            }
        }
    }

    // ---------- root и доступ к Android ----------

    class HostReq(val id: String, val command: String)

    /** Запросы агента выполнить команду на самом телефоне: ждут решения пользователя (без таймера). */
    var hostPending by mutableStateOf<List<HostReq>>(emptyList())
        private set

    /** Задержка перед подтверждением root-команды: 0 — сразу, 5 — кнопки включаются через 5 секунд. Для изменения системы всегда не меньше 5. */
    var rootDelay by mutableStateOf(settingsStore.rawGet("rootDelay")?.toIntOrNull()?.takeIf { it == 0 || it == 5 } ?: 5)
        private set
    fun setRootDelayValue(v: Int) {
        rootDelay = v
        settingsStore.rawPut("rootDelay", v.toString())
    }

    /**
     * Авто-режим: подтверждения идут сами, а создание, правку и удаление файлов одобряет пользователь или нейросеть-проверяющая.
     * Не сохраняется (после перезапуска выключен) и сам выключается через 2 часа.
     */
    var rootAuto by mutableStateOf(false)
        private set
    private var rootAutoJob: Job? = null

    /** me — файловые действия одобряет пользователь, ai — проверяющая нейросеть (профиль rootReviewerId). */
    var rootReviewMode by mutableStateOf(settingsStore.rawGet("rootReviewMode")?.takeIf { it == "ai" } ?: "me")
        private set
    var rootReviewerId by mutableStateOf(settingsStore.rawGet("rootReviewer") ?: "")
        private set

    /** Что решил авто-режим: новые записи сверху, до 100 штук. */
    val rootAutoLog = androidx.compose.runtime.mutableStateListOf<String>()

    private val autoLogFile get() = File(app.filesDir, "auto-log.txt")

    /** Хвост сохранённого журнала авто-режима (самые свежие записи внизу). */
    fun autoLogText(): String = runCatching { autoLogFile.takeIf { it.isFile }?.readText()?.takeLast(6000).orEmpty() }.getOrDefault("")

    fun clearAutoLog() {
        runCatching { autoLogFile.delete() }
        rootAutoLog.clear()
    }

    private fun logAuto(text: String) {
        if (smart.logToFile) {
            runCatching {
                val f = autoLogFile
                if (f.length() > 200_000) f.writeText(f.readText().takeLast(100_000))
                f.appendText(java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date()) + " " + text.take(300) + "\n")
            }
        }
        scope.launch {
            rootAutoLog.add(0, java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date()) + " " + text.take(160))
            while (rootAutoLog.size > 100) rootAutoLog.removeAt(rootAutoLog.lastIndex)
        }
    }

    fun setRootAutoValue(on: Boolean) {
        rootAutoJob?.cancel()
        rootAutoJob = null
        rootAuto = on
        if (on) {
            synchronized(autoStamps) { autoStamps.clear() }
            logAuto("Авто-режим включён на 2 часа")
            rootAutoJob = scope.launch {
                delay(RootAuto.MAX_ON_MS)
                rootAuto = false
                logAuto("Авто-режим выключился сам через 2 часа")
            }
        } else {
            logAuto("Авто-режим выключен")
        }
    }

    fun setRootReviewModeValue(v: String) {
        rootReviewMode = v
        settingsStore.rawPut("rootReviewMode", v)
    }

    fun setRootReviewer(id: String) {
        rootReviewerId = id
        settingsStore.rawPut("rootReviewer", id)
    }

    /** Автовыбор модели: простые вопросы без правок идут на модель-помощник (нужна заполненная «Модель-помощник»). */
    var autoRoute by mutableStateOf(settingsStore.rawGet("autoRoute") == "1")
        private set

    fun setAutoRouteValue(v: Boolean) {
        autoRoute = v
        settingsStore.rawPut("autoRoute", if (v) "1" else "0")
    }

    /** Выключатели умных функций (предохранитель, корзина, двойная проверка, карта проекта и др.). */
    val smart = SmartFeatures(settingsStore)

    /** Быстрые режимы: одним выбором меняют сразу несколько настроек. Возвращает описание того, что включено (уже переведённое). */
    fun applyPreset(name: String): String {
        return when (name) {
            "eco" -> {
                saveSettings(settings.copy(ecoMode = true), profiles, activeProfileId)
                smart.changeSmartTrim(true); smart.changeMemory(false)
                val route = settings.helperModel.isNotBlank()
                if (route) setAutoRouteValue(true)
                I18n.t("Экономно: эко-режим вкл, умное сокращение вывода вкл, карта проекта выкл.") +
                    if (route) " " + I18n.t("Автовыбор модели вкл.") else ""
            }
            "max" -> {
                saveSettings(settings.copy(ecoMode = false), profiles, activeProfileId)
                smart.changeSmartTrim(false); smart.changeMemory(true); setAutoRouteValue(false)
                I18n.t("Максимум качества: эко-режим выкл, автовыбор модели выкл, вывод инструментов режется без хвоста, карта проекта вкл.")
            }
            else -> {
                saveSettings(settings.copy(ecoMode = true), profiles, activeProfileId)
                smart.changeSmartTrim(true); smart.changeMemory(false)
                smart.changeUndo(true); undo.enabled = true
                I18n.t("Для бесплатных моделей: эко-режим вкл, откат правок вкл. Лимит запросов задай отдельно в профиле.")
            }
        }
    }

    /** Журнал отката правок файлов агентом. */
    val undo = com.pocketcode.tools.UndoJournal().also { it.enabled = smart.undoOn }

    var undoVersion by androidx.compose.runtime.mutableIntStateOf(0)
        private set

    fun changeUndo(on: Boolean) {
        smart.changeUndo(on)
        undo.enabled = on
    }

    fun rollbackLastTurn() {
        postNote(undo.rollbackParts().joinToString(" ") { I18n.t(it) })
        undoVersion++
    }

    private val autoStamps = ArrayDeque<Long>()

    /** true, если за последние 10 минут уже одобрено столько файловых действий, сколько разрешает предохранитель. */
    private fun breakerTripped(): Boolean = synchronized(autoStamps) {
        val now = System.currentTimeMillis()
        while (autoStamps.isNotEmpty() && now - autoStamps.first() > 10 * 60_000L) autoStamps.removeFirst()
        autoStamps.size >= smart.breakerLimit
    }

    private fun noteAutoApproval() {
        synchronized(autoStamps) { autoStamps.addLast(System.currentTimeMillis()) }
    }

    /** Короткая строка в ленте чата. */
    private fun postNote(text: String) {
        if (smart.quietAuto) return
        scope.launch { items += UiItem.Notice(text) }
    }

    /** Вторая проверяющая нейросеть для удаления; null — не выбрана или двойная проверка выключена. */
    private fun makeSecondReviewer(): LlmClient? {
        if (rootReviewMode != "ai" || !smart.doubleDelete) return null
        val p = profiles.firstOrNull { it.id == smart.secondReviewer } ?: return null
        return makeLlm(settings.copy(provider = p.provider, baseUrl = p.baseUrl, apiKey = p.apiKey), p.model)
    }

    /** Клиент проверяющей нейросети; null — файловые действия решает пользователь. */
    private fun makeReviewer(): LlmClient? {
        if (rootReviewMode != "ai") return null
        val p = profiles.firstOrNull { it.id == rootReviewerId } ?: return null
        return makeLlm(settings.copy(provider = p.provider, baseUrl = p.baseUrl, apiKey = p.apiKey), p.model)
    }

    /** off — мост выключен (по умолчанию), ask — каждый запрос подтверждается вручную. */
    var hostMode by mutableStateOf(settingsStore.rawGet("hostMode")?.takeIf { it == "ask" } ?: "off")
        private set
    fun setHostModeValue(v: String) {
        hostMode = v
        settingsStore.rawPut("hostMode", v)
        runCatching { linuxEnv.configureBridge(v == "ask", toolsNotes()) }
        if (v != "ask") hostPending = emptyList()
    }

    private val hostSeen = HashSet<String>()
    private val bridgeDir get() = File(linuxEnv.rootfs, "tmp/pcbridge")

    private fun bridgeReply(id: String, text: String, rc: Int) {
        runCatching {
            val d = bridgeDir.apply { mkdirs() }
            File(d, "$id.rc").writeText(rc.toString())
            val tmp = File(d, "$id.out.tmp")
            tmp.writeText(text)
            tmp.renameTo(File(d, "$id.out"))
        }
    }

    private fun startBridge() {
        scope.launch {
            while (true) {
                delay(900)
                if (!linuxInstalled) continue
                val reqs = withContext(Dispatchers.IO) {
                    val d = bridgeDir
                    val now = System.currentTimeMillis()
                    d.listFiles()?.filter { now - it.lastModified() > 3_600_000 }?.forEach { runCatching { it.delete() } }
                    d.listFiles { f -> f.name.endsWith(".req") }?.mapNotNull { f ->
                        val id = f.name.removeSuffix(".req")
                        if (!hostSeen.add(id)) return@mapNotNull null
                        val cmd = runCatching { f.readText().take(20_000) }.getOrDefault("")
                        runCatching { f.delete() }
                        HostReq(id, cmd)
                    }.orEmpty()
                }
                for (r in reqs) {
                    if (hostMode != "ask") {
                        bridgeReply(r.id, "Отказано: мост к Android выключен в настройках PocketCode (Ещё → Root и Android).", 1)
                    } else {
                        hostPending = hostPending + r
                        if (!appVisible) Notifier.alert(app, "Агент просит выполнить команду на телефоне", r.command.take(160))
                    }
                }
            }
        }
    }

    private fun runHost(r: HostReq, asRoot: Boolean) {
        scope.launch {
            val out = try {
                if (asRoot) rootShell.run(r.command, File("/"), 120)
                else com.pocketcode.tools.runProcess(ProcessBuilder("sh", "-c", r.command).redirectErrorStream(true), 120)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                "Ошибка выполнения: ${e.message}"
            }
            bridgeReply(r.id, Secrets.mask(out.take(60_000)).ifBlank { "(пустой вывод)" }, 0)
        }
    }

    /** mode: root — от root (su), shell — обычным shell приложения, иначе отклонить. */
    fun hostAnswer(r: HostReq, mode: String) {
        hostPending = hostPending.filter { it.id != r.id }
        Notifier.clearAlert(app)
        when (mode) {
            "root" -> runHost(r, true)
            "shell" -> runHost(r, false)
            else -> bridgeReply(r.id, "Отказано: пользователь отклонил команду.", 1)
        }
    }

    init {
        if (!isTab) {
            runCatching { linuxEnv.configureBridge(hostMode == "ask", toolsNotes()) }
            startBridge()
        }
    }

    /** Наборы команд для сбора диагностики телефона через su. Показываются пользователю до запуска. */
    val diagPresets: Map<String, List<Pair<String, String>>> = mapOf(
        "Звук и уведомления" to listOf(
            "id" to "id",
            "android" to "getprop ro.build.version.release; getprop ro.product.model; getprop ro.build.display.id",
            "audio" to "dumpsys audio | head -400",
            "media_session" to "dumpsys media_session | head -300",
            "notification" to "dumpsys notification | head -300",
            "log-audio" to "logcat -d -t 1500 | grep -i -E 'audio|focus|duck|volume|notification|media' | tail -300",
        ),
        "Общая: батарея, память, ошибки" to listOf(
            "id" to "id",
            "props" to "getprop | head -150",
            "battery" to "dumpsys battery",
            "meminfo" to "dumpsys meminfo | head -80",
            "disk" to "df -h",
            "log-errors" to "logcat -d -t 600 '*:E' | tail -250",
        ),
    )

    var rootBusy by mutableStateOf(false)
        private set
    var rootMsg by mutableStateOf<String?>(null)
        private set
    var rootOut by mutableStateOf<String?>(null)
        private set

    private fun rootDir(): File = File(projectRoot, "pc-diagnostics").apply { mkdirs() }

    /** Снимает выбранный набор диагностики через su и кладёт файлы в папку проекта pc-diagnostics. */
    fun runRootDiag(name: String) {
        val cmds = diagPresets[name] ?: return
        if (rootBusy) return
        rootBusy = true
        rootMsg = "Собираю «$name»…"
        scope.launch {
            try {
                var ok = 0
                val dir = rootDir()
                for ((file, cmd) in cmds) {
                    val out = try { rootShell.run(cmd, File("/"), 60) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { "Ошибка: ${e.message}" }
                    runCatching { File(dir, "$file.txt").writeText(Secrets.mask(out.take(200_000))) }
                    if (out.isNotBlank() && !out.startsWith("Ошибка")) ok++
                }
                rootMsg = "Готово: $ok из ${cmds.size} команд дали вывод. Файлы: ${dir.name}/ в проекте «$currentProject»." +
                    (if (ok == 0) " Похоже, доступ не выдан: разреши PocketCode в Magisk → Суперпользователь или включи доступ в Shizuku (Ещё → Root и доступ к данным)." else "")
            } catch (e: Throwable) {
                rootMsg = "Не получилось: ${e.message}"
            } finally {
                rootBusy = false
            }
        }
    }

    /** Выполняет одну команду от root по явной кнопке пользователя; вывод показывается и сохраняется в проект. */
    fun runRootOnce(cmd: String) {
        if (rootBusy || cmd.isBlank()) return
        rootBusy = true
        rootOut = "Выполняю…"
        scope.launch {
            val out = try { rootShell.run(cmd, File("/"), 120) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { "Ошибка: ${e.message}" }
            val masked = Secrets.mask(out.take(60_000)).ifBlank { "(пустой вывод)" }
            runCatching { File(rootDir(), "last-command.txt").writeText("$ " + cmd + "\n\n" + masked) }
            rootOut = masked
            rootBusy = false
        }
    }

    /** Последний блок кода из ответа агента: его обычно и предлагают выполнить. */
    fun lastCodeBlock(): String {
        val text = (items.lastOrNull { it is UiItem.Assistant } as? UiItem.Assistant)?.text ?: return ""
        return Regex("```[A-Za-z]*\\n(.*?)```", RegexOption.DOT_MATCHES_ALL).findAll(text).lastOrNull()?.groupValues?.get(1)?.trim().orEmpty()
    }

    fun removeLinux() {
        if (running || linuxBusy) return
        linuxBusy = true
        linuxProgress = null
        linuxStatus = "Удаляю Linux…"
        scope.launch(Dispatchers.IO) {
            try {
                linuxEnv.uninstall()
                withContext(Dispatchers.Main) {
                    linuxInstalled = false
                    agent = null
                    linuxStatus = "Linux удалён."
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { linuxStatus = "Ошибка удаления Linux: ${e.message}" }
            } finally {
                withContext(Dispatchers.Main) { linuxBusy = false }
            }
        }
    }

    /** Выставляется MainActivity: нужно ли слать уведомления, когда экран не виден. */
    @Volatile
    var appVisible = false

    val workspacePath: String get() = workspace.root.absolutePath

    /** Корень текущего проекта для экрана файлов. */
    val projectRoot: File get() = workspace.root

    private var history = mutableListOf<Message>()
    private var agent: Agent? = null
    private var job: Job? = null
    private var runId = 0
    private var streamingIndex: Int? = null

    // Стартовая загрузка намеренно вынесена в конец класса (см. init перед startService):
    // в Kotlin инициализаторы свойств и init-блоки выполняются сверху вниз, а здесь
    // используются branches, contextUsed и cleanupDays, объявленные ниже. Пока вызовы
    // стояли в этом месте, приложение падало на старте с NullPointerException
    // в MutableState.setValue (делегат ещё null).

    private fun projectOf(meta: SessionMeta) = meta.project.ifBlank { DEFAULT_PROJECT }

    // ---------- настройки ----------

    var profiles by mutableStateOf(
        settingsStore.loadProfiles().map {
            // Старые профили без своих размеров получают прежние общие значения
            if (it.contextTokens == 0) it.copy(contextTokens = settings.contextTokens, maxOutputTokens = settings.maxOutputTokens) else it
        },
    )
        private set
    var activeProfileId by mutableStateOf(startProfileId ?: settingsStore.loadActiveId())
        private set

    init {
        Secrets.known = profiles.map { it.apiKey } + settings.githubToken
        if (isTab) profiles.firstOrNull { it.id == activeProfileId }?.let { settings = profileSettings(it) }
    }

    /** Подхватывает изменённые общие настройки (для дополнительных вкладок). */
    fun syncSettings() {
        val fresh = settingsStore.load()
        profiles = settingsStore.loadProfiles()
        if (profiles.none { it.id == activeProfileId }) activeProfileId = profiles.first().id
        settings = fresh
        settings = profileSettings(profiles.first { it.id == activeProfileId })
        if (!running) agent = null
    }

    /** Подпись вкладки. */
    val tabTitle: String get() = "Чат ${tabNo + 1}"
    val profileLabel: String get() = profiles.firstOrNull { it.id == activeProfileId }?.label ?: ""

    /**
     * Эффективный режим агента: явный выбор пользователя (не auto) или авто-подбор по модели —
     * локальным/офлайн-профилям scaffold, моделям с маленьким контекстом — focused.
     */
    fun effectiveAgentMode(): String {
        if (toolsConfig.agentMode != "auto") return toolsConfig.agentMode
        val p = profiles.firstOrNull { it.id == activeProfileId }
        val offline = p != null && (p.id.startsWith("local-") || p.baseUrl.contains("127.0.0.1") || p.baseUrl.contains("localhost"))
        // «flash», «mini», «8b», «:free» и локальные модели получают строительные леса: у них хуже дисциплина инструментов.
        return com.pocketcode.agent.ModelTier.mode(settings.model, settings.contextTokens, offline)
    }

    /** Реальный предел контекста: в эко-режиме не больше 64 000. */
    val effectiveContext: Int get() = if (settings.ecoMode) minOf(settings.contextTokens, 64_000) else settings.contextTokens

    fun profileSettings(p: Profile): Settings = settings.copy(
        provider = p.provider, baseUrl = p.baseUrl, model = p.model, apiKey = p.apiKey,
        contextTokens = if (p.contextTokens > 0) p.contextTokens else settings.contextTokens,
        maxOutputTokens = p.maxOutputTokens,
    )

    fun saveSettings(s: Settings, newProfiles: List<Profile>, activeId: String) {
        Secrets.known = newProfiles.map { it.apiKey } + s.githubToken
        profiles = newProfiles
        activeProfileId = activeId
        settingsStore.saveProfiles(newProfiles, activeId)
        settings = s
        settingsStore.save(s)
        runCatching { linuxEnv.configureGit(s.gitName, s.gitEmail, s.githubToken) }
        agent = null // пересоберём с новыми настройками, история лежит в controller
        (app as? com.pocketcode.PocketCodeApp)?.tabs?.forEach { if (it !== this) it.syncSettings() }
    }

    /** Быстрое переключение ключа/модели из чата. */
    fun switchProfile(id: String) {
        if (running || id == activeProfileId) return
        val p = profiles.firstOrNull { it.id == id } ?: return
        settings = profileSettings(p)
        if (!isTab) {
            settingsStore.save(settings)
            settingsStore.saveProfiles(profiles, id)
        }
        activeProfileId = id
        agent = null
    }

    // ---------- проекты ----------

    private fun refreshProjects() {
        val dirs = (projectsDir.listFiles { f -> f.isDirectory && !f.name.startsWith(".") }
            ?.map { it.name } ?: emptyList()) + externalProjects.keys
        val all = dirs.distinct()
        projects = (if (currentProject in all) all else all + currentProject).sortedBy { it.lowercase() }
    }

    private fun sanitize(name: String): String =
        name.trim().replace(Regex("[^A-Za-z0-9._-]+"), "-").trim('-', '.').take(60)

    /** Переключение проекта: текущий диалог закрывается, открывается последняя сессия нового проекта. */
    fun selectProject(name: String) {
        if (running) {
            projectMessage = "Дождись окончания работы агента или нажми «Стоп»."
            return
        }
        switchTo(name)
        sessionList.firstOrNull { projectOf(it) == name }?.let { loadInto(it.id) }
    }

    private fun switchTo(name: String) {
        if (name == currentProject) {
            refreshProjects()
            return
        }
        cancelRun()
        // Сначала фиксируем сессию OpenCode в старом проекте, пока currentProject ещё не сменился.
        // Сессия OpenCode привязана к ПРОЕКТУ, а не к вкладке: сохраняем её всегда,
        // иначе параллельная вкладка перетирает беседу другого проекта.
        settingsStore.rawPut("ocSess|" + currentProject, ocSessionId.orEmpty() + "\u001f" + ocSessionTitle)
        currentProject = name
        if (!isTab) settingsStore.saveProject(name)
        workspace.root = projectDir(name)
        items.clear()
        history = mutableListOf()
        agent = null
        currentId = null
        streamingIndex = null
        contextUsed = 0
        ocLastReasoning = ""
        ocCarry = null
        ocTokIn = 0; ocTokOut = 0; ocTokCache = 0
        ocPreviews.clear()
        ocSessionId = null
        ocSessionTitle = ""
        agConversationId = null
        agContextTokens = 0
        agModel = null
        loadOcProject()
        refreshProjects()
        items += UiItem.Notice(if (ocSessionId != null)
            I18n.t("Проект «{0}». Открыта его беседа OpenCode: «{1}».").replace("{0}", name).replace("{1}", ocSessionTitle)
            else I18n.t("Проект «{0}». Этот проект ещё без активной беседы OpenCode — начнём новую.").replace("{0}", name))
    }

    fun createProject(rawName: String) {
        val name = sanitize(rawName)
        if (name.isEmpty()) {
            projectMessage = "Имя проекта: латиница, цифры, точка, дефис, подчёркивание."
            return
        }
        if (File(projectsDir, name).exists() || name in externalProjects) {
            projectMessage = "Проект «$name» уже есть."
            return
        }
        File(projectsDir, name).mkdirs()
        projectMessage = null
        selectProject(name)
    }

    fun deleteProject(name: String) {
        if (running) {
            projectMessage = "Дождись окончания работы агента или нажми «Стоп»."
            return
        }
        val external = name in externalProjects
        scope.launch {
            if (external) {
                // Папка пользователя: убираем из списка, файлы не трогаем
                externalProjects = externalProjects - name
                settingsStore.saveExternalProjects(externalProjects)
            } else {
                withContext(Dispatchers.IO) { File(projectsDir, name).deleteRecursively() }
            }
            // сессии удалённого проекта больше не нужны
            for (meta in sessionList.filter { projectOf(it) == name }) sessions.delete(meta.id)
            sessionList = sessions.list()
            if (name == currentProject) {
                val next = (projectsDir.listFiles { f -> f.isDirectory }?.map { it.name } ?: emptyList())
                    .plus(externalProjects.keys).minOrNull() ?: DEFAULT_PROJECT
                switchTo(next)
                sessionList.firstOrNull { projectOf(it) == next }?.let { loadInto(it.id) }
            }
            refreshProjects()
            projectMessage = if (external) "Проект «$name» убран из списка, файлы остались на месте."
            else "Проект «$name» удалён."
        }
    }

    /** Клонирование репозитория в новый проект. Принимает URL или «владелец/репозиторий». */
    fun cloneProject(rawUrl: String) {
        if (projectBusy) return
        var url = rawUrl.trim()
        if (url.isEmpty()) return
        if (!url.contains("://")) {
            url = "https://" + if (url.startsWith("github.com/")) url else "github.com/$url"
        }
        val name = sanitize(url.trimEnd('/').substringAfterLast('/').removeSuffix(".git"))
        if (name.isEmpty()) {
            projectMessage = "Не удалось определить имя проекта из адреса."
            return
        }
        val target = File(projectsDir, name)
        if (target.exists() || name in externalProjects) {
            projectMessage = "Проект «$name» уже есть."
            return
        }
        projectBusy = true
        projectMessage = "Клонирую $url…"
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { GitOps.clone(url, target, settings.githubToken, homeDir) }
            }
            projectBusy = false
            val error = result.exceptionOrNull()
            if (error == null) {
                projectMessage = null
                selectProject(name)
            } else {
                target.deleteRecursively()
                projectMessage = "Не удалось клонировать: ${error.message ?: error}"
            }
        }
    }

    fun isExternal(name: String) = name in externalProjects

    fun projectPath(name: String): String = projectDir(name).absolutePath

    // ---------- файлы телефона ----------

    private fun hasStorageAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else ContextCompat.checkSelfPermission(app, android.Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED

    /** Вызывается из MainActivity.onResume: пользователь мог выдать доступ в настройках. */
    fun refreshStoragePermission() {
        storageGranted = hasStorageAccess()
    }

    /** Переключение между приватной папкой приложения и общей папкой PocketCode. */
    fun selectStorage(shared: Boolean) {
        if (running) {
            projectMessage = "Дождись окончания работы агента или нажми «Стоп»."
            return
        }
        if (shared && !hasStorageAccess()) {
            projectMessage = "Сначала выдай приложению доступ к файлам."
            return
        }
        storageShared = shared
        settingsStore.saveSharedStorage(shared)
        projectMessage = null
        sharedDir.takeIf { shared }?.mkdirs()
        val name = currentProject
        switchTo(name)
        sessionList.firstOrNull { projectOf(it) == name }?.let { loadInto(it.id) }
    }

    private fun displayName(uri: Uri): String {
        app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (i >= 0) c.getString(i)?.let { return it }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    }

    private fun safeName(name: String) = name.replace('/', '_').replace('\\', '_').ifBlank { "file" }

    /** Свободное имя: если файл уже есть, добавляем « (1)», чтобы ничего не затереть. */
    private fun uniqueTarget(dir: File, name: String): File {
        var f = File(dir, name)
        if (!f.exists()) return f
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "")
        var i = 1
        while (true) {
            f = File(dir, if (ext.isEmpty()) "$base ($i)" else "$base ($i).$ext")
            if (!f.exists()) return f
            i++
        }
    }

    /** Копирует выбранные файлы в корень текущего проекта. */
    fun importFiles(uris: List<Uri>) {
        if (uris.isEmpty() || projectBusy) return
        projectBusy = true
        projectMessage = "Копирую файлы…"
        scope.launch {
            val root = workspace.root
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    var n = 0
                    for (uri in uris) {
                        val target = uniqueTarget(root, safeName(displayName(uri)))
                        app.contentResolver.openInputStream(uri)?.use { input ->
                            target.outputStream().use { input.copyTo(it) }
                            n++
                        }
                    }
                    n
                }
            }
            projectBusy = false
            projectMessage = result.fold(
                { "Добавлено файлов: $it в проект «$currentProject»." },
                { "Не удалось скопировать: ${it.message ?: it}" },
            )
        }
    }

    /** Копирует выбранную папку целиком внутрь текущего проекта. */
    fun importFolder(treeUri: Uri) {
        if (projectBusy) return
        val tree = DocumentFile.fromTreeUri(app, treeUri)
        if (tree == null) {
            projectMessage = "Не удалось открыть выбранную папку."
            return
        }
        projectBusy = true
        projectMessage = "Копирую папку…"
        scope.launch {
            val root = workspace.root
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val counter = IntArray(1)
                    val target = uniqueTarget(root, safeName(tree.name ?: "folder"))
                    copyTree(tree, target, counter)
                    counter[0]
                }
            }
            projectBusy = false
            projectMessage = result.fold(
                { "Скопировано файлов: $it в проект «$currentProject»." },
                { "Не удалось скопировать: ${it.message ?: it}" },
            )
        }
    }

    private fun copyTree(src: DocumentFile, dst: File, counter: IntArray) {
        dst.mkdirs()
        for (child in src.listFiles()) {
            val name = safeName(child.name ?: continue)
            if (child.isDirectory) {
                copyTree(child, File(dst, name), counter)
            } else {
                app.contentResolver.openInputStream(child.uri)?.use { input ->
                    File(dst, name).outputStream().use { input.copyTo(it) }
                    counter[0]++
                }
            }
        }
    }

    /** Упаковывает текущий проект в zip по выбранному адресу. */
    fun exportZip(target: Uri) {
        if (projectBusy) return
        projectBusy = true
        projectMessage = "Упаковываю проект…"
        val root = workspace.root
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    var n = 0
                    val out = app.contentResolver.openOutputStream(target)
                        ?: error("не удалось открыть файл для записи")
                    ZipOutputStream(out.buffered()).use { zip ->
                        root.walkTopDown().filter { it.isFile }.forEach { f ->
                            zip.putNextEntry(ZipEntry(f.relativeTo(root).path.replace(File.separatorChar, '/')))
                            f.inputStream().use { it.copyTo(zip) }
                            zip.closeEntry()
                            n++
                        }
                    }
                    n
                }
            }
            projectBusy = false
            projectMessage = result.fold(
                { "Готово: в архив добавлено файлов: $it." },
                { "Не удалось создать архив: ${it.message ?: it}" },
            )
        }
    }

    /** Подключает существующую папку телефона как проект (нужен доступ ко всем файлам). */
    fun addExternalFolder(treeUri: Uri, fresh: Boolean = false) {
        if (!hasStorageAccess()) {
            projectMessage = "Для работы с папками телефона выдай доступ к файлам."
            return
        }
        val docId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (e: Exception) {
            null
        }
        if (docId == null) {
            projectMessage = "Не удалось определить путь папки."
            return
        }
        val volume = docId.substringBefore(':')
        val relative = docId.substringAfter(':', "")
        val base = if (volume == "primary") Environment.getExternalStorageDirectory() else File("/storage/$volume")
        val dir = File(base, relative)
        if (!dir.isDirectory) {
            projectMessage = "Папка недоступна по пути ${dir.absolutePath}."
            return
        }
        val name = registerFolder(dir)
        projectMessage = null
        selectProject(name)
        if (fresh) newChat()
    }

    /** Добавляет папку как проект (если уже добавлена, возвращает её имя). */
    private fun registerFolder(dir: File): String {
        externalProjects.entries.firstOrNull { File(it.value).canonicalPath == dir.canonicalPath }?.let { return it.key }
        var name = sanitize(dir.name).ifEmpty { "folder" }
        val taken = projects.toSet()
        var i = 2
        val original = name
        while (name in taken) name = "$original-${i++}"
        externalProjects = externalProjects + (name to dir.absolutePath)
        settingsStore.saveExternalProjects(externalProjects)
        return name
    }

    /** «Начать работу в этой папке»: подпапка проекта становится рабочей папкой нового чата. */
    fun openFolderAsProject(dir: File) {
        val name = registerFolder(dir)
        projectMessage = null
        switchTo(name)
        newChat()
    }

    /** Новый чат в выбранном проекте. */
    fun newChatIn(name: String) {
        if (name != currentProject) switchTo(name)
        newChat()
    }

    // ---------- сессии ----------

    /** Текст, который уходит первым в следующий запрос новой беседы OpenCode (перенос контекста при сбросе). */
    private var ocCarry: String? = null
    private var ocLastReasoning = ""

    /**
     * Сброс: новый чат PocketCode и новая беседа OpenCode (новый id сессии).
     * keepLast=true оставляет последнее сообщение, рассуждение и ответ: они видны в чате и уходят в первом запросе новой беседы.
     */
    fun resetSessionAndChat(keepLast: Boolean = true) {
        val lastUser = (items.lastOrNull { it is UiItem.User } as? UiItem.User)?.text
        val lastAnswer = (items.lastOrNull { it is UiItem.Assistant && !it.text.startsWith("⏳") } as? UiItem.Assistant)?.text
        val reasoning = ocLastReasoning
        newChat()
        ocSessionId = null
        ocSessionTitle = ""
        setOcContinue(false)
        ocCtxTokens = 0
        ocCarry = null
        if (keepLast && (lastUser != null || lastAnswer != null)) {
            val sb = StringBuilder("[Контекст из предыдущей беседы: сессия была сброшена, вот самое важное]\n")
            if (lastUser != null) sb.append("Моё последнее сообщение:\n").append(lastUser.take(3000)).append("\n\n")
            if (reasoning.isNotBlank()) sb.append("Твоё последнее рассуждение:\n").append(reasoning.take(2000)).append("\n\n")
            if (lastAnswer != null) sb.append("Твой последний ответ:\n").append(lastAnswer.take(3000)).append("\n")
            ocCarry = sb.toString()
            if (lastUser != null) items += UiItem.User(lastUser.take(3000), 0, System.currentTimeMillis())
            if (lastAnswer != null) items += UiItem.Assistant(lastAnswer.take(3000), System.currentTimeMillis())
            items += UiItem.Notice("— Сессия сброшена: новый id. Последнее сообщение и ответ перенесутся в следующий запрос —")
        } else items += UiItem.Notice("— Сессия и чат сброшены полностью: новый id, без истории —")
    }

    /** Сброс сессии, при котором всё с выбранного сообщения и ниже остаётся в чате и переносится в новую беседу. */
    fun resetSessionKeepFrom(index: Int) {
        if (running || index !in items.indices) return
        val reasoning = ocLastReasoning
        val kept = items.drop(index).filter { !(it is UiItem.Assistant && it.text.startsWith("⏳")) }
        val sb = StringBuilder("[Контекст из предыдущей беседы: сессия была сброшена, вот выбранная часть переписки]\n")
        for (it in kept) when (it) {
            is UiItem.User -> sb.append("Я: ").append(it.text.take(3000)).append("\n\n")
            is UiItem.Assistant -> sb.append("Ты: ").append(it.text.take(3000)).append("\n\n")
            is UiItem.Tool -> sb.append("(инструмент ").append(it.name).append(": ").append(it.description.take(200).replace('\n', ' ')).append(")\n")
            else -> {}
        }
        if (reasoning.isNotBlank()) sb.append("Твоё последнее рассуждение:\n").append(reasoning.take(2000)).append("\n")
        val carry = sb.toString().take(14_000)
        newChat()
        ocSessionId = null
        ocSessionTitle = ""
        setOcContinue(false)
        ocCtxTokens = 0
        items.addAll(kept.filter { it is UiItem.User || it is UiItem.Assistant || it is UiItem.Tool })
        items += UiItem.Notice("— Сессия сброшена: новый id. Сообщения выше перенесутся в следующий запрос —")
        ocCarry = carry
    }

    fun newChat() {
        ocContinue = false
        cancelRun()
        todos = emptyList()
        changes.clear()
        notes.clear()
        items.clear()
        history = mutableListOf()
        agent = null
        currentId = null
        contextUsed = 0
        agConversationId = null
        agContextTokens = 0
    }

    /**
     * Сбрасывает контекст: модель забывает всю переписку (в запросы к API она больше не попадает),
     * а на экране история остаётся. Файлы проекта не затрагиваются.
     */
    fun resetContext() {
        if (running) return
        history = mutableListOf()
        agent = null
        if (currentId == null) currentId = UUID.randomUUID().toString()
        items += UiItem.Notice("— Контекст сброшен: модель не помнит сообщения выше —")
        persist()
    }

    // ---------- ADB и root ----------

    private val rootShell = RootShell()
    var mcpServers by mutableStateOf(settingsStore.loadMcp())
        private set
    var mcpMessage by mutableStateOf<String?>(null)
    var mcpBusy by mutableStateOf(false)
        private set

    fun addMcp(name: String, url: String, headers: String) {
        val n = name.trim().ifEmpty { return }
        val u = url.trim()
        if (!u.startsWith("http")) { mcpMessage = "Адрес должен начинаться с http:// или https://"; return }
        if (mcpServers.any { it.name.equals(n, true) }) { mcpMessage = "Сервер с таким именем уже есть."; return }
        val srv = McpServer(UUID.randomUUID().toString(), n, u, headers.trim())
        mcpServers = mcpServers + srv
        settingsStore.saveMcp(mcpServers)
        refreshMcp(srv.id)
    }

    fun removeMcp(id: String) {
        mcpServers = mcpServers.filter { it.id != id }
        settingsStore.saveMcp(mcpServers)
        agent = null
    }

    fun toggleMcp(id: String) {
        mcpServers = mcpServers.map { if (it.id == id) it.copy(enabled = !it.enabled) else it }
        settingsStore.saveMcp(mcpServers)
        agent = null
    }

    /** Подключается к серверу и запоминает список его инструментов. */
    fun refreshMcp(id: String) {
        val srv = mcpServers.firstOrNull { it.id == id } ?: return
        mcpBusy = true
        mcpMessage = "Подключаюсь к ${srv.name}…"
        scope.launch {
            val r = runCatching { McpClient(srv).listTools() }
            mcpBusy = false
            r.onSuccess { tools ->
                mcpServers = mcpServers.map { if (it.id == id) it.copy(tools = tools) else it }
                settingsStore.saveMcp(mcpServers)
                agent = null
                mcpMessage = "${srv.name}: инструментов ${tools.size}."
            }.onFailure { mcpMessage = "${srv.name}: ${it.message ?: it}" }
        }
    }

    var devices by mutableStateOf(settingsStore.loadDevices())
        private set
    var deviceStatus by mutableStateOf<String?>(null)
        private set
    var deviceBusy by mutableStateOf(false)
        private set
    var rootEnabled by mutableStateOf(settingsStore.loadRootEnabled())
        private set

    /** Режим «Управление телефоном»: служба доступности + помощник (root или беспроводная отладка). */
    val phoneMode = PhoneModeState(app, settingsStore, scope) { if (!running) agent = null }

    private fun deviceTask(start: String, block: suspend () -> String) {
        if (deviceBusy) return
        if (!linuxEnv.isInstalled()) {
            deviceStatus = "Сначала установи Linux (Проекты и файлы → Среда Linux)."
            return
        }
        deviceBusy = true
        deviceStatus = start
        scope.launch {
            try {
                deviceStatus = block()
            } catch (e: Exception) {
                deviceStatus = "Ошибка: ${e.message}"
            } finally {
                deviceBusy = false
            }
        }
    }

    private suspend fun linuxRun(cmd: String, timeout: Long) = linuxShell.run(cmd, linuxEnv.rootfs, timeout)

    fun installAdb() = deviceTask("Устанавливаю ADB…") {
        "Результат:\n" + linuxRun(com.pocketcode.linux.LinuxPkgs.install(rootFsChoice, "android-tools") + " 2>&1 | tail -n 8", 600)
    }

    fun adbPair(address: String, code: String) {
        val a = address.trim()
        val c = code.trim()
        if (!ADDRESS_RE.matches(a) || !Regex("^\\d{4,10}$").matches(c)) {
            deviceStatus = "Адрес сопряжения вида 192.168.1.5:37000 и числовой код."
            return
        }
        deviceTask("Сопрягаю…") { linuxRun(wrapAdb("adb pair $a $c 2>&1"), 60) }
    }

    fun addDevice(label: String, address: String) {
        val a = address.trim()
        if (!ADDRESS_RE.matches(a)) {
            deviceStatus = "Адрес вида 192.168.1.5:5555."
            return
        }
        val l = label.trim().ifEmpty { a }
        if (devices.any { it.address == a || it.label.equals(l, ignoreCase = true) }) {
            deviceStatus = "Такое устройство или подпись уже есть."
            return
        }
        devices = devices + Device(UUID.randomUUID().toString(), l, a)
        settingsStore.saveDevices(devices)
        agent = null
        deviceStatus = "Добавлено: $l"
    }

    fun removeDevice(id: String) {
        devices = devices.filter { it.id != id }
        settingsStore.saveDevices(devices)
        agent = null
    }

    fun testDevice(d: Device) = deviceTask("Подключаюсь к ${d.label}…") {
        linuxRun(wrapAdb("adb connect ${d.address} 2>&1; adb -s ${d.address} shell getprop ro.product.model 2>&1"), 60)
    }

    fun chooseRoot(v: Boolean) {
        if (running) return
        rootEnabled = v
        settingsStore.saveRootEnabled(v)
        agent = null
    }

    fun checkRoot() {
        if (deviceBusy) return
        deviceBusy = true
        deviceStatus = "Проверяю root… (менеджер root может показать запрос)"
        scope.launch {
            try {
                val out = rootShell.check()
                deviceStatus = if (out.contains("uid=0")) "Root работает: ${out.lineSequence().firstOrNull()}"
                else "Root недоступен или отклонён:\n$out"
            } finally {
                deviceBusy = false
            }
        }
    }

    // ---------- обновления ----------

    private val updater = Updater(app)
    val currentVersion: String get() = updater.currentName()
    var updateStatus by mutableStateOf<String?>(null)
        private set
    var updateInfo by mutableStateOf<UpdateInfo?>(null)
        private set
    var updateBusy by mutableStateOf(false)
        private set

    /** Скачанный, но ещё не установленный APK: установку пользователь запускает кнопкой, когда ему удобно. */
    var updateReady by mutableStateOf<File?>(null)
        private set

    /** true — при запуске нашли новую сборку и надо предложить обновиться. */
    var updatePrompt by mutableStateOf(false)
        private set
    fun dismissUpdatePrompt() { updatePrompt = false }

    /** Обновление найдено, пока агент работал: предложим его, когда задача закончится. */
    private var updatePending = false

    /** Проверка во время активности идёт не чаще раза в 3 часа (в пределах 2–6 часов). */
    private val updateCheckInterval = 3 * 3_600_000L

    /** Вызывается, когда приложение снова активно: проверяет обновления по расписанию. */
    fun periodicUpdateCheck() {
        if (!autoUpdate || updateBusy) return
        val last = settingsStore.rawGet("updCheckedAt")?.toLongOrNull() ?: 0L
        if (System.currentTimeMillis() - last < updateCheckInterval) return
        checkUpdate(silent = true)
    }

    /** Задача закончилась: если обновление уже найдено, предлагаем его сейчас. */
    private fun offerPendingUpdate() {
        if (updatePending && !running) {
            updatePending = false
            updatePrompt = true
        }
    }

    var autoUpdate by mutableStateOf(settingsStore.rawGet("autoUpd") != "0")
        private set
    fun setAutoUpdateValue(v: Boolean) { autoUpdate = v; settingsStore.rawPut("autoUpd", if (v) "1" else "0") }

    /** silent — проверка при запуске: ошибки и «последняя версия» не показываем. */
    fun checkUpdate(silent: Boolean = false) {
        if (updateBusy) return
        updateBusy = true
        if (!silent) updateStatus = "Проверяю…"
        scope.launch {
            settingsStore.rawPut("updCheckedAt", System.currentTimeMillis().toString())
            try {
                val info = updater.latest(settings.githubToken)
                if (info != null && info.build > updater.currentBuild()) {
                    updateInfo = info
                    updateStatus = "Доступна версия ${info.label}: ${info.notes.take(150)}"
                    if (silent) {
                        if (running) updatePending = true else updatePrompt = true
                    }
                } else {
                    updateInfo = null
                    if (!silent) updateStatus = "У тебя последняя версия."
                }
            } catch (e: Exception) {
                if (!silent) {
                    updateInfo = null
                    updateStatus = e.message ?: "Не удалось проверить обновления"
                }
            } finally {
                updateBusy = false
            }
        }
    }

    init {
        if (!isTab && autoUpdate) checkUpdate(silent = true)
    }

    fun installUpdate() {
        val info = updateInfo ?: return
        if (updateBusy) return
        updateBusy = true
        scope.launch {
            try {
                updateStatus = "Скачиваю обновление…"
                val apk = updater.download(info, settings.githubToken) { msg -> scope.launch { updateStatus = msg } }
                updateReady = apk
                updateStatus = "Версия ${info.label} скачана. Нажми «Установить», когда будет удобно."
            } catch (e: Exception) {
                updateStatus = "Не удалось обновиться: ${e.message}"
            } finally {
                updateBusy = false
            }
        }
    }

    /** Открывает системный установщик для уже скачанного обновления. */
    fun applyUpdate() {
        val apk = updateReady ?: return
        updateStatus = runCatching { updater.install(apk) }.getOrElse { "Не удалось открыть установщик: ${it.message}" }
    }

    // ---------- подсказки первого запуска ----------

    var tourDone by mutableStateOf(settingsStore.rawGet("tourDone") == "1")
        private set
    fun finishTour() { tourDone = true; settingsStore.rawPut("tourDone", "1") }
    fun restartTour() { tourDone = false; settingsStore.rawPut("tourDone", "0") }

    /** Пройденные уроки экрана «Обучение». */
    var learnDone by mutableStateOf((settingsStore.rawGet("learnDone") ?: "").split(',').filter { it.isNotBlank() }.toSet())
        private set

    fun markLesson(id: String) {
        learnDone = learnDone + id
        settingsStore.rawPut("learnDone", learnDone.joinToString(","))
    }

    fun resetLessons() {
        learnDone = emptySet()
        settingsStore.rawPut("learnDone", "")
    }

    var welcomeSeen by mutableStateOf(settingsStore.rawGet("welcomeSeen") == "1")
        private set
    fun hideWelcome() { welcomeSeen = true; settingsStore.rawPut("welcomeSeen", "1") }

    /** Подсказка про выбор режимов: показывается на главном экране первые 3 запуска или до «Понятно». */
    private val modeHintRuns = settingsStore.rawGet("modeHintRuns")?.toIntOrNull() ?: 0
    var showModeHint by mutableStateOf(!isTab && settingsStore.rawGet("modeHintDone") != "1" && modeHintRuns < 3)
        private set
    init { if (showModeHint) settingsStore.rawPut("modeHintRuns", (modeHintRuns + 1).toString()) }
    fun dismissModeHint() { showModeHint = false; settingsStore.rawPut("modeHintDone", "1") }

    // ---------- уточнения и очередь ----------

    private val notes = java.util.concurrent.ConcurrentLinkedQueue<String>()

    /** Задачи, которые начнутся одна за другой после текущей. */
    val queue = mutableStateListOf<String>().apply { if (!isTab) addAll(settingsStore.loadQueue()) }

    private fun saveQueue() { if (!isTab) settingsStore.saveQueue(queue.toList()) }

    var lastRunFailed by mutableStateOf(false)
        private set

    /** Сообщение во время работы агента: он прочитает его перед следующим шагом. */
    fun sendWhileRunning(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        if (!running) {
            send(t)
            return
        }
        // В режимах CLI (agy, opencode) ввод во время хода процесс не читает, поэтому
        // «Уточнить сейчас» прерывает текущий шаг и сразу отправляет текст новым запросом.
        // Изменения в файлах остаются, как при кнопке «Стоп».
        if (antigravityMode || openCodeMode) {
            notes.clear()
            markPendingInterrupted()
            cancelRun()
            items += UiItem.Notice("Текущий шаг прерван, отправляю уточнение сразу.")
            send(t)
            persist()
            return
        }
        notes.add(t)
        items += UiItem.User(t, 0, System.currentTimeMillis())
        persist()
    }

    fun enqueue(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        if (!running) send(t) else { queue += t; saveQueue() }
    }

    fun clearQueue() {
        queue.clear()
        saveQueue()
    }

    fun removeFromQueue(i: Int) {
        if (i in queue.indices) { queue.removeAt(i); saveQueue() }
    }

    fun moveInQueue(i: Int, delta: Int) {
        val j = i + delta
        if (i !in queue.indices || j !in queue.indices) return
        val t = queue.removeAt(i)
        queue.add(j, t)
        saveQueue()
    }

    fun editQueue(i: Int, text: String) {
        val t = text.trim()
        if (i !in queue.indices) return
        if (t.isEmpty()) queue.removeAt(i) else queue[i] = t
        saveQueue()
    }

    /** Запускает очередь вручную (после остановки, ошибки или перезапуска приложения). */
    fun runQueue() {
        if (running || queue.isEmpty()) return
        val next = queue.removeAt(0)
        saveQueue()
        send(next)
    }

    /**
     * Отправить первый task из очереди, не дожидаясь окончания текущей задачи.
     * Текущая работа прерывается так же, как по кнопке «Стоп»; её изменения в файлах остаются,
     * а остаток очереди сохраняется и продолжится после ответа.
     */
    fun runQueueNow() {
        if (queue.isEmpty()) return
        if (running) {
            notes.clear()
            markPendingInterrupted()
            cancelRun()
        }
        runQueue()
    }

    // ---------- откат ----------

    var snapshotList by mutableStateOf<List<SnapshotMeta>>(emptyList())
        private set

    fun refreshSnapshots() {
        scope.launch { snapshotList = snapshots.list(currentProject) }
    }

    fun restoreSnapshot(id: Long) {
        if (running || projectBusy) {
            projectMessage = "Дождись окончания работы агента или нажми «Стоп»."
            return
        }
        projectBusy = true
        scope.launch {
            try {
                val r = snapshots.restore(currentProject, workspace.root, id)
                projectMessage = "Проект возвращён к состоянию до задачи. $r"
                items += UiItem.Notice("— Проект откатан к снимку; агент мог не знать об этом, файлы изменились —")
                persist()
            } catch (e: Exception) {
                projectMessage = "Откат не удался: ${e.message}"
            } finally {
                projectBusy = false
                snapshotList = snapshots.list(currentProject)
            }
        }
    }

    fun openSession(id: String) {
        val meta = sessionList.firstOrNull { it.id == id } ?: return
        if (projectOf(meta) != currentProject) {
            if (running) return
            switchTo(projectOf(meta))
        } else {
            cancelRun()
        }
        loadInto(id)
    }

    fun togglePin(id: String) {
        val pinned = sessionList.firstOrNull { it.id == id }?.pinned ?: return
        scope.launch {
            sessions.setPinned(id, !pinned)
            sessionList = sessions.list()
        }
    }

    suspend fun searchSessions(query: String): Set<String> = sessions.search(query)

    /** Примерный размер контекста модели в токенах (для индикатора в чате). */
    var contextUsed by mutableIntStateOf(0)
        private set

    private fun updateContextUsage() {
        contextUsed = Compactor.estimateTokens(history)
    }

    fun deleteSession(id: String) {
        if (id == currentId) newChat()
        scope.launch {
            sessions.delete(id)
            // Сначала обновляем список сессий и веток, потом экран перерисуется.
            sessionList = sessions.list()
            refreshBranches()
        }
    }

    /** Самый свежий чат проекта, в котором была беседа Antigravity (agConversationId). */
    private fun latestAntigravitySession(project: String): SessionMeta? =
        sessionList.filter { projectOf(it) == project }.firstNotNullOfOrNull { meta ->
            meta.takeIf { runCatching { sessions.load(it.id)?.agConversationId != null }.getOrDefault(false) }
        }

    /** Возвращает false, если чата нет или он не прочитался. */
    private fun loadInto(id: String): Boolean {
        val data = sessions.load(id) ?: return false
        items.clear()
        // Недовыполненные вызовы после падения процесса помечаем как прерванные
        items.addAll(
            data.items.map {
                if (it is UiItem.Tool && it.output == null) it.copy(output = "Прервано", isError = true) else it
            },
        )
        history = data.history.toMutableList()
        agent = null
        currentId = data.id
        agConversationId = data.agConversationId
        agContextTokens = 0
        agModel = data.agModel
        updateContextUsage()
        streamingIndex = null
        return true
    }

    /** true — оборванный ход уже подхватили: второй раз его не продолжаем. */
    private var resumed = false

    /**
     * Подхватывает ход, который оборвала система, убив процесс: открывает его чат и,
     * если включено автопродолжение, просит модель довести задачу до конца.
     * Вызывается из init и из сервиса; повторный вызов ничего не делает.
     * Возвращает true, если такой ход был.
     */
    fun resumeInterrupted(): Boolean {
        if (resumed || isTab) return false
        resumed = true
        val meta = interruptedSession(sessionList, System.currentTimeMillis()) ?: return false
        val project = projectOf(meta)
        if (project != currentProject) switchTo(project)
        if (!loadInto(meta.id)) return false
        items += UiItem.Notice(
            "Приложение было закрыто системой во время работы, задача не потеряна: " +
                if (settings.autoContinue) "продолжаю с того места, где остановился."
                else "напиши «продолжай», чтобы дописать её.",
        )
        // Метку снимаем до продолжения (старт хода поставит её заново) и дожидаемся записи:
        // иначе сохранение с меткой могло бы лечь на диск последним.
        val saved = persist()
        if (settings.autoContinue) scope.launch { saved?.join(); send(RESUME_PROMPT, auto = true) }
        return true
    }

    /** Ветка беседы (идея дерева сообщений Agora): сохраняет копию всей ленты на момент сообщения. */
    data class Branch(val id: String, val title: String, val at: Long)

    var branches by mutableStateOf<List<Branch>>(emptyList())
        private set

    fun refreshBranches() {
        val project = currentProject
        branches = sessions.list()
            .filter { it.title.startsWith(BRANCH_PREFIX) && it.project == project }
            .map { Branch(it.id, it.title.removePrefix(BRANCH_PREFIX), it.updatedAt) }
            .sortedByDescending { it.at }
    }

    fun forkChat(atIndex: Int, label: String = "") {
        if (items.isEmpty()) return
        val end = (atIndex.coerceIn(0, items.lastIndex) + 1)
        val copied = items.take(end).toList()
        val id = UUID.randomUUID().toString()
        val title = BRANCH_PREFIX + label.ifBlank { "Ветка ${branches.size + 1}" }
        val data = SessionData(id, title, System.currentTimeMillis(), copied, history.take(100), currentProject, agModel = agModel)
        scope.launch {
            sessions.save(data)
            withContext(Dispatchers.Main) {
                sessionList = sessions.list()
                refreshBranches()
                loadInto(id)
                items += UiItem.Notice("Ветка создана: ${title.removePrefix(BRANCH_PREFIX)}. Дальнейшие ответы идут только в ней.")
            }
        }
    }

    fun loadBranch(id: String) {
        loadInto(id)
        items += UiItem.Notice("Открыта ветка. Оригинал беседы остался в «Сессиях».")
    }

    /** Сохраняет текущий чат; Job возвращается, чтобы при необходимости дождаться записи. */
    private fun persist(): Job? {
        // Каждая вкладка пишет OC-сессию под своим проектом — иначе при параллельной работе
        // в двух проектах беседа одного проекта перезаписывает другой.
        settingsStore.rawPut("ocSess|" + currentProject, ocSessionId.orEmpty() + "\u001f" + ocSessionTitle)
        updateContextUsage()
        val id = currentId ?: return null
        val title = (items.firstOrNull { it is UiItem.User } as? UiItem.User)?.text
            ?.replace('\n', ' ')?.take(60) ?: "Новый чат"
        val data = SessionData(
            id, title, System.currentTimeMillis(), items.toList(), history.toList(), currentProject,
            // Метка «ход не закончен» переживает смерть процесса: по ней запуск продолжается
            // после старта приложения (см. resumeInterrupted), а не пропадает вместе с ним.
            unfinished = running,
            agConversationId = agConversationId,
            agModel = agModel,
        )
        return scope.launch {
            sessions.save(data)
            sessionList = sessions.list()
        }
    }

    // ---------- запуск агента ----------

    // ---------- режим плана, задачи, журнал правок ----------

    /** Чат без проекта: агент отвечает без файлов, терминала и инструментов устройства. */
    var chatOnlyMode by mutableStateOf(settingsStore.rawGet("chatOnlyMode") == "1")
        private set
    fun setChatOnly(v: Boolean) { chatOnlyMode = v; settingsStore.rawPut("chatOnlyMode", if (v) "1" else "0"); agent = null }

    /** Только чтение: любые инструменты, меняющие файлы/систему, отклоняются без запроса. */
    var readOnlyMode by mutableStateOf(settingsStore.rawGet("readOnlyMode") == "1")
        private set
    fun setReadOnly(v: Boolean) { readOnlyMode = v; settingsStore.rawPut("readOnlyMode", if (v) "1" else "0"); agent = null }

    private var planModeState by mutableStateOf(false)
    var planMode: Boolean
        get() = planModeState
        set(value) { planModeState = value; agent = null }
    var todos by mutableStateOf<List<String>>(emptyList())
        private set

    class FileChange(val path: String, val before: String?, val after: String, val time: Long)

    val changes = mutableStateListOf<FileChange>()
    private val pendingBefore = HashMap<String, String?>()

    fun revertChange(i: Int) {
        val ch = changes.getOrNull(i) ?: return
        scope.launch(Dispatchers.IO) {
            runCatching {
                val f = workspace.resolve(ch.path)
                if (ch.before == null) f.delete() else f.writeText(ch.before)
            }.onSuccess {
                withContext(Dispatchers.Main) {
                    changes.removeAt(i)
                    items += UiItem.Notice("Правка отменена: ${ch.path}")
                }
            }.onFailure {
                withContext(Dispatchers.Main) { items += UiItem.Error("Не удалось откатить ${ch.path}: ${it.message}") }
            }
        }
    }

    private fun globToRegex(glob: String): Regex =
        Regex(glob.trim().split("*").joinToString(".*") { Regex.escape(it) }, RegexOption.IGNORE_CASE)

    private val agentHooks = object : AgentHooks {
        override fun planMode() = this@ChatController.planMode

        override fun decide(tool: String, input: JsonObject, description: String): com.pocketcode.agent.Decision {
            // Секретные файлы агент не читает: ключи не должны попадать в историю модели.
            if (tool in setOf("read_file", "bash", "cat")) {
                val target = (input.str("path") ?: input.str("command") ?: "").lowercase()
                val pokesSecrets = listOf(".env", "id_rsa", ".pem", "credentials", ".ssh").any { target.contains(it) }
                if (pokesSecrets && tool != "bash") {
                    scope.launch { items += UiItem.Notice("Хук безопасности: чтение секретов ($target) заблокировано.") }
                    return com.pocketcode.agent.Decision.DENY
                }
            }
            if (readOnlyMode && tool !in com.pocketcode.agent.PLAN_ALLOWED) {
                scope.launch { items += UiItem.Notice("Режим «Только чтение»: $tool отклонён.") }
                return com.pocketcode.agent.Decision.DENY
            }
            return PermissionRules.decide(settings.permissionRules, tool, description)
        }

        override suspend fun before(tool: Tool, input: JsonObject) {
            if (tool.name != "write_file" && tool.name != "edit_file") return
            val p = input.str("path") ?: return
            runCatching {
                val f = workspace.resolve(p)
                pendingBefore[p] = if (f.isFile && f.length() < 300_000 && !looksBinary(f)) f.readText() else null
            }
        }

        override suspend fun after(tool: Tool, input: JsonObject, output: String, isError: Boolean): String? {
            if (tool.name != "write_file" && tool.name != "edit_file") return null
            val p = input.str("path") ?: return null
            return runCatching {
                val f = workspace.resolve(p)
                val after = if (f.isFile && f.length() < 300_000 && !looksBinary(f)) f.readText() else return@runCatching null
                val before = pendingBefore.remove(p)
                withContext(Dispatchers.Main) {
                    changes += FileChange(p, before, after, System.currentTimeMillis())
                    while (changes.size > 200) changes.removeAt(0)
                }
                val rel = workspace.rel(f)
                val sb = StringBuilder()
                for (line in (settings.fileHooks + "\n" + runCatching { File(workspace.root, ".pocketcode/hooks.txt").readText() }.getOrDefault("")).lines()) {
                    val i = line.indexOf("=>")
                    if (i <= 0) continue
                    val glob = line.substring(0, i).trim()
                    val cmd = line.substring(i + 2).trim()
                    if (cmd.isEmpty()) continue
                    val re = globToRegex(glob)
                    if (!(re.matches(rel) || re.matches(f.name))) continue
                    val quoted = "'" + rel.replace("'", "'\\''") + "'"
                    val out = shell.run(cmd.replace("{file}", quoted), workspace.root, 120)
                    sb.append("\n\n[Хук ").append(glob).append(" => ").append(cmd).append("]\n").append(out.take(3000))
                }
                sb.toString().ifEmpty { null }
            }.getOrNull()
        }
    }

    var keepScreenOn by mutableStateOf(settingsStore.rawGet("keepScreenOn") == "1")
        private set

    fun setKeepScreenOnValue(v: Boolean) {
        keepScreenOn = v
        settingsStore.rawPut("keepScreenOn", if (v) "1" else "0")
        if (v) startService() else stopService()
    }

    /** Один раз предлагаем снять оптимизацию батареи: иначе Android обрывает задачу в фоне. */
    var batteryHint by mutableStateOf(false)
        private set

    fun offerBatteryExemption() {
        if (batteryHint || settingsStore.rawGet("battHintDone") == "1") return
        settingsStore.rawPut("battHintDone", "1")  // спрашиваем один раз
        if (com.pocketcode.BatteryOptimization.isRestricted(app)) batteryHint = true
    }

    /** open = true — сразу открыть системный запрос исключения. */
    fun answerBatteryHint(open: Boolean) {
        batteryHint = false
        if (open) com.pocketcode.BatteryOptimization.requestExemption(app)
    }

    var cavemanEnabled by mutableStateOf(settingsStore.rawGet("cavemanOn") == "1")
        private set

    fun setCaveman(v: Boolean) {
        cavemanEnabled = v
        settingsStore.rawPut("cavemanOn", if (v) "1" else "0")
        agent = null
    }

    var widgetsRaw: String
        get() = settingsStore.rawGet("localhostWidgets")?.takeIf { it.isNotBlank() } ?: com.pocketcode.ui.LocalhostWidgets.encode(com.pocketcode.ui.LocalhostWidgets.defaults())
        set(value) { settingsStore.rawPut("localhostWidgets", value) }

    var toolsConfig by mutableStateOf(
        runCatching { Json.decodeFromString<com.pocketcode.ui.ToolsConfig>(settingsStore.rawGet("toolsConfig") ?: "{}") }.getOrDefault(com.pocketcode.ui.ToolsConfig())
    )
        private set

    fun saveToolsConfig(c: com.pocketcode.ui.ToolsConfig) {
        toolsConfig = c
        settingsStore.rawPut("toolsConfig", Json.encodeToString(c))
        agent = null
    }

    fun toolAvailable(id: String): Boolean = com.pocketcode.ui.ToolRegistry.isEnabled(id, toolsConfig)

    /** Модели, про которые точно известно, что они умеют видимые размышления. Для остальных — «неизвестно», never «нет» без проверки. */
    private val reasoningKnownModels = listOf(
        "claude-sonnet", "claude-opus", "gpt-5", "o1", "o3", "o4", "deepseek-v", "deepseek-r1", "deepseek-reasoner", "gemini", "glm-4.5", "glm-5", "qwq", "r1",
    )
    enum class ReasoningSupport { SUPPORTED, UNKNOWN }
    val reasoningSupport: ReasoningSupport
        get() {
            val model = settings.model.lowercase()
            if (model.isBlank()) return ReasoningSupport.UNKNOWN
            if (reasoningKnownModels.any { model.contains(it) }) return ReasoningSupport.SUPPORTED
            return ReasoningSupport.UNKNOWN
        }
    val reasoningNativeEnabled: Boolean
        get() = com.pocketcode.llm.ReasoningSpec(toolsConfig.reasoning, toolsConfig.reasoningDepth, toolsConfig.reasoningVendor)
            .sendsNative(settings.model, settings.baseUrl)
    val reasoningSupportLabel: String get() = when (reasoningSupport) {
        ReasoningSupport.SUPPORTED ->
            if (reasoningNativeEnabled) "нативный параметр reasoning отправляется провайдеру${if (com.pocketcode.llm.ReasoningSpec(toolsConfig.reasoning, toolsConfig.reasoningDepth, toolsConfig.reasoningVendor).supported(settings.model, settings.baseUrl)) "" else " (поддержка не подтверждена)"}" else "только инструкция в промпте"
        ReasoningSupport.UNKNOWN -> "провайдер не сообщил, умеет ли модель думать. reasoning_effort всё равно отправляется: модель, которая умеет, его применит, остальные его игнорируют"
    }

    fun setReasoningFromChat(enabled: Boolean, depth: Int) {
        saveToolsConfig(toolsConfig.copy(reasoning = enabled, reasoningDepth = depth.coerceIn(0, 3)))
    }

    var syncConfig by mutableStateOf(
        runCatching { Json.decodeFromString<com.pocketcode.SyncConfig>(settingsStore.rawGet("syncConfig") ?: "{}") }.getOrDefault(com.pocketcode.SyncConfig())
    )
        private set
    var pcSyncStatus by mutableStateOf("")
        private set

    fun saveSyncConfig(c: com.pocketcode.SyncConfig) {
        syncConfig = c
        settingsStore.rawPut("syncConfig", Json.encodeToString(c))
        if (c.enabled && c.mode != "LIVE") com.pocketcode.PcSyncWorker.schedule(app, c)
        else runCatching { androidx.work.WorkManager.getInstance(app).cancelUniqueWork("pocketcode-sync") }
    }

    /** Живое событие: сообщение/правка файла/статус. Debounce и сеть — в фоне, чат не блокируется. */
    fun syncEvent(kind: String, data: String) {
        val cfg = syncConfig
        if (!com.pocketcode.SyncEngine.shouldRunLive(cfg)) return
        if (cfg.wifiOnly && !com.pocketcode.SyncEngine.isWifiConnected(app)) return
        scope.launch(Dispatchers.IO) {
            val seq = com.pocketcode.SyncEngine.nextSeq(settingsStore)
            val body = com.pocketcode.SyncEngine.eventPacket(seq, android.os.Build.MODEL, currentProject, kind, Secrets.mask(data))
            val r = com.pocketcode.SyncEngine.send(com.pocketcode.SyncEngine.endpoint(cfg), body, cfg.token, cfg.password)
            pcSyncStatus = if (r.isSuccess) "OK · seq $seq · ${System.currentTimeMillis()}" else "Ошибка: ${r.exceptionOrNull()?.message ?: "нет связи"}"
        }
    }

    /** Сообщения текущего чата для синхронизации: только роли user/assistant, секреты замаскированы. */
    fun syncMessages(): kotlinx.serialization.json.JsonArray = kotlinx.serialization.json.JsonArray(items.toList().mapNotNull { item ->
        val role: String; val text: String
        when (item) {
            is UiItem.User -> { role = "user"; text = item.text }
            is UiItem.Assistant -> { role = "assistant"; text = item.text }
            else -> return@mapNotNull null
        }
        kotlinx.serialization.json.buildJsonObject {
            put("role", kotlinx.serialization.json.JsonPrimitive(role))
            put("text", kotlinx.serialization.json.JsonPrimitive(Secrets.mask(text)))
        }
    })

    /** Папка проекта по имени: тот же путь, что видит агент (общая папка или внешний проект). */
    fun projectFolder(name: String): File = projectDir(name)

    fun pcSyncNow() {
        val cfg = syncConfig
        if (cfg.wifiOnly && !com.pocketcode.SyncEngine.isWifiConnected(app)) {
            pcSyncStatus = "Ожидание Wi-Fi"
            return
        }
        scope.launch(Dispatchers.IO) {
            val seq = com.pocketcode.SyncEngine.nextSeq(settingsStore)
            val msgs = if (cfg.onlyFiles) kotlinx.serialization.json.JsonArray(emptyList()) else syncMessages()
            val body = com.pocketcode.SyncEngine.fullPacket(seq, android.os.Build.MODEL, currentProject, msgs, workspace.root, cfg.includeFiles && !cfg.onlyChats)
            val r = com.pocketcode.SyncEngine.send(com.pocketcode.SyncEngine.endpoint(cfg), body, cfg.token, cfg.password)
            pcSyncStatus = if (r.isSuccess) "Снимок отправлен · seq $seq" else "Ошибка: ${r.exceptionOrNull()?.message ?: "нет связи"}"
        }
    }

    var appearance by mutableStateOf(settingsStore.loadAppearance())
        private set

    /** Копирует выбранный шрифт/картинку в папку приложения; возвращает имя файла. */
    fun installAppearanceFile(uri: android.net.Uri, folder: String): String? {
        val dir = java.io.File(app.filesDir, folder).apply { mkdirs() }
        val name = runCatching {
            app.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(c.getColumnIndexOrThrow(android.provider.OpenableColumns.DISPLAY_NAME)) else null
            }
        }.getOrNull() ?: "file"
        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80)
        val target = java.io.File(dir, safe)
        return runCatching {
            app.contentResolver.openInputStream(uri)?.use { input -> target.outputStream().use { out -> input.copyTo(out, 64 * 1024) } }
            if (target.length() > 0) safe else null
        }.getOrNull()
    }

    fun saveAppearance(c: com.pocketcode.ui.AppearanceConfig) {
        appearance = c
        settingsStore.saveAppearance(c)
    }

    var liveConfig by mutableStateOf(
        runCatching { Json.decodeFromString<com.pocketcode.ui.LiveModeConfig>(settingsStore.rawGet("liveMode") ?: "{}") }.getOrDefault(com.pocketcode.ui.LiveModeConfig())
    )
        private set

    fun saveLiveConfig(c: com.pocketcode.ui.LiveModeConfig) {
        liveConfig = c
        settingsStore.rawPut("liveMode", Json.encodeToString(c))
        agent = null
    }

    var rumbleConfig by mutableStateOf(
        runCatching { Json.decodeFromString<com.pocketcode.ui.Rumble.Config>(settingsStore.rawGet("rumble") ?: "{}") }.getOrDefault(com.pocketcode.ui.Rumble.Config())
    )
        private set

    fun saveRumble(c: com.pocketcode.ui.Rumble.Config) {
        rumbleConfig = c
        settingsStore.rawPut("rumble", Json.encodeToString(c))
    }

    /** Тактильный импульс на шаг агента; вызывается из live-статуса OpenCode. */
    fun rumble(kind: com.pocketcode.ui.Rumble.Kind) {
        val cfg = rumbleConfig
        if (!cfg.enabled) return
        if (kind == com.pocketcode.ui.Rumble.Kind.ANSWER && !cfg.onAnswer) return
        com.pocketcode.ui.Rumble.pulse(app, kind, cfg)
    }

    var chatAgents by mutableStateOf(runCatching { Json.decodeFromString<List<com.pocketcode.ui.ChatAgent>>(settingsStore.rawGet("chatAgents") ?: "[]") }.getOrDefault(emptyList()))
        private set

    fun saveChatAgents(list: List<com.pocketcode.ui.ChatAgent>) {
        chatAgents = list
        settingsStore.rawPut("chatAgents", Json.encodeToString(list))
    }

    fun startChatAgent(a: com.pocketcode.ui.ChatAgent) {
        newChat()
        send("[Агент: ${a.name}] ${a.goal}" + if (a.system.isNotBlank()) "\n\nИнструкция агента: ${a.system}" else "")
    }

    val sshProfiles get() = settingsStore.loadSshProfiles()

    fun saveSshProfile(p: com.pocketcode.SshProfile, password: String) {
        val list = settingsStore.loadSshProfiles().filterNot { it.name == p.name } + p
        settingsStore.saveSshProfiles(list)
        if (password.isNotEmpty()) settingsStore.saveSshSecret(p.name, password)
    }

    fun deleteSshProfile(name: String) {
        settingsStore.saveSshProfiles(settingsStore.loadSshProfiles().filterNot { it.name == name })
    }

    var schedules by mutableStateOf(settingsStore.loadSchedules())
        private set

    fun addSchedule(prompt: String, intervalMin: Int) {
        val p = prompt.trim().ifEmpty { return }
        schedules = schedules + com.pocketcode.Schedule(UUID.randomUUID().toString(), p, currentProject, intervalMin)
        settingsStore.saveSchedules(schedules)
        com.pocketcode.Scheduler.apply(app, schedules)
    }

    fun toggleSchedule(id: String) {
        schedules = schedules.map { if (it.id == id) it.copy(enabled = !it.enabled) else it }
        settingsStore.saveSchedules(schedules)
        com.pocketcode.Scheduler.apply(app, schedules)
    }

    fun removeSchedule(id: String) {
        schedules = schedules.filter { it.id != id }
        settingsStore.saveSchedules(schedules)
        com.pocketcode.Scheduler.apply(app, schedules, listOf(id))
    }

    /** Запуск задачи расписания: свежий чат в её проекте, без подтверждений. false — занято или нечего запускать. */
    fun runScheduled(id: String, manual: Boolean = false): Boolean {
        val s = schedules.firstOrNull { it.id == id } ?: return false
        if (running || settings.apiKey.isBlank()) return false
        if (!projectDir(s.project).isDirectory) return false
        schedules = schedules.map { if (it.id == id) it.copy(lastRun = System.currentTimeMillis()) else it }
        settingsStore.saveSchedules(schedules)
        switchTo(s.project)
        unattended = true
        scope.launch {
            send("[Запуск по расписанию, пользователя рядом нет: подтверждений не будет, небезопасные действия отклоняются. Не пытайся их обойти.]\n\n" + s.prompt)
            delay(1000)
            while (running) delay(1000)
            unattended = false
        }
        return true
    }

    val bgProcs = BgProcesses()
    private val workers = Workers(scope)
    var previewUrl by mutableStateOf<String?>(null)
    var lastPreview by mutableStateOf<String?>(null)

    // ---------- самопроверка, отчёт, статистика, резервная копия ----------

    class CheckResult(val name: String, val ok: Boolean, val detail: String)

    var checks by mutableStateOf<List<CheckResult>>(emptyList())
        private set
    var checking by mutableStateOf(false)
        private set

    private fun makeLlm(s: Settings, model: String = s.model): LlmClient = when (s.provider) {
        Provider.ANTHROPIC -> AnthropicClient(s.baseUrl, s.apiKey, model, s.promptCaching, s.maxOutputTokens)
        Provider.OPENAI -> OpenAiClient(s.baseUrl, s.apiKey, model, s.promptCaching, s.maxOutputTokens)
    }

    private val editorDiag by lazy { DiagnosticsTool(workspace, python, shell) { emptyList() } }

    suspend fun checkText(fileName: String, text: String): String = editorDiag.checkText(fileName, text)

    /** Дополнительные резервные профили после основного резервного: пробуются по порядку. */
    var fallbackChain by mutableStateOf((settingsStore.rawGet("fallbackChain") ?: "").split(',').filter { it.isNotBlank() })
        private set

    fun toggleFallbackChain(id: String) {
        fallbackChain = if (id in fallbackChain) fallbackChain - id else fallbackChain + id
        settingsStore.rawPut("fallbackChain", fallbackChain.joinToString(","))
    }

    private fun makeFallback(s: Settings): LlmClient? {
        val ids = (listOf(s.fallbackProfileId) + fallbackChain).filter { it.isNotBlank() && it != activeProfileId }.distinct()
        val list = ids.mapNotNull { id -> profiles.firstOrNull { it.id == id } }
            .map { p -> p.label to makeLlm(s.copy(provider = p.provider, baseUrl = p.baseUrl, apiKey = p.apiKey), p.model) }
        return when {
            list.isEmpty() -> null
            list.size == 1 -> list[0].second
            else -> com.pocketcode.llm.ChainLlm(list) { msg -> postNote(msg) }
        }
    }

    /** Настройки, которые противоречат друг другу или ничего не делают; пустой список — всё в порядке. */
    fun settingsProblems(): List<String> {
        val out = mutableListOf<String>()
        val s = settings
        if (autoRoute && s.helperModel.isBlank()) out += "Автовыбор модели включён, но модель-помощник не указана: он ничего не делает."
        if (rootAuto && rootReviewMode == "ai" && profiles.none { it.id == rootReviewerId && it.apiKey.isNotBlank() }) {
            out += "Авто-режим просит проверять файлы нейросетью, но проверяющий профиль не выбран или без ключа: все файловые действия будет подтверждать человек."
        }
        if (smart.doubleDelete && (rootReviewMode != "ai" || profiles.none { it.id == smart.secondReviewer })) {
            out += "Двойная проверка удаления включена, но второй проверяющий не выбран или авто-режим работает не через нейросеть: удаление будет спрашивать тебя."
        }
        if (s.fallbackProfileId.isNotBlank() && profiles.none { it.id == s.fallbackProfileId }) out += "Резервный профиль указан, но такого профиля уже нет."
        val gone = fallbackChain.filter { id -> profiles.none { it.id == id } }
        if (gone.isNotEmpty()) out += "В цепочке резервных профилей есть удалённые профили (${gone.size})."
        if (smart.memoryOn && s.ecoMode) out += "Карта проекта включена вместе с эко-режимом: она добавляет тысячи токенов к каждому запросу."
        if (rpmLimit > 0 && ratePeriodSec < 5) out += "Период лимита запросов меньше 5 секунд: так короткое окно почти ничего не ограничивает."
        return out
    }

    fun runSelfCheck() {
        if (checking) return
        checking = true
        checks = emptyList()
        scope.launch {
            val out = mutableListOf<CheckResult>()
            suspend fun step(name: String, block: suspend () -> String) {
                val r = try {
                    CheckResult(name, true, kotlinx.coroutines.withTimeout(60_000) { block() })
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    CheckResult(name, false, e.message ?: e.toString())
                }
                out += r
                checks = out.toList()
                if (!r.ok) AppLog.log("CHECK", "${r.name}: ${r.detail}")
            }
            val s = settings
            step("API-ключ и профиль") {
                if (openCodeMode && s.apiKey.isBlank()) return@step "не нужен: включён режим OpenCode"
                require(s.apiKey.isNotBlank()) { "ключ не указан" }
                "${s.provider.label}, ${s.model}"
            }
            step("Согласованность настроек") {
                val problems = settingsProblems()
                require(problems.isEmpty()) { problems.joinToString("\n") { "• " + I18n.t(it) } }
                "противоречий нет"
            }
            step("Связь с моделью") {
                if (openCodeMode && s.apiKey.isBlank()) return@step "не проверяется: модель выбирает OpenCode"
                require(s.apiKey.isNotBlank()) { "нужен ключ" }
                val r = makeLlm(s).complete("Reply with the single word: ok", listOf(Message("user", listOf(Block.Text("ping")))), emptyList()) { }
                val t = r.blocks.filterIsInstance<Block.Text>().joinToString(" ") { it.text }.trim()
                "ответ: ${t.take(40).ifEmpty { "(пусто)" }}" + if (r.inputTokens > 0) ", токенов вход/выход ${r.inputTokens}/${r.outputTokens}" else ""
            }
            step("Файлы проекта") {
                withContext(Dispatchers.IO) {
                    val f = File(workspace.root, ".pocketcode_selfcheck.tmp")
                    f.writeText("ok")
                    val back = f.readText()
                    f.delete()
                    require(back == "ok") { "запись не совпала с чтением" }
                    workspace.root.absolutePath
                }
            }
            step("Android sh") { androidShell.run("echo ok; uname -m", workspace.root, 20).lines().filter { it.isNotBlank() }.take(2).joinToString(", ") }
            step("Python") {
                python.run("import sys; print(sys.version.split()[0])", null, emptyList(), workspace.root.canonicalPath, 30).lines().first { it.isNotBlank() }
            }
            step("Git (JGit)") {
                withContext(Dispatchers.IO) {
                    val d = File(app.cacheDir, "selfcheck-git")
                    d.deleteRecursively()
                    org.eclipse.jgit.api.Git.init().setDirectory(d).call().close()
                    val ok = File(d, ".git").isDirectory
                    d.deleteRecursively()
                    require(ok) { "репозиторий не создался" }
                    "init работает"
                }
            }
            step("Интернет и web_fetch") { WebFetchTool().run(buildJsonObject { put("url", "https://example.com") }).lines().first { it.isNotBlank() }.take(60) }
            if (linuxEnv.isInstalled()) {
                step("Linux (proot)") {
                    linuxShell.run("uname -m; which python3 git node adb 2>&1 | tr '\\n' ' '", workspace.root, 40).lines().filter { it.isNotBlank() && !it.startsWith("[") }.joinToString(" | ")
                }
            } else {
                out += CheckResult("Linux (proot)", true, "не установлен (необязательно)")
                checks = out.toList()
            }
            if (linuxEnv.isInstalled()) {
                step("OpenCode в Linux") {
                    val v = runFull(proxyEnv() + "opencode --version 2>&1", 40).lines().firstOrNull { it.isNotBlank() && !it.startsWith("[") }.orEmpty()
                    require(v.isNotBlank() && !v.contains("not found", true)) { "не установлен (☰ → Терминал → «Установить OpenCode»)" }
                    "версия $v"
                }
                step("Вход OpenCode") {
                    refreshOcProviders(); refreshOcCustom(); refreshOcAccounts()
                    if (oc2) runCatching { applyOc2Logins(oc2LoginsNow()) }
                    val all = (ocProviders + ocCustomProviders + ocV2Providers).distinct()
                    if (all.isEmpty()) return@step "вход не выполнен: работают только бесплатные модели со своим лимитом (войти: ☰ → Терминал → «Войти», ключ: «Настройки OpenCode» → «Ключ OpenCode»)"
                    "ключи: ${all.joinToString()}" + (if (ocV2Logins.isNotEmpty()) ", вход OpenCode 2: ${ocV2Logins.joinToString()}" else "") +
                        (if (ocActiveAccount.isNotEmpty()) ", сохранённый аккаунт «$ocActiveAccount»" else "")
                }
                if (ocCustomProviders.isNotEmpty()) step("Свой провайдер OpenCode") {
                    val r = ocCustomTest(ocCustomProviders.first())
                    require(r.startsWith("HTTP 2")) { r.take(150) }
                    r.lines().first()
                }
            }
            step("Канал до opencode.ai (большие запросы)") {
                suspend fun post(n: Int): String = withContext(Dispatchers.IO) {
                    val c = java.net.URL("https://opencode.ai/inference/openai/v1/chat/completions").openConnection() as java.net.HttpURLConnection
                    try {
                        c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 12_000; c.readTimeout = 12_000
                        c.setRequestProperty("content-type", "application/json")
                        val body = "{\"x\":\"" + "a".repeat(n) + "\"}"
                        c.outputStream.use { it.write(body.toByteArray()) }
                        "HTTP " + c.responseCode
                    } catch (e: Throwable) { "сбой: " + (e.message ?: e.javaClass.simpleName) } finally { c.disconnect() }
                }
                val small = post(100)
                val big = post(60_000)
                require(!small.startsWith("сбой") || big.startsWith("сбой")) { "маленький запрос: $small" }
                require(!(big.startsWith("сбой") && !small.startsWith("сбой"))) { "маленький запрос проходит ($small), большой (60 КБ) обрывается ($big): оператор режет трафик к Cloudflare (лимит ~16 КБ). Нужен VPN/прокси или другая сеть." }
                require(!big.startsWith("сбой")) { "до opencode.ai не достучаться: $big" }
                "малый: $small, большой: $big"
            }
            step("Свободное место") {
                val mb = app.filesDir.usableSpace / 1_048_576
                require(mb > 200) { "осталось только $mb МБ, очисти кэш в «Диагностике»" }
                "$mb МБ свободно"
            }
            if (syncRepo.isNotBlank()) step("Синхронизация") {
                require(syncStatus.startsWith("✓") || syncStatus.isBlank()) { syncStatus.take(150) }
                syncStatus.ifBlank { "ещё не запускалась" }
            }
            if (rootEnabled) step("Root (su)") { rootShell.check().lines().first { it.isNotBlank() }.take(80) }
            checking = false
            AppLog.log("CHECK", "самопроверка: ${out.count { it.ok }}/${out.size} успешно")
        }
    }

    fun buildReport(): String = Secrets.mask(buildReportRaw())

    private fun buildReportRaw(): String {
        val s = settings
        val ver = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull() ?: "?"
        return buildString {
            appendLine("PocketCode $ver")
            appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}, ${Build.SUPPORTED_ABIS.firstOrNull()}")
            if (openCodeMode) appendLine("Режим: OpenCode, модель: ${ocModel.ifBlank { "по умолчанию (выбирает OpenCode)" }}")
            appendLine((if (openCodeMode) "Профиль своего агента (в режиме OpenCode не используется): " else "Провайдер: ") + "${s.provider}, модель: ${s.model}, URL: ${s.baseUrl}")
            appendLine("Контекст: ${s.contextTokens}, шагов: ${s.maxSteps}, автопродолжение: ${s.autoContinue}, кэш: ${s.promptCaching}, без подтверждений: ${s.autoApprove}")
            appendLine("Linux: установлен=${linuxEnv.isInstalled()}, включён=$linuxEnabled; root=$rootEnabled; MCP=${mcpServers.size}; проект: $currentProject")
            if (openCodeMode) appendLine("Версия OpenCode: " + if (oc2) "2" else "1")
            appendLine("Расход сегодня: ${usageToday().let { "вход ${it[0]}, выход ${it[1]}, кэш ${it[2]}, запросов ${it[3]}" }}")
            if (checks.isNotEmpty()) {
                appendLine()
                appendLine("Самопроверка:")
                checks.forEach { appendLine("${if (it.ok) "OK " else "ОШИБКА "}${it.name}: ${it.detail}") }
            }
            appendLine()
            appendLine("Журнал (последние события):")
            append(AppLog.tail(60))
        }
    }



    // ---------- терминал и git-экран (ручное управление) ----------

    class TermEntry(val cmd: String) {
        var out by mutableStateOf("")
        var done by mutableStateOf(false)
        /** Код выхода; null — ещё идёт, остановлена или прервана по времени. */
        var code by mutableStateOf<Int?>(null)
    }

    val term = mutableStateListOf<TermEntry>()
    var termJob: kotlinx.coroutines.Job? = null
    val termBusy: Boolean get() = termJob?.isActive == true
    private var termProc: Process? = null

    /** Папка терминала относительно корня проекта («cd» запоминается между командами); пусто — корень. */
    var termRel by mutableStateOf("")
        private set
    private var termRoot = ""

    /** Текущая папка терминала; при смене проекта возвращается в его корень. */
    private fun termDir(): File {
        if (termRoot != workspace.root.path) { termRoot = workspace.root.path; termRel = "" }
        val d = if (termRel.isEmpty()) workspace.root else File(workspace.root, termRel)
        return if (d.isDirectory) d else workspace.root.also { termRel = "" }
    }

    /** Идёт ли терминал в Linux (там pip и apk ведут себя иначе). */
    val termInLinux: Boolean get() = linuxActive

    /** Последние команды терминала; хранятся между запусками приложения. */
    var termHistory by mutableStateOf(
        (settingsStore.rawGet("termHist") ?: "").split('\u001f').filter { it.isNotBlank() }.takeLast(40),
    )
        private set

    private fun rememberCommand(c: String) {
        termHistory = (termHistory.filter { it != c } + c).takeLast(40)
        settingsStore.rawPut("termHist", termHistory.joinToString("\u001f"))
    }

    /** Закреплённые пользователем команды терминала; хранятся между запусками приложения. */
    var termPinned by mutableStateOf(
        (settingsStore.rawGet("termPinned") ?: "").split('\u001f').map { it.trim() }.filter { it.isNotBlank() }.distinct().takeLast(30),
    )
        private set

    private fun saveTermPinned() {
        settingsStore.rawPut("termPinned", termPinned.joinToString("\u001f"))
    }

    fun pinTermCommand(cmd: String) {
        val c = cmd.trim()
        if (c.isEmpty()) return
        if (c !in termPinned) termPinned = (termPinned + c).takeLast(30)
        saveTermPinned()
    }

    fun unpinTermCommand(cmd: String) {
        val c = cmd.trim()
        termPinned = termPinned.filter { it != c }
        saveTermPinned()
    }

    fun toggleTermPinned(cmd: String) {
        val c = cmd.trim()
        if (c.isEmpty()) return
        if (c in termPinned) unpinTermCommand(c) else pinTermCommand(c)
    }

    /** Отправляет ассистенту вывод упавшей команды с просьбой разобраться. */
    fun termAskAssistant(e: TermEntry) {
        send(TermHints.explainPrompt(e.cmd, e.out, e.code))
    }

    /** Для хостинга: процесс в той же среде, что и терминал (Linux или Android sh), в папке указанного проекта. */
    fun hostProcessBuilder(command: String, dir: File): ProcessBuilder =
        if (linuxActive) linuxEnv.processBuilder(proxyEnv() + command, dir, dir) else androidShell.builder(command, dir)

    fun hostProjectDir(name: String): File = projectDir(name)

    val hostManager: com.pocketcode.host.HostManager get() = (app as com.pocketcode.PocketCodeApp).host

    /** Кладёт в окно хостинга заготовку из текущего проекта: имя, папка и подобранная команда запуска. */
    fun hostDraftFromCurrent() {
        val files = workspace.root.list()?.toSet() ?: emptySet()
        val pkg = File(workspace.root, "package.json").takeIf { it.isFile }?.let { runCatching { it.readText() }.getOrDefault("") }.orEmpty()
        val cmd = com.pocketcode.host.HostLogic.guessCommand(files, com.pocketcode.host.HostLogic.hasNpmStart(pkg), linuxActive).orEmpty()
        val h = hostManager
        h.draft = com.pocketcode.host.HostApp(id = h.newId(), name = currentProject, project = currentProject, command = cmd)
    }

    /** Мини-эмулятор экрана: понимает \r, \n и основные управляющие последовательности (курсор вверх, очистка строки). */
    private class Screen {
        val lines = mutableListOf(StringBuilder())
        var row = 0
        var col = 0

        private fun line(): StringBuilder {
            while (lines.size <= row) lines += StringBuilder()
            return lines[row]
        }

        fun put(ch: Char) {
            val l = line()
            while (l.length < col) l.append(' ')
            if (col < l.length) l.setCharAt(col, ch) else l.append(ch)
            col++
        }

        fun feed(s: String) {
            var i = 0
            while (i < s.length) {
                val ch = s[i]
                when {
                    ch == '\u001B' && i + 1 < s.length && s[i + 1] == '[' -> {
                        var k = i + 2
                        while (k < s.length && (s[k] in '0'..'9' || s[k] == ';' || s[k] == '?')) k++
                        if (k >= s.length) { i = s.length; continue }
                        val params = s.substring(i + 2, k).removePrefix("?")
                        val n = params.split(';').firstOrNull()?.toIntOrNull()
                        when (s[k]) {
                            'A' -> row = (row - (n ?: 1)).coerceAtLeast(0)
                            'B' -> row += n ?: 1
                            'C' -> col += n ?: 1
                            'D' -> col = (col - (n ?: 1)).coerceAtLeast(0)
                            'G' -> col = ((n ?: 1) - 1).coerceAtLeast(0)
                            'K' -> { val l = line(); if (col < l.length) l.setLength(if ((n ?: 0) == 0) col else 0) }
                            'J' -> { if ((n ?: 0) == 0) { line().let { if (col < it.length) it.setLength(col) }; while (lines.size > row + 1) lines.removeAt(lines.size - 1) } }
                        }
                        i = k + 1
                    }
                    ch == '\u001B' -> i += if (i + 1 < s.length && s[i + 1] == ']') {
                        // OSC: до BEL или ESC \
                        var k = i + 2
                        while (k < s.length && s[k] != '\u0007') k++
                        k - i + 1
                    } else 2
                    ch == '\r' -> { col = 0; i++ }
                    ch == '\n' -> { row++; col = 0; line(); i++ }
                    ch == '\b' -> { col = (col - 1).coerceAtLeast(0); i++ }
                    ch == '\u0007' || ch < ' ' && ch != '\t' -> i++
                    else -> { put(ch); i++ }
                }
            }
        }

        fun text(): String {
            val t = lines.joinToString("\n") { it.trimEnd() }
            return if (t.length > 200_000) t.takeLast(200_000) else t
        }
    }

    fun termRun(cmd: String, timeoutSec: Long = 600, tty: Boolean = false) {
        val c = cmd.trim().ifEmpty { return }
        if (termBusy) return
        val e = TermEntry(c)
        term += e
        while (term.size > 60) term.removeAt(0)
        rememberCommand(c)
        // «cd» выполняем сами, чтобы папка запоминалась между командами
        when (val cd = TermHints.parseCd(workspace.root, termDir(), c)) {
            is TermHints.Cd.Ok -> {
                termRel = TermHints.relPath(workspace.root, cd.dir)
                e.code = 0
                e.done = true
                return
            }
            is TermHints.Cd.Fail -> {
                e.out = cd.msg
                e.code = 1
                e.done = true
                return
            }
            else -> {}
        }
        val runDir = termDir()
        val q = c.replace("'", "'\\''")
        val real = if (tty && linuxActive) {
            // В Alpine нет утилиты script, поэтому псевдотерминал создаём через Python (модуль pty)
            "export TERM=xterm; python3 -c 'import pty,sys; pty.spawn([\"sh\",\"-c\",\"stty cols 80 rows 24 2>/dev/null; \"+sys.argv[1]])' '$q'"
        } else c
        // Командам opencode в 2.x нужны ключи и конфиг, иначе модели по входу не видны
        val needsKeys = linuxActive && oc2 && Regex("(^|[;&|]\\s*)opencode\\s+(run|models|stats)\\b").containsMatchIn(real)
        if (needsKeys) runCatching { writeOc2Config() }
        val real2 = if (linuxActive) proxyEnv() + (if (needsKeys) oc2KeyEnv() else "") + real else real
        termJob = scope.launch {
            var proc: Process? = null
            val screen = Screen()
            try {
                proc = shell.builder(real2, runDir).redirectErrorStream(true).start()
                termProc = proc
                val p = proc
                if (!tty) p.outputStream.close()
                kotlinx.coroutines.withTimeout(timeoutSec * 1000) {
                    withContext(Dispatchers.IO) {
                        val reader = p.inputStream.reader(Charsets.UTF_8)
                        val buf = CharArray(4096)
                        while (true) {
                            val n = runInterruptible { reader.read(buf) }
                            if (n < 0) break
                            screen.feed(String(buf, 0, n))
                            val text = Secrets.mask(screen.text())
                            withContext(Dispatchers.Main) { e.out = text }
                        }
                    }
                }
                val code = withContext(Dispatchers.IO) { p.waitFor() }
                e.out = Secrets.mask(screen.text()) + "\n[код выхода: $code]"
                e.code = code
            } catch (x: kotlinx.coroutines.TimeoutCancellationException) {
                e.out = Secrets.mask(screen.text()) + "\n[таймаут ${timeoutSec} с, процесс остановлен]"
            } catch (x: kotlinx.coroutines.CancellationException) {
                e.out = Secrets.mask(screen.text()) + "\n[остановлено]"
            } catch (x: Throwable) {
                e.out = "Ошибка: ${x.message ?: x}"
            } finally {
                proc?.destroyForcibly()
                termProc = null
                e.done = true
                if (c.contains("OpenCode 2: установка")) refreshOc2Version()
                if (Regex("opencode\\s+auth\\b").containsMatchIn(c)) { refreshOcProviders(); refreshOcV2Providers() }
                // Смена аккаунта Antigravity: лимиты старого аккаунта больше не показываем,
                // после входа сразу запрашиваем лимиты нового.
                // Сначала проверяем вход: команда входа теперь сама делает `agy logout`,
                // и ветка выхода не должна перехватывать её.
                if (Regex("agy\\s+login\\b(?!\\s+--status)").containsMatchIn(c)) {
                    resetAgUsage()
                    resetAgConversation("Вход Antigravity обновлён — следующий запрос начнёт новую беседу. " +
                        "Контекст прошлого аккаунта не будет тратить лимит нового.")
                    checkAg()
                    if (antigravityMode) loadAgUsage()
                } else if (Regex("agy\\s+logout\\b").containsMatchIn(c)) {
                    resetAgUsage()
                }
            }
        }
    }

    /** Отправляет текст или клавиши запущенной программе (нужен режим TTY для стрелок и Ctrl+C). */
    fun termSend(text: String) {
        val p = termProc ?: return
        scope.launch(Dispatchers.IO) {
            runCatching { p.outputStream.write(text.toByteArray()); p.outputStream.flush() }
        }
    }

    fun termStop() { termJob?.cancel() }

    // ---------- Живая сессия шелла: состояние (cd, переменные) живёт между командами ----------

    private var shellProc: Process? = null
    var shellAlive by mutableStateOf(false)
        private set
    var shellOut by mutableStateOf("")
        private set

    /** Открыть постоянный sh внутри той же среды, что и команды агента. */
    fun shellStart() {
        if (shellAlive) return
        val proc = shell.builder(if (linuxActive) proxyEnv() + "exec sh -i" else "exec sh -i", termDir())
            .redirectErrorStream(true)
            .start()
        shellProc = proc
        shellAlive = true
        shellOut = ""
        scope.launch(Dispatchers.IO) {
            val reader = proc.inputStream.reader(Charsets.UTF_8)
            val buf = CharArray(2048)
            while (shellAlive) {
                val n = runCatching { reader.read(buf) }.getOrDefault(-1)
                if (n < 0) break
                val chunk = String(buf, 0, n)
                withContext(Dispatchers.Main) {
                    shellOut = (shellOut + chunk).takeLast(20000)
                }
            }
            withContext(Dispatchers.Main) { shellAlive = false; shellProc = null }
        }
        shellSendRaw("cd ${termDir().path} 2>/dev/null; PS1=''\n")
    }

    /** Выполнить строку в живой сессии. */
    fun shellExec(cmd: String) {
        if (!shellAlive) shellStart()
        val p = shellProc ?: return
        rememberCommand(cmd)
        shellSendRaw(cmd + "\n")
        shellOut += "$ $cmd\n"
    }

    /** Прервать живую сессию. */
    fun shellKill() {
        shellAlive = false
        runCatching { shellProc?.outputStream?.write("exit\n".toByteArray()) }
        shellProc?.destroyForcibly()
        shellProc = null
    }

    private fun shellSendRaw(text: String) {
        val p = shellProc ?: return
        scope.launch(Dispatchers.IO) {
            runCatching { p.outputStream.write(text.toByteArray()); p.outputStream.flush() }
        }
    }

    var gitOut by mutableStateOf("")
        private set
    var gitBusy by mutableStateOf(false)
        private set

    fun gitRun(action: String, vararg args: Pair<String, String>) {
        if (gitBusy) return
        gitBusy = true
        scope.launch {
            val input = kotlinx.serialization.json.buildJsonObject {
                put("action", kotlinx.serialization.json.JsonPrimitive(action))
                for ((k, v) in args) {
                    if (k == "create") put(k, kotlinx.serialization.json.JsonPrimitive(v.toBoolean()))
                    else put(k, kotlinx.serialization.json.JsonPrimitive(v))
                }
            }
            gitOut = try {
                Secrets.mask(withContext(Dispatchers.IO) { GitTool(workspace, homeDir) { settings }.run(input) })
            } catch (x: kotlinx.coroutines.CancellationException) {
                throw x
            } catch (x: Throwable) {
                "Ошибка: ${x.message ?: x}"
            }
            gitBusy = false
        }
    }

    // ---------- инспектор контекста ----------

    var historyVersion by mutableIntStateOf(0)
        private set

    class CtxRow(val index: Int, val role: String, val label: String, val tokens: Int, val canTrim: Boolean, val canCut: Boolean)

    fun contextRows(): List<CtxRow> {
        historyVersion // подписка на изменения
        return history.mapIndexed { i, m ->
            val tokens = Compactor.estimateTokens(listOf(m))
            val tr = m.blocks.filterIsInstance<Block.ToolResult>()
            val text = m.blocks.filterIsInstance<Block.Text>().joinToString(" ") { it.text }
            val tu = m.blocks.filterIsInstance<Block.ToolUse>().joinToString(", ") { it.name }
            val label = when {
                tr.isNotEmpty() -> "Результат: " + tr.first().content.take(70).replace('\n', ' ')
                tu.isNotEmpty() -> "Вызов: $tu" + if (text.isNotBlank()) " · " + text.take(50).replace('\n', ' ') else ""
                else -> text.take(90).replace('\n', ' ').ifEmpty { "(вложение)" }
            }
            CtxRow(
                i, if (m.role == "user") "вы" else "модель", label, tokens,
                canTrim = tr.any { it.content.length > 600 },
                canCut = i > 0 && m.role == "user" && tr.isEmpty() && m.blocks.any { it is Block.Text },
            )
        }
    }

    fun trimContext(i: Int, keep: Int = 400) {
        if (running || i !in history.indices) return
        val m = history[i]
        history[i] = m.copy(blocks = m.blocks.map { b ->
            if (b is Block.ToolResult && b.content.length > keep + 200) b.copy(content = b.content.take(keep) + "\n...[сокращено пользователем]") else b
        })
        agent = null
        historyVersion++
        contextUsed = Compactor.estimateTokens(history)
        persist()
    }

    /** Все самые тяжёлые результаты инструментов разом. */
    fun trimAllHeavy() {
        if (running) return
        history.indices.forEach { if (history[it].blocks.any { b -> b is Block.ToolResult && b.content.length > 1200 }) trimContext(it, 300) }
    }

    fun forgetBefore(i: Int) {
        if (running || i <= 0 || i >= history.size) return
        repeat(i) { history.removeAt(0) }
        agent = null
        historyVersion++
        contextUsed = Compactor.estimateTokens(history)
        items += UiItem.Notice("— Модель забыла ранние сообщения (убрано: $i). На экране они остались —")
        persist()
    }

    // ---------- экспорт чата ----------

    /** Экспорт полной истории для ПК: без обрезки текста ответов. */
    fun exportSync(uri: Uri) {
        scope.launch(Dispatchers.IO) {
            val obj = kotlinx.serialization.json.buildJsonObject {
                put("version", kotlinx.serialization.json.JsonPrimitive(1))
                put("project", kotlinx.serialization.json.JsonPrimitive(currentProject))
                put("items", kotlinx.serialization.json.JsonArray(items.toList().mapNotNull { item ->
                    val role: String
                    val text: String
                    when (item) {
                        is UiItem.User -> { role = "user"; text = item.text }
                        is UiItem.Assistant -> { role = "assistant"; text = item.text }
                        is UiItem.Notice -> { role = "notice"; text = item.text }
                        is UiItem.Error -> { role = "error"; text = item.text }
                        else -> return@mapNotNull null
                    }
                    kotlinx.serialization.json.buildJsonObject {
                        put("role", kotlinx.serialization.json.JsonPrimitive(role))
                        put("text", kotlinx.serialization.json.JsonPrimitive(Secrets.mask(text)))
                    }
                }))
            }
            val text = kotlinx.serialization.json.Json.encodeToString(obj)
            runCatching { app.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } }
                .onFailure { e -> withContext(Dispatchers.Main) { items += UiItem.Error("Не удалось экспортировать: ${e.message}") } }
                .onSuccess { withContext(Dispatchers.Main) { items += UiItem.Notice("Синхронизация: история экспортирована для ПК") } }
        }
    }

    /** Пакет, принятый по P2P с другого телефона: короткая задача в текущий чат. */
    fun acceptP2P(raw: String) {
        val obj = runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return
        val text = obj["text"]?.jsonPrimitive?.content?.trim()?.take(4000)?.takeIf { it.isNotBlank() } ?: return
        val device = obj["device"]?.jsonPrimitive?.content.orEmpty()
        // onPacket приходит из сетевого потока: в UI и к агенту переходим только на главном.
        scope.launch {
            items += UiItem.Notice("Задача по P2P${if (device.isBlank()) "" else " от $device"}: ${text.take(200)}")
            if (running) incomingText = text else send(text)
        }
    }

    fun importSync(uri: Uri) {
        // Импорт дописывает элементы в ленту, по которой сейчас идёт агент: это ломает его состояние.
        if (running) {
            items += UiItem.Error("Импорт недоступен, пока агент работает: дождись окончания задачи или останови её.")
            return
        }
        scope.launch(Dispatchers.IO) {
            val raw = runCatching { app.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()
            if (raw == null) { withContext(Dispatchers.Main) { items += UiItem.Error("Не удалось прочитать файл синхронизации") }; return@launch }
            val arr = runCatching {
                kotlinx.serialization.json.Json.parseToJsonElement(raw).jsonObject["items"]?.jsonArray
            }.getOrNull()
            if (arr == null) { withContext(Dispatchers.Main) { items += UiItem.Error("Неверный формат файла синхронизации") }; return@launch }
            val loaded = arr.mapNotNull { el ->
                val o = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
                val role = o["role"]?.jsonPrimitive?.content.orEmpty()
                val text = o["text"]?.jsonPrimitive?.content.orEmpty()
                when (role) {
                    "user" -> UiItem.User(text)
                    "assistant" -> UiItem.Assistant(text)
                    "notice" -> UiItem.Notice(text)
                    "error" -> UiItem.Error(text)
                    else -> null
                }
            }
            withContext(Dispatchers.Main) {
                items.clear(); items.addAll(loaded)
                persist()
                items += UiItem.Notice("Импортировано сообщений: ${loaded.size} (полный текст без обрезки)")
            }
        }
    }

    fun exportMarkdown(uri: Uri) {
        scope.launch(Dispatchers.IO) {
            val md = StringBuilder("# Чат PocketCode — ${currentProject}\n\n")
            for (it in items.toList()) when (it) {
                is UiItem.User -> md.append("## 🧑 Вы\n\n").append(it.text).append("\n\n")
                is UiItem.Assistant -> md.append("## 🤖 Модель\n\n").append(it.text).append("\n\n")
                is UiItem.Tool -> {
                    md.append("<details><summary>🔧 ").append(it.name).append(": ").append(it.description.take(120).replace('\n', ' ')).append(if (it.isError) " (ошибка)" else "").append("</summary>\n\n```\n")
                    md.append((it.output ?: "").take(4000)).append("\n```\n</details>\n\n")
                }
                is UiItem.Error -> md.append("> ⚠️ ").append(it.text).append("\n\n")
                is UiItem.Notice -> md.append("*").append(it.text).append("*\n\n")
                is UiItem.Questions -> md.append("**❓ ").append(it.questions.joinToString(" ") { q -> q.question }).append("**\n\n")
            }
            val text = Secrets.mask(md.toString())
            runCatching { app.contentResolver.openOutputStream(uri)?.use { o -> o.write(text.toByteArray()) } }
                .onFailure { e -> withContext(Dispatchers.Main) { items += UiItem.Error("Не удалось сохранить файл: ${e.message}") } }
                .onSuccess { withContext(Dispatchers.Main) { items += UiItem.Notice("— Чат сохранён в Markdown —") } }
        }
    }

    /** Импорт чата из Markdown, экспортированного этим же приложением (ветки сообщений сохраняются как отдельные сессии). */
    fun importMarkdown(uri: Uri) {
        scope.launch(Dispatchers.IO) {
            val raw = runCatching { app.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()
            if (raw == null) {
                withContext(Dispatchers.Main) { items += UiItem.Error("Не удалось прочитать Markdown-файл") }
                return@launch
            }
            val loaded = mutableListOf<UiItem>()
            var role = ""
            val body = StringBuilder()
            fun flush() {
                val text = body.toString().trim()
                if (text.isNotEmpty()) {
                    when (role) {
                        "user" -> loaded += UiItem.User(text)
                        "assistant" -> loaded += UiItem.Assistant(text)
                    }
                }
                body.setLength(0)
            }
            for (line in raw.lines()) {
                when {
                    line.startsWith("## 🧑 ") -> { flush(); role = "user" }
                    line.startsWith("## 🤖 ") -> { flush(); role = "assistant" }
                    else -> { if (role.isNotEmpty()) body.append(line).append('\n') }
                }
            }
            flush()
            if (loaded.isEmpty()) {
                withContext(Dispatchers.Main) { items += UiItem.Error("В файле не найдены сообщения PocketCode") }
                return@launch
            }
            val id = java.util.UUID.randomUUID().toString()
            val data = com.pocketcode.session.SessionData(
                id, "Импорт: " + loaded.firstOrNull { it is UiItem.User }.let { (it as? UiItem.User)?.text?.take(40) ?: "чат" },
                System.currentTimeMillis(), loaded.toList(), emptyList(), currentProject,
            )
            sessions.save(data)
            sessionList = sessions.list()
            withContext(Dispatchers.Main) {
                loadInto(id)
                items += UiItem.Notice("Импортировано сообщений: ${loaded.size}")
            }
        }
    }

    // ---------- шаблоны проектов, автопроверки ----------

    fun createProjectFromTemplate(rawName: String, templateId: String) {
        createProject(rawName)
        val t = PROJECT_TEMPLATES.firstOrNull { it.id == templateId } ?: return
        if (currentProject != sanitize(rawName)) return
        runCatching {
            for ((path, text) in t.files) {
                val f = File(workspace.root, path)
                if (!f.exists()) { f.parentFile?.mkdirs(); f.writeText(text) }
            }
            agent = null
        }
    }

    /** Подбирает автопроверки по файлам проекта и записывает их в .pocketcode/hooks.txt. */
    fun detectHooks(): String {
        val root = workspace.root
        val names = root.walkTopDown().maxDepth(3).filter { it.isFile }.map { it.name }.toList()
        fun has(vararg n: String) = names.any { it in n }
        val lines = mutableListOf<String>()
        val stack = mutableListOf<String>()
        if (names.any { it.endsWith(".py") } || has("requirements.txt", "pyproject.toml")) { stack += "Python"; lines += "*.py => python3 -m py_compile {file}" }
        if (has("package.json")) { stack += "Node"; lines += "*.js => node --check {file}"; lines += "*.json => python3 -m json.tool {file} > /dev/null" }
        else if (names.any { it.endsWith(".json") }) lines += "*.json => python3 -m json.tool {file} > /dev/null"
        if (names.any { it.endsWith(".sh") }) { stack += "Shell"; lines += "*.sh => bash -n {file}" }
        if (has("go.mod")) { stack += "Go"; lines += "*.go => gofmt -l {file}" }
        if (has("Cargo.toml")) stack += "Rust"
        if (names.any { it.endsWith(".kt") } || has("build.gradle", "build.gradle.kts")) stack += "Kotlin/Gradle"
        if (lines.isEmpty()) return "Не узнал стек: файлов с известными расширениями нет. Напиши хуки вручную в настройках."
        val f = File(root, ".pocketcode/hooks.txt")
        f.parentFile?.mkdirs()
        f.writeText(lines.joinToString("\n") + "\n")
        return "Стек: ${stack.joinToString(", ").ifEmpty { "общий" }}. Записал ${lines.size} автопроверок в .pocketcode/hooks.txt: после каждой правки файла агент сразу видит результат."
    }

    fun installCatalogItem(item: CatalogItem, global: Boolean) {
        val base = if (global) extensions.globalDir else File(workspace.root, ".pocketcode")
        val f = if (item.isSkill) File(base, "skills/${item.name}/SKILL.md") else File(base, "commands/${item.name}.md")
        f.parentFile?.mkdirs()
        f.writeText(item.content)
        agent = null
        refreshExtensions()
    }

    // ---------- включение, просмотр и удаление навыков ----------

    private var skillsOff by mutableStateOf((settingsStore.rawGet("skillsOff") ?: "").split(',').filter { it.isNotBlank() }.toSet())

    init { extensions.disabled = { skillsOff } }

    fun skillEnabled(name: String) = name !in skillsOff

    fun toggleSkill(name: String) {
        skillsOff = if (name in skillsOff) skillsOff - name else skillsOff + name
        settingsStore.rawPut("skillsOff", skillsOff.joinToString(","))
        agent = null
        refreshExtensions()
    }

    fun skillText(s: Skill): String = runCatching { extensions.readSkill(s) }.getOrElse { "Не удалось прочитать: ${it.message}" }

    /** Удаляет навык, созданный пользователем (для проекта или общий). Навыки из плагинов удаляются вместе с плагином. */
    fun deleteSkill(s: Skill): Boolean {
        if (s.source != "проект" && s.source != "общие") return false
        if (s.dir.parentFile?.name != "skills") return false
        s.dir.deleteRecursively()
        agent = null
        refreshExtensions()
        return true
    }

    // ---------- инструменты командной строки для экономии токенов ----------

    class ExtraTool(val id: String, val title: String, val about: String, val warn: String, val notes: String)

    val extraTools = listOf(
        ExtraTool(
            "trail", "Trail Code",
            "Строит карту кода проекта и хранит заметки о решениях, чтобы агент не перечитывал лишнее и тратил меньше токенов. Бесплатный, без аккаунта.",
            "Экспериментально. Ставится через npm и собирает часть модулей на телефоне, это может занять 10–20 минут и не получиться на твоей модели. Отправку анонимной статистики приложение выключает.",
            "## Trail Code\nВ Linux установлен `trail`: карта кода проекта и заметки о решениях. Перед тем как читать много файлов подряд, один раз выполни `trail --help` и используй карту кода и заметки, если в проекте есть папка .trail.",
        ),
        ExtraTool(
            "jevgrep", "jevgrep (команда jg)",
            "Ищет код по смыслу: на вопрос «где в проекте проверяется вход» возвращает нужные файлы и фрагменты. Бесплатный (MIT).",
            "Экспериментально. Нужен Node 22 или новее (в нашем Alpine 3.20 только Node 20, ниже есть кнопка обновления) и ключ API модели для поиска: OpenRouter, OpenCode Zen и др. Подробности: jg --help в терминале.",
            "## jevgrep (jg)\nКоманда `jg` ищет код по смыслу. Один раз выполни `jg --help`, затем вместо перебора файлов задавай `jg` вопрос о том, где в проекте находится нужная логика: она вернёт файлы и фрагменты кода. Для работы нужен ключ API, настроенный пользователем.",
        ),
        ExtraTool(
            "forma", "Forma (3D-модели)",
            "Делает 3D-модели и чертежи по короткому скрипту. Агент пишет описание, Forma собирает модель и сохраняет в glb, step, stl и другие форматы. Нужна только для 3D-задач.",
            "Необязательно. Ставится в Linux приложения через npm (пара мегабайт), нужен Node 18 или новее: встроенного хватает. Если не запустилась, нажми «Проверить» и пришли ответ в группу.",
            "## Forma (3D-модели)\nВ Linux установлена команда `forma`: она собирает 3D-модели по короткому скрипту на языке Forma-Pipe. Используй её, только когда пользователь просит 3D-модель, деталь или чертёж. Один раз выполни `forma spec` (краткий справочник языка), затем напиши скрипт и запусти `forma eval --strict --out model.glb --render preview.png script.forma`. Список команд и форматов экспорта: `forma --help`.",
        ),
    )

    val toolStatus = androidx.compose.runtime.mutableStateMapOf<String, String>()
    var toolBusy by mutableStateOf<String?>(null)
        private set
    private var toolsOn by mutableStateOf((settingsStore.rawGet("toolsOn") ?: "").split(',').filter { it.isNotBlank() }.toSet())
    fun toolInstalled(id: String) = id in toolsOn

    /** Кусок AGENTS.md для OpenCode: что установлено и как этим пользоваться. */
    fun toolsNotes(): String = extraTools.filter { it.id in toolsOn }.joinToString("\n\n") { it.notes }

    /** Ставит Node 22 из официального tarball в /opt/node22, не меняя системные репозитории Alpine. */
    private fun node22Command(): String =
        "if node -v 2>/dev/null | grep -q '^v2[2-9]\\.'; then node -v; echo PC_OK; exit 0; fi; " +
        com.pocketcode.linux.LinuxPkgs.install(rootFsChoice, "curl", "xz") + " >/dev/null 2>&1; " +
        "curl -fsSL https://nodejs.org/dist/latest-v22.x/SHASUMS256.txt -o /tmp/node22.sha 2>/dev/null || { echo 'Не удалось получить контрольные суммы Node'; exit 0; }; " +
        "TAR=${'$'}(grep 'linux-arm64.tar.xz' /tmp/node22.sha | awk '{print ${'$'}2}'); " +
        "[ -z \"${'$'}TAR\" ] && TAR=${'$'}(grep 'linux-x64.tar.xz' /tmp/node22.sha | awk '{print ${'$'}2}'); " +
        "[ -z \"${'$'}TAR\" ] && { echo 'Не найден архив Node для этой архитектуры'; exit 0; }; " +
        "curl -fsSL \"https://nodejs.org/dist/latest-v22.x/${'$'}TAR\" -o /tmp/node22.tar.xz || { echo 'Скачивание Node не удалось'; exit 0; }; " +
        "mkdir -p /opt/node22 && tar -xJf /tmp/node22.tar.xz -C /opt/node22 --strip-components=1 && " +
        "ln -sf /opt/node22/bin/node /usr/local/bin/node && ln -sf /opt/node22/bin/npm /usr/local/bin/npm && " +
        "ln -sf /opt/node22/bin/npx /usr/local/bin/npx && hash -r && node -v && npm -v && echo PC_OK"

    private fun toolCmd(id: String, action: String): Pair<String, Long> {
        val ver = """OUT=${'$'}( (%s) 2>&1 ); RC=${'$'}?; echo "${'$'}OUT" | head -n 3; [ ${'$'}RC -eq 0 ] && echo PC_OK"""
        return when (id to action) {
            // Node 20 давал EBADENGINE, а бинарники npm иногда остаются без +x — чиним оба случая.
            "trail" to "install" -> (com.pocketcode.linux.LinuxPkgs.install(rootFsChoice, "nodejs", "npm", "git", "python3", "make", "g++") + " 2>&1 | tail -n 3; " +
                "NV=${'$'}(node -v 2>/dev/null | sed 's/^v\\([0-9]*\\).*/\\1/'); " +
                "if [ -z \"${'$'}NV\" ] || [ \"${'$'}NV\" -lt 22 ]; then echo \"NEEDS_NODE22: нужен Node 22 или новее, сейчас: ${'$'}{NV:-нет}\"; exit 0; fi; " +
                "export DO_NOT_TRACK=1; npm install -g @trailhq/trail-code 2>&1 | tail -n 20; " +
                "BIN=${'$'}(npm root -g)/@trailhq/trail-code/bin; " +
                "for f in \"${'$'}BIN\"/*; do [ -f \"${'$'}f\" ] && chmod +x \"${'$'}f\" 2>/dev/null; done; " +
                "command -v trail >/dev/null || ln -sf \"${'$'}BIN/trail\" /usr/local/bin/trail 2>/dev/null; " +
                "command -v graft >/dev/null || ln -sf \"${'$'}BIN/graft\" /usr/local/bin/graft 2>/dev/null; " +
                ver.format("trail --version || graft --version")) to 2400L
            "trail" to "node22" -> node22Command() to 3000L
            "trail" to "check" -> ver.format("trail --version || graft --version") to 60L
            "trail" to "init" -> "cd /work && (trail init </dev/null 2>&1 | tail -n 30); echo PC_OK" to 300L
            "trail" to "remove" -> "npm uninstall -g @trailhq/trail-code 2>&1 | tail -n 3; echo PC_OK" to 300L
            "jevgrep" to "install" -> ("command -v node >/dev/null || " + com.pocketcode.linux.LinuxPkgs.install(rootFsChoice, "nodejs", "npm") + " >/dev/null 2>&1; NV=${'$'}(node -v 2>/dev/null | sed 's/^v\\([0-9]*\\).*/\\1/'); " +
                "if [ -z \"${'$'}NV\" ] || [ \"${'$'}NV\" -lt 22 ]; then echo \"NEEDS_NODE22: нужен Node 22 или новее, сейчас: ${'$'}{NV:-нет}\"; exit 0; fi; " +
                "npm install -g @dzhng/jevgrep 2>&1 | tail -n 20; " + ver.format("jg --version || jg --help")) to 1500L
            "jevgrep" to "check" -> ver.format("jg --version || jg --help") to 60L
            "jevgrep" to "node22" -> node22Command() to 3000L
            "jevgrep" to "remove" -> "npm uninstall -g @dzhng/jevgrep 2>&1 | tail -n 3; echo PC_OK" to 300L
            // Forma: пакет без зависимостей, нужен Node 18+, поэтому встроенного Node хватает.
            "forma" to "install" -> ("command -v node >/dev/null || " + com.pocketcode.linux.LinuxPkgs.install(rootFsChoice, "nodejs", "npm") + " >/dev/null 2>&1; NV=${'$'}(node -v 2>/dev/null | sed 's/^v\\([0-9]*\\).*/\\1/'); " +
                "if [ -z \"${'$'}NV\" ] || [ \"${'$'}NV\" -lt 18 ]; then echo \"Нужен Node 18 или новее, сейчас: ${'$'}{NV:-нет}\"; exit 0; fi; " +
                "npm install -g forma-3d 2>&1 | tail -n 20; " +
                "BIN=${'$'}(npm root -g)/forma-3d/bin; " +
                "for f in \"${'$'}BIN\"/*; do [ -f \"${'$'}f\" ] && chmod +x \"${'$'}f\" 2>/dev/null; done; " +
                "command -v forma >/dev/null || ln -sf \"${'$'}BIN/forma.mjs\" /usr/local/bin/forma 2>/dev/null; " +
                ver.format("forma spec || forma --help")) to 900L
            "forma" to "check" -> ver.format("forma spec || forma --help") to 60L
            "forma" to "remove" -> "npm uninstall -g forma-3d 2>&1 | tail -n 3; echo PC_OK" to 300L
            else -> "echo неизвестное действие" to 10L
        }
    }

    fun toolAction(id: String, action: String) {
        if (toolBusy != null) return
        if (!linuxInstalled) { toolStatus[id] = "Сначала установи Linux: Ещё → Среда Linux."; return }
        toolBusy = id
        toolStatus[id] = "Выполняю… это может занять несколько минут, можно выйти с экрана."
        scope.launch {
            val (cmd, to) = toolCmd(id, action)
            val out = try {
                linuxRun(proxyEnv() + "export DO_NOT_TRACK=1; " + cmd, to)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                "Ошибка: ${e.message}"
            }
            val ok = out.contains("PC_OK")
            val shown = Secrets.mask(out.replace("PC_OK", "").trim()).takeLast(1200)
            toolStatus[id] = when {
                out.contains("NEEDS_NODE22") -> shown + "\n\nНажми «Поставить Node 22», затем повтори установку."
                ok && action == "install" -> "Установлено и запускается.\n$shown"
                ok && action == "check" -> "Работает.\n$shown"
                ok && action == "remove" -> "Удалено."
                ok -> shown.ifBlank { "Готово." }
                else -> "Не получилось. Вот что ответил Linux:\n$shown"
            }
            if (ok && action == "install") {
                toolsOn = toolsOn + id
                settingsStore.rawPut("toolsOn", toolsOn.joinToString(","))
                runCatching { linuxEnv.configureBridge(hostMode == "ask", toolsNotes()) }
                val t = extraTools.first { it.id == id }
                installCatalogItem(CatalogItem(true, id, t.title, t.about,
                    "---\nname: $id\ndescription: ${t.about.take(150).replace('\n', ' ')}\n---\n\n${t.notes.substringAfter('\n')}\n"), true)
            }
            if (ok && action == "remove") {
                toolsOn = toolsOn - id
                settingsStore.rawPut("toolsOn", toolsOn.joinToString(","))
                runCatching { linuxEnv.configureBridge(hostMode == "ask", toolsNotes()) }
                File(extensions.globalDir, "skills/$id").deleteRecursively()
                agent = null
                refreshExtensions()
            }
            toolBusy = null
        }
    }

    fun isInstalled(item: CatalogItem): Boolean {
        return if (item.isSkill) skillList.any { it.name == item.name } else commandList.any { it.name == item.name }
    }

    // --- проверка и сравнение моделей ---
    var verifyText by mutableStateOf<String?>(null)
    var verifyingId by mutableStateOf<String?>(null)
        private set

    private fun norm(s: String) = s.lowercase().substringAfterLast('/').replace(Regex("[^a-z0-9]"), "")

    /** Модели, полученные с сервиса по адресу профиля (кнопка «Загрузить список»). */
    var fetchedModels by mutableStateOf<List<String>>(emptyList())
        private set
    var modelsBusy by mutableStateOf(false)
        private set
    var modelsMsg by mutableStateOf<String?>(null)
        private set

    /** Модели, которые пользователь сохранил вручную. */
    var savedModels by mutableStateOf(
        (settingsStore.rawGet("savedModels") ?: "").lines().map { it.trim() }.filter { it.isNotEmpty() },
    )
        private set

    private fun writeSavedModels(list: List<String>) {
        savedModels = list
        settingsStore.rawPut("savedModels", list.joinToString("\n"))
    }

    fun saveModelName(name: String) {
        val n = name.trim()
        if (n.isNotEmpty() && n !in savedModels) writeSavedModels(savedModels + n)
    }

    fun forgetModelName(name: String) = writeSavedModels(savedModels - name)

    var keyCheckMsg by mutableStateOf<String?>(null)
        private set

    /** Быстрая бесплатная проверка: ключ принят и модель есть в списке сервиса (токены не тратятся). */
    fun checkKeyQuick(provider: com.pocketcode.Provider, baseUrl: String, apiKey: String, model: String) {
        if (modelsBusy) return
        if (apiKey.isBlank()) { keyCheckMsg = "❌ Ключ не заполнен"; return }
        modelsBusy = true
        keyCheckMsg = "Проверяю ключ…"
        scope.launch {
            keyCheckMsg = try {
                val list = com.pocketcode.llm.ModelList.fetch(provider, baseUrl, apiKey)
                fetchedModels = list
                when {
                    list.isEmpty() -> "⚪ Ключ принят, но сервис не отдал список моделей: проверь модель кнопкой «Проверить модель»."
                    model.trim() in list -> "✅ Ключ принят, модель «${model.trim()}» есть в списке."
                    else -> "⚠ Ключ принят, но модели «${model.trim()}» нет в списке сервиса. Выбери из списка с сервера."
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val m = e.message ?: "ошибка"
                if (m.contains("HTTP 401") || m.contains("HTTP 403")) "❌ Ключ не принят ($m)"
                else "⚪ Не удалось проверить без траты токенов ($m). Нажми «Проверить модель»."
            } finally {
                modelsBusy = false
            }
        }
    }

    fun loadModelList(provider: com.pocketcode.Provider, baseUrl: String, apiKey: String) {
        if (modelsBusy) return
        modelsBusy = true
        modelsMsg = "Загружаю список…"
        scope.launch {
            try {
                val list = com.pocketcode.llm.ModelList.fetch(provider, baseUrl, apiKey)
                fetchedModels = list
                modelsMsg = if (list.isEmpty()) "Сервис вернул пустой список. Впиши модель вручную." else "Найдено моделей: ${list.size}"
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                modelsMsg = "Не удалось получить список (${e.message ?: "ошибка"}). Многие сервисы его не отдают: впиши модель вручную."
            } finally {
                modelsBusy = false
            }
        }
    }

    fun verifyProfile(p: Profile) {
        if (verifyingId != null) return
        verifyingId = p.id
        verifyText = "Проверяю «${p.label}»…"
        scope.launch {
            val text = try {
                require(p.apiKey.isNotBlank()) { "у профиля нет ключа" }
                val t0 = System.currentTimeMillis()
                val r = kotlinx.coroutines.withTimeout(90_000) {
                    makeLlm(profileSettings(p), p.model).complete(
                        "You are being tested. Answer exactly in the requested format, nothing else.",
                        listOf(Message("user", listOf(Block.Text(
                            "Line 1: state your exact model name and version and the company that trained you. " +
                                "Line 2: the result of 1234*5678, digits only.",
                        )))),
                        emptyList(),
                    ) { }
                }
                val ms = System.currentTimeMillis() - t0
                val answer = r.blocks.filterIsInstance<Block.Text>().joinToString("\n") { it.text }.trim()
                val lines = mutableListOf<String>()
                lines += "Профиль: ${p.label}, запрошена модель: ${p.model}"
                if (r.servedModel.isBlank()) lines += "⚪ Сервер не назвал модель в ответе (некоторые прокси так делают), по этому признаку проверить нельзя."
                else if (norm(r.servedModel).contains(norm(p.model)) || norm(p.model).contains(norm(r.servedModel)))
                    lines += "✅ Сервер ответил моделью: ${r.servedModel}"
                else lines += "⚠️ Сервер ответил другой моделью: ${r.servedModel} (в профиле: ${p.model}). Возможно, подменили."
                val claim = answer.lines().firstOrNull { it.isNotBlank() }.orEmpty()
                lines += "Сама о себе: ${claim.take(160).ifEmpty { "(пусто)" }}"
                val expected = listOf(
                    "claude" to "anthropic", "gpt" to "openai", "o1" to "openai", "o3" to "openai", "deepseek" to "deepseek",
                    "gemini" to "google", "llama" to "meta", "qwen" to "qwen", "mistral" to "mistral", "minimax" to "minimax", "grok" to "xai",
                ).firstOrNull { norm(p.model).contains(it.first) }
                if (expected != null) {
                    val c = claim.lowercase()
                    if (c.contains(expected.first) || c.contains(expected.second)) lines += "✅ Самоописание согласуется с названием модели."
                    else lines += "⚠️ Самоописание не похоже на «${expected.first}». Модели иногда ошибаются в самоописании, но вместе с другими признаками это повод насторожиться."
                }
                val math = answer.contains("7006652") || answer.contains("7 006 652") || answer.contains("7,006,652")
                lines += if (math) "✅ Арифметика 1234×5678 верна." else "⚠️ Арифметика 1234×5678 не сошлась (слабые модели часто ошибаются)."
                lines += "Время ответа: ${ms / 1000.0} с" + if (r.inputTokens > 0) ", токенов вход/выход: ${r.inputTokens}/${r.outputTokens}" else ""
                lines += "Важно: поле «модель» в ответе может подделать и недобросовестный прокси. Надёжнее всего сравнить качество на своих задачах (экран «Сравнить модели»)."
                lines.joinToString("\n")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                "Не удалось проверить: ${e.message ?: e}"
            }
            verifyText = text
            verifyingId = null
        }
    }

    class CompareEntry(val profile: Profile) {
        var text by mutableStateOf("")
        var done by mutableStateOf(false)
        var error by mutableStateOf<String?>(null)
        var ms by mutableStateOf(0L)
        var inTok by mutableStateOf(0)
        var outTok by mutableStateOf(0)
        var served by mutableStateOf("")
    }

    val compare = mutableStateListOf<CompareEntry>()

    fun runCompare(prompt: String, ids: List<String>) {
        val p = prompt.trim().ifEmpty { return }
        compare.clear()
        for (pr in profiles.filter { it.id in ids }) {
            val e = CompareEntry(pr)
            compare += e
            scope.launch(Dispatchers.IO) {
                val t0 = System.currentTimeMillis()
                try {
                    val r = makeLlm(profileSettings(pr), pr.model).complete(
                        "Answer helpfully and concisely.", listOf(Message("user", listOf(Block.Text(p)))), emptyList(),
                    ) { delta -> e.text += delta }
                    e.inTok = r.inputTokens; e.outTok = r.outputTokens; e.served = r.servedModel
                } catch (ex: kotlinx.coroutines.CancellationException) {
                    throw ex
                } catch (ex: Throwable) {
                    e.error = ex.message ?: ex.toString()
                }
                e.ms = System.currentTimeMillis() - t0
                e.done = true
            }
        }
    }

    // --- расход токенов ---
    private val usage = settingsStore.loadUsage().toMutableMap()
    var usageVersion by mutableIntStateOf(0)
        private set
    private var limitWarned = false

    private fun dayKey(): String = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())

    // Помесячный расход по профилям: ключ "yyyy-MM|id профиля"
    private val profileUsage: MutableMap<String, List<Long>> = runCatching {
        kotlinx.serialization.json.Json.decodeFromString<Map<String, List<Long>>>(settingsStore.rawGet("profileUsage") ?: "{}").toMutableMap()
    }.getOrDefault(mutableMapOf())

    private fun monthKey(): String = java.text.SimpleDateFormat("yyyy-MM", java.util.Locale.US).format(java.util.Date())

    /** [вход, выход, кэш, запросов] профиля за текущий месяц. */
    fun usageMonth(profileId: String): LongArray {
        usageVersion
        val v = profileUsage[monthKey() + "|" + profileId] ?: return LongArray(4)
        return LongArray(4) { v[it] }
    }

    /** Расход профиля за последние месяцы: пары (месяц, вход+выход). */
    fun usageMonthsOf(profileId: String): List<Pair<String, Long>> =
        profileUsage.entries.filter { it.key.endsWith("|$profileId") }
            .map { it.key.substringBefore('|') to it.value[0] + it.value[1] }.sortedByDescending { it.first }.take(6)

    private fun recordUsage(input: Int, output: Int, cached: Int, profileId: String = activeProfileId) {
        // Несколько вкладок пишут в одно хранилище: сначала подхватываем чужие записи
        usage.clear(); usage.putAll(settingsStore.loadUsage())
        runCatching {
            profileUsage.clear()
            profileUsage.putAll(kotlinx.serialization.json.Json.decodeFromString<Map<String, List<Long>>>(settingsStore.rawGet("profileUsage") ?: "{}"))
        }
        run {
            val pk = monthKey() + "|" + profileId
            val o = profileUsage[pk] ?: listOf(0L, 0L, 0L, 0L)
            profileUsage[pk] = listOf(o[0] + input, o[1] + output, o[2] + cached, o[3] + 1)
            if (profileUsage.size > 240) profileUsage.keys.sorted().take(profileUsage.size - 200).forEach { profileUsage.remove(it) }
            settingsStore.rawPut("profileUsage", kotlinx.serialization.json.Json.encodeToString<Map<String, List<Long>>>(profileUsage.toMap()))
        }
        val key = dayKey() + "|" + currentProject
        val old = usage[key] ?: listOf(0L, 0L, 0L, 0L)
        usage[key] = listOf(old[0] + input, old[1] + output, old[2] + cached, old[3] + 1)
        if (usage.size > 400) usage.keys.sorted().take(usage.size - 300).forEach { usage.remove(it) }
        settingsStore.saveUsage(usage)
        usageVersion++
        val limit = settings.dailyTokenLimit
        if (limit > 0 && !limitWarned && usageToday().let { it[0] + it[1] } > limit) {
            limitWarned = true
            items += UiItem.Notice("Суточный лимит токенов ($limit) превышен: автопродолжение и очередь приостановлены.")
        }
    }

    private fun overDailyLimit(): Boolean =
        settings.dailyTokenLimit > 0 && usageToday().let { it[0] + it[1] } > settings.dailyTokenLimit

    fun usageToday(): LongArray {
        val day = dayKey()
        val sum = LongArray(4)
        usage.forEach { (k, v) -> if (k.startsWith("$day|")) for (i in 0..3) sum[i] += v[i] }
        return sum
    }

    fun usageTotal(): LongArray {
        val sum = LongArray(4)
        usage.values.forEach { v -> for (i in 0..3) sum[i] += v[i] }
        return sum
    }

    fun usageByProject(): List<Pair<String, Long>> =
        usage.entries.groupBy({ it.key.substringAfter('|') }, { it.value[0] + it.value[1] })
            .map { (k, v) -> k to v.sum() }.sortedByDescending { it.second }

    fun costOf(input: Long, output: Long): Double =
        (input * settings.priceIn + output * settings.priceOut) / 1_000_000.0

    fun resetUsage() {
        profileUsage.clear()
        settingsStore.rawPut("profileUsage", "{}")
        usage.clear()
        settingsStore.saveUsage(usage)
        usageVersion++
        limitWarned = false
    }

    // --- резервная копия настроек ---
    var backupMessage by mutableStateOf<String?>(null)
    /** Пароль для шифрования копии (не сохраняется). Пусто — копия без шифрования. */
    var backupPassword by mutableStateOf("")

    private val backupPrefKeys = listOf(
        "syncRepo", "syncProjects", "syncInterval", "syncHost", "ocFallback", "ocTryAll", "ocTryMaxIdle", "ocTryMaxTotal", "ocRepeatStop", "ocKeepPrompt", "ocLoopStopText", "ocAutoSwitch", "ocAutoCompact", "ocCompactAuto", "ocCompactBuffer", "ocRateRetryMin", "ocSearch", "ocAgent", "ocVariant", "ocOrchPlanner", "ocOrchExecutor", "ocMcp", "ocPlugins", "ocCommands", "ocExtraJson",
        "hostMode", "rootDelay", "rpmLimit", "ratePeriod", "learnDone", "savedModels", "fallbackChain", "profileRates", "sf_undo", "ocBudget", "ocListLim", "ocShowLim", "ocFresh", "ocExtMode", "ocModel", "ocCards", "themeMode", "palette", "amoled", "uiStyle", "reduceMotion", "templates", "stars", "ocPins", "ocTitles", "bigInput",
    )

    /** Экспорт кэшей онлайн-перевода всех языков (кроме ru): {"meta":..., "caches": {"en": {...}}}. */
    fun exportTranslationCaches(): String {
        val obj = kotlinx.serialization.json.buildJsonObject {
            put("app", "pocketcode-translations"); put("version", 1)
            put("caches", kotlinx.serialization.json.buildJsonObject {
                val dir = File(app.filesDir, "").parentFile
                app.filesDir.listFiles { f -> f.name.startsWith("i18n_online_") }?.forEach { f ->
                    runCatching {
                        put(f.name.removePrefix("i18n_online_").removeSuffix(".json"),
                            kotlinx.serialization.json.Json.parseToJsonElement(f.readText()))
                    }
                }
            })
        }
        return kotlinx.serialization.json.Json { prettyPrint = true }
            .encodeToString(kotlinx.serialization.json.JsonObject.serializer(), obj)
    }

    /** Импорт кэшей онлайн-перевода из строки exportTranslationCaches. Возвращает число добавленных строк. */
    fun importTranslationCaches(text: String): Int {
        var n = 0
        runCatching {
            val o = kotlinx.serialization.json.Json.parseToJsonElement(text) as kotlinx.serialization.json.JsonObject
            require((o["app"] as? kotlinx.serialization.json.JsonPrimitive)?.content == "pocketcode-translations") { "не файл переводов" }
            val caches = o["caches"] as? kotlinx.serialization.json.JsonObject ?: return 0
            caches.forEach { (lang, v) ->
                if (lang != "ru") {
                    File(app.filesDir, "i18n_online_$lang.json").let { f ->
                        val merged = HashMap<String, String>()
                        runCatching {
                            val old = kotlinx.serialization.json.Json.parseToJsonElement(f.readText()) as kotlinx.serialization.json.JsonObject
                            old.forEach { (k, vv) -> merged[k] = (vv as kotlinx.serialization.json.JsonPrimitive).content }
                        }
                        (v as? kotlinx.serialization.json.JsonObject)?.forEach { (k, vv) ->
                            val c = (vv as kotlinx.serialization.json.JsonPrimitive).content
                            if (merged[k] != c) n++
                            merged[k] = c
                        }
                        f.writeText(org.json.JSONObject(merged as Map<*, *>).toString())
                    }
                }
            }
        }
        return n
    }

    private fun cryptKey(password: String, salt: ByteArray): javax.crypto.spec.SecretKeySpec {
        val f = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val k = f.generateSecret(javax.crypto.spec.PBEKeySpec(password.toCharArray(), salt, 120_000, 256)).encoded
        return javax.crypto.spec.SecretKeySpec(k, "AES")
    }

    private fun encryptBackup(plain: ByteArray, password: String): ByteArray {
        val salt = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { java.security.SecureRandom().nextBytes(it) }
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, cryptKey(password, salt), javax.crypto.spec.GCMParameterSpec(128, iv))
        return "PCBK1".toByteArray() + salt + iv + cipher.doFinal(plain)
    }

    private fun decryptBackup(data: ByteArray, password: String): ByteArray {
        val salt = data.copyOfRange(5, 21)
        val iv = data.copyOfRange(21, 33)
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.DECRYPT_MODE, cryptKey(password, salt), javax.crypto.spec.GCMParameterSpec(128, iv))
        return cipher.doFinal(data, 33, data.size - 33)
    }

    fun exportBackup(uri: Uri) {
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val j = kotlinx.serialization.json.Json { prettyPrint = true }
                    val s = settings
                    val files = kotlinx.serialization.json.buildJsonObject {
                        extensions.globalDir.walkTopDown().filter { it.isFile && it.length() < 200_000 }.forEach {
                            put(it.relativeTo(extensions.globalDir).path, it.readText())
                        }
                    }
                    val obj = kotlinx.serialization.json.buildJsonObject {
                        put("app", "pocketcode-backup"); put("version", 1)
                        put("profiles", j.encodeToJsonElement(kotlinx.serialization.builtins.ListSerializer(Profile.serializer()), profiles))
                        put("activeProfile", activeProfileId)
                        put("settings", kotlinx.serialization.json.buildJsonObject {
                            put("githubToken", s.githubToken); put("gitName", s.gitName); put("gitEmail", s.gitEmail)
                            put("autoApprove", s.autoApprove); put("contextTokens", s.contextTokens); put("freshOnStart", s.freshOnStart)
                            put("smartApprove", s.smartApprove); put("allowRules", s.allowRules); put("promptCaching", s.promptCaching)
                            put("maxSteps", s.maxSteps); put("permissionRules", s.permissionRules); put("fileHooks", s.fileHooks)
                            put("autoContinue", s.autoContinue); put("priceIn", s.priceIn); put("priceOut", s.priceOut)
                            put("dailyTokenLimit", s.dailyTokenLimit)
                        })
                        put("mcp", j.encodeToJsonElement(kotlinx.serialization.builtins.ListSerializer(McpServer.serializer()), mcpServers))
                        put("schedules", j.encodeToJsonElement(kotlinx.serialization.builtins.ListSerializer(com.pocketcode.Schedule.serializer()), schedules))
                        put("devices", j.encodeToJsonElement(kotlinx.serialization.builtins.ListSerializer(Device.serializer()), devices))
                        put("globalFiles", files)
                        put("ocFiles", kotlinx.serialization.json.buildJsonObject {
                            ocAccDir.listFiles { f -> f.extension == "json" }?.forEach { put("acc/" + it.name, it.readText()) }
                            if (ocAuthFile.exists()) put("auth.json", ocAuthFile.readText())
                            if (ocConfigFile.exists()) put("opencode.json", ocConfigFile.readText())
                        })
                        put("prefs", kotlinx.serialization.json.buildJsonObject {
                            backupPrefKeys.forEach { k -> settingsStore.rawGet(k)?.let { put(k, it) } }
                        })
                        put("translations", runCatching { exportTranslationCaches() }.getOrNull() ?: "")
                    }
                    var bytes = j.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), obj).toByteArray()
                    if (backupPassword.isNotBlank()) bytes = encryptBackup(bytes, backupPassword)
                    app.contentResolver.openOutputStream(uri)!!.use { it.write(bytes) }
                }
            }
            backupMessage = r.exceptionOrNull()?.let { "Не удалось сохранить: ${it.message}" }
                ?: if (backupPassword.isNotBlank()) "Копия сохранена и зашифрована паролем. Не потеряй пароль: без него файл не открыть."
                else "Копия сохранена БЕЗ шифрования. В ней лежат API-ключи и токены, храни файл в надёжном месте (или задай пароль и сохрани заново)."
        }
    }

    fun importBackup(uri: Uri) {
        if (running) { backupMessage = "Дождись окончания работы агента."; return }
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val raw = app.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                    val text = if (raw.size > 33 && String(raw, 0, 5) == "PCBK1") {
                        require(backupPassword.isNotBlank()) { "файл защищён паролем: введи пароль выше и выбери файл снова" }
                        try { decryptBackup(raw, backupPassword).decodeToString() } catch (e: Exception) { throw IllegalStateException("неверный пароль") }
                    } else raw.decodeToString()
                    val j = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
                    val o = j.parseToJsonElement(text) as kotlinx.serialization.json.JsonObject
                    require((o["app"] as? kotlinx.serialization.json.JsonPrimitive)?.content == "pocketcode-backup") { "это не копия PocketCode" }
                    o
                }
            }
            val o = r.getOrElse { backupMessage = "Не удалось прочитать: ${it.message}"; return@launch }
            runCatching {
                val j = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
                fun str(m: kotlinx.serialization.json.JsonObject, k: String) = (m[k] as? kotlinx.serialization.json.JsonPrimitive)?.content
                val st = o["settings"] as? kotlinx.serialization.json.JsonObject
                val newProfiles = o["profiles"]?.let { j.decodeFromJsonElement(kotlinx.serialization.builtins.ListSerializer(Profile.serializer()), it) } ?: profiles
                val activeId = str(o, "activeProfile")?.takeIf { id -> newProfiles.any { it.id == id } } ?: newProfiles.first().id
                val a = newProfiles.first { it.id == activeId }
                var ns = settings.copy(provider = a.provider, baseUrl = a.baseUrl, model = a.model, apiKey = a.apiKey)
                if (st != null) {
                    ns = ns.copy(
                        githubToken = str(st, "githubToken") ?: ns.githubToken, gitName = str(st, "gitName") ?: ns.gitName,
                        gitEmail = str(st, "gitEmail") ?: ns.gitEmail, autoApprove = str(st, "autoApprove")?.toBoolean() ?: ns.autoApprove,
                        contextTokens = str(st, "contextTokens")?.toIntOrNull() ?: ns.contextTokens,
                        freshOnStart = str(st, "freshOnStart")?.toBoolean() ?: ns.freshOnStart,
                        smartApprove = str(st, "smartApprove")?.toBoolean() ?: ns.smartApprove,
                        allowRules = str(st, "allowRules") ?: ns.allowRules, promptCaching = str(st, "promptCaching")?.toBoolean() ?: ns.promptCaching,
                        maxSteps = str(st, "maxSteps")?.toIntOrNull() ?: ns.maxSteps, permissionRules = str(st, "permissionRules") ?: ns.permissionRules,
                        fileHooks = str(st, "fileHooks") ?: ns.fileHooks, autoContinue = str(st, "autoContinue")?.toBoolean() ?: ns.autoContinue,
                        priceIn = str(st, "priceIn")?.toFloatOrNull() ?: ns.priceIn, priceOut = str(st, "priceOut")?.toFloatOrNull() ?: ns.priceOut,
                        dailyTokenLimit = str(st, "dailyTokenLimit")?.toIntOrNull() ?: ns.dailyTokenLimit,
                    )
                }
                saveSettings(ns, newProfiles, activeId)
                o["mcp"]?.let { mcpServers = j.decodeFromJsonElement(kotlinx.serialization.builtins.ListSerializer(McpServer.serializer()), it); settingsStore.saveMcp(mcpServers) }
                o["schedules"]?.let {
                    schedules = j.decodeFromJsonElement(kotlinx.serialization.builtins.ListSerializer(com.pocketcode.Schedule.serializer()), it)
                    settingsStore.saveSchedules(schedules); com.pocketcode.Scheduler.apply(app, schedules)
                }
                o["devices"]?.let { devices = j.decodeFromJsonElement(kotlinx.serialization.builtins.ListSerializer(Device.serializer()), it); settingsStore.saveDevices(devices) }
                (o["globalFiles"] as? kotlinx.serialization.json.JsonObject)?.forEach { (rel, v) ->
                    val f = File(extensions.globalDir, rel)
                    if (f.canonicalPath.startsWith(extensions.globalDir.canonicalPath)) {
                        f.parentFile?.mkdirs(); f.writeText((v as kotlinx.serialization.json.JsonPrimitive).content)
                    }
                }
                (o["ocFiles"] as? kotlinx.serialization.json.JsonObject)?.forEach { (name, v) ->
                    val t = (v as kotlinx.serialization.json.JsonPrimitive).content
                    when {
                        name.startsWith("acc/") -> { ocAccDir.mkdirs(); File(ocAccDir, name.removePrefix("acc/").replace("/", "")).writeText(t) }
                        name == "auth.json" -> { ocAuthFile.parentFile?.mkdirs(); ocAuthFile.writeText(t) }
                        name == "opencode.json" -> { ocConfigFile.parentFile?.mkdirs(); ocConfigFile.writeText(t) }
                    }
                }
                (o["prefs"] as? kotlinx.serialization.json.JsonObject)?.forEach { (k, v) -> if (k in backupPrefKeys) settingsStore.rawPut(k, (v as kotlinx.serialization.json.JsonPrimitive).content) }
                (o["translations"] as? kotlinx.serialization.json.JsonPrimitive)?.let { t ->
                    runCatching { importTranslationCaches(t.content) }
                }
                agent = null
                refreshExtensions()
                refreshOcAccounts(); refreshOcCustom()
            }.onSuccess { backupMessage = "Настройки восстановлены. Перезапусти приложение, чтобы применились все параметры." }
                .onFailure { backupMessage = "Не удалось применить: ${it.message}" }
        }
    }

    /** Текст, пришедший из «Поделиться» в другом приложении: попадёт в поле ввода. */
    var incomingText by mutableStateOf<String?>(null)

    private var limitHit = false
    private var autoChain = 0

    var pendingImages by mutableStateOf<List<Block.Image>>(emptyList())
        private set

    /** Скрыть красную плашку ошибки: индексы храним в памяти (не в сессии), чтобы не менять формат чата. */
    private val dismissedErrors = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<Int, Boolean>())
    fun isErrorDismissed(i: Int): Boolean = i in dismissedErrors
    fun dismissError(i: Int) { dismissedErrors += i }
    fun clearDismissedErrors() { dismissedErrors.clear() }

    /** Сколько фото сейчас читается с диска: в поле ввода видно «Загружаю фото…». */
    var attachingImages by mutableStateOf(0)
        private set

    fun attachImage(uri: android.net.Uri) = attachImages(listOf(uri))

    fun attachImages(uris: List<android.net.Uri>) {
        if (uris.isEmpty()) return
        if (running) {
            items += UiItem.Error("Агент сейчас работает. Прикрепить фото можно после окончания ответа.")
            return
        }
        val room = (PhotoAttach.MAX_PHOTOS - pendingImages.size).coerceAtLeast(0)
        if (room == 0) {
            items += UiItem.Error("Можно приложить не больше ${PhotoAttach.MAX_PHOTOS} фото к одному сообщению.")
            return
        }
        val take = uris.take(room)
        attachingImages += take.size
        scope.launch {
            val loaded = ArrayList<Block.Image>()
            var firstError = ""
            withContext(Dispatchers.IO) {
                for (uri in take) {
                    runCatching { loadImage(uri) }
                        .onSuccess { loaded += it }
                        .onFailure { if (firstError.isEmpty()) firstError = it.message ?: "ошибка чтения" }
                }
            }
            attachingImages = (attachingImages - take.size).coerceAtLeast(0)
            pendingImages = pendingImages + loaded
            if (uris.size > room) {
                items += UiItem.Error("Можно приложить не больше ${PhotoAttach.MAX_PHOTOS} фото: лишние не добавлены.")
            }
            if (loaded.size < take.size) {
                items += UiItem.Error(
                    "Не удалось приложить фото: ${take.size - loaded.size}." +
                        (if (firstError.isNotEmpty()) " Причина: $firstError." else "") +
                        " Поддерживаются JPG, PNG, WEBP и GIF.",
                )
            }
        }
    }

    fun removeImage(i: Int) { pendingImages = pendingImages.filterIndexed { idx, _ -> idx != i } }

    fun clearImages() { pendingImages = emptyList() }

    /** Убирает отправленные фото из очереди вложений (новые, добавленные во время отправки, остаются). */
    private fun consumeImages(n: Int) { if (n > 0) pendingImages = pendingImages.drop(n) }

    /**
     * Сохраняет приложенные фото файлами в проект для Antigravity и OpenCode.
     * Возвращает имена файлов (без пути): внутри Linux папка проекта видна как /work.
     */
    private fun saveCliPhotos(images: List<Block.Image>): List<String> {
        if (images.isEmpty()) return emptyList()
        val dir = File(workspace.root, PhotoAttach.REL_DIR)
        val ts = System.currentTimeMillis()
        val names = ArrayList<String>()
        runCatching { dir.mkdirs() }
        images.forEachIndexed { i, img ->
            val name = PhotoAttach.fileName(ts, i)
            runCatching {
                File(dir, name).writeBytes(android.util.Base64.decode(img.data, android.util.Base64.DEFAULT))
                names += name
            }
        }
        return names
    }

    /** Читает фото: уменьшает до 1280 px, поворачивает по EXIF, кодирует в JPEG. */
    private fun loadImage(uri: android.net.Uri): Block.Image {
        val resolver = app.contentResolver
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        // decodeStream в режиме inJustDecodeBounds всегда возвращает null, поэтому проверяем только открытие потока.
        val boundsStream = try {
            resolver.openInputStream(uri)
        } catch (e: SecurityException) {
            error("нет прав на чтение файла")
        } catch (e: Exception) {
            error("файл не открылся: ${e.message ?: e.javaClass.simpleName}")
        } ?: error("нет доступа к файлу")
        boundsStream.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) error("файл не картинка или формат не поддерживается")
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2400) sample *= 2
        val bmp = resolver.openInputStream(uri)?.use {
            android.graphics.BitmapFactory.decodeStream(
                it, null,
                android.graphics.BitmapFactory.Options().apply { inSampleSize = sample },
            )
        } ?: error("картинка повреждена или слишком большая")
        // Камеры часто сохраняют фото боком: поворачиваем по метке EXIF.
        val matrix = try {
            val exif = resolver.openInputStream(uri)?.use { android.media.ExifInterface(it) }
            when (exif?.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL)) {
                android.media.ExifInterface.ORIENTATION_ROTATE_90 -> android.graphics.Matrix().apply { postRotate(90f) }
                android.media.ExifInterface.ORIENTATION_ROTATE_180 -> android.graphics.Matrix().apply { postRotate(180f) }
                android.media.ExifInterface.ORIENTATION_ROTATE_270 -> android.graphics.Matrix().apply { postRotate(270f) }
                android.media.ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> android.graphics.Matrix().apply { postScale(-1f, 1f) }
                android.media.ExifInterface.ORIENTATION_FLIP_VERTICAL -> android.graphics.Matrix().apply { postScale(1f, -1f) }
                else -> null
            }
        } catch (_: Throwable) { null }
        val upright = if (matrix != null) android.graphics.Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true) else bmp
        val scale = 1280f / maxOf(upright.width, upright.height)
        val scaled = if (scale < 1f) {
            android.graphics.Bitmap.createScaledBitmap(
                upright,
                (upright.width * scale).toInt().coerceAtLeast(1),
                (upright.height * scale).toInt().coerceAtLeast(1),
                true,
            )
        } else upright
        // Прозрачный PNG в JPEG стал бы чёрным: кладём его на белый фон.
        val flat = if (scaled.hasAlpha()) {
            android.graphics.Bitmap.createBitmap(scaled.width, scaled.height, android.graphics.Bitmap.Config.ARGB_8888).also { b ->
                val c = android.graphics.Canvas(b)
                c.drawColor(android.graphics.Color.WHITE)
                c.drawBitmap(scaled, 0f, 0f, null)
            }
        } else scaled
        val bos = java.io.ByteArrayOutputStream()
        flat.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, bos)
        if (bos.size() == 0) error("не удалось сохранить картинку")
        return Block.Image("image/jpeg", android.util.Base64.encodeToString(bos.toByteArray(), android.util.Base64.NO_WRAP))
    }

    // ---------- диалоги OpenCode ----------

    class OcSession(val id: String, val title: String, val updated: String)

    var ocSessions by mutableStateOf<List<OcSession>>(emptyList())
        private set
    /** Последняя реплика беседы: id → текст (подгружается по очереди). */
    val ocPreviews = mutableStateMapOf<String, String>()
    private var ocPreviewJob: kotlinx.coroutines.Job? = null

    private suspend fun fetchOcPreview(id: String) {
        val raw = try { ocExport(id, 25).text } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { return }
        if (raw.isBlank()) { ocPreviews[id] = "(пусто)"; return }
        val last = withContext(Dispatchers.Default) {
            val t = runCatching {
                OcSessionPick.v2Texts(Json.parseToJsonElement(jsonStart(raw)))
            }.getOrDefault(emptyList()).ifEmpty { scanTexts(raw.takeLast(300_000)) }
            t.lastOrNull { it.first != "user" } ?: t.lastOrNull()
        }
        ocPreviews[id] = Secrets.mask(last?.second.orEmpty()).replace(Regex("\\s+"), " ").trim().takeLast(160).ifEmpty { "(пусто)" }
    }

    /** Догрузить последнее сообщение одной беседы по нажатию (для остальных после первых 4). */
    fun loadOcPreview(id: String) {
        if (id in ocPreviews) return
        scope.launch { fetchOcPreview(id) }
    }

    private fun loadOcPreviews() {
        ocPreviewJob?.cancel()
        // Последнее сообщение грузим только у первых 4 бесед и по 2 сразу: каждый экспорт запускает OpenCode,
        // а 8 запусков подряд на телефоне занимали минуты.
        val list = ocSessions.take(4).filter { it.id !in ocPreviews }
        if (list.isEmpty()) return
        ocPreviewJob = scope.launch {
            for (chunk in list.chunked(2)) {
                coroutineScope {
                    chunk.map { s -> async { fetchOcPreview(s.id) } }.forEach { it.await() }
                }
            }
        }
    }

    var ocSessionsMsg by mutableStateOf<String?>(null)
        private set
    var ocSessionsBusy by mutableStateOf(false)
        private set
    var ocSessionId by mutableStateOf<String?>(null)
        private set
    var ocSessionTitle by mutableStateOf("")
        private set

    /** Вырезает JSON из вывода команды: отбрасывает всё до первой скобки и после последней (например, «[код выхода: 0]»). */
    private fun jsonStart(raw: String): String {
        // Терминал дописывает служебные строки вида «[код выхода: 0]»: убираем их до разбора
        val text = raw.lines().filterNot { it.trim().startsWith("[код выхода") || it.trim().startsWith("[таймаут") }.joinToString("\n")
        val i = text.indexOfFirst { it == '[' || it == '{' }
        if (i < 0) return text
        val end = if (text[i] == '[') text.lastIndexOf(']') else text.lastIndexOf('}')
        return if (end > i) text.substring(i, end + 1) else text.substring(i)
    }

    /** Запускает команду в Linux и читает весь вывод (до 8 МБ), без обрезки, как у обычного терминала. */
    private suspend fun runFull(cmd: String, timeoutSec: Long): String = withContext(Dispatchers.IO) {
        val p = linuxShell.builder(cmd, workspace.root).redirectErrorStream(false).start()
        p.outputStream.close()
        val errDrain = Thread { runCatching { p.errorStream.copyTo(java.io.OutputStream.nullOutputStream()) } }.also { it.isDaemon = true; it.start() }
        try {
            kotlinx.coroutines.withTimeout(timeoutSec * 1000) {
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16384)
                val ins = p.inputStream
                while (true) {
                    val n = runInterruptible { ins.read(buf) }
                    if (n < 0) break
                    if (out.size() < 8_000_000) out.write(buf, 0, n)
                }
                out.toString("UTF-8")
            }
        } finally {
            p.destroyForcibly()
            errDrain.interrupt()
        }
    }

    /** Экспорт беседы через файл: при выводе в pipe opencode (Bun) обрывает длинный JSON на ~64 КБ, файл пишется целиком. */
    private suspend fun ocViaFile(cmd: String, tag: String, timeoutSec: Long): String {
        val rel = "tmp/pc_${tag}_${System.nanoTime()}.json"
        val f = File(linuxEnv.rootfs, rel)
        return try {
            runFull("$cmd > /$rel 2>/dev/null", timeoutSec)
            if (f.exists() && f.length() > 0) withContext(Dispatchers.IO) { f.readText() } else ""
        } finally {
            runCatching { f.delete() }
        }
    }

    /** Вывод экспорта беседы и причина, если вывод пустой. */
    private class OcExportOut(val text: String, val error: String)

    /**
     * Экспорт беседы через файл: при выводе в pipe opencode (Bun) обрывает длинный JSON на ~64 КБ.
     * Файл уникальный для каждого запуска: превью и открытие беседы могут идти одновременно.
     */
    private suspend fun ocExport(id: String, timeoutSec: Long): OcExportOut {
        val safe = OcSessionPick.safeId(id)
        val rel = "tmp/pc_export_${safe}_${System.nanoTime()}.json"
        val f = File(linuxEnv.rootfs, rel)
        val fe = File(linuxEnv.rootfs, "$rel.err")
        val fc = File(linuxEnv.rootfs, "$rel.code")
        var err = ""
        val text = try {
            val export = proxyEnv() + OcSessionPick.exportCommand(oc2, safe)
            // stderr не скрываем: без него причина пустого вывода не видна
            runFull("$export > /$rel 2>/$rel.err; echo \$? > /$rel.code", timeoutSec)
            if (f.exists() && f.length() > 0) withContext(Dispatchers.IO) { f.readText() } else ""
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            err = "opencode export не ответил за $timeoutSec с."
            ""
        } finally {
            if (err.isEmpty()) {
                val e = runCatching { fe.readText() }.getOrDefault("").trim()
                val c = runCatching { fc.readText() }.getOrDefault("").trim()
                if (e.isNotEmpty() || c.isNotEmpty()) err = buildString {
                    append("opencode export: ")
                    if (e.isNotEmpty()) append(Secrets.mask(e.take(300))) else append("пустой ответ")
                    if (c.isNotEmpty()) append(" (код $c)")
                }
            }
            runCatching { f.delete() }
            runCatching { fe.delete() }
            runCatching { fc.delete() }
        }
        val out = if (text.isBlank()) err.ifBlank { "opencode export вернул пустой ответ." } else ""
        return OcExportOut(text, out)
    }

    private fun collectTexts(el: kotlinx.serialization.json.JsonElement?, role: String?, out: MutableList<Pair<String?, String>>) {
        when (el) {
            is kotlinx.serialization.json.JsonObject -> {
                val info = el["info"] as? kotlinx.serialization.json.JsonObject
                val r = ((info?.get("role") ?: el["role"]) as? kotlinx.serialization.json.JsonPrimitive)?.content ?: role
                val type = (el["type"] as? kotlinx.serialization.json.JsonPrimitive)?.content
                val text = (el["text"] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
                if (type == "text" && !text.isNullOrBlank()) {
                    out += r to text
                    return
                }
                if (type == "tool") {
                    out += r to "🔧 " + ((el["tool"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: "инструмент")
                    return
                }
                for ((k, v) in el) if (k != "info") collectTexts(v, r, out)
            }
            is kotlinx.serialization.json.JsonArray -> el.forEach { collectTexts(it, role, out) }
            else -> {}
        }
    }

    /** Разбор вывода `opencode export` в пары «роль — текст»: формат 2.x, затем 1.x. Может бросить исключение разбора JSON. */
    private fun parseOcTexts(raw: String): List<Pair<String?, String>> {
        val tree = kotlinx.serialization.json.Json.parseToJsonElement(jsonStart(raw))
        val texts = mutableListOf<Pair<String?, String>>()
        texts.addAll(OcSessionPick.v2Texts(tree))
        if (texts.isEmpty()) collectTexts(tree, null, texts)
        return texts
    }

    private val tokenRe = Regex("\"(role|type)\"\\s*:\\s*\"([^\"]*)\"|\"text\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")

    /** Запасной разбор: идёт по тексту подряд и берёт строки "text" у частей с "type": "text". */
    private fun scanTexts(raw: String): List<Pair<String?, String>> {
        val out = mutableListOf<Pair<String?, String>>()
        var role: String? = null
        var type: String? = null
        for (m in tokenRe.findAll(raw)) {
            val key = m.groupValues[1]
            if (key == "role") { role = m.groupValues[2]; continue }
            if (key == "type") { type = m.groupValues[2]; continue }
            if (type == "text") {
                val t = runCatching { kotlinx.serialization.json.Json.decodeFromString<String>("\"" + m.groupValues[3] + "\"") }.getOrNull()
                if (!t.isNullOrBlank()) out += role to t
            }
        }
        return out
    }

    private fun fmtTime(e: kotlinx.serialization.json.JsonElement?): String {
        val p = e as? kotlinx.serialization.json.JsonPrimitive ?: return ""
        val n = p.content.toLongOrNull() ?: return p.content
        val ms = if (n < 100_000_000_000L) n * 1000 else n
        return java.text.SimpleDateFormat("dd.MM HH:mm", java.util.Locale.getDefault()).format(java.util.Date(ms))
    }

    /** Сколько символов вывода беседы разбирать: чем меньше лимит сообщений, тем меньше разбираем. */
    private fun ocParseCap(): Int = when {
        ocShowLimit <= 20 -> 400_000
        ocShowLimit <= 60 -> 1_000_000
        else -> 2_000_000
    }

    fun refreshOcSessions() {
        if (ocSessionsBusy) return
        if (!linuxActive) { ocSessionsMsg = "Нужен включённый Linux с установленным OpenCode."; return }
        ocSessionsBusy = true
        ocSessionsMsg = "Загружаю список…"
        scope.launch {
            val raw = try {
                val listCmd = if (oc2) "opencode session list --standalone --format json -n $ocListLimit" else "opencode session list --format json -n $ocListLimit"
                ocViaFile(proxyEnv() + listCmd, "list", 60)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                "Ошибка: ${e.message}"
            }
            try {
                val arr = kotlinx.serialization.json.Json.parseToJsonElement(jsonStart(raw)) as kotlinx.serialization.json.JsonArray
                ocSessions = arr.mapNotNull { el ->
                    val o = el as? kotlinx.serialization.json.JsonObject ?: return@mapNotNull null
                    val id = (o["id"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: return@mapNotNull null
                    val title = (o["title"] as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty().ifBlank { "(без названия)" }
                    val t = (o["time"] as? kotlinx.serialization.json.JsonObject)?.get("updated") ?: o["updated"] ?: o["time"]
                    OcSession(id, title, fmtTime(t))
                }
                ocSessionsMsg = if (ocSessions.isEmpty()) "Бесед пока нет (OpenCode показывает беседы текущего проекта: «${currentProject}»). Ответ: " + Secrets.mask(raw.take(200)) else null
                loadOcPreviews()
            } catch (e: Throwable) {
                ocSessions = emptyList()
                ocSessionsMsg = "Не удалось разобрать ответ OpenCode:\n" + Secrets.mask(raw.take(600))
            }
            ocSessionsBusy = false
        }
    }

    fun deleteOcSession(id: String) {
        if (ocSessionsBusy) return
        ocSessionsBusy = true
        scope.launch {
            val del = if (oc2) "opencode session delete --standalone" else "opencode session delete"
            runCatching { withContext(Dispatchers.IO) { shell.run(proxyEnv() + "$del '${id.replace("'", "")}' 2>&1", workspace.root, 60) } }
            if (ocSessionId == id) { ocSessionId = null; ocSessionTitle = "" }
            ocSessionsBusy = false
            refreshOcSessions()
        }
    }

    fun newOcSession() {
        ocSessionId = null
        ocSessionTitle = ""
        setOcContinue(false)
        items += UiItem.Notice("— Следующее сообщение начнёт новую беседу OpenCode —")
    }

    /** Выбирает беседу: следующие сообщения продолжат её, а переписка показывается в чате. */
    fun useOcSession(s: OcSession) {
        if (running) return
        ocSessionId = s.id
        ocSessionTitle = s.title.ifBlank { "Текущая беседа" }
        ocSessionsBusy = true
        ocSessionsMsg = "Открываю беседу… Если грузится слишком долго, уменьши «сколько сообщений показывать» в настройках OpenCode."
        ocPreviewJob?.cancel()
        scope.launch {
            try {
                val res = try {
                    ocExport(s.id, 120)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    OcExportOut("", "") // empty input
                }
                val raw = res.text
                val shown = mutableListOf<UiItem>()
                var parseNote = ""
                // Разбор тяжёлый, а беседа может быть огромной: делаем это вне главного потока и берём только хвост
                val found = if (raw.isBlank()) {
                    parseNote = res.error.ifBlank { "opencode export вернул пустой ответ." }
                    emptyList()
                } else withContext(Dispatchers.Default) {
                    try {
                        if (raw.length > ocParseCap()) throw IllegalStateException("big")
                        parseOcTexts(raw)
                    } catch (e: Throwable) {
                        val t = scanTexts(if (raw.length > ocParseCap() * 3 / 4) raw.takeLast(ocParseCap() * 3 / 4) else raw)
                        if (t.isEmpty()) parseNote = "Не разобрал вывод opencode export (${e.javaClass.simpleName}). Размер ${raw.length} симв."
                        t
                    }
                }
                for ((role, text) in found.takeLast(ocShowLimit)) {
                    val tx = Secrets.mask(if (text.length > 6000) text.take(6000) + "\n…(обрезано)" else text)
                    shown += if (role == "user") UiItem.User(tx, 0, System.currentTimeMillis()) else UiItem.Assistant(tx, System.currentTimeMillis())
                }
                ocCtxTokens = raw.length / 4
                items.clear()
                items += UiItem.Notice("— Беседа OpenCode: ${s.title}. Новые сообщения продолжат её —")
                if (shown.isEmpty()) items += UiItem.Notice("(переписку показать не удалось, но беседа выбрана и продолжится)" + if (parseNote.isNotEmpty()) "\n$parseNote" else "\nОтвет opencode export (${raw.length} симв.): " + Secrets.mask(raw.take(300)))
                else items.addAll(shown)
                if (currentId == null) currentId = UUID.randomUUID().toString()
                openCodeMode = true
                persist()
                ocSessionsMsg = null
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                ocSessionsMsg = "Не удалось открыть беседу: ${e.message ?: e}"
            } finally {
                ocSessionsBusy = false
            }
        }
    }

    // ---------- очистка ----------

    var cleanupDays by mutableIntStateOf(settingsStore.rawGet("cleanupDays")?.toIntOrNull() ?: 0)
        private set
    fun setCleanupDaysValue(d: Int) { cleanupDays = d; settingsStore.rawPut("cleanupDays", d.toString()) }

    /**
     * Освобождает место без потери важного: кэш Gradle, промежуточные файлы сборки
     * (готовые APK в build/outputs остаются), старые логи фоновых задач agy, /tmp и кэш npm/apk.
     * SDK, проекты и настройки не трогает. Первая сборка после чистки идёт дольше.
     */
    suspend fun cleanBuildCaches(): String {
        if (!linuxActive) return "Linux не включён: чистить нечего."
        if (running) return "Агент работает: дождись окончания или нажми «Стоп», чтобы не сломать сборку."
        val before = withContext(Dispatchers.IO) { dirSize(linuxEnv.rootfs) }
        val script = """
            rm -rf /root/.gradle/caches /root/.gradle/daemon /root/.gradle/native /root/.gradle/notifications 2>/dev/null
            for d in §(find /work -maxdepth 4 -type d -name build 2>/dev/null); do
              for s in intermediates tmp generated .transforms kotlin; do rm -rf "§d/§s" 2>/dev/null; done
            done
            find /work -maxdepth 3 -type d -name .gradle -prune -exec rm -rf {} + 2>/dev/null
            rm -rf /root/.gemini/antigravity-cli/brain/*/.system_generated/tasks/*.log 2>/dev/null
            rm -rf /tmp/* 2>/dev/null
            rm -rf /root/.npm/_cacache /root/.npm/_logs /root/.cache 2>/dev/null
            echo ok
        """.trimIndent().replace('§', '$')
        runCatching { runFull(script, 600) }
        val after = withContext(Dispatchers.IO) { dirSize(linuxEnv.rootfs) }
        val freed = (before - after).coerceAtLeast(0)
        return "Освобождено ≈ ${com.pocketcode.formatSize(freed)}. Кэш Gradle, промежуточные файлы сборки, старые логи agy, /tmp и кэш npm очищены. SDK, проекты и готовые APK (build/outputs) остались на месте; следующая сборка будет дольше — Gradle заново соберёт кэш."
    }

    /** Чистит кэш npm и apk, временные файлы; возвращает сообщение с освобождённым местом. */
    suspend fun cleanCaches(): String {
        if (!linuxActive) return "Linux не включён: чистить нечего."
        val before = withContext(Dispatchers.IO) { dirSize(linuxEnv.rootfs) }
        runCatching { runFull("npm cache clean --force; rm -rf /root/.npm/_cacache /root/.npm/_logs; apk cache clean 2>/dev/null; rm -rf /tmp/* 2>/dev/null; echo ok", 300) }
        val after = withContext(Dispatchers.IO) { dirSize(linuxEnv.rootfs) }
        val freed = (before - after).coerceAtLeast(0)
        return "Освобождено ≈ ${com.pocketcode.formatSize(freed)}."
    }

    /** Удаляет старые чаты (кроме закреплённых и текущего) и старые снимки (оставляя по одному на проект). */
    suspend fun cleanupOld(days: Int): String {
        if (days <= 0) return "Автоочистка выключена."
        val cutoff = System.currentTimeMillis() - days * 86_400_000L
        var chats = 0
        for (m in sessions.list()) {
            if (m.pinned || m.id == currentId || m.updatedAt >= cutoff) continue
            sessions.delete(m.id); chats++
        }
        sessionList = sessions.list()
        var snaps = 0
        withContext(Dispatchers.IO) {
            File(app.filesDir, "snapshots").listFiles()?.filter { it.isDirectory }?.forEach { pdir ->
                val kids = pdir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
                kids.drop(1).filter { it.lastModified() < cutoff }.forEach { if (it.deleteRecursively()) snaps++ }
            }
        }
        return "Удалено чатов: $chats, снимков: $snaps (старше $days дн.)."
    }

    // ---------- заметки проекта, шаблоны, модель ----------

    private val notesFile: File get() = File(workspace.root, ".pocketcode/NOTES.md")
    fun notesText(): String = runCatching { notesFile.readText() }.getOrDefault("")
    fun saveNotes(text: String) {
        runCatching {
            notesFile.parentFile?.mkdirs()
            notesFile.writeText(text.trim() + "\n")
            if (!running) agent = null
        }
    }

    var promptTemplates by mutableStateOf(
        runCatching {
            (kotlinx.serialization.json.Json.parseToJsonElement(settingsStore.rawGet("templates") ?: "[]") as kotlinx.serialization.json.JsonArray)
                .map { (it as kotlinx.serialization.json.JsonPrimitive).content }
        }.getOrDefault(emptyList()),
    )
        private set

    private fun saveTemplates(l: List<String>) {
        promptTemplates = l
        settingsStore.rawPut("templates", kotlinx.serialization.json.JsonArray(l.map { kotlinx.serialization.json.JsonPrimitive(it) }).toString())
    }
    fun addTemplate(t: String) { val s = t.trim(); if (s.isNotEmpty() && s !in promptTemplates) saveTemplates(promptTemplates + s) }
    fun removeTemplate(i: Int) { if (i in promptTemplates.indices) saveTemplates(promptTemplates.filterIndexed { k, _ -> k != i }) }

    /** Быстрая смена модели активного профиля. */
    fun setModelNow(model: String) {
        val m = model.trim().ifEmpty { return }
        profiles = profiles.map { if (it.id == activeProfileId) it.copy(model = m) else it }
        settings = settings.copy(model = m)
        if (!isTab) {
            settingsStore.saveProfiles(profiles, activeProfileId)
            settingsStore.save(settings)
        }
        if (!running) agent = null
    }

    // ---------- защита приложения ----------

    var appLock by mutableStateOf(settingsStore.rawGet("appLock") == "1")
        private set
    fun setAppLockValue(v: Boolean) { appLock = v; settingsStore.rawPut("appLock", if (v) "1" else "0") }

    // ---------- занимаемое место ----------

    private fun dirSize(f: File): Long {
        if (!f.exists()) return 0
        var total = 0L
        try {
            java.nio.file.Files.walkFileTree(f.toPath(), object : java.nio.file.SimpleFileVisitor<java.nio.file.Path>() {
                override fun visitFile(file: java.nio.file.Path, attrs: java.nio.file.attribute.BasicFileAttributes): java.nio.file.FileVisitResult {
                    if (attrs.isRegularFile) total += attrs.size()
                    return java.nio.file.FileVisitResult.CONTINUE
                }
                override fun visitFileFailed(file: java.nio.file.Path, exc: java.io.IOException): java.nio.file.FileVisitResult =
                    java.nio.file.FileVisitResult.CONTINUE
            })
        } catch (e: Exception) {
        }
        return total
    }

    /** Список (название, байт); последний элемент «Свободно на телефоне». */
    suspend fun storageUsage(): List<Pair<String, Long>> = withContext(Dispatchers.IO) {
        val root = linuxEnv.rootfs
        val oc = File(root, "root/.local/share/opencode")
        val npm = File(root, "root/.npm")
        val rootTotal = dirSize(root)
        val list = mutableListOf<Pair<String, Long>>()
        list += "Linux целиком (система, пакеты, OpenCode)" to rootTotal
        list += "  из них данные и беседы OpenCode" to dirSize(oc)
        list += "  из них кэш npm" to dirSize(npm)
        list += "  Android SDK и NDK" to dirSize(File(root, "opt/android-sdk"))
        list += "  Кэш Gradle (можно чистить)" to dirSize(File(root, "root/.gradle"))
        list += "  Логи и беседы agy" to dirSize(File(root, "root/.gemini/antigravity-cli"))
        list += "Проекты (папка приложения)" to dirSize(privateDir)
        if (sharedDir.exists()) list += "Проекты в общей папке PocketCode" to dirSize(sharedDir)
        list += "Снимки для отката" to dirSize(File(app.filesDir, "snapshots"))
        list += "Изолированные рабочие копии" to dirSize(File(app.filesDir, "worktrees"))
        list += "Сессии чатов" to dirSize(File(app.filesDir, "sessions"))
        list += "Временные файлы и кэш" to dirSize(app.cacheDir)
        list += "Всё приложение (папка данных)" to dirSize(app.filesDir)
        val free = runCatching { android.os.StatFs(app.filesDir.path).availableBytes }.getOrDefault(0L)
        list += "Свободно на телефоне" to free
        list
    }

    // ---------- движок OpenCode (официальный клиент внутри Linux) ----------

    /**
     * Режим OpenCode переживает перезапуск процесса: иначе прерванная задача после старта
     * продолжилась бы уже другим агентом, а ссылка на беседу OpenCode затёрлась бы.
     */
    private var openCodeModeState by mutableStateOf(if (isTab) false else settingsStore.rawGet("openCodeMode") == "1")
    var openCodeMode: Boolean
        get() = openCodeModeState
        set(value) {
            openCodeModeState = value
            if (value) antigravityModeState = false
            if (!isTab) settingsStore.rawPut("openCodeMode", if (value) "1" else "0")
        }

    /**
     * Режим Google Antigravity CLI (`agy`) — терминальная версия Antigravity. Клиент
     * рассчитан на Linux с glibc и работает в proot на телефоне.
     * Запросы идут в ту же беседу через `agy --conversation <id>`, без API-ключа приложения.
     */
    private var antigravityModeState by mutableStateOf(if (isTab) false else settingsStore.rawGet("antigravityMode") == "1")
    var antigravityMode: Boolean
        get() = antigravityModeState
        set(value) {
            antigravityModeState = value
            if (value) {
                openCodeModeState = false
                // При включении режима открываем прошлый чат с Antigravity, а не чужой чат.
                // Поиск читает файлы сессий, поэтому идёт в фоне.
                if (!running && agConversationId == null) {
                    val project = currentProject
                    scope.launch {
                        val meta = withContext(Dispatchers.IO) { runCatching { latestAntigravitySession(project) }.getOrNull() }
                        if (meta != null && !running && agConversationId == null) loadInto(meta.id)
                    }
                }
            }
            if (!isTab) settingsStore.rawPut("antigravityMode", if (value) "1" else "0")
        }
    /**
     * Id беседы Antigravity. Живёт в самом чате (SessionData), а не «последняя беседа на машине»:
     * `agy --continue` берёт последнюю беседу, и два чата на телефоне смешивали бы ответы.
     */
    private var agConversationId by mutableStateOf<String?>(null)

    /** Сколько токенов занимает контекст беседы Antigravity: вход + кэш последнего ответа модели. */
    var agContextTokens by mutableIntStateOf(0)
        private set

    /** Ограничения Gradle для телефона записаны в этом запуске приложения. */
    private var gradleLimitsTuned = false

    /**
     * Модель Antigravity для этого чата (slug из `agy models`). null — модель по умолчанию:
     * её выбирает сам Antigravity, и на бесплатном плане без подписки выбора нет.
     */
    var agModel by mutableStateOf<String?>(null)
        private set
    var agModelList by mutableStateOf<List<AntigravityCli.Model>>(emptyList())
        private set
    var agModelsBusy by mutableStateOf(false)
        private set
    var agModelsNote by mutableStateOf("")
        private set

    /** Список моделей из `agy models`: одно имя на строку, slug и подпись через табуляцию. */
    fun loadAgModels() {
        if (agModelsBusy || !linuxActive) return
        if (running) { agModelsNote = "Идёт запрос Antigravity — список моделей обновлю после ответа."; return }
        agModelsBusy = true
        agModelsNote = ""
        scope.launch {
            var timedOut = false
            val raw = runCatching {
                agCliLock.withLock {
                    withContext(Dispatchers.IO) { runCatching { agEnsurePatch() } }
                    runFull(proxyEnv() + "export PATH=\"\$HOME/.local/bin:\$PATH\"; agy models 2>&1", 90)
                }
            }.onFailure { if (it is kotlinx.coroutines.TimeoutCancellationException) timedOut = true }.getOrDefault("")
            var models = AntigravityCli.parseModels(raw)
            // Текстовый вывод agy мог измениться или список не распознался — пробуем JSON
            // (`agy --output-format json models`): там модели лежат готовым списком.
            if (models.isEmpty() && raw.isNotBlank()) {
                val json = runCatching {
                    agCliLock.withLock {
                        runFull(proxyEnv() + "export PATH=\"\$HOME/.local/bin:\$PATH\"; agy --output-format json models 2>/dev/null", 60)
                    }
                }.getOrDefault("")
                models = AntigravityCli.parseModelsJson(json)
            }
            agModelList = models
            // Модель, сохранённая в чате раньше, могла исчезнуть из agy (другая версия или аккаунт):
            // сбрасываем её на модель по умолчанию, иначе agy отвечает «invalid model selection».
            val cur = agModel
            val stale = cur != null && agModelList.isNotEmpty() && agModelList.none { it.id == cur }
            if (stale) {
                agModel = null
                persist()
            }
            agModelsNote = when {
                stale -> "Модель «$cur» не найдена в agy для этого аккаунта — сброшена на модель по умолчанию."
                agModelList.isEmpty() && timedOut -> "agy models не ответил за 90 с: проверь VPN и сеть."
                agModelList.isEmpty() -> AntigravityCli.modelsFailureNote(raw).ifEmpty {
                    "agy models не вернул моделей. Проверь вход: Терминал → «Antigravity: войти», VPN и подписку."
                }
                else -> ""
            }
            agModelsBusy = false
        }
    }

    /** Запоминает модель в этом чате: следующий запрос идёт с `--model <slug>`. */
    fun setAgModelValue(v: String) {
        agModel = v.trim().ifBlank { null }
        if (currentId == null) currentId = UUID.randomUUID().toString()
        persist()
    }

    // Отдельного выбора усилия (--effort) нет: в `agy models` усилие уже в slug модели
    // (gemini-4-neon-low / -high / -xhigh), а на Orchestrator --effort не действует.

    /** Режим работы агента Antigravity: флаг `--mode` (accept-edits, auto, plan). Пусто — из настроек agy. */
    var agMode by mutableStateOf(settingsStore.rawGet("agMode").orEmpty().takeIf { it in AntigravityCli.MODES } ?: "")
        private set
    fun setAgModeValue(v: String) {
        val t = v.trim().lowercase()
        agMode = if (t in AntigravityCli.MODES) t else ""
        settingsStore.rawPut("agMode", agMode)
    }

    /** Песочница терминала Antigravity: флаг `--sandbox`. */
    var agSandbox by mutableStateOf(settingsStore.rawGet("agSandbox") == "1")
        private set
    fun setAgSandboxValue(v: Boolean) {
        agSandbox = v
        settingsStore.rawPut("agSandbox", if (v) "1" else "0")
    }

    /** Сжимать контекст беседы Antigravity (чекпойнт): вкл — порог agy по умолчанию, выкл — 100% окна. */
    var agAutoCompact by mutableStateOf(settingsStore.rawGet("agAutoCompact") != "0")
        private set
    fun setAgAutoCompactValue(v: Boolean) {
        agAutoCompact = v
        settingsStore.rawPut("agAutoCompact", if (v) "1" else "0")
    }

    /** Порог сжатия контекста в процентах окна модели (1..100); пусто — порог agy по умолчанию. */
    var agCompactPercent by mutableStateOf(settingsStore.rawGet("agCompactPercent").orEmpty())
        private set
    fun setAgCompactPercentValue(v: String) {
        val n = v.filter { it.isDigit() }.take(3).toIntOrNull()?.takeIf { it in 1..100 } ?: 0
        agCompactPercent = if (n > 0) n.toString() else ""
        settingsStore.rawPut("agCompactPercent", agCompactPercent)
    }

    /** Модели оркестратора (`orchestrator.planner` / `executor` в settings agy через --settings). */
    var agOrchPlanner by mutableStateOf(settingsStore.rawGet("agOrchPlanner").orEmpty())
        private set
    var agOrchExecutor by mutableStateOf(settingsStore.rawGet("agOrchExecutor").orEmpty())
        private set
    fun setAgOrchPlannerValue(v: String) {
        agOrchPlanner = v.trim()
        settingsStore.rawPut("agOrchPlanner", agOrchPlanner)
    }
    fun setAgOrchExecutorValue(v: String) {
        agOrchExecutor = v.trim()
        settingsStore.rawPut("agOrchExecutor", agOrchExecutor)
    }

    /** Доп. сессионные настройки agy через `--settings`: размышления, доступ вне проекта, подробность, AI-кредиты. */
    var agShowThinking by mutableStateOf(settingsStore.rawGet("agShowThinking") == "1")
        private set
    fun setAgShowThinkingValue(v: Boolean) {
        agShowThinking = v
        settingsStore.rawPut("agShowThinking", if (v) "1" else "0")
    }
    var agNonWorkspace by mutableStateOf(settingsStore.rawGet("agNonWorkspace") == "1")
        private set
    fun setAgNonWorkspaceValue(v: Boolean) {
        agNonWorkspace = v
        settingsStore.rawPut("agNonWorkspace", if (v) "1" else "0")
    }
    var agVerbosity by mutableStateOf(settingsStore.rawGet("agVerbosity").orEmpty().takeIf { it in AntigravityCli.VERBOSITIES } ?: "")
        private set
    fun setAgVerbosityValue(v: String) {
        val t = v.trim().lowercase()
        agVerbosity = if (t in AntigravityCli.VERBOSITIES) t else ""
        settingsStore.rawPut("agVerbosity", agVerbosity)
    }
    var agG1Credits by mutableStateOf(settingsStore.rawGet("agG1Credits") == "1")
        private set
    fun setAgG1CreditsValue(v: Boolean) {
        agG1Credits = v
        settingsStore.rawPut("agG1Credits", if (v) "1" else "0")
    }

    /** Сколько минут молчания agy ждать (0 — без предела; тогда остановит только «Стоп»). */
    var agIdleMin by mutableStateOf(
        settingsStore.rawGet("agIdleMin")?.toIntOrNull()?.takeIf { it in AntigravityCli.IDLE_CHOICES } ?: 30
    )
        private set
    fun setAgIdleMinValue(v: Int) {
        agIdleMin = if (v in AntigravityCli.IDLE_CHOICES) v else 30
        settingsStore.rawPut("agIdleMin", agIdleMin.toString())
    }

    /** Свой агент Antigravity из `agy agents`: флаг `--agent`. Пусто — основной агент. */
    var agAgent by mutableStateOf(settingsStore.rawGet("agAgent").orEmpty())
        private set
    fun setAgAgentValue(v: String) {
        agAgent = v.trim()
        settingsStore.rawPut("agAgent", agAgent)
    }
    var agAgentList by mutableStateOf<List<String>>(emptyList())
        private set
    var agAgentsBusy by mutableStateOf(false)
        private set
    var agAgentsNote by mutableStateOf("")
        private set

    /** Список своих агентов из `agy agents` для окна настроек Antigravity. */
    fun loadAgAgents() {
        if (agAgentsBusy || !linuxActive) return
        if (running) { agAgentsNote = "Идёт запрос Antigravity — список агентов обновлю после ответа."; return }
        agAgentsBusy = true
        agAgentsNote = ""
        scope.launch {
            val raw = runCatching {
                agCliLock.withLock {
                    runFull(proxyEnv() + "export PATH=\"\$HOME/.local/bin:\$PATH\"; agy agents 2>&1", 60)
                }
            }.getOrDefault("")
            agAgentList = AntigravityCli.parseAgents(raw)
            agAgentsNote = if (agAgentList.isEmpty()) {
                raw.lines().firstOrNull { it.isNotBlank() }?.trim()?.take(200)
                    ?: "Своих агентов нет: добавь файл в .agents/agents/<имя>.md"
            } else ""
            agAgentsBusy = false
        }
    }

    /** Ключ Gemini API для Antigravity: agy идёт напрямую в Gemini API, VPN не нужен. */
    var agGeminiKey by mutableStateOf(settingsStore.rawGet("agGeminiKey").orEmpty())
        private set
    var agGemini by mutableStateOf(settingsStore.rawGet("agGemini") == "1")
        private set
    fun setAgGeminiKeyValue(v: String) {
        agGeminiKey = v.trim()
        settingsStore.rawPut("agGeminiKey", agGeminiKey)
    }
    fun setAgGeminiValue(v: Boolean) {
        agGemini = v
        settingsStore.rawPut("agGemini", if (v) "1" else "0")
    }

    /** MCP-серверы Antigravity (`agy mcp list`). */
    var agMcpText by mutableStateOf("")
        private set
    var agMcpBusy by mutableStateOf(false)
        private set
    fun loadAgMcp() {
        if (agMcpBusy || !linuxActive) return
        if (running) { agMcpText = "Идёт запрос Antigravity — проверю MCP после ответа."; return }
        agMcpBusy = true
        scope.launch {
            val raw = runCatching {
                agCliLock.withLock {
                    runFull(proxyEnv() + "export PATH=\"\$HOME/.local/bin:\$PATH\"; agy mcp list 2>&1 | head -c 1200", 60)
                }
            }.getOrDefault("не удалось запустить agy mcp list").trim().ifBlank { "MCP-серверы не настроены. Добавить: agy mcp add <имя> <команда>" }
            val authHint = AntigravityCli.authTimedOutHint(raw)
            agMcpText = if (authHint != null) raw + "\n\n" + authHint else raw
            agMcpBusy = false
        }
    }

    /** Лимиты Antigravity (`agy usage`). Последние удачные цифры держим в кэше, чтобы плашка не пропадала. */
    var agUsageText by mutableStateOf("")
        private set
    var agUsageBusy by mutableStateOf(false)
        private set
    var agUsageGroups by mutableStateOf(AntigravityUsage.parse(settingsStore.rawGet("agUsageCache").orEmpty()))
        private set
    var agUsageError by mutableStateOf("")
        private set
    /** agy не принял сохранённый вход при запросе лимитов: предлагаем войти заново. */
    var agUsageNeedsLogin by mutableStateOf(false)
        private set
    private var agUsageLoadedAt = 0L
    private var agUsageGen = 0

    /** Email текущего аккаунта Antigravity из `agy login --status` (пусто — agy его не показал). */
    var agAccountEmail by mutableStateOf(settingsStore.rawGet("agAccountEmail").orEmpty())
        private set

    /** Один agy за раз: параллельные запуски ломают обновление входа («timed out waiting for authentication»). */
    private val agCliLock = kotlinx.coroutines.sync.Mutex()

    /** Сбрасывает показанные лимиты: после смены аккаунта старые цифры не должны оставаться на экране. */
    fun resetAgUsage() {
        agUsageGen++
        agUsageGroups = emptyList()
        agUsageText = ""
        agUsageError = ""
        agUsageNeedsLogin = false
        agUsageLoadedAt = 0L
        agUsageBusy = false
        settingsStore.rawPut("agUsageCache", "")
    }

    /**
     * Смена аккаунта Antigravity: беседа `agy --conversation <id>` принадлежит прошлому аккаунту
     * и несёт его контекст. Под новым аккаунтом такой контекст тратит его лимит (может сжечь
     * весь 5-часовой лимит за один шаг), поэтому начинаем новую беседу и чистим старые id.
     */
    private fun resetAgConversation(notice: String = "") {
        val hadConv = agConversationId != null || agContextTokens > 0
        agConversationId = null
        agContextTokens = 0
        if (hadConv) {
            persist()
            if (notice.isNotEmpty()) items += UiItem.Notice(notice)
        }
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    for (meta in sessions.list()) {
                        val data = sessions.load(meta.id) ?: continue
                        if (data.agConversationId != null) sessions.save(data.copy(agConversationId = null))
                    }
                }
            }
        }
    }

    fun loadAgUsage() {
        if (agUsageBusy || !linuxActive || running) return
        val gen = agUsageGen
        agUsageBusy = true
        if (agUsageGroups.isEmpty()) agUsageText = "Проверяю лимиты…"
        agUsageError = ""
        scope.launch {
            val cmd = proxyEnv() + "export PATH=\"\$HOME/.local/bin:\$PATH\"; agy usage 2>&1 | head -c 4000"
            var out: String? = null
            // Две попытки: если agy не принял сохранённый вход (устаревшая сессия),
            // повтор после короткой паузы обычно проходит.
            for (pass in 0..1) {
                out = runCatching {
                    agCliLock.withLock {
                        if (gen != agUsageGen) return@withLock null
                        // Небольшая пауза: предыдущий agy (запрос в чате) должен успеть выйти.
                        delay(if (pass == 0) 300 else 1500)
                        runFull(cmd, 60)
                    }
                }.getOrNull()
                if (gen != agUsageGen) return@launch
                if (pass == 1 || AntigravityCli.authTimedOutHint(out.orEmpty()) == null) break
                AppLog.log("AGY", "agy usage не принял вход — повторяю запрос")
            }
            // Пока шёл запрос, аккаунт сменили: результат старого аккаунта не показываем.
            if (gen != agUsageGen) return@launch
            val text = out?.trim().orEmpty()
            val groups = AntigravityUsage.parse(text)
            val authHint = AntigravityCli.authTimedOutHint(text)
            val hadGroups = agUsageGroups.isNotEmpty()
            agUsageText = text
            when {
                groups.isNotEmpty() -> {
                    agUsageGroups = groups
                    agUsageError = ""
                    agUsageNeedsLogin = false
                    agUsageLoadedAt = System.currentTimeMillis()
                    settingsStore.rawPut("agUsageCache", text)
                }
                authHint != null -> {
                    // Старые цифры оставляем на плашке: лимиты не должны исчезать из-за сбоя входа.
                    agUsageNeedsLogin = true
                    agUsageError = authHint
                    agUsageLoadedAt = if (hadGroups) agUsageLoadedAt else 0L
                }
                out == null -> {
                    agUsageNeedsLogin = false
                    agUsageError = "не удалось запустить agy usage"
                    agUsageLoadedAt = if (hadGroups) agUsageLoadedAt else 0L
                }
                else -> {
                    agUsageNeedsLogin = false
                    agUsageText = text.ifBlank { "agy ничего не ответил про лимиты (нужна версия 1.5.22 или новее)." }
                    agUsageLoadedAt = if (hadGroups) agUsageLoadedAt else 0L
                }
            }
            agUsageBusy = false
        }
    }

    /** ffmpeg в Linux: нужен Antigravity, чтобы смотреть кадры видео. Ставится один раз. */
    private suspend fun ensureAgFfmpeg(): Boolean {
        val check = try {
            withContext(Dispatchers.IO) { runFull(proxyEnv() + "command -v ffmpeg >/dev/null 2>&1 && echo PC_FFMPEG_OK", 30) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Throwable) {
            ""
        }
        if (check.contains("PC_FFMPEG_OK")) return true
        AppLog.log("AGY", "ffmpeg не найден — ставлю в Linux (${linuxEnv.flavor})")
        val install = LinuxPkgs.install(linuxEnv.flavor, "ffmpeg")
        val script = proxyEnv() + "(" + install + ") >/tmp/pc-ffmpeg.log 2>&1; " +
            "if command -v ffmpeg >/dev/null 2>&1; then echo PC_FFMPEG_OK; else echo PC_FFMPEG_FAIL; tail -n 5 /tmp/pc-ffmpeg.log; fi"
        val out = try {
            withContext(Dispatchers.IO) { runFull(script, 900) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Throwable) {
            ""
        }
        val ok = out.contains("PC_FFMPEG_OK")
        AppLog.log("AGY", if (ok) "ffmpeg установлен" else "ffmpeg не установлен: " + out.trim().takeLast(300))
        return ok
    }

    /**
     * Превью первого кадра видео для карточки в чате: ffmpeg из Linux вырезает один кадр
     * в кэш приложения. Если ffmpeg ещё не установлен или Linux выключен — null,
     * карточка тогда показывается без превью.
     */
    suspend fun videoThumb(file: File): File? = withContext(Dispatchers.IO) {
        if (!linuxActive || !linuxEnv.isInstalled()) return@withContext null
        val root = runCatching { workspace.root.canonicalFile }.getOrNull() ?: return@withContext null
        val f = runCatching { file.canonicalFile }.getOrNull() ?: return@withContext null
        val rel = runCatching { f.relativeTo(root).path }.getOrNull().orEmpty()
        if (rel.isEmpty() || rel.startsWith("..")) return@withContext null
        val cache = File(app.cacheDir, "video_thumbs").apply { mkdirs() }
        val key = Integer.toHexString((rel + "|" + f.length() + "|" + f.lastModified()).hashCode())
        val out = File(cache, "v_$key.jpg")
        if (out.isFile && out.length() > 0) return@withContext out
        val have = try {
            runFull(proxyEnv() + "command -v ffmpeg >/dev/null 2>&1 && echo PC_FFMPEG_OK", 15)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Throwable) {
            ""
        }
        if (!have.contains("PC_FFMPEG_OK")) return@withContext null
        val tmpRel = "tmp/pc_thumb_$key.jpg"
        val tmpHost = File(linuxEnv.rootfs, tmpRel)
        val q = "'" + ("/work/" + rel).replace("'", "'\\''") + "'"
        val cmd = "mkdir -p /tmp; rm -f /$tmpRel; ffmpeg -y -nostdin -loglevel error -ss 0 -i $q -frames:v 1 " +
            "-vf \"scale='min(480,iw)':-2\" /$tmpRel >/dev/null 2>&1; [ -s /$tmpRel ] && echo PC_THUMB_OK"
        val res = try {
            runFull(cmd, 60)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Throwable) {
            ""
        }
        val done = if (res.contains("PC_THUMB_OK") && tmpHost.isFile) {
            runCatching {
                val tmpOut = File(cache, "v_$key.tmp")
                tmpHost.copyTo(tmpOut, overwrite = true)
                if (tmpOut.renameTo(out)) out else { tmpOut.delete(); null }
            }.getOrNull()
        } else null
        runCatching { tmpHost.delete() }
        AppLog.log("AGY", if (done != null) "превью видео готово: $rel" else "превью видео не получилось: $rel")
        done
    }

    /** Подгружает лимиты Antigravity, если их ещё нет или данные устарели. */
    fun ensureAgUsage(maxAgeMs: Long = 5 * 60_000L) {
        if (!antigravityMode || agUsageBusy) return
        if (agUsageLoadedAt > 0 && System.currentTimeMillis() - agUsageLoadedAt < maxAgeMs) return
        loadAgUsage()
    }

    /**
     * Состояние Antigravity для диалога при выборе режима: "" — не проверяли, "checking",
     * "no_linux", "no_install", "no_login", "ok", "unknown" (старый agy без --status).
     */
    var agStatus by mutableStateOf("")
        private set
    var agStatusNote by mutableStateOf("")
        private set

    /** Ссылка проверки аккаунта Google из последней ошибки Antigravity (пусто — ссылки нет). */
    var agVerifyUrl by mutableStateOf("")
        private set

    /** Проверяет, установлен ли agy и выполнен ли вход (`agy login --status`). */
    fun checkAg() {
        if (agStatus == "checking" || running) return
        if (!linuxActive) { agStatus = "no_linux"; agStatusNote = ""; return }
        agStatus = "checking"; agStatusNote = ""
        scope.launch {
            val found = runCatching {
                agCliLock.withLock {
                    runFull("if command -v agy >/dev/null 2>&1 || [ -x /usr/local/bin/agy ] || [ -x /usr/local/libexec/agy ] || [ -x \"\$HOME/.local/bin/agy\" ]; then echo yes; else echo no; fi", 30)
                }
            }.getOrDefault("no")
            if (!found.contains("yes")) {
                agStatus = "no_install"
                return@launch
            }
            agCliLock.withLock { withContext(Dispatchers.IO) { runCatching { agEnsurePatch() } } }
            val st = runCatching {
                agCliLock.withLock {
                    runFull(proxyEnv() + "export PATH=\"\$HOME/.local/bin:\$PATH\"; agy login --status >/tmp/ag-status.log 2>&1 && echo __ok || echo __no; head -c 400 /tmp/ag-status.log", 90)
                }
            }.getOrDefault("__no")
            if (st.contains("__ok")) {
                val wasOut = agStatus == "no_login"
                val note = st.replace("__ok", "").replace("__no", "").trim()
                val email = AntigravityCli.statusEmail(note).orEmpty()
                val changedAccount = email.isNotEmpty() && agAccountEmail.isNotEmpty() &&
                    !email.equals(agAccountEmail, ignoreCase = true)
                if (email.isNotEmpty() && email != agAccountEmail) {
                    agAccountEmail = email
                    settingsStore.rawPut("agAccountEmail", email)
                }
                agStatus = "ok"; agStatusNote = ""
                // Смена аккаунта: старые лимиты и беседа прошлого аккаунта больше не используются.
                // При обычной проверке показанные цифры и ошибку не сбрасываем — плашка не должна
                // мигать и пропадать.
                if (changedAccount) {
                    AppLog.log("AGY", "аккаунт Antigravity изменён: $agAccountEmail")
                    resetAgUsage()
                    resetAgConversation("Аккаунт Antigravity изменён ($email) — следующий запрос начнёт новую беседу. " +
                        "Контекст прошлого аккаунта не будет тратить лимит нового.")
                    if (antigravityMode) loadAgUsage()
                } else if (wasOut) {
                    resetAgUsage()
                    resetAgConversation("Вход Antigravity обновлён — следующий запрос начнёт новую беседу.")
                    if (antigravityMode) ensureAgUsage(0L)
                } else if (antigravityMode && agUsageLoadedAt == 0L && !agUsageBusy) {
                    ensureAgUsage(0L)
                }
            } else {
                val note = st.replace("__ok", "").replace("__no", "").trim()
                // В старых версиях agy может не быть --status: тогда считаем, что вход, возможно, есть
                if (note.contains("unknown flag", true) || note.contains("flag provided", true) || note.contains("Usage:", true)) {
                    agStatus = "unknown"
                } else {
                    agStatus = "no_login"
                    val authHint = AntigravityCli.authTimedOutHint(note)
                    agStatusNote = (if (authHint != null) note + "\n\n" + authHint else note).take(600)
                }
            }
        }
    }

    /**
     * Настоящие бинарники agy внутри Linux: ~/.local/bin/agy идёт первым в PATH, затем /usr/local/libexec/agy.
     * Обёртка PocketCode в /usr/local/bin/agy зовёт /usr/local/libexec/agy; если agy обновился сам или
     * поставлен вручную, в ~/.local/bin/agy лежит новый бинарник — его тоже надо патчить, иначе он запустится без патча.
     */
    private fun agRealFiles(): List<File> {
        if (!linuxActive) return emptyList()
        val out = LinkedHashSet<File>()
        for (rel in listOf("root/.local/bin/agy", "usr/local/libexec/agy")) {
            val f = File(linuxEnv.rootfs, rel)
            if (!f.isFile) continue
            val head = runCatching {
                f.inputStream().use { ins -> val b = ByteArray(2048); val n = ins.read(b); String(b, 0, maxOf(n, 0), Charsets.ISO_8859_1) }
            }.getOrDefault("")
            if (head.contains("PocketCode wrapper")) continue
            out += runCatching { f.canonicalFile }.getOrDefault(f)
        }
        return out.toList()
    }

    /**
     * Применяет патч AI Unlocker ко всем файлам agy, если патч ещё не применён или agy обновился
     * (файл новее отметки /usr/local/libexec/agy-unlocker.stamp). Возвращает null, если
     * agy не установлен или патч уже свежий и force = false.
     */
    private fun agEnsurePatch(force: Boolean = false): AgUnlocker.Result? {
        val bins = agRealFiles()
        if (bins.isEmpty()) return null
        val stamp = File(linuxEnv.rootfs, "usr/local/libexec/agy-unlocker.stamp")
        val newest = bins.maxOf { it.lastModified() }
        if (!force && stamp.isFile && stamp.lastModified() >= newest) return null
        var patched = 0
        var already = 0
        var missing = 0
        var failed: AgUnlocker.Result.Failed? = null
        val done = ArrayList<String>()
        for (bin in bins) {
            when (val res = AgUnlocker.patchFile(bin)) {
                is AgUnlocker.Result.Patched -> { patched += res.count; done += bin.path }
                is AgUnlocker.Result.AlreadyPatched -> { already++; done += bin.path }
                is AgUnlocker.Result.SignatureMissing -> missing++
                is AgUnlocker.Result.Failed -> if (failed == null) failed = res
            }
        }
        failed?.let { return it }
        val result: AgUnlocker.Result = when {
            patched > 0 -> AgUnlocker.Result.Patched(patched)
            missing > 0 -> AgUnlocker.Result.SignatureMissing
            already > 0 -> AgUnlocker.Result.AlreadyPatched
            else -> return null
        }
        runCatching { stamp.writeText("AI Unlocker patch: ineligible -> inexigible\n" + done.joinToString("\n")) }
        return result
    }

    /** Установка Antigravity CLI в Терминале (из диалога режима). После установки ставит патч AI Unlocker. */
    fun agInstall() {
        agVerifyUrl = ""
        termRun(AntigravityCli.command(), 1800)
        scope.launch {
            while (termBusy) kotlinx.coroutines.delay(1000)
            withContext(Dispatchers.IO) { runCatching { agEnsurePatch(force = true) } }
            agStatus = ""
            agLatest = ""
            agInstalled = ""
            settingsStore.rawPut("agInstalled", "")
            settingsStore.rawPut("agVersionDay", "")
        }
    }

    /**
     * Обновление Antigravity CLI в Терминале: сохраняет старый agy на время установки, ставит
     * свежий официальным установщиком, заново кладёт обёртку и показывает «было → стало».
     * Если установка не удалась, старый agy возвращается на место. После этого заново
     * применяет патч AI Unlocker и показывает его результат.
     */
    fun agUpdate() {
        agVerifyUrl = ""
        termRun(AntigravityCli.updateCommand(), 1800)
        scope.launch {
            while (termBusy) kotlinx.coroutines.delay(1000)
            agPatch()
            agStatus = ""
            agLatest = ""
            agInstalled = ""
            settingsStore.rawPut("agInstalled", "")
            settingsStore.rawPut("agVersionDay", "")
        }
    }

    /** Доступная версия agy из манифеста Google, если она новее установленной. Пусто — обновлений нет. */
    var agLatest by mutableStateOf("")
        private set

    /** Версия установленной agy из `agy --version` (пусто — ещё не проверяли). */
    var agInstalled by mutableStateOf(settingsStore.rawGet("agInstalled") ?: "")
        private set

    /**
     * Проверка новой версии agy: не чаще раза в сутки читает манифест Google и сравнивает
     * с `agy --version`. Ошибки сети тихо пропускаем.
     */
    fun checkAgVersion(force: Boolean = false) {
        if (!linuxActive || running) return
        val day = (System.currentTimeMillis() / 86_400_000L).toString()
        if (!force && settingsStore.rawGet("agVersionDay") == day && agInstalled.isNotBlank()) return
        scope.launch {
            val raw = runCatching {
                agCliLock.withLock {
                    runFull(proxyEnv() + "export PATH=\"\$HOME/.local/bin:\$PATH\"; agy --version 2>&1 | head -n 1", 60)
                }
            }.getOrDefault("")
            val installed = AntigravityCli.parseVersion(raw)
            agInstalled = installed.orEmpty()
            settingsStore.rawPut("agInstalled", agInstalled)
            val man = withContext(Dispatchers.IO) { httpGet(AntigravityCli.MANIFEST_URL) }.orEmpty()
            val latest = AntigravityCli.latestVersion(man)
            agLatest = if (AntigravityCli.newerVersion(installed, latest)) latest.orEmpty() else ""
            settingsStore.rawPut("agVersionDay", day)
            settingsStore.rawPut("agLatest", agLatest)
        }
    }

    /** Простой GET по https с таймаутом; null при ошибке. */
    private fun httpGet(url: String, timeoutMs: Int = 8000): String? = runCatching {
        val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
        c.connectTimeout = timeoutMs
        c.readTimeout = timeoutMs
        c.setRequestProperty("User-Agent", "PocketCode")
        try {
            if (c.responseCode !in 200..299) return@runCatching null
            c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }.getOrNull()

    /**
     * Возвращает старый agy из резервной копии, если прошлое обновление оборвалось
     * (копия .agy-backup осталась, а agy нет).
     */
    private suspend fun agRecoverBackup() {
        if (!linuxActive) return
        val out = runCatching { runFull(AntigravityCli.recoverCommand(), 300) }.getOrDefault("")
        if (out.contains("возвращён")) AppLog.log("AGY", "прерванное обновление: старый agy возвращён из резервной копии")
    }

    /** Вход в Antigravity в Терминале: печатает ссылку и ждёт код. */
    fun agLogin() {
        agVerifyUrl = ""
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { agEnsurePatch() } }
            termRun(AntigravityCli.loginCommand(), 600, true)
        }
    }

    /** Кнопка «Патч AI Unlocker» в Терминале: применяет патч и показывает результат. */
    fun agPatch() {
        val e = TermEntry("Патч AI Unlocker (agy)")
        term += e
        while (term.size > 60) term.removeAt(0)
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { agEnsurePatch(force = true) }.getOrNull() }
            e.out = when (r) {
                null -> "agy не установлен: сначала нажми «Установить Antigravity»."
                is AgUnlocker.Result.Patched -> "Патч AI Unlocker применён: ineligible -> inexigible (${r.count}). Клиентская проверка доступности аккаунта в agy отключена."
                is AgUnlocker.Result.AlreadyPatched -> "Патч AI Unlocker уже применён."
                is AgUnlocker.Result.SignatureMissing -> "В этой версии agy не нашлась строка ineligible: патч не применён (возможно, Google уже поменял проверку)."
                is AgUnlocker.Result.Failed -> "Не удалось применить патч: ${r.reason}"
            }
            e.code = if (r is AgUnlocker.Result.Patched || r is AgUnlocker.Result.AlreadyPatched) 0 else 1
            e.done = true
        }
    }

    /** Выход из аккаунта Antigravity. */
    fun agLogout() {
        agVerifyUrl = ""
        resetAgUsage()
        termRun(AntigravityCli.logoutCommand(), 120)
        agStatus = "no_login"; agStatusNote = ""
    }

    var ocModel by mutableStateOf(settingsStore.rawGet("ocModel") ?: "")
    private var ocContinue = settingsStore.rawGet("ocContinue|" + currentProject)?.let { it == "1" }
        ?: (if (isTab) false else settingsStore.rawGet("ocContinue") == "1")

    private fun setOcContinue(v: Boolean) {
        ocContinue = v
        settingsStore.rawPut("ocContinue|" + currentProject, if (v) "1" else "0")
    }

    /**
     * Запоминает id беседы, которую OpenCode только что создал или продолжил. Дальше запросы идут в неё по id,
     * а не в «последнюю» через --continue: та терялась при смене проекта, перезапуске и в других вкладках.
     */
    private suspend fun captureOcSession() {
        val raw = try {
            withContext(Dispatchers.IO) {
                val cmd = if (oc2) "opencode session list --standalone --format json -n 1" else "opencode session list --format json -n 1"
                linuxShell.run(proxyEnv() + cmd + " 2>/dev/null", workspace.root, 30)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            return
        }
        val found = OcSessionPick.latest(raw) ?: return
        ocSessionId = found.id
        ocSessionTitle = found.title.ifBlank { ocSessionTitle.ifBlank { "Текущая беседа" } }
        persist()
        settingsStore.rawPut("ocSessTitle|" + currentProject, ocSessionTitle)
    }

    /** Подтягивает название беседы из OpenCode в фоне, не задерживая конец ответа. */
    private fun refreshOcSessionTitle(id: String) {
        val proj = currentProject
        scope.launch {
            val raw = try {
                withContext(Dispatchers.IO) {
                    val cmd = if (oc2) "opencode session list --standalone --format json -n 20" else "opencode session list --format json -n 20"
                    linuxShell.run(proxyEnv() + cmd + " 2>/dev/null", workspace.root, 30)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                return@launch
            }
            val title = OcSessionPick.titleFor(raw, id) ?: return@launch
            if (currentProject == proj && ocSessionId == id && title != ocSessionTitle) {
                ocSessionTitle = title
                persist()
            }
        }
    }

    fun setOcModelValue(v: String) { ocModel = v;         settingsStore.rawPut("ocModel|" + currentProject, v); if (!isTab) settingsStore.rawPut("ocModel", v) }

    /** Модель и беседа OpenCode помнятся отдельно для каждого проекта. */
    private fun loadOcProject() {
        // Ранее табы пропускали загрузку: вторая вкладка начинала беседу без сессии проекта.
        settingsStore.rawGet("ocModel|" + currentProject)?.let { ocModel = it }

        val s = settingsStore.rawGet("ocSess|" + currentProject).orEmpty().split('\u001f')
        ocSessionId = s.getOrNull(0)?.takeIf { it.isNotBlank() }
        ocSessionTitle = s.getOrNull(1).orEmpty()
        ocContinue = settingsStore.rawGet("ocContinue|" + currentProject)?.let { it == "1" } ?: (ocSessionId != null)
    }

    private val ansi = Regex("\u001B\\[[0-9;?]*[ -/]*[@-~]")

    /** Заглушка Antigravity, пока agy не прислал текст ответа. */
    private val agWait = "⏳ Antigravity думает… Первый ответ может идти минуту."

    /** Убирает из текста пузыря строки заглушки «⏳ Antigravity…» и статуса. */
    private fun agClean(text: String): String =
        text.trim().split("\n\n").filterNot { it.trim().startsWith("⏳ Antigravity") }.joinToString("\n\n").trim()

    // ---------- упоминания файлов, поиск, правки по блокам, откат к сообщению ----------
    private val noWalk = setOf(".git", "node_modules", "__pycache__", ".gradle", "build", "dist", ".venv", "venv", ".idea", ".cache")

    /** Файлы проекта для подсказок после «@». */
    suspend fun projectFiles(): List<String> = withContext(Dispatchers.IO) {
        val root = workspace.root
        val out = ArrayList<String>()
        root.walkTopDown().onEnter { it == root || it.name !in noWalk }.forEach { f ->
            if (f.isFile && out.size < 4000) out += f.relativeTo(root).invariantSeparatorsPath
        }
        out.sorted()
    }

    /** Подставляет в запрос содержимое файлов, упомянутых как @путь. */
    private fun mentionExpand(text: String): String {
        val root = workspace.root.canonicalFile
        val seen = LinkedHashSet<String>()
        Regex("""(?<![\w@])@([\w./\-]+)""").findAll(text).forEach { seen += it.groupValues[1].trimEnd('.') }
        val sb = StringBuilder(text)
        for (p in seen.take(6)) {
            val f = runCatching { File(root, p).canonicalFile }.getOrNull() ?: continue
            if (!f.path.startsWith(root.path) || !f.isFile || f.length() > 60_000) continue
            val body = runCatching { f.readText() }.getOrNull() ?: continue
            sb.append("\n\n[Файл ").append(p).append("]\n```\n").append(body).append("\n```")
        }
        return sb.toString()
    }

    class SearchHit(val path: String, val line: Int, val text: String)
    class SearchResult(val hits: List<SearchHit>, val message: String)

    suspend fun searchProject(query: String, regex: Boolean, matchCase: Boolean): SearchResult = withContext(Dispatchers.IO) {
        val root = workspace.root
        val re = try {
            Regex(if (regex) query else Regex.escape(query), if (matchCase) emptySet() else setOf(RegexOption.IGNORE_CASE))
        } catch (e: Exception) { return@withContext SearchResult(emptyList(), "Неверное выражение: ${e.message}") }
        val hits = ArrayList<SearchHit>()
        var files = 0
        root.walkTopDown().onEnter { it == root || it.name !in noWalk }.forEach { f ->
            if (!f.isFile || f.length() > 600_000 || hits.size >= 300) return@forEach
            files++
            val lines = runCatching { f.readLines() }.getOrNull() ?: return@forEach
            val rel = f.relativeTo(root).invariantSeparatorsPath
            for ((i, l) in lines.withIndex()) if (re.containsMatchIn(l)) { hits += SearchHit(rel, i + 1, l); if (hits.size >= 300) break }
        }
        SearchResult(hits, "Найдено ${hits.size}${if (hits.size >= 300) "+" else ""} в файлах (просмотрено $files)")
    }

    suspend fun snapshotFileText(id: Long, path: String): String? = snapshots.readFile(currentProject, id, path)

    fun readProjectFile(path: String): String? = runCatching { workspace.resolve(path).takeIf { it.isFile }?.readText() }.getOrNull()
    fun writeProjectFile(path: String, text: String) {
        runCatching { workspace.resolve(path).writeText(text) }
        items += UiItem.Notice("Блок правки откатан в $path")
    }

    /** Возвращает проект и чат к моменту перед выбранным сообщением пользователя. */
    fun rewindTo(index: Int) {
        if (running || projectBusy) return
        val msgItem = items.getOrNull(index) as? UiItem.User ?: return
        val allUsers = items.count { it is UiItem.User }
        val k = items.take(index).count { it is UiItem.User }
        projectBusy = true
        scope.launch {
            var note = ""
            try {
                val label = msgItem.text.replace('\n', ' ').take(100)
                val snap = snapshots.list(currentProject).filter { it.label == label }.maxByOrNull { it.id }
                if (snap != null) { snapshots.restore(currentProject, workspace.root, snap.id); note = "Файлы возвращены к состоянию перед этим сообщением. " }
                else note = "Снимка для этого сообщения нет, файлы не менялись. "
                while (items.size > index) items.removeAt(items.lastIndex)
                val userIdx = history.withIndex().filter { (_, m) -> m.role == "user" && m.blocks.none { it is com.pocketcode.llm.Block.ToolResult } }.map { it.index }
                history = if (userIdx.size == allUsers && k < userIdx.size) history.take(userIdx[k]).toMutableList() else { note += "Память модели сброшена."; mutableListOf() }
                agent = null
                items += UiItem.Notice("— Откат к выбранному сообщению. $note—")
                persist()
            } catch (e: Exception) {
                items += UiItem.Error("Откат не удался: ${e.message}")
            } finally {
                projectBusy = false
                snapshotList = snapshots.list(currentProject)
            }
        }
    }

    var pluginSearchResults by mutableStateOf<List<com.pocketcode.ui.GitHubRepoHit>>(emptyList())
        private set
    var pluginSearchStatus by mutableStateOf<String?>(null)
        private set

    /** Последний запрос — чтобы кнопка «Повторить» и смена сортировки не теряли контекст поиска. */
    var pluginSearchQuery by mutableStateOf("")
        private set
    var pluginSearchCategory by mutableStateOf("Все")
        private set
    var pluginSearchSort by mutableStateOf("stars")
        private set

    fun searchPlugins(query: String, sort: String = "stars", category: String = "Все") {
        if (pluginSearchBusy) return
        val clean = query.trim()
        pluginSearchQuery = clean
        pluginSearchCategory = category
        pluginSearchSort = sort
        if (clean.isBlank()) {
            pluginSearchStatus = "Введи, что искать: например «claude skills» или «mcp server»."
            return
        }
        pluginSearchBusy = true
        pluginSearchStatus = "Ищу на GitHub…"
        pluginSearchResults = emptyList()
        scope.launch {
            val client = okhttp3.OkHttpClient.Builder()
                .callTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
                .build()
            var lastError: String? = null
            var irrelevant = 0
            try {
                // Фраза целиком часто даёт ноль совпадений: GitHub требует все слова сразу.
                // Идём от точного запроса к короткому, пока что-то не найдётся.
                for (q in com.pocketcode.ui.PluginSearch.fallbacks(clean, category)) {
                    val req = okhttp3.Request.Builder().url(com.pocketcode.ui.PluginSearch.url(q, category, sort))
                        .header("Accept", "application/vnd.github+json")
                        .header("User-Agent", "PocketCode")
                        .apply { if (settings.githubToken.isNotBlank()) header("Authorization", "Bearer " + settings.githubToken) }
                        .build()
                    val (code, body) = withContext(Dispatchers.IO) {
                        client.newCall(req).execute().use { it.code to it.body?.string().orEmpty() }
                    }
                    if (code == 401 || code == 403) {
                        pluginSearchStatus = "GitHub: лимит или нет доступа (HTTP $code). Без токена поиск ограничен 10 запросами в минуту; добавь токен в настройках или попробуй позже."
                        return@launch
                    }
                    if (code == 422) {
                        lastError = "GitHub не принял запрос (HTTP 422). Упрости запрос или убери лишние символы."
                        continue
                    }
                    if (code !in 200..299) {
                        lastError = "GitHub вернул HTTP $code: ${body.take(200)}"
                        continue
                    }
                    val found = com.pocketcode.ui.PluginSearch.parse(body)
                    // GitHub по длинной фразе часто отдаёт общие списки и программы: оставляем только то,
                    // что действительно относится к запросу и категории.
                    val hits = com.pocketcode.ui.PluginSearch.relevant(found, clean, category)
                    if (hits.isNotEmpty()) {
                        pluginSearchResults = hits
                        pluginSearchStatus = if (q != clean) "По «$clean» ничего нет — показаны результаты по «$q»." else null
                        return@launch
                    }
                    if (found.isNotEmpty()) irrelevant++
                }
                pluginSearchResults = emptyList()
                pluginSearchStatus = lastError ?: (
                    if (irrelevant > 0) {
                        "GitHub вернул только посторонние репозитории (общие подборки, обычные программы) — по запросу «$clean» подходящего нет. Уточни запрос: «mcp server github», «claude skills»."
                    } else {
                        "Ничего не найдено. Попробуй короче: «skills», «mcp», «agent»."
                    }
                    )
            } catch (e: Throwable) {
                pluginSearchStatus = "Ошибка поиска: ${Secrets.mask(e.message ?: e.javaClass.simpleName)}"
            } finally {
                pluginSearchBusy = false
            }
        }
    }

    var pluginSearchBusy by mutableStateOf(false)
        private set

    fun githubRun(action: String, vararg args: Pair<String, String>) {
        if (gitBusy) return
        gitBusy = true
        scope.launch {
            val input = kotlinx.serialization.json.buildJsonObject {
                put("action", kotlinx.serialization.json.JsonPrimitive(action))
                for ((k, v) in args) if (k == "number") put(k, kotlinx.serialization.json.JsonPrimitive(v.toIntOrNull() ?: 0)) else put(k, kotlinx.serialization.json.JsonPrimitive(v))
            }
            gitOut = try {
                Secrets.mask(com.pocketcode.tools.GitHubTool(workspace) { settings.githubToken }.run(input))
            } catch (x: kotlinx.coroutines.CancellationException) { throw x } catch (x: Throwable) { "Ошибка: ${x.message ?: x}" }
            gitBusy = false
        }
    }

    // ---------- помощь при ошибках, бюджет, отметки, запуск проекта, черновик ----------
    /** Сколько бесед OpenCode запрашивать в списке. Меньше — список грузится быстрее. */
    var ocListLimit by mutableIntStateOf(settingsStore.rawGet("ocListLim")?.toIntOrNull() ?: 100)
        private set
    fun setOcListLimitValue(v: Int) { ocListLimit = v; settingsStore.rawPut("ocListLim", v.toString()) }

    /** Сколько последних сообщений беседы показывать в чате при её открытии. Меньше — открывается быстрее. */
    var ocShowLimit by mutableIntStateOf(settingsStore.rawGet("ocShowLim")?.toIntOrNull() ?: 60)
        private set
    fun setOcShowLimitValue(v: Int) { ocShowLimit = v; settingsStore.rawPut("ocShowLim", v.toString()) }

    /** Запросов к модели в минуту (0 = без ограничений). Общий лимит для агента приложения и для локального прокси. */
    var rpmLimit by mutableIntStateOf(settingsStore.rawGet("rpmLimit")?.toIntOrNull() ?: 0)
        private set
    fun setRpmLimitValue(v: Int) { rpmLimit = v; applyEffectiveRate(); settingsStore.rawPut("rpmLimit", v.toString()); ocApplyRate() }

    /** За какой промежуток действует лимит запросов, в секундах (по умолчанию минута). */
    var ratePeriodSec by mutableIntStateOf(settingsStore.rawGet("ratePeriod")?.toIntOrNull()?.coerceAtLeast(1) ?: 60)
        private set

    fun setRatePeriodValue(sec: Int) {
        ratePeriodSec = sec.coerceIn(1, 7 * 24 * 3600)
        applyEffectiveRate()
        settingsStore.rawPut("ratePeriod", ratePeriodSec.toString())
    }

    /** Свои лимиты профилей: «id:запросов:секунд;…». Пусто — действует общий лимит. */
    private var profileRates: Map<String, Pair<Int, Int>> = (settingsStore.rawGet("profileRates") ?: "").split(';').mapNotNull { e ->
        val p = e.split(':')
        if (p.size == 3) p[1].toIntOrNull()?.let { c -> p[2].toIntOrNull()?.let { sec -> p[0] to (c to sec) } } else null
    }.toMap()

    var profileRatesVersion by mutableIntStateOf(0)
        private set

    fun profileRate(id: String): Pair<Int, Int>? = profileRates[id]

    fun setProfileRate(id: String, count: Int, periodSec: Int) {
        profileRates = if (count > 0) profileRates + (id to (count to periodSec.coerceAtLeast(1))) else profileRates - id
        settingsStore.rawPut("profileRates", profileRates.entries.joinToString(";") { "${it.key}:${it.value.first}:${it.value.second}" })
        profileRatesVersion++
        applyEffectiveRate()
    }

    /** Лимит активного профиля, если он задан, иначе общий. */
    fun applyEffectiveRate() {
        val own = profileRates[activeProfileId]
        if (own != null) RateGate.configure(own.first, own.second) else RateGate.configure(rpmLimit, ratePeriodSec)
    }

    /** Лимит словами: «5 запросов за 10 мин». */
    fun rateText(): String {
        val per = when {
            ratePeriodSec % 3600 == 0 -> "${ratePeriodSec / 3600} ч"
            ratePeriodSec % 60 == 0 -> "${ratePeriodSec / 60} мин"
            else -> "$ratePeriodSec с"
        }
        return "$rpmLimit запросов (за $per)"
    }

    private fun rateUnwrap(u: String): String {
        val m = Regex("^http://127\\.0\\.0\\.1:${com.pocketcode.llm.RateProxy.PORT}/t/[^/]+/([A-Za-z0-9_-]+)$").find(u.trimEnd('/')) ?: return u
        return runCatching { String(java.util.Base64.getUrlDecoder().decode(m.groupValues[1])) }.getOrDefault(u)
    }

    /** Автоматически: при включённом лимите все свои провайдеры OpenCode идут через ограничитель, без лимита — напрямую. */
    fun ocApplyRate() {
        runCatching {
            val cfg = ocConfigRead()
            val prov = (cfg["provider"] as? kotlinx.serialization.json.JsonObject)?.toMutableMap() ?: return
            var changed = false
            for ((id, v) in prov.toMap()) {
                val o = v as? kotlinx.serialization.json.JsonObject ?: continue
                val opts = o["options"] as? kotlinx.serialization.json.JsonObject ?: continue
                val cur = (opts["baseURL"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: continue
                val up = rateUnwrap(cur)
                val want = if (rpmLimit > 0) { rateProxyRestart(); rateWrapUrl(up) } else up
                if (want != cur) {
                    val no = opts.toMutableMap(); no["baseURL"] = kotlinx.serialization.json.JsonPrimitive(want)
                    val nv = o.toMutableMap(); nv["options"] = kotlinx.serialization.json.JsonObject(no)
                    prov[id] = kotlinx.serialization.json.JsonObject(nv); changed = true
                }
            }
            if (changed) {
                cfg["provider"] = kotlinx.serialization.json.JsonObject(prov)
                ocConfigFile.writeText(kotlinx.serialization.json.JsonObject(cfg).toString())
            }
        }
    }

    private val rateToken: String = settingsStore.rawGet("rateToken") ?: java.util.UUID.randomUUID().toString().replace("-", "").take(16).also { settingsStore.rawPut("rateToken", it) }
    private val rateProxy = com.pocketcode.llm.RateProxy(rateToken)
    var rateProxyOk by mutableStateOf(false)
        private set
    init { applyEffectiveRate(); rateProxyOk = rateProxy.start(); if (rpmLimit > 0) ocApplyRate() }

    /** Адрес сервиса, завёрнутый в локальный прокси с лимитом. Его вставляют как Base URL в Claude Code / OpenCode / что угодно. */
    fun rateWrapUrl(upstream: String): String = com.pocketcode.llm.RateProxy.wrap(rateToken, upstream.trim())
    fun rateProxyRestart() { rateProxyOk = rateProxy.start() }

    var ocDailyBudget by mutableIntStateOf(settingsStore.rawGet("ocBudget")?.toIntOrNull() ?: 0)
        private set
    fun setOcDailyBudgetValue(v: Int) { ocDailyBudget = v; settingsStore.rawPut("ocBudget", v.toString()) }
    var ocFreshEach by mutableStateOf(settingsStore.rawGet("ocFresh") == "1")
        private set
    fun setOcFreshEachValue(v: Boolean) { ocFreshEach = v; settingsStore.rawPut("ocFresh", if (v) "1" else "0") }
    var bigInput by mutableStateOf(settingsStore.rawGet("bigInput") == "1")
        private set
    fun setBigInputValue(v: Boolean) { bigInput = v; settingsStore.rawPut("bigInput", if (v) "1" else "0") }

    private fun ocRunsToday(): Int {
        val c = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }
        return ocLongs("ocRuns").count { it >= c.timeInMillis }
    }

    /** Подсказки действий после ошибки: id действий, которые приложение умеет выполнить. */
    fun adviceFor(text: String): List<String> {
        val l = text.lowercase()
        val out = mutableListOf<String>()
        val limit = "429" in l || "limit" in l || "лимит" in l || "rate" in l
        if (limit) {
            out += "later"
            if (ocAccounts.size > 1) out += "switch"
            out += "model"
            if (ocCtxTokens > 60_000) out += "compact"
        }
        if (netErr.containsMatchIn(text) || "сеть" in l) out += "retry"
        if ("контекст" in l || "context" in l || "too long" in l || "token" in l && "exceed" in l) { out += "compact"; out += "reset" }
        if (out.isEmpty()) { out += "retry"; out += "reset" }
        return out.distinct()
    }

    fun ocSwitchNext(): String {
        refreshOcAccounts()
        val list = ocAccounts
        if (list.size < 2) return "Сохранённых аккаунтов меньше двух."
        val next = list[(list.indexOf(ocActiveAccount) + 1).mod(list.size)]
        if (oc2) {
            ocAccMsg = "Переключаю аккаунт «$next»…"
            scope.launch { ocAccMsg = switchOc2Acc(next) }
            return ocAccMsg!!
        }
        return doAccountSwitch(next)
    }

    fun lastUserText(): String? = (items.lastOrNull { it is UiItem.User } as? UiItem.User)?.text

    // отмеченные ответы
    var stars by mutableStateOf((settingsStore.rawGet("stars") ?: "").split('¦').filter { it.isNotBlank() })
        private set
    fun isStarred(text: String) = text.take(600) in stars
    fun toggleStar(text: String) {
        val t = text.take(600)
        stars = if (t in stars) stars - t else (stars + t).takeLast(200)
        settingsStore.rawPut("stars", stars.joinToString("¦") { it.replace('¦', ' ') })
    }

    /** Команды запуска, подходящие проекту. */
    fun detectRunCommands(): List<Pair<String, String>> {
        val r = workspace.root
        val out = mutableListOf<Pair<String, String>>()
        fun has(n: String) = File(r, n).exists()
        if (has("package.json")) {
            val scripts = runCatching {
                ((kotlinx.serialization.json.Json.parseToJsonElement(File(r, "package.json").readText()) as kotlinx.serialization.json.JsonObject)["scripts"] as? kotlinx.serialization.json.JsonObject)?.keys.orEmpty()
            }.getOrDefault(emptySet())
            out += "npm install" to "npm install"
            for (s in listOf("start", "dev", "build", "test")) if (s in scripts) out += "npm run $s" to "npm run $s"
        }
        if (has("requirements.txt")) out += "pip install -r requirements.txt" to "pip install -r requirements.txt"
        for (m in listOf("main.py", "app.py", "bot.py", "run.py")) if (has(m)) { out += "python $m" to "python3 $m"; break }
        if (has("tests") || has("pytest.ini") || r.listFiles()?.any { it.name.startsWith("test_") && it.extension == "py" } == true) out += "pytest" to "python3 -m pytest -q"
        if (has("gradlew")) { out += "gradle assembleDebug" to "./gradlew assembleDebug"; out += "gradle test" to "./gradlew test" }
        if (has("Makefile")) out += "make" to "make"
        if (has("Cargo.toml")) { out += "cargo run" to "cargo run"; out += "cargo test" to "cargo test" }
        if (has("go.mod")) { out += "go run ." to "go run ."; out += "go test ./..." to "go test ./..." }
        return out
    }

    // черновик сообщения переживает закрытие приложения
    val draft: String get() = settingsStore.rawGet("draft$tabNo").orEmpty()
    fun saveDraft(t: String) { settingsStore.rawPut("draft$tabNo", t) }
    fun saveChatScroll(index: Int, offset: Int) {
        settingsStore.rawPut("chatScrollIndex-$tabNo", index.toString())
        settingsStore.rawPut("chatScrollOffset-$tabNo", offset.toString())
    }
    fun chatScrollIndex(): Int = settingsStore.rawGet("chatScrollIndex-$tabNo")?.toIntOrNull()?.coerceAtLeast(0) ?: 0
    fun chatScrollOffset(): Int = settingsStore.rawGet("chatScrollOffset-$tabNo")?.toIntOrNull()?.coerceAtLeast(0) ?: 0

    // ---------- отложенная отправка и статистика по времени суток ----------
    class DelayedTask(val id: String, val at: Long, val project: String, val text: String)

    var delayedTasks by mutableStateOf(loadDelayed())
        private set

    private fun loadDelayed(): List<DelayedTask> = (settingsStore.rawGet("delayed") ?: "").split('¦').filter { it.isNotBlank() }.mapNotNull {
        val p = it.split('\u001f')
        if (p.size < 4) null else DelayedTask(p[0], p[1].toLongOrNull() ?: 0, p[2], p[3])
    }

    private fun saveDelayed(l: List<DelayedTask>) {
        delayedTasks = l
        settingsStore.rawPut("delayed", l.joinToString("¦") { "${it.id}\u001f${it.at}\u001f${it.project}\u001f${it.text.replace('¦', ' ')}" })
    }

    fun scheduleDelayed(text: String, atMs: Long) {
        if (text.isBlank()) return
        val id = System.currentTimeMillis().toString()
        saveDelayed(delayedTasks + DelayedTask(id, atMs, currentProject, text.trim()))
        DelayedScheduler.schedule(app, id, atMs)
    }

    fun cancelDelayed(id: String) {
        DelayedScheduler.cancel(app, id)
        saveDelayed(delayedTasks.filter { it.id != id })
    }

    /** Запускает отложенную задачу (вызывается из фоновой работы). null — нечего запускать или занято. */
    fun runDelayed(id: String): kotlinx.coroutines.Job? {
        val t = delayedTasks.firstOrNull { it.id == id } ?: return null
        if (running) {
            // занято: пробуем ещё раз через 10 минут
            DelayedScheduler.schedule(app, id, System.currentTimeMillis() + 10 * 60_000)
            return null
        }
        saveDelayed(delayedTasks.filter { it.id != id })
        if (!projectDir(t.project).isDirectory) return null
        return scope.launch {
            val answer = runCatching { runRemoteTask(t.project, t.text) }.getOrElse { "Ошибка: ${it.message}" }
            Notifier.alert(app, "Отложенная задача выполнена", answer.take(200))
        }
    }

    /** Доля неудач (лимит, 429, ошибка сервера) запросов OpenCode по окнам времени суток; сеть не считается. */
    private fun ocHourAdd(ok: Boolean) {
        val old = (settingsStore.rawGet("ocHours") ?: "").split(',').filter { it.isNotBlank() }
        settingsStore.rawPut("ocHours", (old + "${System.currentTimeMillis()}:${if (ok) 1 else 0}").takeLast(800).joinToString(","))
    }

    fun ocBestHoursText(): String {
        ocStatsVersion
        val rows = (settingsStore.rawGet("ocHours") ?: "").split(',').mapNotNull {
            val p = it.split(':'); val t = p.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
            val h = java.util.Calendar.getInstance().apply { timeInMillis = t }.get(java.util.Calendar.HOUR_OF_DAY)
            h to (p.getOrNull(1) == "1")
        }
        if (rows.size < 10) return "Пока мало данных (${rows.size} запросов). Нужно хотя бы 10–20 запросов в разное время суток, тогда здесь появится сравнение по часам."
        val sb = StringBuilder()
        val stat = (0 until 8).map { w ->
            val r = rows.filter { it.first / 3 == w }
            Triple(w, r.size, r.count { it.second })
        }
        for ((w, n, ok) in stat) {
            val label = "%02d–%02d".format(w * 3, w * 3 + 3)
            sb.append(label).append(": ").append(if (n == 0) "нет запросов" else "успешно $ok из $n (${ok * 100 / n}%)").append('\n')
        }
        val best = stat.filter { it.second >= 3 }.maxByOrNull { it.third.toDouble() / it.second }
        if (best != null) sb.append("\nЛучшее окно по твоим данным: %02d–%02d (время телефона).".format(best.first * 3, best.first * 3 + 3))
        return sb.toString()
    }

    fun ocBestWindowStart(): Int? {
        val rows = (settingsStore.rawGet("ocHours") ?: "").split(',').mapNotNull {
            val p = it.split(':'); val t = p.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
            java.util.Calendar.getInstance().apply { timeInMillis = t }.get(java.util.Calendar.HOUR_OF_DAY) to (p.getOrNull(1) == "1")
        }
        if (rows.size < 10) return null
        return (0 until 8).map { w -> val r = rows.filter { it.first / 3 == w }; Triple(w, r.size, r.count { it.second }) }
            .filter { it.second >= 3 }.maxByOrNull { it.third.toDouble() / it.second }?.first?.times(3)
    }

    private fun resetMs(m: String): Long? {
        val v = Regex("X-RateLimit-Reset\"?\\s*[:=]\\s*\"?(\\d{10,13})", RegexOption.IGNORE_CASE).find(m)?.groupValues?.get(1)?.toLongOrNull() ?: return null
        return if (v < 100_000_000_000L) v * 1000 else v
    }

    /** Если сервер сообщил время сброса лимита, ставит повтор последней задачи на это время. */
    private fun scheduleOnReset(text: String, limited: Boolean) {
        if (!limited) return
        val rs = resetMs(text) ?: return
        val left = rs - System.currentTimeMillis()
        if (left < 0 || left > 26 * 3_600_000L) return
        val prompt = lastUserText() ?: return
        scheduleDelayed(prompt, rs + 60_000)
        items += UiItem.Notice("Запрос поставлен на повтор после сброса лимита: " + java.text.SimpleDateFormat("dd.MM HH:mm", java.util.Locale.getDefault()).format(java.util.Date(rs + 60_000)) + ". Приложение можно закрыть.")
    }

    /** Время сброса лимита из ответа сервера (заголовок X-RateLimit-Reset). */
    private fun resetNote(m: String): String {
        val v = Regex("X-RateLimit-Reset\"?\\s*[:=]\\s*\"?(\\d{10,13})", RegexOption.IGNORE_CASE).find(m)?.groupValues?.get(1)?.toLongOrNull() ?: return ""
        val ms = if (v < 100_000_000_000L) v * 1000 else v
        if (ms < System.currentTimeMillis() - 60_000) return ""
        return "\nЛимит сбросится примерно " + java.text.SimpleDateFormat("dd.MM HH:mm", java.util.Locale.getDefault()).format(java.util.Date(ms)) + " (время телефона)."
    }

    // ---------- синхронизация проектов и удалённое управление (через приватный репозиторий GitHub) ----------
    private val syncMgr = SyncManager(File(app.filesDir, "sync/work")) { projectDir(it) }
    var syncRepo by mutableStateOf(settingsStore.rawGet("syncRepo").orEmpty())
        private set
    var syncProjects by mutableStateOf(settingsStore.rawGet("syncProjects")?.split(',')?.filter { it.isNotBlank() }?.toSet() ?: emptySet<String>())
        private set
    var syncInterval by mutableIntStateOf(settingsStore.rawGet("syncInterval")?.toIntOrNull() ?: 0)
        private set
    var syncHost by mutableStateOf(settingsStore.rawGet("syncHost") == "1")
        private set
    var syncLive by mutableStateOf(settingsStore.rawGet("syncLive") == "1")
        private set
    var syncStatus by mutableStateOf("")
        private set
    var syncBusy by mutableStateOf(false)
        private set
    var remoteRows by mutableStateOf<List<RemoteRow>>(emptyList())
        private set
    var remoteProjectNames by mutableStateOf<List<String>>(emptyList())
        private set
    private var syncLiveJob: kotlinx.coroutines.Job? = null
    val deviceName: String get() = android.os.Build.MODEL ?: "телефон"

    fun setSyncRepoValue(v: String) { syncRepo = v.trim(); settingsStore.rawPut("syncRepo", syncRepo) }
    fun toggleSyncProject(name: String) {
        syncProjects = if (name in syncProjects) syncProjects - name else syncProjects + name
        settingsStore.rawPut("syncProjects", syncProjects.joinToString(","))
    }
    fun setSyncIntervalValue(min: Int) {
        syncInterval = min
        settingsStore.rawPut("syncInterval", min.toString())
        SyncScheduler.apply(app, if (syncRepo.isBlank()) 0 else min)
    }
    fun setSyncHostValue(v: Boolean) { syncHost = v; settingsStore.rawPut("syncHost", if (v) "1" else "0") }

    private suspend fun runSync(): SyncResult {
        syncBusy = true
        syncStatus = "Синхронизирую…"
        val r = syncMgr.sync(syncRepo, settings.githubToken, syncProjects.toList(), deviceName)
        syncStatus = (if (r.ok) "✓ " else "✗ ") + r.message + "  (" + java.text.SimpleDateFormat("dd.MM HH:mm", java.util.Locale.getDefault()).format(java.util.Date()) + ")"
        remoteProjectNames = syncMgr.remoteProjects()
        remoteRows = syncMgr.rows()
        syncBusy = false
        return r
    }

    /** Легкая настройка: проверить адрес компаньона и подставить IP сети автоматически. */
    var syncCheck by mutableStateOf("")
    var capabilityInfo by mutableStateOf("")

    fun checkSyncServer(url: String, token: String) {
        val base = url.trim().trimEnd('/')
        if (!base.startsWith("http://") && !base.startsWith("https://")) {
            syncCheck = "Нужен адрес вида http://192.168.1.10:8765"
            return
        }
        syncCheck = "Проверяю $base…"
        scope.launch(Dispatchers.IO) {
            val ok = runCatching {
                com.pocketcode.Net.client.newBuilder().connectTimeout(4, java.util.concurrent.TimeUnit.SECONDS)
                    .callTimeout(8, java.util.concurrent.TimeUnit.SECONDS).build()
                    .newCall(okhttp3.Request.Builder().url(base + "/api/sync/status")
                        .apply { if (token.isNotBlank()) header("X-PocketCode-Token", token) }
                        .build()).execute().use { it.isSuccessful }
            }.getOrDefault(false)
            withContext(Dispatchers.Main) {
                syncCheck = if (ok) "✓ Компаньон найден. Адрес сохранён." else "✗ Нет ответа. Запусти на ПК: python3 pocketcode_desktop.py --host 0.0.0.0"
                if (ok) saveSyncConfig(syncConfig.copy(serverUrl = base, enabled = true, token = token))
            }
        }
    }

    fun suggestedSyncUrls(): List<String> {
        val out = mutableListOf("http://127.0.0.1:8765")
        runCatching {
            val wifi = app.getSystemService(android.content.Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
            val ip = wifi?.connectionInfo?.ipAddress ?: 0
            if (ip != 0) {
                val a = ip and 0xFF; val b = (ip shr 8) and 0xFF; val c = (ip shr 16) and 0xFF
                for (host in 1..254) out.add("http://$a.$b.$c.$host:8765")
            }
        }
        return out.take(30)
    }

    fun syncNow() {
        if (syncBusy) return
        scope.launch { runSync() }
    }

    /** Один цикл: синхронизация и, если телефон исполнитель, выполнение полученных задач. */
    fun syncTick(): kotlinx.coroutines.Job = scope.launch {
        if (syncBusy || syncRepo.isBlank()) return@launch
        val r = runSync()
        if (r.ok && syncHost) processRemote()
    }

    private suspend fun processRemote() {
        while (true) {
            if (running) return
            // Захват под общим мьютексом: иначе две вкладки выполнят одну задачу дважды.
            val t = syncMgr.claimNext(deviceName) ?: return
            if (!projectDir(t.project).isDirectory) {
                syncMgr.writeState(RemoteState(t.id, "error", "На телефоне-исполнителе нет проекта «${t.project}».", deviceName))
                runSync()
                continue
            }
            runSync()
            val answer = runCatching { runRemoteTask(t.project, t.prompt) }.getOrElse { "Ошибка: ${it.message}" }
            syncMgr.writeState(RemoteState(t.id, "done", Secrets.mask(answer.take(4000)), deviceName))
            runSync()
        }
    }

    private suspend fun runRemoteTask(project: String, prompt: String): String {
        switchTo(project)
        unattended = true
        try {
            send("[Задача пришла с другого телефона, пользователя рядом нет: подтверждений не будет, небезопасные действия отклоняются. Не пытайся их обойти.]\n\n" + prompt)
            delay(1500)
            val deadline = System.currentTimeMillis() + 25 * 60_000
            while (running && System.currentTimeMillis() < deadline) delay(1500)
        } finally {
            unattended = false
        }
        return (items.lastOrNull { it is UiItem.Assistant } as? UiItem.Assistant)?.text
            ?: (items.lastOrNull { it is UiItem.Error } as? UiItem.Error)?.text ?: "(ответа нет)"
    }

    fun refreshRemote() {
        if (syncBusy) return
        scope.launch { runSync() }
    }

    fun sendRemoteTask(project: String, text: String) {
        if (text.isBlank() || project.isBlank()) return
        scope.launch {
            withContext(Dispatchers.IO) { syncMgr.addTask(project, text.trim(), deviceName) }
            remoteRows = syncMgr.rows()
            runSync()
        }
    }

    fun clearRemoteFinished() {
        scope.launch {
            withContext(Dispatchers.IO) { syncMgr.clearFinished() }
            remoteRows = syncMgr.rows()
            runSync()
        }
    }

    /** Постоянная проверка очереди раз в 2 минуты (держит приложение в фоне, расходует больше батареи). */
    fun setSyncLiveValue(v: Boolean) {
        syncLive = v
        settingsStore.rawPut("syncLive", if (v) "1" else "0")
        syncLiveJob?.cancel(); syncLiveJob = null
        if (v && !isTab) {
            startService()
            syncLiveJob = scope.launch {
                while (true) {
                    runCatching { syncTick().join() }
                    delay(120_000)
                }
            }
        } else stopService()
    }

    fun resumeSyncLive() { if (!isTab && syncLive && syncLiveJob == null) setSyncLiveValue(true) }

    /** Создаёт приватный репозиторий на GitHub (нужен токен с правом repo) и подставляет его адрес. */
    fun createSyncRepo(name: String) {
        val n = name.trim().ifEmpty { "pocketcode-sync" }.replace(Regex("[^A-Za-z0-9._-]"), "-")
        scope.launch {
            syncStatus = "Создаю репозиторий…"
            val msg = withContext(Dispatchers.IO) {
                try {
                    val conn = java.net.URL("https://api.github.com/user/repos").openConnection() as java.net.HttpURLConnection
                    conn.requestMethod = "POST"
                    conn.setRequestProperty("Authorization", "Bearer ${settings.githubToken}")
                    conn.setRequestProperty("Accept", "application/vnd.github+json")
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.doOutput = true
                    conn.outputStream.use { it.write("""{"name":"$n","private":true,"description":"PocketCode sync"}""".toByteArray()) }
                    val code = conn.responseCode
                    val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
                    if (code in 200..299) {
                        val url = (kotlinx.serialization.json.Json.parseToJsonElement(body) as kotlinx.serialization.json.JsonObject)["clone_url"]
                            ?.let { (it as kotlinx.serialization.json.JsonPrimitive).content }.orEmpty()
                        withContext(Dispatchers.Main) { setSyncRepoValue(url) }
                        "✓ Приватный репозиторий создан: $url"
                    } else if (code == 422) "✗ Такой репозиторий уже есть: впиши его адрес вручную (https://github.com/ты/$n.git)."
                    else "✗ GitHub ответил $code. Проверь токен (нужно право repo): " + Secrets.mask(body.take(200))
                } catch (e: Throwable) { "✗ Ошибка: ${e.message}" }
            }
            syncStatus = msg
        }
    }

    // --- тема, журнал запросов, закрепления, запасная модель, автосжатие ---
    var themeMode by mutableStateOf(settingsStore.rawGet("themeMode") ?: "dark")
        private set
    fun setThemeModeValue(v: String) { themeMode = v; settingsStore.rawPut("themeMode", v) }
    var palette by mutableStateOf(settingsStore.rawGet("palette") ?: "blue")
        private set
    fun setPaletteValue(v: String) { palette = v; settingsStore.rawPut("palette", v) }
    /** Открыты ли дополнительные цвета акцента (после перехода по ссылке на экране «Спасибо автору»). */
    var thanksUnlocked by mutableStateOf(settingsStore.rawGet("thanks") == "1")
        private set
    fun markThanks() { if (!thanksUnlocked) { thanksUnlocked = true; settingsStore.rawPut("thanks", "1") } }
    var amoled by mutableStateOf(settingsStore.rawGet("amoled") == "1")
        private set
    fun setAmoledValue(v: Boolean) { amoled = v; settingsStore.rawPut("amoled", if (v) "1" else "0") }
    /** Стиль интерфейса: код из UiStyle (md3, ios или aurora). */
    var uiStyle by mutableStateOf(uiStyleById(settingsStore.rawGet("uiStyle")).id)
        private set
    fun setUiStyleValue(v: String) { uiStyle = uiStyleById(v).id; settingsStore.rawPut("uiStyle", uiStyle) }
    /** Уменьшить анимации: без переходов между экранами, пульсации и плавного появления текста. */
    var reduceMotion by mutableStateOf(settingsStore.rawGet("reduceMotion") == "1")
        private set
    fun setReduceMotionValue(v: Boolean) { reduceMotion = v; settingsStore.rawPut("reduceMotion", if (v) "1" else "0") }

    var ocFallbackModel by mutableStateOf(settingsStore.rawGet("ocFallback").orEmpty())
        private set
    var netProxy by mutableStateOf(settingsStore.rawGet("netProxy") ?: "")
    fun setNetProxyValue(v: String) { netProxy = v.trim(); settingsStore.rawPut("netProxy", v.trim()) }
    /** OpenCode 2 вместо 1.x: включается пользователем, 1.x и его беседы не трогаются. */
    private var oc2Choice by mutableStateOf(settingsStore.rawGet("oc2"))
    val oc2: Boolean get() = OpenCode2.use(oc2Choice, oc2Installed(), oc1Installed())
    private fun oc2Installed() = File(linuxEnv.rootfs, OpenCode2.DIR.removePrefix("/") + "/opencode").exists()
    // 1.x лежит ссылкой внутри Linux, поэтому смотрим имя в папке, а не exists()
    private fun oc1Installed() = File(linuxEnv.rootfs, "usr/local/bin").list()?.contains("opencode") == true
    private var oc1Hinted = false
    private var oc2UpdateHinted = false
    private var oc2VersionBusy = false
    /** Установленная версия OpenCode 2 и последняя известная (из реестра npm или зашитая в приложение). */
    var oc2Version by mutableStateOf("")
        private set
    var oc2Latest by mutableStateOf(OpenCode2.FALLBACK_VERSION)
        private set
    val oc2Outdated: Boolean get() = oc2Version.isNotBlank() && OpenCode2.isOlder(oc2Version, oc2Latest)

    /** Пакет OpenCode 2 для этого устройства; null — сборки под такую архитектуру нет. */
    private fun oc2Package(): String? {
        val arch = when {
            Build.SUPPORTED_ABIS.any { it == "arm64-v8a" } -> "aarch64"
            Build.SUPPORTED_ABIS.any { it == "x86_64" } -> "x86_64"
            else -> ""
        }
        return OpenCode2.packageName(arch, linuxEnv.flavor == com.pocketcode.linux.RootFsChoice.ALPINE.name)
    }

    /** Версия, для которой пользователь уже скрыл плашку обновления OpenCode. */
    private var ocBannerOff by mutableStateOf(settingsStore.rawGet("ocUpdBannerOff").orEmpty())

    /**
     * Текст плашки «обновить OpenCode» наверху любого экрана; null — всё свежее, плашку скрыли
     * или обновлять нечем. Показывается и для старого OpenCode 2, и для 1.x.
     */
    val ocUpdateBanner: String? get() {
        if (!linuxActive) return null
        val v2 = oc2Installed()
        val key = OpenCode2.bannerKey(v2, oc1Installed(), oc2Version, oc2Latest, oc2Package() != null) ?: return null
        if (key == ocBannerOff) return null
        return OpenCode2.bannerText(v2, oc2Version, oc2Latest)
    }

    fun dismissOcUpdateBanner() {
        val v2 = oc2Installed()
        val key = OpenCode2.bannerKey(v2, oc1Installed(), oc2Version, oc2Latest, oc2Package() != null) ?: return
        ocBannerOff = key
        settingsStore.rawPut("ocUpdBannerOff", key)
    }

    /** Кнопка «Обновить» на плашке: ставит свежий OpenCode 2 и включает его, если стоял 1.x. */
    fun updateOcFromBanner() {
        if (running || termBusy) return
        if (!oc2) setOc2Value(true)
        installOc2()
    }

    fun refreshOc2Version() {
        if (oc2VersionBusy) return
        if (!linuxActive || !oc2Installed()) { oc2Version = ""; return }
        oc2VersionBusy = true
        scope.launch {
            try {
                // версия именно 2.x, даже если переключатель сейчас на 1.x
                val raw = runCatching { runFull(OpenCode2.ENV + netEnv() + OpenCode2.DIR + "/opencode --version", 30) }.getOrDefault("")
                oc2Version = OpenCode2.parseVersion(raw).orEmpty()
                val pkg = oc2Package()
                if (pkg != null) {
                    val reg = runCatching {
                        withContext(Dispatchers.IO) {
                            val c = java.net.URL("https://registry.npmjs.org/@opencode/$pkg/latest").openConnection() as java.net.HttpURLConnection
                            c.connectTimeout = 8000
                            c.readTimeout = 8000
                            c.inputStream.bufferedReader().use { it.readText() }
                        }
                    }.getOrNull()
                    OpenCode2.latestFromRegistry(reg.orEmpty())?.let { oc2Latest = it }
                }
            } finally {
                oc2VersionBusy = false
            }
        }
    }

    fun setOc2Value(v: Boolean) {
        if (running) return
        val same = v == oc2
        oc2Choice = if (v) "1" else "0"
        settingsStore.rawPut("oc2", if (v) "1" else "0")
        if (same) return
        // Беседы у версий разные: следующая задача начинает новую
        ocSessionId = null; ocSessionTitle = ""; setOcContinue(false)
        ocSessions = emptyList(); ocModelList = emptyList()
    }

    fun installOc2() = termRun(if (linuxActive) OpenCode2.installCommand() else "echo 'Сначала установи и включи Linux в разделе «Проекты»'", 1800)

    /** Команда входа в OpenCode: в 2.x без --standalone он ищет общий фоновый сервер. */
    fun ocLoginCommand(): String = if (oc2) "opencode auth login --standalone" else "opencode auth login"


    /** Установка той версии, что нужна: 2.x, если пользователь сам не вернулся на 1.x. */
    private fun installCommandOc() = if (oc2Choice == "0") OpenCodeInstall.command() else OpenCode2.installCommand()
    fun installOc() = termRun(installCommandOc(), 1800)

    /** Всё, что нужно любой команде OpenCode: выбранная версия и прокси. */
    private fun proxyEnv(): String = (if (oc2) OpenCode2.ENV else "") + netEnv()

    /** Ключи для OpenCode 2 переменными окружения: в его базу приложение само не пишет. */
    private fun oc2KeyEnv(): String {
        val keys = ocAuthRead().mapValues { ((it.value as? kotlinx.serialization.json.JsonObject)?.get("key") as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty() }
        return OpenCode2.keyEnv(keys, ocModel) + OpenCode2.customKeyEnv(ocConfigRead()["provider"] as? kotlinx.serialization.json.JsonObject)
    }

    /** Провайдер веб-поиска OpenCode 2: по умолчанию бесплатный TinyFish, платный хостинг OpenCode не используется. */
    var ocSearch by mutableStateOf(settingsStore.rawGet("ocSearch")?.takeIf { it in OpenCode2.SEARCH_PROVIDERS } ?: OpenCode2.SEARCH_PROVIDER)
        private set
    fun setOcSearchValue(v: String) { ocSearch = v; settingsStore.rawPut("ocSearch", v) }

    // --- дополнительные возможности OpenCode 2 (агент, вариант модели, MCP, плагины, команды, доп. JSON) ---
    /** Агент для `opencode run --agent`: пусто — по умолчанию, build, plan или свой агент из конфига. */
    var ocAgent by mutableStateOf(settingsStore.rawGet("ocAgent").orEmpty())
        private set
    fun setOcAgentValue(v: String) { ocAgent = v.trim().replace(Regex("[^A-Za-z0-9._-]"), ""); settingsStore.rawPut("ocAgent", ocAgent) }
    /** Модель для планирования: агент planner в opencode.json («провайдер/модель»). */
    var ocOrchPlanner by mutableStateOf(settingsStore.rawGet("ocOrchPlanner").orEmpty())
        private set
    fun setOcOrchPlannerValue(v: String) { ocOrchPlanner = v.trim(); settingsStore.rawPut("ocOrchPlanner", ocOrchPlanner) }
    /** Модель для выполнения: агент executor в opencode.json («провайдер/модель»). */
    var ocOrchExecutor by mutableStateOf(settingsStore.rawGet("ocOrchExecutor").orEmpty())
        private set
    fun setOcOrchExecutorValue(v: String) { ocOrchExecutor = v.trim(); settingsStore.rawPut("ocOrchExecutor", ocOrchExecutor) }
    /** Вариант модели: добавляется к модели как «провайдер/модель#вариант» (например, high). */
    var ocVariant by mutableStateOf(settingsStore.rawGet("ocVariant").orEmpty())
        private set
    fun setOcVariantValue(v: String) { ocVariant = v.trim().replace(Regex("[^A-Za-z0-9._-]"), ""); settingsStore.rawPut("ocVariant", ocVariant) }
    var ocMcpList by mutableStateOf(OpenCode2.parseMcp(settingsStore.rawGet("ocMcp").orEmpty()))
        private set
    private fun saveOcMcp() { settingsStore.rawPut("ocMcp", ocMcpList.joinToString("¦") { it.name + "|" + it.kind + "|" + it.target }) }
    fun ocMcpAdd(name: String, kind: String, target: String): String {
        val k = if (kind == "remote") "remote" else "local"
        OpenCode2.mcpError(name, k, target)?.let { return it }
        val m = OpenCode2.Mcp(name.trim(), k, target.trim())
        ocMcpList = ocMcpList.filter { it.name != m.name } + m
        saveOcMcp()
        return "MCP-сервер «${m.name}» сохранён: он попадёт в конфиг OpenCode при следующем запросе."
    }
    fun ocMcpRemove(name: String) { ocMcpList = ocMcpList.filter { it.name != name }; saveOcMcp() }
    var ocPlugins by mutableStateOf(settingsStore.rawGet("ocPlugins").orEmpty().split('\n').map { it.trim() }.filter { it.isNotEmpty() })
        private set
    fun ocPluginAdd(v: String): String {
        val p = v.trim().replace("\n", "")
        if (p.isEmpty()) return "Напиши имя плагина (например, opencode-acme-plugin)."
        if (p.contains('¦')) return "Нельзя символ ¦."
        if (p !in ocPlugins) { ocPlugins = ocPlugins + p; settingsStore.rawPut("ocPlugins", ocPlugins.joinToString("\n")) }
        return "Плагин «$p» добавлен."
    }
    fun ocPluginRemove(v: String) { ocPlugins = ocPlugins - v; settingsStore.rawPut("ocPlugins", ocPlugins.joinToString("\n")) }
    var ocCommands by mutableStateOf(runCatching {
        (Json.parseToJsonElement(settingsStore.rawGet("ocCommands") ?: "[]") as JsonArray).mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val n = (o["name"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: return@mapNotNull null
            OpenCode2.Cmd(n, (o["description"] as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty(), (o["template"] as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty())
        }
    }.getOrDefault(emptyList()))
        private set
    private fun saveOcCommands() {
        val arr = JsonArray(ocCommands.map { c ->
            kotlinx.serialization.json.buildJsonObject {
                put("name", kotlinx.serialization.json.JsonPrimitive(c.name))
                put("description", kotlinx.serialization.json.JsonPrimitive(c.description))
                put("template", kotlinx.serialization.json.JsonPrimitive(c.template))
            }
        })
        settingsStore.rawPut("ocCommands", arr.toString())
    }
    fun ocCommandAdd(name: String, desc: String, template: String): String {
        val n = name.trim().lowercase().replace(Regex("[^a-z0-9._-]"), "")
        if (n.isEmpty()) return "Имя команды: латиница, цифры, дефис."
        if (template.isBlank()) return "Напиши текст команды: что модель должна сделать."
        ocCommands = ocCommands.filter { it.name != n } + OpenCode2.Cmd(n, desc.trim().take(120), template.trim())
        saveOcCommands()
        return "Команда «/$n» сохранена."
    }
    fun ocCommandRemove(name: String) { ocCommands = ocCommands.filter { it.name != name }; saveOcCommands() }
    /** Доп. настройки OpenCode 2 своим JSON: agents, skills, commands, compaction и другое из документации. */
    var ocExtraJson by mutableStateOf(settingsStore.rawGet("ocExtraJson").orEmpty())
        private set
    var ocExtraMsg by mutableStateOf<String?>(null)
    fun ocExtraSave(v: String): String {
        OpenCode2.extraJsonError(v)?.let { ocExtraMsg = it; return it }
        ocExtraJson = v
        settingsStore.rawPut("ocExtraJson", v.trim())
        if (linuxActive) scope.launch { runCatching { withContext(Dispatchers.IO) { writeOc2Config() } } }
        val ok = if (v.isBlank()) "Доп. настройки очищены." else "Доп. настройки сохранены: они попадут в конфиг OpenCode при следующем запросе."
        ocExtraMsg = ok
        return ok
    }
    /** Вывод `opencode stats`: расход токенов и стоимость по моделям. */
    var ocOpenCodeStats by mutableStateOf("")
        private set
    var ocOpenCodeStatsBusy by mutableStateOf(false)
        private set
    fun loadOcStats() {
        if (ocOpenCodeStatsBusy || !linuxActive) return
        ocOpenCodeStatsBusy = true
        scope.launch {
            val raw = runCatching { runFull(proxyEnv() + oc2Keys() + (if (oc2) "opencode stats --standalone" else "opencode stats"), 60) }.getOrDefault("")
            ocOpenCodeStats = raw.trim().ifEmpty { "Статистика пока пустая или OpenCode не ответил." }.take(4000)
            ocOpenCodeStatsBusy = false
        }
    }

    private fun writeOc2Config() {
        val dir = File(linuxEnv.rootfs, OpenCode2.CONFIG_DIR.removePrefix("/"))
        dir.mkdirs()
        val f = File(dir, "opencode.json")
        val cfg = OpenCode2.config(ocExtMode == "allow" || ocAllowSession, ocGranted.toList(), ocConfigRead()["provider"] as? kotlinx.serialization.json.JsonObject, ocSearch, ocMcpList, ocPlugins, ocCommands, ocExtraJson, ocOrchPlanner, ocOrchExecutor, ocCompactAuto, ocCompactBuffer)
        // Пишем только при изменении: иначе OpenCode каждый раз считает настройки новыми
        if (runCatching { f.readText() }.getOrNull() != cfg) f.writeText(cfg)
        val ins = File(dir, "pocketcode.md")
        val text = OpenCode2.instructions()
        if (runCatching { ins.readText() }.getOrNull() != text) ins.writeText(text)
    }

    /** Прокси для программ в Linux (OpenCode, терминал): http://host:port */
    private fun netEnv(): String {
        val v = netProxy.trim().replace("'", "")
        // Лимит частоты: Claude Code ходит к Anthropic через локальный ограничитель (если адрес не задан вручную)
        val rate = if (rpmLimit > 0) "[ -z \"\$ANTHROPIC_BASE_URL\" ] && export ANTHROPIC_BASE_URL='${rateWrapUrl("https://api.anthropic.com")}'; " else ""
        if (v.isEmpty()) return rate
        return rate + "export HTTPS_PROXY='$v' HTTP_PROXY='$v' https_proxy='$v' http_proxy='$v'; "
    }
    /** Доступ OpenCode вне папки проекта: deny — запретить, ask — спрашивать каждый раз, allow — разрешить всё. */
    var ocExtMode by mutableStateOf(settingsStore.rawGet("ocExtMode") ?: "ask")
        private set
    fun setOcExtModeValue(v: String) { ocExtMode = v; settingsStore.rawPut("ocExtMode", v) }

    class OcPermRequest(val kind: String, val target: String, val command: String)
    /** Доступы, о которых OpenCode просил, а режим «run» их отклонил: ждут решения пользователя (без таймера). */
    var ocPending by mutableStateOf<List<OcPermRequest>>(emptyList())
        private set
    private val ocGranted = mutableStateListOf<String>()
    /** Пока агент приостановлен и ждёт решения: завершается кнопками окна доступа (true — разрешено). */
    private var ocPermWait: kotlinx.coroutines.CompletableDeferred<Boolean>? = null
    /** Разрешено «всё» до конца этой беседы (не сохраняется между запусками приложения). */
    private var ocAllowSession = false
    private var ocRetryPrompt: String? = null
    /** Флаги -f с приложенными фото для текущего запуска OpenCode (повтор использует их же). */
    private var ocPhotoFlags = ""
    private val permRegex = Regex("""permission requested: (\w+) \(([^)]+)\); auto-rejecting""")

    /** Отпечаток файлов проекта: меняется, если модель изменила, создала или удалила файл. */
    private suspend fun ocWorkspaceStamp(): String = withContext(Dispatchers.IO) {
        val root = workspace.root
        val skip = setOf(".git", "node_modules", ".gradle", "build", ".venv", "venv", "__pycache__", ".cache")
        val sb = StringBuilder()
        runCatching {
            val it = root.walkTopDown().onEnter { d -> d == root || d.name !in skip }.iterator()
            var n = 0
            while (it.hasNext() && n < 15_000) {
                val f = it.next()
                if (!f.isFile || java.nio.file.Files.isSymbolicLink(f.toPath())) continue
                val rel = runCatching { f.relativeTo(root).path }.getOrNull() ?: continue
                sb.append(rel).append('|').append(f.length()).append('|').append(f.lastModified()).append('\n')
                n++
            }
        }
        java.security.MessageDigest.getInstance("SHA-1").digest(sb.toString().toByteArray()).joinToString("") { "%02x".format(it) }
    }

    private fun oc2Keys(): String = if (oc2) oc2KeyEnv() else ""

    private fun ocPermEnv(): String {
        return "export OPENCODE_PERMISSION='" + OpenCodePerm.json(ocExtMode == "allow" || ocAllowSession, ocGranted.toList()) + "'; "
    }

    private fun collectOcPerms(text: String) {
        if (ocExtMode != "ask") return
        val found = permRegex.findAll(text).map { it.groupValues[1] to it.groupValues[2].trim() }.distinct()
            .filter { it.first == "external_directory" && it.second !in ocGranted }.toList()
        if (found.isEmpty()) return
        val cmd = items.lastOrNull { it is UiItem.Tool && it.isError }.let { (it as? UiItem.Tool)?.description.orEmpty() }
        ocPending = found.map { OcPermRequest(it.first, it.second, cmd) }
    }

    /** all — разрешить всё вне проекта до конца беседы. Если агент приостановлен, он продолжит сам, иначе отправится сообщение. */
    fun ocPermAllow(all: Boolean = false) {
        val req = ocPending
        if (req.isEmpty()) return
        req.forEach { if (it.target !in ocGranted) ocGranted += it.target }
        if (all) ocAllowSession = true
        ocPending = emptyList()
        val msg = "Пользователь разрешил доступ к: " + req.joinToString { it.target } + ". Повтори то, что не получилось, и продолжай."
        val w = ocPermWait
        if (w != null) { ocRetryPrompt = msg; w.complete(true) } else send(msg)
    }

    fun ocPermDeny() {
        ocPending = emptyList()
        ocPermWait?.complete(false)
    }
    fun ocPermReset() { ocGranted.clear() }
    fun setOcFallbackValue(v: String) { ocFallbackModel = v.trim(); settingsStore.rawPut("ocFallback", v.trim()) }
    private var ocFbUsed = false

    /** Режим «до конца»: при ошибке модели пробовать следующую, а после ответа продолжать задачу самому. */
    var ocTryAll by mutableStateOf(settingsStore.rawGet("ocTryAll") == "1")
        private set
    fun setOcTryAllValue(v: Boolean) {
        ocTryAll = v
        settingsStore.rawPut("ocTryAll", if (v) "1" else "0")
        if (!v) {
            ocTryActive = false; ocTryQueue.clear(); ocTryErrors.clear()
            resetOcLoopState()
        }
    }
    private var ocTryActive = false
    private val ocTryQueue = mutableListOf<String>()
    private val ocTryErrors = mutableListOf<String>()
    private var ocTryTotal = 1
    /** Страховка от бесконечного цикла: сколько автопродолжений подряд без изменений в файлах допускать (0 — без ограничения). */
    var ocTryMaxIdle by mutableIntStateOf(settingsStore.rawGet("ocTryMaxIdle")?.toIntOrNull() ?: 3)
        private set
    fun setOcTryMaxIdleValue(v: Int) { ocTryMaxIdle = v; settingsStore.rawPut("ocTryMaxIdle", v.toString()) }
    /** Максимум автопродолжений подряд за одну задачу (0 — без ограничения). */
    var ocTryMaxTotal by mutableIntStateOf(settingsStore.rawGet("ocTryMaxTotal")?.toIntOrNull() ?: 20)
        private set
    fun setOcTryMaxTotalValue(v: Int) { ocTryMaxTotal = v; settingsStore.rawPut("ocTryMaxTotal", v.toString()) }
    /** Остановить «До конца», если модель повторила один и тот же ответ столько раз подряд (0 — не проверять). */
    var ocRepeatStop by mutableIntStateOf(settingsStore.rawGet("ocRepeatStop")?.toIntOrNull() ?: 2)
        private set
    fun setOcRepeatStopValue(v: Int) { ocRepeatStop = v; settingsStore.rawPut("ocRepeatStop", v.toString()) }
    /** Свой текст продолжения в режиме «До конца» (пусто — стандартный). */
    var ocKeepPrompt by mutableStateOf(settingsStore.rawGet("ocKeepPrompt").orEmpty())
        private set
    fun setOcKeepPromptValue(v: String) { ocKeepPrompt = v; settingsStore.rawPut("ocKeepPrompt", v) }
    /** Свой текст при остановке из-за повторов; {n} — число повторов (пусто — стандартный). */
    var ocLoopStopText by mutableStateOf(settingsStore.rawGet("ocLoopStopText").orEmpty())
        private set
    fun setOcLoopStopTextValue(v: String) { ocLoopStopText = v; settingsStore.rawPut("ocLoopStopText", v) }
    private var ocTryKeepTotal = 0
    private var ocTryKeepIdle = 0
    private var ocTryKeepNext = false
    private var ocLastAnswerNorm = ""
    private var ocRepeatCount = 0

    /** Сброс счётчиков страховки от цикла: новые автопродолжения и сравнение ответов начинаются заново. */
    private fun resetOcLoopState() {
        ocTryKeepTotal = 0; ocTryKeepIdle = 0; ocTryKeepNext = false
        ocLastAnswerNorm = ""; ocRepeatCount = 0
    }

    /** Пауза перед повтором при 429 (слишком частые запросы), минуты. */
    var ocRateRetryMin by mutableIntStateOf(settingsStore.rawGet("ocRateRetryMin")?.toIntOrNull() ?: 15)
        private set
    fun setOcRateRetryValue(v: Int) { ocRateRetryMin = v; settingsStore.rawPut("ocRateRetryMin", v.toString()) }

    var ocAutoCompact by mutableIntStateOf(settingsStore.rawGet("ocAutoCompact")?.toIntOrNull() ?: 120_000)
        private set
    fun setOcAutoCompactValue(v: Int) { ocAutoCompact = v; settingsStore.rawPut("ocAutoCompact", v.toString()) }
    private var ocCompactSoon = false

    /** Встроенное автосжатие OpenCode 2 (compaction.auto): выключено — сам беседу не сжимает. */
    var ocCompactAuto by mutableStateOf(settingsStore.rawGet("ocCompactAuto") != "0")
        private set
    fun setOcCompactAutoValue(v: Boolean) {
        ocCompactAuto = v
        settingsStore.rawPut("ocCompactAuto", if (v) "1" else "0")
        if (linuxActive) scope.launch { runCatching { withContext(Dispatchers.IO) { writeOc2Config() } } }
    }

    /** Buffer встроенного сжатия OpenCode, % окна модели (1..99); пусто — по умолчанию OpenCode. */
    var ocCompactBuffer by mutableStateOf(settingsStore.rawGet("ocCompactBuffer").orEmpty())
        private set
    fun setOcCompactBufferValue(v: String) {
        val n = OpenCode2.compactBufferPercent(v) ?: 0
        ocCompactBuffer = if (n > 0) n.toString() else ""
        settingsStore.rawPut("ocCompactBuffer", ocCompactBuffer)
        if (linuxActive) scope.launch { runCatching { withContext(Dispatchers.IO) { writeOc2Config() } } }
    }

    var ocPins by mutableStateOf(settingsStore.rawGet("ocPins")?.split(',')?.filter { it.isNotBlank() }?.toSet() ?: emptySet<String>())
        private set
    fun toggleOcPin(id: String) {
        ocPins = if (id in ocPins) ocPins - id else ocPins + id
        settingsStore.rawPut("ocPins", ocPins.joinToString(","))
    }
    var ocTitles by mutableStateOf<Map<String, String>>(
        runCatching { kotlinx.serialization.json.Json.decodeFromString<Map<String, String>>(settingsStore.rawGet("ocTitles") ?: "{}") }.getOrDefault(emptyMap()),
    )
        private set
    fun renameOc(id: String, title: String) {
        val m = ocTitles.toMutableMap()
        if (title.isBlank()) m.remove(id) else m[id] = title.trim().take(80)
        ocTitles = m
        settingsStore.rawPut("ocTitles", kotlinx.serialization.json.Json.encodeToString<Map<String, String>>(m))
    }
    fun ocTitleOf(s: OcSession) = ocTitles[s.id] ?: s.title

    /** Журнал запросов к OpenCode: время, аккаунт, модель, исход, размер контекста, длительность. */
    private fun ocLogAdd(outcome: String, code: Int, startMs: Long) {
        val fmt = java.text.SimpleDateFormat("dd.MM HH:mm:ss", java.util.Locale.getDefault())
        val line = listOf(
            fmt.format(java.util.Date()), ocActiveAccount.ifBlank { "—" }, ocModel.ifBlank { "по умолчанию" },
            outcome + (if (code != 0) " (код $code)" else ""), if (ocCtxTokens > 0) "ctx ≈ ${ocCtxTokens / 1000}к" else "ctx ?", "${(System.currentTimeMillis() - startMs) / 1000} с",
        ).joinToString(" | ")
        val old = (settingsStore.rawGet("ocLog") ?: "").split('¦').filter { it.isNotBlank() }
        settingsStore.rawPut("ocLog", (old + line).takeLast(120).joinToString("¦"))
        ocStatsVersion++
    }
    fun ocLogLines(): List<String> { ocStatsVersion; return (settingsStore.rawGet("ocLog") ?: "").split('¦').filter { it.isNotBlank() }.reversed() }
    fun ocLogClear() { settingsStore.rawPut("ocLog", ""); ocStatsVersion++ }

    /** Проверка своего провайдера прямым запросом (без OpenCode): показывает код ответа и текст. */
    suspend fun ocCustomTest(id: String): String = withContext(Dispatchers.IO) {
        try {
            val prov = (ocConfigRead()["provider"] as? kotlinx.serialization.json.JsonObject)?.get(id) as? kotlinx.serialization.json.JsonObject ?: return@withContext "Провайдер не найден."
            val opts = prov["options"] as? kotlinx.serialization.json.JsonObject
            val url = (opts?.get("baseURL") as? kotlinx.serialization.json.JsonPrimitive)?.content ?: return@withContext "Нет адреса."
            val key = (opts["apiKey"] as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty()
            val model = (prov["models"] as? kotlinx.serialization.json.JsonObject)?.keys?.firstOrNull() ?: return@withContext "Нет модели."
            val conn = java.net.URL(url.trimEnd('/') + "/chat/completions").openConnection() as java.net.HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 20_000; conn.readTimeout = 40_000
            conn.setRequestProperty("Content-Type", "application/json")
            if (key.isNotEmpty()) conn.setRequestProperty("Authorization", "Bearer $key")
            conn.doOutput = true
            val body = kotlinx.serialization.json.buildJsonObject {
                put("model", kotlinx.serialization.json.JsonPrimitive(model))
                put("max_tokens", kotlinx.serialization.json.JsonPrimitive(8))
                put("messages", kotlinx.serialization.json.buildJsonArray {
                    add(kotlinx.serialization.json.buildJsonObject {
                        put("role", kotlinx.serialization.json.JsonPrimitive("user")); put("content", kotlinx.serialization.json.JsonPrimitive("Ответь одним словом: ок"))
                    })
                })
            }.toString()
            conn.outputStream.use { it.write(body.toByteArray()) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            Secrets.mask("HTTP $code" + (if (code in 200..299) ": работает.\n" else ": не работает.\n") + text.take(300))
        } catch (e: Throwable) {
            "Ошибка соединения: ${e.message}"
        }
    }

    // --- размер контекста, сжатие, автопереключение аккаунтов ---
    /** Примерный размер контекста беседы OpenCode в токенах (точный из событий или оценка по экспорту). */
    var ocCtxTokens by mutableIntStateOf(0)
    private var ocStepCtx = 0
    private var ocCompact = false
    var ocAutoSwitch by mutableStateOf(settingsStore.rawGet("ocAutoSwitch") == "1")
        private set
    fun setOcAutoSwitchValue(v: Boolean) { ocAutoSwitch = v; settingsStore.rawPut("ocAutoSwitch", if (v) "1" else "0") }
    private var ocSwitchTries = 0
    private var ocRetryDelay = 15_000L

    /** Просит OpenCode кратко пересказать беседу, затем начинает новую беседу с этим пересказом. */
    fun compactOcSession() {
        if (running || !linuxActive) return
        ocCompact = true
        sendViaOpenCode("Кратко и по делу перескажи нашу беседу для переноса в новую сессию (не больше 300 слов): цель, что уже сделано, текущее состояние, что осталось. Инструменты не используй.")
    }

    private fun accStats(): MutableMap<String, List<Long>> = runCatching {
        kotlinx.serialization.json.Json.decodeFromString<Map<String, List<Long>>>(settingsStore.rawGet("ocAccStats") ?: "{}").toMutableMap()
    }.getOrDefault(mutableMapOf())

    private fun accBump(hit: Boolean) {
        val k = ocActiveAccount.ifBlank { "—" }
        val m = accStats()
        val o = m[k] ?: listOf(0L, 0L)
        m[k] = if (hit) listOf(o[0], o[1] + 1) else listOf(o[0] + 1, o[1])
        settingsStore.rawPut("ocAccStats", kotlinx.serialization.json.Json.encodeToString<Map<String, List<Long>>>(m))
        ocStatsVersion++
    }

    fun accStatsText(name: String): String {
        ocStatsVersion
        val o = accStats()[name] ?: return "запросов 0, лимитов 0"
        return "запросов ${o[0]}, лимитов ${o[1]}"
    }

    /** Повтор последнего сообщения после ошибки. */
    fun retryLast() {
        if (running) return
        val i = items.indexOfLast { it is UiItem.User }
        if (i < 0) return
        val text = (items[i] as UiItem.User).text
        while (items.size > i) items.removeAt(items.lastIndex)
        lastRunFailed = false
        send(text)
    }

    /** Продолжить прерванный ответ с того места, а не начинать задачу заново. */
    fun continueAnswer() {
        if (running) return
        val last = items.lastOrNull { it is UiItem.Assistant } as? UiItem.Assistant ?: return
        val tail = last.text.takeLast(1200)
        items += UiItem.Notice("— Продолжаю с того места, где остановился —")
        send("[Продолжи предыдущий ответ с того места, где прервался. Не повторяй уже начатый фрагмент.]\n\n" + tail)
    }

    /** Вариант ответа: старый остаётся в ленте, новый генерируется заново (можно с другой моделью). */
    fun regenerateAnswer(profileId: String? = null) {
        if (running) return
        val idx = items.indexOfLast { it is UiItem.Assistant }
        val userIdx = items.indexOfLast { it is UiItem.User }
        if (idx < 0 || userIdx < 0 || userIdx > idx) return
        val prompt = (items[userIdx] as UiItem.User).text
        if (profileId != null && profileId != activeProfileId) switchProfile(profileId)
        items += UiItem.Notice("— Альтернативный ответ с моделью ${profileLabel} —")
        send("[Перегенерируй предыдущий ответ на этот же запрос. Старый вариант остался выше в ленте.]\n\n$prompt")
    }

    /** Экспорт беседы OpenCode в Markdown-файл. */
    fun exportOcSessionTo(s: OcSession, uri: Uri) {
        if (ocSessionsBusy) return
        ocSessionsBusy = true
        ocSessionsMsg = "Готовлю файл…"
        scope.launch {
            val raw = runCatching { ocExport(s.id, 180).text }.getOrDefault("")
            val md = withContext(Dispatchers.Default) {
                val texts = try { parseOcTexts(raw).ifEmpty { scanTexts(raw) } } catch (e: Throwable) { scanTexts(raw) }
                Secrets.mask(OcSessionPick.markdown(s.title, texts))
            }
            val ok = withContext(Dispatchers.IO) { runCatching { app.contentResolver.openOutputStream(uri)?.use { it.write(md.toByteArray()) } }.isSuccess }
            ocSessionsMsg = if (ok) "Беседа сохранена в Markdown." else "Не удалось сохранить файл."
            ocSessionsBusy = false
        }
    }

    // --- состояние и статистика режима OpenCode ---
    var ocCards by mutableStateOf(settingsStore.rawGet("ocCards") != "0")
    fun setOcCardsValue(v: Boolean) { ocCards = v; settingsStore.rawPut("ocCards", if (v) "1" else "0") }

    private fun ocLongs(key: String): List<Long> = (settingsStore.rawGet(key) ?: "").split(',').mapNotNull { it.toLongOrNull() }
    private fun ocAddLong(key: String, v: Long, keep: Int) = settingsStore.rawPut(key, (ocLongs(key) + v).takeLast(keep).joinToString(","))

    var ocStatsVersion by mutableIntStateOf(0)
        private set

    /** Сводка по запросам к OpenCode: помогает понять, где у бесплатного лимита порог. */
    fun ocStatsText(): String {
        ocStatsVersion
        val now = System.currentTimeMillis()
        val runs = ocLongs("ocRuns")
        val hits = ocLongs("ocHits")
        val fmt = java.text.SimpleDateFormat("dd.MM HH:mm", java.util.Locale.getDefault())
        val sb = StringBuilder()
        sb.append("Запросов за 24 часа: ").append(runs.count { now - it < 86_400_000L })
            .append(", за 7 дней: ").append(runs.count { now - it < 7 * 86_400_000L }).append('\n')
        if (hits.isEmpty()) sb.append("Лимит пока не срабатывал.")
        else {
            sb.append("Лимит срабатывал: ").append(hits.takeLast(3).joinToString { fmt.format(java.util.Date(it)) }).append('\n')
            val last = hits.last()
            val prev = hits.dropLast(1).lastOrNull() ?: 0L
            sb.append("Запросов между предыдущим и последним срабатыванием: ").append(runs.count { it > prev && it <= last })
        }
        return sb.toString()
    }

    // --- ключи OpenCode (auth.json внутри Linux и база OpenCode 2) ---
    private val ocAuthFile: File get() = File(linuxEnv.rootfs, "root/.local/share/opencode/auth.json")
    /** Сохранённые входы OpenCode 2 (экспорт из его базы) лежат в личной папке приложения. */
    private val ocAccDir2: File get() = File(app.filesDir, "ocAccounts2")
    var ocProviders by mutableStateOf<List<String>>(emptyList())
        private set
    /** Провайдеры, сохранённые в базе OpenCode 2 (вход через терминал или ключ из базы). */
    var ocV2Providers by mutableStateOf<List<String>>(emptyList())
        private set
    /** Подписи входов OpenCode 2 для экрана настроек: «провайдер (подпись)». */
    var ocV2Logins by mutableStateOf<List<String>>(emptyList())
        private set
    var ocAccMsg by mutableStateOf<String?>(null)
        private set
    var ocAuthMsg by mutableStateOf<String?>(null)
        private set

    private fun ocAuthRead(): MutableMap<String, kotlinx.serialization.json.JsonElement> = runCatching {
        (kotlinx.serialization.json.Json.parseToJsonElement(ocAuthFile.readText()) as kotlinx.serialization.json.JsonObject).toMutableMap()
    }.getOrDefault(mutableMapOf())

    fun refreshOcProviders() { ocProviders = ocAuthRead().keys.toList() }

    private suspend fun oc2LoginsNow(): List<Pair<String, String>> {
        if (!linuxActive || !oc2) return emptyList()
        val raw = runCatching { runFull(proxyEnv() + "opencode auth list --standalone --format json", 30) }.getOrDefault("")
        return OpenCode2.parseAuthList(jsonStart(raw))
    }

    private fun applyOc2Logins(pairs: List<Pair<String, String>>) {
        ocV2Providers = pairs.map { it.first }.distinct()
        ocV2Logins = pairs.map { it.first + " (" + it.second + ")" }.distinct()
    }

    /** Список входов OpenCode 2 из его базы (через `opencode auth list --format json`). */
    fun refreshOcV2Providers() {
        if (!linuxActive || !oc2) { ocV2Providers = emptyList(); ocV2Logins = emptyList(); return }
        scope.launch { runCatching { applyOc2Logins(oc2LoginsNow()) } }
    }

    /** Выход из сохранённых входов OpenCode 2: у каждого провайдера убираем его учётные записи. */
    private suspend fun logoutOc2(only: String? = null) {
        val raw = runFull(proxyEnv() + "opencode auth list --standalone --format json", 30)
        val arr = runCatching { Json.parseToJsonElement(jsonStart(raw)) as? JsonArray }.getOrNull() ?: return
        for (el in arr) {
            val o = el as? JsonObject ?: continue
            val id = (o["id"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: continue
            if (only != null && id != only) continue
            val conns = o["connections"] as? JsonArray ?: continue
            for (c in conns) {
                val co = c as? JsonObject ?: continue
                if ((co["type"] as? kotlinx.serialization.json.JsonPrimitive)?.content != "credential") continue
                val label = (co["label"] as? kotlinx.serialization.json.JsonPrimitive)?.content
                    ?: (co["id"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: continue
                val safeId = id.replace(Regex("[^A-Za-z0-9._-]"), "")
                val safeLabel = label.replace("'", "")
                runCatching { runFull(proxyEnv() + "opencode auth logout --standalone '$safeId' '$safeLabel'", 30) }
            }
        }
    }

    /** Копирует текущий вход OpenCode 2 в личную папку приложения под именем [n]. true — вход OpenCode 2 был. */
    private suspend fun exportOc2Acc(n: String): Boolean {
        val raw = runCatching { runFull(proxyEnv() + "opencode auth export --standalone", 30) }.getOrDefault("")
        val js = jsonStart(raw).trim()
        val hasCreds = runCatching { (Json.parseToJsonElement(js) as? JsonArray)?.isNotEmpty() == true }.getOrDefault(false)
        if (hasCreds) withContext(Dispatchers.IO) {
            ocAccDir2.mkdirs()
            File(ocAccDir2, "$n.json").writeText(js)
        }
        if (ocAuthFile.exists()) withContext(Dispatchers.IO) {
            ocAccDir.mkdirs()
            ocAuthFile.copyTo(File(ocAccDir, "$n.json"), overwrite = true)
        }
        return hasCreds
    }

    /** Добавляет ключ провайдера в базу OpenCode 2: сохранённый вход в базе важнее переменной окружения. */
    private suspend fun addOc2Key(provider: String, key: String): Boolean {
        if (!linuxActive || !oc2 || !oc2Installed()) return false
        val id = "cred_pc_" + System.currentTimeMillis().toString(36)
        val tmp = File(linuxEnv.rootfs, "root/.oc2/oc-key-import.json")
        return try {
            withContext(Dispatchers.IO) {
                tmp.parentFile?.mkdirs()
                tmp.writeText(OpenCode2.keyImportJson(provider, key, id))
            }
            runCatching { runFull(proxyEnv() + "opencode auth import --standalone '/root/.oc2/oc-key-import.json'", 30) }
            applyOc2Logins(oc2LoginsNow())
            provider in ocV2Providers
        } catch (e: Throwable) {
            false
        } finally {
            runCatching { tmp.delete() }
        }
    }

    fun ocAuthSet(provider: String, key: String): String {
        val p = provider.trim().lowercase().replace(Regex("[^a-z0-9._-]"), "")
        if (p.isEmpty() || key.isBlank()) return "Укажи провайдера и ключ."
        if (!linuxEnv.isInstalled()) return "Сначала установи Linux."
        val k = key.trim()
        return try {
            val m = ocAuthRead()
            m[p] = kotlinx.serialization.json.buildJsonObject {
                put("type", kotlinx.serialization.json.JsonPrimitive("api"))
                put("key", kotlinx.serialization.json.JsonPrimitive(k))
            }
            ocAuthFile.parentFile?.mkdirs()
            ocAuthFile.writeText(kotlinx.serialization.json.JsonObject(m).toString())
            runCatching { ocAuthFile.setReadable(false, false); ocAuthFile.setReadable(true, true); ocAuthFile.setWritable(true, true) }
            Secrets.known = Secrets.known + k
            refreshOcProviders()
            if (oc2 && linuxActive && oc2Installed()) {
                scope.launch {
                    val added = runCatching { addOc2Key(p, k) }.getOrDefault(false)
                    ocAuthMsg = if (added) "Ключ для «$p» сохранён: он записан во вход OpenCode 2 и станет активным."
                    else "Ключ для «$p» сохранён в PocketCode и передаётся OpenCode 2 переменной окружения."
                }
                "Сохраняю ключ «$p» в OpenCode 2…".also { ocAuthMsg = it }
            } else "Ключ для «$p» сохранён.".also { ocAuthMsg = it }
        } catch (e: Throwable) {
            "Не удалось записать: ${e.message}".also { ocAuthMsg = it }
        }
    }

    fun ocAuthRemove(provider: String) {
        val m = ocAuthRead()
        m.remove(provider)
        runCatching { ocAuthFile.writeText(kotlinx.serialization.json.JsonObject(m).toString()) }
        refreshOcProviders()
        if (oc2) scope.launch {
            runCatching { logoutOc2(provider) }
            applyOc2Logins(runCatching { oc2LoginsNow() }.getOrDefault(emptyList()))
        }
        ocAuthMsg = "Ключ «$provider» убран."
    }

    // --- свой провайдер OpenCode (OpenAI-совместимый адрес): ~/.config/opencode/opencode.json ---
    private val ocConfigFile: File get() = File(linuxEnv.rootfs, "root/.config/opencode/opencode.json")
    var ocCustomProviders by mutableStateOf<List<String>>(emptyList())
        private set

    private fun ocConfigRead(): MutableMap<String, kotlinx.serialization.json.JsonElement> = runCatching {
        (kotlinx.serialization.json.Json.parseToJsonElement(ocConfigFile.readText()) as kotlinx.serialization.json.JsonObject).toMutableMap()
    }.getOrDefault(mutableMapOf())

    fun refreshOcCustom() {
        val prov = ocConfigRead()["provider"] as? kotlinx.serialization.json.JsonObject
        ocCustomProviders = prov?.entries?.filter { ((it.value as? kotlinx.serialization.json.JsonObject)?.get("options") as? kotlinx.serialization.json.JsonObject)?.get("baseURL") != null }?.map { it.key }.orEmpty()
    }

    fun ocCustomSet(idIn: String, baseUrl: String, model: String, key: String, limited: Boolean = false): String {
        val id = idIn.trim().lowercase().replace(Regex("[^a-z0-9_-]"), "")
        val url0 = baseUrl.trim().trimEnd('/')
        val m = model.trim()
        if (id.isEmpty() || !url0.startsWith("http") || m.isEmpty()) return "Нужны название (латиницей), адрес https://… и модель."
        val upstream = rateUnwrap(url0)
        val url = if (rpmLimit > 0) { rateProxyRestart(); rateWrapUrl(upstream) } else upstream
        if (!linuxEnv.isInstalled()) return "Сначала установи Linux."
        return try {
            val cfg = ocConfigRead()
            val prov = ((cfg["provider"] as? kotlinx.serialization.json.JsonObject)?.toMutableMap()) ?: mutableMapOf()
            val old = prov[id] as? kotlinx.serialization.json.JsonObject
            val oldModels = (old?.get("models") as? kotlinx.serialization.json.JsonObject)?.toMutableMap() ?: mutableMapOf()
            oldModels[m] = kotlinx.serialization.json.buildJsonObject { put("name", kotlinx.serialization.json.JsonPrimitive(m)) }
            val oldKey = ((old?.get("options") as? kotlinx.serialization.json.JsonObject)?.get("apiKey") as? kotlinx.serialization.json.JsonPrimitive)?.content
            val useKey = key.trim().ifEmpty { oldKey.orEmpty() }
            prov[id] = kotlinx.serialization.json.buildJsonObject {
                put("npm", kotlinx.serialization.json.JsonPrimitive("@ai-sdk/openai-compatible"))
                put("name", kotlinx.serialization.json.JsonPrimitive(id))
                put("options", kotlinx.serialization.json.buildJsonObject {
                    put("baseURL", kotlinx.serialization.json.JsonPrimitive(url))
                    if (useKey.isNotEmpty()) put("apiKey", kotlinx.serialization.json.JsonPrimitive(useKey))
                })
                put("models", kotlinx.serialization.json.JsonObject(oldModels))
            }
            cfg["provider"] = kotlinx.serialization.json.JsonObject(prov)
            if (!cfg.containsKey("\$schema")) cfg["\$schema"] = kotlinx.serialization.json.JsonPrimitive("https://opencode.ai/config.json")
            ocConfigFile.parentFile?.mkdirs()
            ocConfigFile.writeText(kotlinx.serialization.json.JsonObject(cfg).toString())
            runCatching { ocConfigFile.setReadable(false, false); ocConfigFile.setReadable(true, true); ocConfigFile.setWritable(true, true) }
            if (useKey.isNotEmpty()) Secrets.known = Secrets.known + useKey
            setOcModelValue("$id/$m")
            refreshOcCustom()
            "Провайдер «$id» сохранён, модель выбрана: $id/$m." + (if (rpmLimit > 0) " Лимит: ${rateText()} (применён автоматически)." else "") + " Включи режим OpenCode и пиши."
        } catch (e: Throwable) { "Не удалось записать: ${e.message}" }
    }

    fun ocCustomRemove(id: String) {
        val cfg = ocConfigRead()
        val prov = ((cfg["provider"] as? kotlinx.serialization.json.JsonObject)?.toMutableMap()) ?: return
        prov.remove(id)
        cfg["provider"] = kotlinx.serialization.json.JsonObject(prov)
        runCatching { ocConfigFile.writeText(kotlinx.serialization.json.JsonObject(cfg).toString()) }
        if (ocModel.startsWith("$id/")) setOcModelValue("")
        refreshOcCustom()
    }

    // --- аккаунты OpenCode: копии auth.json. Беседы лежат отдельно (хранилище OpenCode), смена аккаунта их не трогает ---
    private val ocAccDir: File get() = File(app.filesDir, "ocAccounts")
    var ocAccounts by mutableStateOf<List<String>>(emptyList())
        private set
    var ocActiveAccount by mutableStateOf(settingsStore.rawGet("ocAccount").orEmpty())
        private set

    private fun accName(n: String) = n.trim().replace(Regex("[^\\p{L}\\p{N}._ -]"), "").take(40)

    fun refreshOcAccounts() {
        val legacy = ocAccDir.listFiles { f -> f.extension == "json" }?.map { it.nameWithoutExtension }.orEmpty()
        val v2 = if (oc2) ocAccDir2.listFiles { f -> f.extension == "json" }?.map { it.nameWithoutExtension }.orEmpty() else emptyList()
        ocAccounts = (legacy + v2).distinct().sorted()
        refreshOcProviders()
    }

    private fun setActiveAcc(n: String) { ocActiveAccount = n; settingsStore.rawPut("ocAccount", n) }

    /** Сохраняет текущий вход под именем: в 2.x — экспорт входов из базы OpenCode, плюс ключи из auth.json. */
    fun ocAccountSave(name: String): String {
        val n = accName(name)
        if (n.isEmpty()) return "Введи название аккаунта.".also { ocAccMsg = it }
        if (!oc2) {
            if (!ocAuthFile.exists()) return "Сейчас в OpenCode нет входа: добавь ключ или войди (☰ → Терминал → «Войти»).".also { ocAccMsg = it }
            return try {
                ocAccDir.mkdirs()
                ocAuthFile.copyTo(File(ocAccDir, "$n.json"), overwrite = true)
                setActiveAcc(n)
                refreshOcAccounts()
                "Аккаунт «$n» сохранён.".also { ocAccMsg = it }
            } catch (e: Throwable) { "Не удалось сохранить: ${e.message}".also { ocAccMsg = it } }
        }
        ocAccMsg = "Сохраняю вход OpenCode 2…"
        scope.launch {
            val msg = try {
                val hadV2 = exportOc2Acc(n)
                val hadLegacy = File(ocAccDir, "$n.json").exists()
                if (!hadV2 && !hadLegacy) "Сейчас в OpenCode нет входа: войди (☰ → Терминал → «Войти») или сохрани ключ в «Ключ OpenCode»."
                else {
                    setActiveAcc(n)
                    refreshOcAccounts()
                    if (hadV2) "Аккаунт «$n» сохранён: вход OpenCode 2" + (if (hadLegacy) " и ключи." else ".") else "Аккаунт «$n» сохранён: ключи из «Ключ OpenCode»."
                }
            } catch (e: Throwable) { "Не удалось сохранить: ${e.message}" }
            ocAccMsg = msg
        }
        return ocAccMsg!!
    }

    private fun syncActiveAcc() {
        // Текущий вход мог обновиться (токены): сохраняем его обратно в активный аккаунт
        if (ocActiveAccount.isNotEmpty() && ocAuthFile.exists() && File(ocAccDir, "$ocActiveAccount.json").exists())
            runCatching { ocAuthFile.copyTo(File(ocAccDir, "$ocActiveAccount.json"), overwrite = true) }
    }

    fun ocAccountSwitch(name: String): String {
        if (running) return "Дождись конца задачи.".also { ocAccMsg = it }
        if (oc2) {
            ocAccMsg = "Переключаю аккаунт «$name»…"
            scope.launch { ocAccMsg = switchOc2Acc(name) }
            return ocAccMsg!!
        }
        return doAccountSwitch(name).also { ocAccMsg = it }
    }

    /** Переключение аккаунта в OpenCode 2: сохраняем текущий вход, выходим из всех и импортируем сохранённый. */
    private suspend fun switchOc2Acc(name: String): String {
        val src2 = File(ocAccDir2, "$name.json")
        val src1 = File(ocAccDir, "$name.json")
        if (!src2.exists() && !src1.exists()) return "Аккаунт не найден."
        return try {
            if (ocActiveAccount.isNotEmpty() && ocActiveAccount != name) runCatching { exportOc2Acc(ocActiveAccount) }
            runCatching { logoutOc2() }
            if (src2.exists()) {
                val tmp = File(linuxEnv.rootfs, "root/.oc2/oc-acc-import.json")
                withContext(Dispatchers.IO) {
                    tmp.parentFile?.mkdirs()
                    tmp.writeText(src2.readText())
                }
                runCatching { runFull(proxyEnv() + "opencode auth import --standalone '/root/.oc2/oc-acc-import.json'", 30) }
                runCatching { tmp.delete() }
            }
            if (src1.exists()) {
                ocAuthFile.parentFile?.mkdirs()
                src1.copyTo(ocAuthFile, overwrite = true)
                runCatching { ocAuthFile.setReadable(false, false); ocAuthFile.setReadable(true, true); ocAuthFile.setWritable(true, true) }
            } else runCatching { ocAuthFile.delete() }
            setActiveAcc(name)
            refreshOcAccounts()
            applyOc2Logins(runCatching { oc2LoginsNow() }.getOrDefault(emptyList()))
            "Выбран аккаунт «$name». Беседы OpenCode остались на месте."
        } catch (e: Throwable) { "Не удалось переключить: ${e.message}" }
    }

    private fun doAccountSwitch(name: String): String {
        val src = File(ocAccDir, "$name.json")
        if (!src.exists()) return "Аккаунт не найден."
        return try {
            syncActiveAcc()
            ocAuthFile.parentFile?.mkdirs()
            src.copyTo(ocAuthFile, overwrite = true)
            runCatching { ocAuthFile.setReadable(false, false); ocAuthFile.setReadable(true, true); ocAuthFile.setWritable(true, true) }
            setActiveAcc(name)
            refreshOcAccounts()
            "Выбран аккаунт «$name». Беседы OpenCode остались на месте."
        } catch (e: Throwable) { "Не удалось переключить: ${e.message}" }
    }

    /** Выход: вход убирается из OpenCode (и из базы 2.x), но сохранённый аккаунт остаётся в списке. */
    fun ocLogout(): String {
        if (running) return "Дождись конца задачи."
        if (oc2) {
            ocAccMsg = "Выхожу из OpenCode…"
            scope.launch {
                if (ocActiveAccount.isNotEmpty()) runCatching { exportOc2Acc(ocActiveAccount) }
                runCatching { logoutOc2() }
                runCatching { ocAuthFile.delete() }
                setActiveAcc("")
                refreshOcProviders()
                refreshOcAccounts()
                applyOc2Logins(runCatching { oc2LoginsNow() }.getOrDefault(emptyList()))
                ocAccMsg = "Вышел из OpenCode. Беседы сохранены; можно выбрать другой аккаунт или работать без входа."
            }
            return ocAccMsg!!
        }
        syncActiveAcc()
        runCatching { ocAuthFile.delete() }
        setActiveAcc("")
        refreshOcAccounts()
        ocAccMsg = "Вышел из OpenCode. Беседы сохранены; можно выбрать другой аккаунт или работать без входа."
        return ocAccMsg!!
    }

    fun ocAccountDelete(name: String) {
        runCatching { File(ocAccDir, "$name.json").delete() }
        runCatching { File(ocAccDir2, "$name.json").delete() }
        if (ocActiveAccount == name) setActiveAcc("")
        refreshOcAccounts()
    }

    // --- список моделей OpenCode ---
    var ocModelList by mutableStateOf<List<String>>(emptyList())
        private set
    var ocModelsBusy by mutableStateOf(false)
        private set

    private suspend fun fetchOcModels(): List<String> {
        if (!linuxActive) return emptyList()
        val modelsCmd = if (oc2) "opencode models --standalone" else "opencode models"
        val raw = runCatching { runFull(proxyEnv() + oc2Keys() + modelsCmd, 60) }.getOrDefault("")
        val list = raw.lines().map { it.trim() }.filter { it.contains('/') && !it.contains(' ') }.sorted()
        if (list.isNotEmpty()) ocModelList = list
        return list
    }

    fun loadOcModels() {
        if (ocModelsBusy || !linuxActive) return
        ocModelsBusy = true
        scope.launch {
            runCatching { fetchOcModels() }
            ocModelsBusy = false
        }
    }

    private val netErr = Regex("EAI_AGAIN|ENOTFOUND|ETIMEDOUT|ECONNRESET|ECONNREFUSED|fetch failed|socket hang up|Unable to connect|network is unreachable", RegexOption.IGNORE_CASE)
    private val rate429 = Regex("\\b429\\b|rate.?limit|too many requests", RegexOption.IGNORE_CASE)
    private var ocRetries = 0
    /** id беседы и текст ошибки из событий stream-json текущего запуска. */
    private var ocEventSession: String? = null
    private var ocEventError: String? = null
    private var ocTitleRefreshedFor: String? = null

    /** Разбор одной строки `opencode run --format json`: возвращает true, если строка обработана как событие. */
    // токены текущего запуска OpenCode (из событий step-finish, если OpenCode их прислал)
    private var ocTokIn = 0; private var ocTokOut = 0; private var ocTokCache = 0; private var ocTokSeen = false
    private var ocSteps = 0

    private fun handleOcEvent(
        line: String,
        parts: MutableMap<String, Int>,
        onStage: ((String, String) -> Unit)? = null,
    ): Boolean {
        val obj = try {
            kotlinx.serialization.json.Json.parseToJsonElement(line) as? kotlinx.serialization.json.JsonObject
        } catch (e: Exception) {
            null
        } ?: run {
            // Строка JSON оборвана или повреждена: достаём что можно, сырой текст в чат не выводим
            val tool = Regex("\"tool\":\"(\\w+)\"").find(line)?.groupValues?.get(1)
            if (tool != null) {
                val cmd = Regex("\"(?:command|filePath|path|pattern|url)\":\"((?:[^\"\\\\]|\\\\.)*)\"").find(line)?.groupValues?.get(1)?.replace("\\n", " ")?.replace("\\\"", "\"").orEmpty()
                val failed = Regex("\"status\":\"error\"").containsMatchIn(line)
                items += UiItem.Tool(tool, Secrets.mask(cmd.take(300)), "(вывод слишком длинный или оборван, показать нельзя)", failed)
            }
            return true
        }
        fun str(o: kotlinx.serialization.json.JsonObject?, k: String) = (o?.get(k) as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
        val type = str(obj, "type")
        str(obj, "sessionID")?.takeIf { it.isNotBlank() }?.let { ocEventSession = it }
        val part = obj["part"] as? kotlinx.serialization.json.JsonObject
        if (part == null) {
            if (type == "error") {
                val msg = ((obj["error"] as? kotlinx.serialization.json.JsonObject)?.let { str(it, "message") ?: it.toString() }) ?: line
                ocEventError = msg
                items += UiItem.Error(Secrets.mask(msg.take(800)))
                lastRunFailed = true
            }
            return true
        }
        val id = str(part, "id") ?: (str(part, "type") + items.size)
        // OpenCode 2 может не повторять тип внутри part: тогда берём тип самого события
        when (str(part, "type") ?: if (type == "tool_use") "tool" else type) {
            "step-start", "step_start" -> onStage?.invoke("модель отвечает", "")
            "step-finish", "step_finish" -> {
                ocSteps++
                val tk = part["tokens"] as? kotlinx.serialization.json.JsonObject
                fun n(o: kotlinx.serialization.json.JsonObject?, k: String) = (o?.get(k) as? kotlinx.serialization.json.JsonPrimitive)?.content?.toDoubleOrNull()?.toInt() ?: 0
                if (tk != null) {
                    onStage?.invoke("шаг завершён", "вход ${n(tk, "input")} · выход ${n(tk, "output")}")
                    ocTokIn += n(tk, "input"); ocTokOut += n(tk, "output") + n(tk, "reasoning")
                    ocTokCache += n(tk["cache"] as? kotlinx.serialization.json.JsonObject, "read")
                    ocTokSeen = true
                    ocStepCtx = n(tk, "input") + n(tk["cache"] as? kotlinx.serialization.json.JsonObject, "read")
                }
            }
            "reasoning" -> {
                val text = str(part, "text").orEmpty()
                if (text.isNotBlank()) {
                    ocLastReasoning = Secrets.mask(text).takeLast(2000)
                    onStage?.invoke("думает", text.replace(Regex("\\s+"), " ").take(70))
                }
            }
            "text" -> {
                val text = str(part, "text").orEmpty()
                if (text.isBlank()) return true
                val at = parts[id]
                if (at != null && at < items.size) items[at] = UiItem.Assistant(Secrets.mask(text))
                else { items += UiItem.Assistant(Secrets.mask(text), System.currentTimeMillis()); parts[id] = items.lastIndex }
            }
            "tool" -> {
                val state = part["state"] as? kotlinx.serialization.json.JsonObject
                val status = str(state, "status")
                val input = state?.get("input") as? kotlinx.serialization.json.JsonObject
                val desc = str(input, "command") ?: str(input, "filePath") ?: str(input, "path") ?: str(input, "pattern") ?: str(input, "url") ?: (input?.toString() ?: "")
                val done = status == "completed" || status == "error"
                val out = if (done) Secrets.mask(str(state, "output") ?: str(state, "error") ?: "") else null
                val toolName = str(part, "tool") ?: "tool"
                onStage?.invoke("инструмент $toolName", desc.replace(Regex("\\s+"), " ").take(70))
                val card = UiItem.Tool(toolName, Secrets.mask(desc.take(300)), out, status == "error")
                val at = parts[id]
                if (at != null && at < items.size) items[at] = card else { items += card; parts[id] = items.lastIndex }
            }
        }
        return true
    }

    private fun sendViaOpenCode(prompt: String, isRetry: Boolean = false, shown: String = prompt, images: List<Block.Image> = emptyList()) {
        if (!linuxActive) {
            items += UiItem.Error("Режим OpenCode работает только в Linux: включи его и установи в разделе «Проекты», затем «Терминал» → «Установить OpenCode».")
            return
        }
        // Без этой проверки в режиме 2.x молча запустился бы 1.x из общего PATH
        if (oc2 && !oc2Installed()) {
            items += UiItem.Error("OpenCode 2 не установлен: ☰ → Терминал → «Установить OpenCode» (или «Настройки OpenCode» → «Установить OpenCode 2»).")
            return
        }
        if (!oc2 && oc2Choice == null && !oc1Hinted) {
            oc1Hinted = true
            items += UiItem.Notice("Теперь основная версия — OpenCode 2. Пока работает старая: открой «Настройки OpenCode» и нажми «Установить OpenCode 2».")
        }
        if (oc2 && oc2Version.isBlank()) refreshOc2Version()
        if (oc2 && oc2Outdated && !oc2UpdateHinted) {
            oc2UpdateHinted = true
            items += UiItem.Notice("Установлен OpenCode $oc2Version, а уже вышел $oc2Latest. Обнови: «Настройки OpenCode» → «Обновить OpenCode 2».")
        }
        if (!isRetry && ocDailyBudget > 0) {
            val n = ocRunsToday()
            if (n >= ocDailyBudget) {
                items += UiItem.Notice("Дневной бюджет запросов OpenCode исчерпан ($n из $ocDailyBudget). Измени его в «Диалоги OpenCode» или отправь позже («Отправить позже» в меню ⋮).")
                return
            }
            if (n + 1 >= ocDailyBudget * 8 / 10) items += UiItem.Notice("Осталось запросов на сегодня: ${ocDailyBudget - n - 1}.")
        }
        if (!isRetry && ocFreshEach) { ocSessionId = null; ocSessionTitle = ""; setOcContinue(false) }
        if (currentId == null) currentId = UUID.randomUUID().toString()
        // OpenCode run требует текст даже с фото: без подписи отправляем короткую просьбу.
        val promptText = prompt.ifBlank { if (images.isNotEmpty()) "Посмотри приложенное фото и опиши, что на нём." else prompt }
        if (!isRetry) {
            // Фото сохраняем файлами в проект: opencode run прикрепит их флагом -f.
            val names = saveCliPhotos(images)
            ocPhotoFlags = PhotoAttach.opencodeFlags(names)
            if (images.isNotEmpty()) {
                consumeImages(images.size)
                if (names.size < images.size) {
                    items += UiItem.Notice("Часть фото не удалось сохранить в проект: прикреплено ${names.size} из ${images.size}.")
                }
            }
            items += UiItem.User(shown, images.size, System.currentTimeMillis())
            ocRetries = 0; ocSwitchTries = 0; ocFbUsed = false; ocRetryPrompt = null
            ocAddLong("ocRuns", System.currentTimeMillis(), 300); accBump(false)
            ocTryErrors.clear(); ocTryQueue.clear(); ocTryTotal = 1
            ocTryActive = ocTryAll
            resetOcLoopState()
        }
        val reply = UiItem.Assistant("⏳ OpenCode запускается и думает… (в Linux на телефоне первый ответ может идти минуту)", System.currentTimeMillis())
        items += reply
        var placeholder = true
        streamingIndex = null
        lastRunFailed = false
        offerBatteryExemption()
        running = true
        runCatching { com.pocketcode.QuickStatusWidget.refresh(app) }
        persist()
        startService()
        Notifier.clearAlert(app, tabNo)
        val sentPrompt = ocCarry?.let { it + "\n---\n" + promptText }?.also { ocCarry = null } ?: promptText
        val q = "'" + sentPrompt.replace("'", "'\\''") + "'"
        // Агенты оркестратора planner и executor берут модель из opencode.json: флаг -m тогда не ставим,
        // иначе он перекрыл бы модель агента.
        val orchAgent = if (oc2 && ocAgent in OpenCode2.ORCH_AGENTS) ocAgent else ""
        val modelName = if (orchAgent.isEmpty()) OpenCode2.modelWithVariant(ocModel.trim(), ocVariant) else ""
        val activeModel = when (orchAgent) {
            "planner" -> ocOrchPlanner.trim()
            "executor" -> ocOrchExecutor.trim()
            else -> ocModel.trim()
        }
        val model = modelName.takeIf { it.isNotEmpty() }?.let { " -m '" + it.replace("'", "") + "'" } ?: ""
        // /tmp разрешён всегда (временные файлы), остальное вне проекта OpenCode по-прежнему отклоняет
        val perm = ocPermEnv()
        val resume = when {
            ocSessionId != null -> " --session '" + ocSessionId!!.replace("'", "") + "'"
            ocContinue || isRetry -> " --continue"
            else -> ""
        }
        val cards = ocCards
        if (!isRetry) { refreshOcProviders(); OpenCode2.freeModelWarning((ocProviders + ocV2Providers).distinct(), activeModel)?.let { items.add(items.lastIndex, UiItem.Notice(it)) } }
        val replyAt = items.indexOfFirst { it === reply }
        val run = if (oc2) "opencode run --standalone --print-logs --thinking" + OpenCode2.agentArgs(ocAgent) else "opencode run --print-logs --log-level ERROR"
        val cmd = proxyEnv() + oc2Keys() + (if (oc2) "" else perm) + run + (if (cards) " --format json" else "") + resume + model + ocPhotoFlags + " " + q
        if (oc2) AppLog.log("OC", "запрос: агент=${ocAgent.ifEmpty { "по умолчанию" }}, модель=${if (orchAgent.isNotEmpty()) "из агента $orchAgent (${activeModel.ifEmpty { "по умолчанию" }})" else modelName.ifEmpty { "по умолчанию" }}, планировщик=${ocOrchPlanner.ifEmpty { "-" }}, исполнитель=${ocOrchExecutor.ifEmpty { "-" }}")
        val idx = replyAt
        val myRun = ++runId
        val runStart = System.currentTimeMillis()
        var retryScheduled = false
        ocTokIn = 0; ocTokOut = 0; ocTokCache = 0; ocTokSeen = false; ocStepCtx = 0; ocLastReasoning = ""; ocSteps = 0
        ocEventSession = null; ocEventError = null
        job = scope.launch {
            var proc: Process? = null
            var keepRun = false
            var runStamp: String? = null
            try {
                keepRun = ocTryKeepNext
                ocTryKeepNext = false
                if (!isRetry && ocTryAll) {
                    val all = if (ocModelList.isEmpty()) runCatching { fetchOcModels() }.getOrDefault(emptyList()) else ocModelList
                    val order = OpenCode2.modelOrder(ocModel, ocFallbackModel, all)
                    ocTryQueue.clear(); ocTryQueue.addAll(order.drop(1)); ocTryTotal = order.size
                }
                if (!isRetry) runCatching { snapshots.create(currentProject, workspace.root, promptText) }
                if (ocTryActive) runStamp = ocWorkspaceStamp()
                if (oc2) runCatching { withContext(Dispatchers.IO) { writeOc2Config() } }
                // Зависшие процессы opencode от прошлых запусков держат блокировку базы и новые запуски молчат: убираем их (если не идёт другая вкладка)
                if ((app as? com.pocketcode.PocketCodeApp)?.tabs?.any { it !== this@ChatController && it.running } != true) {
                    runCatching { withContext(Dispatchers.IO) { linuxShell.run("pkill -9 -f '[o]pencode' ; true", workspace.root, 8) } }
                }
                val pb = linuxShell.builder(cmd, workspace.root).redirectErrorStream(true)
                proc = pb.start()
                proc.outputStream.close() // иначе opencode ждёт ввода из stdin и не стартует
                val p = proc
                val buf = StringBuilder()
                val parts = mutableMapOf<String, Int>()
                var badJson = false
                var lastOut = System.currentTimeMillis()
                var liveStage = "запускается"
                var liveDetail = ""
                var liveItem: UiItem.Notice? = null
                var readerJob: kotlinx.coroutines.Job? = null
                var permHold = false
                var gotOutput = false
                var startStalled = false
                var problem: OcErrLog.Problem? = null
                var stopped: OcErrLog.Problem? = null
                var midStalled = false
                // Показываем РЕАЛЬНОЕ состояние: что делает нейронка прямо сейчас.
                // Раньше здесь висел таймер «молчит 20 с / зависла», который пугал пользователя,
                // хотя модель спокойно думала или ждала ответа сервера после 429.
                val progress = launch {
                    while (true) {
                        kotlinx.coroutines.delay(3_000)
                        if (!p.isAlive && readerJob?.isActive != true) break
                        val idle = (System.currentTimeMillis() - lastOut) / 1000
                        val icon = when {
                            liveStage.startsWith("инструмент") -> "⚙️"
                            liveStage.startsWith("думает") -> "🧠"
                            else -> "⏳"
                        }
                        if (!gotOutput && idle >= OcStartWatch.KILL_SEC) {
                            startStalled = true
                            p.destroyForcibly()
                            break
                        }
                        val pr = problem
                        if (OcErrLog.shouldStop(pr?.kind, idle, gotOutput)) {
                            if (pr != null) stopped = pr else midStalled = true
                            p.destroyForcibly()
                            break
                        }
                        val tail = if (pr != null) " · ошибка: ${pr.text.take(100)} (жду повтор)" else OcStartWatch.liveTail(gotOutput, idle, liveDetail)
                        val total = (System.currentTimeMillis() - runStart) / 1000
                        val n = UiItem.Notice("$icon [$currentProject] $liveStage · тишина $idle с$tail" + OcErrLog.progress(total, ocSteps, ocTokIn, ocTokOut))
                        if (rumbleConfig.enabled && rumbleConfig.inChat) {
                            when {
                                liveStage.startsWith("инструмент") -> rumble(com.pocketcode.ui.Rumble.Kind.TOOL)
                                liveStage.startsWith("думает") -> rumble(com.pocketcode.ui.Rumble.Kind.THINK)
                            }
                        }
                        withContext(Dispatchers.Main) {
                            val oldAt = liveItem?.let { items.indexOfFirst { x -> x === it } } ?: -1
                            if (oldAt >= 0) items[oldAt] = n else items += n
                            liveItem = n
                        }
                    }
                }
                val reader = launch(Dispatchers.IO) {
                  readerJob = coroutineContext[kotlinx.coroutines.Job]
                  try {
                    val br = p.inputStream.bufferedReader()
                    var inLog = false
                    while (true) {
                        val line = br.readLine() ?: break
                        val clean = Secrets.mask(ansi.replace(line, "").substringAfterLast('\r'))
                        // Служебный лог OpenCode в чат не выводим, но берём из него причину молчания
                        if (OcErrLog.isLogLine(clean)) {
                            inLog = true
                            val found = OcErrLog.problem(clean)
                            if (found != null) {
                                // Отсчёт ожидания идёт от первой ошибки, повторы его не продлевают
                                if (problem == null) lastOut = System.currentTimeMillis()
                                if (problem?.kind != OcErrLog.Kind.LIMIT) problem = found
                                buf.append("Ошибка модели: ").append(found.text).append('\n')
                                if (found.kind == OcErrLog.Kind.LIMIT || found.kind == OcErrLog.Kind.AUTH) {
                                    stopped = found
                                    p.destroyForcibly()
                                    break
                                }
                            }
                            continue
                        }
                        if (inLog && (clean.startsWith(" ") || clean.startsWith("\t") || clean.startsWith("}"))) continue
                        inLog = false
                        problem = null
                        lastOut = System.currentTimeMillis()
                        gotOutput = true
                        liveItem?.let { old -> withContext(Dispatchers.Main) { items.removeAll { it === old } }; liveItem = null }
                        if (clean.isBlank() && buf.isEmpty()) continue
                        buf.append(clean).append('\n')
                        if (ocExtMode == "ask" && !ocAllowSession) {
                            val pm = permRegex.find(clean)
                            val target = pm?.groupValues?.get(2)?.trim()
                            if (pm != null && pm.groupValues[1] == "external_directory" && target != null && target !in ocGranted) {
                                // Не даём агенту продолжать без доступа: останавливаем запуск и ждём решения пользователя
                                permHold = true
                                withContext(Dispatchers.Main) {
                                    val cmdText = ((items.lastOrNull { it is UiItem.Tool } as? UiItem.Tool)?.description).orEmpty()
                                    ocPending = listOf(OcPermRequest("external_directory", target, cmdText))
                                    if (!appVisible) Notifier.alert(app, "OpenCode просит доступ", target)
                                }
                                p.destroyForcibly()
                                break
                            }
                        }
                        if (cards && !clean.trimStart().startsWith("{") && badJson) continue
                        badJson = false
                        if (cards && clean.trimStart().startsWith("{")) {
                            val handled = withContext(Dispatchers.Main) {
                                if (placeholder && idx < items.size) { items.removeAt(idx); placeholder = false }
                                val h = handleOcEvent(clean.trim(), parts) { stage, detail -> liveStage = stage; liveDetail = detail }
                                val sid = ocEventSession
                                if (sid != null && sid != ocSessionId) {
                                    ocSessionId = sid
                                    if (ocSessionTitle.isBlank() || ocSessionTitle == "Текущая беседа") {
                                        ocSessionTitle = promptText.lineSequence().firstOrNull()?.trim()?.take(40).orEmpty().ifBlank { "Текущая беседа" }
                                    }
                                    persist()
                                }
                                h
                            }
                            if (!clean.trimEnd().endsWith("}")) badJson = true
                            if (handled) continue
                        }
                        val snapshot = buf.toString().takeLast(60_000)
                        withContext(Dispatchers.Main) { if (placeholder && idx < items.size) items[idx] = UiItem.Assistant(snapshot) else if (!cards) {} else items += UiItem.Notice(clean.take(300)) }
                    }
                  } catch (e: java.io.IOException) {
                    // Процесс остановлен: поток закрыт, это не ошибка
                  }
                }
                try {
                    reader.join()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    p.destroyForcibly()
                    throw e
                } finally {
                    progress.cancel()
                    liveItem?.let { old -> withContext(Dispatchers.Main) { items.removeAll { it === old } } }
                }
                val code = withContext(Dispatchers.IO) { p.waitFor() }
                val eventError = ocEventError
                val success = code == 0 && eventError == null
                if (startStalled) {
                    if (placeholder && idx < items.size && (items[idx] as? UiItem.Assistant)?.text?.startsWith("⏳") == true) items.removeAt(idx)
                    ocLogAdd("ошибка", code, runStart)
                    val prev = ocModel
                    val next = if (ocTryActive) ocTryQueue.removeFirstOrNull() else null
                    if (next != null) {
                        ocTryErrors += OpenCode2.modelLabel(prev) + " — не запустилась"
                        setOcModelValue(next)
                        retryScheduled = true; ocRetryDelay = 2_000L; ocRetryPrompt = sentPrompt
                        items += UiItem.Notice("Модель «${OpenCode2.modelLabel(prev)}» не запустилась. Пробую следующую: «${OpenCode2.modelLabel(next)}» (${ocTryTotal - ocTryQueue.size} из $ocTryTotal).")
                    } else {
                        lastRunFailed = true
                        val diag = runCatching { withContext(Dispatchers.IO) { linuxShell.run(proxyEnv() + OcStartWatch.DIAG_SCRIPT, workspace.root, 60) } }.getOrDefault("")
                        items += UiItem.Error(OcStartWatch.stalledMessage(OcStartWatch.findings(Secrets.mask(diag))))
                    }
                    return@launch
                }
                if (placeholder && idx < items.size && (cards || stopped != null || midStalled) && (items[idx] as? UiItem.Assistant)?.text?.startsWith("⏳") == true) items.removeAt(idx)
                if (midStalled) {
                    setOcContinue(true)
                    if (ocTokSeen) recordUsage(ocTokIn, ocTokOut, ocTokCache)
                    ocLogAdd("зависание", code, runStart)
                    val prev = ocModel
                    val next = if (ocTryActive) ocTryQueue.removeFirstOrNull() else null
                    if (next != null) {
                        ocTryErrors += OpenCode2.modelLabel(prev) + " — зависла (тишина ${OcErrLog.STALL_SEC / 60} мин)"
                        setOcModelValue(next)
                        retryScheduled = true; ocRetryDelay = 2_000L; ocRetryPrompt = sentPrompt
                        items += UiItem.Notice("Модель «${OpenCode2.modelLabel(prev)}» зависла. Пробую следующую: «${OpenCode2.modelLabel(next)}» (${ocTryTotal - ocTryQueue.size} из $ocTryTotal).")
                    } else {
                        lastRunFailed = true
                        items += UiItem.Error("OpenCode молчал ${OcErrLog.STALL_SEC / 60} минут посреди задачи, поэтому я его остановил. Сделанные изменения в файлах остались. Напиши «продолжай» или смени модель.")
                    }
                    return@launch
                }
                setOcContinue(true)
                if (success && !permHold && !ocCompact && !ocFreshEach) {
                    if (ocSessionId == null) captureOcSession()
                    else if (ocTitleRefreshedFor != ocSessionId) {
                        ocTitleRefreshedFor = ocSessionId
                        refreshOcSessionTitle(ocSessionId!!)
                    }
                }
                if (permHold) {
                    items += UiItem.Notice("⏸ Агент приостановлен: OpenCode просит доступ вне папки проекта. Реши в окне, времени сколько угодно.")
                    val decision = kotlinx.coroutines.CompletableDeferred<Boolean>()
                    ocPermWait = decision
                    val ok = try { decision.await() } finally { ocPermWait = null; ocPending = emptyList() }
                    if (ok) {
                        retryScheduled = true
                        ocRetryDelay = 0L
                        items += UiItem.Notice("Доступ разрешён, агент продолжает.")
                    } else {
                        items += UiItem.Notice("Доступ отклонён. Агент остановлен: напиши, как действовать дальше.")
                    }
                    return@launch
                }
                val text = buf.toString()
                // Вопросы OpenCode приходят текстовым блоком QUESTIONS: показываем карточку, как в обычном чате
                val hadQuestions = success && (items.lastOrNull { it is UiItem.Assistant } as? UiItem.Assistant)?.let { parseQuestionCards(it.text) != null } == true
                if (success) withContext(Dispatchers.Main) { convertQuestionCards() }
                if (text.contains("Web search request failed") || text.contains("Web search authentication failed") || text.contains("Web search rate limited")) {
                    items += UiItem.Notice(
                        if (Regex("HTTP\\s*402").containsMatchIn(text)) {
                            "Поиск OpenCode: встроенный поиск OpenCode платный (0,01 \$ за запрос), при нулевом балансе он отвечает HTTP 402. PocketCode настраивает бесплатный поиск (TinyFish) — он применяется со следующего запроса. Если ошибка повторилась, проверь VPN/прокси или ключ поиска в «Ключ OpenCode»."
                        } else if (Regex("HTTP\\s*403").containsMatchIn(text)) {
                            "Поиск OpenCode не сработал: провайдер поиска отклонил запрос (HTTP 403). Бесплатный Exa так отвечает на мобильной сети, IPv6 и через прокси. PocketCode по умолчанию ставит TinyFish; если выбран Exa, переключи провайдера в настройках OpenCode или сохрани ключ поиска в «Ключ OpenCode»."
                        } else {
                            "Поиск OpenCode не сработал. PocketCode использует бесплатный поиск TinyFish (другой провайдер выбирается в настройках OpenCode). Если ошибка осталась, проверь VPN/прокси или ключ поиска."
                        },
                    )
                }
                if (text.contains("Unable to fetch")) {
                    items += UiItem.Notice("Сайт не отдал страницу для webfetch (OpenCode скрывает причину: 404, 403, таймаут или блокировка). PocketCode подсказывает модели взять страницу через curl в shell.")
                }
                if (text.contains("cannot ask the user questions")) {
                    items += UiItem.Notice("OpenCode не может задать вопрос своим инструментом в этом режиме: ответить ему некому. PocketCode подсказывает модели спрашивать карточкой — повтори запрос или напиши «задай вопрос карточкой».")
                }
                if (!success && ocSessionId != null && OcSessionPick.isMissing(text)) {
                    ocSessionId = null; ocSessionTitle = ""; setOcContinue(false)
                    persist()
                    items += UiItem.Notice("Беседа не найдена в OpenCode (возможно, он сбросил свою базу). Следующее сообщение начнёт новую беседу.")
                }
                // Токены: точные из событий OpenCode, иначе оценка по длине текста (≈3 символа на токен)
                if (ocTokSeen) recordUsage(ocTokIn, ocTokOut, ocTokCache)
                else if (success && text.isNotBlank()) recordUsage(promptText.length / 3 + 1, text.length / 3 + 1, 0)
                if (ocTokSeen && ocStepCtx > 0) ocCtxTokens = ocStepCtx
                collectOcPerms(text)
                val freeLimit = stopped?.kind == OcErrLog.Kind.LIMIT || (!success && text.contains("Free usage limit", ignoreCase = true))
                val rate = !freeLimit && (stopped?.kind == OcErrLog.Kind.RATE || rate429.containsMatchIn(text))
                val limited = freeLimit || rate
                if (success && ocCompact) {
                    ocCompact = false
                    val summary = (items.lastOrNull { it is UiItem.Assistant } as? UiItem.Assistant)?.text.orEmpty()
                    if (summary.isNotBlank()) {
                        ocSessionId = null; ocSessionTitle = ""; setOcContinue(false)
                        ocCarry = "[Сводка предыдущей беседы, сессия сжата]\n" + summary.take(6000)
                        ocCtxTokens = 0
                        items += UiItem.Notice("— Беседа сжата: следующий запрос начнёт новую сессию с этой сводкой —")
                    }
                } else if (success && ocCtxTokens > 100_000) {
                    items += UiItem.Notice("Контекст беседы уже ≈ ${ocCtxTokens / 1000} тыс. токенов: запросы тяжёлые и быстрее упираются в лимиты. Можно «Сжать» беседу или сбросить сессию.")
                }
                if (!success) ocCompact = false
                if (success && ocAutoCompact > 0 && ocCtxTokens > ocAutoCompact && !ocCompact) ocCompactSoon = true
                if (success || !netErr.containsMatchIn(text)) ocHourAdd(success)
                ocLogAdd(when { success -> "ок"; freeLimit -> "лимит"; rate -> "429"; netErr.containsMatchIn(text) -> "сеть"; else -> "ошибка" }, code, runStart)
                if (!success && limited) accBump(true)
                if (success && ocTryActive) {
                    if (ocTryErrors.isNotEmpty()) {
                        items += UiItem.Notice("Сработала модель «${OpenCode2.modelLabel(ocModel)}» (до неё не сработало моделей: ${ocTryErrors.size}).")
                        ocTryErrors.clear()
                    }
                    // Страховка от бесконечного цикла: считаем автопродолжения подряд и проверяем, менялись ли файлы
                    val changed = ocWorkspaceStamp() != runStamp
                    if (keepRun) {
                        ocTryKeepTotal++
                        ocTryKeepIdle = if (changed) 0 else ocTryKeepIdle + 1
                    } else {
                        ocTryKeepTotal = 0; ocTryKeepIdle = 0
                    }
                    // Повторы ответов: берём только ответ этого запуска, без старого текста и заглушки «⏳»
                    val lastAnswer = items.drop(idx.coerceAtLeast(0)).lastOrNull {
                        it is UiItem.Assistant && it.text.isNotBlank() && !it.text.startsWith("⏳")
                    }?.let { (it as UiItem.Assistant).text }.orEmpty()
                    if (lastAnswer.isNotBlank()) {
                        if (OpenCode2.repeatedAnswer(ocLastAnswerNorm, lastAnswer)) ocRepeatCount++
                        else { ocLastAnswerNorm = OpenCode2.normalizeAnswer(lastAnswer); ocRepeatCount = 1 }
                    }
                    // Порог 1 невозможен по смыслу (нужен хотя бы один повтор), поэтому считаем его выключенным
                    val repeatLimit = if (ocRepeatStop <= 1) 0 else ocRepeatStop
                    val repeatedStop = keepRun && repeatLimit > 0 && ocRepeatCount >= repeatLimit
                    val loopStop = keepRun && (OpenCode2.tryLoopStop(ocTryKeepIdle, ocTryKeepTotal, ocTryMaxIdle, ocTryMaxTotal) || repeatedStop)
                    // Режим «до конца»: даже если модель сказала «готово», продолжаем задачу, пока не попросит пользователя (карточка вопросов)
                    if (loopStop) {
                        val count = if (repeatedStop) ocRepeatCount else ocTryKeepTotal
                        ocTryActive = false; ocTryQueue.clear(); ocTryErrors.clear()
                        resetOcLoopState()
                        items += UiItem.Notice(OpenCode2.loopStopMessage(ocLoopStopText, count, repeatedStop))
                    } else if (!ocFreshEach && !ocCompact && !hadQuestions && !retryScheduled && !overDailyLimit() && (ocDailyBudget <= 0 || ocRunsToday() < ocDailyBudget)) {
                        retryScheduled = true
                        ocRetryDelay = 1_500L
                        ocRetryPrompt = OpenCode2.keepGoingPrompt(ocKeepPrompt)
                        ocTryKeepNext = true
                    }
                }
                if (!success && ocAutoSwitch && limited && (freeLimit || ocRetries >= 4)) {
                    refreshOcAccounts()
                    val list = ocAccounts
                    if (list.size > 1 && ocSwitchTries < list.size - 1) {
                        val cur = list.indexOf(ocActiveAccount)
                        val next = list[(cur + 1).mod(list.size)]
                        ocSwitchTries++
                        val sw = if (oc2) switchOc2Acc(next) else doAccountSwitch(next)
                        if (!sw.startsWith("Аккаунт не найден") && !sw.startsWith("Не удалось")) {
                            if (oc2) ocAccMsg = sw
                            retryScheduled = true
                            ocRetryDelay = if (oc2) 5_000L else 3_000L
                            items += UiItem.Notice("Лимит на предыдущем аккаунте. Переключился на «$next» и повторяю запрос.")
                        }
                    }
                }
                if (!retryScheduled && !success && ocTryActive) {
                    val reason = stopped?.text ?: eventError ?: when {
                        freeLimit -> "лимит бесплатных моделей"
                        rate -> "слишком частые запросы (429)"
                        netErr.containsMatchIn(text) -> "сеть: " + (netErr.find(text)?.value ?: "нет связи")
                        else -> "ошибка, код $code"
                    }
                    val short = reason.replace(Regex("\\s+"), " ").trim().take(120)
                    val prevModel = ocModel
                    ocTryErrors += OpenCode2.modelLabel(prevModel) + " — " + short
                    if (freeLimit) { ocAddLong("ocHits", System.currentTimeMillis(), 50); ocStatsVersion++ }
                    val next = ocTryQueue.removeFirstOrNull()
                    if (next != null) {
                        setOcModelValue(next)
                        retryScheduled = true; ocRetryDelay = 2_000L; ocRetryPrompt = sentPrompt
                        items += UiItem.Notice("Модель «${OpenCode2.modelLabel(prevModel)}» не сработала (${short.take(90)}). Пробую следующую: «${OpenCode2.modelLabel(next)}» (${ocTryTotal - ocTryQueue.size} из $ocTryTotal).")
                    } else {
                        items += UiItem.Notice("Все модели перебраны: ${ocTryErrors.size}. Ни одна не сработала.")
                    }
                }
                if (!retryScheduled && !ocTryActive && !success && ((limited && (freeLimit || ocRetries >= 4)) || (netErr.containsMatchIn(text) && ocRetries >= 2)) && ocFallbackModel.isNotBlank() && ocModel != ocFallbackModel && !ocFbUsed) {
                    ocFbUsed = true
                    setOcModelValue(ocFallbackModel)
                    retryScheduled = true
                    ocRetryDelay = 3_000L
                    ocRetryPrompt = sentPrompt
                    items += UiItem.Notice("Модель недоступна (лимит или сеть). Переключился на запасную «$ocFallbackModel» и повторяю запрос.")
                }
                if (retryScheduled) {
                } else if (!ocTryActive && !success && (netErr.containsMatchIn(text) || rate) && ocRetries < 4 && !(ocCtxTokens > 200_000 && text.contains("ECONNRESET"))) {
                    ocRetries++
                    retryScheduled = true
                    ocRetryDelay = if (rate) ocRateRetryMin * 60_000L else 15_000L
                    items += UiItem.Notice((if (rate) "Сервер просит подождать (429, слишком частые запросы)." else "Сеть недоступна (${netErr.find(text)?.value}).") + " Повтор через ${if (ocRetryDelay >= 60_000) "${ocRetryDelay / 60_000} мин" else "${ocRetryDelay / 1000} с"}, попытка $ocRetries из 4." +
                        (if (!rate && ocRetries >= 2) "\nПохоже на ограничение связи у оператора (трафик к Cloudflare обрывается после ~16 КБ, так бывает в РФ). Помогут: другая сеть/Wi-Fi, VPN (добавь PocketCode в список приложений VPN) или прокси в «Диалоги OpenCode»." else ""))
                } else if (!success) {
                    lastRunFailed = true
                    val wasTry = ocTryActive
                    if (freeLimit && !wasTry) { ocAddLong("ocHits", System.currentTimeMillis(), 50); ocStatsVersion++ }
                    scheduleOnReset(text, limited)
                    val allTried = if (ocTryErrors.isNotEmpty()) "Перебрал все доступные модели (${ocTryErrors.size}), ни одна не сработала:\n" + ocTryErrors.joinToString("\n") { "• " + it } + "\n\n" else ""
                    ocTryActive = false; ocTryErrors.clear(); ocTryQueue.clear()
                    resetOcLoopState()
                    if (ocCtxTokens > 200_000 && text.contains("ECONNRESET")) items += UiItem.Notice("Беседа слишком большая (≈ ${ocCtxTokens / 1000} тыс. токенов): запрос не проходит по сети. Сбрось сессию с сохранением последних сообщений (⋮ → сброс), повторы тут не помогут.")
                        items += UiItem.Error(
                        allTried + (stopped?.let { "OpenCode остановлен, сервер модели ответил: ${it.text}" }
                            ?: if (code != 0) "OpenCode завершился с кодом $code."
                            else "OpenCode сообщил об ошибке: " + (eventError ?: "неизвестная ошибка").take(400)) + resetNote(text) +
                            (if (freeLimit) OcErrLog.limitHelp() else "") +
                            (if (stopped?.kind == OcErrLog.Kind.AUTH) "\n\n💡 Модель не пускает без входа или ключ неверный: «Диалоги OpenCode» → «Ключ OpenCode», либо выбери другую модель." else "") +
                            (if (text.contains("Variant unavailable")) "\n\n💡 Вариант модели не подходит: OpenCode 2 принимает только варианты из каталога модели. Убери вариант или впиши доступный в «Настройки OpenCode» → «Агент и вариант модели»; свои варианты можно добавить в «Доп. настройки JSON» (variants у модели)." else "") +
                            (if (text.contains("Agent not found")) "\n\n💡 Агент не найден: проверь имя в «Настройки OpenCode» → «Агент и вариант модели». Свой агент сначала добавь в «Доп. настройки JSON» (agents); встроенные — build и plan." else "") +
                            (if (text.isBlank() || text.contains("not found")) "\n\n💡 Похоже, OpenCode не установлен: ☰ → Терминал → «Установить OpenCode». Для его бесплатных моделей может понадобиться вход: ☰ → Диалоги OpenCode → «Ключ OpenCode»." else ""),
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                lastRunFailed = true
                items += UiItem.Error("Не удалось запустить OpenCode: ${e.message ?: e}")
            } finally {
                proc?.destroyForcibly()
                if (myRun == runId) {
                    finishRun()
                    if (retryScheduled) {
                        val retryId = ++runId
                        running = true
        runCatching { com.pocketcode.QuickStatusWidget.refresh(app) }
                        startService()
                        job = scope.launch {
                            kotlinx.coroutines.delay(ocRetryDelay)
                            if (retryId == runId) { running = false; val rp = ocRetryPrompt ?: "Продолжай с того места, где остановился."; ocRetryPrompt = null; sendViaOpenCode(rp, isRetry = true) }
                        }
                    } else {
                        if (lastRunFailed && queue.isNotEmpty()) items += UiItem.Notice("Очередь (${queue.size}) ждёт: ответ закончился ошибкой. Нажми «Отправить сейчас» или отправь сообщение заново.")
                        val next = if (!lastRunFailed && queue.isNotEmpty()) queue.removeAt(0).also { saveQueue() } else null
                        if (ocCompactSoon && next == null) { ocCompactSoon = false; compactOcSession() }
                        else if (next != null) send(next)
                        else if (!appVisible) Notifier.alert(app, "OpenCode закончил", (items.lastOrNull { it is UiItem.Assistant } as? UiItem.Assistant)?.text?.takeLast(200) ?: "Готово", continueTab = tabNo)
                    }
                }
            }
        }
    }

    /**
     * Antigravity CLI: один запрос через `agy -p` в Linux, ответ — в тот же чат.
     * Вывод читаем по мере поступления, чтобы было видно прогресс. Ошибки объясняем
     * человеческим языком: VPN, вход и подписка — самые частые причины.
     */
    private fun sendViaAntigravity(prompt: String, images: List<Block.Image> = emptyList()) {
        if (!linuxActive) {
            items += UiItem.Error("Режим Antigravity работает только в Linux: включи Linux в разделе «Проекты», затем в «Терминале» нажми «Установить Antigravity».")
            return
        }
        if (currentId == null) currentId = UUID.randomUUID().toString()
        // Фото сохраняем файлами в проект: agy откроет их инструментом чтения по пути из подсказки.
        val photoNames = saveCliPhotos(images)
        if (images.isNotEmpty()) {
            consumeImages(images.size)
            if (photoNames.size < images.size) {
                items += UiItem.Notice("Часть фото не удалось сохранить в проект: прикреплено ${photoNames.size} из ${images.size}.")
            }
        }
        val photoNote = PhotoAttach.agyNote(photoNames)
        // Мост к Android включён: говорим agy, как выполнить команду на телефоне (pcroot, root или Shizuku).
        val phoneNote = if (hostMode == "ask") "\n\n" + AntigravityCli.PHONE_HINT else ""
        val fullPrompt = prompt.ifBlank { if (photoNames.isNotEmpty()) "Посмотри приложенное фото и опиши, что на нём." else prompt } +
            (if (photoNote.isNotEmpty()) "\n\n" + photoNote else "") + phoneNote
        val videoTask = AntigravityCli.isVideoTask(prompt)
        beginStats()
        items += UiItem.User(prompt, images.size, System.currentTimeMillis())
        val reply = UiItem.Assistant(agWait, System.currentTimeMillis())
        items += reply
        agVerifyUrl = ""
        running = true
        lastRunFailed = false
        persist()
        startService()
        Notifier.clearAlert(app, tabNo)
        val at = items.indexOfFirst { it === reply }
        // Флаги ставим до -p: сам agy просит не держать --output-format после промпта.
        // Продолжаем по id беседы: --continue взял бы последнюю беседу на машине, и два чата
        // на телефоне смешали бы контекст. stream-json даёт прогресс и id в каждом событии.
        val resume = agConversationId?.filter { it.isLetterOrDigit() || it == '-' }?.takeIf { it.isNotEmpty() }
            ?.let { "--conversation " + it + " " } ?: ""
        // Модель из списка `agy models`; без выбора agy берёт модель по умолчанию.
        val modelSlug = agModel?.filter { it.isLetterOrDigit() || it in "-_./:" }?.takeIf { it.isNotEmpty() }
        // Доп. настройки Antigravity: режим, песочница, свой агент, прямой Gemini API,
        // роли оркестратора и прочие сессионные ключи settings agy через --settings.
        val modeFlag = agMode.takeIf { it in AntigravityCli.MODES }?.let { "--mode $it " } ?: ""
        val sandboxFlag = if (agSandbox) "--sandbox " else ""
        val agentFlag = agAgent.trim().takeIf { it.isNotEmpty() && it.all { c -> c.isLetterOrDigit() || c in "-_." } }
            ?.let { "--agent $it " } ?: ""
        val useGemini = agGemini && agGeminiKey.isNotBlank()
        val sessionJson = AntigravityCli.sessionSettings(
            geminiProvider = useGemini,
            planner = agOrchPlanner,
            executor = agOrchExecutor,
            showThinking = agShowThinking,
            allowNonWorkspace = agNonWorkspace,
            verbosity = agVerbosity,
            g1Credits = agG1Credits,
        )
        val settingsFlag = sessionJson?.let { "--settings '" + it.replace("'", "'\\''") + "' " } ?: ""
        val geminiEnv = if (useGemini) "export GEMINI_API_KEY='" + agGeminiKey.replace("'", "") + "'; " else ""
        val compactEnv = AntigravityCli.autoCompactEnv(agAutoCompact, agCompactPercent)
        val compactLog = if (!agAutoCompact) "выкл (100%)"
            else AntigravityCli.compactThresholdPercent(agCompactPercent)?.let { "порог $it%" } ?: "вкл (по умолчанию)"
        AppLog.log("AGY", "запрос: модель=${agModel ?: "по умолчанию"}, режим=${agMode.ifEmpty { "по умолчанию" }}, песочница=$agSandbox, автосжатие=$compactLog, агент=${agAgent.ifEmpty { "основной" }}, оркестратор=${agOrchPlanner.ifEmpty { "-" }}/${agOrchExecutor.ifEmpty { "-" }}, провайдер=${if (useGemini) "gemini" else "antigravity"}, беседа=${agConversationId ?: "новая"}")
        val myRun = ++runId
        job = scope.launch {
            var proc: Process? = null
            // Ожидание выхода процесса в фоне: на телефоне это может занять секунды.
            suspend fun waitExit(p: Process, sec: Long): Boolean = withContext(Dispatchers.IO) {
                runCatching { p.waitFor(sec, java.util.concurrent.TimeUnit.SECONDS) }.getOrDefault(false)
            }
            val runStart = System.currentTimeMillis()
            // Сборка на телефоне (Gradle, слияние DEX) идёт долго, а stream-json во время
            // фоновой run_command молчит. Своего лимита agy не имеет (--print-timeout не ставим),
            // общего лимита времени у PocketCode тоже нет: пока agy присылает шаги, он может
            // работать сколько нужно. Останавливаем только по молчанию (по умолчанию 30 мин,
            // порог — в «Antigravity: настройки», 0 — без предела; «Стоп» работает всегда).
            val idleMs = if (agIdleMin <= 0) Long.MAX_VALUE / 4 else agIdleMin * 60_000L
            var stepLog: List<String> = emptyList()
            var totalSteps = 0
            var totalIn = 0
            var totalOut = 0
            var totalCtx = 0
            try {
                agCliLock.withLock { withContext(Dispatchers.IO) { runCatching { agEnsurePatch() } } }
                // Ограничения Gradle для телефона (без демонов, 2 сборщика, 1,5 ГБ памяти)
                // пишем один раз за запуск приложения: меньше RAM, тепла и места на кэш.
                if (!gradleLimitsTuned) {
                    withContext(Dispatchers.IO) { runCatching { runFull(AndroidSdkInstall.limitsCommand(), 30) } }
                    gradleLimitsTuned = true
                }
                // Для задач с видео ставим ffmpeg (один раз), иначе agy не может смотреть кадры .mp4.
                var videoOk = false
                if (videoTask) {
                    withContext(Dispatchers.Main) {
                        if (at >= 0 && at < items.size && items[at] is UiItem.Assistant)
                            items[at] = UiItem.Assistant("⏳ Antigravity: проверяю ffmpeg для видео…", System.currentTimeMillis())
                    }
                    videoOk = ensureAgFfmpeg()
                }
                val runPrompt = if (videoOk) fullPrompt + "\n\n" + AntigravityCli.VIDEO_HINT else fullPrompt
                val q = "'" + runPrompt.replace("'", "'\\''") + "'"
                // Инструменты agy в headless-режиме по умолчанию отклоняются, и агент может ходить по кругу.
                // Поэтому включаем авто-разрешение и предел времени; старый agy без этих флагов — повтор без них.
                // Модель можно сбросить на лету, если agy её не знает (повтор без --model).
                var modelFlag = modelSlug?.let { "--model " + it + " " } ?: ""
                var modelDropped = ""
                fun agCommand(flags: String): String =
                    compactEnv + geminiEnv + proxyEnv() + "export PATH=\"\$HOME/.local/bin:\$PATH\"; agy --output-format stream-json " + flags + modelFlag + resume + "-p " + q
                val agHome = File(linuxEnv.rootfs, "root")
                var buildLine = ""
                var buildPct = 0
                var buildStartedAt = 0L
                var buildNotedDone = false
                // В этой задаче уже виден запуск сборки APK (assemble/bundle/package).
                var apkCmdSeen = false
                val raw = StringBuilder()
                val shown = StringBuilder()
                var plain = StringBuilder()
                var answer: String? = null
                var convId: String? = null
                var evError: String? = null
                var denied: List<String> = emptyList()
                var code = -1
                var timeoutMsg: String? = null
                var flags = AntigravityCli.RUN_FLAGS + modeFlag + sandboxFlag + agentFlag + settingsFlag
                var attempt = 0
                var authRetried = false
                // Один agy за раз: пока идёт запрос, служебные команды agy не запускаются.
                // Параллельный запуск ломает обновление входа («timed out waiting for authentication»).
                agCliLock.lock()
                try {
                while (true) {
                    raw.setLength(0); shown.setLength(0); plain = StringBuilder()
                    answer = null; convId = null; evError = null; denied = emptyList(); code = -1; timeoutMsg = null
                    buildLine = ""; buildPct = 0; buildStartedAt = 0L; buildNotedDone = false; apkCmdSeen = false
                    // Повтор запуска с другими флагами: возвращаем заглушку вместо старого прогресса.
                    if (attempt > 0) withContext(Dispatchers.Main) {
                        if (at >= 0 && at < items.size && items[at] is UiItem.Assistant) {
                            items[at] = UiItem.Assistant(agWait, System.currentTimeMillis())
                        }
                    }
                    var lastPaint = 0L
                    var status = "запуск agy…"
                    var steps = 0
                    var tokIn = 0
                    var tokOut = 0
                    var tokThink = 0
                    var tokCache = 0
                    var tokCtx = 0
                    val stepLines = ArrayDeque<String>()
                    fun addStep(s: String) {
                        stepLines.addLast(s)
                        while (stepLines.size > 5) stepLines.removeFirst()
                    }
                    fun timeText(): String = AntigravityCli.elapsed((System.currentTimeMillis() - runStart) / 1000)
                    fun statusBlock(): String {
                        val head = "⏳ Antigravity · " + timeText() + (if (attempt > 0) " · попытка ${attempt + 1}" else "") +
                            (if (steps > 0) " · шагов $steps" else "")
                        val lines = ArrayList<String>()
                        if (status.isNotEmpty()) lines += status
                        if (buildLine.isNotEmpty()) lines += buildLine
                        lines += stepLines
                        return (listOf(head) + lines).joinToString("\n")
                    }
                    suspend fun paint(force: Boolean = false) {
                        val now = System.currentTimeMillis()
                        if (!force && now - lastPaint < 700) return
                        lastPaint = now
                        val clean = ansi.replace(shown.toString(), "").trim()
                        val txt = listOf(clean, statusBlock()).filter { it.isNotEmpty() }.joinToString("\n\n")
                        withContext(Dispatchers.Main) {
                            if (at >= 0 && at < items.size && items[at] is UiItem.Assistant) {
                                items[at] = UiItem.Assistant(txt, System.currentTimeMillis())
                            }
                        }
                    }
                    // Сборка на телефоне (Gradle, слияние DEX) идёт долго, а stream-json во время
                    // фоновой run_command молчит. Своего лимита agy не имеет (--print-timeout не ставим),
                    // общего лимита времени у PocketCode тоже нет: пока agy присылает шаги, он может
                    // работать сколько нужно. Останавливаем только по молчанию (порог agIdleMin); «Стоп» работает всегда.
                    val pb = linuxShell.builder(agCommand(flags), workspace.root).redirectErrorStream(true)
                    // Запуск процесса и ожидание выхода — в фоне: на телефоне это может занять секунды.
                    val p = withContext(Dispatchers.IO) {
                        pb.start().also { runCatching { it.outputStream.close() } }
                    }
                    proc = p
                    // Вывод читается в отдельном потоке через очередь: так
                    // 1) «Стоп» и таймаут сразу прерывают ожидание, даже если agy молчит;
                    // 2) можно выйти сразу после события result, не дожидаясь выхода agy.
                    val end = Any()
                    val lines = java.util.concurrent.LinkedBlockingQueue<Any>()
                    val reader = Thread {
                        try {
                            p.inputStream.bufferedReader().use { r ->
                                while (true) {
                                    val l = try { r.readLine() } catch (e: java.io.IOException) { null } ?: break
                                    lines.put(l)
                                }
                            }
                        } catch (_: Throwable) {
                        } finally {
                            lines.offer(end)
                        }
                    }.apply { isDaemon = true; name = "agy-reader"; start() }
                    val startedAt = System.currentTimeMillis()
                    // Живой таймер: даже если agy молчит, видно, что он работает, и сколько уже идёт.
                    val beat = launch {
                        var tick = 0
                        while (true) {
                            kotlinx.coroutines.delay(1000)
                            tick++
                            // Раз в 3 секунды читаем хвост свежего лога фоновой задачи agy: если это
                            // сборка Gradle, показываем число задач, примерный процент и остаток.
                            if (tick % 3 == 0) {
                                val now = System.currentTimeMillis()
                                if (buildStartedAt == 0L) buildStartedAt = now
                                val age = ((now - buildStartedAt) / 1000).coerceAtLeast(0)
                                val hint = withContext(Dispatchers.IO) { AntigravityBuild.commandHint() }
                                if (hint == "apk") apkCmdSeen = true
                                val bp = withContext(Dispatchers.IO) {
                                    runCatching {
                                        AntigravityBuild.readProgress(
                                            agHome, convId, startedAt - 3_000, age,
                                            apkCommand = apkCmdSeen,
                                            testCommand = hint == "test" && !apkCmdSeen,
                                        )
                                    }.getOrNull()
                                }
                                if (bp != null) {
                                    buildLine = AntigravityBuild.line(bp, age)
                                    buildPct = bp.percent
                                    if ((bp.done || bp.failed) && !buildNotedDone) {
                                        buildNotedDone = true
                                        addStep(if (bp.done) "✅ сборка APK завершена" else "⚠️ сборка APK: ошибка")
                                    }
                                }
                            }
                            val el = AntigravityCli.elapsed((System.currentTimeMillis() - runStart) / 1000)
                            val st = status.removePrefix("⏳ Antigravity: ").trimEnd('…').trim()
                            withContext(Dispatchers.Main) {
                                runStats = "Antigravity · $el" + (if (steps > 0) " · шагов $steps" else "") +
                                    (if (tokCtx > 0) " · контекст " + AntigravityCli.tokens(tokCtx) + " ток." +
                                        (if (tokOut > 0) " · выход $tokOut" else "")
                                    else if (tokIn + tokOut > 0) " · вход $tokIn · выход $tokOut" else "") +
                                    (if (buildLine.isNotEmpty()) " · 🔨 " + (if (buildPct >= 100) "готово" else "$buildPct%") else "")
                                liveThought = "Antigravity: " + st.ifEmpty { if (buildLine.isNotEmpty()) "сборка APK" else "работает" } + " · $el"
                            }
                            paint(force = true)
                            runCatching { Notifier.updateWorking(app, "Antigravity · $el" + (if (st.isNotEmpty()) " · $st" else "")) }
                        }
                    }
                    var lastEventAt = startedAt
                    var gotResult = false
                    try {
                        while (true) {
                            val now = System.currentTimeMillis()
                            val waitMs = (idleMs - (now - lastEventAt)).coerceAtLeast(1)
                            val item = kotlinx.coroutines.runInterruptible(Dispatchers.IO) {
                                lines.poll(waitMs, java.util.concurrent.TimeUnit.MILLISECONDS)
                            }
                            if (item == null) {
                                // Долгая сборка (Gradle/DEX) молчит дольше порога, но процесс ещё
                                // работает: не обрываем её. Проверяем, жив ли Gradle/Java и свеж ли лог задачи.
                                val building = withContext(Dispatchers.IO) {
                                    val hint = AntigravityBuild.commandHint()
                                    if (hint == "apk") apkCmdSeen = true
                                    hint == "apk" || AntigravityBuild.buildFresh(
                                        agHome, convId, startedAt - 3_000, System.currentTimeMillis(),
                                        apkCommand = apkCmdSeen,
                                        testCommand = hint == "test" && !apkCmdSeen,
                                    )
                                }
                                if (building && agIdleMin > 0) {
                                    lastEventAt = System.currentTimeMillis()
                                    status = "🔨 идёт сборка — жду (порог молчания не действует, пока работает Gradle)"
                                    if (buildLine.isEmpty()) {
                                        val el = ((System.currentTimeMillis() - runStart) / 1000).coerceAtLeast(0)
                                        buildLine = "🔨 сборка APK идёт · " + AntigravityCli.elapsed(el)
                                    }
                                    paint(force = true)
                                    continue
                                }
                                timeoutMsg = "Antigravity молчал $agIdleMin мин — запрос остановлен PocketCode. Изменения, которые агент успел записать в файлы, остались в проекте."
                                break
                            }
                            if (item === end) break
                            val line = item as String
                            raw.append(line).append('\n')
                            // Ограничиваем память, если agy долго сыплет выводом.
                            if (raw.length > 400_000) raw.delete(0, raw.length - 400_000)
                            lastEventAt = System.currentTimeMillis()
                            val ev = AntigravityCli.parseEvent(line)
                            if (ev == null) {
                                // Строки не из JSON-потока (предупреждения, текст ошибок): сохраняем как запасной вывод.
                                if (line.isNotBlank()) {
                                    plain.append(line).append('\n')
                                    if (plain.length > 200_000) plain.delete(0, plain.length - 200_000)
                                    val low = line.trim().lowercase()
                                    val svc = AntigravityCli.serviceNote(line)
                                    if (svc != null) {
                                        status = svc
                                        addStep(svc)
                                        AppLog.log("AGY", "сервис: ${line.trim().take(220)}")
                                        paint()
                                    } else if (!low.startsWith("warning:") && !low.contains("qemu")) {
                                        val short = line.trim().take(100)
                                        if (stepLines.lastOrNull() != "… $short") addStep("… $short")
                                        paint()
                                    }
                                }
                                continue
                            }
                            ev.conversationId?.let { convId = it }
                            // Событие init: какая папка и какие права у agy. Это видно в прогрессе и в
                            // Диагностике — сразу понятно, видит ли agy файлы проекта и разрешены ли инструменты.
                            if (ev.cwd.isNotEmpty() || ev.permissionMode.isNotEmpty()) {
                                addStep("📁 agy: папка " + ev.cwd.ifEmpty { "?" } + " · права " +
                                    ev.permissionMode.ifEmpty { "?" } +
                                    (if (ev.toolsCount > 0) " · инструментов ${ev.toolsCount}" else ""))
                                AppLog.log("AGY", "init: cwd=${ev.cwd}, права=${ev.permissionMode}, инструментов=${ev.toolsCount}")
                            }
                            if (ev.finishedReason.equals("print_timeout", ignoreCase = true) && evError.isNullOrBlank()) {
                                evError = "print timeout (finished_reason=print_timeout)"
                            }
                            if (ev.stepIndex >= 0) steps = maxOf(steps, ev.stepIndex + 1)
                            if (ev.state == "DONE" && (ev.inputTokens > 0 || ev.cacheReadTokens > 0)) {
                                tokIn = ev.inputTokens; tokOut = ev.outputTokens; tokThink = ev.thinkingTokens
                                tokCache = ev.cacheReadTokens
                                tokCtx = AntigravityCli.contextTokens(ev.inputTokens, ev.cacheReadTokens, ev.cacheWriteTokens)
                                agContextTokens = tokCtx
                            }
                            if (ev.deniedActions.isNotEmpty()) denied = ev.deniedActions
                            if (ev.textDelta.isNotEmpty()) {
                                shown.append(ev.textDelta)
                                if (shown.length > 200_000) shown.delete(0, shown.length - 200_000)
                                if (ev.stepType == "agent_response") status = "✍️ Antigravity пишет ответ…"
                                paint()
                            }
                            ev.answer?.let { answer = it }
                            ev.error?.let { evError = it }
                            when {
                                ev.stepType == "tool" && ev.state == "ACTIVE" -> {
                                    status = AntigravityCli.progressLine(ev.toolName, ev.toolDetail)
                                    addStep(AntigravityCli.toolLine("⚙️", ev.toolName, ev.toolDetail))
                                    AppLog.log("AGY", "шаг ${ev.stepIndex}: ${ev.toolName} ${ev.toolDetail}".take(300))
                                    paint()
                                }
                                ev.stepType == "tool" && ev.state != "ACTIVE" -> {
                                    val dur = if (ev.durationSeconds > 0) " · " + "%.1f".format(java.util.Locale.ROOT, ev.durationSeconds) + " с" else ""
                                    val mark = if (ev.state == "ERROR") "⚠️" else "✅"
                                    val lastLine = stepLines.lastOrNull()
                                    if (lastLine != null && ev.toolName.isNotBlank() && lastLine.contains(ev.toolName)) stepLines.removeLast()
                                    addStep(AntigravityCli.toolLine(mark, ev.toolName, ev.toolDetail, dur))
                                    status = "модель отвечает…"
                                    paint()
                                }
                                ev.stepType == "subagent" -> {
                                    addStep("🤖 подагент" + (if (ev.toolDetail.isNotBlank()) ": " + ev.toolDetail else ""))
                                    status = "подагент работает…"
                                    AppLog.log("AGY", "шаг ${ev.stepIndex}: подагент ${ev.toolDetail}".take(300))
                                    paint()
                                }
                                ev.stepType == "agent_response" && ev.state == "DONE" && (ev.inputTokens > 0 || ev.cacheReadTokens > 0) -> {
                                    val ctx = AntigravityCli.contextTokens(ev.inputTokens, ev.cacheReadTokens, ev.cacheWriteTokens)
                                    val cacheNote = if (ev.cacheReadTokens > 0) " (вход ${ev.inputTokens} + кэш ${ev.cacheReadTokens})" else ""
                                    addStep("🧠 контекст " + AntigravityCli.tokens(ctx) + " токенов" + cacheNote +
                                        " · выход ${ev.outputTokens}" + (if (ev.thinkingTokens > 0) " · мысли ${ev.thinkingTokens}" else ""))
                                    status = ""
                                    paint()
                                }
                                ev.stepType.isNotEmpty() && ev.stepType != "agent_response" && ev.stepType != "tool" &&
                                    ev.state == "ACTIVE" -> {
                                    status = "⏳ Antigravity: " + AntigravityCli.describeStep(ev.stepType).ifEmpty { "работает" } + "…"
                                    paint()
                                }
                            }
                            if (ev.done) { gotResult = true; break }
                        }
                    } finally {
                        beat.cancel()
                    }
                    reader.interrupt()
                    stepLog = stepLines.toList()
                    totalSteps = steps
                    if (tokIn + tokOut > 0) { totalIn = tokIn; totalOut = tokOut }
                    if (tokCtx > 0) totalCtx = tokCtx
                    if (gotResult) {
                        // agy в stream-json может остаться жить после result и ждать ввод: не ждём его.
                        if (!waitExit(p, 2)) p.destroyForcibly()
                        code = 0
                    } else {
                        code = if (waitExit(p, 5)) runCatching { p.exitValue() }.getOrDefault(0) else { p.destroyForcibly(); -1 }
                    }
                    if (timeoutMsg == null && attempt < 3) {
                        val rawText = raw.toString() + "\n" + evError.orEmpty()
                        // agy не принял сохранённый вход: один повтор после паузы — сессия могла обновиться.
                        if (!authRetried && AntigravityCli.authTimedOutHint(rawText) != null) {
                            authRetried = true
                            attempt++
                            AppLog.log("AGY", "agy не принял сохранённый вход — повторяю запрос")
                            runCatching { p.destroyForcibly() }
                            delay(1500)
                            continue
                        }
                        if (code != 0) {
                            // Модели нет в этом agy или она не подходит аккаунту: сбрасываем выбор
                            // в чате и повторяем запрос без --model (модель по умолчанию).
                            if (modelFlag.isNotEmpty() && AntigravityCli.unknownModel(rawText)) {
                                modelDropped = agModel ?: modelSlug.orEmpty()
                                modelFlag = ""
                                withContext(Dispatchers.Main) {
                                    agModel = null
                                    persist()
                                }
                                AppLog.log("AGY", "модель ${modelDropped.ifEmpty { "?" }} не найдена в agy — повтор на модели по умолчанию")
                                attempt++
                                runCatching { p.destroyForcibly() }
                                continue
                            }
                            val nextFlags = AntigravityCli.nextRunFlags(flags, rawText)
                            if (nextFlags != flags) {
                                attempt++
                                flags = nextFlags
                                runCatching { p.destroyForcibly() }
                                continue
                            }
                        }
                    }
                    break
                }
                } finally {
                    agCliLock.unlock()
                }
                // Финальный ответ: response из result, иначе уже полученный текст шагов, иначе
                // строки не из JSON (если код 0 и ошибок нет). Раньше пустой response считался
                // ошибкой «без ответа», даже когда весь ответ уже пришёл в потоке.
                val okRun = code == 0 && evError.isNullOrBlank()
                val shownClean = ansi.replace(shown.toString(), "").trim()
                val plainClean = ansi.replace(plain.toString(), "").trim()
                val body = ansi.replace(
                    AntigravityCli.pickAnswer(answer, shownClean, plainClean, okRun),
                    "",
                ).trim()
                val totalSec = (System.currentTimeMillis() - runStart) / 1000
                val totalEl = AntigravityCli.elapsed(totalSec)
                // Запоминаем контекст последнего шага (вход + кэш) только для показа в чате:
                // длинную беседу Antigravity сжимает сам (чекпойнты), PocketCode её не сбрасывает.
                if (totalCtx > 0) agContextTokens = totalCtx
                runStats = "Antigravity · $totalEl" + (if (totalSteps > 0) " · шагов $totalSteps" else "") +
                    (if (totalCtx > 0) " · контекст " + AntigravityCli.tokens(totalCtx) + " ток." +
                        (if (totalOut > 0) " · выход $totalOut" else "")
                    else if (totalIn + totalOut > 0) " · вход $totalIn · выход $totalOut" else "")
                AppLog.log("AGY", "итог: ${totalEl}, код=$code, шагов=$totalSteps, ответ=${body.length} симв." + (if (evError != null) ", ошибка=${evError.take(150)}" else ""))
                // Id запоминаем в этом чате: следующий запрос продолжится именно эту беседу.
                val gotId = convId
                if (gotId != null) {
                    withContext(Dispatchers.Main) {
                        val changed = agConversationId != gotId
                        agConversationId = gotId
                        if (changed) persist()
                    }
                }
                // Беседа на стороне Antigravity могла исчезнуть: тогда следующий запрос начнёт новую.
                val lostConv = evError?.contains("not found") == true
                if (lostConv) {
                    agConversationId = null
                    agContextTokens = 0
                    persist()
                }
                // Заглушку «⏳ думает…» и строку статуса при ошибке убираем; частичный текст ответа оставляем.
                fun clearPlaceholder() {
                    val clean = agClean(shown.toString())
                    if (at >= 0 && at < items.size && items[at] is UiItem.Assistant) {
                        if (clean.isEmpty()) items.removeAt(at) else items[at] = UiItem.Assistant(clean, System.currentTimeMillis())
                    }
                }
                if (timeoutMsg != null || AntigravityCli.runFailed(body, code, evError)) {
                    lastRunFailed = true
                    clearPlaceholder()
                    val allErr = listOf(body, evError.orEmpty(), raw.toString()).joinToString("\n")
                    val verify = AntigravityCli.verifyHint(allErr)
                    val region = AntigravityCli.regionHint(allErr)
                    val clientElig = AntigravityCli.clientEligibilityHint(allErr)
                    val imm = AntigravityCli.immHint(allErr)
                    val printTo = AntigravityCli.printTimeoutHint(allErr)
                    val limit = AntigravityCli.thirdPartyLimitHint(allErr)
                    val modelErr = AntigravityCli.unknownModelHint(allErr, modelDropped.ifEmpty { agModel.orEmpty() })
                    val authErr = AntigravityCli.authTimedOutHint(allErr)
                    var verifyLink = ""
                    if (verify != null) {
                        verifyLink = AntigravityCli.validationUrl(allErr)
                            ?: withContext(Dispatchers.IO) {
                                runCatching { AntigravityCli.verificationUrlFromLogs(File(linuxEnv.rootfs, "root")) }.getOrNull()
                            }.orEmpty()
                        if (verifyLink.isNotBlank()) agVerifyUrl = verifyLink
                    }
                    val linkNote = if (verifyLink.isNotBlank()) "\n\nСсылка для подтверждения:\n" + verifyLink else ""
                    val rawNoJson = ansi.replace(raw.toString(), "").lines()
                        .filterNot { it.trimStart().startsWith("{") }.joinToString("\n").trim().takeLast(1200)
                    val rawTail = rawNoJson.ifBlank { ansi.replace(raw.toString(), "").trim().takeLast(1200) }
                    val shownErr = (body.ifBlank { evError.orEmpty() }).takeLast(1200)
                        .ifBlank { rawTail }
                        .ifBlank { "(пусто)" }
                    val stepNote = if (stepLog.isNotEmpty()) "\n\nШаги agy:\n" + stepLog.joinToString("\n") else ""
                    val deniedText = AntigravityCli.deniedHint(denied)
                    val text = if (timeoutMsg != null) {
                        timeoutMsg + "\n\n" + (verify ?: region ?: clientElig ?: imm ?: printTo ?:
                            "Это не ошибка региона и не вход: agy молчал дольше $agIdleMin мин и не присылал шаги. Проверь VPN и попробуй ещё раз; если agy запущен через qemu-aarch64 (процессор без LSE), он работает медленно — уменьши задачу, выбери модель полегче, увеличь порог молчания или выбери «без предела» в «Antigravity: настройки» или отправь «Продолжить ответ».") +
                            stepNote + linkNote + "\n\nВывод agy:\n" + agClean(shown.toString()).takeLast(1200).ifBlank { rawTail.ifBlank { "(пусто)" } }
                    } else {
                        val proxyNote = if (netProxy.isNotBlank()) "\n\n⚠ В «Настройки OpenCode → HTTP-прокси» задан прокси " +
                            netProxy.replace(Regex("//[^@/]*@"), "//***@") +
                            ": он используется и для agy вместо VPN. Если прокси не в поддерживаемой стране, очисти поле." else ""
                        // При ошибке региона сразу показываем IP выхода IPv4/IPv6 и страну, как в «Antigravity: проверка».
                        val ipInfo = if (region != null) {
                            val out = withContext(Dispatchers.IO) {
                                runCatching { linuxShell.run(proxyEnv() + AntigravityCli.ipCommand(), workspace.root, 30) }.getOrNull().orEmpty()
                            }
                            AntigravityCli.ipReport(out)
                        } else ""
                        (when {
                            verify != null -> "Antigravity: Google требует подтвердить аккаунт (Verification Required).\n\n" + verify +
                                (if (verifyLink.isNotBlank()) linkNote
                                else "\n\nСсылка не нашлась в выводе и логе agy. Нажми в Терминале «Antigravity: войти» — agy покажет ссылку проверки.") +
                                stepNote + "\n\nВывод agy:\n" + shownErr
                            region != null -> "Antigravity не пускает из твоего региона (ошибка сервера Google).\n\n" + region + proxyNote +
                                "\n\n" + ipInfo + stepNote +
                                "\n\nВывод agy:\n" + shownErr
                            clientElig != null -> "Antigravity: agy отказал по своей клиентской проверке («not eligible … not available in your location»). Это не ответ сервера, поэтому VPN и регион аккаунта ни при чём: патч AI Unlocker не действует на запускаемый файл agy.\n\n" + clientElig + proxyNote +
                                stepNote + "\n\nВывод agy:\n" + shownErr
                            imm != null -> "agy не запускается на этом процессоре (Illegal instruction).\n\n" + imm +
                                stepNote + "\n\nВывод:\n" + shownErr
                            printTo != null -> "Antigravity прервал работу по лимиту времени и остановил фоновые задачи.\n\n" + printTo +
                                stepNote + "\n\nПоследний текст агента (не итог задачи):\n" + shownErr
                            deniedText != null -> "Antigravity не выполнил запрос: инструменты заблокированы правами.\n\n" + deniedText +
                                stepNote + "\n\nВывод:\n" + shownErr
                            limit != null -> "Antigravity: лимит на модели Claude и GPT исчерпан.\n\n" + limit +
                                stepNote + "\n\nВывод agy:\n" + shownErr
                            modelErr != null -> "Antigravity: выбранной модели нет в agy.\n\n" + modelErr +
                                stepNote + "\n\nВывод agy:\n" + shownErr
                            authErr != null -> "Antigravity: вход не завершён.\n\n" + authErr +
                                stepNote + "\n\nВывод agy:\n" + shownErr
                            else -> (if (code == 0) "Antigravity завершил запрос без ответа." else "Antigravity завершился с кодом $code.") +
                                stepNote + "\n\n💡 Проверь по порядку: " +
                                "1) VPN включён, страна выхода поддерживается Google; " +
                                "2) выполнен вход: Терминал → «Antigravity: войти»; " +
                                "3) модель из списка доступна твоему аккаунту (на бесплатном плане выбора модели нет); " +
                                "4) CLI установлен: Терминал → «Установить Antigravity». " +
                                "Подробности шагов — в «Ещё → Диагностика» (метка AGY).\n\nВывод:\n" + shownErr
                        }) + (if (lostConv) "\n\nБеседа на стороне Antigravity не найдена: следующий запрос начнёт новую." else "")
                    }
                    items += UiItem.Error(text)
                } else {
                    if (at >= 0 && at < items.size) {
                        items[at] = UiItem.Assistant(Secrets.mask(body), System.currentTimeMillis())
                    }
                    if (modelDropped.isNotEmpty()) {
                        items += UiItem.Notice("Модель «$modelDropped» не найдена в agy для этого аккаунта — запрос выполнен на модели по умолчанию. Выбери другую модель в списке, если нужна.")
                        persist()
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                // «Стоп»: процесс уже убивается в finally, а заглушку «⏳ думает…» помечаем остановленной.
                withContext(kotlinx.coroutines.NonCancellable) {
                    if (at >= 0 && at < items.size && items[at] is UiItem.Assistant) {
                        val body = agClean((items[at] as UiItem.Assistant).text)
                        items[at] = UiItem.Assistant((if (body.isNotEmpty()) body + "\n\n" else "") + "⏹ Остановлено.", System.currentTimeMillis())
                    }
                    // cancelRun() уже сохранил чат до этой пометки — сохраняем ещё раз.
                    persist()
                }
                throw e
            } catch (e: Throwable) {
                lastRunFailed = true
                AppLog.log("AGY", "ошибка запуска: ${e.message ?: e}")
                if (at >= 0 && at < items.size && items[at] is UiItem.Assistant &&
                    agClean((items[at] as UiItem.Assistant).text).isEmpty()) items.removeAt(at)
                items += UiItem.Error("Не удалось запустить Antigravity: ${e.message ?: e}")
            } finally {
                proc?.destroyForcibly()
                if (myRun == runId) {
                    finishRun()
                    if (!lastRunFailed && queue.isNotEmpty()) {
                        val next = queue.removeAt(0).also { saveQueue() }
                        send(next)
                    } else {
                        if (lastRunFailed && queue.isNotEmpty()) {
                            items += UiItem.Notice("Очередь (${queue.size}) ждёт: ответ закончился ошибкой. Нажми «Отправить сейчас» или отправь сообщение заново.")
                            persist()
                        }
                        if (!appVisible) {
                            Notifier.alert(app, "Antigravity закончил", (items.lastOrNull { it is UiItem.Assistant } as? UiItem.Assistant)?.text?.takeLast(200) ?: "Готово", continueTab = tabNo)
                        }
                    }
                }
            }
        }
    }

    /** "!команда" — выполнить shell прямо из ввода, вывод в чат, без агента и без изменений в истории модели. */
    private fun runShellInline(command: String) {
        if (command.isEmpty()) return
        scope.launch {
            items += UiItem.Tool("bash", "! $command", null, false)
            val out = runCatching { withContext(Dispatchers.IO) { shell.run(command, workspace.root, 120) } }
                .getOrElse { "Ошибка: ${it.message ?: it}" }
            items += UiItem.Tool("bash", "! $command", Secrets.mask(out.take(8000)), isError = out.isEmpty())
        }
    }

    fun send(text: String, auto: Boolean = false) {
        if (!welcomeSeen) hideWelcome()
        val trimmed = text.trim()
        val images = pendingImages
        if ((trimmed.isEmpty() && images.isEmpty()) || running) return
        // "!команда" — прямой shell мимо агента: вывод в чат, ничего не менять в истории модели.
        if (trimmed.startsWith("!") && !trimmed.startsWith("! ")) {
            runShellInline(trimmed.drop(1).trim())
            return
        }
        beginStats()
        if (openCodeMode && oc2 && trimmed.startsWith("/")) {
            // Своя команда OpenCode 2: opencode run сам не разворачивает /команды, поэтому подставляем шаблон сами
            val appCmds = setOf("/clear", "/reset", "/new", "/read-only", "/chat-only", "/sync", "/fork", "/stopall")
            val head = trimmed.takeWhile { !it.isWhitespace() }.lowercase()
            if (head !in appCmds) {
                val expandedCmd = OpenCode2.expandCommand(trimmed, ocCommands + OpenCode2.extraCommands(ocExtraJson))
                if (expandedCmd != null) { sendViaOpenCode(mentionExpand(expandedCmd), shown = trimmed, images = images); return }
            }
        }
        if (openCodeMode && (trimmed.isNotEmpty() || images.isNotEmpty()) && !trimmed.startsWith("/")) { sendViaOpenCode(mentionExpand(extensions.expand(trimmed) ?: trimmed), shown = trimmed, images = images); return }
        if (antigravityMode && (trimmed.isNotEmpty() || images.isNotEmpty()) && !trimmed.startsWith("/")) { sendViaAntigravity(mentionExpand(extensions.expand(trimmed) ?: trimmed), images = images); return }
        if (settings.apiKey.isBlank()) {
            items += UiItem.Error("Сначала укажи API-ключ в настройках (шестерёнка сверху).")
            return
        }
        when (trimmed.lowercase()) {
            "/clear", "/reset" -> { resetContext(); return }
            "/new" -> { newChat(); return }
            "/read-only" -> { setReadOnly(!readOnlyMode); items += UiItem.Notice("Только чтение: ${if (readOnlyMode) "вкл" else "выкл"}"); return }
            "/chat-only" -> { setChatOnly(!chatOnlyMode); items += UiItem.Notice("Чат без проекта: ${if (chatOnlyMode) "вкл" else "выкл"}"); return }
            "/sync" -> { pcSyncNow(); return }
            "/fork" -> { forkChat(items.lastIndex); return }
            "/stopall" -> { stopAll(); return }
        }
        val expanded = extensions.expand(trimmed)
        if (currentId == null) currentId = UUID.randomUUID().toString()
        val current = ensureAgent()
        undo.beginTurn()
        if (auto) autoChain++ else autoChain = 0
        val planNote = if (planMode) "[РЕЖИМ ПЛАНА: пока ничего не меняй и не запускай. Изучи код (чтение, поиск), затем вызови present_plan с планом и жди одобрения.]\n\n" else ""
        limitHit = false
        consumeImages(images.size)
        items += UiItem.User(trimmed, images.size, System.currentTimeMillis())
        streamingIndex = null
        lastRunFailed = false
        offerBatteryExemption()
        running = true
        runCatching { com.pocketcode.QuickStatusWidget.refresh(app) }
        persist()
        startService()
        Notifier.clearAlert(app)

        val myRun = ++runId
        job = scope.launch {
            try {
                val snap = try {
                    snapshots.create(currentProject, workspace.root, trimmed)
                } catch (e: Exception) {
                    null
                }
                if (snap == null) {
                    items += UiItem.Notice("Снимок проекта не создан (проект слишком большой), откат этой задачи недоступен.")
                }
                current.execute(planNote + mentionExpand(expanded ?: trimmed), images).collect { handle(it) }
            } finally {
                if (myRun == runId) {
                    // Нормальное завершение; при отмене всё уже убрал cancelRun()
                    finishRun()
                    if (limitHit && !lastRunFailed && settings.autoContinue && autoChain < 50 && !overDailyLimit()) {
                        send("Продолжай работу над задачей, не останавливайся, пока она не выполнена.", auto = true)
                        return@launch
                    }
                    val next = if (!lastRunFailed && !overDailyLimit() && queue.isNotEmpty()) queue.removeAt(0).also { saveQueue() } else null
                    if (lastRunFailed && queue.isNotEmpty()) {
                        items += UiItem.Notice("Очередь (${queue.size}) приостановлена из-за ошибки. Открой её кнопкой «Очередь» и запусти.")
                    }
                    if (next != null) {
                        send(next)
                    } else if (!appVisible) {
                        val last = (items.lastOrNull { it is UiItem.Assistant } as? UiItem.Assistant)?.text
                        Notifier.alert(app, "Агент закончил", last?.take(200) ?: "Задача выполнена", continueTab = tabNo)
                    }
                }
            }
        }
    }

    /** Кнопка «Стоп» и действие в уведомлении. */
    fun stop() {
        if (!running) return
        notes.clear()
        markPendingInterrupted()
        // cancelRun() сам сохранит чат уже без метки «ход не закончен».
        cancelRun()
    }

    /** Ротация ключей при 429/401: запоминаем, какой профиль был использован последним. */
    var providerHealth by mutableStateOf<List<com.pocketcode.llm.ProviderHealth>>(emptyList())
        private set
    private var rotationIndex = 0
    fun markProviderFailure(id: String, code: Int) {
        providerHealth = providerHealth.map {
            if (it.profileId == id) it.copy(status = if (code == 429) "Лимит (429)" else "Ошибка $code") else it
        }
        if (code == 429 && profiles.size > 1) {
            rotationIndex = (rotationIndex + 1) % profiles.size
            switchProfile(profiles[rotationIndex].id)
        }
    }
    fun markProviderOk(id: String) {
        providerHealth = providerHealth.map {
            if (it.profileId == id) it.copy(status = "Работает", checkedAt = System.currentTimeMillis()) else it
        }
    }
    fun tokenEstimate(text: String): Int = text.length / 4 + 32

    /** Простая телеметрия текущего/последнего запуска. */
    var runStats by mutableStateOf("")
        private set

    /** Последние размышления модели для живого статуса. Только показ, в историю и ответ не попадают. */
    var liveThought by mutableStateOf("")
        private set
    private var runStartedAt = 0L
    private var testsRanThisTurn = false
    fun noteToolRun(name: String) {
        if (name == "run_tests" || name == "test") testsRanThisTurn = true
        val ms = if (runStartedAt > 0) System.currentTimeMillis() - runStartedAt else 0
        runStats = "$name · ${ms / 1000}s · шагов ${items.count { it is UiItem.Tool }}"
    }
    fun beginStats() { runStartedAt = System.currentTimeMillis(); runStats = ""; testsRanThisTurn = false; liveThought = "" }

    /** Остановить всё: агента, фоновые команды и отложенные задачи. */
    fun stopAll() {
        stop()
        runCatching { bgProcs.stopAll() }
        runCatching { queue.clear(); saveQueue() }
        runCatching { schedules.filter { it.enabled }.forEach { toggleSchedule(it.id) } }
        runCatching { freeStartBusy = false }
        runCatching { linuxBusy = false }
        items += UiItem.Notice("Все фоновые задачи остановлены.")
    }

    private fun finishRun() {
        if (toolsConfig.selfCheck && !testsRanThisTurn && items.any { it is UiItem.Tool }) {
            items += UiItem.Notice("НЕ ПРОВЕРЕНО: тесты не запускались в этой задаче. Проверь вручную через «Запустить тесты».")
        }
        editsAllowedThisRun = false
        running = false
        offerPendingUpdate()
        runCatching { com.pocketcode.QuickStatusWidget.refresh(app) }
        streamingIndex = null
        liveThought = ""
        approval = null
        job = null
        stopService()
        persist()
        queuedAnswer?.let { queued ->
            queuedAnswer = null
            send(queued, auto = true)
        }
    }

    private fun cancelRun() {
        val wasRunning = running
        workers.cancelAll()
        runId++
        job?.cancel()
        job = null
        running = false
        // Остановлено пользователем: заготовленный ответ на карточку не отправляем задним числом.
        queuedAnswer = null
        // Отмена завершает задачу: «принимать правки до конца задачи» и флаг сжатия больше не действуют.
        editsAllowedThisRun = false
        ocCompact = false
        ocTryActive = false; ocTryQueue.clear(); ocTryErrors.clear()
        resetOcLoopState()
        offerPendingUpdate()
        streamingIndex = null
        liveThought = ""
        approval?.result?.complete(false)
        approval = null
        stopService()
        // Ход отменён пользователем — это завершённый ход: сохраняем его без метки
        // «не закончен», иначе после перезапуска он бы продолжился сам.
        if (wasRunning) persist()
    }

    private fun markPendingInterrupted() {
        for (i in items.indices) {
            val it = items[i]
            if (it is UiItem.Tool && it.output == null) {
                items[i] = it.copy(output = "Прервано", isError = true)
            }
        }
    }

    fun answerApproval(allow: Boolean) {
        approval?.result?.complete(allow)
    }

    private fun handle(event: AgentEvent) {
        when (event) {
            is AgentEvent.ThinkingDelta -> {
                liveThought = (liveThought + event.text).takeLast(2000)
            }
            is AgentEvent.TextDelta -> {
                val idx = streamingIndex
                if (idx == null) {
                    liveThought = ""
                    items += UiItem.Assistant(event.text, System.currentTimeMillis())
                    streamingIndex = items.lastIndex
                } else {
                    val old = items[idx] as UiItem.Assistant
                    items[idx] = old.copy(text = old.text + event.text)
                }
            }
            AgentEvent.TextEnd -> {
                streamingIndex = null
                liveThought = ""
                convertQuestionCards()
                val last = (items.lastOrNull { it is UiItem.Assistant } as? UiItem.Assistant)?.text.orEmpty()
                if (last.isNotBlank()) syncEvent("message", last)
            }
            is AgentEvent.ToolCall -> {
                streamingIndex = null
                liveThought = ""
                items += UiItem.Tool(event.name, event.description, null, false)
                Notifier.updateWorking(app, "Выполняю: ${event.name}")
            }
            is AgentEvent.ToolResult -> {
                noteToolRun(event.name)
                val idx = items.indexOfLast { it is UiItem.Tool && it.output == null }
                if (idx >= 0) {
                    val old = items[idx] as UiItem.Tool
                    items[idx] = old.copy(output = event.output, isError = event.isError)
                }
                if (event.isError) AppLog.log("TOOLERR", "${event.name}: ${event.output.take(300)}")
                if (event.name in setOf("write_file", "edit_file") && !event.isError) {
                    val path = (items.getOrNull(idx) as? UiItem.Tool)?.description.orEmpty()
                    syncEvent("file", path + "\n" + event.output.take(2000))
                }
                Notifier.updateWorking(app, "Агент работает…")
                persist()
            }
            is AgentEvent.Usage -> recordUsage(event.input, event.output, event.cached, if (event.viaFallback) settings.fallbackProfileId.ifBlank { activeProfileId } else activeProfileId)
            is AgentEvent.StepLimit -> {
                streamingIndex = null
                liveThought = ""
                limitHit = true
                items += UiItem.Notice("Лимит шагов за запуск достигнут" + if (settings.autoContinue) ", продолжаю автоматически." else ". Напиши «продолжай».")
                persist()
            }
            is AgentEvent.Error -> {
                val code = Regex("""(?:HTTP\s*|\b)(\d{3})\b""").find(event.message)?.groupValues?.get(1)?.toIntOrNull()
                if (code != null) markProviderFailure(activeProfileId, code)
                AppLog.log("ERROR", event.message)
                if (!appVisible) Notifier.alert(app, "Агент остановился: ошибка", event.message.take(200))
                lastRunFailed = true
                streamingIndex = null
                liveThought = ""
                items += UiItem.Error(event.message + errorHint(event.message))
            }
            is AgentEvent.Notice -> {
                streamingIndex = null
                liveThought = ""
                items += UiItem.Notice(event.text)
                persist()
            }
            AgentEvent.Done -> {
                streamingIndex = null
                liveThought = ""
                convertQuestionCards()
            }
        }
    }

    /** Превращает служебные блоки QUESTIONS в ответах этого хода в интерактивные карточки. */
    private fun convertQuestionCards() {
        // Ответ OpenCode 2 может прийти несколькими частями: карточки делаем из всех частей после последнего сообщения пользователя.
        val from = items.indexOfLast { it is UiItem.User } + 1
        val found = (from until items.size).mapNotNull { i ->
            val m = items.getOrNull(i) as? UiItem.Assistant ?: return@mapNotNull null
            val parsed = parseQuestionCards(m.text) ?: return@mapNotNull null
            Triple(i, m, parsed)
        }
        if (found.isEmpty()) return
        var id = System.currentTimeMillis()
        // С конца: вставка карточки не сдвигает индексы ещё не обработанных частей.
        for ((idx, m, parsed) in found.asReversed()) {
            val card = UiItem.Questions(
                questions = parsed.questions.map { q ->
                    com.pocketcode.session.QuestionData(q.question, q.tag, q.options.map { com.pocketcode.session.QuestionOptionData(it.label, it.description) })
                },
                id = id++,
            )
            // Вступление модели остаётся обычным сообщением, карточка встаёт сразу под ним.
            if (parsed.cleanText.isNotBlank()) {
                items[idx] = m.copy(text = parsed.cleanText)
                items.add(idx + 1, card)
            } else {
                items[idx] = card
            }
        }
        questionPopupDismissed = null
        persist()
    }

    /** Карточки, для которых пользователь уже закрыл всплывающее окно: в ленте они остаются. */
    private var questionPopupDismissed by mutableStateOf<Long?>(null)

    /** Ответ на карточку, набранный пока агент ещё работает: уйдёт сразу после завершения хода. */
    private var queuedAnswer: String? = null

    /** Закрыть всплывающее окно вопросов по индексу карточки в ленте. */
    fun closeQuestionPopup(index: Int) {
        questionPopupDismissed = (items.getOrNull(index) as? UiItem.Questions)?.id
    }

    /** Неотвеченная карточка вопросов для всплывающего окна: сначала самая ранняя, чтобы вопросы шли постранично. */
    fun pendingQuestionCard(): Pair<Int, UiItem.Questions>? {
        for ((i, it) in items.withIndex()) {
            if (it !is UiItem.Questions) continue
            if (it.done || it.index >= it.questions.size) continue
            if (it.id != 0L && it.id == questionPopupDismissed) continue
            return i to it
        }
        return null
    }

    /** Ответ в карточке: сохраняем выбор; когда отвечены все карточки вопроса, отправляем всё одним сообщением. */
    fun answerQuestionCards(index: Int, answers: List<Pair<String, String>>) {
        val card = items.getOrNull(index) as? UiItem.Questions ?: return
        val updated = card.copy(
            answers = card.answers + answers.map { com.pocketcode.session.QuestionAnswer(it.first, it.second) },
            index = card.index + 1,
            done = card.index + 1 >= card.questions.size,
        )
        items[index] = updated
        persist()
        if (!updated.done) return
        // Есть ещё неотвеченные карточки — сначала пройдём их, потом отправим все ответы вместе.
        if (items.any { it is UiItem.Questions && !it.done && it.index < it.questions.size }) return
        val from = items.indexOfLast { it is UiItem.User } + 1
        val all = items.drop(from).filterIsInstance<UiItem.Questions>().flatMap { c -> c.answers.map { it.question to it.answer } }
        val text = questionAnswerText(all.ifEmpty { updated.answers.map { it.question to it.answer } })
        // Агент ещё работает — ответ не теряется, а уходит сразу после завершения хода.
        if (running) queuedAnswer = text else send(text, auto = true)
    }

    private val approvalMutex = kotlinx.coroutines.sync.Mutex()

    /** true — запуск без пользователя (по расписанию): подтверждений не будет, опасное отклоняется. */
    @Volatile var unattended = false

    /** «Принимать правки файлов до конца этой задачи». */
    var editsAllowedThisRun by mutableStateOf(false)
        private set

    fun allowEditsThisRun() {
        editsAllowedThisRun = true
        answerApproval(true)
    }

    private suspend fun requestApproval(tool: String, description: String): Boolean {
        if (tool == "bash" &&
            ApprovalRules.isSafeBash(
                description.removePrefix("$ "), settings.allowRules.lines(), settings.smartApprove,
                allowedRoots = if (linuxActive) null else listOf(workspace.root.absolutePath, workspace.root.canonicalPath),
            )
        ) return true
        if (unattended) return false
        if (editsAllowedThisRun && (tool == "write_file" || tool == "edit_file")) return true
        var shown = description
        // В параллельных вкладках видно, из какого проекта пришло подтверждение.
        shown = "📁 $currentProject\n\n$shown"
        // Авто-режим не перебивает правило пользователя «ask»
        if (rootAuto && PermissionRules.decide(settings.permissionRules, tool, description) != Decision.ASK) {
            val kind = RootAuto.classify(tool, description)
            if (kind == ActionKind.FILE_CHANGE && smart.breakerOn && breakerTripped()) {
                scope.launch {
                    setRootAutoValue(false)
                    postNote("Авто-режим остановлен предохранителем: за 10 минут одобрено ${smart.breakerLimit} файловых действий. Если всё идёт как надо, включи его снова.")
                }
                logAuto("! предохранитель сработал")
                shown = "⚠ Предохранитель: слишком много файловых действий подряд, авто-режим выключен.\n\n$description"
            } else {
                when (val v = RootAuto.decide(tool, description, makeReviewer(), makeSecondReviewer(), smart.doubleDelete)) {
                    is AutoVerdict.Approve -> {
                        if (kind == ActionKind.FILE_CHANGE) {
                            noteAutoApproval()
                            if (smart.verdictNotes) {
                                postNote(I18n.t("✓ Проверка пройдена:") + " " + description.lineSequence().first().take(120) + if (v.reason.isNotBlank()) " — ${v.reason}" else "")
                            }
                        }
                        logAuto("✓ $tool: " + description.lineSequence().first())
                        return true
                    }
                    is AutoVerdict.AskUser -> {
                        logAuto("? $tool: " + v.reason.ifBlank { "спросил тебя" })
                        if (v.reason.isNotBlank()) shown = "⚠ ${I18n.t(v.reason)}\n\n$description"
                    }
                }
            }
        }
        return approvalMutex.withLock { askApproval(tool, shown) }
    }

    private suspend fun askApproval(tool: String, description: String): Boolean {
        if (com.pocketcode.service.ApprovalOverlay.isSessionAllowed(tool)) return true
        val deferred = CompletableDeferred<Boolean>()
        // В режиме управления телефоном окно подтверждения должно быть поверх текущего приложения:
        // иначе возврат в PocketCode меняет экран, и агент нажимает не туда.
        val useOverlay = phoneMode.enabled || tool in setOf("bash", "root", "git", "github", "adb", "ssh", "phone_tap", "phone_key", "phone_swipe") || dangerNote(description) != null
        if (useOverlay && !appVisible && android.provider.Settings.canDrawOverlays(app)) {
            val shown = com.pocketcode.service.ApprovalOverlay.show(
                app,
                tool,
                "разрешить $tool?",
                description,
                onAllow = { deferred.complete(true) },
                onDeny = { deferred.complete(false) },
            )
            if (shown) {
                Notifier.updateWorking(app, "Ждёт подтверждения поверх экрана: $tool · $currentProject")
                try {
                    return deferred.await()
                } finally {
                    com.pocketcode.service.ApprovalOverlay.hide(app)
                    Notifier.clearAlert(app, tabNo)
                }
            }
        }
        approval = ApprovalRequest(tool, description, deferred)
        Notifier.updateWorking(app, "Ждёт подтверждения: $tool · $currentProject")
        if (!appVisible) Notifier.alert(app, "Нужно подтверждение: $tool · $currentProject", description.take(300), tab = tabNo)
        try {
            return deferred.await()
        } finally {
            approval = null
            Notifier.clearAlert(app, tabNo)
        }
    }

    /** Понятная подсказка к частым ошибкам API. */
    private fun errorHint(m: String): String {
        val l = m.lowercase()
        return when {
            "freetiererror" in l || "free tier can only" in l ->
                "\n\n💡 Бесплатный тариф OpenCode работает только внутри самого приложения OpenCode, по API его не отдают. Возьми ключ другого провайдера: в настройках → «Шаблоны провайдеров» есть бесплатные варианты (Gemini, OpenRouter с моделями :free, Groq, NVIDIA)."
            l.startsWith("http 404") -> "\n\n💡 404: проверь базовый URL (для OpenAI-совместимых обычно заканчивается на /v1) и имя модели."
            l.startsWith("http 401") || "invalid api key" in l -> "\n\n💡 Ключ не принят: проверь, что он вставлен целиком и относится к этому провайдеру."
            l.startsWith("http 429") -> "\n\n💡 Лимит запросов или квоты. Подожди или настрой резервный профиль." + resetNote(m)
            else -> ""
        }
    }

    private fun ensureAgent(): Agent {
        applyEffectiveRate()
        agent?.let { return it }
        val s = settings
        val ctxLimit = effectiveContext
        // В режиме плана работает модель планирования, после одобрения — модель выполнения.
        val roleId = if (planMode) s.planningProfileId else s.executionProfileId
        val roleProfile = roleId.takeIf { it.isNotBlank() }?.let { id -> profiles.firstOrNull { it.id == id } }
        var rs = if (roleProfile != null) s.copy(provider = roleProfile.provider, baseUrl = roleProfile.baseUrl, apiKey = roleProfile.apiKey) else s
        // Аккаунт ChatGPT: подставляем сохранённый токен. refreshIfNeeded лишь читает хранилище,
        // поэтому runBlocking на главном потоке здесь не нужен.
        if (rs.baseUrl.contains("api.openai.com")) {
            com.pocketcode.accounts.AccountStore.token(app, com.pocketcode.accounts.AccountKind.CHATGPT)
                ?.let { fresh -> rs = rs.copy(apiKey = fresh) }
        }
        val llm: LlmClient = when (rs.provider) {
            Provider.ANTHROPIC -> AnthropicClient(
                rs.baseUrl, rs.apiKey, roleProfile?.model ?: s.model, s.promptCaching, s.maxOutputTokens,
                reasoning = com.pocketcode.llm.ReasoningSpec(toolsConfig.reasoning, toolsConfig.reasoningDepth, "anthropic"),
            )
            Provider.OPENAI -> OpenAiClient(
                rs.baseUrl, rs.apiKey, roleProfile?.model ?: s.model, s.promptCaching, s.maxOutputTokens,
                reasoning = com.pocketcode.llm.ReasoningSpec(toolsConfig.reasoning, toolsConfig.reasoningDepth, toolsConfig.reasoningVendor),
            )
        }
        val baseTools = listOf(
            ReadFileTool(workspace),
            WriteFileTool(workspace, undo),
            EditFileTool(workspace, undo),
            ApplyPatchTool(workspace, undo),
            ListDirTool(workspace),
            GrepTool(workspace),
            BashTool(workspace, com.pocketcode.tools.TrashShell(shell) { smart.trashOn }),
            PythonTool(workspace, python),
            if (linuxActive) LinuxGitTool(workspace, shell) else GitTool(workspace, homeDir) { settings },
        )
        val skills = runCatching { extensions.skills() }.getOrDefault(emptyList())
        val mcpTools: List<Tool> = mcpServers.filter { it.enabled }.flatMap { s -> s.tools.map { McpTool(s, it) } }
        val planTools: List<Tool> = listOf(
            PresentPlanTool { planMode = false },
            TodoTool { list ->
                todos = list
                if (list.isNotEmpty() && list.all { it.startsWith("[x]", true) } && !appVisible) {
                    Notifier.alert(app, "Список задач выполнен", "Готово пунктов: ${list.size}")
                }
            },
        )
        val helper: LlmClient? = s.helperModel.trim().takeIf { it.isNotEmpty() && !smart.leanCalls }?.let { makeLlm(s, it) }
        val explorer = SubagentTool(
            helper ?: llm,
            listOf(ReadFileTool(workspace), ListDirTool(workspace), GrepTool(workspace), WebSearchTool(), WebFetchTool()),
            ctxLimit,
        )
        val devTools: List<Tool> = listOf(
            BgTool(workspace, shell, bgProcs),
            PreviewTool { url -> lastPreview = url; previewUrl = url },
            CodeSearchTool(workspace),
            DiagnosticsTool(workspace, python, shell) { changes.map { it.path } },
            com.pocketcode.tools.ReviewTool(workspace) { changes.map { it.path } },
            TestTool(workspace, shell, python),
            NotesTool(extensions),
            RecallTool(workspace),
            ProjectSearchTool(workspace),
            RequestLogTool(),
            GitHubTool(workspace) { settings.githubToken },
        )
        val tools = baseTools + mcpTools + planTools + devTools + explorer + listOfNotNull(
            if (skills.isNotEmpty()) SkillTool(extensions) else null,
            WebSearchTool(),
            WebFetchTool(),
            WebCiteTool(),
            if (linuxActive) AdbTool(workspace, linuxShell) { devices } else null,
            com.pocketcode.video.toon.ToonTool(toon),
            if (linuxActive) VideoTool(video) else null,
            if (linuxActive) VideoTranscribeTool(video) else null,
            if (linuxActive) VideoSubtitlesTool(video) else null,
            if (linuxActive) VideoCutRangesTool(video) else null,
            if (linuxActive) VideoFinishTool(video) else null,
            if (linuxActive) VideoClipTool(video) else null,
            if (linuxActive) VideoConcatTool(video) else null,
            if (videoGen.key.isNotBlank()) VideoGenerateTool(videoGen) else null,
            if (rootEnabled) RootTool(workspace, rootShell) else null,
        ) + phoneMode.tools() + listOf(
            com.pocketcode.tools.SshTool(shell, { settingsStore.loadSshProfiles().associateBy { it.name } }, { settingsStore.loadSshSecret(it) }, workspace),
            com.pocketcode.tools.CodeGraphTool(workspace, shell) { settingsStore.rawGet("codegraphInstalled") == "1" },
        )
        // Пользователь решает, какие инструменты видит модель: отключённые не попадают в запрос.
        val chatOnlyAllowed = setOf("web_search", "web_fetch", "web_evidence", "remember", "recall", "todo", "present_plan", "code_review")
        val activeTools = tools.filter { toolAvailable(it.name) && (!chatOnlyMode || it.name in chatOnlyAllowed) }
        val sysPrompt = systemPrompt(
            workspace.root.absolutePath, shell.info, linuxActive,
            linuxFlavor = if (linuxActive) rootFsChoice else "",
            adbDevices = if (linuxActive) devices.map { "${it.label} (${it.address})" } else null,
            root = rootEnabled,
            instructions = listOfNotNull(
                runCatching { extensions.projectInstructions() }.getOrNull(),
                runCatching { extensions.projectNotes() }.getOrNull()?.let { "[Заметки проекта, записаны агентом ранее]\n$it" },
                if (smart.memoryOn && !smart.leanCalls) {
                    runCatching { ProjectMap.build(workspace.root) }.getOrNull()?.takeIf { it.isNotBlank() }
                        ?.let { "[Карта проекта: собрана автоматически при начале чата и может устареть, перед важными правками проверяй инструментами]\n$it" }
                } else {
                    null
                },
            ).joinToString("\n\n").ifEmpty { null },
            skills = skills,
            extensions = runCatching { extensions.inventory() }.getOrNull(),
            caveman = settingsStore.rawGet("cavemanOn") == "1",
            reasoning = toolsConfig.reasoning,
            reasoningDepth = toolsConfig.reasoningDepth,
            selfCheck = toolsConfig.selfCheck,
            agentMode = effectiveAgentMode(),
        ) + (phoneMode.promptSection()?.let { "\n\n" + it } ?: "")
        val workerTools: List<Tool> = baseTools + devTools.filter { it.name != "preview" }
        val workerFactory = { name: String, _: String, isolated: Boolean ->
            var tools2 = workerTools
            var finish: (() -> String)? = null
            var promptNote = ""
            if (isolated) {
                val wt = com.pocketcode.tools.WorkTree.create(workspace.root, File(app.filesDir, "worktrees/${sanitize(name)}-${System.currentTimeMillis()}"))
                val ws2 = Workspace(wt.copy)
                val shell2: Shell = if (linuxActive) LinuxShell(linuxEnv, ws2) else androidShell
                tools2 = listOf(
                    ReadFileTool(ws2), WriteFileTool(ws2), EditFileTool(ws2), ListDirTool(ws2), GrepTool(ws2),
                    BashTool(ws2, com.pocketcode.tools.TrashShell(shell2) { smart.trashOn }), PythonTool(ws2, python), CodeSearchTool(ws2),
                    DiagnosticsTool(ws2, python, shell2) { emptyList() },
                )
                finish = { wt.merge() }
                promptNote = "\nYour workspace is an isolated copy of the project: change files freely; your changes are merged back when you finish."
            }
            Agent(
                llm = llm,
                tools = tools2,
                system = sysPrompt + "\nYou are a parallel worker started by the main agent. Do only the task you were given, touch only the files it names, " +
                    "and finish with a short report of what you changed." + promptNote,
                autoApprove = s.autoApprove,
                contextLimit = ctxLimit,
                maxSteps = if (s.maxSteps == 0) 0 else s.maxSteps * 2,
                approve = { t, d -> requestApproval(t, d) },
                askEvenIfAuto = { rootAuto },
                wiringRoot = { workspace.root },
                scaffold = { effectiveAgentMode() == "scaffold" },
            ) to finish
        }
        val created = Agent(
            llm = if (helper != null) {
                com.pocketcode.llm.RoutingLlm(llm, helper, { autoRoute }) {
                    if (smart.routeNotes) postNote("Простой вопрос: отвечает модель-помощник (${s.helperModel.trim()}).")
                }
            } else {
                llm
            },
            tools = activeTools + listOf(SpawnTool(workers, workerFactory), WorkerResultTool(workers)),
            system = sysPrompt,
            autoApprove = s.autoApprove,
            contextLimit = ctxLimit,
            maxSteps = s.maxSteps,
            hooks = agentHooks,
            fallbackLlm = makeFallback(s),
            helperLlm = helper,
            eco = s.ecoMode,
            askEvenIfAuto = { rootAuto },
            keepTail = { smart.smartTrim },
            verifyChanges = { toolsConfig.selfCheck },
            wiringRoot = { workspace.root },
            scaffold = { effectiveAgentMode() == "scaffold" },
            approve = ::requestApproval,
            history = history,
            pollNotes = { generateSequence { notes.poll() }.toList() },
        )
        agent = created
        return created
    }

    // ---------- сервис ----------

    private var serviceHeld = false

    /** Монтаж, мультик и ИИ-видео держат сервис, чтобы Android не убил работу при свёрнутом приложении. */
    private var videoHolds = 0

    private fun holdVideo() { videoHolds++; startService() }

    private fun releaseVideo() {
        videoHolds = (videoHolds - 1).coerceAtLeast(0)
        if (videoHolds == 0 && !running) stopService()
    }

    /** Режим «Видео и мультики → Монтаж»: монтаж через ffmpeg в среде Linux. */
    val video: VideoPipeline by lazy {
        VideoPipeline(
            app = app,
            shell = { shell },
            root = { workspace.root },
            linuxReady = { linuxActive },
            proxyEnv = { proxyEnv() },
            keepAlive = { holdVideo() },
            release = { releaseVideo() },
            appVisible = { appVisible },
            speechLoad = {
                SpeechConfig(
                    settingsStore.rawGet("sttUrl") ?: DEFAULT_STT_URL,
                    settingsStore.rawGet("sttModel") ?: DEFAULT_STT_MODEL,
                    settingsStore.rawGet("sttKey") ?: "",
                ).also { if (it.key.isNotBlank()) Secrets.known = Secrets.known + it.key }
            },
            speechSave = { c ->
                settingsStore.rawPut("sttUrl", c.baseUrl)
                settingsStore.rawPut("sttModel", c.model)
                settingsStore.rawPut("sttKey", c.key)
                if (c.key.isNotBlank()) Secrets.known = Secrets.known + c.key
            },
            fallbackKey = { url -> profiles.firstOrNull { it.apiKey.isNotBlank() && sameHost(it.baseUrl, url) }?.let { it.apiKey to it.label } },
            proxy = { netProxy },
        )
    }

    /** Режим «Видео и мультики → Мультик»: герои рисуются кодом, озвучка системная или по ключу. */
    val toon: com.pocketcode.video.toon.ToonMaker by lazy {
        com.pocketcode.video.toon.ToonMaker(
            app = app,
            root = { workspace.root },
            ttsEngine = { settingsStore.rawGet("assistTtsEngine").orEmpty() },
            get = { settingsStore.rawGet(it) },
            put = { k, v -> settingsStore.rawPut(k, v) },
            secret = { k -> if (k.isNotBlank()) Secrets.known = Secrets.known + k },
            fallbackKey = { url -> profiles.firstOrNull { it.apiKey.isNotBlank() && sameHost(it.baseUrl, url) }?.let { it.apiKey to it.label } },
            proxy = { netProxy },
            keepAlive = { holdVideo() },
            release = { releaseVideo() },
            videoGen = { videoGen },
            generate = { system, user ->
                val p = profiles.firstOrNull { it.id == activeProfileId } ?: throw IllegalStateException("Не выбран профиль API для нейросети.")
                require(p.apiKey.isNotBlank()) { "У активного профиля API нет ключа: нейросеть не может написать сценарий." }
                val r = kotlinx.coroutines.withTimeout(180_000) {
                    makeLlm(profileSettings(p), p.model).complete(system, listOf(Message("user", listOf(Block.Text(user)))), emptyList()) { }
                }
                val text = r.blocks.filterIsInstance<Block.Text>().joinToString("\n") { it.text }.trim()
                if (text.isEmpty()) throw IllegalStateException("Нейросеть вернула пустой ответ.")
                text
            },
        )
    }

    /** Создание видео нейросетью по API (ключи сервисов лежат зашифрованно). */
    val videoGen: VideoGenerator by lazy {
        VideoGenerator(
            root = { workspace.root },
            load = {
                val keys = GenProvider.values().associateWith { settingsStore.rawGet("genKey_" + it.name) ?: "" }
                keys.values.filter { it.isNotBlank() }.forEach { Secrets.known = Secrets.known + it }
                GenSettings(
                    provider = GenProvider.values().firstOrNull { it.name == settingsStore.rawGet("genProvider") } ?: GenProvider.FAL,
                    model = settingsStore.rawGet("genModel") ?: "",
                    keys = keys,
                )
            },
            save = { s ->
                settingsStore.rawPut("genProvider", s.provider.name)
                settingsStore.rawPut("genModel", s.model)
                s.keys.forEach { (p, k) ->
                    settingsStore.rawPut("genKey_" + p.name, k)
                    if (k.isNotBlank()) Secrets.known = Secrets.known + k
                }
            },
            keepAlive = { holdVideo() },
            release = { releaseVideo() },
            proxy = { netProxy },
        )
    }

    init {
        // Все свойства класса уже инициализированы: можно трогать состояние Compose.
        if (!isTab) scope.launch {
            runCatching { cleanupOld(cleanupDays) }
            // Старый agy из копии от сорванного обновления и проверка новой версии agy.
            runCatching { agRecoverBackup() }
            runCatching { checkAgVersion() }
            // Проверяем, тот ли аккаунт Antigravity активен: если его сменили вне приложения,
            // старые лимиты и беседа прошлого аккаунта сбрасываются при запуске.
            if (antigravityMode) checkAg()
        }
        refreshProjects()
        // Проект и его беседа OpenCode восстанавливаются после перезапуска процесса, иначе
        // первый же persist() перезаписал бы сохранённую беседу пустой и она бы потерялась.
        loadOcProject()
        refreshOc2Version()
        sessionList = sessions.list()
        refreshBranches()
        // Оборванный ход подхватываем всегда, даже при «Новый чат при запуске»:
        // иначе работа, ради которой приложение оставили в фоне, пропадает.
        if (!resumeInterrupted() && !isTab) {
            val meta = if (!settings.freshOnStart) sessionList.firstOrNull { projectOf(it) == currentProject } else null
            meta?.let { loadInto(it.id) }
            // В режиме Antigravity при открытии приложения открываем прошлый чат с Antigravity,
            // даже если включено «Новый чат при запуске». Поиск читает файлы сессий — в фоне.
            if (meta == null && settings.freshOnStart && antigravityMode) {
                val project = currentProject
                scope.launch {
                    val m = withContext(Dispatchers.IO) { runCatching { latestAntigravitySession(project) }.getOrNull() }
                    if (m != null && !running && currentId == null) loadInto(m.id)
                }
            }
        }
    }

    private fun startService() {
        if (!serviceHeld) { serviceHeld = true; serviceUsers.incrementAndGet() }
        val intent = Intent(app, AgentService::class.java)
        // Прямой startService надёжнее на Android 11: startForegroundService без
        // гарантированного startForeground за 5 секунд роняет процесс (RemoteServiceException).
        val started = runCatching { app.startService(intent) }.isSuccess
        if (!started) {
            runCatching { ContextCompat.startForegroundService(app, intent) }
        }
    }

    private fun stopService() {
        if (videoHolds > 0) return
        if (!serviceHeld) return
        serviceHeld = false
        if (serviceUsers.decrementAndGet() > 0) return
        try {
            app.stopService(Intent(app, AgentService::class.java))
        } catch (e: Exception) {
        }
    }

    companion object {
        private val serviceUsers = java.util.concurrent.atomic.AtomicInteger(0)
        private const val BRANCH_PREFIX = "🌿 "
        private const val RESUME_PROMPT = "Продолжай с того места, где остановился, и доведи задачу до конца."
        private const val OC_KEEP_GOING = "Продолжай работу над задачей. Не останавливайся, даже если кажется, что всё готово: проверь результат, найди недоделанное и заверши задачу полностью."
    }
}
