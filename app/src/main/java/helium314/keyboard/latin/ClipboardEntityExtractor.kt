// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

/** Bounded local parser. Returns offsets, not copied entity strings. Never opens URLs. */
object ClipboardEntityExtractor {
    const val MAX_CHARS = 4096
    const val MAX_ENTITIES = 8
    enum class Kind(val label: String) { LINK("Link"), EMAIL("Email"), PHONE("Phone"), CODE("Verification code") }
    data class Entity(val kind: Kind, val start: Int, val end: Int)
    private val link = Regex("(?i)https?://[^\\s<>\"']{1,512}")
    private val email = Regex("(?i)(?<![\\w.+-])[a-z0-9._%+-]{1,64}@[a-z0-9-]{1,63}(?:\\.[a-z0-9-]{1,63}){1,5}(?![\\w.-])")
    private val phone = Regex("(?<![\\w])(?:\\+\\d{1,3}[ -]?)?(?:\\(?\\d{2,5}\\)?[ .-]?){2,5}\\d{2,5}(?![\\w])")
    private val code = Regex("(?i)\\b(?:otp|verification code|one[ -]time(?: password| code| passcode)?|authentication code|2fa code|security code|passcode)\\b(?:[ \\t:=#-]{0,8}is)?[ \\t:=#-]{0,16}(\\d{4,8})(?!\\d)")
    private val reverseCode = Regex("(?i)(?<!\\d)(\\d{4,8})[ \\t]{1,8}(?:is[ \\t]{1,8})?(?:your[ \\t]{1,8})?(?:otp|verification code|authentication code|2fa code|security code|one[ -]time(?: code| password| passcode))\\b")
    private val secret = Regex("(?i)\\b(?:password|passwd|passphrase|recovery[ -]+(?:code|key|phrase)|private[ -]+key|api[ _-]?key|access[ -]+token|secret[ -]+key|credit[ -]card|debit[ -]card|card[ \\t-]+(?:security[ \\t-]+code|verification[ \\t-]+(?:code|value)|code|pin|number|cvv2?|cvc2?)|cvv2?|cvc2?|cid|backup[ -]+code)\\b([ \\t:=#-]{1,16})(is[ \\t]{1,8})?(\\S{1,256})")
    // Payment-card verification values and recovery credentials are never SMS OTPs.
    private val nonOtpCredential = Regex("(?i)\\b(?:credit[ -]card|debit[ -]card|card[ \\t-]+(?:security[ \\t-]+code|verification[ \\t-]+(?:code|value)|code|pin|number|cvv2?|cvc2?)|cvv2?|cvc2?|cid|recovery|backup[ -]code|api[ _-]key)\\b")
    private val bareCode = Regex("\\s*\\d{4,8}\\s*")
    private val card = Regex("(?<!\\d)(?:\\d[ -]?){13,19}(?!\\d)")
    private val pem = Regex("(?i)-----BEGIN [A-Z0-9 ]{0,48}PRIVATE KEY-----")
    private val bearer = Regex("(?i)\\bbearer[ \\t]+[a-z0-9._~+/=-]{8,}")
    private val credentialParameter = Regex("(?i)[?&#](?:access[_-]?token|refresh[_-]?token|id[_-]?token|token|api[_-]?key|password|passwd|secret|signature|auth|code|key)=")
    // Full URL security scan is independent of the short entity parser.
    private val securityLink = Regex("(?i)https?://[^\\s<>\"']+")
    // A prose mention is not itself a card/recovery credential. Keep the strict
    // term-only gate for OTP extraction, and require a value for ordinary history.
    // Narrow, auditable prose exceptions apply only without an assignment
    // delimiter. Unknown values and explicit assignments stay blocked.
    private val proseWords = setOf("policy", "policies", "handling", "management", "rotation", "storage",
        "validation", "requirements", "protection", "security", "values", "format", "generation",
        "configuration", "must", "should", "required", "are", "not", "and", "or", "in", "for",
        "with", "without", "never", "only", "from", "to", "as", "when", "during", "example", "examples",
        "leakage", "data", "procedures", "procedure", "screening", "detection", "classification",
        "compatibility", "usage", "access", "settings", "rules", "restrictions", "permissions")
    private fun labeledSecret(text: CharSequence): Boolean = secret.findAll(text).any { match ->
        val separator = match.groupValues[1]
        val value = match.groupValues[3]
        if (match.groupValues[2].isNotEmpty() || separator.any { it == ':' || it == '=' || it == '#' }) true
        else {
            val word = value.trimEnd('.', ',', ';', '!', '?').lowercase(java.util.Locale.ROOT)
            !(word in proseWords && word.all { it in 'a'..'z' })
        }
    }
    private fun hasSecret(text: CharSequence): Boolean {
        if (labeledSecret(text) || pem.containsMatchIn(text) || bearer.containsMatchIn(text)) return true
        return securityLink.findAll(text).any { match ->
            if (match.range.last - match.range.first >= 8192) return@any true
            val uri = try { java.net.URI(match.value) } catch (_: Exception) { null }
            uri?.rawUserInfo != null || credentialParameter.containsMatchIn(match.value) ||
                (uri != null && credentialParameter.containsMatchIn("?" + (uri.query ?: "") + "#" + (uri.fragment ?: "")))
        }
    }
    private fun luhn(digits: String): Boolean {
        if (digits.length !in 13..19) return false
        var sum = 0
        var twice = false
        for (ch in digits.reversed()) {
            val n = ch - '0'
            val v = if (twice) n * 2 else n
            sum += if (v > 9) v - 9 else v
            twice = !twice
        }
        return sum % 10 == 0
    }
    /** Conservative auto-history gate, not a claim to identify every secret. */
    fun excludeFromAutomaticHistory(text: CharSequence): Boolean {
        if (!ClipboardTextCapacity.accepts(text)) return true
        return code.containsMatchIn(text) || reverseCode.containsMatchIn(text) || bareCode.matches(text) || hasSecret(text) ||
            card.findAll(text).any { luhn(it.value.filter { c -> c in '0'..'9' }) }
    }
    /** Explicitly copied OTP only; ordinary history and ambient suggestions still reject codes. */
    fun verificationCodeRange(text: String): IntRange? {
        if (text.isBlank() || text.length > 512 ||
            nonOtpCredential.containsMatchIn(text) ||
            card.findAll(text).any { luhn(it.value.filter { c -> c in '0'..'9' }) }) return null
        if (bareCode.matches(text)) {
            val start = text.indexOfFirst { it in '0'..'9' }
            val end = text.indexOfLast { it in '0'..'9' }
            return if (start >= 0 && end >= start) start..end else null
        }
        // Do not surface a code from a link, credential-bearing message or multiple candidate codes.
        if (link.containsMatchIn(text)) return null
        val matches = (code.findAll(text) + reverseCode.findAll(text))
            .filter { it.groups[1] != null }.distinctBy { it.groups[1]!!.range }.take(2).toList()
        val match = matches.singleOrNull() ?: return null
        if (hasSecret(text.removeRange(match.range))) return null
        return match.groups[1]?.range
    }

