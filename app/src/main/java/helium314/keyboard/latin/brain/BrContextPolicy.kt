// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.brain

import android.text.InputType
import android.view.inputmethod.EditorInfo
import java.util.Locale

/** Immutable, content-free classification of an Android editor. Never reads editor text. */
object BrContextPolicy {
    enum class Field {
        GENERAL, SEARCH, CONFIRMED_URL, COMBINED_ADDRESS_SEARCH, AMBIGUOUS_URI,
        EMAIL, USERNAME, PERSON_NAME, POSTAL_ADDRESS, IDENTIFIER, TRACKING,
        OTP, PHONE, INTEGER, DECIMAL, SIGNED_NUMBER, SIGNED_DECIMAL, DATE, TIME, DATETIME,
        PASSWORD, PIN, UNKNOWN
    }

    data class Snapshot(
        val field: Field,
        val inputClass: Int,
        val variation: Int,
        val flags: Int,
        val imeAction: Int,
        val hasCustomAction: Boolean,
        val multiline: Boolean,
        val noPersonalizedLearning: Boolean
    ) {
        val isSensitive: Boolean get() = this.field == Field.PASSWORD || this.field == Field.PIN || this.field == Field.OTP
        val isStructured: Boolean get() = this.field in STRUCTURED
        val isUrlOnly: Boolean get() = this.field == Field.CONFIRMED_URL
        val shouldAutocorrect: Boolean get() = this.field !in NO_CORRECTION
        val shouldAutocapitalize: Boolean get() = this.field !in NO_CAPITALIZATION
        val shouldAutoSpace: Boolean get() = this.field !in NO_SPACING
        val shouldLearnPersonalizedText: Boolean get() = !noPersonalizedLearning && this.field !in NO_LEARNING
        val allowsProsePredictions: Boolean get() = this.field in PROSE_PREDICTIONS
        // Geometry is a semantic reservation, not evidence that the decoder has candidates.
        val reservesOrdinaryStrip: Boolean get() = this.field in ORDINARY_PROSE
        // Explicit live search/filter editors can replace their composing region on query updates.
        // Keep protected, URL-only and all non-search editors on the existing path.
        val shouldCommitSwipeDirectly: Boolean get() = this.field == Field.SEARCH &&
            (variation == InputType.TYPE_TEXT_VARIATION_FILTER ||
                flags and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0)

        /** Small stable cache identity; no hint text, package-private text, or user content. */
        val layoutIdentity: Int get() = (this.field.ordinal shl 24) or (inputClass shl 16) or
            (variation shl 8) or (flags and (InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED))
    }

    private val STRUCTURED = setOf(Field.CONFIRMED_URL, Field.COMBINED_ADDRESS_SEARCH, Field.AMBIGUOUS_URI,
        Field.EMAIL, Field.USERNAME, Field.POSTAL_ADDRESS, Field.IDENTIFIER, Field.TRACKING,
        Field.OTP, Field.PHONE, Field.INTEGER, Field.DECIMAL, Field.SIGNED_NUMBER, Field.SIGNED_DECIMAL,
        Field.DATE, Field.TIME, Field.DATETIME, Field.PASSWORD, Field.PIN)
    private val NO_CORRECTION = STRUCTURED + Field.SEARCH + Field.PERSON_NAME
    private val NO_CAPITALIZATION = setOf(Field.SEARCH, Field.CONFIRMED_URL, Field.AMBIGUOUS_URI, Field.EMAIL, Field.USERNAME, Field.PERSON_NAME,
        Field.IDENTIFIER, Field.TRACKING, Field.OTP, Field.PHONE, Field.INTEGER, Field.DECIMAL,
        Field.SIGNED_NUMBER, Field.SIGNED_DECIMAL, Field.DATE, Field.TIME, Field.DATETIME, Field.PASSWORD, Field.PIN)
    // Ambiguous URI editors may be browser search/address bars, so retain natural-language spacing.
    // Literal-token checks suppress automatic spacing when the live suffix is actually a URL.
    private val NO_SPACING = STRUCTURED - Field.COMBINED_ADDRESS_SEARCH - Field.AMBIGUOUS_URI
    private val NO_LEARNING = setOf(Field.CONFIRMED_URL, Field.AMBIGUOUS_URI, Field.EMAIL, Field.USERNAME, Field.PERSON_NAME,
        Field.IDENTIFIER, Field.TRACKING, Field.OTP, Field.PHONE, Field.INTEGER, Field.DECIMAL,
        Field.SIGNED_NUMBER, Field.SIGNED_DECIMAL, Field.DATE, Field.TIME, Field.DATETIME, Field.PASSWORD, Field.PIN)
    private val ORDINARY_PROSE = setOf(Field.GENERAL, Field.SEARCH, Field.AMBIGUOUS_URI,
        Field.COMBINED_ADDRESS_SEARCH)
    private val PROSE_PREDICTIONS = ORDINARY_PROSE + setOf(Field.EMAIL, Field.PERSON_NAME)

