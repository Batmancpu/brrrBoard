// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard;

import static org.junit.Assert.*;
import org.junit.Test;
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode;
import helium314.keyboard.latin.common.Constants;

public class FunctionalModifierGestureTest {
    private FunctionalModifierGesture gesture(int code, boolean alphabet) {
        return new FunctionalModifierGesture(code, 17, alphabet, 8, 50, 50);
    }
    @Test public void spaceRestoresShiftButKeepsModeWithoutText() {
        assertEquals(FunctionalModifierGesture.Outcome.RESTORE_SOURCE,
                gesture(KeyCode.SHIFT, true).releaseOutcome(true, true, true, Constants.CODE_SPACE));
        for (int code : new int[] {KeyCode.SYMBOL_ALPHA, KeyCode.SYMBOL, KeyCode.ALPHA}) {
            assertEquals(FunctionalModifierGesture.Outcome.KEEP_DESTINATION,
                    gesture(code, true).releaseOutcome(true, true, true, Constants.CODE_SPACE));
        }
    }
    @Test public void onlyLivePhysicalReleaseCanCommit() {
        FunctionalModifierGesture g = gesture(KeyCode.SHIFT, true);
        assertEquals(FunctionalModifierGesture.Outcome.COMMIT, g.releaseOutcome(true, true, true, 'A'));
        assertEquals(FunctionalModifierGesture.Outcome.RESTORE_SOURCE, g.releaseOutcome(false, true, true, 'A'));
        assertEquals(FunctionalModifierGesture.Outcome.RESTORE_SOURCE, g.releaseOutcome(true, false, true, 'A'));
        assertEquals(FunctionalModifierGesture.Outcome.RESTORE_SOURCE, g.releaseOutcome(true, true, false, 'A'));
        assertEquals(FunctionalModifierGesture.Outcome.RESTORE_SOURCE, g.releaseOutcome(true, true, true, KeyCode.DELETE));
    }
    @Test public void stationaryAlphabetHoldIsArmedButMovementPermanentlyDisarms() {
        FunctionalModifierGesture g = gesture(KeyCode.SYMBOL_ALPHA, true);
        g.updateTravel(55, 54);
        assertTrue(g.armNumpad());
        assertTrue(g.shouldOpenNumpad());
        g.updateTravel(58, 50);
        assertFalse(g.shouldOpenNumpad());
        g.updateTravel(50, 50);
        assertFalse(g.armNumpad());
        assertFalse(gesture(KeyCode.SYMBOL_ALPHA, false).armNumpad());
        assertFalse(gesture(KeyCode.ALPHA, true).armNumpad());
    }
    @Test public void controlsAndSurrogatesCannotBecomeTextTargets() {
        for (int code : new int[] {0, 10, 32, 0xd800, 0xdfff, KeyCode.DELETE, KeyCode.SHIFT, 0x110000})
            assertFalse(FunctionalModifierGesture.isTextTarget(code));
        assertTrue(FunctionalModifierGesture.isTextTarget(0x1f600));
        assertTrue(FunctionalModifierGesture.isTextTarget(KeyCode.MULTIPLE_CODE_POINTS));
        assertTrue(gesture(KeyCode.SYMBOL,true).armNumpad());
    }
    @Test public void passingSpaceDoesNotSelectUntilRealUp() {
        FunctionalModifierGesture g = gesture(KeyCode.SYMBOL_ALPHA, true);
        g.startDrag();
        assertFalse(g.shouldOpenNumpad());
        assertEquals(FunctionalModifierGesture.Outcome.COMMIT, g.releaseOutcome(true, true, true, '@'));
    }
}
