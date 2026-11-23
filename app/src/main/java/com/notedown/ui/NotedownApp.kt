package com.notedown.ui

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.notedown.accessibility.NotedownAccessibilityService
import com.notedown.audio.AudioPlaybackManager
import com.notedown.domain.DictationState
import com.notedown.data.RecordingWithTranscripts

@Composable fun NotedownApp(vm: AppViewModel) {
    var destination by rememberSaveable { mutableStateOf(AppTab.Recordings) }
    val message by vm.message.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val scratchpad: ScratchpadViewModel = viewModel()
    val state by vm.sessions.state.collectAsStateWithLifecycle()
    val capture by scratchpad.capture.collectAsStateWithLifecycle()
    val capturing = destination == AppTab.Scratchpad && capture != null &&
        capture?.token == vm.sessions.scratchpadCapture && state is DictationState.Recording
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val player = remember { AudioPlaybackManager(context) }
    DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it); vm.message.value = null }
    }
    Scaffold(
        modifier = Modifier.imePadding(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = { if (!capturing) DictationNavigationBar(destination) { destination = it } }
    ) { padding ->
        val content = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)
        when (destination) {
            AppTab.Recordings -> RecordingsScreen(vm, history, player, { destination = AppTab.Settings }, content)
            AppTab.Scratchpad -> ScratchpadScreen(scratchpad, vm, { destination = AppTab.Settings }, content)
            AppTab.Settings -> SettingsScreen(vm, content)
        }
    }
}

@Composable
internal fun ScreenHeading(title: String, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 20.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
        trailing()
    }
}

@Composable
private fun RecordingsScreen(vm: AppViewModel, history: List<RecordingWithTranscripts>, player: AudioPlaybackManager,
    configure: () -> Unit, modifier: Modifier) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val hasKey by vm.hasKey.collectAsStateWithLifecycle()
    val models by vm.modelRepository.models.collectAsStateWithLifecycle()
    Column(modifier) {
        ScreenHeading("Recordings") {
            Text("${history.size} saved", Modifier.padding(end = 8.dp),
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { SetupCard(hasKey && settings.model.isNotBlank(), configure) }
            if (history.isEmpty()) item {
                val outline = MaterialTheme.colorScheme.outlineVariant
                Column(
                    Modifier.fillMaxWidth().heightIn(min = 156.dp).drawBehind {
                        drawRoundRect(outline, cornerRadius = CornerRadius(20.dp.toPx()),
                            style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))))
                    }.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
                ) {
                    Icon(Icons.Outlined.GraphicEq, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.outline)
                    Text("Make room for a thought", style = MaterialTheme.typography.titleLarge)
                    Text("Dictate in Scratchpad or tap the floating mic above a keyboard. Your recordings and transcript versions appear here.",
                        color = MaterialTheme.colorScheme.secondary)
                }
            }
            items(history, key = { it.recording.id }) { item ->
                RecordingCard(item, settings.model, models["transcription"].orEmpty(), player,
                    { model -> vm.transcribe(item.recording.id, model) },
                    { if (player.current == item.recording.filePath) player.stop(); vm.delete(item.recording.id) })
            }
        }
    }
}

@Composable private fun SetupCard(configured: Boolean, configure: () -> Unit) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refresh++ }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val hasMic = remember(refresh) { context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED }
    val accessibility = remember(refresh) {
        val component = ComponentName(context, NotedownAccessibilityService::class.java)
        AndroidSettings.Secure.getString(context.contentResolver, AndroidSettings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?.split(':')?.any { ComponentName.unflattenFromString(it) == component } == true
    }
    val hasNotifications = remember(refresh) {
        Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    if (configured && hasMic && accessibility) return
    val colors = MaterialTheme.colorScheme
    NotedownCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Set up dictation", style = MaterialTheme.typography.titleLarge)
            SetupStep(1, "API key & model", configured, "Connect OpenRouter to transcribe recordings.", "Open Settings", configure)
            HorizontalDivider()
            SetupStep(2, "Microphone", hasMic, "Records only when you tap the mic.", "Allow microphone") {
                mic.launch(Manifest.permission.RECORD_AUDIO)
            }
            HorizontalDivider()
            SetupStep(3, "Accessibility", accessibility, "Lets Notedown detect the keyboard and insert text in other apps. Password fields are excluded.", "Open accessibility settings") {
                context.startActivity(Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            if (Build.VERSION.SDK_INT >= 33 && !hasNotifications) {
                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Recording notifications (optional)", Modifier.weight(1f))
                    TextButton(onClick = { notifications.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text("Allow") }
                }
            }
            Text("Audio goes directly to OpenRouter and its model provider when you stop. Check their data policies before dictating sensitive information.",
                Modifier.fillMaxWidth().background(colors.background, RoundedCornerShape(10.dp)).padding(12.dp),
                style = MaterialTheme.typography.bodySmall, color = colors.secondary)
        }
    }
}

@Composable
private fun SetupStep(number: Int, title: String, complete: Boolean, description: String, button: String, action: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier.size(28.dp).border(BorderStroke(1.dp, colors.outlineVariant), CircleShape)
                .background(if (complete) colors.inverseSurface else colors.surface, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (complete) Icon(Icons.Outlined.Check, "Complete", Modifier.size(16.dp), tint = colors.inverseOnSurface)
            else Text(number.toString(), style = MaterialTheme.typography.labelSmall.copy(fontFamily = Mono))
        }
        Column(Modifier.weight(1f).padding(top = 3.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (!complete) {
                Text(description, style = MaterialTheme.typography.bodySmall, color = colors.secondary)
                OutlinedButton(onClick = action, shape = MaterialTheme.shapes.small) { Text(button, color = colors.onSurface) }
            }
        }
    }
}
