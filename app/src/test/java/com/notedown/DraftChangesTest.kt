package com.notedown

import com.notedown.ui.applyDraftChanges
import com.notedown.ui.draftChanges
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DraftChangesTest {
    @Test fun independentReplacementsCanBeAcceptedSeparately() {
        val original = "Send the order Tuesday. Confirm with Alex."
        val revised = "Send the order Monday. Confirm with Priya."
        val changes = draftChanges(original, revised)
        assertEquals(2, changes.size)
        assertEquals("Send the order Monday. Confirm with Alex.", applyDraftChanges(original, changes.take(1)))
        assertEquals("Send the order Tuesday. Confirm with Priya.", applyDraftChanges(original, changes.drop(1)))
        assertEquals(revised, applyDraftChanges(original, changes))
    }

    @Test fun insertionsDeletionsAndUnicodeRoundTrip() {
        val examples = listOf(
            "" to "Addition",
            "Removal" to "",
            " αβ. مرحبا 🙂\n  " to "αβ! Bonjour 🙃\n  ",
            "One one one." to "One one.",
            "Keep the prefix. " + "x ".repeat(1100) to "Keep the prefix. " + "y ".repeat(1100)
        )
        for ((original, revised) in examples) {
            assertEquals(revised, applyDraftChanges(original, draftChanges(original, revised)))
        }
        assertTrue(draftChanges("Same.", "Same.").isEmpty())
    }
}
