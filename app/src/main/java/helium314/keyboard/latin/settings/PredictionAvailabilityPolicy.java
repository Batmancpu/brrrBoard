// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.settings;

/** Independent generation and default geometry decisions; no package or view identity. */
public final class PredictionAvailabilityPolicy {
    private PredictionAvailabilityPolicy() {}
    public static boolean dictionaryEligible(boolean protectedEditor, boolean userEnabled,
            boolean hostAllowsWords, boolean alwaysShowOverride) {
        return !protectedEditor && userEnabled && (hostAllowsWords || alwaysShowOverride);
    }
    /** An explicit compatibility choice applies only to ordinary, unprotected prose. */
    public static boolean compatibilityOverride(boolean protectedEditor, boolean privateOrNoLearning,
            boolean ordinaryProse, boolean hostAllows, Boolean profileEnabled, boolean profileAlways) {
        return !protectedEditor && !privateOrNoLearning && ordinaryProse && !hostAllows
                && Boolean.TRUE.equals(profileEnabled) && profileAlways;
    }
    /** Search display can honor host hints independently of ordinary prose. */
    public static boolean searchOverride(boolean mayOverride, boolean search, boolean respectHost) {
        return mayOverride && search && !respectHost;
    }
    public static boolean reserveOrdinaryHeader(boolean protectedEditor, boolean ordinaryEditor,
            boolean explicitlyHidden) {
        return !protectedEditor && ordinaryEditor && !explicitlyHidden;
    }
}
