// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.inputlogic

import org.junit.Assert.*
import org.junit.Test

class DraftFixPolicyTest {
    @Test fun mechanicalAndReviewedChanges() {
        val mechanical = DraftFixPolicy.propose("Hello  there , friend.")!!
        assertEquals("Hello there, friend.", mechanical.text)
        assertFalse(mechanical.needsReview)
        val grammar = DraftFixPolicy.propose("They is ready.")!!
        assertEquals("They are ready.", grammar.text)
        assertTrue(grammar.needsReview)
        assertEquals("We are ready.", DraftFixPolicy.propose("We are ready")!!.text)
        assertTrue(DraftFixPolicy.propose("We are ready")!!.needsReview)
        assertNull(DraftFixPolicy.propose(grammar.text))
        assertNull(DraftFixPolicy.propose(mechanical.text))
    }

    @Test fun structuredOrUncertainTextIsPreserved() {
        for (text in listOf("https://example.com  test", "a@b.com  test", "UPI  123",
            "kal  milte hain", "They is not ready.", "a   b", "a\\nb", "a = b",
            "hello  🙂", "x".repeat(2049))) {
            assertNull(text, DraftFixPolicy.propose(text))
        }
    }
}
