// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.dialogs

import org.junit.Assert.*
import org.junit.Test

class GlassStudioPreferencesTest {
    @Test fun actionRailKeepsResponsiveBreakpoints() {
        assertFalse(glassRailStacks(264f, 1.45f))
        assertFalse(glassRailStacks(400f, 1f))
        assertTrue(glassRailStacks(263f, 1f))
        assertTrue(glassRailStacks(400f, 1.46f))
    }
    @Test fun validAndMissingValuesAreNeverRewritten() {
        val p = GlassStudioPreferences(mapOf("blur" to 80, "dust" to 5f, "enabled" to false, "other" to "keep"))
        assertEquals(80, p.int("blur", 50, 10, 150))
        assertEquals(5f, p.float("dust", 3f, 1f, 10f), 0f)
        assertFalse(p.boolean("enabled", true))
        assertEquals(100, p.int("missing", 100, 0, 500))
        assertNull(p.string("wallpaper"))
        assertTrue(p.repairs().isEmpty())
    }
    @Test fun malformedAndLegacyValuesBecomeSafeAndTyped() {
        val p = GlassStudioPreferences(mapOf("blur" to "88", "alpha" to 999L,
            "dust" to Float.NaN, "infinite" to "Infinity", "enabled" to "false",
            "wallpaper" to 4, "invalid" to "broken", "unrelated" to "keep"))
        assertEquals(88, p.int("blur", 80, 10, 150))
        assertEquals(255, p.int("alpha", 57, 0, 255))
        assertEquals(5f, p.float("dust", 5f, 1f, 10f), 0f)
        assertEquals(5f, p.float("infinite", 5f, 1f, 10f), 0f)
        assertFalse(p.boolean("enabled", true))
        assertNull(p.string("wallpaper"))
        assertEquals(100, p.int("invalid", 100, 50, 250))
        assertEquals(mapOf("blur" to 88, "alpha" to 255, "dust" to 5f,
            "infinite" to 5f, "enabled" to false, "wallpaper" to null, "invalid" to 100),
            p.repairs())
    }
}
