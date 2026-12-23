package com.pocketcode.llm

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.IOException
import java.util.TreeMap

/** Любой OpenAI-совместимый API (OpenAI, OpenRouter, DeepSeek, локальный сервер и т.п.). */
class OpenAiClient(
    private val baseUrl: String,
    private val apiKey: String,
    private val model: String,
    /** Для OpenRouter помечает системное сообщение точкой кэша (OpenAI, DeepSeek и др. кэшируют префикс сами). */
    private val caching: Boolean = false,
    /** Максимум токенов в ответе; 0 — не передавать, пусть решает провайдер. */
    private val maxTokens: Int = 0,
    private val reasoning: ReasoningSpec? = null,
) : LlmClient {

    private class CallAcc {
        var id: String = ""
        var name: String = ""
        val args = StringBuilder()
        /** Неизвестные поля вызова и объекта function (подпись мысли Gemini и т.п.), см. [ToolCallExtras]. */
        var extra: JsonObject? = null
        var functionExtra: JsonObject? = null
    }

    /** DeepSeek с tools требует вернуть reasoning_content в истории, иначе отвечает 400. */
    private val deepseek: Boolean
        get() = baseUrl.contains("deepseek", true) || model.contains("deepseek", true)

    override suspend fun complete(
        system: String,
        messages: List<Message>,
        tools: List<ToolSpec>,
        onReasoningDelta: (String) -> Unit,
        onTextDelta: (String) -> Unit,
    ): LlmResponse {
        val body = buildJsonObject {
            put("model", model)
            put("stream", true)
            if (maxTokens > 0) put("max_tokens", maxTokens)
            if (baseUrl.contains("api.openai.com")) putJsonObject("stream_options") { put("include_usage", true) }
            putJsonArray("messages") {
                addJsonObject {
                    put("role", "system")
                    if (caching && baseUrl.contains("openrouter", ignoreCase = true)) {
                        putJsonArray("content") {
                            addJsonObject {
                                put("type", "text")
                                put("text", system)
                                putJsonObject("cache_control") { put("type", "ephemeral") }
                            }
                        }
                    } else {
                        put("content", system)
                    }
                }
                for (m in messages) {
                    if (m.role == "assistant") {
                        val text = m.blocks.filterIsInstance<Block.Text>().joinToString("\n") { it.text }
                        val calls = m.blocks.filterIsInstance<Block.ToolUse>()
                        val thought = m.blocks.filterIsInstance<Block.Thinking>().joinToString("") { it.thinking }
                        if (text.isBlank() && calls.isEmpty()) continue
                        addJsonObject {
                            put("role", "assistant")
                            if (text.isBlank()) put("content", JsonNull) else put("content", text)
                            if (deepseek && thought.isNotEmpty()) put("reasoning_content", thought)
                            if (calls.isNotEmpty()) {
                                putJsonArray("tool_calls") {
                                    val extras = ToolCallExtras.forSending(calls, model)
                                    for ((i, c) in calls.withIndex()) {
                                        addJsonObject {
                                            extras[i]?.forEach { (k, v) -> put(k, v) }
                                            put("id", c.id)
                                            put("type", "function")
                                            putJsonObject("function") {
                                                c.functionExtra?.forEach { (k, v) -> put(k, v) }
                                                put("name", c.name)
                                                put("arguments", c.input.toString())
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        // tool-сообщения должны идти сразу после assistant с tool_calls
                        for (r in m.blocks.filterIsInstance<Block.ToolResult>()) {
                            addJsonObject {
                                put("role", "tool")
                                put("tool_call_id", r.toolUseId)
                                put("content", r.content)
                            }
                        }
                        val text = m.blocks.filterIsInstance<Block.Text>().joinToString("\n") { it.text }
                        val imgs = m.blocks.filterIsInstance<Block.Image>()
                        if (imgs.isNotEmpty()) {
                            addJsonObject {
                                put("role", "user")
                                putJsonArray("content") {
                                    if (text.isNotBlank()) addJsonObject { put("type", "text"); put("text", text) }
                                    for (im in imgs) addJsonObject {
                                        put("type", "image_url")
                                        putJsonObject("image_url") { put("url", "data:${im.mediaType};base64,${im.data}") }
                                    }
                                }
                            }
                        } else if (text.isNotBlank()) {
                            addJsonObject {
                                put("role", "user")
                                put("content", text)
                            }
                        }
                    }
                }
            }
            if (reasoning != null) {
                reasoning.fields(model, baseUrl).forEach { (k, v) ->
                    when (v) {
                        is String -> put(k, v)
                        is Int -> put(k, v)
                        is Map<*, *> -> putJsonObject(k) { for ((kk, vv) in v) if (vv is Int) put(kk.toString(), vv) }
                    }
                }
            }
            if (tools.isNotEmpty()) {
                putJsonArray("tools") {
                    for (t in tools) {
                        addJsonObject {
                            put("type", "function")
                            putJsonObject("function") {
                                put("name", t.name)
                                put("description", t.description)
                                put("parameters", t.schema)
                            }
                        }
                    }
                }
            }
        }

        val text = StringBuilder()
        val thought = StringBuilder()
        val calls = TreeMap<Int, CallAcc>()
        var finishReason: String? = null
        var inTok = 0
        var outTok = 0
        var cacheTok = 0
        var served = ""

        Http.postSse(
            baseUrl.trimEnd('/') + "/chat/completions",
            mapOf("Authorization" to "Bearer $apiKey"),
            body.toString(),
        ) { data ->
            val ev = Json.parseToJsonElement(data).jsonObject
            (ev["error"] as? JsonObject)?.let { err ->
                throw IOException((err["message"] as? JsonPrimitive)?.contentOrNull ?: data.take(400))
            }
            (ev["model"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }?.let { served = it }
            (ev["usage"] as? JsonObject)?.let { u ->
                inTok = (u["prompt_tokens"] as? JsonPrimitive)?.intOrNull ?: inTok
                outTok = (u["completion_tokens"] as? JsonPrimitive)?.intOrNull ?: outTok
                cacheTok = ((u["prompt_tokens_details"] as? JsonObject)?.get("cached_tokens") as? JsonPrimitive)?.intOrNull ?: cacheTok
            }
            val choice = (ev["choices"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return@postSse
            (choice["finish_reason"] as? JsonPrimitive)?.contentOrNull?.let { finishReason = it }
            val delta = choice["delta"] as? JsonObject ?: return@postSse

            (delta["content"] as? JsonPrimitive)?.contentOrNull?.let { piece ->
                if (piece.isNotEmpty()) {
                    text.append(piece)
                    onTextDelta(piece)
                }
            }
            // DeepSeek шлёт reasoning_content, шлюзы вроде OpenRouter/FlyRouter — reasoning.
            listOf("reasoning_content", "reasoning")
                .mapNotNull { (delta[it] as? JsonPrimitive)?.contentOrNull }
                .firstOrNull { it.isNotEmpty() }
                ?.let { piece ->
                    thought.append(piece)
                    onReasoningDelta(piece)
                }
            (delta["tool_calls"] as? JsonArray)?.forEach { el ->
                val tc = el as? JsonObject ?: return@forEach
                val index = (tc["index"] as? JsonPrimitive)?.intOrNull ?: 0
                val acc = calls.getOrPut(index) { CallAcc() }
                (tc["id"] as? JsonPrimitive)?.contentOrNull?.let { if (it.isNotEmpty()) acc.id = it }
                val fn = tc["function"] as? JsonObject
                acc.extra = ToolCallExtras.merge(acc.extra, ToolCallExtras.callExtra(tc))
                acc.functionExtra = ToolCallExtras.merge(acc.functionExtra, ToolCallExtras.functionExtra(fn))
                (fn?.get("name") as? JsonPrimitive)?.contentOrNull?.let { if (it.isNotEmpty()) acc.name = it }
                (fn?.get("arguments") as? JsonPrimitive)?.contentOrNull?.let { acc.args.append(it) }
            }
        }

        val blocks = mutableListOf<Block>()
        if (thought.isNotBlank()) blocks += Block.Thinking(thought.toString())
        if (text.isNotBlank()) blocks += Block.Text(text.toString())
        for ((index, c) in calls) {
            if (c.name.isEmpty()) continue
            val input = parseToolArgs(c.args.toString())
            blocks += Block.ToolUse(c.id.ifEmpty { "call_$index" }, c.name, input, c.extra, c.functionExtra)
        }
        return LlmResponse(blocks, finishReason, inTok, outTok, cacheTok, served)
    }

    /**
     * Аргументы вызова инструмента. Слабые модели присылают текст вокруг JSON, висячие запятые и обрывы —
     * сначала пробуем разобрать как есть, потом починить, и только в последнем случае отдаём пустой объект.
     */
    internal fun parseToolArgs(raw: String): JsonObject {
        val text = raw.ifBlank { "{}" }
        fun attempt(s: String): JsonObject? = runCatching {
            Json.parseToJsonElement(s) as? JsonObject
        }.getOrNull()
        return attempt(text) ?: attempt(JsonRepair.sanitize(text)) ?: JsonObject(emptyMap())
    }
}
