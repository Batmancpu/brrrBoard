// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.content.Context
import android.content.SharedPreferences
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.utils.prefs

internal data class OpticalGlassOptions(
    val intensity: Int = Defaults.PREF_FROSTED_BLEED_INTENSITY,
    val depthDp: Int = Defaults.PREF_FROSTED_BLEED_DEPTH_DP,
    val spreadDp: Int = Defaults.PREF_FROSTED_BLEED_SPREAD_DP
) {
    fun normalized() = OpticalGlassOptions(OpticalGlassPolicy.intensity(intensity),
        OpticalGlassPolicy.depth(depthDp), OpticalGlassPolicy.spread(spreadDp))
}

internal object OpticalGlassPreferences {
    private fun key(name: String, dark: Boolean) = "pref_frosted_bleed_" + name + if (dark) "_night" else ""
    @Volatile var preview: OpticalGlassOptions? = null

    fun saved(values: Map<String, *>, dark: Boolean, density: Float? = null): OpticalGlassOptions {
        fun read(name: String, fallback: Int): Int =
            (values[key(name, dark)] as? Number)?.toInt() ?: fallback
        return OpticalGlassOptions(
            read("intensity", Defaults.PREF_FROSTED_BLEED_INTENSITY),
            read("depth_dp", Defaults.PREF_FROSTED_BLEED_DEPTH_DP),
            read("spread_dp", if (dark && density != null) OpticalGlassPolicy.recoveredDarkSpread(density)
                else Defaults.PREF_FROSTED_BLEED_SPREAD_DP)
        ).normalized()
    }

    fun current(context: Context, dark: Boolean): OpticalGlassOptions =
        preview ?: saved(context.prefs().all, dark, context.resources.displayMetrics.density)

    fun persist(editor: SharedPreferences.Editor, dark: Boolean, options: OpticalGlassOptions) {
        val o = options.normalized()
        editor.putInt(key("intensity", dark), o.intensity)
            .putInt(key("depth_dp", dark), o.depthDp)
            .putInt(key("spread_dp", dark), o.spreadDp)
    }
}
