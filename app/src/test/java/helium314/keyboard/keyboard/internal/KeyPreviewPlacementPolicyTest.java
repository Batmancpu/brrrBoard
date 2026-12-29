// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.internal;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public final class KeyPreviewPlacementPolicyTest {
    @Test public void keepsPreferredAboveKeyPositionWhenItFits() {
        assertEquals(24, KeyPreviewPlacementPolicy.resolveVerticalTop(24, 78, 42, 48, 240, 6));
    }

    @Test public void movesTopRowPreviewBelowPressedKeyWhenTopWouldClip() {
        assertEquals(56, KeyPreviewPlacementPolicy.resolveVerticalTop(-30, 8, 42, 48, 240, 6));
    }

    @Test public void clampsBottomClippingToLastLegalTop() {
        assertEquals(152, KeyPreviewPlacementPolicy.resolveVerticalTop(170, 110, 42, 48, 200, 6));
    }

    @Test public void clampsOversizedPreviewToNonNegativeTop() {
        assertEquals(0, KeyPreviewPlacementPolicy.resolveVerticalTop(-40, 5, 20, 240, 180, 6));
    }

    @Test public void handlesUnavailableContainerWithoutNegativeCoordinates() {
        assertEquals(0, KeyPreviewPlacementPolicy.resolveVerticalTop(-8, 4, 30, 40, 0, 6));
    }

    @Test public void keepsTopRowPreviewAboveKeyWhenSuggestionStripExists() {
        assertEquals(0, KeyPreviewPlacementPolicy.resolveVerticalTop(-6, 48, 52, 48, 280, 6));
    }
}
