// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.latin.utils.DiagnosticExportFormat
import org.junit.Assert.*
import org.junit.Test

class DiagnosticExportFormatTest {
    @Test fun agesRejectFutureAndBoundOldValues() {
        assertEquals("2", DiagnosticExportFormat.ageMinutes(1000, 121000))
        assertEquals("unknown", DiagnosticExportFormat.ageMinutes(2000, 1000))
        assertEquals("525600", DiagnosticExportFormat.ageMinutes(1, Long.MAX_VALUE))
    }

    @Test fun crashExportOmitsIdentityAndUntrustedLines() {
        val report = DiagnosticExportFormat.crashSummary("""
            timestamp_ms=1700000000000
            device=private_device
            thread=private_thread
            exception_1=java.lang.IllegalStateException
             at java.lang.Thread.run(Thread.java:1)
            private arbitrary message
            current_safe_state
            voice_active=fluid
            private_key=secret
        """.trimIndent(), 1700000060000)
        assertTrue(report.contains("crash_age_minutes=1"))
        assertTrue(report.contains("exception_1=java.lang.IllegalStateException"))
        assertTrue(report.contains("voice_active=fluid"))
        assertFalse(report.contains("private"))
        assertFalse(report.contains("1700000000000"))
    }

    @Test fun longCountersAreGroupedWithoutChangingTheirValue() {
        val report = DiagnosticExportFormat.groupCounters("count=4111111111111111\nother=42")
        assertEquals("count=4111_1111_1111_1111\nother=42", report)
        assertFalse(ClipboardEntityExtractor.excludeFromAutomaticHistory(report))
    }

    @Test fun safeReportStillUsesOrdinaryCredentialFilter() {
        assertTrue(ClipboardEntityExtractor.excludeFromAutomaticHistory("password: synthetic-secret"))
        assertTrue(ClipboardEntityExtractor.excludeFromAutomaticHistory("4111111111111111"))
        assertFalse(ClipboardEntityExtractor.excludeFromAutomaticHistory("brrBoard diagnostic report\nexit_age_minutes=2"))
    }

    @Test fun crashPrioritizesAppFramesAndKeepsUnknownBuildHonest() {
        val stored = buildString {
            appendLine("exception_1=java.lang.IllegalStateException")
            repeat(12) { appendLine(" at java.lang.Thread.run(Thread.java:1)") }
            appendLine(" at helium314.keyboard.latin.LatinIME.test(LatinIME.java:42)")
            appendLine("exception_2=java.lang.RuntimeException")
            appendLine("secret message")
        }
        val report = DiagnosticExportFormat.crashSummary(stored, 1000)
        assertTrue(report.contains("crash_build=unknown"))
        assertTrue(report.contains("crash_app_frame=present"))
        assertTrue(report.contains("exception_2=java.lang.RuntimeException"))
        assertFalse(report.contains("secret message"))
        assertEquals("unrecognized", DiagnosticExportFormat.exitReason(999))
        assertEquals("native_crash", DiagnosticExportFormat.exitReason(5))
        assertEquals("freezer", DiagnosticExportFormat.exitReason(14))
        assertEquals("package_state_change", DiagnosticExportFormat.exitReason(15))
        assertEquals("package_updated", DiagnosticExportFormat.exitReason(16))
        val clean = DiagnosticExportFormat.crashSummary("app_version=1.0.640", 1000)
        assertTrue(clean.contains("crash_details=none"))
    }
}
