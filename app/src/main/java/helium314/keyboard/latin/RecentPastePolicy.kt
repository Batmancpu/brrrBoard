// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

/** Fixed deadlines and transaction outcomes for the short recent-paste sequence. */
internal object RecentPastePolicy {
    fun deadline(sourceWallMs: Long, nowWallMs: Long, nowElapsedMs: Long, lifetimeMs: Long): Long? {
        if (sourceWallMs <= 0 || nowWallMs < sourceWallMs || nowElapsedMs < 0 || lifetimeMs <= 0) return null
        val age = nowWallMs - sourceWallMs
        if (age >= lifetimeMs) return null
        val remaining = lifetimeMs - age
        if (Long.MAX_VALUE - nowElapsedMs < remaining) return null
        return nowElapsedMs + remaining
    }

    fun advance(outcome: ClipboardPasteTransaction.Outcome): Boolean =
        outcome == ClipboardPasteTransaction.Outcome.CONFIRMED ||
            outcome == ClipboardPasteTransaction.Outcome.RECEIPT_VERIFIED
}
