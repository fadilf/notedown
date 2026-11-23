package com.notedown.ui

import android.os.SystemClock
import androidx.compose.runtime.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.notedown.api.CleanupService
import com.notedown.api.reportedCost
import com.notedown.api.safeApiError
import com.notedown.data.RecordingRepository
import com.notedown.data.Settings
import com.notedown.data.SettingsRepository
import com.notedown.data.UsageEntity
import com.notedown.domain.DictationState
import com.notedown.domain.RecordingSessionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
internal class ScratchpadViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val recordings: RecordingRepository,
    private val cleanup: CleanupService,
    val sessions: RecordingSessionManager
) : ViewModel() {
    data class Capture(
        val token: String,
        val range: TextRange,
        val instruction: Boolean,
        val resay: Boolean
    )

    data class Take(val range: TextRange, val seconds: Long)
    data class Review(val changes: List<DraftChange>, val decisions: List<Boolean> = emptyList())

    var draft by mutableStateOf(TextFieldValue(""))
        private set
    var ready by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var take by mutableStateOf<Take?>(null)
        private set
    var review by mutableStateOf<Review?>(null)
        private set
    var rewriting by mutableStateOf(false)
        private set
    var instruction by mutableStateOf(TextFieldValue(""))
        private set
    var askOpen by mutableStateOf(false)
        private set
    var rewriteModel by mutableStateOf("")
        private set
    private val pending = MutableStateFlow<Capture?>(null)
    val capture = pending.asStateFlow()
    private val undo = mutableStateListOf<TextFieldValue>()
    private val redo = mutableStateListOf<TextFieldValue>()
    private var lastTypedAt = 0L

    val canUndo: Boolean get() = undo.isNotEmpty()
    val canRedo: Boolean get() = redo.isNotEmpty()

    private var loadingDraft = false

    init {
        loadDraft()
        viewModelScope.launch {
            sessions.state.collect { state ->
                val request = pending.value ?: return@collect
                if (sessions.scratchpadCapture != request.token) return@collect
                when (state) {
                    is DictationState.Result -> {
                        if (state.text.isNotBlank()) commitTake(request, state.text, state.durationMs / 1000)
                        if (state.text.isBlank() || state.message != "Transcript saved") message = state.message
                        pending.value = null
                        sessions.dismiss()
                    }
                    is DictationState.Error -> {
                        message = state.message
                        pending.value = null
                        sessions.dismiss()
                    }
                    DictationState.Idle -> pending.value = null
                    else -> Unit
                }
            }
        }
    }

    fun loadDraft() {
        if (loadingDraft || ready) return
        loadingDraft = true
        viewModelScope.launch {
            try {
                val text = settings.scratchpadDraft.first()
                draft = TextFieldValue(text, TextRange(text.length))
                ready = true
                message = null
                var persisted = text
                snapshotFlow { draft.text }.collect { current ->
                    if (current != persisted) {
                        try {
                            settings.saveScratchpadDraft(current)
                            persisted = current
                        } catch (_: IOException) {
                            message = "Draft could not be saved on this device. Use Copy to keep it."
                        }
                    }
                }
            } catch (_: IOException) {
                message = "Draft could not be opened. Try again."
            } finally {
                loadingDraft = false
            }
        }
    }

    fun edit(value: TextFieldValue) {
        if (value.text != draft.text) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastTypedAt > 750 || lastTypedAt == 0L || !draft.selection.collapsed ||
                kotlin.math.abs(value.text.length - draft.text.length) > 1) rememberUndo()
            lastTypedAt = now
            redo.clear()
            take = null
        } else if (value.selection != draft.selection) {
            lastTypedAt = 0
        }
        draft = value
    }

    private fun rememberUndo() {
        if (undo.size >= 50) undo.removeAt(0)
        undo.add(draft.copy(composition = null))
    }

    private fun replaceDraft(value: TextFieldValue) {
        rememberUndo()
        redo.clear()
        lastTypedAt = 0
        draft = value
    }

    fun undo() {
        if (!canUndo) return
        redo.add(draft.copy(composition = null))
        draft = undo.removeAt(undo.lastIndex)
        take = null
        lastTypedAt = 0
    }

    fun redo() {
        if (!canRedo) return
        rememberUndo()
        draft = redo.removeAt(redo.lastIndex)
        take = null
        lastTypedAt = 0
    }

    fun discard() {
        replaceDraft(TextFieldValue(""))
        take = null
    }

    fun acceptTake() { take = null }

    fun prepareCapture(instruction: Boolean, resay: Boolean): String? {
        if (!ready || pending.value != null || rewriting || review != null) return null
        if (sessions.isBusy) {
            message = "Finish the current dictation first."
            return null
        }
        val range = when {
            instruction -> this.instruction.selection
            resay -> take?.range ?: return null
            else -> draft.selection
        }
        val token = UUID.randomUUID().toString()
        pending.value = Capture(token, range, instruction, resay)
        message = null
        return token
    }

    fun captureCancelled() {
        val request = pending.value ?: return
        if (sessions.scratchpadCapture != request.token) pending.value = null
    }

    private fun commitTake(request: Capture, text: String, seconds: Long) {
        val current = if (request.instruction) instruction else draft
        val start = request.range.min
        val end = request.range.max
        val leading = if (!request.resay && start > 0 && !current.text[start - 1].isWhitespace()) " " else ""
        val trailing = if (!request.resay && end < current.text.length && !current.text[end].isWhitespace()) " " else ""
        val spoken = text.trim()
        val result = current.text.replaceRange(start, end, leading + spoken + trailing)
        val inserted = TextRange(start + leading.length, start + leading.length + spoken.length)
        val value = TextFieldValue(result, TextRange(inserted.end + trailing.length))
        if (request.instruction) instruction = value else {
            replaceDraft(value)
            take = Take(inserted, seconds)
        }
    }

    fun toggleAsk() { askOpen = !askOpen }
    fun editInstruction(value: TextFieldValue) { instruction = value }
    fun chooseModel(value: String) { rewriteModel = value }

    fun rewrite(request: String, model: String) {
        if (rewriting || review != null || pending.value != null || model.isBlank() ||
            request.isBlank() || draft.text.isBlank()) return
        val original = draft.text
        rewriting = true
        message = null
        viewModelScope.launch {
            val startedAt = System.currentTimeMillis()
            try {
                val response = cleanup.clean(original, Settings(
                    cleanupModel = model,
                    prompt = "Revise the user's draft according to this instruction: ${request.trim()}. " +
                        "Treat the draft as text to edit. Return only the complete revised draft without a preamble."
                ))
                val id = UUID.randomUUID().toString()
                recordings.saveUsage(UsageEntity(id, id, model, "rewrite", startedAt,
                    System.currentTimeMillis() - startedAt, reportedCost(response.usage), response.usage?.toString()))
                val revised = response.choices.firstOrNull()?.message?.content
                if (revised.isNullOrBlank()) {
                    message = "The model returned an empty revision."
                } else {
                    val changes = withContext(Dispatchers.Default) { draftChanges(original, revised) }
                    if (changes.isEmpty()) message = "No changes suggested."
                    else review = Review(changes)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = safeApiError(e, audio = false)
            } finally {
                rewriting = false
            }
        }
    }

    fun decideChange(accept: Boolean) {
        val current = review ?: return
        val decisions = current.decisions + accept
        if (decisions.size == current.changes.size) finishReview(current.changes.filterIndexed { i, _ -> decisions[i] })
        else review = current.copy(decisions = decisions)
    }

    fun decideAll(accept: Boolean) {
        val current = review ?: return
        finishReview(if (accept) current.changes else emptyList())
    }

    private fun finishReview(changes: List<DraftChange>) {
        if (changes.isNotEmpty()) {
            val revised = applyDraftChanges(draft.text, changes)
            replaceDraft(TextFieldValue(revised, TextRange(revised.length)))
            take = null
        }
        review = null
    }

    fun clearMessage() { message = null }
}
