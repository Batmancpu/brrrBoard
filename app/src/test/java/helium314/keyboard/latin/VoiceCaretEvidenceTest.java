// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin;

import org.junit.Test;
import static org.junit.Assert.*;

public class VoiceCaretEvidenceTest {
    @Test public void attachmentConvertedToEmptyEditor() {
        assertEquals(0, VoiceCaretEvidence.absolute(0, 0, 0, 0));
    }

    @Test public void partialWindowUsesAbsoluteOffsetNotSuffixLength() {
        assertEquals(120001, VoiceCaretEvidence.absolute(120000, 1, 1, 2));
    }

    @Test public void rejectsSelectedTextAndMalformedCoordinates() {
        assertEquals(VoiceCaretEvidence.RANGE, VoiceCaretEvidence.absolute(0, 1, 0, 2));
        assertEquals(VoiceCaretEvidence.RANGE, VoiceCaretEvidence.absolute(-1, 0, 1, 2));
        assertEquals(VoiceCaretEvidence.UNAVAILABLE, VoiceCaretEvidence.absolute(-1, 0, 0, 2));
        assertEquals(VoiceCaretEvidence.UNAVAILABLE, VoiceCaretEvidence.absolute(0, -1, -1, 2));
        assertEquals(VoiceCaretEvidence.UNAVAILABLE, VoiceCaretEvidence.absolute(0, 3, 3, 2));
        assertEquals(VoiceCaretEvidence.UNAVAILABLE, VoiceCaretEvidence.absolute(Integer.MAX_VALUE, 1, 1, 2));
    }

    @Test public void recoveredCaretMustRemainStableAcrossCacheRefresh() {
        assertTrue(VoiceCaretEvidence.isStable(0, 0, 0, 0, true));
        assertTrue(VoiceCaretEvidence.isStable(120001, 120001, 120001, 120001, true));
        assertFalse(VoiceCaretEvidence.isStable(0, 1, 0, 0, true));
        assertFalse(VoiceCaretEvidence.isStable(0, -1, 0, 0, true));
        assertFalse(VoiceCaretEvidence.isStable(0, 0, -1, -1, true));
        assertFalse(VoiceCaretEvidence.isStable(0, 0, 0, 1, true));
        assertFalse(VoiceCaretEvidence.isStable(0, 0, 0, 0, false));
    }
}
