// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.brain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class SwipeFallbackPolicyTest {
    @Test fun englishTailSwipeAllowsFallbackWithMultipleActiveDictionaries() {
        assertTrue(SwipeFallbackPolicy.isEligible(true, true, 2, Locale.US))
    }

    @Test fun nonEnglishNonTailAndMissingDictionariesStayOnExistingPath() {
        assertFalse(SwipeFallbackPolicy.isEligible(true, true, 0, Locale.US))
        assertFalse(SwipeFallbackPolicy.isEligible(true, false, 1, Locale.US))
        assertFalse(SwipeFallbackPolicy.isEligible(false, true, 1, Locale.US))
        assertFalse(SwipeFallbackPolicy.isEligible(true, true, 1, Locale.forLanguageTag("hi-IN")))
    }

    @Test fun romanHindiTailSwipeUsesEnglishModelWithoutChangingLanguage() {
        assertTrue(SwipeFallbackPolicy.isEligible(true, true, 1, Locale.forLanguageTag("hi-Latn")))
        assertFalse(SwipeFallbackPolicy.isEligible(true, true, 1, Locale.forLanguageTag("hi-Deva")))
    }

    @Test fun googleFallbackRunsOnlyWhenNativeMainResultsAreEmpty() {
        assertTrue(SwipeFallbackPolicy.shouldAttemptGoogleFallback(true, 0))
        assertFalse(SwipeFallbackPolicy.shouldAttemptGoogleFallback(true, 1))
        assertFalse(SwipeFallbackPolicy.shouldAttemptGoogleFallback(false, 0))
    }
}