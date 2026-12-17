// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.internal;

/** Content-free cadence for optional outgoing preview overlap. */
public final class PreviewCadence {
    private long last = -1;
    private int rapidIntervals;

    public boolean onPress(long time) {
        long gap = last < 0 ? Long.MAX_VALUE : time - last;
        last = time;
        if (gap < 0 || gap >= 220) rapidIntervals = 0;
        else if (gap <= 100) rapidIntervals = Math.min(3, rapidIntervals + 1);
        else rapidIntervals = Math.max(0, rapidIntervals - 1);
        return rapidIntervals >= 3;
    }

    public void clear() { last = -1; rapidIntervals = 0; }
}
