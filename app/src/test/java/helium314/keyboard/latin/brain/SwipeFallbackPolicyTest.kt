// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.brain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeFallbackPolicyTest {
    @Test fun englishTailSwipeAllowsFallbackWithMultipleActiveDictionaries() {
        assertTrue(SwipeFallbackPolicy.isEligible(true, true, 2, "en"))
    }

    @Test fun nonEnglishNonTailAndMissingDictionariesStayOnExistingPath() {
        assertFalse(SwipeFallbackPolicy.isEligible(true, true, 0, "en"))
        assertFalse(SwipeFallbackPolicy.isEligible(true, false, 1, "en"))
        assertFalse(SwipeFallbackPolicy.isEligible(false, true, 1, "en"))
        assertFalse(SwipeFallbackPolicy.isEligible(true, true, 1, "hi"))
    }

    @Test fun googleFallbackRunsOnlyWhenNativeMainResultsAreEmpty() {
        assertTrue(SwipeFallbackPolicy.shouldAttemptGoogleFallback(true, 0))
        assertFalse(SwipeFallbackPolicy.shouldAttemptGoogleFallback(true, 1))
        assertFalse(SwipeFallbackPolicy.shouldAttemptGoogleFallback(false, 0))
    }
}