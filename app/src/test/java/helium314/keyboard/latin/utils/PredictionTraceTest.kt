// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.os.Looper
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class PredictionTraceTest {
    @Test fun settledFailuresSurviveBoundaryChurnAndRejectLateCallbacks() {
        PredictionTrace.clear()
        PredictionTrace.begin(1, true, 0, true, false, false, false)
        PredictionTrace.started(1, 1)
        PredictionTrace.finished(1, 1, PredictionTrace.Stage.PREFIX_ONLY)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300))
        repeat(100) { PredictionTrace.begin(1, true, 0, true, false, false, true) }
        PredictionTrace.started(1, 2)
        PredictionTrace.started(1, 3)
        PredictionTrace.finished(1, 2, PredictionTrace.Stage.ALTERNATIVES)
        PredictionTrace.finished(1, 3, PredictionTrace.Stage.ALTERNATIVES)
        assertTrue(PredictionTrace.report().contains("failed_demand=1 reason=PREFIX_ONLY"))
        assertTrue(PredictionTrace.report().contains("late_callbacks=1"))
        PredictionTrace.begin(2, true, 0, true, false, true, false)
        assertFalse(PredictionTrace.report().contains("failed_demand="))
    }

    @Test fun supersededPrefixIsNotReportedAsSettledFailure() {
        PredictionTrace.clear()
        PredictionTrace.begin(1, true, 0, true, false, false, false)
        PredictionTrace.started(1, 1)
        PredictionTrace.finished(1, 1, PredictionTrace.Stage.PREFIX_ONLY)
        PredictionTrace.started(1, 2)
        PredictionTrace.finished(1, 2, PredictionTrace.Stage.ALTERNATIVES)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300))
        assertFalse(PredictionTrace.report().contains("failed_demand="))
        PredictionTrace.clear()
    }
}
