// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.brain

import org.junit.Assert.assertEquals
import org.junit.Test

class SwipeEngineStatusTest {
    @Test fun differentiatesActualCandidateSourcesFromSelectedEngine() {
        assertEquals("FUTO candidates", SwipeEngineStatus.describeContribution("bundled", false, true))
        assertEquals("Google-compatible native candidates", SwipeEngineStatus.describeContribution("google_imported", true, false))
        assertEquals("Bundled native candidates", SwipeEngineStatus.describeContribution("bundled", true, false))
        assertEquals("Google-compatible native + FUTO candidates", SwipeEngineStatus.describeContribution("google_system", true, true))
        assertEquals("No primary decoder candidate (fallback may apply)", SwipeEngineStatus.describeContribution("bundled", false, false))
    }
}
