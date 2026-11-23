package com.notedown.api

import com.notedown.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.File
import java.io.IOException
import javax.inject.Inject

fun safeApiError(error: Throwable, audio: Boolean = true): String = when (error) {
    is HttpException -> when (error.code()) {
        401, 403 -> "API key rejected. Replace or validate it in Settings."
        402 -> "OpenRouter credits are exhausted. Add credits and retry."
        404 -> "Model unavailable. Refresh models and select another."
        413 -> if (audio) "Audio exceeds provider size limits. Use a shorter recording." else "Draft exceeds provider size limits. Use a shorter draft."
        429 -> "Rate limited. Wait before retrying."
        400, 415, 422 -> if (audio) "Provider rejected audio or options. Try WAV mode with Skip silence off, another language, or another model." else "Provider rejected the rewrite request. Try another model."
        in 500..599 -> "OpenRouter or its provider is temporarily unavailable. Retry later."
        else -> "OpenRouter request failed (HTTP ${error.code()})."
    }
    is java.net.SocketTimeoutException -> if (audio) "Request timed out. Audio is saved; retry from history." else "Rewrite timed out. Your draft is saved on this device."
    is IOException -> if (audio) "Network unavailable. Audio is saved; retry when connected." else "Network unavailable. Try again when connected."
    else -> if (audio) "Request failed. Audio is saved; check your model and settings." else "Rewrite failed. Check your model and settings."
}
fun reportedCost(usage: JsonObject?): String? = usage?.get("cost")?.jsonPrimitive?.contentOrNull?.let { runCatching { it.toBigDecimal().toPlainString() }.getOrNull() }
class TranscriptionService @Inject constructor(private val api: OpenRouterApi, private val keys: ApiKeyStorage,
    private val silenceFilter: com.notedown.audio.SilenceFilter,
    private val aacEncoder: com.notedown.audio.AacEncoder = com.notedown.audio.AacEncoder()) {
    suspend fun transcribe(recording: RecordingEntity, settings: Settings): TranscriptionResponse = withContext(Dispatchers.IO) {
        require(settings.model.isNotBlank()) { "Select a transcription model in Settings." }
        val file = File(recording.filePath)
        require(file.isFile && file.length() > 44) { "Recording is empty or missing." }
        require(file.length() < 25L * 1024 * 1024) { "Recording exceeds the 25 MB upload limit." }
        val converted = if ((settings.wav || settings.skipSilence) && recording.audioFormat != "wav") File.createTempFile("notedown-converted-", ".wav", file.parentFile) else null
        var filtered: File? = null
        var compressed: File? = null
        try {
        if (converted != null && !settings.skipSilence) com.notedown.audio.WavConverter().convert(file, converted)
        var upload = converted ?: file
        if (settings.skipSilence) {
            val candidate = File.createTempFile("notedown-converted-trimmed-", ".wav", file.parentFile)
            filtered = candidate
            val trimmed = try {
                if (converted != null) silenceFilter.convertAndTrim(file, converted, candidate)
                else silenceFilter.trim(upload, candidate)
            }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { throw IllegalStateException("Silence removal failed. Retry or turn off Skip silence in Settings.") }
            if (trimmed) {
                val encoded = try {
                    File.createTempFile("notedown-converted-compressed-", ".m4a", file.parentFile).also {
                        compressed = it
                        aacEncoder.encode(candidate, it)
                    }
                }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { throw IllegalStateException("Audio compression failed. Retry or turn off Skip silence in Settings.") }
                upload = encoded
            } else if (!settings.wav) upload = file
        }
        require(upload.length() < 25L * 1024 * 1024) { "Prepared audio exceeds the 25 MB upload limit." }
        val mime = if (upload.extension == "wav") "audio/wav" else "audio/mp4"
        val authorization = "Bearer ${keys.read() ?: error("Add an API key in Settings.")}"
        val model = settings.model.toRequestBody("text/plain".toMediaType())
        val part = MultipartBody.Part.createFormData("file", upload.name, upload.asRequestBody(mime.toMediaType()))
        val language = settings.language.takeIf { it.isNotBlank() }?.toRequestBody("text/plain".toMediaType())
        ensureActive()
        api.transcribe(authorization, model, part, language)
        } finally { compressed?.delete(); filtered?.delete(); converted?.delete() }
    }
}
class CleanupService @Inject constructor(private val api: OpenRouterApi, private val keys: ApiKeyStorage) {
    suspend fun clean(text: String, settings: Settings): ChatResponse {
        require(settings.cleanupModel.isNotBlank()) { "Select a cleanup model." }
        return api.cleanup("Bearer ${keys.read() ?: error("API key missing")}", ChatRequest(settings.cleanupModel,
            listOf(Message("system", settings.prompt), Message("user", text))))
    }
}
