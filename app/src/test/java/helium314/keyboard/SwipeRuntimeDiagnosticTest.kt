// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import helium314.keyboard.keyboard.internal.GestureEnabler
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeRuntimeDiagnosticTest {
    @Test fun collapsedHeaderDoesNotDisableEligibleSwipeInput() {
        val gate = GestureEnabler()
        gate.setSuggestionHeaderVisible(false)
        assertTrue(GestureEnabler.isGestureAllowed(true, true, true, false))
        assertFalse(GestureEnabler.isGestureAllowed(true, true, true, true))
        assertTrue(gate.diagnosticState().contains("suggestion_header_visible=false"))
    }

    @Test fun runtimeGateSnapshotContainsOnlyBooleanState() {
        val report = GestureEnabler().diagnosticState()
        assertTrue(report.contains("main_dictionary_available="))
        assertTrue(report.contains("effective="))
        assertTrue(report.none { it == '\n' || it == '\r' })
        assertTrue(report.split(' ').all { it.contains('=') })
    }
}
