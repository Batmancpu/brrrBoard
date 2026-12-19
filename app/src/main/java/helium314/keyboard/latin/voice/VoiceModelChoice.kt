// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import android.content.Context
import helium314.keyboard.latin.utils.prefs

/** One normal ASR model. The old packs remain usable only until migration succeeds. */
internal object VoiceModelChoice {
    const val PREFERENCE_KEY = "brr_active_offline_voice_model_v1"
    @Volatile private var fluidFailedThisProcess = false

    fun installed(context: Context): List<VoiceModelPack> =
        (listOf(FluidProVoiceModelManifest.pack) + FluidProVoiceModelManifest.retiredPacks)
            .filter { VoiceModelInstaller.isInstalled(context, it) }

    fun active(context: Context): VoiceModelPack? {
        val available = installed(context)
        return available.firstOrNull { it.id == FluidProVoiceModelManifest.ID && !fluidFailedThisProcess }
            ?: available.firstOrNull { it.id != FluidProVoiceModelManifest.ID }
    }

    fun noteInitializationFailure(pack: VoiceModelPack) {
        if (pack.id == FluidProVoiceModelManifest.ID) {
            fluidFailedThisProcess = true
            BoardModelRecovery.voiceRuntimeFailure()
        }
    }

    fun retryFluid() { fluidFailedThisProcess = false }

    fun select(context: Context, pack: VoiceModelPack): Boolean {
        if (pack.id != FluidProVoiceModelManifest.ID || !VoiceModelInstaller.isInstalled(context, pack)) return false
        fluidFailedThisProcess = false
        context.prefs().edit().putString(PREFERENCE_KEY, pack.id).apply()
        return true
    }
}
