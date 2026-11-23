package com.notedown

import android.app.UiAutomation
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.notedown.data.SettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScratchpadTest {
    @Test fun editsUndoAndRedoAndDraftSurvivesReopening() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val automation = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val settings = SettingsRepository(instrumentation.targetContext)
        val previousDraft = runBlocking { settings.scratchpadDraft.first() }
        val initial = "Test draft"
        val changed = "Test draft with an edit"
        fun find(node: AccessibilityNodeInfo?, matches: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
            if (node == null) return null
            if (node.isVisibleToUser && matches(node)) return node
            for (index in 0 until node.childCount) find(node.getChild(index), matches)?.let { return it }
            return null
        }
        fun await(label: String, matches: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo {
            val deadline = SystemClock.uptimeMillis() + 5000
            while (SystemClock.uptimeMillis() < deadline) {
                if (android.os.Build.VERSION.SDK_INT >= 33) automation.clearCache()
                find(automation.rootInActiveWindow, matches)?.let { return it }
                SystemClock.sleep(100)
            }
            throw AssertionError("Scratchpad control did not reach the expected state: $label")
        }
        fun click(label: String) {
            var node: AccessibilityNodeInfo? = await(label) { it.text?.toString() == label || it.contentDescription?.toString() == label }
            while (node != null && !node.isClickable) node = node.parent
            assertTrue(node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true)
        }
        fun awaitDraft(text: String): AccessibilityNodeInfo {
            val field = await("draft text") { it.isEditable && it.text?.toString() == text }
            runBlocking { withTimeout(5000) { settings.scratchpadDraft.first { it == text } } }
            return field
        }
        try {
            runBlocking { settings.saveScratchpadDraft(initial) }
            ActivityScenario.launch(MainActivity::class.java).use {
                click("Scratchpad")
                assertTrue(awaitDraft(initial).performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, changed)
                }))
                awaitDraft(changed)
                click("Undo")
                awaitDraft(initial)
                click("Redo")
                awaitDraft(changed)
            }
            ActivityScenario.launch(MainActivity::class.java).use {
                click("Scratchpad")
                awaitDraft(changed)
            }
        } finally {
            runBlocking { settings.saveScratchpadDraft(previousDraft) }
        }
    }
}
