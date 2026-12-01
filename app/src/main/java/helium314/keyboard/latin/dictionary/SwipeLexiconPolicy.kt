// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.dictionary

import helium314.keyboard.latin.common.LocaleUtils
import helium314.keyboard.latin.utils.DictionaryInfoUtils
import java.util.Locale

/** The Roman-Hindi keyboard uses the same Latin QWERTY letters as English.
 * Prefer an actual matching lexicon; only use bundled English when none exists.
 * Never map Devanagari or unrelated languages to English.
 */
internal object SwipeLexiconPolicy {
    fun isRomanHindi(locale: Locale?): Boolean =
        locale?.language == "hi" && locale.script == "Latn"

    fun supportsFuto(locale: Locale?): Boolean =
        locale?.language == "en" || isRomanHindi(locale)

    fun selectAsset(locale: Locale, type: String, names: Collection<String>): String? {
        val exact = LocaleUtils.getBestMatch(locale, names) {
            DictionaryInfoUtils.extractLocaleFromAssetsDictionaryFile(it)
        }
        if (exact != null) return exact
        if (!isRomanHindi(locale) || type != Dictionary.TYPE_MAIN) return null
        // Explicit deterministic US fallback; UK is still a valid alternative.
        return names.firstOrNull { it == "main_en-US.dict" }
            ?: names.firstOrNull { it == "main_en-GB.dict" }
    }
}
