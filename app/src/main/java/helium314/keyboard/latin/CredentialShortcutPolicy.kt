// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.text.InputType
import android.view.inputmethod.EditorInfo
import helium314.keyboard.latin.brain.BrContextPolicy
import java.util.Locale

/** Classify only editor metadata. No surrounding text or account identity is read. */
internal object CredentialShortcutPolicy {
    private val recipient = Regex("(?i)\\b(?:recipient|recipients|to|cc|bcc|search|find|contact|invite)\\b")
    private val credential = Regex("(?i)\\b(?:email|e-mail|gmail|username|user name|login|sign in|sign up|register|registration|recovery|account)\\b")

    @JvmStatic fun eligible(editor: EditorInfo?): Boolean {
        editor ?: return false
        val field = BrContextPolicy.classify(editor).field
        if (field == BrContextPolicy.Field.PASSWORD) return true
        if (field != BrContextPolicy.Field.EMAIL && field != BrContextPolicy.Field.USERNAME) return false
        if (editor.imeOptions and EditorInfo.IME_MASK_ACTION == EditorInfo.IME_ACTION_SEARCH ||
            editor.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0) return false
        val hint = listOfNotNull(editor.hintText?.toString()?.take(120), editor.fieldName?.take(120))
            .joinToString(" ").lowercase(Locale.ROOT)
        if (recipient.containsMatchIn(hint)) return false
        val variation = editor.inputType and InputType.TYPE_MASK_VARIATION
        return field == BrContextPolicy.Field.USERNAME || credential.containsMatchIn(hint) ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS ||
            (variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS && hint.isBlank())
    }
}
