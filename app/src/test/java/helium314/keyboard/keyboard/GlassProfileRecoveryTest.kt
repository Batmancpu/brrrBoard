package helium314.keyboard.keyboard

import helium314.keyboard.latin.settings.Settings
import org.junit.Assert.*
import org.junit.Test

class GlassProfileRecoveryTest {
    @Test fun missingDarkProfileRecoversExactTypedValuesWithoutLightWrites() {
        val values = mapOf<String, Any>(Settings.PREF_FROSTED_BG_TRANSPARENCY to 77,
            Settings.PREF_FROSTED_DUST_ALPHA to 3f, Settings.PREF_FROSTED_COLOR_BLEND to 19)
        val changes = GlassProfileRecovery.darkUpdates(values, 3f)
        assertEquals(92, changes[Settings.PREF_FROSTED_BG_TRANSPARENCY_NIGHT])
        assertEquals(93, changes[Settings.PREF_FROSTED_KEY_TRANSPARENCY_NIGHT])
        assertEquals(100, changes[Settings.PREF_FROSTED_COLOR_BLEND_NIGHT])
        assertEquals(250, changes[Settings.PREF_FROSTED_SATURATION_NIGHT])
        assertEquals(72, changes[Settings.PREF_FROSTED_ALPHABET_VIBRANCY_NIGHT])
        assertEquals(0, changes[Settings.PREF_FROSTED_SPECIAL_VIBRANCY_NIGHT])
        assertEquals(150, changes[Settings.PREF_FROSTED_BLUR_RADIUS_NIGHT])
        assertEquals(5f, changes[Settings.PREF_FROSTED_DUST_ALPHA_NIGHT])
        assertEquals(36, changes["pref_frosted_bleed_spread_dp_night"])
        assertTrue(changes.keys.all { it.endsWith("_night") })
        assertTrue(GlassProfileRecovery.darkUpdates(values + changes, 3f).isEmpty())
    }

    @Test fun recognizablyResetDarkMaterialRecoversButCustomizedDarkDoesNot() {
        val old = mapOf<String, Any>(
            Settings.PREF_FROSTED_BG_TRANSPARENCY_NIGHT to 174,
            Settings.PREF_FROSTED_KEY_TRANSPARENCY_NIGHT to 123,
            Settings.PREF_FROSTED_COLOR_BLEND_NIGHT to 100,
            Settings.PREF_FROSTED_SATURATION_NIGHT to 100,
            Settings.PREF_FROSTED_SPECIAL_VIBRANCY_NIGHT to 100,
            Settings.PREF_FROSTED_ALPHABET_VIBRANCY_NIGHT to 100,
            "pref_frosted_bleed_spread_dp_night" to 24)
        val recovered = GlassProfileRecovery.darkUpdates(old, 3f)
        assertEquals(92, recovered[Settings.PREF_FROSTED_BG_TRANSPARENCY_NIGHT])
        assertFalse(recovered.containsKey("pref_frosted_bleed_spread_dp_night"))
        val custom = old + (Settings.PREF_FROSTED_BG_TRANSPARENCY_NIGHT to 101)
        assertFalse(GlassProfileRecovery.darkUpdates(custom, 3f)
            .containsKey(Settings.PREF_FROSTED_BG_TRANSPARENCY_NIGHT))
    }

    @Test fun lightSnapshotKeepsCurrentVisualValues() {
        val light = GlassProfileRecovery.readLight(mapOf(
            Settings.PREF_FROSTED_BG_TRANSPARENCY to 67,
            Settings.PREF_FROSTED_KEY_TRANSPARENCY to 21,
            Settings.PREF_FROSTED_DUST_ALPHA to 3.5f))
        assertEquals(67, light.bgTransparency)
        assertEquals(21, light.keyTransparency)
        assertEquals(3.5f, light.dustAlpha, 0f)
    }

    @Test fun darkRadiusChoosesNearestSupportedValue() {
        for (i in 1..1000) {
            val density = i / 100f
            val spread = OpticalGlassPolicy.recoveredDarkSpread(density)
            assertTrue(spread in 10..36 && spread % 2 == 0)
            val radius = OpticalGlassPolicy.radiusPx(spread, density)
            assertTrue(radius <= 140)
            assertEquals((10..36 step 2).maxOf { OpticalGlassPolicy.radiusPx(it, density) }, radius)
        }
        assertEquals(108, OpticalGlassPolicy.radiusPx(OpticalGlassPolicy.recoveredDarkSpread(3f), 3f))
        assertEquals(28, OpticalGlassPolicy.recoveredDarkSpread(5f))
    }
}
