// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import kotlin.math.roundToInt

/** Only material parameters: never reads the host surface or requests another blur. */
internal object OpticalGlassPolicy {
    fun defaultRadiusPx(density: Float): Int = (40f * density).roundToInt().coerceIn(10, 150)
    fun radiusPx(saved: Int?, density: Float): Int =
        (saved ?: defaultRadiusPx(density)).coerceIn(10, 150)

    val offsetsDp: FloatArray
        get() = floatArrayOf(0f, 3f, 6f, 10f, 14f, 19f, 24f, 30f, 36f, 42f, 48f, 52f, 56f)

    // Samples of a monotone eased curve. The last stop is exactly the user's
    // key-bed tint, so there is no discontinuity or second scrim behind the keys.
    private val progression = floatArrayOf(0f, .025f, .065f, .13f, .23f, .34f,
        .48f, .61f, .74f, .85f, .93f, .98f, 1f)

    fun alphas(bedAlpha: Int, dark: Boolean): IntArray {
        val bed = bedAlpha.coerceIn(0, 255)
        val top = minOf(bed, if (dark) 15 else 26)
        return IntArray(progression.size) { i ->
            (top + (bed - top) * progression[i]).roundToInt()
        }
    }
}
