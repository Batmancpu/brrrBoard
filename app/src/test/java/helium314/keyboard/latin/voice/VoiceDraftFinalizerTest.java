// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice;

import org.junit.Test;
import static org.junit.Assert.*;

public class VoiceDraftFinalizerTest {
    static class Fake implements VoiceDraftFinalizer.Host {
        String text = "first batch", target = text;
        boolean current = true, owns = true, accept = true, mutate = true, disappear = false;
        int finishCalls, replaceCalls;
        public boolean current() { return current; }
        public boolean draftMatches() { return text.equals("first batch"); }
        public boolean ownsComposition() { return owns; }
        public boolean finish() { finishCalls++; if (disappear) text = ""; return accept; }
        public boolean replace() { replaceCalls++; if (mutate) text = target; return accept; }
        public boolean finalMatches() { return text.equals(target); }
        VoiceDraftFinalizer.Outcome deliver() { return VoiceDraftFinalizer.deliver(this, "first batch", target); }
    }
    @Test public void equalDraftFinishesWithoutReinsertion() {
        Fake f = new Fake();
        assertEquals(VoiceDraftFinalizer.Outcome.FINALIZED_EXISTING_DRAFT, f.deliver());
        assertEquals(1, f.finishCalls); assertEquals(0, f.replaceCalls); assertEquals("first batch", f.text);
    }
    @Test public void differentDraftUsesOneReplacementOnlyWhenOwned() {
        Fake f = new Fake(); f.target = "first batch and more";
        assertEquals(VoiceDraftFinalizer.Outcome.REPLACED_VERIFIED, f.deliver());
        assertEquals(0, f.finishCalls); assertEquals(1, f.replaceCalls);
    }
    @Test public void lostCompositionDoesNotAppendOrClear() {
        Fake f = new Fake(); f.owns = false; f.target = "first batch and more";
        assertEquals(VoiceDraftFinalizer.Outcome.HOST_STATE_AMBIGUOUS, f.deliver());
        assertEquals("first batch", f.text); assertEquals(0, f.replaceCalls);
    }
    @Test public void falseReturnAfterMutationNeverReplays() {
        Fake f = new Fake(); f.accept = false; f.target = "first batch and more";
        assertEquals(VoiceDraftFinalizer.Outcome.HOST_STATE_AMBIGUOUS, f.deliver());
        assertEquals(f.target, f.text); assertEquals(1, f.replaceCalls);
    }
    @Test public void hostClearsAfterFinishIsUncertain() {
        Fake f = new Fake(); f.disappear = true;
        assertEquals(VoiceDraftFinalizer.Outcome.HOST_STATE_AMBIGUOUS, f.deliver());
        assertEquals(1, f.finishCalls); assertEquals(0, f.replaceCalls);
    }
    @Test public void rejectWithoutMutationPreservesDraft() {
        Fake f = new Fake(); f.accept = false; f.mutate = false; f.target = "first batch and more";
        assertEquals(VoiceDraftFinalizer.Outcome.HOST_REJECTED_DRAFT_PRESERVED, f.deliver());
        assertEquals("first batch", f.text); assertEquals(1, f.replaceCalls);
    }
    @Test public void destinationChangedMakesNoMutation() {
        Fake f = new Fake(); f.current = false;
        assertEquals(VoiceDraftFinalizer.Outcome.DESTINATION_CHANGED, f.deliver());
        assertEquals(0, f.finishCalls + f.replaceCalls);
    }
}
