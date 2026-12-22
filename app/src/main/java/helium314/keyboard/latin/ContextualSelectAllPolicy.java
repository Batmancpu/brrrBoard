// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin;

/** Content-free lower-bound evidence. Never claims an unknown full editor range. */
final class ContextualSelectAllPolicy {
    static final int THRESHOLD = 120;
    private ContextualSelectAllPolicy() {}

    static int probeLength(int start, int end) {
        if (start < 0 || end < 0) return 0;
        int low = Math.min(start, end), high = Math.max(start, end);
        if (low != high) return low == 0 ? 1 : 0;
        return 0;
    }

    static boolean shouldOffer(int start, int end, int after) {
        return shouldOffer(start, end, after, false);
    }

    static boolean shouldOffer(int start, int end, int after, boolean multiline) {
        if (start < 0 || end < 0) return false;
        int low = Math.min(start, end), high = Math.max(start, end);
        return low != high && (low > 0 || after > 0);
    }

    static boolean hasThreeLines(CharSequence before, CharSequence after) {
        int lines = 1;
        for (CharSequence part : new CharSequence[] {before, after}) {
            if (part == null || part.length() > THRESHOLD) continue;
            for (int i = 0; i < part.length(); i++)
                if (part.charAt(i) == '\n' && ++lines >= 3) return true;
        }
        return false;
    }
}
