package com.pocketcode.assist

import android.content.Context
import android.content.Intent
import android.speech.tts.TextToSpeech
import com.pocketcode.ResumableDownload
import com.pocketcode.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/** Движок озвучки, установленный на телефоне. */
data class TtsEngineInfo(val pkg: String, val label: String)

/**
 * Каталог нейроголосов и выбор движка озвучки. Голоса — готовые приложения-движки проекта sherpa-onnx (модели Piper),
 * они ставятся как отдельное приложение и появляются в списке движков озвучки Android. Файлы лежат у авторов на HuggingFace.
 */
object AssistVoices {
    const val SHERPA_VERSION = "1.12.22"
    private const val BASE = "https://huggingface.co/csukuangfj/sherpa-onnx-apk/resolve/main/tts-engine-new/"

    /** Голос Piper для русского языка; размеры нужны, чтобы проверить, что файл скачался целиком. */
    data class Voice(val id: String, val bytes64: Long, val bytes32: Long)

    val ALL: List<Voice> = listOf(
        Voice("irina", 83177789L, 82596161L),
        Voice("dmitri", 83194534L, 82612906L),
        Voice("denis", 83198269L, 82616641L),
        Voice("ruslan", 83198630L, 82617002L),
    )

    fun voice(id: String): Voice = ALL.firstOrNull { it.id == id } ?: ALL.first()

    /** Архитектура для скачивания: arm64 предпочтительнее; null, если телефон не ARM. */
    fun pickAbi(supported: Array<String>): String? = when {
        supported.contains("arm64-v8a") -> "arm64-v8a"
        supported.contains("armeabi-v7a") -> "armeabi-v7a"
        else -> null
    }

    fun fileName(v: Voice, abi: String): String = "sherpa-onnx-$SHERPA_VERSION-$abi-ru-tts-engine-vits-piper-ru_RU-${v.id}-medium.apk"

    fun url(v: Voice, abi: String): String = BASE + SHERPA_VERSION + "/" + fileName(v, abi)

    fun expectedBytes(v: Voice, abi: String): Long = if (abi == "arm64-v8a") v.bytes64 else v.bytes32

    fun sizeMb(v: Voice, abi: String): Long = (expectedBytes(v, abi) + 524288L) / 1048576L

    /** Движок нейроголоса sherpa-onnx (пакет с «sherpa» в имени). */
    fun isSherpa(pkg: String): Boolean = pkg.lowercase().contains("sherpa")

    /** Сохранённый движок, если он ещё установлен; иначе пусто — системный по умолчанию. */
    fun pickEngine(saved: String, installed: List<String>): String = if (saved.isNotEmpty() && saved in installed) saved else ""

    fun sizeMatches(actual: Long, expected: Long): Boolean = expected <= 0L || actual == expected

    /** Установленные движки озвучки (видимость пакетов открыта запросом TTS_SERVICE в манифесте). */
    fun installedEngines(ctx: Context): List<TtsEngineInfo> {
        val pm = ctx.packageManager
        val list = runCatching { pm.queryIntentServices(Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE), 0) }.getOrDefault(emptyList())
        return list.mapNotNull { ri ->
            val si = ri.serviceInfo ?: return@mapNotNull null
            TtsEngineInfo(si.packageName, runCatching { ri.loadLabel(pm).toString() }.getOrDefault(si.packageName))
        }.distinctBy { it.pkg }.sortedBy { it.label.lowercase() }
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    /**
     * Скачивает APK голоса в кэш (папка, которую знает FileProvider). Прогресс — в байтах. Ошибки — исключением.
     * Оборвавшаяся загрузка продолжается с места обрыва, зависшее соединение рвётся и повторяется.
     */
    suspend fun download(
        ctx: Context,
        v: Voice,
        abi: String,
        onRetry: (Int, String) -> Unit = { _, _ -> },
        onProgress: (Long, Long) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "updates/voice")
        val target = File(dir, fileName(v, abi))
        val expected = expectedBytes(v, abi)
        ResumableDownload.prepareDir(dir, target)
        ResumableDownload.fetch(client, { Request.Builder().url(url(v, abi)) }, target, expected, onProgress, onRetry)
        if (!sizeMatches(target.length(), expected)) {
            target.delete()
            error("Файл скачался не полностью, нажми ещё раз")
        }
        target
    }

    fun install(ctx: Context, apk: File): String = Updater(ctx).install(apk)
}
