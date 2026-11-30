// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import androidx.annotation.RequiresApi

/** Local glass optics: only an existing IME RenderNode is sampled, never host pixels.
 *  Design reference: MrSluffy/blur-engine (Apache-2.0), blur followed by edge refraction.
 *  Original shader, no imported implementation or new capture engine.
 */
@RequiresApi(33)
internal object ClipboardSceneLens {
    fun effect(blur: RenderEffect,width: Int,height: Int,bleed: Int,density: Float): RenderEffect =
        runCatching {
            val shader = RuntimeShader("""
                uniform shader source;
                uniform float2 dimensions;
                uniform float bleed;
                uniform float rim;
                half4 main(float2 p) {
                    float2 lo = float2(0.0, bleed);
                    float2 hi = dimensions - float2(0.0, bleed);
                    float2 center = (lo + hi) * 0.5;
                    float2 d = min(p - lo, hi - p);
                    float e = clamp(min(d.x,d.y) / rim,0.0,1.0);
                    float2 direction = normalize(center - p + float2(0.001));
                    float2 samplePoint = clamp(center + (p-center)/1.045 + direction * (1.0-e)*(1.0-e)*rim*0.18,
                        float2(0.0), dimensions - float2(1.0));
                    return source.eval(samplePoint);
                }
            """.trimIndent())
            shader.setFloatUniform("dimensions",width.toFloat(),height.toFloat())
            shader.setFloatUniform("bleed",bleed.toFloat())
            shader.setFloatUniform("rim",16f*density)
            RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(shader,"source"),blur)
        }.getOrDefault(blur)
}
