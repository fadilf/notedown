package com.notedown

import android.app.UiAutomation
import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.notedown.ui.AppTab
import com.notedown.ui.DictationNavigationBar
import com.notedown.ui.NotedownTheme
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class DictationNavigationTest {
    @Test fun threeTabsRemainIndependentOnNarrowScreenWithLargeText() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val automation = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val destination = AtomicReference(AppTab.Recordings)
        fun find(node: AccessibilityNodeInfo?, label: String): AccessibilityNodeInfo? {
            if (node == null) return null
            if (node.text?.toString() == label || node.contentDescription?.toString() == label) return node
            for (index in 0 until node.childCount) find(node.getChild(index), label)?.let { return it }
            return null
        }
        fun await(label: String): AccessibilityNodeInfo {
            val deadline = SystemClock.uptimeMillis() + 5000
            while (SystemClock.uptimeMillis() < deadline) {
                if (android.os.Build.VERSION.SDK_INT >= 33) automation.clearCache()
                find(automation.rootInActiveWindow, label)?.let { if (it.isVisibleToUser) return it }
                SystemClock.sleep(100)
            }
            throw AssertionError("Missing navigation action: $label")
        }
        fun click(tab: AppTab) {
            val deadline = SystemClock.uptimeMillis() + 5000
            while (SystemClock.uptimeMillis() < deadline) {
                if (android.os.Build.VERSION.SDK_INT >= 33) automation.clearCache()
                var node = find(automation.rootInActiveWindow, tab.name)
                while (node != null && !node.isClickable) node = node.parent
                if (node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) {
                    instrumentation.waitForIdleSync()
                    assertEquals(tab, destination.get())
                    return
                }
                SystemClock.sleep(100)
            }
            fail("Tab must be clickable: $tab")
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val density = activity.resources.displayMetrics.widthPixels / 320f
                activity.setContent {
                    CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 1.5f)) {
                        NotedownTheme {
                            var selected by remember { mutableStateOf(AppTab.Recordings) }
                            Scaffold(bottomBar = {
                                DictationNavigationBar(selected) { selected = it; destination.set(it) }
                            }) { padding -> Box(Modifier.padding(padding)) { Text("Navigation fixture") } }
                        }
                    }
                }
            }
            await("Navigation fixture")
            val bounds = AppTab.entries.map { tab -> Rect().also { await(tab.name).getBoundsInScreen(it) } }
            val screen = Rect().also { automation.rootInActiveWindow.getBoundsInScreen(it) }
            bounds.forEach { assertTrue("Tab must fit on screen", screen.contains(it)) }
            assertTrue("Tabs must not overlap: $bounds", bounds.zipWithNext().all { (left, right) -> left.right <= right.left + 1 })
            assertTrue("Scratchpad must remain centered: $bounds in $screen", kotlin.math.abs(screen.centerX() - bounds[1].centerX()) <= 2)
            click(AppTab.Settings)
            click(AppTab.Scratchpad)
            click(AppTab.Recordings)
        }
    }
}
