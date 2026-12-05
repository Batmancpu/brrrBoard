// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

/** Both warnings share the existing center footer. No deadline is extended
 * by UI rendering. A quiet warning appears only for its final five seconds. */
internal object VoiceCountdownPolicy {
    const val CAP_WARNING_MS = 30_000L
    const val QUIET_WARNING_MS = 5_000L
    data class Warning(val seconds: Int, val silence: Boolean)
    fun warning(capMs: Long, quietMs: Long?): Warning? {
        val cap = capMs.coerceAtLeast(0)
        val quiet = quietMs?.coerceAtLeast(0)
        val silence = quiet != null && quiet <= QUIET_WARNING_MS && quiet <= cap
        val ms = if (silence) checkNotNull(quiet) else cap
        if (!silence && ms > CAP_WARNING_MS) return null
        return Warning(((ms + 999L) / 1000L).toInt(), silence)
    }
    fun recordingGlow(amplitude: Float): Float = .10f + .90f * amplitude.coerceIn(0f, 1f)
}
