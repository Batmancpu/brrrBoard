// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.text.InputType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure policy regressions that can run without downloading Robolectric's Android runtime. */
class PasswordClipboardPolicyCoreTest {
    @Test fun passwordPastePanelRequiresAnOrdinaryPasswordEditor() {
        val password = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        assertTrue(ClipboardPrivacyPolicy.isPasswordPasteOnlyInputType(
            password, false, false, false, false))
        assertFalse(ClipboardPrivacyPolicy.isPasswordPasteOnlyInputType(
            password, true, false, false, false))
        assertFalse(ClipboardPrivacyPolicy.isPasswordPasteOnlyInputType(
            password, false, true, false, false))
        assertFalse(ClipboardPrivacyPolicy.isPasswordPasteOnlyInputType(
            password, false, false, true, false))
        assertFalse(ClipboardPrivacyPolicy.isPasswordPasteOnlyInputType(
            password, false, false, false, true))
        assertFalse(ClipboardPrivacyPolicy.isPasswordPasteOnlyInputType(
            InputType.TYPE_CLASS_TEXT, false, false, false, false))
    }

    @Test fun oneTimePasswordPasteAcceptsOnlyBoundedPlainText() {
        assertEquals("copied secret", ClipboardPrivacyPolicy.passwordPasteText(
            isPlainText = true, hasUri = false, hasIntent = false,
            hasHtml = false, text = "copied secret"))
        assertNull(ClipboardPrivacyPolicy.passwordPasteText(
            isPlainText = false, hasUri = false, hasIntent = false,
            hasHtml = false, text = "clipboard content"))
        assertNull(ClipboardPrivacyPolicy.passwordPasteText(
            isPlainText = true, hasUri = true, hasIntent = false,
            hasHtml = false, text = "clipboard content"))
        assertNull(ClipboardPrivacyPolicy.passwordPasteText(
            isPlainText = true, hasUri = false, hasIntent = true,
            hasHtml = false, text = "clipboard content"))
        assertNull(ClipboardPrivacyPolicy.passwordPasteText(
            isPlainText = true, hasUri = false, hasIntent = false,
            hasHtml = true, text = "clipboard content"))
        assertNull(ClipboardPrivacyPolicy.passwordPasteText(
            isPlainText = true, hasUri = false, hasIntent = false,
            hasHtml = false, text = "x".repeat(65_537)))
    }
}
