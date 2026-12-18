// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.brain;

import org.junit.Test;
import static org.junit.Assert.*;

public class BrainDecisionPolicyTest {
    @Test public void permissionsAreIndependentAndPrivateWorkFailsClosed() {
        for (int bits = 0; bits < 128; bits++) {
            boolean show = (bits & 1) != 0, eligible = (bits & 2) != 0;
            boolean transientAllowed = (bits & 4) != 0, personal = (bits & 8) != 0;
            boolean auto = (bits & 16) != 0, emoji = (bits & 32) != 0;
            boolean provider = (bits & 64) != 0;
            var r = BrainDecisionPolicy.evaluate(show, eligible, transientAllowed, personal, auto, emoji, provider);
            assertEquals(show && !provider, r.ordinary);
            boolean context = show && !provider && eligible && transientAllowed;
            assertEquals(context, r.context);
            assertEquals(context && personal, r.personalize);
            assertEquals(context && auto, r.correct);
            assertEquals(context && emoji, r.emoji);
            assertEquals(context, r.recall);
            assertEquals(context, r.explicitFix);
        }
    }
}
