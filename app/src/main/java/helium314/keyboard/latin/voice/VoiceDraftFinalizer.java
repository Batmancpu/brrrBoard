// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice;

/** One finalization mutation at most. Host acknowledgement is never a disposal receipt. */
public final class VoiceDraftFinalizer {
    private VoiceDraftFinalizer() {}
    public enum Outcome {
        FINALIZED_EXISTING_DRAFT, REPLACED_VERIFIED, HOST_STATE_AMBIGUOUS,
        HOST_REJECTED_DRAFT_PRESERVED, HOST_REJECTED_CONTENT_MISSING, DESTINATION_CHANGED
    }
    public interface Host {
        boolean current();
        boolean draftMatches();
        boolean ownsComposition();
        boolean finish();
        boolean replace();
        boolean finalMatches();
    }
    public static Outcome deliver(Host host, String draft, String target) {
        try {
            if (!host.current()) return Outcome.DESTINATION_CHANGED;
            if (draft.isEmpty() || target.isEmpty() || !host.draftMatches())
                return Outcome.HOST_STATE_AMBIGUOUS;
            boolean equal = draft.equals(target);
            if (!equal && !host.ownsComposition()) return Outcome.HOST_STATE_AMBIGUOUS;
            if (!host.current()) return Outcome.DESTINATION_CHANGED;
            boolean accepted;
            try { accepted = equal ? host.finish() : host.replace(); }
            catch (RuntimeException ignored) { accepted = false; }
            if (!host.current()) return Outcome.DESTINATION_CHANGED;
            if (accepted && host.finalMatches())
                return equal ? Outcome.FINALIZED_EXISTING_DRAFT : Outcome.REPLACED_VERIFIED;
            if (host.draftMatches())
                return accepted ? Outcome.HOST_STATE_AMBIGUOUS : Outcome.HOST_REJECTED_DRAFT_PRESERVED;
            // Missing readback is not proof of missing text. Never retry a mutation here.
            return Outcome.HOST_STATE_AMBIGUOUS;
        } catch (RuntimeException ignored) {
            return Outcome.HOST_STATE_AMBIGUOUS;
        }
    }
    public static boolean immediatelyVerified(Outcome outcome) {
        return outcome == Outcome.FINALIZED_EXISTING_DRAFT || outcome == Outcome.REPLACED_VERIFIED;
    }
}
