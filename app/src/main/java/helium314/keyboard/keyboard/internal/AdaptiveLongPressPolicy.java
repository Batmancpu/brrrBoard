// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.internal;

/** Editor-local, content-free hysteresis for explicitly enabled ordinary popup holds. */
public final class AdaptiveLongPressPolicy {
    private int samples, successes, adjustment;
    public int timeout(int baseline, boolean eligible) {
        if (!eligible || baseline <= 0) return baseline;
        return Math.max(Math.min(baseline, 150), baseline + baseline * adjustment / 100);
    }
    public void observe(boolean selected) {
        samples++;
        if (selected) successes++;
        if (samples < 8) return;
        // A canceled selection warrants a slower hold; shorten cautiously only after
        // a full window of unambiguous selections. No content or raw timing is stored.
        if (successes <= 5) adjustment = Math.min(15, adjustment + 5);
        else if (successes == 8) adjustment = Math.max(-15, adjustment - 5);
        samples = successes = 0;
    }
    public void clear() { samples = successes = adjustment = 0; }
}
