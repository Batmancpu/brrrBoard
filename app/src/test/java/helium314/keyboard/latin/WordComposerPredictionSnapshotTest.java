// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
public class WordComposerPredictionSnapshotTest {
    @Test public void snapshotOwnsPrefixAndPointers() {
        WordComposer live = new WordComposer();
        live.setTypedWordCacheForTests("hel");
        live.addInputPointerForTest(0,10,20);
        WordComposer snapshot = live.snapshotForSuggestions();
        live.setTypedWordCacheForTests("hello");
        live.getInputPointers().getXCoordinates()[0] = 99;
        assertEquals("hel",snapshot.getTypedWord());
        assertEquals(10,snapshot.getInputPointers().getXCoordinates()[0]);
        assertEquals(99,live.getInputPointers().getXCoordinates()[0]);
    }
}
