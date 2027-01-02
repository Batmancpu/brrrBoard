// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.suggestions

/**
 * Single canonical priority rank table for top-strip / right-side accessories.
 * Higher priority items preempt lower priority items deterministically.
 */
object AccessoryPriorityPolicy {
    enum class Slot(val rank: Int) {
        NONE(0),
        DRAFT_FIX(10),
        BR_CONTEXT(20),
        REPASTE(30),
        EDIT_SELECTION(40),
        SELECT_ALL_OR_COPY_ALL(50),
        VOICE_RETRY(60),
        AUDIO_SAVED(70),
        CLIPBOARD_PASTE(80),
        SMART_SNIPPET(90),
        PERSONAL_PROTON(100),
        VERIFIED_EDIT(110),
        AUDIO_PROCESSING(120),
        OTP(130),
        INLINE_PROVIDER(140),
    }

    @JvmStatic
    fun preempts(candidate: Slot, active: Slot): Boolean = candidate.rank > active.rank

    @JvmStatic
    fun winner(a: Slot, b: Slot): Slot = if (a.rank >= b.rank) a else b

    @JvmStatic
    fun allowsEmojiStrip(active: Slot): Boolean = active.rank < Slot.AUDIO_PROCESSING.rank
}
