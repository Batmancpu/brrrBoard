// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import kotlin.math.hypot
import kotlin.math.sqrt
import kotlin.math.cos
import kotlin.math.sin

/** Small deterministic normalizer for one-finger traces starting in the reserved footer strip and continuing across the keyboard. */
internal object VaultGestureTrace {
    const val POINT_COUNT = 32
    private const val MIN_POINTS = 5
    private const val MAX_RAW_POINTS = 512

    fun normalize(xs: FloatArray, ys: FloatArray, count: Int, density: Float): FloatArray? {
        if (count !in MIN_POINTS..MAX_RAW_POINTS || xs.size < count || ys.size < count || !density.isFinite() || density <= 0f) return null
        if ((0 until count).any { !xs[it].isFinite() || !ys[it].isFinite() }) return null
        var minX = xs[0]; var maxX = xs[0]; var minY = ys[0]; var maxY = ys[0]
        var length = 0.0
        for (i in 1 until count) {
            minX = minOf(minX, xs[i]); maxX = maxOf(maxX, xs[i])
            minY = minOf(minY, ys[i]); maxY = maxOf(maxY, ys[i])
            length += hypot((xs[i] - xs[i - 1]).toDouble(), (ys[i] - ys[i - 1]).toDouble())
        }
        val width = maxX - minX
        val height = maxY - minY
        val longSide = maxOf(width, height)
        val shortSide = minOf(width, height)
        if (longSide < 28f * density || shortSide < MIN_SPAN_DP * density || longSide / shortSide.coerceAtLeast(1f) > MAX_ASPECT_RATIO) return null
        if (length < longSide * MIN_PATH_RATIO) return null
        // Reject nearly straight strokes: a wider trigger must not turn a casual drag into a credential.
        val chord = hypot((xs[count - 1] - xs[0]).toDouble(), (ys[count - 1] - ys[0]).toDouble())
        if (length < chord * 1.12) return null

        // Arc-length resampling avoids depending on touch event rate or drawing speed.
        val cumulative = DoubleArray(count)
        for (i in 1 until count) {
            cumulative[i] = cumulative[i - 1] + hypot(
                (xs[i] - xs[i - 1]).toDouble(), (ys[i] - ys[i - 1]).toDouble(),
            )
        }
        if (cumulative.last() <= 0.0) return null
        val centerX = (minX + maxX) / 2f
        val centerY = (minY + maxY) / 2f
        val scale = longSide.coerceAtLeast(1f)
        val normalized = FloatArray(POINT_COUNT * 2)
        var segment = 1
        for (point in 0 until POINT_COUNT) {
            val target = cumulative.last() * point / (POINT_COUNT - 1)
            while (segment < count - 1 && cumulative[segment] < target) segment++
            val start = cumulative[segment - 1]
            val span = (cumulative[segment] - start).coerceAtLeast(1e-9)
            val fraction = ((target - start) / span).toFloat().coerceIn(0f, 1f)
            val x = xs[segment - 1] + (xs[segment] - xs[segment - 1]) * fraction
            val y = ys[segment - 1] + (ys[segment] - ys[segment - 1]) * fraction
            normalized[point * 2] = (x - centerX) / scale
            normalized[point * 2 + 1] = (y - centerY) / scale
        }
        return normalized
    }

    fun average(samples: List<FloatArray>): FloatArray? {
        if (samples.size != ENROLLMENT_SAMPLES || samples.any { it.size != POINT_COUNT * 2 }) return null
        if (samples.any { sample -> sample.any { !it.isFinite() } }) return null
        if (samples.indices.any { i -> (i + 1 until samples.size).any { j -> !matches(samples[i], samples[j]) } }) return null
        val result = FloatArray(POINT_COUNT * 2)
        samples.forEach { sample -> sample.indices.forEach { i -> result[i] += sample[i] / samples.size } }
        return result
    }

