// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

class IncrementalVoiceTranscriptJoinerTest {
    @Test fun everyPartialAndFinalMatchesOriginalJoiner() {
        val samples = listOf("", "  ", "no no", "very very good", "haan haan",
            "we're ready", "ready, set", "set go!", "Android GitHub", "github.com",
            "नमस्ते दुनिया", "one two three four five six seven eight", "eight", "🙂")
        val random = Random(172026)
        for (size in listOf(0, 1, 2, 10, 30, 100)) {
            repeat(12) {
                val joiner = IncrementalVoiceTranscriptJoiner()
                val parts = ArrayList<String>()
                val gaps = HashSet<Int>()
                repeat(size) { index ->
                    val part = samples[random.nextInt(samples.size)]
                    val gap = index > 0 && random.nextInt(7) == 0
                    if (gap) gaps.add(index)
                    parts.add(part)
                    val expected = VoiceTranscriptFormatter.format(VoiceTranscriptJoiner.merge(parts, gaps))
                    assertEquals(expected, VoiceTranscriptFormatter.format(joiner.append(part, gap)))
                }
                joiner.clear()
                assertEquals("no no", joiner.append("no no"))
            }
        }
    }

    @Test fun blankPartDoesNotEraseGapOrIntentionalRepetition() {
        val joiner = IncrementalVoiceTranscriptJoiner()
        assertEquals("no no", joiner.append("no no"))
        assertEquals("no no", joiner.append("", discontinuity = true))
        assertEquals("no no no", joiner.append("no"))
        assertEquals("no no no yes", joiner.append("no yes"))
    }
}
