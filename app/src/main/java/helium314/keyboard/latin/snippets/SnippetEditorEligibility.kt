// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.snippets

import android.text.InputType
import android.view.inputmethod.EditorInfo
import helium314.keyboard.latin.brain.BrContextPolicy

internal object SnippetEditorEligibility {
    private val protectedHint = Regex("(?i)\\b(search|password|username|user name|login|credit card|security code|card number|cvv|cvc|otp|verification code|passcode|pin)\\b")
    private val protectedField = Regex("(?i)(search|password|username|login|cardnumber|cvv|cvc|otp|passcode)")
    private val composer = Regex("(?i)\\b(ask|message|prompt|compose|write)\\b")
    fun ordinaryProse(editor: EditorInfo?): Boolean {
        if (editor == null) return false
        val info = BrContextPolicy.classify(editor)
        if (info.noPersonalizedLearning || info.isSensitive || info.isStructured ||
            info.inputClass != InputType.TYPE_CLASS_TEXT) return false
        val hint=editor.hintText?.take(160)?.toString().orEmpty()
        val name=editor.fieldName.orEmpty().take(160)
        if (protectedHint.containsMatchIn(hint) || protectedField.containsMatchIn(name)) return false
        if (info.field == BrContextPolicy.Field.GENERAL) return true
        // Some multiline composers expose a search IME action. Only positive
        // composer semantics can admit that narrow case; real search is denied.
        return info.field == BrContextPolicy.Field.SEARCH && info.multiline &&
            info.imeAction == EditorInfo.IME_ACTION_SEARCH &&
            info.variation != InputType.TYPE_TEXT_VARIATION_FILTER &&
            (composer.containsMatchIn(hint) || composer.containsMatchIn(name.replace('_',' ')))
    }
}
