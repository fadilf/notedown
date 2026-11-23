package com.notedown.audio

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.*
import com.notedown.R
import com.notedown.MainActivity
import com.notedown.domain.*
import com.notedown.data.CleanupProfile
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import javax.inject.Inject

@AndroidEntryPoint class RecordingService : Service() {
    companion object {
        const val EXTRA_INSERT_INTO_FOCUSED_FIELD = "insertIntoFocusedField"
        const val EXTRA_SCRATCHPAD_CAPTURE = "scratchpadCapture"
        const val EXTRA_PROFILE_NAME = "profileName"
        const val EXTRA_PROFILE_MODEL = "profileModel"
        const val EXTRA_PROFILE_PROMPT = "profilePrompt"
    }
    @Inject lateinit var sessions: RecordingSessionManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var limit: Job? = null
    private var finishing = false
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            "stop" -> {
                val profile = intent.getStringExtra(EXTRA_PROFILE_MODEL)?.let { model ->
                    CleanupProfile("selected", intent.getStringExtra(EXTRA_PROFILE_NAME).orEmpty(),
                        intent.getStringExtra(EXTRA_PROFILE_PROMPT).orEmpty(), model)
                }
                // A second tap must not stop this service while the first finish is saving audio.
                if (sessions.state.value is DictationState.Recording) finishCapture { sessions.stop(profile) }
            }
            "cancel" -> if (sessions.state.value is DictationState.Recording || sessions.state.value == DictationState.Starting) {
                finishCapture { sessions.cancel() }
            } else if (!finishing) stopSelf(startId)
            else -> {
                // A duplicate start leaves an active foreground microphone service in place.
                if (sessions.isBusy && sessions.state.value !is DictationState.Processing) return START_NOT_STICKY
                val scratchpad = intent?.getStringExtra(EXTRA_SCRATCHPAD_CAPTURE)
                try {
                    val manager = getSystemService(NotificationManager::class.java)
                    manager.createNotificationChannel(NotificationChannel("recording", "Microphone recording", NotificationManager.IMPORTANCE_LOW))
                    fun action(name: String) = PendingIntent.getService(this, name.hashCode(), Intent(this, RecordingService::class.java).setAction(name), PendingIntent.FLAG_IMMUTABLE)
                    val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
                    val notification = Notification.Builder(this, "recording").setSmallIcon(R.drawable.ic_mic).setContentTitle("Notedown is recording")
                        .setContentText("Stop to save and transcribe, or cancel to discard.").setContentIntent(open).setOngoing(true)
                        .addAction(Notification.Action.Builder(null, "Stop", action("stop")).build())
                        .addAction(Notification.Action.Builder(null, "Cancel", action("cancel")).build()).build()
                    if (Build.VERSION.SDK_INT >= 30) startForeground(10, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
                    else startForeground(10, notification)
                    if (sessions.isBusy) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf(startId)
                        return START_NOT_STICKY
                    }
                    scope.launch {
                        sessions.start(intent?.getBooleanExtra(EXTRA_INSERT_INTO_FOCUSED_FIELD, false) == true, scratchpad)
                        if (sessions.state.value !is DictationState.Recording) { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
                        else { limit?.cancel(); limit = scope.launch { delay(600000); sessions.stop(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() } }
                    }
                } catch (_: RuntimeException) {
                    if (!sessions.isBusy) sessions.startFailed(scratchpad)
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }
    private fun finishCapture(action: suspend () -> Unit) {
        if (finishing) return
        finishing = true
        scope.launch {
            try {
                limit?.cancel()
                action()
            } finally {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }
    override fun onDestroy() {
        limit?.cancel()
        // Recorder cleanup survives this service scope; saved requests belong to WorkManager.
        if (sessions.state.value is DictationState.Recording) CoroutineScope(Dispatchers.Main.immediate).launch { sessions.cancel() }
        scope.cancel(); super.onDestroy()
    }
}
