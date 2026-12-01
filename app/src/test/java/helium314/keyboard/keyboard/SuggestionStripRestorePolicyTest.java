// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard;
import org.junit.Test;
import static org.junit.Assert.*;
public class SuggestionStripRestorePolicyTest {
    @Test public void restoresHiddenStripOnNormalAlphabetFastSwitch() {
        assertTrue(SuggestionStripRestorePolicy.shouldRestore(true, false, false, false));
        assertTrue(SuggestionStripRestorePolicy.shouldRestore(true, true, false, false));
    }
    @Test public void respectsSearchAndUserHiddenToolbar() {
        assertFalse(SuggestionStripRestorePolicy.shouldRestore(true, false, false, true));
        assertFalse(SuggestionStripRestorePolicy.shouldRestore(false, false, false, false));
        assertFalse(SuggestionStripRestorePolicy.shouldRestore(true, true, true, false));
    }

    @Test public void actualTypingRestoresOnlyEligibleAlphabetStrip() {
        assertTrue(SuggestionStripRestorePolicy.canRestoreOnTyping(true,true,false,true));
        assertFalse(SuggestionStripRestorePolicy.canRestoreOnTyping(false,true,false,true));
        assertFalse(SuggestionStripRestorePolicy.canRestoreOnTyping(true,false,false,true));
        assertFalse(SuggestionStripRestorePolicy.canRestoreOnTyping(true,true,true,true));
        assertFalse(SuggestionStripRestorePolicy.canRestoreOnTyping(true,true,false,false));
    }
    @Test public void ordinaryReservationRestoresWithoutDictionaryResult() {
        assertTrue(SuggestionStripRestorePolicy.canRestoreOrdinaryHeader(true,true,false,true,false));
        assertTrue(SuggestionStripRestorePolicy.canRestoreOrdinaryHeader(true,true,false,false,true));
        assertFalse(SuggestionStripRestorePolicy.canRestoreOrdinaryHeader(true,true,true,true,true));
        assertFalse(SuggestionStripRestorePolicy.canRestoreOrdinaryHeader(true,true,false,false,false));
    }
    @Test public void delayedEmojiSearchExitMustNotHideActiveTypingSuggestions() {
        assertTrue(SuggestionStripRestorePolicy.canEmojiBrowseHideStrip(true, false));
        assertFalse(SuggestionStripRestorePolicy.canEmojiBrowseHideStrip(true, true));
        assertFalse(SuggestionStripRestorePolicy.canEmojiBrowseHideStrip(false, false));
        assertFalse(SuggestionStripRestorePolicy.canEmojiBrowseHideStrip(false, true));
    }
}
