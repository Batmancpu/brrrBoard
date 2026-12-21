package helium314.keyboard.latin.settings
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AppProfilePolicyTest {
    @Test fun defaultsAndSparseOverrides() {
        val a = AppProfileStore.Profile(autocorrect=false,numberRow=true)
        val b = AppProfileStore.Profile()
        assertFalse(a.autocorrect(true))
        assertTrue(a.numberRow(false))
        assertTrue(a.suggestions(true))
        assertTrue(b.autocorrect(true))
        assertFalse(b.numberRow(false))
    }
    @Test fun optionalTypingOverridesInheritIndependently() {
        val p = AppProfileStore.Profile(autoCap = false, doubleSpacePeriod = true)
        assertFalse(p.autoCap(true))
        assertTrue(p.doubleSpacePeriod(false))
        assertTrue(AppProfileStore.Profile().autoCap(true))
        assertFalse(AppProfileStore.Profile().doubleSpacePeriod(false))
        assertTrue(p.privateMode(true))
    }
    @Test fun learnedPreferenceNeverOverridesExplicitSetting() {
        val learned = AppProfileStore.Profile(automaticAutocorrectOff = true)
        assertFalse(learned.autocorrect(true))
        assertTrue(learned.copy(autocorrect = true).autocorrect(false))
        assertFalse(learned.copy(autocorrect = false).autocorrect(true))
    }
    @Test fun boundedEvidenceCannotCrossEditorOrExpiry() {
        val window = AppProfileRejectionWindow()
        repeat(5) { assertFalse(window.record(1,100L + it)) }
        assertFalse(window.record(2,200L))
        repeat(4) { assertFalse(window.record(2,201L + it)) }
        assertFalse(window.record(2,30_200L))
        repeat(4) { assertFalse(window.record(2,30_201L + it)) }
        assertTrue(window.record(2,30_210L))
        assertFalse(window.record(2,30_211L))
    }
    @Test fun learningEligibilityRevocationClearsPartialRejectionEvidence() {
        val window = AppProfileRejectionWindow()
        repeat(5) { assertFalse(window.record(4, 100L + it)) }

        // LatinIME clears this bounded window when privacy, personalization, or correction is disabled.
        window.clear()
        repeat(5) { assertFalse(window.record(4, 200L + it)) }
        assertTrue(window.record(4, 205L))
    }
    @Test fun encryptedProfileRejectsTampering() {
        val key = javax.crypto.spec.SecretKeySpec(ByteArray(32) { 7 }, "AES")
        val input = "example.profile".toByteArray()
        val one = AppProfileStore.seal(key,input)
        val two = AppProfileStore.seal(key,input)
        assertFalse(one.contentEquals(two))
        assertArrayEquals(input,AppProfileStore.open(key,one))
        one[one.lastIndex] = (one.last().toInt() xor 1).toByte()
        try { AppProfileStore.open(key,one); fail("tampering accepted") }
        catch (_: java.security.GeneralSecurityException) { }
    }
    @Test fun suggestionChoicesRemainIndependentAcrossApps() {
        val always = AppProfileStore.Profile(suggestions = true, alwaysSuggestWhenPossible = true)
        val inherited = AppProfileStore.Profile()
        val off = AppProfileStore.Profile(suggestions = false)
        assertTrue(always.suggestions(false))
        assertTrue(always.alwaysSuggestWhenPossible)
        assertFalse(inherited.suggestions(false))
        assertTrue(inherited.suggestions(true))
        assertFalse(off.suggestions(true))
        assertFalse(AppProfileStore.Profile(suggestions = true).alwaysSuggestWhenPossible)
    }
    @Test fun suggestionChoiceMappingAndInheritPreserveOtherProfileSettings() {
        val source = AppProfileStore.Profile(
            autocorrect = false,
            numberRow = true,
            sound = false,
            haptics = true,
            privateMode = true,
            autoCap = false,
            doubleSpacePeriod = true,
            automaticAutocorrectOff = true,
            suggestions = false
        )

        assertEquals(AppProfileStore.SuggestionChoice.OFF, source.suggestionChoice())
        val inherited = source.withSuggestionChoice(AppProfileStore.SuggestionChoice.INHERIT)
        assertNull(inherited.suggestions)
        assertFalse(inherited.alwaysSuggestWhenPossible)
        assertEquals(source.copy(suggestions = null), inherited)
        assertTrue(inherited.suggestions(true))
        assertFalse(inherited.suggestions(false))

        val always = inherited.withSuggestionChoice(AppProfileStore.SuggestionChoice.ALWAYS_WHEN_POSSIBLE)
        assertEquals(AppProfileStore.SuggestionChoice.ALWAYS_WHEN_POSSIBLE, always.suggestionChoice())
        assertTrue(always.suggestions(false))
        assertTrue(always.alwaysSuggestWhenPossible)
        assertFalse(always.copy(suggestions = false).suggestionChoice() == AppProfileStore.SuggestionChoice.ALWAYS_WHEN_POSSIBLE)
    }
    @Test fun encryptedProfileEnvelopeRoundTripsOverridesAndUnrelatedSettings() {
        val profiles = mapOf(
            "chat.app" to AppProfileStore.Profile(
                autocorrect = false,
                numberRow = true,
                sound = false,
                haptics = true,
                autoCap = false,
                doubleSpacePeriod = true,
                privateMode = true,
                suggestions = true,
                automaticAutocorrectOff = true,
                alwaysSuggestWhenPossible = true
            ),
            "disabled.app" to AppProfileStore.Profile(suggestions = false)
        )
        val bytes = AppProfileStore.encodeProfiles(profiles)
        try {
            assertEquals(profiles, AppProfileStore.decodeProfiles(bytes, encrypted = true))
            val legacy = AppProfileStore.decodeProfiles(bytes, encrypted = false)
            assertFalse(legacy.getValue("chat.app").alwaysSuggestWhenPossible)
            assertFalse(legacy.getValue("chat.app").automaticAutocorrectOff)
            assertEquals(AppProfileStore.SuggestionChoice.OFF, legacy.getValue("disabled.app").suggestionChoice())
        } finally {
            bytes.fill(0)
        }
    }

    @Test fun profileEnvelopeRejectsMalformedAndOverLimitInputs() {
        for (bad in listOf(
            "{}",
            """{"schema":2,"profiles":{}}""",
            """{"schema":1,"profiles":[]}""",
            """{"schema":1,"profiles":{"not a package":{"suggestions":true}}}"""
        )) {
            try {
                AppProfileStore.decodeProfiles(bad.toByteArray(), encrypted = true)
                fail("accepted malformed profile envelope: $bad")
            } catch (_: Exception) {
                // Malformed, unknown-schema and invalid-identifier envelopes fail closed.
            }
        }

        val tooManyProfiles = (0..32).associate { index ->
            "app$index.example" to AppProfileStore.Profile(suggestions = false)
        }
        try {
            AppProfileStore.encodeProfiles(tooManyProfiles)
            fail("accepted more than the profile limit")
        } catch (_: IllegalArgumentException) { }

        try {
            AppProfileStore.decodeProfiles(ByteArray(16_385), encrypted = true)
            fail("accepted an oversized profile envelope")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun privacyCanOnlyTighten() {
        assertTrue(AppProfileStore.Profile().privateMode(true))
        assertFalse(AppProfileStore.Profile().privateMode(false))
        assertTrue(AppProfileStore.Profile(privateMode=true).privateMode(false))
    }
    @Test fun perAppChoicesRemainIndependentAcrossChatLoginAndReturn() {
        val globalSuggestions = false
        val profiles = mapOf(
            "chat-app" to AppProfileStore.Profile(
                suggestions = true,
                alwaysSuggestWhenPossible = true,
                autocorrect = false,
                numberRow = true
            ),
            "other-app" to AppProfileStore.Profile(),
            "disabled-app" to AppProfileStore.Profile(suggestions = false)
        )
        val chat = android.view.inputmethod.EditorInfo().apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        val login = android.view.inputmethod.EditorInfo().apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            hintText = "Username or email"
        }
        val chatState = helium314.keyboard.latin.brain.BrContextPolicy.classify(chat)
        val loginState = helium314.keyboard.latin.brain.BrContextPolicy.classify(login)
        val appA = profiles.getValue("chat-app")
        val appB = profiles.getValue("other-app")
        val appC = profiles.getValue("disabled-app")

        assertTrue(appA.suggestions(globalSuggestions))
        assertTrue(appA.alwaysSuggestWhenPossible)
        assertTrue(helium314.keyboard.latin.settings.PredictionAvailabilityPolicy.compatibilityOverride(
            false, false, chatState.reservesOrdinaryStrip, false,
            appA.suggestions, appA.alwaysSuggestWhenPossible))
        assertEquals(helium314.keyboard.latin.brain.BrContextPolicy.Field.USERNAME, loginState.field)
        assertFalse(loginState.reservesOrdinaryStrip)
        assertFalse(helium314.keyboard.latin.settings.PredictionAvailabilityPolicy.compatibilityOverride(
            false, false, loginState.reservesOrdinaryStrip, false,
            appA.suggestions, appA.alwaysSuggestWhenPossible))
        assertTrue(helium314.keyboard.latin.settings.PredictionAvailabilityPolicy.compatibilityOverride(
            false, false,
            helium314.keyboard.latin.brain.BrContextPolicy.classify(chat).reservesOrdinaryStrip,
            false, appA.suggestions, appA.alwaysSuggestWhenPossible))

        assertFalse(appB.suggestions(globalSuggestions))
        assertFalse(appC.suggestions(globalSuggestions))
        assertFalse(appB.alwaysSuggestWhenPossible)
        assertFalse(appC.alwaysSuggestWhenPossible)
        assertFalse(appA.autocorrect(true))
        assertTrue(appA.numberRow(false))
    }


    @Test fun v566EncryptedProfileFixturePreservesSparsePreferences() {
        val v566 = """{"schema":1,"profiles":{"chat.editor":{"autocorrect":false,"suggestions":true,"numberRow":true,"sound":false,"haptics":true,"privateMode":true,"autoCap":false,"doubleSpacePeriod":true,"automaticAutocorrectOff":true}}}"""
        val key = javax.crypto.spec.SecretKeySpec(ByteArray(32) { 19 }, "AES")
        val encryptedFixture = AppProfileStore.seal(key, v566.toByteArray())
        val decoded = AppProfileStore.decodeProfiles(AppProfileStore.open(key, encryptedFixture), encrypted = true)
        val profile = decoded.getValue("chat.editor")

        assertFalse(profile.autocorrect(true))
        assertTrue(profile.suggestions(false))
        assertTrue(profile.numberRow(false))
        assertFalse(profile.sound(true))
        assertTrue(profile.haptics(false))
        assertTrue(profile.privateMode(false))
        assertFalse(profile.autoCap(true))
        assertTrue(profile.doubleSpacePeriod(false))
        assertFalse(profile.autocorrect(true))
        assertTrue(profile.automaticAutocorrectOff)
        assertFalse(profile.alwaysSuggestWhenPossible)
        assertEquals(AppProfileStore.SuggestionChoice.ON, profile.suggestionChoice())
    }
}
