// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin;

import android.text.InputType;
import android.view.inputmethod.EditorInfo;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class InputAttributesRestartTest {
    private static EditorInfo editor() {
        final EditorInfo info = new EditorInfo();
        info.inputType = InputType.TYPE_CLASS_TEXT;
        info.imeOptions = EditorInfo.IME_ACTION_SEND;
        info.packageName = "test.editor";
        info.fieldId = 1;
        return info;
    }

    @Test public void mutatedEditorInfoIsComparedAgainstImmutableSnapshot() {
        final EditorInfo info = editor();
        final InputAttributes initial = new InputAttributes(info, false, null);
        assertTrue(initial.isSameInputType(info));
        info.imeOptions = EditorInfo.IME_ACTION_SEARCH;
        assertFalse(initial.isSameInputType(info));
        info.imeOptions = EditorInfo.IME_ACTION_SEND | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        assertFalse(initial.isSameInputType(info));
    }

    @Test public void fieldChangeAndPrivateOptionsTriggerReconfiguration() {
        final EditorInfo info = editor();
        final InputAttributes initial = new InputAttributes(info, false, null);
        info.fieldId = 2;
        assertFalse(initial.isSameInputType(info));
        info.fieldId = 1;
        info.privateImeOptions = "test.editor.noMicrophoneKey";
        assertFalse(initial.isSameInputType(info));
    }

    @Test public void semanticPackageAndActionChangesInvalidateRestartSnapshot() {
        final EditorInfo info = editor();
        InputAttributes snapshot = new InputAttributes(info, false, null);

        info.hintText = "Username";
        assertFalse(snapshot.isSameInputType(info));
        snapshot = new InputAttributes(info, false, null);

        info.hintText = null;
        info.packageName = "other.editor";
        assertFalse(snapshot.isSameInputType(info));
        snapshot = new InputAttributes(info, false, null);

        info.packageName = "test.editor";
        info.actionLabel = "Search securely";
        assertFalse(snapshot.isSameInputType(info));
        snapshot = new InputAttributes(info, false, null);

        info.actionLabel = null;
        info.actionId = 17;
        assertFalse(snapshot.isSameInputType(info));
    }

    @Test public void noLearningAppliesToNonProseFieldsToo() {
        final EditorInfo info = editor();
        info.inputType = InputType.TYPE_CLASS_NUMBER;
        info.imeOptions |= EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        assertTrue(new InputAttributes(info, false, null).mNoLearning);
    }

    @Test public void emailAndPasswordFieldsDoNotInsertAutomaticSpaces() {
        final EditorInfo info = editor();
        for (final int variation : new int[]{
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
                InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD}) {
            info.inputType = InputType.TYPE_CLASS_TEXT | variation;
            final InputAttributes attributes = new InputAttributes(info, false, null);
            assertFalse(attributes.mShouldInsertSpacesAutomatically);
            assertFalse(attributes.mInputTypeShouldAutoCorrect);
            if (attributes.mIsPasswordField) {
                assertFalse(attributes.mShouldShowSuggestions);
                assertFalse(attributes.mShouldShowVoiceInputKey);
            }
        }
    }

    @Test public void uriFieldPreservesNormalTextSpacingButNotAutomaticCorrection() {
        // A URI editor may also contain ordinary words and quoted phrases.
        // InputLogicTest protects the conditional spaces after suggestions.
        final EditorInfo info = editor();
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI;
        final InputAttributes attributes = new InputAttributes(info, false, null);
        assertTrue(attributes.mShouldInsertSpacesAutomatically);
        assertFalse(attributes.mInputTypeShouldAutoCorrect);
    }

    @Test public void confirmedUrlFieldSuppressesProseBehavior() {
        final EditorInfo info = editor();
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI;
        info.hintText = "Website URL";
        final InputAttributes attributes = new InputAttributes(info, false, null);
        assertFalse(attributes.mShouldInsertSpacesAutomatically);
        assertFalse(attributes.mInputTypeShouldAutoCorrect);
        assertFalse(attributes.mShouldShowSuggestions);
        assertFalse((attributes.mInputType & InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) != 0);
    }

    @Test public void mutatingUriMetadataReclassifiesTheSameEditorInfoInstance() {
        final EditorInfo info = editor();
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI;
        info.hintText = "Website URL";
        final InputAttributes initial = new InputAttributes(info, false, null);
        info.hintText = "Search or enter address";
        assertFalse(initial.isSameInputType(info));
    }

    @Test public void numberDecimalAndTypeNullNeverRunWordPrediction() {
        final EditorInfo info = editor();
        for (final int inputType : new int[]{InputType.TYPE_CLASS_NUMBER,
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL,
                InputType.TYPE_NULL}) {
            info.inputType = inputType;
            final InputAttributes attributes = new InputAttributes(info, false, null);
            assertFalse(attributes.mShouldShowSuggestions);
            assertFalse(attributes.mInputTypeShouldAutoCorrect);
            assertFalse(attributes.mShouldShowVoiceInputKey);
        }
    }

    @Test public void fullscreenTransitionInvalidatesEditorPolicy() {
        final EditorInfo info = editor();
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_AUTO_COMPLETE;
        final InputAttributes attributes = new InputAttributes(info, false, null);
        assertTrue(attributes.isSameInputType(info, false));
        assertFalse(attributes.isSameInputType(info, true));
    }

    @Test public void ordinaryChatHintsRemainOverridableWithoutEnablingLearning() {
        final EditorInfo info = editor();
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        info.imeOptions |= EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        final InputAttributes attributes = new InputAttributes(info, false, null);
        assertTrue(attributes.mMayOverrideShowingSuggestions);
        assertFalse(attributes.mShouldShowSuggestions);
        assertTrue(attributes.mNoLearning);
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;
        assertFalse(new InputAttributes(info, false, null).mMayOverrideShowingSuggestions);
    }

    @Test public void appCompletionsAreRestrictedToFullscreenEditors() {
        final EditorInfo info = editor();
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_AUTO_COMPLETE;
        assertFalse(new InputAttributes(info, false, null).mApplicationSpecifiedCompletionOn);
        assertTrue(new InputAttributes(info, true, null).mApplicationSpecifiedCompletionOn);
    }
    @Test public void autocorrectionEligibilityIsIndependentFromWordDisplayHint() {
        final EditorInfo info = editor();
        info.inputType = InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;

        final InputAttributes attributes = new InputAttributes(info, false, null);
        assertFalse(attributes.mShouldShowSuggestions);
        assertTrue(attributes.mInputTypeShouldAutoCorrect);
    }

    @Test public void autoCompleteOwnershipIsIndependentFromNoSuggestionsHint() {
        final EditorInfo info = editor();
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_AUTO_COMPLETE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;

        final InputAttributes inline = new InputAttributes(info, false, null);
        assertTrue(inline.mMayOverrideShowingSuggestions);
        assertFalse(inline.mShouldShowSuggestions);
        assertFalse(inline.mApplicationSpecifiedCompletionOn);

        final InputAttributes fullscreen = new InputAttributes(info, true, null);
        assertTrue(fullscreen.mMayOverrideShowingSuggestions);
        assertFalse(fullscreen.mShouldShowSuggestions);
        assertTrue(fullscreen.mApplicationSpecifiedCompletionOn);
    }

}
