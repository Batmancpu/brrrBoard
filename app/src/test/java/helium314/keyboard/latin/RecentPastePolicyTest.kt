// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import org.junit.Assert.*
import org.junit.Test

class RecentPastePolicyTest {
    @Test fun deadlineNeverRenewsOnRebindOrFutureClock() {
        assertEquals(181_000L, RecentPastePolicy.deadline(10_000, 20_000, 11_000, 180_000))
        assertEquals(181_000L, RecentPastePolicy.deadline(10_000, 30_000, 21_000, 180_000))
        assertNull(RecentPastePolicy.deadline(20_000, 10_000, 1, 180_000))
        assertNull(RecentPastePolicy.deadline(10_000, 190_000, 1, 180_000))
        assertNull(RecentPastePolicy.deadline(10_000, 10_000, Long.MAX_VALUE, 180_000))
    }

    @Test fun uncertainWritesNeverAdvance() {
        for (outcome in ClipboardPasteTransaction.Outcome.values()) {
            assertEquals(outcome == ClipboardPasteTransaction.Outcome.CONFIRMED ||
                outcome == ClipboardPasteTransaction.Outcome.RECEIPT_VERIFIED, RecentPastePolicy.advance(outcome))
        }
    }
}
