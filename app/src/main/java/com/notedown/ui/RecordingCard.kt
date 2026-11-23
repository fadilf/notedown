package com.notedown.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.notedown.api.RouterModel
import com.notedown.audio.AudioPlaybackManager
import com.notedown.data.*
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date

fun copyTranscript(context: android.content.Context, text: String) {
    val clip = ClipData.newPlainText("Notedown transcript", text)
    if (android.os.Build.VERSION.SDK_INT >= 33) clip.description.extras = android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}
@Composable fun RecordingCard(item: RecordingWithTranscripts, defaultModel: String, models: List<RouterModel>, player: AudioPlaybackManager, retranscribe: (String) -> Unit, delete: () -> Unit) {
    var selected by rememberSaveable(item.recording.id) { mutableStateOf<String?>(null) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var choosingModel by remember { mutableStateOf(false) }
    var selectedModel by remember(defaultModel) { mutableStateOf(defaultModel) }
    var showRaw by remember { mutableStateOf(false) }
    var actionsMenu by remember { mutableStateOf(false) }
    val sorted = item.transcripts.sortedByDescending { it.createdAt }
    val transcript = sorted.firstOrNull { it.id == selected } ?: sorted.firstOrNull()
    val text = if (showRaw) transcript?.rawText.orEmpty() else transcript?.text.orEmpty()
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    NotedownCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val date = Date(item.recording.createdAt)
                Text("${SimpleDateFormat("MMM d", locale).format(date)} · ${android.text.format.DateFormat.getTimeFormat(context).format(date)}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${item.recording.durationMs / 1000}s · ${item.recording.audioFormat.uppercase()}", style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Box {
                    IconButton(onClick = { actionsMenu = true }) { Icon(Icons.Outlined.MoreHoriz, "Recording options", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    DropdownMenu(expanded = actionsMenu, onDismissRequest = { actionsMenu = false }) {
                        DropdownMenuItem(text = { Text("Copy") }, leadingIcon = { Icon(Icons.Outlined.ContentCopy, null) }, enabled = text.isNotBlank(), onClick = { actionsMenu = false; copyTranscript(context, text) })
                        DropdownMenuItem(text = { Text("Retranscribe") }, enabled = transcript?.status !in listOf("queued", "processing"), onClick = { actionsMenu = false; choosingModel = true })
                        DropdownMenuItem(text = { Text("Delete") }, leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null) }, onClick = { actionsMenu = false; deleting = true })
                    }
                }
            }
            if (text.isNotBlank()) {
                SelectionContainer { Text(text, maxLines = if (expanded) Int.MAX_VALUE else 5, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge) }
                if (text.length > 200 || text.count { it == '\n' } > 4) TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Show less" else "Read more") }
                if (transcript?.cleanedText != null) TextButton(onClick = { showRaw = !showRaw }) { Text(if (showRaw) "Show cleaned text" else "Show original transcript") }
            } else Text(
                transcript?.errorMessage ?: if (transcript?.status in listOf("queued", "processing")) "Queued or transcribing…" else "Audio saved on this device.",
                color = if (transcript?.errorMessage != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (player.current == item.recording.filePath) {
                CompactPlayer(player, item.recording.filePath, item.recording.durationMs)
            } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedIconButton(onClick = { player.play(item.recording.filePath) }) { Icon(Icons.Outlined.PlayArrow, "Play recording") }
                Text(transcript?.modelId ?: "Saved locally", Modifier.weight(1f),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = Mono),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (transcript?.status == "failed") {
                    Button(onClick = { choosingModel = true }, shape = MaterialTheme.shapes.small,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.inverseSurface)) { Text("Retry") }
                } else if (transcript != null) {
                    RecordingTag(when {
                        transcript.cleanedText != null -> "Cleaned"
                        transcript.status == "complete" -> "Raw"
                        else -> transcript.status.replaceFirstChar { it.uppercase() }
                    })
                }
            }
            if (sorted.size > 1) {
                var menu by remember { mutableStateOf(false) }
                Box { TextButton(onClick = { menu = true }) { Text("Version ${sorted.indexOf(transcript) + 1} of ${sorted.size} ▾") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) { sorted.forEachIndexed { index, version ->
                        DropdownMenuItem(text = { Text("${index + 1} · ${version.modelId} · ${version.status}") }, onClick = { selected = version.id; menu = false; showRaw = false })
                    } }
                }
            }
            if (item.recording.status == "recovered") Text("Recovered after an interruption. Unfinished audio may not be playable.", style = MaterialTheme.typography.bodySmall)
            transcript?.errorMessage?.takeIf { text.isNotBlank() }?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }
    }
    if (deleting) AlertDialog(onDismissRequest = { deleting = false }, title = { Text("Delete recording?") }, text = { Text("This removes the audio and all its transcript versions. Usage totals are retained.") }, confirmButton = { TextButton(onClick = { deleting = false; delete() }) { Text("Delete") } }, dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } })
    if (choosingModel) AlertDialog(onDismissRequest = { choosingModel = false }, title = { Text("Create a new version") }, text = { Column {
        Text("The audio will be sent to the selected provider. Existing transcripts are kept.")
        ModelPicker("Transcription model", selectedModel, models) { selectedModel = it }
    } }, confirmButton = { TextButton(onClick = { choosingModel = false; retranscribe(selectedModel) }, enabled = selectedModel.isNotBlank()) { Text("Transcribe") } }, dismissButton = { TextButton(onClick = { choosingModel = false }) { Text("Cancel") } })
}

@Composable
private fun RecordingTag(label: String) {
    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.background) {
        Text(label, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable private fun CompactPlayer(player: AudioPlaybackManager, path: String, durationMs: Long) {
    var position by remember(path) { mutableLongStateOf(0L) }
    var scrubbing by remember(path) { mutableStateOf(false) }
    LaunchedEffect(player, path) {
        while (true) {
            if (!scrubbing) position = player.position
            delay(250)
        }
    }
    val duration = durationMs.coerceAtLeast(0L)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        FilledIconButton(onClick = { player.play(path) }, colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.inverseSurface)) {
            Icon(if (player.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, if (player.isPlaying) "Pause recording" else "Play recording")
        }
        Text(formatPlaybackTime(position.coerceIn(0, duration)), style = MaterialTheme.typography.labelSmall.copy(fontFamily = Mono), modifier = Modifier.padding(start = 8.dp))
        Slider(
            value = if (duration > 0) position.coerceIn(0, duration).toFloat() / duration else 0f,
            onValueChange = { scrubbing = true; position = (it * duration).toLong() },
            onValueChangeFinished = { player.seekTo(position); scrubbing = false },
            enabled = duration > 0,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
        )
        Text(formatPlaybackTime(duration), style = MaterialTheme.typography.labelSmall.copy(fontFamily = Mono))
        IconButton(onClick = { player.stop() }) { Icon(Icons.Outlined.Close, "Close player") }
    }
}

private fun formatPlaybackTime(milliseconds: Long): String {
    val seconds = milliseconds / 1000
    return "%d:%02d".format(java.util.Locale.ROOT, seconds / 60, seconds % 60)
}
