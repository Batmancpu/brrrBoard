// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.emoji;

import org.junit.Test;
import static org.junit.Assert.*;

public class EmojiSequencePreferencesTest {
    private static final long NOW = 1800000000000L;
    @Test public void requiresSettledEvidenceAndCanReverse() {
        EmojiSequencePreferences p = new EmojiSequencePreferences();
        int id = EmojiStripPolicy.intentId(EmojiStripPolicy.normalize("happy birthday"));
        assertTrue(id > 0);
        assertEquals(0, EmojiStripPolicy.emojiIndex(id, "🎂"));
        p.note(id, 0, 0, 1, NOW);
        p.note(id, 0, 0, 1, NOW + 1);
        assertEquals(EmojiSequencePreferences.Mode.NEUTRAL, p.mode(id, 0, NOW + 2));
        p.note(id, 0, 0, 1, NOW + 2);
        assertEquals(EmojiSequencePreferences.Mode.STOP, p.mode(id, 0, NOW + 3));
        for (int i = 0; i < 8; i++) p.note(id, 0, 0, 2, NOW + 4 + i);
        assertEquals(EmojiSequencePreferences.Mode.REPEAT, p.mode(id, 0, NOW + 20));
        for (int i = 0; i < 20; i++) p.note(id, 0, 1, 2, NOW + 21 + i);
        assertEquals(EmojiSequencePreferences.Mode.MIX, p.mode(id, 0, NOW + 50));
        assertEquals(EmojiSequencePreferences.Mode.NEUTRAL,
                p.mode(id, 0, NOW + 46L * 86400000L));
    }

    @Test public void roundTripAndRejectUnknownIds() {
        BrrEmojiPatternModel model = new BrrEmojiPatternModel();
        int id = EmojiStripPolicy.intentId(EmojiStripPolicy.normalize("happy birthday"));
        for (int i = 0; i < 3; i++) model.sequences.note(id, 0, 0, 1, NOW);
        model.sequences.note(99, 0, 0, 1, NOW);
        String encoded = model.serialize(NOW);
        assertFalse(encoded.contains("birthday"));
        BrrEmojiPatternModel copy = new BrrEmojiPatternModel();
        copy.deserialize(encoded + "s.99.0\t3\t0\t0\t0\t0\t0\t" + NOW + "\n", NOW);
        assertEquals(EmojiSequencePreferences.Mode.STOP, copy.sequences.mode(id, 0, NOW));
        copy.deserialize("v2\n", NOW);
        assertEquals(EmojiSequencePreferences.Mode.NEUTRAL, copy.sequences.mode(id, 0, NOW));
    }
}
