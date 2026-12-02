// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import org.junit.Assert.assertEquals
import org.junit.Test

class LightingReusePolicyTest {
    private val base=LightingShaderConfig(true,0xff2468ff.toInt(),true,0xffef2255.toInt())

    @Test fun stableLayoutAndRestingAccentDoNotRebuild() {
        assertEquals(LightingRebuild(true,true),LightingReusePolicy.rebuild(null,base,false))
        repeat(120) {
            assertEquals(LightingRebuild(false,false),LightingReusePolicy.rebuild(base,base,false))
        }
    }

    @Test fun voicePhaseChangeKeepsAccentShader() {
        assertEquals(LightingRebuild(false,true),LightingReusePolicy.rebuild(base,
            base.copy(voiceColor=0xff12ddee.toInt()),false))
    }

    @Test fun accentColorChangeKeepsVoiceShader() {
        assertEquals(LightingRebuild(true,false),LightingReusePolicy.rebuild(base,
            base.copy(accentColor=0xffaa6622.toInt()),false))
    }

    @Test fun geometryAndOwnerChangeInvalidateBothPasses() {
        assertEquals(LightingRebuild(true,true),LightingReusePolicy.rebuild(base,base,true))
    }

    @Test fun disablingAndEnablingAreIndependent() {
        val disabled=base.copy(accentEnabled=false)
        assertEquals(LightingRebuild(true,false),LightingReusePolicy.rebuild(base,disabled,false))
        val newColor=disabled.copy(accentColor=3)
        assertEquals(LightingRebuild(false,false),LightingReusePolicy.rebuild(disabled,newColor,false))
        assertEquals(LightingRebuild(true,false),LightingReusePolicy.rebuild(newColor,newColor.copy(accentEnabled=true),false))
        assertEquals(LightingRebuild(false,true),LightingReusePolicy.rebuild(base,base.copy(voiceEnabled=false),false))
    }
}
