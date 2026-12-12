// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils;

/** Pure time-accounting helpers, independent of Android and device wall-clock changes. */
public final class PerformanceWindow {
    public static final long HOUR_MS = 3_600_000L;
    public static final int HOURS = 24;
    private PerformanceWindow() {}
    public static long bucket(long wallMs) { return Math.floorDiv(wallMs, HOUR_MS); }
    public static boolean inWindow(long bucket, long current) {
        return bucket <= current && bucket >= current - HOURS + 1;
    }
    public static boolean validInterval(long wallDelta, long elapsedDelta, long cpuDelta, int processors) {
        return wallDelta > 0 && elapsedDelta > 0 && elapsedDelta <= HOURS * HOUR_MS
                && Math.abs(wallDelta - elapsedDelta) <= 5_000L
                && cpuDelta >= 0 && cpuDelta <= elapsedDelta * Math.max(1, processors) + 1_000L;
    }
    // Proportionally attribute CPU across an interval that crossed an hour boundary.
    // Not evidence of instantaneous or per-core use; the total stays exact apart from clipping.
    public static long apportioned(long total, long offset, long length, long interval) {
        if (interval <= 0 || length <= 0 || offset < 0 || offset + length > interval) return 0;
        return total * (offset + length) / interval - total * offset / interval;
    }
}
