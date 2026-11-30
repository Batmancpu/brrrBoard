// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.brain

import android.text.InputType
import android.view.inputmethod.EditorInfo

internal object PersonalFieldPolicy {
    enum class Kind { EMAIL, NAME, PIN }

    const val MAX_LENGTH = 96
    private val email = Regex("[A-Za-z0-9!#%&'*+/=?^_`{|}~.-]+@[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?)*\\.[A-Za-z]{2,24}")
    // Bare provider handles fail the dotted DNS-domain check. Reserve these labels
    // as well, including dotted spellings advertised as payment aliases.
    private val paymentLabels = setOf("upi", "okaxis", "okicici", "okhdfcbank", "oksbi",
        "ybl", "paytm", "ibl", "axl", "apl", "waaxis", "wahdfcbank", "waicici",
        "sbiupi", "iciciupi", "hdfcupi", "axisupi")
    private val name = Regex("[\\p{L}\\p{M}]+(?:[ '’.-][\\p{L}\\p{M}]+)*")
    private val pin = Regex("[0-9]{4,8}")
    private val excludedHints = Regex("(?i)phone|mobile|upi|otp|one[ _-]?time|verification|security|password|passcode|bank|payment|card|cvv|cvc|atm|postal|zip|transaction")

    @JvmStatic fun kind(editor: EditorInfo?): Kind? {
        editor ?: return null
        val snapshot = BrContextPolicy.classify(editor)
        if (snapshot.noPersonalizedLearning || snapshot.multiline) return null
        val hint = editor.hintText?.toString().orEmpty().take(96)
        val fieldName = editor.fieldName.orEmpty().take(96)
        if (excludedHints.containsMatchIn(hint) || excludedHints.containsMatchIn(fieldName)) return null
        return when (snapshot.field) {
            BrContextPolicy.Field.EMAIL -> Kind.EMAIL
            BrContextPolicy.Field.PERSON_NAME -> Kind.NAME
            BrContextPolicy.Field.PIN -> Kind.PIN.takeIf {
                snapshot.inputClass == InputType.TYPE_CLASS_NUMBER &&
                    snapshot.variation == InputType.TYPE_NUMBER_VARIATION_NORMAL &&
                    (hint.trim().equals("PIN", true) || fieldName.equals("pin", true))
            }
            else -> null
        }
    }

    fun valid(kind: Kind, value: String): Boolean {
        if (value.length !in 1..MAX_LENGTH) return false
        return when (kind) {
            Kind.EMAIL -> email.matches(value) && !value.startsWith('.') &&
                !value.substringBefore('@').endsWith('.') && ".." !in value &&
                value.substringAfter('@').split('.').none { it.lowercase() in paymentLabels }
            Kind.NAME -> name.matches(value) && value.any(Char::isLetter)
            Kind.PIN -> pin.matches(value)
        }
    }
}
