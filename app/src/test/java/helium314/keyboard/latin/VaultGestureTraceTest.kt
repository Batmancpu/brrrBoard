package helium314.keyboard.latin

import org.junit.Assert.*
import org.junit.Test

class VaultGestureTraceTest {
    private fun shape(reverse: Boolean = false): FloatArray {
        val xs = FloatArray(25) { if (it < 13) it * 4f else (24 - it) * 4f }
        val ys = FloatArray(25) { if (it < 13) it * 2f else 24f - (it - 12) * 1f }
        if (reverse) { xs.reverse(); ys.reverse() }
        return requireNotNull(VaultGestureTrace.normalize(xs, ys, xs.size, 1f))
    }
    @Test fun consistentEnrollmentAndDifferentDirection() {
        val a = shape(); val b = shape(true)
        assertTrue(VaultGestureTrace.matches(a, a))
        assertFalse(VaultGestureTrace.matches(a, b))
        assertNotNull(VaultGestureTrace.average(listOf(a, a, a)))
        assertNull(VaultGestureTrace.average(listOf(a, b, a)))
    }
    @Test fun acceptsNaturalCornerAndSpeedVariationButRejectsMirror() {
        val a = shape()
        val xs = FloatArray(25) { if (it < 11) it * 4.8f else (24 - it) * 3.5f }
        val ys = FloatArray(25) { if (it < 11) it * 2.5f else 26f - (it - 10) * .9f }
        val b = requireNotNull(VaultGestureTrace.normalize(xs, ys, xs.size, 1f))
        assertTrue(VaultGestureTrace.matches(a, b))
        assertNotNull(VaultGestureTrace.average(listOf(a, b, a)))
        val mirrored = a.copyOf().also { for (i in 1 until it.size step 2) it[i] = -it[i] }
        assertFalse(VaultGestureTrace.matches(a, mirrored))
        val invalid = a.copyOf().also { it[0] = Float.NaN }
        assertFalse(VaultGestureTrace.matches(a, invalid))
    }
    @Test fun majorityEnrollmentRejectsUnrelatedOrReversedTraces() {
        val a = shape(); val b = shape(true)
        assertTrue(VaultGestureTrace.matchesEnrollment(listOf(a, a, b), a))
        assertFalse(VaultGestureTrace.matchesEnrollment(listOf(a, a, b), b))
        assertFalse(VaultGestureTrace.matchesEnrollment(listOf(a, a), a))
    }
    @Test fun oneStrokeAllowsSmallWristAngleChangesButStillRequiresConsensus() {
        val enrolled = shape()
        val xs = FloatArray(25) { if (it < 13) it * 4f else (24 - it) * 4f }
        val ys = FloatArray(25) { if (it < 13) it * 2f else 24f - (it - 12) * 1f }
        val angle = 8.0 * Math.PI / 180.0
        val rotatedX = FloatArray(xs.size) { (xs[it] * kotlin.math.cos(angle) - ys[it] * kotlin.math.sin(angle)).toFloat() }
        val rotatedY = FloatArray(xs.size) { (xs[it] * kotlin.math.sin(angle) + ys[it] * kotlin.math.cos(angle)).toFloat() }
        val candidate = requireNotNull(VaultGestureTrace.normalize(rotatedX, rotatedY, xs.size, 1f))
        assertTrue(VaultGestureTrace.matchesEnrollment(listOf(enrolled, enrolled, enrolled), candidate))
        val reverse = shape(true)
        assertFalse(VaultGestureTrace.matchesEnrollment(listOf(enrolled, enrolled, enrolled), reverse))
        val mirrored = enrolled.copyOf().also { for (i in 1 until it.size step 2) it[i] = -it[i] }
        assertFalse(VaultGestureTrace.matchesEnrollment(listOf(enrolled, enrolled, enrolled), mirrored))
        assertFalse(VaultGestureTrace.matchesEnrollment(listOf(enrolled, reverse, reverse), candidate))
    }
    @Test fun diagonalDragIsNotASecretPattern() {
        val x = FloatArray(20) { it * 4f }
        val y = FloatArray(20) { it * 3f }
        assertNull(VaultGestureTrace.normalize(x, y, x.size, 1f))
    }
    @Test fun rejectsFlatAndNonFiniteInput() {
        assertNull(VaultGestureTrace.normalize(FloatArray(20) { it.toFloat() }, FloatArray(20), 20, 1f))
        assertNull(VaultGestureTrace.normalize(FloatArray(20) { Float.NaN }, FloatArray(20), 20, 1f))
    }
    @Test fun onlyMaskedTextPasswordIsEligible() {
        val text = android.text.InputType.TYPE_CLASS_TEXT
        assertTrue(VaultGestureStore.isMaskedPassword(text or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD))
        assertTrue(VaultGestureStore.isMaskedPassword(text or android.text.InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))
        assertFalse(VaultGestureStore.isMaskedPassword(text or android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD))
        assertFalse(VaultGestureStore.isMaskedPassword(text))
    }
    @Test fun diagnoseReportsSpecificRejectionReasons() {
        assertEquals(VaultGestureTrace.ShapeIssue.TOO_FEW_POINTS,
            VaultGestureTrace.diagnose(floatArrayOf(0f, 1f), floatArrayOf(0f, 1f), 2, 1f))
        assertEquals(VaultGestureTrace.ShapeIssue.TOO_SMALL,
            VaultGestureTrace.diagnose(FloatArray(10) { it.toFloat() }, FloatArray(10) { it.toFloat() }, 10, 1f))
        assertEquals(VaultGestureTrace.ShapeIssue.TOO_FLAT,
            VaultGestureTrace.diagnose(FloatArray(20) { it * 2f }, FloatArray(20), 20, 1f))
        assertEquals(VaultGestureTrace.ShapeIssue.TOO_STRAIGHT,
            VaultGestureTrace.diagnose(FloatArray(20) { it * 4f }, FloatArray(20) { it * 3f }, 20, 1f))
        val xs = FloatArray(25) { if (it < 13) it * 4f else (24 - it) * 4f }
        val ys = FloatArray(25) { if (it < 13) it * 2f else 24f - (it - 12) * 1f }
        assertEquals(VaultGestureTrace.ShapeIssue.NONE, VaultGestureTrace.diagnose(xs, ys, xs.size, 1f))
    }
    @Test fun matchesAlignedAcceptsSmallTiltAndRejectsMirrorOrReverse() {
        val enrolled = shape()
        val xs = FloatArray(25) { if (it < 13) it * 4f else (24 - it) * 4f }
        val ys = FloatArray(25) { if (it < 13) it * 2f else 24f - (it - 12) * 1f }
        val angle = 8.0 * Math.PI / 180.0
        val rx = FloatArray(xs.size) { (xs[it] * kotlin.math.cos(angle) - ys[it] * kotlin.math.sin(angle)).toFloat() }
        val ry = FloatArray(xs.size) { (xs[it] * kotlin.math.sin(angle) + ys[it] * kotlin.math.cos(angle)).toFloat() }
        val tilted = requireNotNull(VaultGestureTrace.normalize(rx, ry, xs.size, 1f))
        assertTrue(VaultGestureTrace.matchesAligned(enrolled, tilted))
        assertFalse(VaultGestureTrace.matchesAligned(enrolled, shape(true)))
        val mirrored = enrolled.copyOf().also { for (i in 1 until it.size step 2) it[i] = -it[i] }
        assertFalse(VaultGestureTrace.matchesAligned(enrolled, mirrored))
    }
    @Test fun toleranceBandsAllowProgressivelyMoreTiltButNeverMirrorOrReverse() {
        val enrolled = shape()
        val xs = FloatArray(25) { if (it < 13) it * 4f else (24 - it) * 4f }
        val ys = FloatArray(25) { if (it < 13) it * 2f else 24f - (it - 12) * 1f }
        fun rotate(deg: Double): FloatArray {
            val angle = deg * Math.PI / 180.0
            val rx = FloatArray(xs.size) { (xs[it] * kotlin.math.cos(angle) - ys[it] * kotlin.math.sin(angle)).toFloat() }
            val ry = FloatArray(xs.size) { (xs[it] * kotlin.math.sin(angle) + ys[it] * kotlin.math.cos(angle)).toFloat() }
            return requireNotNull(VaultGestureTrace.normalize(rx, ry, xs.size, 1f, VaultGestureTrace.Tolerance.RELAXED))
        }
        val tilted12 = rotate(12.0)
        val tilted16 = rotate(16.0)
        assertTrue(VaultGestureTrace.matchesAligned(enrolled, tilted12, VaultGestureTrace.Tolerance.BALANCED))
        assertTrue(VaultGestureTrace.matchesAligned(enrolled, tilted16, VaultGestureTrace.Tolerance.RELAXED))
        assertNotNull(VaultGestureTrace.average(listOf(enrolled, tilted12, enrolled), VaultGestureTrace.Tolerance.BALANCED))

        val reversed = shape(true)
        val mirroredY = enrolled.copyOf().also { for (i in 1 until it.size step 2) it[i] = -it[i] }
        val mirroredX = enrolled.copyOf().also { for (i in 0 until it.size step 2) it[i] = -it[i] }
        for (tol in VaultGestureTrace.Tolerance.entries) {
            assertFalse(VaultGestureTrace.matchesEnrollment(listOf(enrolled, enrolled, enrolled), reversed, tol))
            assertFalse(VaultGestureTrace.matchesEnrollment(listOf(enrolled, enrolled, enrolled), mirroredY, tol))
            assertFalse(VaultGestureTrace.matchesEnrollment(listOf(enrolled, enrolled, enrolled), mirroredX, tol))
        }

        val passScore = VaultGestureTrace.scoreEnrollment(listOf(enrolled, enrolled, enrolled), tilted12, VaultGestureTrace.Tolerance.BALANCED)
        assertTrue(passScore.matched)
        assertTrue(passScore.closenessPercent >= 70)
        val failScore = VaultGestureTrace.scoreEnrollment(listOf(enrolled, enrolled, enrolled), reversed, VaultGestureTrace.Tolerance.RELAXED)
        assertFalse(failScore.matched)
        assertTrue(failScore.closenessPercent < 70)
    }
    @Test fun straightDiagonalIsRejectedEvenOnRelaxed() {
        val x = FloatArray(20) { it * 4f }
        val y = FloatArray(20) { it * 3f }
        assertNull(VaultGestureTrace.normalize(x, y, x.size, 1f, VaultGestureTrace.Tolerance.RELAXED))
    }
}
