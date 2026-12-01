// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class SwipeImportAttemptDiagnosticsTest {
    @Test fun rejectedCandidateSurvivesCleanupAndNewAttemptClearsOldEvidence() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.protectedPrefs()
        SwipeDiagnostics.beginImport(context)
        val selected = File.createTempFile("swipe-diag-", ".so", context.cacheDir)
        try {
            selected.writeBytes(byteArrayOf(1, 2, 3))
            SwipeDiagnostics.recordImportCandidate(context, selected, "test-checksum")
            SwipeDiagnostics.recordImportStage(context, "validating candidate")
            SwipeDiagnostics.recordImportFailure(context, IOException("bad ELF"))
        } finally {
            selected.delete()
        }
        assertTrue(prefs.getString("swipe_diag_import_candidate", "").orEmpty().contains("bytes=3"))
        assertTrue(prefs.getString("swipe_diag_import_candidate", "").orEmpty().contains("elf_valid=false"))
        assertEquals("failed at validating candidate", prefs.getString("swipe_diag_import_stage", null))
        assertTrue(prefs.getString("swipe_diag_import_trace", "").orEmpty().contains("failure: IOException"))
        SwipeDiagnostics.beginImport(context)
        assertEquals(null, prefs.getString("swipe_diag_import_candidate", null))
        assertEquals(null, prefs.getString("swipe_diag_import_error", null))
    }

    @Test fun rollbackDoesNotReplaceFailedCandidateLoadResult() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.protectedPrefs()
        val checksum = "a".repeat(64)
        SwipeDiagnostics.beginImport(context)
        SwipeDiagnostics.recordImportSuccess(context, checksum)
        SwipeDiagnostics.recordCandidateLoad(context, checksum, UnsatisfiedLinkError("missing symbol"))
        SwipeDiagnostics.recordImportRollback(context, "previous approved library loaded")
        SwipeDiagnostics.recordCandidateLoad(context, "b".repeat(64), null)
        assertTrue(prefs.getString("swipe_diag_import_native", "").orEmpty().contains("missing symbol"))
        assertEquals("previous approved library loaded", prefs.getString("swipe_diag_import_rollback", null))
    }
}
