package helium314.keyboard.keyboard

import org.junit.Assert.*
import org.junit.Test

class OpticalGlassPolicyTest {
    @Test fun radiusAndSliderClamps() {
        assertEquals(22, OpticalGlassPolicy.defaultRadiusPx(1f))
        assertEquals(66, OpticalGlassPolicy.defaultRadiusPx(3f))
        assertEquals(140, OpticalGlassPolicy.radiusPx(36, 5f))
        assertEquals(10, OpticalGlassPolicy.spread(-20))
        assertEquals(36, OpticalGlassPolicy.spread(80))
        assertEquals(22, OpticalGlassPolicy.spread(21))
        assertEquals(6, OpticalGlassPolicy.depth(-1))
        assertEquals(44, OpticalGlassPolicy.depth(100))
        assertEquals(16, OpticalGlassPolicy.depth(15))
        assertEquals(0, OpticalGlassPolicy.intensity(-5))
        assertEquals(100, OpticalGlassPolicy.intensity(200))
        assertEquals(25, OpticalGlassPolicy.intensity(24))
    }

    @Test fun premiumDefaultsAndSmoothstep() {
        assertEquals(25, OpticalGlassPolicy.DEFAULT_INTENSITY)
        assertEquals(16, OpticalGlassPolicy.DEFAULT_DEPTH_DP)
        assertEquals(22, OpticalGlassPolicy.DEFAULT_SPREAD_DP)
        assertEquals(140, OpticalGlassPolicy.topAlpha(174, true, 25))
        assertEquals(141, OpticalGlassPolicy.topAlpha(172, false, 25))
        val offsets = OpticalGlassPolicy.offsetsDp(16)
        assertEquals(13, offsets.size)
        assertEquals(0f, offsets.first(), 0f)
        assertEquals(16f, offsets.last(), 0f)
        assertTrue(offsets.asList().zipWithNext().all { (a, b) -> a < b })
    }

    @Test fun allBedsRemainMonotoneAndZeroIntensityIsFlat() {
        for (dark in listOf(true, false)) for (bed in 0..255) {
            assertTrue(OpticalGlassPolicy.alphas(bed, dark, 0).all { it == bed })
            for (intensity in 0..100 step 5) {
                val a = OpticalGlassPolicy.alphas(bed, dark, intensity)
                assertEquals(13, a.size)
                assertEquals(bed, a.last())
                assertTrue(a.asList().zipWithNext().all { (x,y) -> x <= y })
                assertTrue(a.first() >= minOf(bed, if (dark) 36 else 46))
            }
            assertEquals(minOf(bed, if (dark) 36 else 46),
                OpticalGlassPolicy.topAlpha(bed, dark, 100))
        }
    }

    @Test fun scrimHasNoChromaticTint() {
        val neutral = OpticalGlassPolicy.neutralTint(0xae12ff48.toInt())
        assertEquals(0xae, neutral ushr 24)
        assertEquals(neutral ushr 16 and 255, neutral ushr 8 and 255)
        assertEquals(neutral ushr 8 and 255, neutral and 255)
    }

    @Test fun preferencesUseSeparateDpProfilesAndIgnoreLegacyPx() {
        val old = mapOf("pref_frosted_blur_radius" to 150)
        assertEquals(OpticalGlassOptions(), OpticalGlassPreferences.saved(old, false))
        val values = old + mapOf("pref_frosted_bleed_intensity" to 103,
            "pref_frosted_bleed_depth_dp" to 15, "pref_frosted_bleed_spread_dp_night" to 34)
        assertEquals(OpticalGlassOptions(100,16,22), OpticalGlassPreferences.saved(values, false))
        assertEquals(OpticalGlassOptions(25,16,34), OpticalGlassPreferences.saved(values, true))
    }
}
