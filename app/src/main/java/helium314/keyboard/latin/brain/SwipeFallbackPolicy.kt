// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.brain

import helium314.keyboard.latin.dictionary.SwipeLexiconPolicy
import java.util.Locale

/** Eligibility for the bundled English/QWERTY decoder and Roman-Hindi Latin layout. */
internal object SwipeFallbackPolicy {
    fun isEligible(
        batchMode: Boolean,
        tailBatch: Boolean,
        activeGroupCount: Int,
        primaryLocale: Locale?
    ): Boolean = batchMode && tailBatch && activeGroupCount > 0 && SwipeLexiconPolicy.supportsFuto(primaryLocale)

    fun shouldAttemptGoogleFallback(
        googleSelected: Boolean,
        nativeMainCandidateCount: Int
    ): Boolean = googleSelected && nativeMainCandidateCount <= 0
}