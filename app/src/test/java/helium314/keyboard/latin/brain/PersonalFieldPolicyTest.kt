// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.brain

import android.text.InputType
import android.view.inputmethod.EditorInfo
import helium314.keyboard.latin.brain.PersonalFieldPolicy.Kind
import org.junit.Assert.*
import org.junit.Test

class PersonalFieldPolicyTest {
    private fun editor(type: Int, hint: String? = null, options: Int = 0) =
        EditorInfo().apply {
            inputType = type
            hintText = hint
            imeOptions = options
        }

    @Test fun emailRequiresDnsLikeDomainAndRejectsPaymentHandles() {
        for (value in listOf("alex+receipt@example.org", "alex.singh@example.co.in")) {
            assertTrue(PersonalFieldPolicy.valid(Kind.EMAIL, value))
        }
        for (value in listOf("someone@upi", "someone@okaxis", "number@ybl", "number@paytm",
            "name@okicici.example", "name@UPI.example", "name@host", "1234567890",
            "name@example..org", "name.@example.org")) {
            assertFalse(value, PersonalFieldPolicy.valid(Kind.EMAIL, value))
        }
    }

    @Test fun onlyExplicitPersonalFieldsAreEligible() {
        val text = InputType.TYPE_CLASS_TEXT
        val number = InputType.TYPE_CLASS_NUMBER
        assertEquals(Kind.EMAIL, PersonalFieldPolicy.kind(editor(text, "Email address")))
        assertEquals(Kind.NAME, PersonalFieldPolicy.kind(editor(text, "Given name")))
        assertEquals(Kind.PIN, PersonalFieldPolicy.kind(editor(number, "PIN")))
        assertNull(PersonalFieldPolicy.kind(editor(text, "Email me this conversation")))
        assertNull(PersonalFieldPolicy.kind(editor(number, "OTP")))
        assertNull(PersonalFieldPolicy.kind(editor(number, "Payment PIN")))
        assertNull(PersonalFieldPolicy.kind(editor(number, "Postal PIN")))
        assertNull(PersonalFieldPolicy.kind(editor(number or InputType.TYPE_NUMBER_VARIATION_PASSWORD, "PIN")))
        assertNull(PersonalFieldPolicy.kind(editor(text or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, "Email")))
        assertNull(PersonalFieldPolicy.kind(editor(InputType.TYPE_CLASS_PHONE, "Email")))
        assertNull(PersonalFieldPolicy.kind(editor(text, "Email", EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)))
    }

    @Test fun nameAndPinRejectPhoneAndMixedIdentifiers() {
        assertTrue(PersonalFieldPolicy.valid(Kind.NAME, "Asha D’Souza"))
        assertTrue(PersonalFieldPolicy.valid(Kind.PIN, "0123"))
        assertFalse(PersonalFieldPolicy.valid(Kind.PIN, "1234567890"))
        assertFalse(PersonalFieldPolicy.valid(Kind.NAME, "Asha 0123"))
        assertFalse(PersonalFieldPolicy.valid(Kind.NAME, "someone@example.org"))
    }
}
