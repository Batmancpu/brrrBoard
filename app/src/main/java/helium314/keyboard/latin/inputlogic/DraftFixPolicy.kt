// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.inputlogic

/**
 * Bounded, explicit prose cleanup. Ranges refer to the original UTF-16 text.
 * Anything outside the small reviewed English subset is left untouched.
 */
object DraftFixPolicy {
    const val MAX_CHARS = 2048
    data class Edit(val start: Int, val end: Int, val replacement: String, val review: Boolean)
    data class Proposal(val text: String, val edits: List<Edit>) {
        val needsReview: Boolean get() = edits.any { it.review }
    }
    private val prose = Regex("[A-Za-z ,.!?]+")
    // Restrict mechanical changes to reviewed English prose. Unknown words,
    // names and Roman Hindi remain untouched.
    private val words = Regex("[A-Za-z]+")
    private val reviewedWords = setOf(
        "hello", "there", "friend", "please", "send", "the", "file", "today", "thank", "you",
        "for", "your", "help", "we", "they", "is", "are", "ready", "here", "late",
        "welcome", "right", "this", "that", "it", "was", "a", "good", "morning", "see",
        "soon", "can", "meet", "at", "in", "on", "our", "message", "thanks"
    )
    private val doubleSpace = Regex("(?<=[A-Za-z]) {2}(?=[A-Za-z])")
    private val beforeComma = Regex("(?<=[A-Za-z]) (?=,)")
    private val agreement = Regex("^(They|We|You) (is|are) (ready|here|late|welcome|right)(\\.)?$")

    fun propose(original: String): Proposal? {
        if (original.isEmpty() || original.length > MAX_CHARS || !prose.matches(original) ||
            "   " in original || ".." in original || "!!" in original || "??" in original ||
            original.count { it == '.' } > 1 || original.count { it == ',' } > 1) return null
        if (words.findAll(original).any { it.value.lowercase() !in reviewedWords }) return null
        val edits = ArrayList<Edit>()
        for (match in doubleSpace.findAll(original)) {
            edits.add(Edit(match.range.first, match.range.last + 1, " ", false))
        }
        for (match in beforeComma.findAll(original)) {
            edits.add(Edit(match.range.first, match.range.last + 1, "", false))
        }
        // Agreement is reviewed only for a complete, narrowly recognized clause.
        val clause = agreement.matchEntire(original)
        if (clause != null) {
            val verb = clause.groups[2]!!
            if (verb.value == "is") edits.add(Edit(verb.range.first, verb.range.last + 1, "are", true))
            if (clause.groups[4] == null) edits.add(Edit(original.length, original.length, ".", true))
        }
        if (edits.isEmpty()) return null
        edits.sortBy { it.start }
        if (edits.zipWithNext().any { (a, b) -> a.end > b.start }) return null
        val result = buildString {
            var cursor = 0
            for (edit in edits) {
                append(original, cursor, edit.start)
                append(edit.replacement)
                cursor = edit.end
            }
            append(original, cursor, original.length)
        }
        if (result.length > MAX_CHARS) return null
        return Proposal(result, edits)
    }
}
