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

    enum class Tolerance(
        val key: String,
        val label: String,
        val maxEndpointError: Double,
        val maxRmsError: Double,
        val maxMeanPointError: Double,
        val warpWindow: Int,
        val rotationAnglesDeg: IntArray,
        val minChordRatio: Double,
    ) {
        STRICT(
            key = "strict",
            label = "Strict",
            maxEndpointError = 0.22,
            maxRmsError = 0.23,
            maxMeanPointError = 0.145,
            warpWindow = 4,
            rotationAnglesDeg = intArrayOf(-4, 4, -8, 8, -12, 12),
            minChordRatio = 1.10,
        ),
        BALANCED(
            key = "balanced",
            label = "Balanced",
            maxEndpointError = 0.26,
            maxRmsError = 0.27,
            maxMeanPointError = 0.165,
            warpWindow = 4,
            rotationAnglesDeg = intArrayOf(-4, 4, -8, 8, -12, 12, -16, 16, -20, 20, -24, 24),
            minChordRatio = 1.09,
        ),
        RELAXED(
            key = "relaxed",
            label = "Relaxed",
            maxEndpointError = 0.30,
            maxRmsError = 0.30,
            maxMeanPointError = 0.190,
            warpWindow = 5,
            rotationAnglesDeg = intArrayOf(-4, 4, -8, 8, -12, 12, -16, 16, -20, 20, -24, 24, -28, 28),
            minChordRatio = 1.08,
        );

        companion object {
            @JvmStatic fun fromKey(key: String?): Tolerance =
                entries.firstOrNull { it.key == key } ?: BALANCED
        }
    }

    enum class MatchIssue {
        NONE, ENDPOINTS, SHAPE, INVALID
    }

    data class MatchScore(
        val matched: Boolean,
        val closenessPercent: Int,
        val bestMeanError: Double,
        val bestRms: Double,
        val bestEndpointError: Double,
        val bestAngleDeg: Int,
        val issue: MatchIssue,
    )

    @JvmOverloads
    fun normalize(
        xs: FloatArray,
        ys: FloatArray,
        count: Int,
        density: Float,
        tolerance: Tolerance = Tolerance.BALANCED,
    ): FloatArray? {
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
        if (length < chord * tolerance.minChordRatio) return null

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

    /** Validates pairwise enrollment consistency under the active tolerance with bounded tilt alignment. */
    @JvmOverloads
    fun average(samples: List<FloatArray>, tolerance: Tolerance = Tolerance.STRICT): FloatArray? {
        if (samples.size != ENROLLMENT_SAMPLES || samples.any { it.size != POINT_COUNT * 2 }) return null
        if (samples.any { sample -> sample.any { !it.isFinite() } }) return null
        if (samples.indices.any { i -> (i + 1 until samples.size).any { j -> !matchesAligned(samples[i], samples[j], tolerance) } }) return null
        val result = FloatArray(POINT_COUNT * 2)
        samples.forEach { sample -> sample.indices.forEach { i -> result[i] += sample[i] / samples.size } }
        return result
    }

    /** Still require two independent enrolled shapes to agree on the same alignment.
     * Never update the enrollment from an unverified stroke. A small rigid rotation
     * compensates for a different finger/wrist angle, never reflection or reversal. */
    @JvmOverloads
    fun matchesEnrollment(
        samples: List<FloatArray>,
        candidate: FloatArray,
        tolerance: Tolerance = Tolerance.STRICT,
    ): Boolean = scoreEnrollment(samples, candidate, tolerance).matched

    fun scoreEnrollment(
        samples: List<FloatArray>,
        candidate: FloatArray,
        tolerance: Tolerance = Tolerance.BALANCED,
    ): MatchScore {
        if (samples.size != ENROLLMENT_SAMPLES || candidate.size != POINT_COUNT * 2 ||
            candidate.any { !it.isFinite() } ||
            samples.any { it.size != candidate.size || it.any { p -> !p.isFinite() } }
        ) {
            return MatchScore(false, 0, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, 0, MatchIssue.INVALID)
        }

        fun evaluateAngle(input: FloatArray, angleDeg: Int): MatchScore {
            val scores = samples.map { scorePair(it, input, tolerance) }.sortedBy { it.bestMeanError }
            val matchedCount = scores.count { it.matched }
            // Consensus uses the 2nd-best sample (2-of-3 agreement required).
            val consensus = scores[1]
            return consensus.copy(
                matched = matchedCount >= 2,
                bestAngleDeg = angleDeg,
            )
        }

        var best = evaluateAngle(candidate, 0)
        if (best.matched) return best

        val adjusted = FloatArray(candidate.size)
        try {
            for (degrees in tolerance.rotationAnglesDeg) {
                if (rotateNormalized(candidate, degrees, adjusted) == null) continue
                val current = evaluateAngle(adjusted, degrees)
                if (current.matched) return current
                if (current.closenessPercent > best.closenessPercent ||
                    (current.closenessPercent == best.closenessPercent && current.bestMeanError < best.bestMeanError)
                ) {
                    best = current
                }
            }
            return best
        } finally {
            adjusted.fill(0f)
        }
    }

    private fun scorePair(template: FloatArray, candidate: FloatArray, tolerance: Tolerance): MatchScore {
        if (template.size != POINT_COUNT * 2 || candidate.size != template.size ||
            template.any { !it.isFinite() } || candidate.any { !it.isFinite() }
        ) {
            return MatchScore(false, 0, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, 0, MatchIssue.INVALID)
        }
        fun distanceSq(i: Int, j: Int): Double {
            val dx = (template[i * 2] - candidate[j * 2]).toDouble()
            val dy = (template[i * 2 + 1] - candidate[j * 2 + 1]).toDouble()
            return dx * dx + dy * dy
        }
        val startDist = sqrt(distanceSq(0, 0))
        val endDist = sqrt(distanceSq(POINT_COUNT - 1, POINT_COUNT - 1))
        val maxEndpoint = maxOf(startDist, endDist)
        val rms = sqrt((0 until POINT_COUNT).sumOf { distanceSq(it, it) } / POINT_COUNT)
        var previous = DoubleArray(POINT_COUNT + 1) { Double.POSITIVE_INFINITY }
        var current = DoubleArray(POINT_COUNT + 1) { Double.POSITIVE_INFINITY }
        previous[0] = 0.0
        for (i in 1..POINT_COUNT) {
            current.fill(Double.POSITIVE_INFINITY)
            val lo = maxOf(1, i - tolerance.warpWindow)
            val hi = minOf(POINT_COUNT, i + tolerance.warpWindow)
            for (j in lo..hi) {
                current[j] = distanceSq(i - 1, j - 1) + minOf(previous[j - 1], previous[j] + .003, current[j - 1] + .003)
            }
            val swap = previous; previous = current; current = swap
        }
        val meanError = sqrt(previous[POINT_COUNT] / POINT_COUNT)
        val endpointsOk = maxEndpoint <= tolerance.maxEndpointError
        val rmsOk = rms <= tolerance.maxRmsError
        val meanOk = meanError <= tolerance.maxMeanPointError
        val matched = endpointsOk && rmsOk && meanOk
        val worstRatio = maxOf(
            meanError / tolerance.maxMeanPointError,
            rms / tolerance.maxRmsError,
            maxEndpoint / tolerance.maxEndpointError,
        )
        // Map ratio <= 1.0 to 70..100% (clear pass) and > 1.0 to 0..69% (clear miss).
        val closeness = if (worstRatio <= 1.0) {
            (70.0 + (1.0 - worstRatio.coerceIn(0.0, 1.0)) * 30.0).toInt().coerceIn(70, 100)
        } else {
            ((1.0 - ((worstRatio - 1.0) / 1.5)).coerceIn(0.0, 1.0) * 69.0).toInt().coerceIn(0, 69)
        }
        val issue = when {
            matched -> MatchIssue.NONE
            !endpointsOk -> MatchIssue.ENDPOINTS
            else -> MatchIssue.SHAPE
        }
        return MatchScore(matched, closeness, meanError, rms, maxEndpoint, 0, issue)
    }

    @JvmOverloads
    fun matches(
        template: FloatArray,
        candidate: FloatArray,
        tolerance: Tolerance = Tolerance.STRICT,
    ): Boolean = scorePair(template, candidate, tolerance).matched

    enum class ShapeIssue {
        NONE, TOO_FEW_POINTS, TOO_SMALL, TOO_FLAT, TOO_STRAIGHT, INVALID
    }

    @JvmOverloads
    fun diagnose(
        xs: FloatArray,
        ys: FloatArray,
        count: Int,
        density: Float,
        tolerance: Tolerance = Tolerance.BALANCED,
    ): ShapeIssue {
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
        if (length < chord * tolerance.minChordRatio) return ShapeIssue.TOO_STRAIGHT
        return ShapeIssue.NONE
    }

    /** Bounded rigid-rotation comparison matching runtime recognition (no reflection/reversal). */
    @JvmOverloads
    fun matchesAligned(
        template: FloatArray,
        candidate: FloatArray,
        tolerance: Tolerance = Tolerance.STRICT,
    ): Boolean {
        if (matches(template, candidate, tolerance)) return true
        if (template.size != POINT_COUNT * 2 || candidate.size != template.size) return false
        if (template.any { !it.isFinite() } || candidate.any { !it.isFinite() }) return false
        val adjusted = FloatArray(candidate.size)
        return try {
            for (degrees in tolerance.rotationAnglesDeg) {
                rotateNormalized(candidate, degrees, adjusted) ?: return false
                if (matches(template, adjusted, tolerance)) return true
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
}
