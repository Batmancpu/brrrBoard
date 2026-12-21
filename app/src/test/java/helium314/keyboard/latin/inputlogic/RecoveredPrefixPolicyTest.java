// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.inputlogic;

import org.junit.Test;
import static org.junit.Assert.*;

public class RecoveredPrefixPolicyTest {
    @Test public void acceptsOnlyCompleteOrdinaryBoundaries() {
        assertTrue(RecoveredPrefixPolicy.knownBoundary("hello", "hello", 5));
        assertTrue(RecoveredPrefixPolicy.knownBoundary("hello", " hello", 12));
        assertFalse(RecoveredPrefixPolicy.knownBoundary("hello", "hello", 12));
        for (String left : new String[]{"@hello", ".hello", "/hello", "_hello", "xhello"})
            assertFalse(RecoveredPrefixPolicy.knownBoundary("hello", left, 12));
        assertFalse(RecoveredPrefixPolicy.knownBoundary("hello", null, 5));
    }
    @Test public void unicodeAndStructuredTokens() {
        assertTrue(RecoveredPrefixPolicy.validToken("don't"));
        assertTrue(RecoveredPrefixPolicy.validToken("namaste"));
        assertTrue(RecoveredPrefixPolicy.validToken("e\u0301cole"));
        assertTrue(RecoveredPrefixPolicy.validToken("\uD801\uDC00word"));
        for (String word : new String[]{"", "\u0301abc", "abc@def", "a/b", "a_1", "abc\uD801", "x".repeat(40)})
            assertFalse(RecoveredPrefixPolicy.validToken(word));
    }
}
