// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.suggestions

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextualAccessoryActionPolicyTest {
    @Test fun labeledFallbackShowsOnlyItsPrimaryControl() {
        assertFalse(ContextualAccessoryActionPolicy.showTrailingAction(
            showPrimaryLabel = true, hasDistinctSecondaryAction = false))
    }

    @Test fun distinctSecondaryAndIconOnlyActionsKeepTheirTrailingControl() {
        assertTrue(ContextualAccessoryActionPolicy.showTrailingAction(
            showPrimaryLabel = true, hasDistinctSecondaryAction = true))
        assertTrue(ContextualAccessoryActionPolicy.showTrailingAction(
            showPrimaryLabel = false, hasDistinctSecondaryAction = false))
    }
}
