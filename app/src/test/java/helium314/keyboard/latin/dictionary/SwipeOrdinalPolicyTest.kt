// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.dictionary

import helium314.keyboard.latin.NgramContext
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.brain.BrOfflineContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class SwipeOrdinalPolicyTest {
    @Test fun ordinalDecoderResultsCannotBePromotedByScoreComparisons() {
        val source = Dictionary.PhonyDictionary(Dictionary.TYPE_MAIN)
        fun candidate(word: String, score: Int, flags: Int) = SuggestedWordInfo(
            word, "", score, SuggestedWordInfo.KIND_CORRECTION or flags, source,
            SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE,
        )
        val native = arrayListOf(
            candidate("brow", 100, SuggestedWordInfo.KIND_FLAG_ORDINAL_SWIPE),
            candidate("brew", 95, 0),
        )
        assertTrue(native.first().isOrdinalSwipe)
        val model = BrOfflineContext.parse(sequenceOf(BrOfflineContext.VERSION,
            "en\tcold\tbrew\t255", "mix\tmilte\thain\t255"))
        val output = BrOfflineContext.rank(native, NgramContext(NgramContext.WordInfo("cold")),
            Locale.US, "br", prediction = false, swipe = true, pinnedCount = 0,
            isCurrent = { true }, allowNewPrediction = { false }, activeModel = model)
        assertEquals(listOf("brow", "brew"), output.map { it.mWord })
    }
}
