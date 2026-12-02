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
    val blurRadius: Int,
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
    // Migration-only names. Remove after successful conversion, never used by rendering.
    private const val OLD_SPREAD = "pref_frosted_bleed_spread_dp"
    private val retiredKeys = listOf("pref_frosted_bleed_intensity",
        "pref_frosted_bleed_depth_dp", OLD_SPREAD).flatMap { listOf(it, it + "_night") }
    @Volatile private var completed = false

    private fun local(context: Context): SharedPreferences {
        val app = context.applicationContext
        val storage = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && !app.isDeviceProtectedStorage)
            app.createDeviceProtectedStorageContext() else app
        return storage.getSharedPreferences(STORE, Context.MODE_PRIVATE)
    }

    internal fun migratedRadius(values: Map<String, *>, density: Float): Int? {
        val spread = values[OLD_SPREAD] as? Int ?: return null
        // A staged default may have been written by Apply, even when no radius
        // change was intended. Keep a valid pre-experiment custom radius in that case.
        val legacy = values[Settings.PREF_FROSTED_BLUR_RADIUS] as? Int
        if (spread == 22 && legacy != null && legacy in 10..150) return legacy
        val bounded = spread.coerceIn(10, 36)
        val even = ((bounded + 1) / 2) * 2
        return (even * density + .5f).toInt().coerceIn(10, 140)
    }

    private fun retireExperiment(prefs: SharedPreferences, density: Float): Boolean {
        val values = prefs.all
        if (retiredKeys.none(values::containsKey)) return true
        val editor = prefs.edit()
        migratedRadius(values, density)?.let { editor.putInt(Settings.PREF_FROSTED_BLUR_RADIUS, it) }
        // Dark spread was not the active radius in the last release. Retain the
        // original standard dark radius (or its 150px default), never migrate the inactive control.
        retiredKeys.forEach { editor.remove(it) }
        return editor.commit()
    }

    internal fun readLight(values: Map<String, *>): GlassLightBaseline {
        fun int(key: String, fallback: Int) = (values[key] as? Int) ?: fallback
        return GlassLightBaseline(
            int(Settings.PREF_FROSTED_BLUR_RADIUS, Defaults.PREF_FROSTED_BLUR_RADIUS).coerceIn(10,150),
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
        return editor.putInt(Settings.PREF_FROSTED_BLUR_RADIUS, profile.blurRadius)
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

    private val recoveredMaterial = linkedMapOf(
        Settings.PREF_FROSTED_KEY_TRANSPARENCY_NIGHT to Defaults.PREF_FROSTED_KEY_TRANSPARENCY_NIGHT,
        Settings.PREF_FROSTED_BG_TRANSPARENCY_NIGHT to Defaults.PREF_FROSTED_BG_TRANSPARENCY_NIGHT,
        Settings.PREF_FROSTED_COLOR_BLEND_NIGHT to Defaults.PREF_FROSTED_COLOR_BLEND_NIGHT,
        Settings.PREF_FROSTED_SATURATION_NIGHT to Defaults.PREF_FROSTED_SATURATION_NIGHT,
        Settings.PREF_FROSTED_SPECIAL_VIBRANCY_NIGHT to Defaults.PREF_FROSTED_SPECIAL_VIBRANCY_NIGHT,
        Settings.PREF_FROSTED_ALPHABET_VIBRANCY_NIGHT to Defaults.PREF_FROSTED_ALPHABET_VIBRANCY_NIGHT,
        Settings.PREF_FROSTED_BLUR_RADIUS_NIGHT to Defaults.PREF_FROSTED_BLUR_RADIUS_NIGHT
    )

    /** Fill only missing keys: the owner's existing frost settings win. */
    internal fun darkUpdates(values: Map<String, *>): Map<String, Any> {
        val out = linkedMapOf<String, Any>()
        recoveredMaterial.forEach { (key, value) ->
            if (!values.containsKey(key)) out[key] = value
        }
        if (!values.containsKey(Settings.PREF_FROSTED_DUST_ALPHA_NIGHT))
            out[Settings.PREF_FROSTED_DUST_ALPHA_NIGHT] = Defaults.PREF_FROSTED_DUST_ALPHA_NIGHT
        return out
    }

    @JvmStatic @Synchronized
    fun ensure(context: Context, prefs: SharedPreferences) {
        // Voice workers must not race a main-process preferences migration.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            Application.getProcessName() != context.packageName) return
        if (completed) return
        val store = local(context)
        val density = context.resources.displayMetrics.density
        if (!retireExperiment(prefs, density) || !retireExperiment(store, density)) return
        if (store.getBoolean(MIGRATED, false)) {
            completed = true
            return
        }
        val values = prefs.all
        if (!captureLight(store, values)) return
        val updates = darkUpdates(values)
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
