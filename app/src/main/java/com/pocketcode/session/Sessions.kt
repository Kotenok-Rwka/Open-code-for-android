package com.pocketcode.session

import com.pocketcode.llm.Message
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/** Элементы ленты чата на экране. */
@Serializable
sealed class UiItem {
    @Serializable
    data class User(val text: String, val images: Int = 0, val ts: Long = 0L) : UiItem()

    @Serializable
    data class Assistant(val text: String, val ts: Long = 0L) : UiItem()

    @Serializable
    data class Tool(
        val name: String,
        val description: String,
        val output: String?,
        val isError: Boolean,
    ) : UiItem()

    @Serializable
    data class Error(val text: String) : UiItem()

    /** Карточка уточняющих вопросов с вариантами ответов. */
    @Serializable
    data class Questions(
        val questions: List<QuestionData>,
        val answers: List<QuestionAnswer> = emptyList(),
        val index: Int = 0,
        val done: Boolean = false,
        /** Метка создания карточки: по ней всплывающее окно отличает отклонённую карточку от новой. */
        val id: Long = 0L,
    ) : UiItem()

    /** Служебная строка: сжатие контекста и т.п. */
    @Serializable
    data class Notice(val text: String) : UiItem()
}

@Serializable
data class SessionMeta(
    val id: String,
    val title: String,
    val updatedAt: Long,
    val project: String = "",
    val pinned: Boolean = false,
    /** true — ход агента в этом чате оборвался (процесс убила система): при старте его надо продолжить. */
    val unfinished: Boolean = false,
)

@Serializable
data class SessionData(
    val id: String,
    val title: String,
    val updatedAt: Long,
    val items: List<UiItem>,
    val history: List<Message>,
    val project: String = "",
    /** true — агент работал, когда процесс оборвался. По этой метке запуск продолжается после старта. */
    val unfinished: Boolean = false,
    /** Id беседы Antigravity CLI для этого чата: продолжение идёт через `agy --conversation <id>`. */
    val agConversationId: String? = null,
    /** Модель Antigravity для этого чата (slug из `agy models`); null — модель по умолчанию. */
    val agModel: String? = null,
)

/**
 * Ход, который оборвала система: самый свежий чат с меткой «не закончен».
 * Чаты старше суток не подхватываем — это уже не задача в работе.
 */
fun interruptedSession(list: List<SessionMeta>, now: Long): SessionMeta? =
    list.filter { it.unfinished && now - it.updatedAt <= RESUME_MAX_AGE_MS }.maxByOrNull { it.updatedAt }

private const val RESUME_MAX_AGE_MS = 24 * 3_600_000L

/** Хранит сессии в файлах: index.json (список) и <id>.json (содержимое). */
class SessionStore(private val dir: File) {
    companion object {
        // У каждой вкладки свой SessionStore над ОДНИМ каталогом: блокировка должна быть общей,
        // иначе два чата одновременно перезаписывают index.json и теряют сессии друг друга.
        private val locks = java.util.concurrent.ConcurrentHashMap<String, Mutex>()
        private fun lockFor(dir: File): Mutex =
            locks.computeIfAbsent(runCatching { dir.canonicalFile.path }.getOrElse { dir.absoluteFile.path }) { Mutex() }
    }

    private val mutex by lazy { lockFor(dir) }
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "kind"
    }

    private val indexFile get() = File(dir, "index.json")

    fun list(): List<SessionMeta> = try {
        json.decodeFromString<List<SessionMeta>>(indexFile.readText())
            .sortedWith(compareByDescending<SessionMeta> { it.pinned }.thenByDescending { it.updatedAt })
    } catch (e: Exception) {
        emptyList()
    }

    fun load(id: String): SessionData? = try {
        json.decodeFromString<SessionData>(File(dir, "$id.json").readText())
    } catch (e: Exception) {
        null
    }

    suspend fun save(data: SessionData) = mutex.withLock {
        withContext(Dispatchers.IO) {
            dir.mkdirs()
            writeAtomic(File(dir, "${data.id}.json"), json.encodeToString(data))
            val old = list()
            val pinned = old.firstOrNull { it.id == data.id }?.pinned ?: false
            val index = old.filter { it.id != data.id } + SessionMeta(data.id, data.title, data.updatedAt, data.project, pinned, data.unfinished)
            writeAtomic(indexFile, json.encodeToString(index))
        }
    }

    suspend fun setPinned(id: String, pinned: Boolean) = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (dir.exists()) {
                writeAtomic(indexFile, json.encodeToString(list().map { if (it.id == id) it.copy(pinned = pinned) else it }))
            }
        }
    }

    /** Id чатов, в содержимом которых встречается запрос (без учёта регистра). */
    suspend fun search(query: String): Set<String> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext emptySet()
        list().filter { meta ->
            meta.title.contains(q, ignoreCase = true) ||
                runCatching { File(dir, "${meta.id}.json").readText().contains(q, ignoreCase = true) }.getOrDefault(false)
        }.map { it.id }.toSet()
    }

    suspend fun delete(id: String) = mutex.withLock {
        withContext(Dispatchers.IO) {
            File(dir, "$id.json").delete()
            if (dir.exists()) {
                writeAtomic(indexFile, json.encodeToString(list().filter { it.id != id }))
            }
        }
    }

    private fun writeAtomic(target: File, text: String) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(target)) {
            target.delete()
            tmp.renameTo(target)
        }
    }
}
