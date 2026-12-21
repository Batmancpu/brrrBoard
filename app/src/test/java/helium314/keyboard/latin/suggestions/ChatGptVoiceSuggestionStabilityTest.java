// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.suggestions;
import static org.junit.Assert.*;
import static helium314.keyboard.latin.suggestions.ChatGptVoiceSuggestionStability.Origin.*;
import org.junit.Test;
public final class ChatGptVoiceSuggestionStabilityTest {
    private final ChatGptVoiceSuggestionStability p = new ChatGptVoiceSuggestionStability();
    @Test public void isolatedHostEditSettlesWithoutReplayingWords() {
        p.anchor(20,20,true);
        assertEquals(HOST_EDIT,p.noteUnexpectedSelection(20,20,28,28,true,false,1000));
        assertTrue(p.shouldSuppress(1499));
        assertFalse(p.shouldSuppress(1500));
        assertTrue(p.settleHostEdit(1500));
        assertEquals(NONE,p.origin());
    }
    @Test public void repeatedHostEditsSuppressUntilIdleOrManualOrSwipe() {
        for (var local : new ChatGptVoiceSuggestionStability.Origin[]{MANUAL,SWIPE}) {
            p.resetEditor(); p.anchor(10,10,true);
            p.noteUnexpectedSelection(10,10,15,15,true,false,1000);
            assertEquals(EXTERNAL_DICTATION,p.noteUnexpectedSelection(15,15,20,20,true,true,1600));
            assertTrue(p.shouldSuppress(2799));
            assertFalse(p.shouldSuppress(2800));
            p.noteLocal(local,1700); assertFalse(p.shouldSuppress(1700));
        }
    }
    @Test public void inferredSpeechRecoversAfterIdleAndOrdinaryEchoDoesNotLatch() {
        p.anchor(10,10,true);
        p.noteUnexpectedSelection(10,10,15,15,true,false,1000);
        assertEquals(EXTERNAL_DICTATION,p.noteUnexpectedSelection(15,15,20,20,true,true,1600));
        assertTrue(p.settleHostEdit(2800));
        assertEquals(NONE,p.origin());
        assertEquals(HOST_EDIT,p.noteUnexpectedSelection(20,20,21,21,true,false,3000));
        assertEquals(HOST_EDIT,p.noteUnexpectedSelection(21,21,22,22,true,false,3200));
        assertTrue(p.settleHostEdit(3700));
    }
    @Test public void cursorAndUnknownEndAreNotVoiceEvidence() {
        p.anchor(4,4,false);
        assertEquals(CURSOR,p.noteUnexpectedSelection(4,4,20,20,true,false,1000));
        assertEquals(CURSOR,p.noteUnexpectedSelection(20,20,5,5,false,false,1300));
        assertEquals(CURSOR,p.noteUnexpectedSelection(5,5,2,8,false,false,1600));
        assertFalse(p.shouldSuppress(1600));
    }
    @Test public void clipboardAndExpectedLocalEchoAreDistinct() {
        p.anchor(2,2,true); p.noteLocal(CLIPBOARD,1000);
        p.noteExpectedSelection(2,2,42,42);
        assertEquals(CLIPBOARD,p.origin());
        assertFalse(p.shouldSuppress(1001));
        assertEquals(CLIPBOARD,p.noteUnexpectedSelection(42,42,43,43,true,false,1100));
    }
    @Test public void actualBoardLifecycleAndFinalText() {
        p.beginBoardDictation(); assertTrue(p.shouldSuppress(100000));
        p.noteLocal(MANUAL, 100001);
        assertTrue(p.isBoardActive()); assertTrue(p.shouldSuppress(100001));
        assertTrue(p.endBoardDictation()); assertFalse(p.shouldSuppress(100002));
        p.noteBoardText(); assertTrue(p.shouldSuppress(100002));
        p.noteLocal(MANUAL,100003); assertFalse(p.shouldSuppress(100003));
    }
    @Test public void delayedMatchingLocalCaretIsNotInferredDictation() {
        ChatGptVoiceSuggestionStability p = new ChatGptVoiceSuggestionStability();
        p.anchor(10,10,true);
        p.noteLocal(MANUAL,1000);
        assertEquals(MANUAL,p.noteUnexpectedSelection(10,10,11,11,true,false,true,1400));
        assertFalse(p.shouldSuppress(1400));
        assertEquals(HOST_EDIT,p.noteUnexpectedSelection(11,11,15,15,true,true,false,1600));
        assertTrue(p.shouldSuppress(1600));
    }

    @Test public void nonComposingBurstHasBoundedQuietPeriod() {
        p.anchor(0,0,true);
        assertEquals(HOST_EDIT,p.noteUnexpectedSelection(0,0,1,1,true,false,1000));
        assertEquals(HOST_EDIT,p.noteUnexpectedSelection(1,1,2,2,true,false,1250));
        assertEquals(EXTERNAL_DICTATION,p.noteUnexpectedSelection(2,2,3,3,true,false,1750));
        assertTrue(p.shouldSuppress(2950));
        assertTrue(p.shouldSuppress(3750));
        assertFalse(p.shouldSuppress(4150));
        assertTrue(p.settleHostEdit(5750));
        p.noteLocal(MANUAL,6000);
        assertFalse(p.shouldSuppress(6000));
    }
    @Test public void resetRevokesEditorAndPrivacyState() {
        p.anchor(2,2,true);
        p.noteUnexpectedSelection(2,2,10,10,true,false,1000);
        p.noteUnexpectedSelection(10,10,15,15,true,false,1200);
        p.resetEditor(); assertFalse(p.shouldSuppress(1201));
        assertEquals(CURSOR,p.noteUnexpectedSelection(15,15,20,20,true,false,1300));
        p.beginBoardDictation(); p.resetEditor(); assertFalse(p.isBoardActive());
        assertFalse(p.endBoardDictation());
    }

    @Test public void pauseMatrixWithAndWithoutComposingSpans() {
        for (boolean composing : new boolean[]{false, true}) {
            for (long pause : new long[]{250, 500, 1200, 2000, 4000, 8000}) {
                p.resetEditor();
                p.anchor(0, 0, true);
                p.noteUnexpectedSelection(0, 0, 1, 1, true, composing, 1000);
                p.noteUnexpectedSelection(1, 1, 2, 2, true, composing, 1100);
                p.noteUnexpectedSelection(2, 2, 3, 3, true, composing, 1200);
                long quiet = composing ? 1200 : 2400;
                assertEquals("composing=" + composing + " pause=" + pause,
                        pause < quiet, p.shouldSuppress(1200 + pause));
                if (pause >= quiet) {
                    assertTrue(p.settleHostEdit(1200 + pause));
                    assertFalse(p.settleHostEdit(1201 + pause));
                }
                p.noteLocal(MANUAL, 1201 + pause);
                assertFalse(p.shouldSuppress(1201 + pause));
            }
        }
    }
}
