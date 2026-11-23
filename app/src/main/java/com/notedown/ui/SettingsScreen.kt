package com.notedown.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import java.util.Locale
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.notedown.api.RouterModel
import com.notedown.data.*
import java.math.BigDecimal
import java.util.UUID

@Composable fun SettingsScreen(vm: AppViewModel, modifier: Modifier = Modifier) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val models by vm.modelRepository.models.collectAsStateWithLifecycle()
    val keyPresent by vm.hasKey.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val usage by vm.usage.collectAsStateWithLifecycle()
    var key by remember { mutableStateOf("") }
    var replacingKey by remember { mutableStateOf(false) }
    var deleteAll by remember { mutableStateOf(false) }
    var editingProfile by remember { mutableStateOf<CleanupProfile?>(null) }
    val listState = rememberLazyListState()
    var dragY by remember { mutableStateOf<Float?>(null) }
    var viewport by remember { mutableStateOf(Rect.Zero) }
    val edge = with(LocalDensity.current) { 64.dp.toPx() }
    LaunchedEffect(dragY != null) {
        while (dragY != null) {
            withFrameNanos { }
            val y = dragY ?: break
            val distance = when {
                y < viewport.top + edge -> y - viewport.top - edge
                y > viewport.bottom - edge -> y - viewport.bottom + edge
                else -> 0f
            }
            if (distance != 0f) listState.scrollBy((distance / edge).coerceIn(-1f, 1f) * edge / 6f)
        }
    }
    Column(modifier.fillMaxSize()) {
        ScreenHeading("Settings")
        LazyColumn(Modifier.fillMaxSize().onGloballyPositioned { viewport = it.boundsInRoot() }, state = listState,
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item { SettingsSection("OpenRouter", "Bring your own key. No Notedown account needed.") {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (keyPresent && !replacingKey) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("API key", style = MaterialTheme.typography.titleMedium)
                                Text("Saved · encrypted on device", style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            OutlinedButton(onClick = { replacingKey = true }) { Text("Replace") }
                        }
                    } else {
                        OutlinedTextField(key, { key = it }, label = { Text(if (keyPresent) "Replace API key" else "API key") },
                            singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { vm.key(key); key = ""; replacingKey = false },
                            enabled = !busy && (key.isNotBlank() || keyPresent)) {
                            Text(if (key.isBlank() && keyPresent) "Validate saved key" else "Validate & save")
                        }
                        if (replacingKey) TextButton(onClick = { key = ""; replacingKey = false }) { Text("Cancel") }
                        else if (keyPresent) TextButton(onClick = vm::removeKey) {
                            Text("Remove", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            } }
            item { SettingsSection("Transcription") {
                ModelPicker("Default model", settings.model, models["transcription"].orEmpty()) { vm.text("model", it) }
                HorizontalDivider()
                var language by remember(settings.language) { mutableStateOf(settings.language) }
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Language", style = MaterialTheme.typography.titleMedium)
                        Text("ISO code · blank for auto-detect", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedTextField(language, {
                        language = it.take(2).lowercase(Locale.ROOT)
                        vm.text("language", language)
                    }, singleLine = true, placeholder = { Text("Auto") },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = Mono, textAlign = TextAlign.Center),
                        modifier = Modifier.width(78.dp).semantics { contentDescription = "Language ISO code" })
                }
                HorizontalDivider()
                SettingSwitch("Skip silence", "Trims pauses and compresses uploads. Keeps the original audio.", settings.skipSilence) { vm.flag("skipSilence", it) }
                HorizontalDivider()
                SettingSwitch("WAV compatibility mode", "For WAV-only providers, turn off Skip silence.", settings.wav) { vm.flag("wav", it) }
                HorizontalDivider()
                TextButton(onClick = vm::refresh, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text(if (busy) "Contacting OpenRouter…" else "Refresh available models")
                }
            } }
            item { SettingsSection("Cleanup profiles",
                "Enabled shortcuts appear in the menu while recording. Tap a profile to edit it or drag its handle to reorder."
            ) {
                CleanupProfileList(settings.cleanupProfiles, vm::moveProfile, { editingProfile = it }, vm::profileShortcut) { dragY = it }
                HorizontalDivider()
                TextButton(onClick = { editingProfile = CleanupProfile(UUID.randomUUID().toString(), "") },
                    modifier = Modifier.fillMaxWidth()) { Text("Add profile") }
            } }
            item { SettingsSection("Floating button",
                "Drag the mic to move it. Finished dictation goes into whichever eligible field is focused. Recordings stop at 10 minutes. Uploads are limited to 25 MB."
            ) {
                SettingSwitch("Show above keyboard", "Requires the accessibility service.", settings.overlay) { vm.flag("overlay", it) }
                HorizontalDivider()
                TextButton(onClick = vm::resetOverlayPosition, modifier = Modifier.fillMaxWidth()) { Text("Reset position") }
            } }
            item {
                val actual = usage.mapNotNull { it.costUsd?.toBigDecimalOrNull() }.fold(BigDecimal.ZERO, BigDecimal::add)
                val unknown = usage.count { it.costUsd == null }
                SettingsSection("Usage on this device",
                    "$unknown requests have no reported cost. Totals include deleted recordings and exclude other devices."
                ) {
                    Row(Modifier.height(IntrinsicSize.Min)) {
                        UsageMetric(usage.size.toString(), "successful requests", Modifier.weight(1f))
                        VerticalDivider()
                        UsageMetric("$${actual.toPlainString()}", "reported cost (USD)", Modifier.weight(1f))
                    }
                }
            }
            item { SettingsSection("Local history") {
                Text("Recordings, transcripts, and your Scratchpad draft are stored on this device and removed on uninstall. OpenRouter receives audio for transcription and text for cleanup or Ask AI.",
                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
                HorizontalDivider()
                TextButton(onClick = { deleteAll = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Delete all recordings & transcripts", color = MaterialTheme.colorScheme.error)
                }
            } }
        }
    }
    if (deleteAll) AlertDialog(onDismissRequest = { deleteAll = false }, title = { Text("Delete all history?") }, text = { Text("All recordings and transcript versions will be permanently removed. The usage ledger is retained.") }, confirmButton = { TextButton(onClick = { deleteAll = false; vm.deleteAll() }) { Text("Delete all") } }, dismissButton = { TextButton(onClick = { deleteAll = false }) { Text("Cancel") } })
    editingProfile?.let { profile ->
        CleanupProfileDialog(profile, models["text"].orEmpty(), settings.cleanupProfiles.any { it.id == profile.id },
            { editingProfile = null }, { vm.saveProfile(it); editingProfile = null },
            { vm.deleteProfile(profile.id); editingProfile = null })
    }
}

@Composable private fun CleanupProfileDialog(profile: CleanupProfile, models: List<RouterModel>, existing: Boolean,
    dismiss: () -> Unit, save: (CleanupProfile) -> Unit, delete: () -> Unit) {
    var draft by remember(profile.id) { mutableStateOf(profile) }
    var deleting by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            Modifier.padding(horizontal = 12.dp, vertical = 20.dp).widthIn(max = 520.dp).fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (existing) "Edit profile" else "Add profile", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    if (existing) TextButton(onClick = { deleting = true }) {
                        Text("Delete profile", color = MaterialTheme.colorScheme.error)
                    }
                }
                OutlinedTextField(draft.name, { draft = draft.copy(name = it.take(80)) },
                    label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                CleanupProfileIconPicker(draft.icon) { draft = draft.copy(icon = it) }
                Surface(shape = MaterialTheme.shapes.medium, border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                    ModelPicker("Cleanup model", draft.model, models) { draft = draft.copy(model = it) }
                }
                OutlinedTextField(draft.prompt, { draft = draft.copy(prompt = it.take(3000)) },
                    label = { Text("Instructions") }, minLines = 4, maxLines = 7,
                    supportingText = { Text("${draft.prompt.length} / 3000") }, modifier = Modifier.fillMaxWidth())
                Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.background) {
                    SettingSwitch("Show while recording", "In Scratchpad and floating controls.", draft.shortcut) {
                        draft = draft.copy(shortcut = it)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = dismiss, modifier = Modifier.weight(1f)) { Text("Cancel") }
                    Button(onClick = { save(draft.copy(name = draft.name.trim(), prompt = draft.prompt.trim())) },
                        enabled = draft.name.isNotBlank() && draft.prompt.isNotBlank() && draft.model.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.inverseSurface),
                        modifier = Modifier.weight(1f)) { Text("Save") }
                }
            }
        }
    }
    if (deleting) AlertDialog(onDismissRequest = { deleting = false }, title = { Text("Delete profile?") },
        text = { Text("Queued transcriptions keep their saved settings.") },
        confirmButton = { TextButton(onClick = delete) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } })
}
@Composable
private fun SettingsSection(title: String, description: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title.uppercase(Locale.ROOT), Modifier.padding(horizontal = 8.dp),
            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.7.sp), color = colors.onSurfaceVariant)
        NotedownCard(Modifier.fillMaxWidth(), content)
        description?.let {
            Text(it, Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun UsageMetric(value: String, label: String, modifier: Modifier) {
    Column(modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(value, style = MaterialTheme.typography.titleLarge.copy(fontFamily = Mono, fontSize = 20.sp))
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable fun SettingSwitch(title: String, subtitle: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = change).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, onCheckedChange = null, colors = settingsSwitchColors())
    }
}

@Composable
internal fun settingsSwitchColors() = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.inverseSurface)

@Composable fun ModelPicker(label: String, selected: String, models: List<RouterModel>, change: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button) { query = ""; open = true }
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleMedium)
                Text(selected.ifBlank { "Choose a model" }, style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (selected.isNotBlank() && models.isNotEmpty() && models.none { it.id == selected }) {
            Text("Selected model is unavailable in the current catalog. Choose another before dictating.",
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall)
        }
    }
    if (open) ModelPickerDialog(label, selected, models, query, { query = it }, { open = false }) {
        change(it)
        open = false
    }
}
