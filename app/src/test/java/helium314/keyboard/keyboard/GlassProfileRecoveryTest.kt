package helium314.keyboard.keyboard

import helium314.keyboard.latin.settings.Settings
import org.junit.Assert.*
import org.junit.Test

class GlassProfileRecoveryTest {
    @Test fun missingDarkProfileRecoversExactTypedValuesWithoutLightWrites() {
        val values = mapOf<String, Any>(Settings.PREF_FROSTED_BG_TRANSPARENCY to 77,
            Settings.PREF_FROSTED_DUST_ALPHA to 3f, Settings.PREF_FROSTED_COLOR_BLEND to 19)
        val changes = GlassProfileRecovery.darkUpdates(values)
        assertEquals(92, changes[Settings.PREF_FROSTED_BG_TRANSPARENCY_NIGHT])
        assertEquals(93, changes[Settings.PREF_FROSTED_KEY_TRANSPARENCY_NIGHT])
        assertEquals(100, changes[Settings.PREF_FROSTED_COLOR_BLEND_NIGHT])
        assertEquals(250, changes[Settings.PREF_FROSTED_SATURATION_NIGHT])
        assertEquals(72, changes[Settings.PREF_FROSTED_ALPHABET_VIBRANCY_NIGHT])
        assertEquals(0, changes[Settings.PREF_FROSTED_SPECIAL_VIBRANCY_NIGHT])
        assertEquals(150, changes[Settings.PREF_FROSTED_BLUR_RADIUS_NIGHT])
        assertEquals(5f, changes[Settings.PREF_FROSTED_DUST_ALPHA_NIGHT])
        assertTrue(changes.keys.all { it.endsWith("_night") })
        assertTrue(GlassProfileRecovery.darkUpdates(values + changes).isEmpty())
    }

    @Test fun explicitDarkValuesAreNeverReinterpretedAsDefaults() {
        val saved = mapOf<String, Any>(
            Settings.PREF_FROSTED_BG_TRANSPARENCY_NIGHT to 174,
            Settings.PREF_FROSTED_KEY_TRANSPARENCY_NIGHT to 123,
            Settings.PREF_FROSTED_COLOR_BLEND_NIGHT to 100,
            Settings.PREF_FROSTED_SATURATION_NIGHT to 100,
            Settings.PREF_FROSTED_SPECIAL_VIBRANCY_NIGHT to 100,
            Settings.PREF_FROSTED_ALPHABET_VIBRANCY_NIGHT to 100,
            Settings.PREF_FROSTED_BLUR_RADIUS_NIGHT to 119)
        assertTrue(GlassProfileRecovery.darkUpdates(saved).keys.none { it in saved })
    }

    @Test fun lightSnapshotKeepsCurrentVisualValues() {
        val light = GlassProfileRecovery.readLight(mapOf(
            Settings.PREF_FROSTED_BG_TRANSPARENCY to 67,
            Settings.PREF_FROSTED_KEY_TRANSPARENCY to 21,
            Settings.PREF_FROSTED_BLUR_RADIUS to 97,
            Settings.PREF_FROSTED_DUST_ALPHA to 3.5f))
        assertEquals(67, light.bgTransparency)
        assertEquals(21, light.keyTransparency)
        assertEquals(97, light.blurRadius)
        assertEquals(3.5f, light.dustAlpha, 0f)
    }

    @Test fun retiredSpreadMigratesOnlyEffectiveLightRadius() {
        val key = "pref_frosted_bleed_spread_dp"
        assertEquals(72, GlassProfileRecovery.migratedRadius(mapOf(key to 24), 3f))
        assertEquals(140, GlassProfileRecovery.migratedRadius(mapOf(key to 36), 5f))
        assertEquals(95, GlassProfileRecovery.migratedRadius(mapOf(key to 22,
            Settings.PREF_FROSTED_BLUR_RADIUS to 95), 3f))
        assertEquals(66, GlassProfileRecovery.migratedRadius(mapOf(key to 22), 3f))
        assertNull(GlassProfileRecovery.migratedRadius(emptyMap<String, Any>(), 3f))
        assertNull(GlassProfileRecovery.migratedRadius(mapOf(key to "bad"), 3f))
        assertNull(GlassProfileRecovery.migratedRadius(mapOf("${key}_night" to 24), 3f))
    }
}
