// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

/** The footer's privacy switch requires a deliberate, uninterrupted two-second hold. */
internal object FooterEmojiHoldPolicy {
    const val INCOGNITO_HOLD_MS = 2_000L

    fun shouldToggleIncognito(isTracking: Boolean, holdStillArmed: Boolean,
                              heldForMs: Long): Boolean =
        isTracking && holdStillArmed && heldForMs >= INCOGNITO_HOLD_MS
}
