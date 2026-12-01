// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.dictionary

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SwipeLexiconPolicyTest {
    private val romanHindi = Locale.forLanguageTag("hi-Latn")
    private val englishAssets = listOf("main_en-GB.dict", "main_en-US.dict")

    @Test fun defaultRomanHindiHasAnActualBundledMainDictionary() {
        assertEquals("main_en-US.dict", SwipeLexiconPolicy.selectAsset(romanHindi, Dictionary.TYPE_MAIN, englishAssets))
        assertEquals("main_en-GB.dict", SwipeLexiconPolicy.selectAsset(romanHindi, Dictionary.TYPE_MAIN, listOf("main_en-GB.dict")))
    }

    @Test fun matchingDictionaryWinsAndOtherScriptsAreNotRemapped() {
        assertEquals("main_hi-Latn.dict", SwipeLexiconPolicy.selectAsset(romanHindi, Dictionary.TYPE_MAIN, englishAssets + "main_hi-Latn.dict"))
        assertEquals("main_en-GB.dict", SwipeLexiconPolicy.selectAsset(Locale.UK, Dictionary.TYPE_MAIN, englishAssets))
        assertNull(SwipeLexiconPolicy.selectAsset(Locale.forLanguageTag("hi-Deva"), Dictionary.TYPE_MAIN, englishAssets))
        assertNull(SwipeLexiconPolicy.selectAsset(Locale.FRENCH, Dictionary.TYPE_MAIN, englishAssets))
        assertNull(SwipeLexiconPolicy.selectAsset(romanHindi, Dictionary.TYPE_EMOJI, listOf("emoji_en-US.dict")))
    }
}