    /** Still require two independent enrolled shapes to agree on the same alignment.
     * Never update the enrollment from an unverified stroke. A small rigid rotation
     * compensates for a different finger/wrist angle, not a different drawing. */
    fun matchesEnrollment(samples: List<FloatArray>, candidate: FloatArray): Boolean {
        if (samples.size != ENROLLMENT_SAMPLES || candidate.size != POINT_COUNT * 2 ||
            candidate.any { !it.isFinite() } ||
            samples.any { it.size != candidate.size || it.any { p -> !p.isFinite() } }) return false
        if (samples.count { matches(it, candidate) } >= 2) return true
        // One common bounded alignment; no per-template angle search, reflection,
        // reversal, or wider point-error threshold.
        val adjusted = FloatArray(candidate.size)
        try {
            for (degrees in intArrayOf(-4, 4, -8, 8)) {
                val angle = degrees * Math.PI / 180.0
                val c = cos(angle)
                val sn = sin(angle)
                var minX = Float.POSITIVE_INFINITY; var maxX = Float.NEGATIVE_INFINITY
                var minY = Float.POSITIVE_INFINITY; var maxY = Float.NEGATIVE_INFINITY
                for (i in 0 until POINT_COUNT) {
                    val x = candidate[i * 2]; val y = candidate[i * 2 + 1]
                    val rx = (x * c - y * sn).toFloat(); val ry = (x * sn + y * c).toFloat()
                    adjusted[i * 2] = rx; adjusted[i * 2 + 1] = ry
                    minX = minOf(minX, rx); maxX = maxOf(maxX, rx)
                    minY = minOf(minY, ry); maxY = maxOf(maxY, ry)
                }
                val scale = maxOf(maxX - minX, maxY - minY)
                if (!scale.isFinite() || scale <= 0f) return false
                val cx = (minX + maxX) / 2f; val cy = (minY + maxY) / 2f
                for (i in 0 until POINT_COUNT) {
                    adjusted[i * 2] = (adjusted[i * 2] - cx) / scale
                    adjusted[i * 2 + 1] = (adjusted[i * 2 + 1] - cy) / scale
                }
                if (samples.count { matches(it, adjusted) } >= 2) return true
            }
            return false
        } finally { adjusted.fill(0f) }
    }

    fun matches(template: FloatArray, candidate: FloatArray): Boolean {
        if (template.size != POINT_COUNT * 2 || candidate.size != template.size) return false
        if (template.any { !it.isFinite() } || candidate.any { !it.isFinite() }) return false
        fun distance(i: Int, j: Int): Double {
            val dx = (template[i * 2] - candidate[j * 2]).toDouble()
            val dy = (template[i * 2 + 1] - candidate[j * 2 + 1]).toDouble()
            return dx * dx + dy * dy
        }
        // Preserve stroke direction and endpoints; limited monotonic warping permits
        // different corner timing without accepting a reversed or reordered pattern.
        if (distance(0, 0) > .18 * .18 || distance(POINT_COUNT - 1, POINT_COUNT - 1) > .18 * .18) return false
        val rms = sqrt((0 until POINT_COUNT).sumOf { distance(it, it) } / POINT_COUNT)
        if (rms > .19) return false
        var previous = DoubleArray(POINT_COUNT + 1) { Double.POSITIVE_INFINITY }
        var current = DoubleArray(POINT_COUNT + 1) { Double.POSITIVE_INFINITY }
        previous[0] = 0.0
        for (i in 1..POINT_COUNT) {
            current.fill(Double.POSITIVE_INFINITY)
            for (j in maxOf(1, i - 3)..minOf(POINT_COUNT, i + 3)) {
                current[j] = distance(i - 1, j - 1) + minOf(previous[j - 1], previous[j] + .003, current[j - 1] + .003)
            }
            val swap = previous; previous = current; current = swap
        }
        return sqrt(previous[POINT_COUNT] / POINT_COUNT) <= MAX_MEAN_POINT_ERROR
    }

    enum class ShapeIssue {
        NONE, TOO_FEW_POINTS, TOO_SMALL, TOO_FLAT, TOO_STRAIGHT, INVALID
    }

