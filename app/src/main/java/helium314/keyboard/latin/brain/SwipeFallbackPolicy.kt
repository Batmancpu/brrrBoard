// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.brain

/** Eligibility for the bundled English/QWERTY decoder and optional Google fallback. */
internal object SwipeFallbackPolicy {
    fun isEligible(
        batchMode: Boolean,
        tailBatch: Boolean,
        activeGroupCount: Int,
        primaryLanguage: String?
    ): Boolean = batchMode && tailBatch && activeGroupCount > 0 && primaryLanguage == "en"

    fun shouldAttemptGoogleFallback(
        googleSelected: Boolean,
        nativeMainCandidateCount: Int
    ): Boolean = googleSelected && nativeMainCandidateCount <= 0
}