    private val otp = Regex("(?i)(?:^|[^a-z0-9])(?:otp(?:[ _-]?code)?|one[ _-]?time[ _-]?(?:code|password|passcode)|verification[ _-]?code|authentication[ _-]?code|2fa[ _-]?code)(?:$|[^a-z0-9])")
    private val email = Regex("(?i)e[ _-]?mail(?:[ _-]?address)?")
    private val username = Regex("(?i)(?:^|[^a-z0-9])(?:user(?:name)?|handle|screen[ _-]?name|account[ _-]?name)(?:$|[^a-z0-9])")
    private val personName = Regex("(?i)(?:^|[^a-z0-9])(?:first[ _-]?name|last[ _-]?name|given[ _-]?name|full[ _-]?name|surname|family[ _-]?name)(?:$|[^a-z0-9])")
    private val identifier = Regex("(?i)(?:^|[^a-z0-9])(?:order[ _-]?(?:id|number|no)|booking[ _-]?(?:id|reference|reference number)|ticket[ _-]?(?:id|number)|invoice[ _-]?(?:id|number)|reference[ _-]?(?:id|number)|tracking[ _-]?(?:id|number|code))(?:$|[^a-z0-9])")
    private val tracking = Regex("(?i)(?:^|[^a-z0-9])tracking[ _-]?(?:id|number|code)(?:$|[^a-z0-9])")
    private val address = Regex("(?i)(?:^|[^a-z0-9])(?:postal[ _-]?address|street[ _-]?address|address[ _-]?line)(?:$|[^a-z0-9])")
    private val search = Regex("(?i)(?:^|[^a-z0-9])(?:search|query|search[ _-]?term)(?:$|[^a-z0-9])")
    private val mediaSearchLabel = Regex("(?i)(?:search(?: for)? (?:gifs?|stickers?|emojis?|media)|(?:gifs?|stickers?|emojis?|media)[ _-]search)")
    private val urlOnly = Regex("(?i)(?:^|[^a-z0-9])(?:website[ _-]?url|url[ _-]?(?:only|address)?|web[ _-]?address|site[ _-]?url)(?:$|[^a-z0-9])")
    private val combinedAddress = Regex("(?i)(?:^|[^a-z0-9])(?:address[ _-]?or[ _-]?search|web[ _-]?search|address[ _-]?search)(?:$|[^a-z0-9])")
    private val omniboxFields = setOf("url_bar", "location_bar", "address_bar", "omnibox")
    private val pin = Regex("(?i)(?:^|[^a-z0-9])(?:pin|passcode)(?:$|[^a-z0-9])")
    private val credentialExclusions = Regex("(?i)credit|card|cvv|cvc|postal|zip")
    private val passwordVariations = setOf(InputType.TYPE_TEXT_VARIATION_PASSWORD,
        InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)
    private val otpExclusions = Regex("(?i)credit|card|cvv|cvc|pin|postal|zip")
    private val versionToken = Regex("(?i)v\\d+(?:\\.\\d+){1,5}")
    private val ipToken = Regex("\\d{1,3}(?:\\.\\d{1,3}){3}")
    private val dottedToken = Regex("[\\p{L}\\p{N}]+(?:[.+#][\\p{L}\\p{N}]+)+")
    private val codeToken = Regex("(?i)C(?:\\+\\+|#)")

