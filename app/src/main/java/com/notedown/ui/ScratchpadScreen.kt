package com.notedown.ui

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.notedown.R
import com.notedown.audio.RecordingService
import com.notedown.audio.RecordingSession
import com.notedown.data.CleanupProfile
import com.notedown.domain.DictationState
import kotlinx.coroutines.delay
import kotlin.math.sqrt
import java.util.Locale

@Composable
internal fun ScratchpadScreen(vm: ScratchpadViewModel, app: AppViewModel, configure: () -> Unit, modifier: Modifier) {
    val settings by app.settings.collectAsStateWithLifecycle()
    val models by app.modelRepository.models.collectAsStateWithLifecycle()
    val hasKey by app.hasKey.collectAsStateWithLifecycle()
    val capture by vm.capture.collectAsStateWithLifecycle()
    val state by vm.sessions.state.collectAsStateWithLifecycle()
    val recording = (state as? DictationState.Recording)?.takeIf { capture?.token == vm.sessions.scratchpadCapture && capture != null }
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val editor = remember { FocusRequester() }
    var discardDraft by rememberSaveable { mutableStateOf(false) }
    var discardRecording by rememberSaveable { mutableStateOf(false) }
    var choosingModel by rememberSaveable { mutableStateOf(false) }
    var modelQuery by rememberSaveable { mutableStateOf("") }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode != Activity.RESULT_OK) vm.captureCancelled()
    }
    fun record(instruction: Boolean = false, resay: Boolean = false) {
        if (!hasKey || settings.model.isBlank()) {
            configure()
            return
        }
        val token = vm.prepareCapture(instruction, resay) ?: return
        keyboard?.hide()
        focusManager.clearFocus()
        launcher.launch(Intent(context, CaptureActivity::class.java).putExtra(RecordingService.EXTRA_SCRATCHPAD_CAPTURE, token))
    }
    fun finish(action: String, profile: CleanupProfile? = null) {
        val command = Intent(context, RecordingService::class.java).setAction(action)
        profile?.let {
            command.putExtra(RecordingService.EXTRA_PROFILE_NAME, it.name)
                .putExtra(RecordingService.EXTRA_PROFILE_MODEL, it.model)
                .putExtra(RecordingService.EXTRA_PROFILE_PROMPT, it.prompt)
        }
        context.startService(command)
    }
    BackHandler(enabled = recording != null) { discardRecording = true }
    val colors = MaterialTheme.colorScheme
    val review = vm.review
    val editable = vm.ready && capture == null && review == null && !vm.rewriting
    val canAct = editable && vm.draft.text.isNotBlank()
    val model = vm.rewriteModel.ifBlank { settings.cleanupProfiles.firstOrNull { it.model.isNotBlank() }?.model.orEmpty() }

    Column(modifier) {
        ScratchpadHeading {
            IconButton(vm::undo, enabled = editable && vm.canUndo) { Icon(Icons.AutoMirrored.Outlined.Undo, "Undo") }
            IconButton(vm::redo, enabled = editable && vm.canRedo) { Icon(Icons.AutoMirrored.Outlined.Redo, "Redo") }
            VerticalDivider(Modifier.height(22.dp).padding(horizontal = 2.dp))
            IconButton({ copyTranscript(context, vm.draft.text) }, enabled = vm.draft.text.isNotBlank()) {
                Icon(Icons.Outlined.ContentCopy, "Copy all text")
            }
            IconButton({ discardDraft = true }, enabled = canAct) { Icon(Icons.Outlined.DeleteOutline, "Discard scratchpad") }
        }
        NotedownCard(Modifier.padding(horizontal = 12.dp).fillMaxWidth().weight(1f)) {
            val take = vm.take.takeIf { review == null && capture == null }
            val textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, lineHeight = 29.sp, color = colors.onSurface)
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                if (review != null) {
                    var activeOffset = 0
                    val annotated = buildAnnotatedString {
                        val text = vm.draft.text
                        var end = 0
                        review.changes.forEachIndexed { index, change ->
                            append(text.substring(end, change.start))
                            val before = text.substring(change.start, change.end)
                            when (review.decisions.getOrNull(index)) {
                                true -> append(change.replacement)
                                false -> append(before)
                                null -> {
                                    val focused = index == review.decisions.size
                                    if (focused) activeOffset = length
                                    withStyle(SpanStyle(color = colors.error, textDecoration = TextDecoration.LineThrough,
                                        background = if (focused) colors.errorContainer else Color.Unspecified)) { append(before) }
                                    withStyle(SpanStyle(color = colors.onPrimaryContainer, textDecoration = TextDecoration.Underline,
                                        background = if (focused) colors.primaryContainer else Color.Unspecified)) { append(change.replacement) }
                                }
                            }
                            end = change.end
                        }
                        append(text.substring(end))
                    }
                    val scroll = rememberScrollState()
                    var layout by remember(annotated) { mutableStateOf<TextLayoutResult?>(null) }
                    LaunchedEffect(layout, activeOffset) {
                        layout?.let {
                            val line = it.getLineForOffset(activeOffset)
                            val top = it.getLineTop(line).toInt()
                            val bottom = it.getLineBottom(line).toInt()
                            if (top < scroll.value || bottom > scroll.value + scroll.viewportSize) {
                                scroll.scrollTo(top.coerceIn(0, scroll.maxValue))
                            }
                        }
                    }
                    Text(annotated, Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll), style = textStyle,
                        onTextLayout = { layout = it })
                    RewriteReview(review, vm::decideChange, vm::decideAll)
                } else {
                    BasicTextField(
                        value = vm.draft,
                        onValueChange = { if (editable) vm.edit(it) },
                        modifier = Modifier.weight(1f).fillMaxWidth().focusRequester(editor)
                            .semantics { contentDescription = "Scratchpad draft" },
                        readOnly = !editable,
                        textStyle = textStyle,
                        cursorBrush = SolidColor(colors.primary),
                        visualTransformation = { original ->
                            val highlight = take?.range ?: capture?.range?.takeIf { capture?.resay == true }
                            androidx.compose.ui.text.input.TransformedText(
                                if (highlight == null || highlight.collapsed) original
                                else buildAnnotatedString {
                                    append(original)
                                    addStyle(SpanStyle(background = if (capture == null) colors.primaryContainer else colors.errorContainer),
                                        highlight.min, highlight.max)
                                },
                                androidx.compose.ui.text.input.OffsetMapping.Identity
                            )
                        },
                        decorationBox = { field ->
                            Box {
                                if (vm.draft.text.isEmpty()) {
                                    Text("Start writing or tap the mic to dictate.", style = textStyle, color = colors.onSurfaceVariant)
                                }
                                field()
                            }
                        }
                    )
                    if (take != null) {
                        HorizontalDivider()
                        Row(Modifier.padding(top = 4.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Last take · ${captureTime(take.seconds)}", Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono), color = colors.onSurfaceVariant)
                            OutlinedButton(onClick = { record(resay = true) }, enabled = editable) { Text("Re-say") }
                            Button(onClick = vm::acceptTake, enabled = editable) { Text("Accept") }
                        }
                    }
                }
            }
        }
        vm.message?.let {
            Row(Modifier.padding(horizontal = 16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(it, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                if (!vm.ready) TextButton(onClick = vm::loadDraft) { Text("Try again") }
                else IconButton(onClick = vm::clearMessage) { Icon(Icons.Outlined.Close, "Dismiss message") }
            }
        }
        when {
            recording != null -> LiveCapturePanel(
                recording.session, vm.sessions::amplitude,
                if (capture?.instruction == true) emptyList() else settings.cleanupProfiles,
                discard = { finish("cancel") }, keep = { finish("stop", it) }
            )
            capture != null || vm.rewriting -> {
                LinearProgressIndicator(Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp).fillMaxWidth())
                Text(if (vm.rewriting) "Preparing a revision…" else when (state) {
                    DictationState.Saving -> "Saving recording…"
                    is DictationState.Processing -> "Waiting for network or transcribing…"
                    else -> "Starting microphone…"
                }, Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
            }
            vm.askOpen -> AskPanel(
                vm, canSend = canAct && hasKey && model.isNotBlank(), canRecord = editable && vm.draft.text.isNotBlank(),
                model = model, chooseModel = { modelQuery = ""; choosingModel = true },
                record = { record(instruction = true) }, send = { request ->
                    keyboard?.hide()
                    focusManager.clearFocus()
                    vm.rewrite(request, model)
                }
            )
            review != null -> Spacer(Modifier.height(12.dp))
            else -> ScratchpadToolbar(
                enabled = editable,
                keyboard = { editor.requestFocus(); keyboard?.show() },
                ask = { if (hasKey) vm.toggleAsk() else configure() },
                record = { record() }
            )
        }
    }
    if (choosingModel) ModelPickerDialog("Ask AI model", model, models["text"].orEmpty(), modelQuery,
        { modelQuery = it }, { choosingModel = false }) {
        vm.chooseModel(it)
        choosingModel = false
    }
    if (discardDraft) AlertDialog(onDismissRequest = { discardDraft = false }, title = { Text("Discard scratchpad?") },
        text = { Text("This clears your draft. Your recordings stay in Recordings.") },
        confirmButton = { TextButton(onClick = { vm.discard(); discardDraft = false }) { Text("Discard") } },
        dismissButton = { TextButton(onClick = { discardDraft = false }) { Text("Cancel") } })
    if (discardRecording && recording != null) AlertDialog(onDismissRequest = { discardRecording = false },
        title = { Text("Discard this take?") }, text = { Text("The audio will be deleted.") },
        confirmButton = { TextButton(onClick = { discardRecording = false; finish("cancel") }) { Text("Discard") } },
        dismissButton = { TextButton(onClick = { discardRecording = false }) { Text("Keep recording") } })
}

