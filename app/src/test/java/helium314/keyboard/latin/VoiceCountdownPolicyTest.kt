// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import org.junit.Assert.*
import org.junit.Test

class VoiceCountdownPolicyTest {
    @Test fun capWarnsOnlyAtThirtySecondsAndSilenceOnlyAtFive() {
        assertNull(VoiceCountdownPolicy.warning(30_001L,5_001L))
        assertEquals(VoiceCountdownPolicy.Warning(30,false),VoiceCountdownPolicy.warning(30_000L, null))
        assertEquals(VoiceCountdownPolicy.Warning(5,true),VoiceCountdownPolicy.warning(100_000L,5000L))
        assertEquals(VoiceCountdownPolicy.Warning(3,true),VoiceCountdownPolicy.warning(100_000L,2999L))
        assertEquals(VoiceCountdownPolicy.Warning(1,true),VoiceCountdownPolicy.warning(100_000L,1L))
        assertEquals(VoiceCountdownPolicy.Warning(0,true),VoiceCountdownPolicy.warning(100_000L,0L))
        assertEquals(VoiceCountdownPolicy.Warning(2,false),VoiceCountdownPolicy.warning(1500L,4500L))
        assertEquals(VoiceCountdownPolicy.Warning(10,false),VoiceCountdownPolicy.warning(10_000L,null))
    }

    @Test fun recordingIsDrivenByAmplitudeNotTheDecorativeCarrier() {
        assertEquals(.10f,VoiceCountdownPolicy.recordingGlow(-1f),.0001f)
        assertEquals(.55f,VoiceCountdownPolicy.recordingGlow(.5f),.0001f)
        assertEquals(1f,VoiceCountdownPolicy.recordingGlow(2f),.0001f)
    }
}
