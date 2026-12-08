// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin;

/** Content-free absolute editor selection validation for an explicit voice start. */
final class VoiceCaretEvidence {
    static final int UNAVAILABLE = -1;
    static final int RANGE = -2;

    private VoiceCaretEvidence() {}

    static int absolute(int offset, int start, int end, int length) {
        if (start < 0 || end < 0 || start > length || end > length) return UNAVAILABLE;
        if (start != end) return RANGE;
        if (offset < 0) return UNAVAILABLE;
        final long absolute = (long) offset + start;
        return absolute <= Integer.MAX_VALUE ? (int) absolute : UNAVAILABLE;
    }

    static boolean isStable(int candidate, int confirmed, int cachedStart, int cachedEnd,
            boolean sameConnection) {
        return sameConnection && candidate >= 0 && candidate == confirmed
                && candidate == cachedStart && candidate == cachedEnd;
    }
}