    @JvmStatic fun classify(editor: EditorInfo?): Snapshot {
        if (editor == null) return Snapshot(Field.UNKNOWN, 0, 0, 0, 0, false, false, true)
        val type = editor.inputType
        val clazz = type and InputType.TYPE_MASK_CLASS
        val variation = type and InputType.TYPE_MASK_VARIATION
        val flags = type and InputType.TYPE_MASK_FLAGS
        val action = editor.imeOptions and EditorInfo.IME_MASK_ACTION
        val hintText = editor.hintText?.take(96)?.toString().orEmpty()
        val fieldName = editor.fieldName.orEmpty().take(64)
        val hint = (hintText + " " + fieldName).lowercase(Locale.ROOT)
        val noLearn = editor.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0
        val multi = type and (InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_IME_MULTI_LINE) != 0
        // Hints can contain prose instructions, not just a field label. Only
        // recognize exact semantic labels or a single-line field identifier.
        val label = hintText.trim().lowercase(Locale.ROOT)
            .replace(Regex("^(?:enter your|type your|confirm your|enter|type|your|confirm) +"), "")
            .trimEnd(':', '*', ' ')
        fun semantic(pattern: Regex): Boolean = pattern.matches(label) ||
            (!multi && pattern.containsMatchIn(fieldName.lowercase(Locale.ROOT)))
        fun snapshot(field: Field) = Snapshot(field, clazz, variation, flags, action,
            !editor.actionLabel.isNullOrEmpty(), multi, noLearn)
        if (clazz == InputType.TYPE_CLASS_TEXT && variation in passwordVariations) return snapshot(Field.PASSWORD)
        if (clazz == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD) return snapshot(Field.PIN)
        if ((clazz == InputType.TYPE_CLASS_TEXT || clazz == InputType.TYPE_CLASS_NUMBER) &&
            semantic(pin) && !credentialExclusions.containsMatchIn(hint)) return snapshot(Field.PIN)
        if ((clazz == InputType.TYPE_CLASS_TEXT || clazz == InputType.TYPE_CLASS_NUMBER) && semantic(otp) &&
            !otpExclusions.containsMatchIn(hint)) return snapshot(Field.OTP)
        if (clazz == InputType.TYPE_CLASS_TEXT && variation == InputType.TYPE_TEXT_VARIATION_URI) {
            val browserOmnibox = fieldName.lowercase(Locale.ROOT) in omniboxFields
            val explicitCombined = browserOmnibox || combinedAddress.containsMatchIn(hint) ||
                search.containsMatchIn(hint) || action == EditorInfo.IME_ACTION_SEARCH
            return snapshot(when {
                explicitCombined -> Field.COMBINED_ADDRESS_SEARCH
                semantic(urlOnly) -> Field.CONFIRMED_URL
                else -> Field.AMBIGUOUS_URI
            })
        }
        if (clazz == InputType.TYPE_CLASS_TEXT) {
            if (variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS ||
                ((variation == InputType.TYPE_TEXT_VARIATION_NORMAL || variation == InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT) &&
                    !multi && (email.matches(hintText.trim()) || email.matches(fieldName)))) return snapshot(Field.EMAIL)
            if (variation == InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS || semantic(address)) return snapshot(Field.POSTAL_ADDRESS)
            if (semantic(username) || (!multi && label in setOf("username or email", "email or username", "username or email address", "email address or username"))) return snapshot(Field.USERNAME)
            if (semantic(identifier)) return snapshot(if (semantic(tracking)) Field.TRACKING else Field.IDENTIFIER)
            if (semantic(personName) || variation == InputType.TYPE_TEXT_VARIATION_PERSON_NAME) return snapshot(Field.PERSON_NAME)
            if (semantic(search) || semantic(mediaSearchLabel) || action == EditorInfo.IME_ACTION_SEARCH || variation == InputType.TYPE_TEXT_VARIATION_FILTER) return snapshot(Field.SEARCH)
            return snapshot(Field.GENERAL)
        }
        if (clazz == InputType.TYPE_CLASS_PHONE) return snapshot(Field.PHONE)
        if (clazz == InputType.TYPE_CLASS_NUMBER) {
            if (flags and InputType.TYPE_NUMBER_FLAG_DECIMAL != 0)
                return snapshot(if (flags and InputType.TYPE_NUMBER_FLAG_SIGNED != 0) Field.SIGNED_DECIMAL else Field.DECIMAL)
            if (flags and InputType.TYPE_NUMBER_FLAG_SIGNED != 0) return snapshot(Field.SIGNED_NUMBER)
            return snapshot(Field.INTEGER)
        }
        if (clazz == InputType.TYPE_CLASS_DATETIME) return snapshot(when (variation) {
            InputType.TYPE_DATETIME_VARIATION_DATE -> Field.DATE
            InputType.TYPE_DATETIME_VARIATION_TIME -> Field.TIME
            else -> Field.DATETIME
        })
        return snapshot(Field.UNKNOWN)
    }

