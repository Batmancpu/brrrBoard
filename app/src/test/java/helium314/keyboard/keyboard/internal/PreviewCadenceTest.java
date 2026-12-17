// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.internal;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public final class PreviewCadenceTest {
    @Test public void rapidPreviewModeRequiresARealCadenceAndClearsAfterIdle() {
        PreviewCadence cadence = new PreviewCadence();
        assertFalse(cadence.onPress(100));
        assertFalse(cadence.onPress(170));
        assertFalse(cadence.onPress(240));
        assertTrue(cadence.onPress(310));
        assertTrue(cadence.onPress(370));
        assertFalse(cadence.onPress(500));
        assertTrue(cadence.onPress(570));
        assertFalse(cadence.onPress(790));
    }

    @Test public void clockReversalAndEditorBoundaryCannotCarryFastMode() {
        PreviewCadence cadence = new PreviewCadence();
        for (long t : new long[] {100, 180, 260}) assertFalse(cadence.onPress(t));
        assertTrue(cadence.onPress(340));
        assertFalse(cadence.onPress(320));
        cadence.clear();
        assertFalse(cadence.onPress(340));
    }
}
