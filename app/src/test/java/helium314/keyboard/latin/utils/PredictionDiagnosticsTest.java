// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils;
import org.junit.Test;
import static org.junit.Assert.*;
public class PredictionDiagnosticsTest {
    @Test public void boundedReportCannotContainUnknownReasonOrUnboundedHistory() {
        PredictionDiagnostics.newEditor();
        PredictionDiagnostics.prediction("arbitrary sensitive content", true, false, false);
        assertFalse(PredictionDiagnostics.report().contains("arbitrary sensitive content"));
        assertTrue(PredictionDiagnostics.report().contains("reason=OTHER"));
        for (int n = 0; n < 100; n++)
            PredictionDiagnostics.geometry(n, 20, 20, n, 20, PredictionDiagnostics.Owner.EMPTY, false);
        assertTrue(PredictionDiagnostics.report().split("\n").length <= 49);
        assertTrue(PredictionDiagnostics.report().contains("strip=99x20"));
        assertFalse(PredictionDiagnostics.report().contains("strip=0x20 "));
    }
    @Test public void privateBoundaryPurgesAndRejectsEventsUntilNextEditor() {
        PredictionDiagnostics.newEditor();
        PredictionDiagnostics.geometry(11, 12, 13, 14, 15, PredictionDiagnostics.Owner.WORDS, false);
        PredictionDiagnostics.privateBoundary();
        PredictionDiagnostics.geometry(99, 12, 13, 14, 15, PredictionDiagnostics.Owner.WORDS, false);
        assertFalse(PredictionDiagnostics.report().contains("strip="));
        PredictionDiagnostics.newEditor();
        PredictionDiagnostics.geometry(22, 12, 13, 14, 15, PredictionDiagnostics.Owner.WORDS, false);
        assertTrue(PredictionDiagnostics.report().contains("strip=22x12"));
    }

    @Test public void consecutiveIdenticalBoundariesCoalesceButDecisionsSeparateThem() {
        PredictionDiagnostics.privateBoundary();
        PredictionDiagnostics.newEditor(false);
        for (int n = 0; n < 100; n++) PredictionDiagnostics.newEditor(true);
        String report = PredictionDiagnostics.report();
        assertTrue(report.contains("boundary editor_session count=1"));
        assertTrue(report.contains("boundary restart count=100"));
        assertTrue(report.split("\n").length <= 49);

        PredictionDiagnostics.prediction("WORDS", true, false, false);
        PredictionDiagnostics.newEditor(true);
        report = PredictionDiagnostics.report();
        assertTrue(report.contains("prediction reason=WORDS"));
        assertTrue(report.endsWith("boundary restart count=1\n"));
    }
}
