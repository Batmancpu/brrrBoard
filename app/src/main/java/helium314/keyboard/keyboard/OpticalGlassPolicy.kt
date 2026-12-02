// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import kotlin.math.roundToInt

/** Neutral material parameters only; no sampling, color injection or second blur. */
internal object OpticalGlassPolicy {
    const val DEFAULT_INTENSITY = 25
    const val DEFAULT_DEPTH_DP = 16
    const val DEFAULT_SPREAD_DP = 22

    private fun snap(value: Int, min: Int, max: Int, step: Int): Int =
        min + ((value.coerceIn(min, max) - min).toFloat() / step).roundToInt() * step

    fun intensity(value: Int) = snap(value, 0, 100, 5)
    fun depth(value: Int) = snap(value, 6, 44, 2)
    fun spread(value: Int) = snap(value, 10, 36, 2)
    fun radiusPx(spreadDp: Int, density: Float): Int =
        (spread(spreadDp) * density).roundToInt().coerceIn(1, 140)
    fun defaultRadiusPx(density: Float) = radiusPx(DEFAULT_SPREAD_DP, density)

    /** 150px is historical metadata; the current native renderer caps at 140px. */
    fun recoveredDarkSpread(density: Float): Int {
        if (!density.isFinite() || density <= 0f) return DEFAULT_SPREAD_DP
        return (10..36 step 2).minByOrNull { 140 - radiusPx(it, density) } ?: DEFAULT_SPREAD_DP
    }

    fun topAlpha(bedAlpha: Int, dark: Boolean, intensityPercent: Int): Int {
        val bed = bedAlpha.coerceIn(0, 255)
        // Round upward at the floor to never go below the stated percentages.
        // A user-configured bed below the floor remains uniform, not inverted.
        val floor = minOf(bed, if (dark) 36 else 46)
        return (bed - (bed - floor) * (intensity(intensityPercent) / 100f)).roundToInt()
    }

    fun alphas(bedAlpha: Int, dark: Boolean, intensityPercent: Int = DEFAULT_INTENSITY): IntArray {
        val bed = bedAlpha.coerceIn(0, 255)
        val top = topAlpha(bed, dark, intensityPercent)
        return IntArray(13) { i ->
            val t = i / 12f
            val smooth = t * t * (3f - 2f * t)
            (top + (bed - top) * smooth).roundToInt()
        }
    }

    fun offsetsDp(depthDp: Int): FloatArray = FloatArray(13) { i -> depth(depthDp) * i / 12f }

    /** Achromatic RGB at the original tint's perceived brightness. */
    fun neutralTint(argb: Int): Int {
        val y = (.2126f * (argb ushr 16 and 255) + .7152f * (argb ushr 8 and 255) +
            .0722f * (argb and 255)).roundToInt()
        return (argb and 0xff000000.toInt()) or (y shl 16) or (y shl 8) or y
    }
}
