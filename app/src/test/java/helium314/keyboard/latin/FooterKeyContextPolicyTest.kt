// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.text.InputType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FooterKeyContextPolicyTest {
    @Test fun numericAndCredentialFieldsUseDismissAffordance() {
        listOf(
            InputType.TYPE_CLASS_NUMBER,
            InputType.TYPE_CLASS_PHONE,
            InputType.TYPE_CLASS_DATETIME,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
        ).forEach { assertTrue("inputType=$it", FooterKeyContextPolicy.shouldShowDismissKey(it)) }
    }

    @Test fun proseAndUnclassifiedFieldsKeepEmoji() {
        assertFalse(FooterKeyContextPolicy.shouldShowDismissKey(InputType.TYPE_CLASS_TEXT))
        assertFalse(FooterKeyContextPolicy.shouldShowDismissKey(InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE))
        assertFalse(FooterKeyContextPolicy.shouldShowDismissKey(InputType.TYPE_NULL))
    }
}