    fun extract(text: CharSequence): List<Entity> {
        if (text.isEmpty() || text.length > MAX_CHARS || hasSecret(text)) return emptyList()
        val out = ArrayList<Entity>(MAX_ENTITIES)
        fun add(kind: Kind, start: Int, end: Int) {
            if (out.size < MAX_ENTITIES && start < end && out.none { start < it.end && end > it.start })
                out.add(Entity(kind, start, end))
        }
        for (m in code.findAll(text)) m.groups[1]?.let { add(Kind.CODE, it.range.first, it.range.last + 1) }
        for (m in reverseCode.findAll(text)) m.groups[1]?.let { add(Kind.CODE, it.range.first, it.range.last + 1) }
        for (m in link.findAll(text)) {
            val value = m.value.trimEnd('.', ',', ';', '!', '?', ')', ']', '}')
            val uri = try { java.net.URI(value) } catch (_: Exception) { null }
            if (uri?.host != null && uri.userInfo == null && uri.query == null && uri.fragment == null)
                add(Kind.LINK, m.range.first, m.range.first + value.length)
        }
        for (m in email.findAll(text)) add(Kind.EMAIL, m.range.first, m.range.last + 1)
        for (m in phone.findAll(text)) {
            val digits = m.value.filter { it in '0'..'9' }
            if (digits.length in 7..15 && !luhn(digits)) add(Kind.PHONE, m.range.first, m.range.last + 1)
        }
        return out.sortedBy { it.start }
    }
}
