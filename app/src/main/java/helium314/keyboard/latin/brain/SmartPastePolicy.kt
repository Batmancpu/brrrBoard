// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.brain

import android.view.inputmethod.EditorInfo
import helium314.keyboard.latin.ClipboardEntityExtractor
import helium314.keyboard.latin.ClipboardTextCapacity
import java.net.URI

/** Deterministic local policy. No IO, editor queries, clipboard writes or content learning. */
object SmartPastePolicy {
    enum class Kind { TEXT, LINK, EMAIL, PHONE, ADDRESS, DATE, TRACKING, IDENTIFIER, OTP, RICH }
    enum class Destination { GENERAL, URL, EMAIL, PHONE, SEARCH, ADDRESS, DATE, TRACKING, IDENTIFIER, OTP, UNSUPPORTED }
    data class Candidate(val kind: Kind, val start: Int, val end: Int, val specific: Boolean = false)
    data class Decision(val candidate: Candidate, val destination: Destination, val lifetime: Long,
        val score: Int, val prominent: Boolean)
    private val street = Regex("(?i)\\b[0-9]{1,6}\\s+[\\p{L}0-9 .'-]{2,60}\\b(?:street|st\\.?|road|rd\\.?|avenue|ave\\.?|lane|ln\\.?|drive|sector|main road)\\b")
    private val date = Regex("(?<![0-9])(?:19|20)[0-9]{2}-(?:0[1-9]|1[0-2])-(?:0[1-9]|[12][0-9]|3[01])(?![0-9])")
    private val tracking = Regex("(?i)(?<![a-z0-9])(?:1Z[A-Z0-9]{16}|[A-Z]{2}[0-9]{9}[A-Z]{2})(?![a-z0-9])")
    private val identifier = Regex("(?i)\\b(?:order|reference|ticket|booking|invoice)\\s*(?:id|number|no\\.?)?\\s*[:#]\\s*([a-z0-9][a-z0-9-]{4,39})\\b")
    private val link = Regex("(?i)https?://[^\\s<>\"']{1,4090}")
    private val intentPatterns = mapOf(
        Kind.LINK to Regex("(?i)(?:here(?: is|'s) (?:the |a )?link|link (?:is|yeh hai|bhej)|(?:yeh|ye) link|url)\\s*[:=-]?\\s*$"),
        Kind.EMAIL to Regex("(?i)(?:my email(?: address)? is|email(?: id)?[: ]|mera email(?: hai)?)\\s*[:=-]?\\s*$"),
        Kind.PHONE to Regex("(?i)(?:call me at|my (?:phone|mobile|number)(?: number)? is|mera number(?: hai)?)\\s*[:=-]?\\s*$"),
        Kind.ADDRESS to Regex("(?i)(?:my address is|address|mera address(?: hai)?)\\s*[:=-]?\\s*$"),
        Kind.TRACKING to Regex("(?i)(?:tracking(?: number| id)?|tracking code)\\s*[:=-]?\\s*$"),
        Kind.DATE to Regex("(?i)(?:date is|date)\\s*[:=-]?\\s*$"),
        Kind.IDENTIFIER to Regex("(?i)(?:order|reference|ticket|booking|invoice) (?:id|number)\\s*[:=-]?\\s*$")
    )

    @JvmStatic fun isOtpEditor(editor: EditorInfo?): Boolean = destination(editor) == Destination.OTP

    @JvmStatic fun destination(editor: EditorInfo?): Destination {
        if (editor == null) return Destination.UNSUPPORTED
        val context = BrContextPolicy.classify(editor)
        if (context.noPersonalizedLearning || context.field == BrContextPolicy.Field.PASSWORD ||
            context.field == BrContextPolicy.Field.PIN) return Destination.UNSUPPORTED
        return when (context.field) {
            BrContextPolicy.Field.OTP -> Destination.OTP
            BrContextPolicy.Field.PHONE -> Destination.PHONE
            BrContextPolicy.Field.DATE, BrContextPolicy.Field.TIME, BrContextPolicy.Field.DATETIME -> Destination.DATE
            BrContextPolicy.Field.CONFIRMED_URL -> Destination.URL
            // Combined and uncertain URI editors can accept search prose. Preserve the whole
            // clip instead of slicing a URL-like entity from ordinary query text.
            BrContextPolicy.Field.AMBIGUOUS_URI, BrContextPolicy.Field.COMBINED_ADDRESS_SEARCH,
            BrContextPolicy.Field.SEARCH -> Destination.SEARCH
            BrContextPolicy.Field.EMAIL -> Destination.EMAIL
            BrContextPolicy.Field.POSTAL_ADDRESS -> Destination.ADDRESS
            BrContextPolicy.Field.TRACKING -> Destination.TRACKING
            BrContextPolicy.Field.IDENTIFIER -> Destination.IDENTIFIER
            BrContextPolicy.Field.INTEGER, BrContextPolicy.Field.DECIMAL, BrContextPolicy.Field.SIGNED_NUMBER,
            BrContextPolicy.Field.SIGNED_DECIMAL -> Destination.UNSUPPORTED
            BrContextPolicy.Field.GENERAL, BrContextPolicy.Field.PERSON_NAME -> Destination.GENERAL
            BrContextPolicy.Field.USERNAME -> Destination.UNSUPPORTED
            else -> Destination.UNSUPPORTED
        }
    }

    /** Only one explicit labelled code or an all-digit 4–8 digit copy. No unrelated digit extraction. */
    @JvmStatic fun copiedOtp(text: String): Candidate? {
        val range = ClipboardEntityExtractor.verificationCodeRange(text) ?: return null
        return Candidate(Kind.OTP, range.first, range.last + 1, true)
    }