@Composable
private fun ScratchpadHeading(actions: @Composable RowScope.() -> Unit) {
    BoxWithConstraints {
        if (maxWidth < 350.dp || LocalDensity.current.fontScale > 1.2f) {
            Column {
                Text("Scratchpad", Modifier.padding(start = 20.dp, top = 12.dp),
                    style = MaterialTheme.typography.headlineSmall)
                Row(Modifier.fillMaxWidth().padding(end = 8.dp), horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically, content = actions)
            }
        } else {
            ScreenHeading("Scratchpad", actions)
        }
    }
}

@Composable
private fun ScratchpadToolbar(enabled: Boolean, keyboard: () -> Unit, ask: () -> Unit, record: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth().padding(12.dp), shape = RoundedCornerShape(26.dp),
        color = colors.inverseSurface, contentColor = colors.inverseOnSurface) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = keyboard, enabled = enabled) { Icon(Icons.Outlined.Keyboard, "Show keyboard") }
            Button(onClick = ask, enabled = enabled, shape = MaterialTheme.shapes.medium,
                colors = ButtonDefaults.buttonColors(containerColor = ControlSurface, contentColor = ControlText)) {
                Icon(painterResource(R.drawable.ic_profile_cleanup), null, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Ask AI")
            }
            Spacer(Modifier.weight(1f))
            FilledIconButton(
                onClick = record, enabled = enabled, modifier = Modifier.size(60.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = RecordingRed, contentColor = Color.White)
            ) { Icon(Icons.Outlined.Mic, "Start recording", Modifier.size(26.dp)) }
        }
    }
}

