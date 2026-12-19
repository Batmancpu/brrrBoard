// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.*
import org.junit.Test

class CredentialShortcutPolicyTest {
    private fun editor(type: Int, hint: String, action: Int = EditorInfo.IME_ACTION_UNSPECIFIED) =
        EditorInfo().apply { inputType = type; hintText = hint; imeOptions = action }

    @Test fun credentialMetadataExcludesSearchAndRecipients() {
        val email = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        assertTrue(CredentialShortcutPolicy.eligible(editor(email, "Email address")))
        assertFalse(CredentialShortcutPolicy.eligible(editor(email, "Recipient email")))
        assertFalse(CredentialShortcutPolicy.eligible(editor(email, "Email", EditorInfo.IME_ACTION_SEARCH)))
        assertFalse(CredentialShortcutPolicy.eligible(editor(InputType.TYPE_CLASS_TEXT, "Search Gmail")))
        assertTrue(CredentialShortcutPolicy.eligible(editor(InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_VARIATION_PASSWORD, "Password")))
    }
}
