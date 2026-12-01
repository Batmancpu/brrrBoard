// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.emoji

/** Geometry for carrying Emoji's lower live-glass surface into the IME footer. */
internal data class EmojiFooterGlassPlacement(
    val heightPx: Int,
    val translationYPx: Float,
)

internal object EmojiFooterGlassPlacementPolicy {
    @JvmStatic
    fun calculate(bottomRowHeightPx: Int, bleedPx: Int, footerHeightPx: Int): EmojiFooterGlassPlacement {
        val panelHeight = (bottomRowHeightPx.coerceAtLeast(0) + bleedPx.coerceAtLeast(0))
            .coerceAtLeast(1)
        val footerHeight = footerHeightPx.coerceAtLeast(0)
        return EmojiFooterGlassPlacement(panelHeight + footerHeight, footerHeight.toFloat())
    }
}