@Composable
private fun AskPanel(
    vm: ScratchpadViewModel, canSend: Boolean, canRecord: Boolean, model: String, chooseModel: () -> Unit,
    record: () -> Unit, send: (String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth().padding(12.dp), shape = MaterialTheme.shapes.extraLarge,
        color = colors.inverseSurface, contentColor = colors.inverseOnSurface) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (label in listOf("Shorter", "Friendlier", "More direct", "As email")) {
                        OutlinedButton(onClick = { send(label) }, enabled = canSend,
                            border = BorderStroke(1.dp, ControlOutline),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ControlText, disabledContentColor = ControlMuted)) {
                            Text(label)
                        }
                    }
                }
                IconButton(onClick = vm::toggleAsk) { Icon(Icons.Outlined.Close, "Close AI") }
            }
            TextButton(onClick = chooseModel, enabled = vm.review == null,
                colors = ButtonDefaults.textButtonColors(contentColor = ControlText)) {
                Text(model.ifBlank { "Choose a rewrite model" }, style = MaterialTheme.typography.labelSmall.copy(fontFamily = Mono),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(Icons.Outlined.ArrowDropDown, null)
            }
            Row(Modifier.fillMaxWidth().background(ControlSurface, MaterialTheme.shapes.large).padding(4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                BasicTextField(vm.instruction, vm::editInstruction, Modifier.weight(1f).padding(horizontal = 10.dp)
                    .semantics { contentDescription = "Instruction for AI" }, readOnly = !canRecord,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = Color.White), maxLines = 3,
                    cursorBrush = SolidColor(Color.White),
                    decorationBox = { field -> Box {
                        if (vm.instruction.text.isEmpty()) Text("Ask AI to revise…", color = ControlMuted)
                        field()
                    } })
                IconButton(onClick = record, enabled = canRecord) { Icon(Icons.Outlined.Mic, "Speak instruction") }
                FilledIconButton(onClick = { send(vm.instruction.text) }, enabled = canSend && vm.instruction.text.isNotBlank(),
                    shape = MaterialTheme.shapes.medium) { Icon(Icons.AutoMirrored.Outlined.Send, "Send") }
            }
        }
    }
}

@Composable
private fun RewriteReview(review: ScratchpadViewModel.Review, decide: (Boolean) -> Unit, all: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Surface(Modifier.align(Alignment.CenterHorizontally), shape = MaterialTheme.shapes.medium,
            color = colors.inverseSurface, contentColor = colors.inverseOnSurface) {
            Row(Modifier.padding(horizontal = 8.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${review.decisions.size + 1} / ${review.changes.size}",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono))
                IconButton(onClick = { decide(false) }) { Icon(Icons.Outlined.Close, "Reject this change") }
                FilledIconButton(onClick = { decide(true) }, shape = MaterialTheme.shapes.small,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = colors.surface, contentColor = colors.onSurface)) {
                    Icon(Icons.Outlined.Check, "Accept this change")
                }
            }
        }
        HorizontalDivider()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { all(false) }, modifier = Modifier.weight(1f)) { Text("Reject all") }
            Button(onClick = { all(true) }, modifier = Modifier.weight(1f)) { Text("Accept all") }
        }
    }
}

