// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin;

import org.junit.Test;
import static org.junit.Assert.*;

public class ContextualSelectAllPolicyTest {
    @Test public void lowerBoundAndIdleObservation() {
        assertFalse(ContextualSelectAllPolicy.shouldOffer(0, 0, 0));
        assertFalse(ContextualSelectAllPolicy.shouldOffer(119, 119, -1));
        assertFalse(ContextualSelectAllPolicy.shouldOffer(120, 120, -1));
        assertFalse(ContextualSelectAllPolicy.shouldOffer(10, 10, 110));
        assertEquals(0, ContextualSelectAllPolicy.probeLength(10, 10));
        assertEquals(0, ContextualSelectAllPolicy.probeLength(120, 120));
        assertFalse(ContextualSelectAllPolicy.shouldOffer(-1, 100, 120));
    }
    @Test public void shortMultilineEditor() {
        assertTrue(ContextualSelectAllPolicy.hasThreeLines("one\ntwo", "\nthree"));
        assertFalse(ContextualSelectAllPolicy.hasThreeLines("one", "\ntwo"));
        assertFalse(ContextualSelectAllPolicy.shouldOffer(7, 7, 6, true));
        assertFalse(ContextualSelectAllPolicy.shouldOffer(0, 20, 0, true));
    }
    @Test public void knownPartialAndEntireSelection() {
        assertFalse(ContextualSelectAllPolicy.shouldOffer(0, 200, 0));
        assertFalse(ContextualSelectAllPolicy.shouldOffer(0, 200, -1));
        assertTrue(ContextualSelectAllPolicy.shouldOffer(0, 200, 1));
        assertTrue(ContextualSelectAllPolicy.shouldOffer(200, 4, -1));
        assertEquals(1, ContextualSelectAllPolicy.probeLength(0, 200));
        assertEquals(0, ContextualSelectAllPolicy.probeLength(4, 200));
    }
}
