package com.pocketcode.llm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** Разведка возможностей модели у провайдера: reasoning, vision, tools. null — провайдер не сообщил. */
data class ModelCapabilityInfo(
    val model: String,
    val reasoning: Boolean? = null,
    val reasoningEffort: Boolean? = null,
    val vision: Boolean? = null,
    val tools: Boolean? = null,
    val raw: String = "",
    val checkedAt: Long = System.currentTimeMillis(),
) {
    val summary: String get() = buildString {
        append(model).append(": ")
        append("reasoning=").append(flag(reasoning))
        append(", effort=").append(flag(reasoningEffort))
        append(", vision=").append(flag(vision))
        append(", tools=").append(flag(tools))
    }

    private fun flag(v: Boolean?): String = v?.let { if (it) "да" else "нет" } ?: "не сообщается"
}

object ModelCapabilityProbe {
    suspend fun probe(baseUrl: String, apiKey: String, model: String): ModelCapabilityInfo = withContext(Dispatchers.IO) {
        val base = baseUrl.trim().trimEnd('/')
        val url = if (base.endsWith("/models")) base else "$base/models"
        runCatching {
            val client = OkHttpClient.Builder().callTimeout(25, TimeUnit.SECONDS).build()
            val req = Request.Builder().url(url)
                .header("Authorization", "Bearer $apiKey")
                .header("Accept", "application/json").build()
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) ModelCapabilityInfo(model, raw = "HTTP ${resp.code}: ${text.take(200)}")
                else parse(text, model)
            }
        }.getOrElse { ModelCapabilityInfo(model, raw = "Ошибка: ${it.message}") }
    }

    /**
     * Разбирает ответ /models. Поля, которых провайдер не прислал (как FlyRouter: только id, owned_by,
     * supported_endpoint_types), остаются null — «не сообщается», а не превращаются в «нет».
     * Если провайдер не сообщил ничего, берём запасные знания о частых семействах моделей.
     */
    fun parse(body: String, model: String): ModelCapabilityInfo {
        val root = runCatching { Json.parseToJsonElement(body) }.getOrNull()
            ?: return ModelCapabilityInfo(model, raw = "Ответ /models не JSON")
        val arr: JsonArray = when (root) {
            is JsonArray -> root
            is JsonObject -> (root["data"] as? JsonArray) ?: (root["models"] as? JsonArray)
                ?: return ModelCapabilityInfo(model, raw = "В ответе /models нет списка моделей")
            else -> return ModelCapabilityInfo(model, raw = "Ответ /models не список")
        }
        val obj = arr.mapNotNull { it as? JsonObject }.firstOrNull { o ->
            val id = (o["id"] as? JsonPrimitive)?.contentOrNull ?: (o["name"] as? JsonPrimitive)?.contentOrNull
            id?.removePrefix("models/") == model.trim().removePrefix("models/")
        } ?: return ModelCapabilityInfo(model, raw = "Модель не найдена в /models; всего: ${arr.size}")

        fun strList(key: String): List<String> = when (val v = obj[key]) {
            is JsonArray -> v.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            is JsonObject -> v.keys.filter { k -> (v[k] as? JsonPrimitive)?.booleanOrNull == true }
            is JsonPrimitive -> v.contentOrNull?.let { listOf(it) } ?: emptyList()
            else -> emptyList()
        }.map { it.lowercase() }

        fun boolOf(vararg keys: String): Boolean? {
            for (key in keys) {
                val v = obj[key] as? JsonPrimitive ?: continue
                if (v.isString) continue
                v.booleanOrNull?.let { return it }
            }
            return null
        }

        val supported = strList("supported_parameters")
        val tags = strList("capabilities") + strList("tags")
        val all = supported + tags
        val arch = obj["architecture"] as? JsonObject
        val modalities = ((arch?.get("input_modalities") as? JsonArray) ?: (obj["input_modalities"] as? JsonArray))
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }?.map { it.lowercase() }.orEmpty()
        val capsObj = obj["capabilities"] as? JsonObject
        val capsTrue = capsObj?.keys?.filter { k -> (capsObj[k] as? JsonPrimitive)?.booleanOrNull == true }?.map { it.lowercase() }.orEmpty()
        val capsFalse = capsObj?.keys?.filter { k -> (capsObj[k] as? JsonPrimitive)?.booleanOrNull == false }?.map { it.lowercase() }.orEmpty()
        val hasList = supported.isNotEmpty() || tags.isNotEmpty()

        val reasoning = boolOf("supports_reasoning", "reasoning", "supports_thinking", "thinking")
            ?: when {
                all.any { it.contains("reason") || it.contains("thinking") } ||
                    capsTrue.any { it.contains("reason") || it.contains("thinking") } -> true
                capsFalse.any { it.contains("reason") || it.contains("thinking") } -> false
                hasList || capsObj != null -> false
                else -> null
            }
        val effort = boolOf("supports_reasoning_effort", "reasoning_effort")
            ?: when {
                all.any { it.contains("reasoning_effort") || it.contains("effort") } -> true
                reasoning == true -> null // думает, но про регулировку провайдер не сообщил
                hasList || capsObj != null -> false
                else -> null
            }
        val vision = boolOf("supports_vision", "vision", "supports_image_input", "image_input")
            ?: when {
                all.any { it.contains("vision") || it.contains("image") || it.contains("multimodal") } ||
                    capsTrue.any { it.contains("vision") || it.contains("image") || it.contains("multimodal") } -> true
                capsFalse.any { it.contains("vision") || it.contains("image") || it.contains("multimodal") } -> false
                modalities.isNotEmpty() -> modalities.any { it == "image" || it == "images" }
                else -> null
            }
        val tools = boolOf("supports_tools", "tools", "supports_function_calling", "function_calling", "tool_calling", "supports_tool_choice")
            ?: when {
                all.any { it.contains("tool") || it.contains("function_call") } ||
                    capsTrue.any { it.contains("tool") || it.contains("function_call") } -> true
                capsFalse.any { it.contains("tool") || it.contains("function_call") } -> false
                hasList || capsObj != null -> false
                else -> null
            }

        val known = knownCapabilities(model)
        return ModelCapabilityInfo(
            model = model,
            reasoning = reasoning ?: known[0],
            reasoningEffort = effort ?: known[1],
            vision = vision ?: known[2],
            tools = tools ?: known[3],
            raw = obj.toString().take(1000),
        )
    }

    /**
     * Запасные знания для частых семейств, когда провайдер не отдаёт поля возможностей в /models.
     * Порядок: reasoning, reasoning_effort, vision, tools; null — неизвестно.
     */
    fun knownCapabilities(model: String): List<Boolean?> {
        val m = model.lowercase().removePrefix("models/")
        fun has(vararg parts: String) = parts.any { m.contains(it) }
        return when {
            // DeepSeek V4 и новее: режим размышлений с глубиной, зрение, инструменты.
            Regex("""deepseek-v?[4-9](\.|-)""").containsMatchIn(m) || has("deepseek-v4") -> listOf(true, true, true, true)
            has("deepseek-r1", "deepseek-reasoner") -> listOf(true, false, null, null)
            has("gpt-5") -> listOf(true, true, true, true)
            has("o1", "o3", "o4") -> listOf(true, true, null, true)
            has("claude-sonnet", "claude-opus", "claude-haiku") -> listOf(true, null, true, true)
            has("gemini-", "gemini2", "gemini3") -> listOf(true, true, true, true)
            has("qwq") -> listOf(true, null, null, null)
            else -> listOf(null, null, null, null)
        }
    }
}