@Composable
private fun LiveCapturePanel(
    session: RecordingSession, amplitude: suspend (String) -> Int, profiles: List<CleanupProfile>,
    discard: () -> Unit, keep: (CleanupProfile?) -> Unit
) {
    var menu by rememberSaveable(session.id) { mutableStateOf(false) }
    var more by rememberSaveable(session.id) { mutableStateOf(false) }
    var selectedId by rememberSaveable(session.id) { mutableStateOf<String?>(null) }
    val selected = profiles.firstOrNull { it.id == selectedId && it.model.isNotBlank() }
    var elapsed by remember(session.id) { mutableLongStateOf(0L) }
    val levels = remember(session.id) { mutableStateListOf<Float>().apply { repeat(36) { add(0f) } } }
    LaunchedEffect(session.id) {
        while (true) {
            elapsed = ((System.currentTimeMillis() - session.startedAt) / 1000).coerceAtLeast(0)
            levels.removeAt(0)
            levels.add(sqrt(amplitude(session.id).coerceIn(0, 32768) / 32768f))
            delay(80)
        }
    }
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth().padding(top = 12.dp), shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = colors.inverseSurface, contentColor = colors.inverseOnSurface) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(captureTime(elapsed), style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = Mono, fontSize = if (menu) 18.sp else 28.sp))
                Canvas(Modifier.weight(1f).height(if (menu) 24.dp else 48.dp)) {
                    val step = size.width / levels.size
                    levels.forEachIndexed { index, level ->
                        val barHeight = maxOf(4.dp.toPx(), size.height * level)
                        drawRoundRect(if (level > 0.03f) Color.White else ControlMuted,
                            topLeft = Offset(index * step, (size.height - barHeight) / 2),
                            size = Size(step * 0.58f, barHeight), cornerRadius = CornerRadius(2.dp.toPx()))
                    }
                }
                selected?.let { Text(it.name, Modifier.widthIn(max = 88.dp), style = MaterialTheme.typography.bodySmall,
                    color = ControlMuted, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
            if (menu) {
                val visibleProfiles = profiles.filter { it.shortcut != more }
                val hasMore = profiles.any { !it.shortcut }
                Column(Modifier.heightIn(max = 166.dp).verticalScroll(rememberScrollState()).selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val tiles = buildList<CleanupProfile?> { add(null); addAll(visibleProfiles) }
                    tiles.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { profile ->
                                val active = profile?.id == selected?.id
                                Surface(selected = active, onClick = { selectedId = profile?.id },
                                    enabled = profile == null || profile.model.isNotBlank(),
                                    modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.large,
                                    border = BorderStroke(1.dp, if (active) colors.surface else ControlOutline),
                                    color = if (active) colors.surface else colors.inverseSurface,
                                    contentColor = if (active) colors.onSurface else ControlText) {
                                    Column(Modifier.heightIn(min = 70.dp).padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Icon(painterResource(profile?.icon?.drawableResource ?: R.drawable.ic_check),
                                            null, Modifier.size(18.dp))
                                        Text(profile?.name ?: "No cleanup", style = MaterialTheme.typography.labelLarge)
                                        if (profile != null && profile.model.isBlank()) {
                                            Text("Choose model in Settings", style = MaterialTheme.typography.labelSmall, color = ControlMuted)
                                        }
                                    }
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                    if (hasMore) TextButton(onClick = { more = !more },
                        colors = ButtonDefaults.textButtonColors(contentColor = ControlText)) {
                        Text(if (more) "Back to shortcuts" else "More…")
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = discard, modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                    shape = MaterialTheme.shapes.large, border = BorderStroke(1.dp, ControlOutline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ControlText)) { Text("Discard") }
                if (profiles.isNotEmpty()) {
                    FilledIconButton(onClick = { menu = !menu; more = false }, Modifier.size(52.dp), shape = MaterialTheme.shapes.large,
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = if (menu) colors.surface else ControlSurface,
                            contentColor = if (menu) colors.onSurface else ControlText)) {
                        Icon(Icons.Outlined.Menu, if (menu) "Hide cleanup options" else "Cleanup options")
                    }
                }
                Button(onClick = { keep(selected) }, modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                    shape = MaterialTheme.shapes.large,
                    colors = ButtonDefaults.buttonColors(containerColor = RecordingRed, contentColor = Color.White)) { Text("Keep") }
            }
        }
    }
}

private fun captureTime(seconds: Long) = "%d:%02d".format(Locale.ROOT, seconds / 60, seconds % 60)
