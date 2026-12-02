// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings

/**
 * One installation-local baseline, independent of the portable preferences.
 * The app disables Android backup and the custom settings export reads only the
 * main preference store. This store contains whitelisted visual settings only.
 */
internal data class GlassLightBaseline(
    val optics: OpticalGlassOptions,
    val legacyRadius: Int,
    val keyTransparency: Int,
    val bgTransparency: Int,
    val colorBlend: Int,
    val saturation: Int,
    val specialVibrancy: Int,
    val alphabetVibrancy: Int,
    val dustAlpha: Float,
    val theme: String
)

object GlassProfileRecovery {
    private const val STORE = "brr_glass_profile_baseline_v1"
    private const val CAPTURED = "light_captured"
    private const val MIGRATED = "dark_recovery_complete"
    private const val SPREAD_NIGHT = "pref_frosted_bleed_spread_dp_night"
    @Volatile private var completed = false

    private fun local(context: Context): SharedPreferences {
        val app = context.applicationContext
        val storage = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && !app.isDeviceProtectedStorage)
            app.createDeviceProtectedStorageContext() else app
        return storage.getSharedPreferences(STORE, Context.MODE_PRIVATE)
    }

    internal fun readLight(values: Map<String, *>): GlassLightBaseline {
        fun int(key: String, fallback: Int) = (values[key] as? Int) ?: fallback
        return GlassLightBaseline(
            OpticalGlassPreferences.saved(values, false),
            int(Settings.PREF_FROSTED_BLUR_RADIUS, Defaults.PREF_FROSTED_BLUR_RADIUS),
            int(Settings.PREF_FROSTED_KEY_TRANSPARENCY, Defaults.PREF_FROSTED_KEY_TRANSPARENCY),
            int(Settings.PREF_FROSTED_BG_TRANSPARENCY, Defaults.PREF_FROSTED_BG_TRANSPARENCY),
            int(Settings.PREF_FROSTED_COLOR_BLEND, Defaults.PREF_FROSTED_COLOR_BLEND),
            int(Settings.PREF_FROSTED_SATURATION, Defaults.PREF_FROSTED_SATURATION),
            int(Settings.PREF_FROSTED_SPECIAL_VIBRANCY, Defaults.PREF_FROSTED_SPECIAL_VIBRANCY),
            int(Settings.PREF_FROSTED_ALPHABET_VIBRANCY, Defaults.PREF_FROSTED_ALPHABET_VIBRANCY),
            (values[Settings.PREF_FROSTED_DUST_ALPHA] as? Float) ?: Defaults.PREF_FROSTED_DUST_ALPHA,
            (values[Settings.PREF_THEME_COLORS] as? String) ?: Defaults.PREF_THEME_COLORS
        )
    }

    internal fun lightResetBaseline(context: Context): GlassLightBaseline {
        val store = local(context)
        return readLight(if (store.getBoolean(CAPTURED, false)) store.all else emptyMap<String, Any>())
    }

    private fun captureLight(store: SharedPreferences, values: Map<String, *>): Boolean {
        if (store.getBoolean(CAPTURED, false)) return true
        val profile = readLight(values)
        val editor = store.edit()
        OpticalGlassPreferences.persist(editor, false, profile.optics)
        return editor.putInt(Settings.PREF_FROSTED_BLUR_RADIUS, profile.legacyRadius)
            .putInt(Settings.PREF_FROSTED_KEY_TRANSPARENCY, profile.keyTransparency)
            .putInt(Settings.PREF_FROSTED_BG_TRANSPARENCY, profile.bgTransparency)
            .putInt(Settings.PREF_FROSTED_COLOR_BLEND, profile.colorBlend)
            .putInt(Settings.PREF_FROSTED_SATURATION, profile.saturation)
            .putInt(Settings.PREF_FROSTED_SPECIAL_VIBRANCY, profile.specialVibrancy)
            .putInt(Settings.PREF_FROSTED_ALPHABET_VIBRANCY, profile.alphabetVibrancy)
            .putFloat(Settings.PREF_FROSTED_DUST_ALPHA, profile.dustAlpha)
            .putString(Settings.PREF_THEME_COLORS, profile.theme)
            .putBoolean(CAPTURED, true).commit()
    }

    private val oldMaterial = linkedMapOf(
        Settings.PREF_FROSTED_KEY_TRANSPARENCY_NIGHT to 123,
        Settings.PREF_FROSTED_BG_TRANSPARENCY_NIGHT to 174,
        Settings.PREF_FROSTED_COLOR_BLEND_NIGHT to 100,
        Settings.PREF_FROSTED_SATURATION_NIGHT to 100,
        Settings.PREF_FROSTED_SPECIAL_VIBRANCY_NIGHT to 100,
        Settings.PREF_FROSTED_ALPHABET_VIBRANCY_NIGHT to 100
    )

    private val recoveredMaterial = linkedMapOf(
        Settings.PREF_FROSTED_KEY_TRANSPARENCY_NIGHT to Defaults.PREF_FROSTED_KEY_TRANSPARENCY_NIGHT,
        Settings.PREF_FROSTED_BG_TRANSPARENCY_NIGHT to Defaults.PREF_FROSTED_BG_TRANSPARENCY_NIGHT,
        Settings.PREF_FROSTED_COLOR_BLEND_NIGHT to Defaults.PREF_FROSTED_COLOR_BLEND_NIGHT,
        Settings.PREF_FROSTED_SATURATION_NIGHT to Defaults.PREF_FROSTED_SATURATION_NIGHT,
        Settings.PREF_FROSTED_SPECIAL_VIBRANCY_NIGHT to Defaults.PREF_FROSTED_SPECIAL_VIBRANCY_NIGHT,
        Settings.PREF_FROSTED_ALPHABET_VIBRANCY_NIGHT to Defaults.PREF_FROSTED_ALPHABET_VIBRANCY_NIGHT,
        Settings.PREF_FROSTED_BLUR_RADIUS_NIGHT to Defaults.PREF_FROSTED_BLUR_RADIUS_NIGHT
    )

    /** Only a complete old material reset signature is eligible for replacement.
     * A partially present/customized profile receives missing values only.
     */
    internal fun darkUpdates(values: Map<String, *>, density: Float): Map<String, Any> {
        val reset = oldMaterial.all { (key, value) -> values[key] == value } &&
            (!values.containsKey(Settings.PREF_FROSTED_DUST_ALPHA_NIGHT) ||
                values[Settings.PREF_FROSTED_DUST_ALPHA_NIGHT] == 5f) &&
            (!values.containsKey(Settings.PREF_FROSTED_BLUR_RADIUS_NIGHT) ||
                values[Settings.PREF_FROSTED_BLUR_RADIUS_NIGHT] == 150)
        val out = linkedMapOf<String, Any>()
        recoveredMaterial.forEach { (key, value) ->
            if (!values.containsKey(key) || reset) out[key] = value
        }
        if (!values.containsKey(Settings.PREF_FROSTED_DUST_ALPHA_NIGHT) || reset)
            out[Settings.PREF_FROSTED_DUST_ALPHA_NIGHT] = Defaults.PREF_FROSTED_DUST_ALPHA_NIGHT
        val oldOptics = OpticalGlassPreferences.saved(values, true)
        if (!values.containsKey(SPREAD_NIGHT) ||
            (reset && oldOptics == OpticalGlassOptions()))
            out[SPREAD_NIGHT] = OpticalGlassPolicy.recoveredDarkSpread(density)
        return out
    }

    @JvmStatic @Synchronized
    fun ensure(context: Context, prefs: SharedPreferences) {
        // Voice workers must not race a main-process preferences migration.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            Application.getProcessName() != context.packageName) return
        if (completed) return
        val store = local(context)
        if (store.getBoolean(MIGRATED, false)) {
            completed = true
            return
        }
        val values = prefs.all
        if (!captureLight(store, values)) return
        val updates = darkUpdates(values, context.resources.displayMetrics.density)
        val editor = prefs.edit()
        updates.forEach { (key, value) ->
            when (value) {
                is Int -> editor.putInt(key, value)
                is Float -> editor.putFloat(key, value)
            }
        }
        // Preserve the live light/shared values and active theme. The obsolete
        // highlight preference, if present/imported, is ignored by the renderer.
        if (!editor.commit()) return
        completed = store.edit().putBoolean(MIGRATED, true).commit()
    }
}
