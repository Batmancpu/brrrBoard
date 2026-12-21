// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils;

import java.util.concurrent.atomic.AtomicLongArray;

/** Process-local, non-overlapping input dispatch duration bins. */
public final class KeyDispatchHistogram {
    private static final long[] LIMITS_NS = {1_000_000, 2_000_000, 4_000_000, 8_000_000,
            16_000_000, 32_000_000, 64_000_000, 128_000_000, 256_000_000, 1_000_000_000};
    private final AtomicLongArray bins = new AtomicLongArray(LIMITS_NS.length + 1);
    public void record(long ns) {
        if (ns < 0) return;
        int bin = 0;
        while (bin < LIMITS_NS.length && ns > LIMITS_NS[bin]) bin++;
        bins.incrementAndGet(bin);
    }
    public long[] snapshot() {
        long[] values = new long[bins.length()];
        for (int i = 0; i < values.length; i++) values[i] = bins.get(i);
        return values;
    }
    /** Returns the upper bound in ms, -1 for no samples, -2 for overflow. */
    public static long percentileBound(long[] counts, int percent) {
        if (counts.length != LIMITS_NS.length + 1 || percent < 1 || percent > 100) return -1;
        long total = 0;
        for (long count : counts) {
            if (count < 0 || count > Long.MAX_VALUE - total) return -1;
            total += count;
        }
        if (total == 0) return -1;
        long rank = total / 100 * percent + (total % 100 * percent + 99) / 100;
        long seen = 0;
        for (int i = 0; i < counts.length; i++) {
            seen += counts[i];
            if (seen >= rank) return i < LIMITS_NS.length ? LIMITS_NS[i] / 1_000_000 : -2;
        }
        return -1;
    }
    public String report() {
        long[] values = snapshot();
        long total = 0;
        for (long count : values) total += count;
        return "dispatch_histogram_scope=process bins_ms_le_1_2_4_8_16_32_64_128_256_1000_over="
                + java.util.Arrays.toString(values) + " samples=" + total
                + " p50_upper_ms=" + percentileBound(values, 50)
                + " p95_upper_ms=" + percentileBound(values, 95)
                + " p99_upper_ms=" + percentileBound(values, 99)
                + " (-1=no_samples,-2=overflow)\n";
    }
}
