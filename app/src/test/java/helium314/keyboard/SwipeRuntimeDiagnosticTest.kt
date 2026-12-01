// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import helium314.keyboard.keyboard.emoji.EmojiFooterGlassPlacementPolicy
import helium314.keyboard.keyboard.internal.GestureEnabler
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeRuntimeDiagnosticTest {
    @Test fun runtimeGateSnapshotContainsOnlyBooleanState() {
        val report = GestureEnabler().diagnosticState()
        assertTrue(report.contains("main_dictionary_available="))
        assertTrue(report.contains("effective="))
        assertTrue(report.none { it == '\n' || it == '\r' })
        assertTrue(report.split(' ').all { it.contains('=') })
    }

    @Test fun emojiFooterGlassRemainsOneContinuousLowerSurface() {
        val placement = EmojiFooterGlassPlacementPolicy.calculate(
            bottomRowHeightPx = 48, bleedPx = 8, footerHeightPx = 54
        )
        assertTrue(placement.heightPx - placement.translationYPx == 56f)
        assertTrue(placement.heightPx == 110)
        assertTrue(placement.translationYPx == 54f)
    }
}
