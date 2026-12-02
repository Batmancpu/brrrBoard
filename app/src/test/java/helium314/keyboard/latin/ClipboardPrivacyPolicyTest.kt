// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.ClipData
import android.net.Uri
import android.text.InputType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ClipboardPrivacyPolicyTest {
    @Test fun incognitoClipboardCanBrowseSavedHistoryWithoutAuthorizingAnyPaste() {
        val normal = EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }
        assertEquals(ClipboardPrivacyPolicy.HistoryAccess.FULL,
            ClipboardPrivacyPolicy.historyAccess(normal, incognito = false))
        assertEquals(ClipboardPrivacyPolicy.HistoryAccess.BROWSE_ONLY,
            ClipboardPrivacyPolicy.historyAccess(normal, incognito = true))
        assertTrue(ClipboardPrivacyPolicy.mayPasteHistoryEntry(normal, incognito = false))
        assertFalse(ClipboardPrivacyPolicy.mayPasteHistoryEntry(normal, incognito = true))
        assertTrue(ClipboardPrivacyPolicy.isPrivateEditor(normal, incognito = true))
    }

    @Test fun noEditorMeansNoAmbientClipboardCollection() {
        assertTrue(ClipboardPrivacyPolicy.isPrivateEditor(null, false))
        assertFalse(ClipboardPrivacyPolicy.mayCollect(null, false, false))
    }
    @Test fun ordinaryInputMayCollectOnlyNonSensitiveClips() {
        val text = EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }
        assertTrue(ClipboardPrivacyPolicy.mayCollect(text, incognito = false, sensitiveClip = false))
        assertFalse(ClipboardPrivacyPolicy.mayCollect(text, incognito = false, sensitiveClip = true))
        assertFalse(ClipboardPrivacyPolicy.mayCollect(text, incognito = true, sensitiveClip = false))
    }

    @Test fun ambientTextNeverCoercesOrReadsCompoundClips() {
        assertEquals("ordinary text", ClipboardPrivacyPolicy.boundedPlainText(ClipData.newPlainText("label", "ordinary text")))
        assertEquals("x".repeat(4097), ClipboardPrivacyPolicy.boundedPlainText(ClipData.newPlainText("label", "x".repeat(4097))))
        assertEquals("text", ClipboardPrivacyPolicy.boundedPlainText(ClipData.newHtmlText("label", "text", "<b>text</b>")))
        val htmlWithPlain = ClipData("label", arrayOf("text/html"), ClipData.Item("  exact\r\n🙂", "<b>different</b>"))
        assertEquals("  exact\r\n🙂", ClipboardPrivacyPolicy.boundedPlainText(htmlWithPlain))
        val noPlain = ClipData("label", arrayOf("text/html"), ClipData.Item(null as CharSequence?))
        assertNull(ClipboardPrivacyPolicy.boundedPlainText(noPlain))
        assertNull(ClipboardPrivacyPolicy.boundedPlainText(ClipData.newRawUri("label", Uri.parse("content://example/private"))))
        val multi = ClipData.newPlainText("label", "first").apply { addItem(ClipData.Item("second")) }
        assertNull(ClipboardPrivacyPolicy.boundedPlainText(multi))
    }

    @Test fun passwordAndNoLearningEditorsHideHistory() {
        val password = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val visible = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        }
        val web = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
        }
        val noLearning = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        }
        listOf(password, visible, web, noLearning).forEach { editor ->
            assertTrue(ClipboardPrivacyPolicy.isPrivateEditor(editor, false))
            assertFalse(ClipboardPrivacyPolicy.mayCollect(editor, false, false))
            assertEquals(ClipboardPrivacyPolicy.HistoryAccess.BLOCKED,
                ClipboardPrivacyPolicy.historyAccess(editor, incognito = true))
        }
    }

    @Test fun passwordManagerPasteIsAnExplicitPrivateModeExceptionOnlyForPasswordFields() {
        val password = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        assertTrue(ClipboardPrivacyPolicy.isPasswordPasteOnlyEditor(
            password, globalIncognito = false, appPrivateProfile = false,
            secureApp = false, vaultPrivate = false))
        assertFalse(ClipboardPrivacyPolicy.isPasswordPasteOnlyEditor(
            password, globalIncognito = true, appPrivateProfile = false,
            secureApp = false, vaultPrivate = false))
        assertFalse(ClipboardPrivacyPolicy.isPasswordPasteOnlyEditor(
            password, globalIncognito = false, appPrivateProfile = true,
            secureApp = false, vaultPrivate = false))
        assertFalse(ClipboardPrivacyPolicy.isPasswordPasteOnlyEditor(
            password, globalIncognito = false, appPrivateProfile = false,
            secureApp = true, vaultPrivate = false))
        assertFalse(ClipboardPrivacyPolicy.isPasswordPasteOnlyEditor(
            password, globalIncognito = false, appPrivateProfile = false,
            secureApp = false, vaultPrivate = true))

        val noLearning = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        }
        assertFalse(ClipboardPrivacyPolicy.isPasswordPasteOnlyEditor(
            noLearning, globalIncognito = false, appPrivateProfile = false,
            secureApp = false, vaultPrivate = false))
    }

    @Test fun passwordPasteReadsOnlyOnePlainTextItemAndNeverInterpretsScreenshotsAsText() {
        assertEquals("copied secret", ClipboardPrivacyPolicy.passwordPasteText(
            ClipData.newPlainText("label", "copied secret")))
        assertNull(ClipboardPrivacyPolicy.passwordPasteText(
            ClipData.newHtmlText("label", "text", "<b>text</b>")))
        assertNull(ClipboardPrivacyPolicy.passwordPasteText(
            ClipData.newRawUri("label", Uri.parse("content://example/screenshot"))))
        val multiple = ClipData.newPlainText("label", "first").apply {
            addItem(ClipData.Item("second"))
        }
        assertNull(ClipboardPrivacyPolicy.passwordPasteText(multiple))
    }
}
