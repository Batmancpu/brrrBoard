// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.emoji;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class EmojiStripPolicyTest {
    private List<String> rank(String text) {
        return EmojiStripPolicy.select(EmojiStripPolicy.reviewed(EmojiStripPolicy.normalize(text)),
                EmojiStripPolicy.DEFAULT_THRESHOLD);
    }

    @Test public void contemporaryMeaningAndCount() {
        assertEquals(List.of("🔥"), rank("the performance was fire"));
        assertEquals(List.of("😂", "😭", "💀"), rank("haha"));
        assertEquals(List.of("🎂", "🎉", "🥳"), rank("happy birthday"));
        assertEquals(List.of("🍕"), rank("let's order pizza"));
        assertEquals(List.of("🙏", "❤️"), rank("thanks"));
        assertEquals(List.of("💯"), rank("no cap"));
        assertEquals(List.of("🐐", "🔥"), rank("you are the goat"));
        assertEquals(List.of("🧢"), rank("that's cap"));
    }

    @Test public void suppressLiteralAndTechnicalContexts() {
        for (String context : List.of("the building is on fire", "explain the fire emoji",
                "I love this algorithm", "not so funny", "haha 😂", "x=haha",
                "the fire destroyed the building", "the goat", "translate happy birthday",
                "meet at 5 happy birthday", "https://example.com/haha"))
            assertTrue(context, rank(context).isEmpty());
        assertFalse(EmojiStripPolicy.allowLegacy("house is on fire", "on fire", "🔥", false, false));
    }

    @Test public void reviewedIdiomsPreserveOtherNegation() {
        assertEquals(List.of("😂", "😭", "💀"), rank("hasi nahi ruk rahi"));
        assertEquals(List.of("😂", "😭", "💀"), rank("can't stop laughing"));
        assertEquals(List.of("💅", "🔥"), rank("ate and left no crumbs"));
        assertEquals(List.of("🎂", "🎉", "🥳"), rank("janamdin mubarak"));
        assertEquals(List.of("🙏", "❤️"), rank("bahut shukriya"));
        for (String context : List.of("not happy birthday", "nahi chahiye pizza",
                "mazaak nahi tha", "not like he ate and left no crumbs",
                "explain hansi nahi ruk rahi", "no pizza"))
            assertTrue(context, rank(context).isEmpty());
    }

    @Test public void thresholdAndWidthNeverPad() {
        var birthday = EmojiStripPolicy.reviewed("happy birthday");
        assertEquals(3, EmojiStripPolicy.select(birthday, 540).size());
        assertEquals(1, EmojiStripPolicy.select(birthday, 690).size());
        assertTrue(EmojiStripPolicy.select(birthday, 790).isEmpty());
        assertEquals(3, EmojiStripPolicy.visibleCount(3, 104, 1f, 1f, false));
        assertEquals(2, EmojiStripPolicy.visibleCount(3, 75, 1f, 1f, false));
        assertEquals(1, EmojiStripPolicy.visibleCount(3, 40, 1f, 1f, false));
        assertEquals(0, EmojiStripPolicy.visibleCount(3, 20, 1f, 1f, false));
        assertEquals(2, EmojiStripPolicy.visibleCount(3, 104, 1f, 1f, true));
        assertEquals(1, EmojiStripPolicy.visibleCount(1, 104, 1f, 1f, false));
    }
}
