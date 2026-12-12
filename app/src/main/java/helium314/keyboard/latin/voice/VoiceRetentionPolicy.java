// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice;

/** Bounded, deterministic policy. Never an ASR accuracy or scheduling change. */
public final class VoiceRetentionPolicy {
    public static final long DEFAULT_MS = 90_000L;
    public static final long RARE_MS = 20_000L;
    public static final long REPEATED_MS = 150_000L;
    public static final long MAX_OBSERVATION_GAP_MS = 30 * 60_000L;
    private VoiceRetentionPolicy() {}

    // Signed evidence decays toward zero with contrary observations.
    public static int update(int evidence, long gapMs) {
        evidence = Math.max(-8, Math.min(8, evidence));
        if (gapMs <= 0 || gapMs > MAX_OBSERVATION_GAP_MS) return evidence;
        if (gapMs <= 120_000L) return Math.min(8, evidence + 2);
        if (gapMs >= 240_000L) return Math.max(-8, evidence - 2);
        return evidence > 0 ? evidence - 1 : evidence < 0 ? evidence + 1 : 0;
    }

    public static long timeout(int evidence, boolean restricted, boolean pressure, boolean call) {
        if (call) return 0;
        if (restricted || pressure || evidence <= -4) return RARE_MS;
        if (evidence >= 4) return REPEATED_MS;
        return DEFAULT_MS;
    }

    public static boolean shouldRelease(int activeSessions, boolean purgeRequested, long idleMs, long timeoutMs) {
        return activeSessions == 0 && (purgeRequested || idleMs >= timeoutMs);
    }
}
