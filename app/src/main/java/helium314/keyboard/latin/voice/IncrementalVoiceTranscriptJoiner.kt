// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

/**
 * Session-owned incremental equivalent of VoiceTranscriptJoiner. Only the last six
 * words can overlap the next window. The committed prefix is never tokenized again.
 * Call from one serialized worker.
 */
internal class IncrementalVoiceTranscriptJoiner {
    private val prefix = StringBuilder()
    private val tail = ArrayList<String>(7)
    private var allowOverlap = true

    fun append(part: String, discontinuity: Boolean = false): String {
        if (discontinuity) allowOverlap = false
        val right = part.trim().split(WHITESPACE).filter { it.isNotBlank() }
        if (right.isEmpty()) return snapshot()
        val max = if (allowOverlap) minOf(6, tail.size, right.size) else 0
        val overlap = (max downTo 1).firstOrNull { count ->
            (0 until count).all { i ->
                val leftWord = normalized(tail[tail.size - count + i])
                leftWord.isNotEmpty() && leftWord == normalized(right[i])
            }
        } ?: 0
        for (i in overlap until right.size) {
            tail.add(right[i])
            if (tail.size > 6) {
                if (prefix.isNotEmpty()) prefix.append(' ')
                prefix.append(tail.removeAt(0))
            }
        }
        allowOverlap = true
        return snapshot()
    }

    private fun snapshot(): String = buildString {
        append(prefix)
        for (word in tail) {
            if (isNotEmpty()) append(' ')
            append(word)
        }
    }

    fun clear() {
        prefix.setLength(0)
        tail.clear()
        allowOverlap = true
    }

    private fun normalized(token: String) = token.lowercase().trim { !it.isLetterOrDigit() }

    private companion object {
        val WHITESPACE = Regex("\\s+")
    }
}
