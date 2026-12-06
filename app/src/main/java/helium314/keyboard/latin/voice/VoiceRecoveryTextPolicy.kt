// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

/** Conservative prefix reconciliation for explicit recovered transcript insertion. */
internal object VoiceRecoveryTextPolicy {
    @JvmStatic
    fun missingTail(transcript: String, textBeforeCursor: String?): String {
        if (transcript.length <= MIN_OVERLAP || textBeforeCursor.isNullOrEmpty()) return transcript
        val bound = minOf(MAX_CONTEXT, transcript.length, textBeforeCursor.length)
        val minimum = maxOf(MIN_OVERLAP, transcript.length / 4)
        for (overlap in bound downTo minimum) {
            if (transcript.regionMatches(0, textBeforeCursor, textBeforeCursor.length - overlap, overlap))
                return transcript.substring(overlap)
        }
        return transcript
    }

    private const val MIN_OVERLAP = 32
    private const val MAX_CONTEXT = 16_384
}
