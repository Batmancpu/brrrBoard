// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.settings;
import org.junit.Test;
import static org.junit.Assert.*;
public class PredictionAvailabilityPolicyTest {
    @org.junit.Test public void searchOverrideRespectsProtectionAndChoice() {
        assertTrue(PredictionAvailabilityPolicy.searchOverride(true, true, false));
        assertFalse(PredictionAvailabilityPolicy.searchOverride(true, true, true));
        assertFalse(PredictionAvailabilityPolicy.searchOverride(false, true, false));
        assertFalse(PredictionAvailabilityPolicy.searchOverride(true, false, false));
        assertFalse(PredictionAvailabilityPolicy.dictionaryEligible(false, false, false, true));
    }
    @Test public void noSuggestionsHintCanBeOverriddenOnlyForEligibleNonPrivateEditors() {
        assertTrue(PredictionAvailabilityPolicy.dictionaryEligible(false,true,false,true));
        assertTrue(PredictionAvailabilityPolicy.dictionaryEligible(false,true,true,false));
        assertFalse(PredictionAvailabilityPolicy.dictionaryEligible(false,true,false,false));
        assertFalse(PredictionAvailabilityPolicy.dictionaryEligible(true,true,true,true));
        assertFalse(PredictionAvailabilityPolicy.dictionaryEligible(false,false,true,true));
    }
    @Test public void compatibilityRequiresExplicitSafeOrdinaryChoice() {
        for (boolean protectedEditor : new boolean[]{false, true})
            for (boolean privateEditor : new boolean[]{false, true})
                for (boolean prose : new boolean[]{false, true})
                    for (boolean hostAllows : new boolean[]{false, true})
                        for (Boolean choice : new Boolean[]{null, false, true})
                            for (boolean force : new boolean[]{false, true}) {
                                boolean expected = !protectedEditor && !privateEditor && prose && !hostAllows
                                        && Boolean.TRUE.equals(choice) && force;
                                assertEquals(expected, PredictionAvailabilityPolicy.compatibilityOverride(
                                        protectedEditor, privateEditor, prose, hostAllows, choice, force));
                            }
    }
    @Test public void defaultHeaderDoesNotDependOnGenerationOrContent() {
        assertTrue(PredictionAvailabilityPolicy.reserveOrdinaryHeader(false,true,false));
        assertFalse(PredictionAvailabilityPolicy.reserveOrdinaryHeader(true,true,false));
        assertFalse(PredictionAvailabilityPolicy.reserveOrdinaryHeader(false,false,false));
        assertFalse(PredictionAvailabilityPolicy.reserveOrdinaryHeader(false,true,true));
    }
}