    private fun exactUrl(value: String): Boolean = try {
        val uri = URI(value)
        uri.host != null && uri.rawUserInfo == null &&
            (uri.scheme.equals("http", true) || uri.scheme.equals("https", true))
    } catch (_: Exception) { false }

    /** All offsets refer to the exact unmodified copy. Candidates are bounded; no network. */
    @JvmStatic fun classify(text: String): List<Candidate> {
        if (!ClipboardTextCapacity.accepts(text) || text.isBlank() ||
            ClipboardEntityExtractor.excludeFromAutomaticHistory(text)) return emptyList()
        return classifyValidated(text)
    }

    /** Only for the manager's current exact ordinary-text privacy receipt. */
    internal fun classifyValidated(text: String): List<Candidate> {
        if (text.isBlank()) return emptyList()
        if (text.length > ClipboardEntityExtractor.MAX_CHARS)
            return listOf(Candidate(Kind.TEXT, 0, text.length))
        val out = ArrayList<Candidate>()
        fun add(kind: Kind, start: Int, end: Int) {
            if (out.size < ClipboardEntityExtractor.MAX_ENTITIES && start >= 0 && end > start &&
                out.none { start < it.end && end > it.start }) out.add(Candidate(kind, start, end, true))
        }
        for (match in link.findAll(text)) {
            val raw = match.value
            val value = if (match.range.first == 0 && match.range.last == text.lastIndex) raw
                else raw.trimEnd('.', ',', ';', '!', ')', ']', '}')
            if (exactUrl(value)) add(Kind.LINK, match.range.first, match.range.first + value.length)
        }
        for (match in date.findAll(text)) {
            val bits = match.value.split('-')
            val y = bits[0].toInt(); val mo = bits[1].toInt(); val d = bits[2].toInt()
            val max = when (mo) { 2 -> if (y % 4 == 0 && (y % 100 != 0 || y % 400 == 0)) 29 else 28
                4, 6, 9, 11 -> 30; else -> 31 }
            if (d <= max) add(Kind.DATE, match.range.first, match.range.last + 1)
        }
        for (match in tracking.findAll(text)) add(Kind.TRACKING, match.range.first, match.range.last + 1)
        for (match in identifier.findAll(text)) match.groups[1]?.let { add(Kind.IDENTIFIER, it.range.first, it.range.last + 1) }
        for (match in street.findAll(text)) add(Kind.ADDRESS, match.range.first, match.range.last + 1)
        for (entity in ClipboardEntityExtractor.extract(text)) {
            val kind = when (entity.kind) {
                ClipboardEntityExtractor.Kind.EMAIL -> Kind.EMAIL
                ClipboardEntityExtractor.Kind.PHONE -> Kind.PHONE
                else -> continue
            }
            add(kind, entity.start, entity.end)
        }
        // Keep the original as a distinct action; a general message is never silently sliced.
        val whole = out.firstOrNull { it.start == 0 && it.end == text.length }?.kind ?: Kind.TEXT
        return listOf(Candidate(whole, 0, text.length)) + out
    }

    fun intent(kind: Kind, cachedSuffix: String): Boolean =
        intentPatterns[kind]?.containsMatchIn(cachedSuffix.takeLast(96)) == true

    fun preferredCandidate(candidates: List<Candidate>, dest: Destination): Candidate? {
        if (dest == Destination.UNSUPPORTED || candidates.isEmpty()) return null
        val expected = required(dest)
        return if (expected == null) candidates.first()
            else candidates.filter { it.kind == expected }.distinctBy { it.start to it.end }.singleOrNull()
    }

    private fun required(destination: Destination): Kind? = when (destination) {
        Destination.URL -> Kind.LINK; Destination.EMAIL -> Kind.EMAIL; Destination.PHONE -> Kind.PHONE
        Destination.ADDRESS -> Kind.ADDRESS; Destination.DATE -> Kind.DATE
        Destination.TRACKING -> Kind.TRACKING; Destination.IDENTIFIER -> Kind.IDENTIFIER
        Destination.OTP -> Kind.OTP; else -> null
    }

    /** In a structured field, only a single unambiguous compatible entity may be offered. */
    fun decide(candidates: List<Candidate>, dest: Destination, age: Long, suffix: String,
               activeTyping: Boolean, learned: Int, chromeEligible: Boolean): Decision? {
        if (age < 0 || dest == Destination.UNSUPPORTED || candidates.isEmpty()) return null
        val expected = required(dest)
        val candidate = preferredCandidate(candidates, dest) ?: return null
        val strong = expected != null
        val lifetime = when {
            dest == Destination.OTP -> 60_000L
            strong -> 180_000L
            else -> 180_000L
        }
        if (age >= lifetime) return null
        val fresh = when { age < 15_000 -> 25; age < 60_000 -> 15; else -> 5 }
        // Mixed messages still paste whole in general editors; a matching
        // embedded entity can strengthen the relevance without slicing it.
        val wanted = intent(candidate.kind, suffix) ||
            (!strong && candidates.any { intent(it.kind, suffix) })
        val compatibility = if (strong) 35 else 30
        val intentScore = when { wanted -> 25; !activeTyping && age < 15_000 -> 25; !activeTyping -> 15; else -> 0 }
        val score = (compatibility + fresh + intentScore + 10 + learned.coerceIn(-5,5)).coerceIn(0,100)
        val idleGeneral = dest == Destination.GENERAL && !activeTyping && suffix.isEmpty()
        if (score < 50 && !chromeEligible && !idleGeneral) return null
        return Decision(candidate, dest, lifetime, score, chromeEligible || dest == Destination.OTP || idleGeneral || score >= 80)
    }
}

