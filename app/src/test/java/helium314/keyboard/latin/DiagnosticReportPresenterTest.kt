// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.latin.utils.DiagnosticReportPresenter
import org.junit.Assert.*
import org.junit.Test

class DiagnosticReportPresenterTest {
    @Test fun oversizedAndMalformedReportsUseExplicitExport() {
        assertFalse(DiagnosticReportPresenter.requiresExport("safe report"))
        assertTrue(DiagnosticReportPresenter.requiresExport("x".repeat(ClipboardTextCapacity.MAX_CLIP_BYTES + 1)))
        assertTrue(DiagnosticReportPresenter.requiresExport("\uD800"))
        assertFalse(DiagnosticReportPresenter.requiresExport("timestamp=1234567890123"))
    }
}
