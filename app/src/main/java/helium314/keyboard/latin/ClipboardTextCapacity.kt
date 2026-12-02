// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

/** Independent storage and parser budgets. Not an Android Binder guarantee. */
object ClipboardTextCapacity {
    const val MAX_CLIP_BYTES = 1536 * 1024
    // Older portable imports accepted up to 1 Mi UTF-16 code units.
    // Keep them readable/migratable even if they exceed new capture limits.
    const val MAX_LEGACY_BYTES = 3 * 1024 * 1024

    /** Exact UTF-8 length, rejecting ill-formed UTF-16 and stopping at the limit. */
    @JvmStatic fun encodedSize(text: CharSequence, limit: Int = MAX_CLIP_BYTES): Int {
        if (limit < 0 || text.length > limit) return -1
        var count = 0
        var i = 0
        while (i < text.length) {
            val ch = text[i++]
            val n = when {
                ch.code < 0x80 -> 1
                ch.code < 0x800 -> 2
                Character.isHighSurrogate(ch) -> {
                    if (i == text.length || !Character.isLowSurrogate(text[i++])) return -1
                    4
                }
                Character.isLowSurrogate(ch) -> return -1
                else -> 3
            }
            if (count > limit - n) return -1
            count += n
        }
        return count
    }
    @JvmStatic fun accepts(text: CharSequence): Boolean =
        text.isNotEmpty() && encodedSize(text) >= 0
}
