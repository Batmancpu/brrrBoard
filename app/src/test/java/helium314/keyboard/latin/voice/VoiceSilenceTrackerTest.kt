// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import org.junit.Assert.*
import org.junit.Test

class VoiceSilenceTrackerTest {
    private val second = PrivateVoiceChunker.BYTES_PER_SECOND

    private fun feed(t: VoiceSilenceTracker, from: Int, through: Int, speech: Boolean?) {
        for (s in from..through) {
            t.captured(second, speech == true, s*1000L)
            t.analyzed(second, speech)
        }
    }

    @Test fun twentySecondsOfConfirmedSilenceAndSpeechResumption() {
        val t=VoiceSilenceTracker()
        feed(t,1,14,false)
        assertEquals(6000L,t.remainingMs(14_000L))
        feed(t,15,19,false)
        assertEquals(1000L,t.remainingMs(19_000L))
        // Speech resumes before neural analysis. Don't stop on the old quiet receipt.
        t.captured(second,true,20_000L)
        assertNull(t.remainingMs(20_000L))
        t.analyzed(second,true)
        assertEquals(20_000L,t.remainingMs(20_000L))
        feed(t,21,40,false)
        assertEquals(0L,t.remainingMs(40_000L))
    }

    @Test fun replayedSilenceDoesNotCountAsFreshSilence() {
        val t = VoiceSilenceTracker(25L * second)
        repeat(25) { t.analyzed(second, false) }
        assertNull(t.remainingMs(0L))
        feed(t, 1, 19, false)
        assertEquals(1000L, t.remainingMs(19_000L))
        feed(t, 20, 20, false)
        assertEquals(0L, t.remainingMs(20_000L))
    }

    @Test fun unavailableOrLaggingAnalysisCannotStopRecording() {
        val t=VoiceSilenceTracker()
        assertNull(t.remainingMs(0))
        feed(t,1,20,false)
        assertEquals(0L,t.remainingMs(20_000L))
        assertNull(t.remainingMs(20_600L))
        t.captured(3*second,false,23_000L)
        assertNull(t.remainingMs(23_000L))
        t.analyzed(3*second,null)
        assertEquals(20_000L,t.remainingMs(23_000L))
        feed(t,24,42,false)
        assertEquals(1000L,t.remainingMs(42_000L))
    }
}
