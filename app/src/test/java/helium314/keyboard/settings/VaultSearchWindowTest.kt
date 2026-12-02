// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import org.junit.Assert.*
import org.junit.Test

class VaultSearchWindowTest {
    @Test fun unarmedAndExpiredNeverUnlock() {
        assertFalse(VaultSearchWindow.active(0L, 0L))
        val deadline = VaultSearchWindow.deadline(1000L)
        assertEquals(61000L, deadline)
        assertTrue(VaultSearchWindow.active(deadline, 1000L))
        assertTrue(VaultSearchWindow.active(deadline, 60999L))
        assertFalse(VaultSearchWindow.active(deadline, 61000L))
        assertFalse(VaultSearchWindow.active(deadline, 61001L))
    }
    @Test fun onlyCurrentSuccessfulVerificationAuthorizes() {
        val armed = VaultSearchWindow.deadline(1000L)
        val rearmed = VaultSearchWindow.deadline(2000L)
        assertTrue(VaultSearchWindow.acceptsVerification(armed, armed, 2000L, true, true))
        assertFalse(VaultSearchWindow.acceptsVerification(armed, armed, 2000L, true, false))
        assertFalse(VaultSearchWindow.acceptsVerification(armed, armed, 2000L, false, true))
        assertFalse(VaultSearchWindow.acceptsVerification(armed, rearmed, 2000L, true, true))
        assertFalse(VaultSearchWindow.acceptsVerification(armed, 0L, 2000L, true, true))
        assertFalse(VaultSearchWindow.acceptsVerification(armed, null, 2000L, true, true))
        assertFalse(VaultSearchWindow.acceptsVerification(armed, armed, armed, true, true))
    }
    @Test fun aNewHoldStartsAFreshMinute() {
        assertEquals(120000L, VaultSearchWindow.deadline(60000L))
        assertTrue(VaultSearchWindow.active(VaultSearchWindow.deadline(60000L), 119999L))
    }
}
