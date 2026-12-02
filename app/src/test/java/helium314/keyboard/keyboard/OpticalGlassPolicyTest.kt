package helium314.keyboard.keyboard

import org.junit.Assert.*
import org.junit.Test

class OpticalGlassPolicyTest {
    @Test fun densityScaledDefaultAndSavedRadius() {
        assertEquals(40, OpticalGlassPolicy.defaultRadiusPx(1f))
        assertEquals(120, OpticalGlassPolicy.defaultRadiusPx(3f))
        assertEquals(150, OpticalGlassPolicy.defaultRadiusPx(5f))
        assertEquals(73, OpticalGlassPolicy.radiusPx(73, 3f))
        assertEquals(150, OpticalGlassPolicy.radiusPx(250, 3f))
    }
    @Test fun stopsAreMonotoneAndMatchConfiguredBed() {
        for (dark in listOf(true, false)) for (bed in 0..255) {
            val a = OpticalGlassPolicy.alphas(bed, dark)
            assertEquals(OpticalGlassPolicy.offsetsDp.size, a.size)
            assertTrue(a.size >= 8)
            assertEquals(minOf(bed, if (dark) 15 else 26), a.first())
            assertEquals(bed, a.last())
            assertTrue(a.asList().zipWithNext().all { (x,y) -> x <= y })
        }
        assertEquals(56f, OpticalGlassPolicy.offsetsDp.last(), 0f)
    }
}
