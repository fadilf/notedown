package com.notedown.domain

import com.notedown.audio.*
import com.notedown.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import javax.inject.Inject
import javax.inject.Singleton

sealed interface DictationState {
    data object Idle : DictationState
    data object Starting : DictationState
    data class Recording(val session: RecordingSession) : DictationState
    data object Saving : DictationState
    data class Processing(val transcriptId: String) : DictationState
    data class Result(val text: String, val message: String, val durationMs: Long) : DictationState
    data class Error(val message: String, val recordingId: String? = null) : DictationState
}
@Singleton class RecordingSessionManager @Inject constructor(private val recorder: AudioRecorder, private val settings: SettingsRepository,
    private val history: RecordingRepository, private val queue: TranscriptionRepository) {
    private val mutable = MutableStateFlow<DictationState>(DictationState.Idle)
    val state = mutable.asStateFlow()
    var scratchpadCapture: String? = null
        private set
    val isBusy: Boolean get() = when (state.value) {
        DictationState.Starting, is DictationState.Recording, DictationState.Saving, is DictationState.Processing -> true
        else -> false
    }
    private val pendingInsertion = PendingTextInsertion()
    fun consumeFocusedInsertionRequest(): Boolean = pendingInsertion.consume()
    fun clearFocusedInsertionRequest() = pendingInsertion.clear()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    suspend fun start(insertIntoFocusedField: Boolean = false, scratchpad: String? = null) {
        if (isBusy) return
        scratchpadCapture = scratchpad
        pendingInsertion.begin(insertIntoFocusedField)
        mutable.value = DictationState.Starting
        try {
            mutable.value = DictationState.Recording(recorder.startRecording(settings.settings.first().wav))
        } catch (e: CancellationException) {
            withContext(NonCancellable) { runCatching { recorder.cancelRecording() } }
            pendingInsertion.clear()
            mutable.value = DictationState.Idle
            throw e
        } catch (_: Exception) {
            pendingInsertion.clear()
            mutable.value = DictationState.Error("Microphone unavailable. Check permission and close other recording apps.")
        }
    }
    suspend fun amplitude(sessionId: String): Int = recorder.amplitude(sessionId)
    suspend fun stop(profile: CleanupProfile? = null) {
        if (mutable.value !is DictationState.Recording) return
        mutable.value = DictationState.Saving
        var savedId: String? = null
        try {
            val recording = recorder.stopRecording()
            history.save(recording)
            savedId = recording.id
            val id = queue.enqueue(recording.id, profile = profile)
            mutable.value = DictationState.Processing(id)
            scope.launch {
                val result = history.transcript(id).first { it == null || it.status == "complete" || it.status == "failed" }
                if (result?.status != "complete") pendingInsertion.clear()
                mutable.value = when {
                    result == null -> DictationState.Idle
                    result.status == "failed" -> DictationState.Error(result.errorMessage ?: "Transcription failed", recording.id)
                    else -> DictationState.Result(result.text, result.errorMessage ?: "Transcript saved", recording.durationMs)
                }
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { pendingInsertion.clear(); mutable.value = DictationState.Error(if (savedId != null) "Recording saved. Select a model and retry from history." else "Could not finish this recording. Try again.", savedId) }
    }
    suspend fun cancel() {
        if (mutable.value !is DictationState.Recording && mutable.value != DictationState.Starting) return
        recorder.cancelRecording(); pendingInsertion.clear(); mutable.value = DictationState.Idle
    }
    fun startFailed(scratchpad: String? = null) {
        scratchpadCapture = scratchpad
        pendingInsertion.clear()
        mutable.value = DictationState.Error("Microphone access could not start. Reopen Notedown and check permissions.")
    }
    fun dismiss() { if (mutable.value is DictationState.Result || mutable.value is DictationState.Error) { pendingInsertion.clear(); scratchpadCapture = null; mutable.value = DictationState.Idle } }
}
