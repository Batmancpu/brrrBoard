// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import java.text.BreakIterator
import java.util.Locale

/** No retry after an attempted mutation. Full confirmation is distinct from a
 * bounded selection/suffix receipt and from merely accepted dispatch. */
object ClipboardPasteTransaction {
    const val DIRECT_UTF16 = 400000
    private const val CHUNK_UTF16 = 128000
    private const val RECEIPT_CHARS = 4096
    enum class Outcome(val mayHaveDispatched: Boolean, val verified: Boolean) {
        REJECTED(false,false), FAILED(false,false), ACCEPTED_UNVERIFIED(true,false),
        RECEIPT_VERIFIED(true,true), CONFIRMED(true,true), PARTIAL(true,false), AMBIGUOUS(true,false)
    }
    data class Receipt(val start: Int, val end: Int, val before: String)
    interface Host {
        fun current(): Boolean
        fun receipt(before: Int): Receipt?
        fun beginBatch(): Boolean
        fun endBatch()
        fun commit(text: String): Boolean
    }
    private fun unsafeBoundary(text: String, at: Int): Boolean {
        if (at <= 0 || at >= text.length) return false
        if (Character.isLowSurrogate(text[at]) || text[at-1] == '\u200d' ||
            text[at] == '\u200d' || (text[at-1] == '\r' && text[at] == '\n')) return true
        val next = Character.codePointAt(text,at)
        val type = Character.getType(next)
        return type == Character.NON_SPACING_MARK.toInt() ||
            type == Character.COMBINING_SPACING_MARK.toInt() ||
            type == Character.ENCLOSING_MARK.toInt() ||
            next in 0x1f3fb..0x1f3ff || next in 0xfe00..0xfe0f || next in 0xe0100..0xe01ef
    }
    internal fun chunks(text: String): List<IntRange>? {
        if (!ClipboardTextCapacity.accepts(text)) return null
        if (text.length <= DIRECT_UTF16) return listOf(0 until text.length)
        val iterator = BreakIterator.getCharacterInstance(Locale.ROOT)
        iterator.setText(text)
        val out = ArrayList<IntRange>()
        var start = 0
        while (start < text.length) {
            var end = minOf(text.length,start + CHUNK_UTF16)
            if (end < text.length) {
                if (!iterator.isBoundary(end)) end = iterator.preceding(end)
                while (end > start && unsafeBoundary(text,end)) end = iterator.preceding(end)
            }
            if (end <= start) return null
            out.add(start until end)
            start = end
        }
        return out
    }
    @JvmStatic fun execute(text: String, host: Host): Outcome {
        val ranges = chunks(text) ?: return Outcome.REJECTED
        if (!host.current()) return Outcome.REJECTED
        val initial = runCatching { host.receipt(0) }.getOrNull()
            ?.takeIf { it.start >= 0 && it.end >= it.start }
        val multi = ranges.size > 1
        if (multi && initial == null) return Outcome.REJECTED
        if (multi && !runCatching { host.beginBatch() }.getOrDefault(false)) return Outcome.REJECTED
        var accepted = 0
        var allExact = true
        try {
            for ((index,range) in ranges.withIndex()) {
                if (!host.current()) return if (accepted == 0) Outcome.REJECTED else Outcome.PARTIAL
                val piece = text.substring(range.first,range.last+1)
                val sent = try { host.commit(piece) } catch (_: RuntimeException) {
                    return if (accepted == 0) Outcome.AMBIGUOUS else Outcome.PARTIAL
                }
                if (!sent) {
                    if (accepted > 0) return Outcome.PARTIAL
                    val after = runCatching { host.receipt(0) }.getOrNull()
                    return if (host.current() && initial != null && after != null &&
                        initial.start == after.start && initial.end == after.end) Outcome.FAILED else Outcome.AMBIGUOUS
                }
                accepted++
                if (!host.current()) return if (multi) Outcome.PARTIAL else Outcome.AMBIGUOUS
                val n = minOf(piece.length,RECEIPT_CHARS)
                val receipt = runCatching { host.receipt(n) }.getOrNull()
                val expected = initial?.let { it.start.toLong() + range.last + 1L }
                val verified = receipt != null && expected != null && expected <= Int.MAX_VALUE &&
                    receipt.start.toLong() == expected && receipt.end == receipt.start &&
                    receipt.before.endsWith(piece.takeLast(n))
                if (!verified) {
                    if (multi && index < ranges.lastIndex) return Outcome.PARTIAL
                    return if (multi) Outcome.PARTIAL else if (receipt == null || initial == null)
                        Outcome.ACCEPTED_UNVERIFIED else Outcome.AMBIGUOUS
                }
                allExact = allExact && n == piece.length
            }
            return if (allExact) Outcome.CONFIRMED else Outcome.RECEIPT_VERIFIED
        } finally {
            if (multi) runCatching { host.endBatch() }
        }
    }
}