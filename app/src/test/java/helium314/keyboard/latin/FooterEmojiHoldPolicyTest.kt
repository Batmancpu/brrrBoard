// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FooterEmojiHoldPolicyTest {
    @Test fun incognitoRequiresAnArmedTwoSecondHold() {
        assertFalse(FooterEmojiHoldPolicy.shouldToggleIncognito(true, true, 1_999L))
        assertTrue(FooterEmojiHoldPolicy.shouldToggleIncognito(true, true, 2_000L))
        assertTrue(FooterEmojiHoldPolicy.shouldToggleIncognito(true, true, 2_300L))
    }

    @Test fun releasedMovedOrCancelledTouchesCannotToggleIncognito() {
        assertFalse(FooterEmojiHoldPolicy.shouldToggleIncognito(false, true, 2_500L))
        assertFalse(FooterEmojiHoldPolicy.shouldToggleIncognito(true, false, 2_500L))
        assertFalse(FooterEmojiHoldPolicy.shouldToggleIncognito(false, false, 2_500L))
    }
}
