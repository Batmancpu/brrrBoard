// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.suggestions

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessoryPriorityPolicyTest {
    @Test fun VR_T11_T12_T13_T14_recoveryOwnsOnlyEligibleCompactSlot() {
        val p = AccessoryPriorityPolicy
        org.junit.Assert.assertEquals(AccessoryPriorityPolicy.CompactOwner.EDITOR,
            p.compactOwner(true, true, false, true, true, true))
        org.junit.Assert.assertEquals(AccessoryPriorityPolicy.CompactOwner.NONE,
            p.compactOwner(true, true, true, true, true, true))
        org.junit.Assert.assertEquals(AccessoryPriorityPolicy.CompactOwner.CLIPBOARD,
            p.compactOwner(true, true, false, true, true, false))
        org.junit.Assert.assertEquals(AccessoryPriorityPolicy.CompactOwner.NONE,
            p.compactOwner(false, true, false, true, true, true))
        org.junit.Assert.assertEquals(AccessoryPriorityPolicy.CompactOwner.NONE,
            p.compactOwner(true, false, false, true, true, true))
    }

    @Test fun ordinaryEmptyRowAndProviderAreIndependentOfDecoderResults() {
        assertTrue(AccessoryPriorityPolicy.showContentRow(false, true, true, false, false, true))
        assertFalse(AccessoryPriorityPolicy.showContentRow(false, true, true, false, false, false))
        assertFalse(AccessoryPriorityPolicy.showContentRow(false, true, false, false, true, true))
        assertTrue(AccessoryPriorityPolicy.showContentRow(true, false, false, true, false, false))
    }

    @Test fun activeProviderOwnsStripAgainstDictionaryAndClipboardRefresh() {
        assertFalse(AccessoryPriorityPolicy.canReplaceVisible(true, AccessoryPriorityPolicy.Incoming.WORDS))
        assertFalse(AccessoryPriorityPolicy.canReplaceVisible(true, AccessoryPriorityPolicy.Incoming.CLIPBOARD))
        assertTrue(AccessoryPriorityPolicy.canReplaceVisible(true, AccessoryPriorityPolicy.Incoming.INLINE_AUTOFILL))
    }

    @Test fun compactSlotHasExactlyOneOwnerAndRespectsExternalContent() {
        val policy = AccessoryPriorityPolicy
        // Exhaust every visibility/width/provider/clipboard/editor combination.
        for (bits in 0..31) {
            val show = bits and 1 != 0
            val fits = bits and 2 != 0
            val external = bits and 4 != 0
            val clip = bits and 8 != 0
            val edit = bits and 16 != 0
            val actual = policy.compactOwner(show, fits, external, clip, edit)
            val expected = when {
                !show || !fits || external -> AccessoryPriorityPolicy.CompactOwner.NONE
                clip -> AccessoryPriorityPolicy.CompactOwner.CLIPBOARD
                edit -> AccessoryPriorityPolicy.CompactOwner.EDITOR
                else -> AccessoryPriorityPolicy.CompactOwner.NONE
            }
            org.junit.Assert.assertEquals(expected, actual)
        }
    }

    @Test fun exactExpiryAndInvalidClockAreRejected() {
        assertTrue(AccessoryPriorityPolicy.actionIsFresh(9_999, 10_000))
        assertFalse(AccessoryPriorityPolicy.actionIsFresh(10_000, 10_000))
        assertFalse(AccessoryPriorityPolicy.actionIsFresh(10_001, 10_000))
        assertFalse(AccessoryPriorityPolicy.actionIsFresh(0, 0))
        assertFalse(AccessoryPriorityPolicy.actionIsFresh(-1, 10_000))
    }

    @Test fun ordinaryCandidatesResumeWhenProviderIsClosed() {
        for (incoming in AccessoryPriorityPolicy.Incoming.entries) {
            assertTrue(AccessoryPriorityPolicy.canReplaceVisible(false, incoming))
        }
    }

    @Test fun nativeInflationIsRevokedByNewResponseEditorHideOrClose() {
        assertTrue(AccessoryPriorityPolicy.renderBelongsToVisibleEditor(true, 9, 9, 4, 4, true))
        assertFalse(AccessoryPriorityPolicy.renderBelongsToVisibleEditor(true, 9, 10, 4, 4, true))
        assertFalse(AccessoryPriorityPolicy.renderBelongsToVisibleEditor(true, 9, 9, 4, 5, true))
        assertFalse(AccessoryPriorityPolicy.renderBelongsToVisibleEditor(true, 9, 9, 4, 4, false))
        assertFalse(AccessoryPriorityPolicy.renderBelongsToVisibleEditor(false, 9, 9, 4, 4, true))
    }

    @Test fun lateResponseAfterEditorChangeOrHideCannotOwnStrip() {
        assertTrue(AccessoryPriorityPolicy.responseBelongsToVisibleEditor(9, 9, true))
        assertFalse(AccessoryPriorityPolicy.responseBelongsToVisibleEditor(9, 10, true))
        assertFalse(AccessoryPriorityPolicy.responseBelongsToVisibleEditor(9, 9, false))
        assertFalse(AccessoryPriorityPolicy.responseBelongsToVisibleEditor(-1, 0, true))
    }
}