    /** Token-only protection. It never changes layout for the editor. */
    @JvmStatic fun isLiteralToken(token: String): Boolean {
        if (token.isEmpty() || token.length > 256 || token.any(Char::isWhitespace)) return false
        if (token.startsWith("@") || token.startsWith("#")) return token.length > 1 && token.drop(1).any(Char::isLetterOrDigit)
        if (token.contains("://") || token.contains('@') || token.contains('/') || token.contains('\\')) return true
        if (token.contains('_') || versionToken.matches(token) || codeToken.matches(token)) return true
        if (ipToken.matches(token) || dottedToken.matches(token)) return true
        if (token.length > 1 && token.all { it.isLetter() && it.isUpperCase() }) return true
        return token.any(Char::isLowerCase) && token.any(Char::isUpperCase) && token.drop(1).any(Char::isUpperCase)
    }

    /** Conservative manual punctuation: a dot/colon/hyphen may begin a structured token.
     * Only positive prose evidence can arm automatic space after ordinary punctuation.
     * Caller has already checked editor eligibility, locale and spacing preference.
     */
    @JvmStatic fun isUnambiguousProseSeparator(punctuation: Int): Boolean = when (punctuation) {
        ','.code, '!'.code, '?'.code, ';'.code, '،'.code, '؛'.code, '؟'.code, '！'.code, '？'.code -> true
        else -> false
    }

    @JvmStatic @JvmOverloads
    fun mayArmPunctuationSpace(prefix: CharSequence?, punctuation: Int, closingDoubleQuote: Boolean = false): Boolean {
        if (prefix.isNullOrEmpty()) return false
        val closeQuote = punctuation == '"'.code && closingDoubleQuote
        if (!closeQuote && !isUnambiguousProseSeparator(punctuation)) return false
        val end = prefix.length
        // A recognized closing quote or a comma after a balanced quoted phrase can
        // carry prose spacing. A quote next to JSON/code/path syntax is not prose.
        if (closeQuote || prefix[end - 1] == '"') {
            val bodyEnd = if (closeQuote) end else end - 1
            val quoteStart = prefix.lastIndexOf('"', bodyEnd - 1)
            if (quoteStart < 0) return false
            if (quoteStart > 0) {
                val previous = prefix[quoteStart - 1]
                if (!previous.isWhitespace() && previous !in ",!?;،؛؟") return false
            }
            return isPunctuationProse(prefix.subSequence(quoteStart + 1, bodyEnd), allowWhitespace = true)
        }
        var start = end
        while (start > 0 && !prefix[start - 1].isWhitespace()) start--
        if (start == end) return false
        val token = prefix.subSequence(start, end).toString()
        if (isLiteralToken(token) || token.any { it in "@#_=/\\<>[]{}()$+*|`" }) return false
        return isPunctuationProse(token.trimEnd('!', '?', ',', ';', '،', '؛', '؟', '！', '？'))
    }

    private fun isPunctuationProse(body: CharSequence, allowWhitespace: Boolean = false): Boolean =
        body.any(Char::isLetter) && body.all {
            it.isLetter() || Character.getType(it) == Character.NON_SPACING_MARK.toInt()
                    || Character.getType(it) == Character.COMBINING_SPACING_MARK.toInt()
                    || it == '\'' || it == '’' || (allowWhitespace && it.isWhitespace())
        }

    /** Bounded token-local protection for punctuation behavior in otherwise ordinary prose. */
    @JvmStatic fun isLiteralContextSuffix(text: CharSequence?): Boolean {
        if (text == null || text.isEmpty()) return false
        var end = text.length
        while (end > 0 && text[end - 1].isWhitespace()) end--
        var start = end
        while (start > 0 && !text[start - 1].isWhitespace()) start--
        if (start == end) return false
        val token = text.subSequence(start, end).toString().trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '}')
        return isLiteralToken(token)
    }
}
