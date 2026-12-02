// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

internal data class LightingShaderConfig(val accentEnabled: Boolean, val accentColor: Int,
    val voiceEnabled: Boolean, val voiceColor: Int)
internal data class LightingRebuild(val accent: Boolean, val voice: Boolean)

/** Cache invalidation only. Does not change any optical or animation parameters. */
internal object LightingReusePolicy {
    fun rebuild(previous: LightingShaderConfig?, current: LightingShaderConfig,
        geometryChanged: Boolean): LightingRebuild {
        if (geometryChanged || previous == null) return LightingRebuild(true, true)
        return LightingRebuild(
            previous.accentEnabled != current.accentEnabled ||
                (current.accentEnabled && previous.accentColor != current.accentColor),
            previous.voiceEnabled != current.voiceEnabled ||
                (current.voiceEnabled && previous.voiceColor != current.voiceColor))
    }
}
