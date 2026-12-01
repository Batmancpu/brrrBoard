// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import org.junit.Assert.*
import org.junit.Test

class VoiceRecoveryDeliverySafetyTest {
    @Test fun VR_T25_T26_T29_ambiguousDestinationRequiresConsent() {
        for (bits in 0..15) {
            val original = bits and 1 != 0
            val partial = bits and 2 != 0
            val unknown = bits and 4 != 0
            val duplicate = bits and 8 != 0
            assertEquals(bits != 1, VoiceRecoveryDeliverySafety.requiresConfirmation(original, partial, unknown, duplicate))
        }
    }
}
