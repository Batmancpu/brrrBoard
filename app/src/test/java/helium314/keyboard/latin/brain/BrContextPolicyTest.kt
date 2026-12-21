// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.brain

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.*
import org.junit.Test

class BrContextPolicyTest {
    private fun editor(type: Int, action: Int = EditorInfo.IME_ACTION_UNSPECIFIED, hint: String? = null): EditorInfo =
        EditorInfo().apply { inputType = type; imeOptions = action; hintText = hint }

    @Test fun uriNeedsPositiveEvidenceAndSearchAlwaysKeepsSpaceContext() {
        val ambiguous = BrContextPolicy.classify(editor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI))
        assertEquals(BrContextPolicy.Field.AMBIGUOUS_URI, ambiguous.field)
        assertTrue(ambiguous.allowsProsePredictions)
        assertTrue(ambiguous.shouldAutoSpace)
        assertFalse(ambiguous.shouldAutocorrect)
        val combined = BrContextPolicy.classify(editor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, EditorInfo.IME_ACTION_SEARCH))
        assertEquals(BrContextPolicy.Field.COMBINED_ADDRESS_SEARCH, combined.field)
        assertFalse(combined.shouldAutocorrect)
        assertEquals(BrContextPolicy.Field.CONFIRMED_URL, BrContextPolicy.classify(editor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, hint = "Website URL")).field)
    }

    @Test fun browserOmniboxMetadataWinsOverUrlOnlyHint() {
        val input = editor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI,
            EditorInfo.IME_ACTION_GO, "Website URL").apply {
            packageName = "com.brave.browser"
            fieldName = "url_bar"
        }
        assertEquals(BrContextPolicy.Field.COMBINED_ADDRESS_SEARCH, BrContextPolicy.classify(input).field)
        input.fieldName = "signup_website"
        assertEquals(BrContextPolicy.Field.CONFIRMED_URL, BrContextPolicy.classify(input).field)
    }

    @Test fun fieldsRequireMetadataAndNumericFlagsAreDistinct() {
        val email = BrContextPolicy.classify(editor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS))
        assertEquals(BrContextPolicy.Field.EMAIL, email.field)
        assertTrue(email.allowsProsePredictions)
        assertFalse(email.shouldLearnPersonalizedText)
        assertFalse(email.shouldAutocorrect)
        assertEquals(BrContextPolicy.Field.USERNAME, BrContextPolicy.classify(editor(InputType.TYPE_CLASS_TEXT, hint = "screen_name")).field)
        assertEquals(BrContextPolicy.Field.PERSON_NAME, BrContextPolicy.classify(editor(InputType.TYPE_CLASS_TEXT, hint = "given name")).field)
        assertEquals(BrContextPolicy.Field.GENERAL, BrContextPolicy.classify(editor(InputType.TYPE_CLASS_TEXT, hint = "company name")).field)
        assertEquals(BrContextPolicy.Field.PERSON_NAME, BrContextPolicy.classify(editor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PERSON_NAME)).field)
        assertEquals(BrContextPolicy.Field.IDENTIFIER, BrContextPolicy.classify(editor(InputType.TYPE_CLASS_TEXT, hint = "booking reference")).field)
        assertEquals(BrContextPolicy.Field.TRACKING, BrContextPolicy.classify(editor(InputType.TYPE_CLASS_TEXT, hint = "tracking number")).field)
        assertEquals(BrContextPolicy.Field.INTEGER, BrContextPolicy.classify(editor(InputType.TYPE_CLASS_NUMBER)).field)
        assertEquals(BrContextPolicy.Field.DECIMAL, BrContextPolicy.classify(editor(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)).field)
        assertEquals(BrContextPolicy.Field.SIGNED_NUMBER, BrContextPolicy.classify(editor(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED)).field)
        assertEquals(BrContextPolicy.Field.SIGNED_DECIMAL, BrContextPolicy.classify(editor(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED or InputType.TYPE_NUMBER_FLAG_DECIMAL)).field)
        assertEquals(BrContextPolicy.Field.PHONE, BrContextPolicy.classify(editor(InputType.TYPE_CLASS_PHONE)).field)
    }

    @Test fun datesPasswordsPinsOtpAndTokenProtection() {
        assertEquals(BrContextPolicy.Field.DATE, BrContextPolicy.classify(editor(InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_DATE)).field)
        assertEquals(BrContextPolicy.Field.TIME, BrContextPolicy.classify(editor(InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME)).field)
        assertEquals(BrContextPolicy.Field.PASSWORD, BrContextPolicy.classify(editor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)).field)
        assertEquals(BrContextPolicy.Field.PIN, BrContextPolicy.classify(editor(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD)).field)
        assertEquals(BrContextPolicy.Field.PIN, BrContextPolicy.classify(editor(InputType.TYPE_CLASS_TEXT, hint = "PIN" )).field)
        assertEquals(BrContextPolicy.Field.OTP, BrContextPolicy.classify(editor(InputType.TYPE_CLASS_NUMBER, hint = "verification code")).field)
        assertEquals(BrContextPolicy.Field.INTEGER, BrContextPolicy.classify(editor(InputType.TYPE_CLASS_NUMBER, hint = "credit card verification code")).field)
        assertEquals(BrContextPolicy.Field.INTEGER, BrContextPolicy.classify(editor(InputType.TYPE_CLASS_NUMBER, hint = "code")).field)
        listOf("example.com", "report.pdf", "file_name", "@username", "#topic", "v1.0.387", "C++", "C#", "brrBoard", "camelCase", "HTTP", "192.168.1.1").forEach {
            assertTrue("$it", BrContextPolicy.isLiteralToken(it))
        }
        listOf("ordinary", "don't", "well-known").forEach { assertFalse("$it", BrContextPolicy.isLiteralToken(it)) }
        assertTrue(BrContextPolicy.isLiteralContextSuffix("typed example.com, "))
        assertFalse(BrContextPolicy.isLiteralContextSuffix("ordinary words "))
    }

    @Test fun punctuationOnlyArmsWithPositiveProseEvidence() {
        for (word in listOf("Hello", "Don't", "What?", "नमस्ते"))
            assertTrue(word, BrContextPolicy.mayArmPunctuationSpace(word, '!'.code))
        for (word in listOf("3", "3.14", "name@example.com", "https://host", "v1.2", "@name", "#tag", "print(x)", "C++", "file_name"))
            assertFalse(word, BrContextPolicy.mayArmPunctuationSpace(word, ','.code))
        assertFalse(BrContextPolicy.mayArmPunctuationSpace("example", '.'.code))
        assertFalse(BrContextPolicy.mayArmPunctuationSpace("https", ':'.code))
    }

    @Test fun proseHintsDoNotTurnMessagesIntoCredentialFields() {
        for (hint in listOf("Write a comment mentioning a username", "Ask about a tracking number", "Enter a message about your PIN", "Write a caption about a verification code")) {
            val input = editor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE, hint = hint)
            assertEquals(BrContextPolicy.Field.GENERAL, BrContextPolicy.classify(input).field)
            assertTrue(BrContextPolicy.classify(input).allowsProsePredictions)
        }
        assertEquals(BrContextPolicy.Field.USERNAME, BrContextPolicy.classify(editor(InputType.TYPE_CLASS_TEXT, hint = "Username or email")).field)
        assertEquals(BrContextPolicy.Field.PIN, BrContextPolicy.classify(editor(InputType.TYPE_CLASS_TEXT, hint = "Enter your PIN")).field)
    }

    @Test fun ordinaryMessagingSearchAndWebMetadataReserveHeaderAcrossPackages() {
        val samples = listOf(
            editor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_FLAG_MULTI_LINE),
            editor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS),
            editor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, EditorInfo.IME_ACTION_SEARCH),
            editor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, EditorInfo.IME_ACTION_GO)
        )
        for (pkg in listOf("com.instagram.android", "com.google.android.googlequicksearchbox", "com.android.chrome", "unknown.editor")) {
            for (info in samples) {
                info.packageName = pkg
                info.imeOptions = info.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                val state = BrContextPolicy.classify(info)
                assertTrue(state.reservesOrdinaryStrip)
                assertTrue(state.allowsProsePredictions)
                assertFalse(state.shouldLearnPersonalizedText)
            }
        }
        for (info in listOf(editor(InputType.TYPE_CLASS_TEXT, hint = "Username or email"),
                editor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD),
                editor(InputType.TYPE_CLASS_TEXT, hint = "verification code"),
                editor(InputType.TYPE_CLASS_NUMBER))) {
            assertFalse(BrContextPolicy.classify(info).reservesOrdinaryStrip)
        }
        val ambiguous = editor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, hint = "Paste a URL or enter other text")
        assertTrue(BrContextPolicy.classify(ambiguous).reservesOrdinaryStrip)
    }

    @Test fun mediaSearchAndFilterMetadataRequireLiteralSwipeCommitWithoutCredentialExceptions() {
        val noSuggestions = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        for (hint in listOf("Search GIFs", "Search for stickers", "Emoji search", "Search media")) {
            val state = BrContextPolicy.classify(editor(noSuggestions, hint = hint))
            assertEquals(BrContextPolicy.Field.SEARCH, state.field)
            assertTrue(state.shouldCommitSwipeDirectly)
            assertFalse(state.shouldAutocorrect)
        }
        assertTrue(BrContextPolicy.classify(editor(InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_VARIATION_FILTER)).shouldCommitSwipeDirectly)
        assertFalse(BrContextPolicy.classify(editor(InputType.TYPE_CLASS_TEXT,
            EditorInfo.IME_ACTION_SEARCH)).shouldCommitSwipeDirectly)
        assertFalse(BrContextPolicy.classify(editor(noSuggestions, hint = "Write about searching for GIFs")).shouldCommitSwipeDirectly)
        for (variation in listOf(InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)) {
            assertFalse(BrContextPolicy.classify(editor(noSuggestions or variation,
                EditorInfo.IME_ACTION_SEARCH, "Search GIFs")).shouldCommitSwipeDirectly)
        }
        assertFalse(BrContextPolicy.classify(editor(noSuggestions, EditorInfo.IME_ACTION_SEARCH,
            "verification code")).shouldCommitSwipeDirectly)
    }

    @Test fun snapshotIsContentFreeAndBehaviorIsConservative() {
        val nonPersonalized = editor(InputType.TYPE_CLASS_TEXT).apply {
            imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        }
        val ordinaryNonPersonalized = BrContextPolicy.classify(nonPersonalized)
        assertEquals(BrContextPolicy.Field.GENERAL, ordinaryNonPersonalized.field)
        assertTrue(ordinaryNonPersonalized.shouldAutocorrect)
        assertFalse(ordinaryNonPersonalized.shouldLearnPersonalizedText)
        val info = editor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, hint = "Website URL")
        val before = BrContextPolicy.classify(info)
        info.hintText = "search"
        val after = BrContextPolicy.classify(info)
        assertTrue(before.isUrlOnly)
        assertFalse(before.shouldAutoSpace)
        assertFalse(before.allowsProsePredictions)
        assertTrue(after.field != before.field)
        assertTrue(before.layoutIdentity != after.layoutIdentity)
        val combined = BrContextPolicy.classify(editor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, hint = "search"))
        assertFalse(combined.isUrlOnly)
        assertTrue(combined.allowsProsePredictions)
        val search = BrContextPolicy.classify(editor(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_ACTION_SEARCH))
        assertEquals(BrContextPolicy.Field.SEARCH, search.field)
        assertFalse(search.shouldAutocapitalize)
        assertFalse(search.shouldAutocorrect)
        assertTrue(search.allowsProsePredictions)
    }

    @Test fun quotedProseIsNotConfusedWithProgrammingAndJson() {
        assertTrue(BrContextPolicy.mayArmPunctuationSpace("\"good morning", '"'.code, true))
        assertTrue(BrContextPolicy.mayArmPunctuationSpace("\"good morning\"", ','.code))
        assertFalse(BrContextPolicy.mayArmPunctuationSpace("\"good morning", '"'.code, false))
        assertFalse(BrContextPolicy.mayArmPunctuationSpace("{\"name", '"'.code, true))
        assertFalse(BrContextPolicy.mayArmPunctuationSpace("x=\"value\"", ','.code))
        assertFalse(BrContextPolicy.mayArmPunctuationSpace("\"name\"", ':'.code))
    }
    @Test fun messagingAndPublicCommentHintsRemainOrdinaryAcrossHosts() {
        val hints = listOf(
            "Message",
            "Add a comment",
            "Write a caption",
            "Reply",
            "Edit message",
            "Write a message",
            "Write a reply",
            "Comment on this post"
        )
        for (packageName in listOf("com.instagram.android", "com.whatsapp", "unknown.editor")) {
            for (hint in hints) {
                val info = editor(
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE,
                    hint = hint
                ).apply {
                    this.packageName = packageName
                    imeOptions = imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                }
                val state = BrContextPolicy.classify(info)
                assertEquals("$packageName / $hint", BrContextPolicy.Field.GENERAL, state.field)
                assertTrue("$packageName / $hint", state.allowsProsePredictions)
                assertTrue("$packageName / $hint", state.reservesOrdinaryStrip)
                assertFalse("$packageName / $hint", state.shouldLearnPersonalizedText)
            }
        }
    }

    @Test fun loginCredentialsRemainProtectedNegativeControlsForMessagingHints() {
        val username = editor(InputType.TYPE_CLASS_TEXT, hint = "Username or email")
        val password = editor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            hint = "Password")
        val code = editor(InputType.TYPE_CLASS_NUMBER, hint = "Verification code")
        assertEquals(BrContextPolicy.Field.USERNAME, BrContextPolicy.classify(username).field)
        assertEquals(BrContextPolicy.Field.PASSWORD, BrContextPolicy.classify(password).field)
        assertEquals(BrContextPolicy.Field.OTP, BrContextPolicy.classify(code).field)
        assertFalse(BrContextPolicy.classify(username).reservesOrdinaryStrip)
        assertFalse(BrContextPolicy.classify(password).reservesOrdinaryStrip)
        assertFalse(BrContextPolicy.classify(code).reservesOrdinaryStrip)
    }

}
