package com.notedown

import android.Manifest
import android.app.UiAutomation
import android.content.ComponentName
import android.content.Intent
import android.graphics.Rect
import android.view.InputDevice
import android.view.MotionEvent
import android.view.Gravity
import android.view.WindowManager
import com.notedown.data.SettingsRepository
import com.notedown.data.CleanupProfile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.notedown.audio.RecordingService
import com.notedown.ui.CaptureActivity
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OverlayReturnTest {
    @Test fun draggedMicrophoneRemembersPositionAndReturnsToOriginalEditor() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val repository = SettingsRepository(context)
        val originalPosition = runBlocking { repository.settings.first() }
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        val automation = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        automation.serviceInfo = automation.serviceInfo.apply {
            flags = flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).bufferedReader().use { it.readText().trim() }
        val originalServices = shell("settings get secure enabled_accessibility_services").takeUnless { it == "null" }.orEmpty()
        val originallyEnabled = shell("settings get secure accessibility_enabled")
        val service = ComponentName(context, com.notedown.accessibility.NotedownAccessibilityService::class.java).flattenToString()
        val services = (originalServices.split(':').filter { it.isNotBlank() } + service).distinct().joinToString(":")
        fun await(description: String, timeout: Long = 10000, condition: () -> Boolean) {
            val deadline = SystemClock.uptimeMillis() + timeout
            while (SystemClock.uptimeMillis() < deadline) {
                if (condition()) return
                SystemClock.sleep(100)
            }
            fail("Timed out: $description; windows=" + automation.windows.joinToString { "type=${it.type} active=${it.isActive} focused=${it.isFocused} pkg=${it.root?.packageName} input=${it.root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.isEditable}" })
        }
        fun find(node: AccessibilityNodeInfo?, description: String): AccessibilityNodeInfo? {
            if (node == null) return null
            if (node.contentDescription?.toString() == description) return node
            for (i in 0 until node.childCount) find(node.getChild(i), description)?.let { return it }
            return null
        }
        fun overlayButton(description: String): AccessibilityNodeInfo? = automation.windows
            .filter { it.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }
            .firstNotNullOfOrNull { find(it.root, description) }
        val startupWindow = AtomicReference<WindowManager.LayoutParams>()
        val captureLifecycle = ActivityLifecycleCallback { activity, stage ->
            if (activity is CaptureActivity && stage == Stage.RESUMED) {
                startupWindow.set(WindowManager.LayoutParams().apply { copyFrom(activity.window.attributes) })
            }
        }
        instrumentation.runOnMainSync {
            ActivityLifecycleMonitorRegistry.getInstance().addLifecycleCallback(captureLifecycle)
        }
        try {
            runBlocking {
                repository.saveProfile(CleanupProfile("overlay-shortcut-test", "Shortcut test"))
                repository.moveProfile("overlay-shortcut-test", -originalPosition.cleanupProfiles.size)
                repository.saveProfile(CleanupProfile("overlay-more-test", "More test", shortcut = false))
            }
            automation.grantRuntimePermission(context.packageName, Manifest.permission.RECORD_AUDIO)
            shell("settings put secure enabled_accessibility_services $services")
            shell("settings put secure accessibility_enabled 1")
            // The same path as onboarding: system Settings is above MainActivity in its task.
            scenario.onActivity { it.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            await("accessibility settings") { automation.rootInActiveWindow?.packageName?.toString() == "com.android.settings" }
            val editorComponent = "${instrumentation.context.packageName}/com.notedown.fixture.EditorActivity"
            shell("am start -W -n $editorComponent -f 0x10008000")
            await("Notedown microphone over external editor") { overlayButton("Start voice dictation") != null }
            // Real pointer movement must move/dock the window without starting capture.
            SystemClock.sleep(1000) // Let the IME finish animating before injecting a pointer gesture.
            val initial = Rect().also { checkNotNull(overlayButton("Start voice dictation")).getBoundsInScreen(it) }
            val screenWidth = context.resources.displayMetrics.widthPixels
            val targetX = if (initial.centerX() > screenWidth / 2) 50f else screenWidth - 50f
            val targetY = (initial.centerY() - 160).coerceAtLeast(120).toFloat()
            val downTime = SystemClock.uptimeMillis()
            fun pointer(action: Int, x: Float, y: Float) {
                val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                try { assertTrue(automation.injectInputEvent(event, true)) } finally { event.recycle() }
            }
            pointer(MotionEvent.ACTION_DOWN, initial.exactCenterX(), initial.exactCenterY())
            for (step in 1..12) {
                SystemClock.sleep(20)
                val fraction = step / 12f
                pointer(MotionEvent.ACTION_MOVE, initial.centerX() + (targetX - initial.centerX()) * fraction,
                    initial.centerY() + (targetY - initial.centerY()) * fraction)
            }
            pointer(MotionEvent.ACTION_UP, targetX, targetY)
            await("dragged microphone remains idle on opposite edge from $initial (screen width $screenWidth)") {
                overlayButton("Start voice dictation")?.let {
                    val bounds = Rect().also(it::getBoundsInScreen)
                    (bounds.centerX() < screenWidth / 2) != (initial.centerX() < screenWidth / 2)
                } == true
            }
            val savedPosition = runBlocking {
                withTimeout(10000) {
                    repository.settings.first { it.overlayVerticalFraction != null && it.left == (targetX < screenWidth / 2) }
                }
            }
            assertNotNull(savedPosition.overlayVerticalFraction)
            assertNull("Dragging must not start recording", overlayButton("Stop without cleanup"))
            SystemClock.sleep(500) // Wait for the edge snap to reach WindowManager/accessibility.
            val movedBounds = Rect().also { checkNotNull(overlayButton("Start voice dictation")).getBoundsInScreen(it) }
            // Hide and recreate the overlay by closing/reopening the IME.
            shell("input keyevent KEYCODE_BACK")
            await("microphone hidden with keyboard") { overlayButton("Start voice dictation") == null }
            automation.rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            var restoredBounds: Rect? = null
            try {
                await("microphone restored at remembered position") {
                    overlayButton("Start voice dictation")?.let {
                        val bounds = Rect().also(it::getBoundsInScreen)
                        restoredBounds = bounds
                        kotlin.math.abs(bounds.centerX() - movedBounds.centerX()) <= 2 &&
                            kotlin.math.abs(bounds.centerY() - movedBounds.centerY()) <= 2
                    } == true
                }
            } catch (e: AssertionError) {
                throw AssertionError("Expected $movedBounds, restored $restoredBounds; saved left=${savedPosition.left}, fraction=${savedPosition.overlayVerticalFraction}", e)
            }
            fun editorImeStatus(): AccessibilityNodeInfo? = automation.windows
                .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.root?.packageName?.toString() == instrumentation.context.packageName }
                .firstNotNullOfOrNull { find(it.root, "editor-ime-hide-count") }
            // Ignore the intentional keyboard close/reopen above, then observe
            // inset transitions in the editor throughout the capture handoff.
            SystemClock.sleep(500)
            assertTrue("Observer must detect the intentional keyboard hide above",
                checkNotNull(editorImeStatus()).text.toString().toInt() > 0)
            assertTrue(checkNotNull(editorImeStatus()).performAction(AccessibilityNodeInfo.ACTION_CLICK))
            val button = checkNotNull(overlayButton("Start voice dictation"))
            assertTrue("Microphone click should be accepted", button.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            await("recording controls after one microphone tap") { overlayButton("Stop without cleanup") != null }
            val startup = checkNotNull(startupWindow.get())
            val anchor = checkNotNull(restoredBounds)
            assertEquals("Startup must use a chip instead of the bottom dialog", Gravity.TOP or Gravity.LEFT, startup.gravity)
            assertTrue("Startup chip must have a compact fixed width", startup.width in 1..(200 * context.resources.displayMetrics.density).toInt())
            assertEquals("Startup chip must remain at the microphone height", anchor.top, startup.y)
            assertTrue("Startup chip must stay on-screen", startup.x >= 0 && startup.x + startup.width <= screenWidth)
            assertEquals("Startup must not dim the editor", 0, startup.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            assertEquals("Startup must not animate a dialog", 0, startup.windowAnimations)
            assertTrue("Startup must leave input focus with the editor", startup.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
            await("original editor restored instead of accessibility settings") {
                automation.windows.any { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isActive && it.root?.packageName?.toString() == instrumentation.context.packageName }
            }
            assertTrue("Recording should still be running", overlayButton("Stop without cleanup") != null)
            assertNull("Profiles start hidden", overlayButton("Stop and apply Shortcut test"))
            val recordingPill = Rect().also { checkNotNull(overlayButton("Recording controls")).getBoundsInScreen(it) }
            val cancelPill = Rect().also { checkNotNull(overlayButton("Cancel")).getBoundsInScreen(it) }
            val timePill = Rect().also { checkNotNull(overlayButton("Elapsed recording time")).getBoundsInScreen(it) }
            val menuPill = Rect().also { checkNotNull(overlayButton("Show cleanup profiles")).getBoundsInScreen(it) }
            val finishPill = Rect().also { checkNotNull(overlayButton("Stop without cleanup")).getBoundsInScreen(it) }
            val ordered = listOf(cancelPill, timePill, menuPill, finishPill)
            assertTrue("Cancel, timer, menu and stop have separate touch targets in order",
                ordered.zipWithNext().all { (left, right) -> left.right < right.left })
            assertTrue("All four controls share the recording pill and row",
                ordered.all { recordingPill.contains(it) && it.top == timePill.top && it.bottom == timePill.bottom })
            assertTrue("The timer is wider than the icon buttons", timePill.width() > cancelPill.width())
            assertTrue(checkNotNull(overlayButton("Show cleanup profiles")).performAction(AccessibilityNodeInfo.ACTION_CLICK))
            await("show shortcut") { overlayButton("Stop and apply Shortcut test") != null }
            assertNotNull("Opening menu keeps recording", overlayButton("Stop without cleanup"))
            val collapse = Rect().also { checkNotNull(overlayButton("Hide cleanup profiles")).getBoundsInScreen(it) }
            val expandedRecordingPill = Rect().also { checkNotNull(overlayButton("Recording controls")).getBoundsInScreen(it) }
            val profilePill = Rect().also { checkNotNull(overlayButton("Stop and apply Shortcut test")).getBoundsInScreen(it) }
            assertTrue("The collapse button stays in the same position within the recording pill",
                expandedRecordingPill.contains(collapse) &&
                    collapse.left - expandedRecordingPill.left == menuPill.left - recordingPill.left &&
                    collapse.top - expandedRecordingPill.top == menuPill.top - recordingPill.top)
            assertTrue("Expanded panel aligns beneath the recording pill",
                kotlin.math.abs(expandedRecordingPill.centerX() - profilePill.centerX()) <= 1)
            assertTrue("Cleanup rows appear beneath the recording pill", profilePill.top >= expandedRecordingPill.bottom)
            assertNull(overlayButton("Stop and apply More test"))
            assertTrue(checkNotNull(overlayButton("More…")).performAction(AccessibilityNodeInfo.ACTION_CLICK))
            await("other profiles in More") { overlayButton("Stop and apply More test") != null }
            assertNotNull("Opening More must not stop recording", overlayButton("Stop without cleanup"))
            assertTrue("More keeps editor input focus", automation.windows.any {
                it.type == AccessibilityWindowInfo.TYPE_APPLICATION &&
                    it.root?.packageName?.toString() == instrumentation.context.packageName &&
                    it.root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.isEditable == true
            })
            assertTrue(checkNotNull(overlayButton("Back to shortcuts")).performAction(AccessibilityNodeInfo.ACTION_CLICK))
            await("shortcut profiles restored") { overlayButton("Stop and apply Shortcut test") != null }
            SystemClock.sleep(1000) // Include any delayed hide/show animation after returning.
            assertTrue("Keyboard should remain visible during recording", automation.windows.any {
                it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD
            })
            assertEquals("Capture must not hide and reopen the editor keyboard", "0", editorImeStatus()?.text?.toString())
            val controls = Rect().also { bounds ->
                automation.windows.first { it.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }.getBoundsInScreen(bounds)
            }
            assertTrue("Expanded controls should stay on-screen: $controls", controls.left >= 0 && controls.top >= 0 &&
                controls.right <= screenWidth && controls.bottom <= context.resources.displayMetrics.heightPixels)
            assertTrue(checkNotNull(overlayButton("Hide cleanup profiles")).performAction(AccessibilityNodeInfo.ACTION_CLICK))
            await("profiles hidden while recording") {
                overlayButton("Show cleanup profiles") != null && overlayButton("Stop and apply Shortcut test") == null
            }
            assertNotNull("Closing the menu keeps recording", overlayButton("Stop without cleanup"))
            assertTrue(checkNotNull(overlayButton("Cancel")).performAction(AccessibilityNodeInfo.ACTION_CLICK))
            await("idle after cancelling") { overlayButton("Start voice dictation") != null }
            assertTrue(checkNotNull(overlayButton("Start voice dictation")).performAction(AccessibilityNodeInfo.ACTION_CLICK))
            await("new recording starts collapsed") { overlayButton("Show cleanup profiles") != null }
            assertNull(overlayButton("Stop and apply Shortcut test"))
        } finally {
            instrumentation.runOnMainSync {
                ActivityLifecycleMonitorRegistry.getInstance().removeLifecycleCallback(captureLifecycle)
            }
            runCatching { context.startService(Intent(context, RecordingService::class.java).setAction("cancel")) }
            if (originalServices.isBlank()) shell("settings delete secure enabled_accessibility_services")
            else shell("settings put secure enabled_accessibility_services $originalServices")
            shell("settings put secure accessibility_enabled ${if (originallyEnabled == "1") "1" else "0"}")
            runBlocking {
                repository.deleteProfile("overlay-shortcut-test")
                repository.deleteProfile("overlay-more-test")
                repository.overlayPosition(originalPosition.left, originalPosition.overlayVerticalFraction)
            }
            scenario.close()
        }
    }
}
