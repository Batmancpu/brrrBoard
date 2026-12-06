// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import kotlin.test.Test
import kotlin.test.assertEquals

class VoiceRecoveryTextPolicyTest {
    @Test fun removesOnlyAnExactDeliveredPrefixAtTheCursor() {
        val transcript = "The first complete sentence has already been delivered. Now the missing sentence."
        val delivered = transcript.substring(0, transcript.indexOf(" Now"))
        assertEquals(" Now the missing sentence.", VoiceRecoveryTextPolicy.missingTail(transcript, "notes: $delivered"))
    }

    @Test fun leavesTextAloneWhenTheCursorDoesNotEndWithItsPrefix() {
        val transcript = "A complete recovered sentence that should remain intact."
        assertEquals(transcript, VoiceRecoveryTextPolicy.missingTail(transcript, "Unrelated editor content."))
    }

    @Test fun leavesShortMatchesAloneToAvoidCoincidentalTrimming() {
        val transcript = "A long transcript with a meaningful first section and a second section."
        assertEquals(transcript, VoiceRecoveryTextPolicy.missingTail(transcript, "The cursor ends with a meaningful first section"))
    }
}
