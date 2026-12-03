// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.snippets

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SnippetEditorEligibilityTest {
    private fun editor(type: Int, action: Int=EditorInfo.IME_ACTION_SEND, hint: String="Ask assistant") =
        EditorInfo().apply { inputType=type; imeOptions=action; hintText=hint }
    @Test fun ordinaryAndNarrowMultilineComposerAreEligible() {
        val prose=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        assertTrue(SnippetEditorEligibility.ordinaryProse(editor(prose)))
        assertTrue(SnippetEditorEligibility.ordinaryProse(editor(prose,EditorInfo.IME_ACTION_SEARCH,"Write a message")))
        assertFalse(SnippetEditorEligibility.ordinaryProse(editor(prose,EditorInfo.IME_ACTION_SEARCH,"Search")))
        assertFalse(SnippetEditorEligibility.ordinaryProse(editor(InputType.TYPE_CLASS_TEXT,EditorInfo.IME_ACTION_SEARCH,"Search")))
    }
    @Test fun privateAndStructuredFieldsStayBlocked() {
        val text=InputType.TYPE_CLASS_TEXT
        assertFalse(SnippetEditorEligibility.ordinaryProse(editor(text or InputType.TYPE_TEXT_VARIATION_PASSWORD)))
        assertFalse(SnippetEditorEligibility.ordinaryProse(editor(text or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)))
        assertFalse(SnippetEditorEligibility.ordinaryProse(editor(text,EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)))
        assertFalse(SnippetEditorEligibility.ordinaryProse(editor(text,hint="Verification code")))
        assertFalse(SnippetEditorEligibility.ordinaryProse(editor(InputType.TYPE_CLASS_NUMBER)))
    }
}