    fun diagnose(xs: FloatArray, ys: FloatArray, count: Int, density: Float): ShapeIssue {
        if (count !in MIN_POINTS..MAX_RAW_POINTS || xs.size < count || ys.size < count ||
            !density.isFinite() || density <= 0f) return ShapeIssue.TOO_FEW_POINTS
        if ((0 until count).any { !xs[it].isFinite() || !ys[it].isFinite() }) return ShapeIssue.INVALID
        var minX = xs[0]; var maxX = xs[0]; var minY = ys[0]; var maxY = ys[0]
        var length = 0.0
        for (i in 1 until count) {
            minX = minOf(minX, xs[i]); maxX = maxOf(maxX, xs[i])
            minY = minOf(minY, ys[i]); maxY = maxOf(maxY, ys[i])
            length += hypot((xs[i] - xs[i - 1]).toDouble(), (ys[i] - ys[i - 1]).toDouble())
        }
        val width = maxX - minX
        val height = maxY - minY
        val longSide = maxOf(width, height)
        val shortSide = minOf(width, height)
        if (longSide < 28f * density) return ShapeIssue.TOO_SMALL
        if (shortSide < MIN_SPAN_DP * density || longSide / shortSide.coerceAtLeast(1f) > MAX_ASPECT_RATIO) {
            return ShapeIssue.TOO_FLAT
        }
        if (length < longSide * MIN_PATH_RATIO) return ShapeIssue.TOO_STRAIGHT
        val chord = hypot((xs[count - 1] - xs[0]).toDouble(), (ys[count - 1] - ys[0]).toDouble())
        if (length < chord * 1.12) return ShapeIssue.TOO_STRAIGHT
        return ShapeIssue.NONE
    }

    /** Bounded rigid-rotation comparison matching runtime recognition (no reflection/reversal). */
    fun matchesAligned(template: FloatArray, candidate: FloatArray): Boolean {
        if (matches(template, candidate)) return true
        if (template.size != POINT_COUNT * 2 || candidate.size != template.size) return false
        if (template.any { !it.isFinite() } || candidate.any { !it.isFinite() }) return false
        val adjusted = FloatArray(candidate.size)
        return try {
            for (degrees in intArrayOf(-4, 4, -8, 8)) {
                rotateNormalized(candidate, degrees, adjusted) ?: return false
                if (matches(template, adjusted)) return true
            }
            false
        } finally { adjusted.fill(0f) }
    }

    private fun rotateNormalized(source: FloatArray, degrees: Int, out: FloatArray): FloatArray? {
        val angle = degrees * Math.PI / 180.0
        val c = cos(angle)
        val sn = sin(angle)
        var minX = Float.POSITIVE_INFINITY; var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY; var maxY = Float.NEGATIVE_INFINITY
        for (i in 0 until POINT_COUNT) {
            val x = source[i * 2]; val y = source[i * 2 + 1]
            val rx = (x * c - y * sn).toFloat(); val ry = (x * sn + y * c).toFloat()
            out[i * 2] = rx; out[i * 2 + 1] = ry
            minX = minOf(minX, rx); maxX = maxOf(maxX, rx)
            minY = minOf(minY, ry); maxY = maxOf(maxY, ry)
        }
        val scale = maxOf(maxX - minX, maxY - minY)
        if (!scale.isFinite() || scale <= 0f) return null
        val cx = (minX + maxX) / 2f; val cy = (minY + maxY) / 2f
        for (i in 0 until POINT_COUNT) {
            out[i * 2] = (out[i * 2] - cx) / scale
            out[i * 2 + 1] = (out[i * 2 + 1] - cy) / scale
        }
        return out
    }

    const val ENROLLMENT_SAMPLES = 3
    private const val MIN_SPAN_DP = 8f
    private const val MAX_ASPECT_RATIO = 7f
    private const val MIN_PATH_RATIO = 1.08f
    private const val MAX_MEAN_POINT_ERROR = 0.125
}
