// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils;

import org.junit.Test;
import static org.junit.Assert.*;

public class KeyDispatchHistogramTest {
    @Test public void boundariesAndOverflowAreExclusive() {
        KeyDispatchHistogram h = new KeyDispatchHistogram();
        assertEquals(-1, KeyDispatchHistogram.percentileBound(h.snapshot(), 50));
        h.record(1_000_000); h.record(1_000_001); h.record(8_000_000); h.record(1_000_000_001);
        long[] bins = h.snapshot();
        assertEquals(1, bins[0]); assertEquals(1, bins[1]);
        assertEquals(1, bins[3]); assertEquals(1, bins[bins.length - 1]);
        assertEquals(2, KeyDispatchHistogram.percentileBound(bins, 50));
        assertEquals(-2, KeyDispatchHistogram.percentileBound(bins, 95));
    }
}
