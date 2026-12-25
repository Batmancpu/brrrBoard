// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.Matrix
import android.os.Build
import android.os.SystemClock
import kotlin.math.sqrt
import kotlin.math.exp
import kotlin.math.roundToInt

/** A session-owned, volatile scalar. No recording copies, logging, or persistence. */
class VoiceVisualMeter(private val responsive: Boolean = false) {
    @Volatile private var amplitude=0f
    @Volatile private var updated=0L
    // Capture-thread-only bounded noise estimate. No per-frame buffer or model.
    private var noiseFloor=.002f
    fun accept(bytes:ByteArray,count:Int): Boolean {
        val end=minOf(bytes.size,count)
        var i=0; var sum=0.0; var n=0
        while(i+1<end) {
            val sample=((bytes[i].toInt() and 255) or (bytes[i+1].toInt() shl 8))/32768f
            sum+=sample*sample; n++; i+=8
        }
        if(n<=0) return false
        val rms=sqrt(sum/n).toFloat()
        if (!responsive) {
            amplitude=(rms*5f).coerceIn(0f,1f)
            updated=SystemClock.uptimeMillis()
            return rms>.008f
        }
        // Adapt slowly and only in quiet frames; normal words cannot train the
        // floor upward and make the glow insensitive to the next syllable.
        if(rms < .008f) noiseFloor=(noiseFloor+.025f*(rms-noiseFloor)).coerceIn(.001f,.006f)
        val above=(rms-noiseFloor*1.4f).coerceAtLeast(0f)
        amplitude=sqrt((above/.11f).coerceIn(0f,1f))
        updated=SystemClock.uptimeMillis()
        // A raw tail that might be speech vetoes auto-stop until VAD catches up.
        return rms > maxOf(.008f, noiseFloor*3f)
    }
    fun value(now:Long):Float = amplitude*exp(-((now-updated-(if(responsive)80L else 120L))
        .coerceAtLeast(0L).toFloat()/(if(responsive)120f else 160f)))
}

/** Local optical emission only; the real microphone and privacy badge stay above it. */
internal class RubyMicAura(private val context:Context) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val fallback=Paint(Paint.ANTI_ALIAS_FLAG)
    private val matrix=Matrix()
    private var apiShader:Shader?=null
    private var fallbackShader:RadialGradient?=null
    private var w=0;private var h=0
    private var dark=true
    private var harmony=false
    private var processing=false
    private var opacity=0f
    private var energy=0f
    private var phase=0f
    fun configure(width:Int,height:Int,isDark:Boolean,redHarmony:Boolean,isProcessing:Boolean) {
        if(width<=0||height<=0)return
        if(w==width&&h==height&&dark==isDark&&harmony==redHarmony&&processing==isProcessing&&fallbackShader!=null)return
        w=width;h=height;dark=isDark;harmony=redHarmony;processing=isProcessing
        val c=if(processing) FooterIndicatorPolicy.processingTint(dark) else RubyVoicePalette.ink(dark,harmony)
        val core=if(processing) 0xff75c8d5.toInt() else 0xffb54a60.toInt()
        fallbackShader=RadialGradient(0f,0f,1f,intArrayOf(core,c, c and 0xffffff),
            floatArrayOf(0f,.32f,1f),Shader.TileMode.CLAMP)
        fallback.shader=fallbackShader
        apiShader=if(Build.VERSION.SDK_INT>=33) runCatching{Api33.create(width,height,context.resources.displayMetrics.density,harmony,processing)}.getOrNull() else null
        paint.shader=apiShader
        update(energy,phase,opacity)
    }
    fun update(level:Float,breath:Float,fade:Float) {
        energy=level.coerceIn(0f,1f);phase=breath;opacity=fade.coerceIn(0f,1f)
        val strength=opacity*(if(processing) .35f+.65f*energy else .17f+.83f*energy)*(if(dark) 1f else .72f)
        paint.alpha=(255*strength).roundToInt()
        fallback.alpha=(55*strength).roundToInt()
        val d=context.resources.displayMetrics.density
        matrix.setScale((16f+4f*energy)*d,(19f+4f*energy)*d)
        matrix.postTranslate(w/2f, h/2f - 4f*d)
        fallbackShader?.setLocalMatrix(matrix)
        if(Build.VERSION.SDK_INT>=33) apiShader?.let{Api33.update(it,energy,phase)}
    }
    fun draw(canvas:Canvas) {
        if(opacity<=0f||w<=0||h<=0)return
        if(canvas.isHardwareAccelerated&&apiShader!=null)canvas.drawRect(0f,0f,w.toFloat(),h.toFloat(),paint)
        else canvas.drawRect(0f,0f,w.toFloat(),h.toFloat(),fallback)
    }
    @android.annotation.TargetApi(33)
    private object Api33 {
        fun create(w:Int,h:Int,d:Float,harmony:Boolean,processing:Boolean):Shader = RuntimeShader("""
            uniform float2 center;
            uniform float density;
            uniform float harmony;
            uniform float processing;
            uniform float energy;
            uniform float phase;
            float capsule(float2 p,float2 a,float2 b,float r){
                float2 q=p-a;float2 v=b-a;
                return length(q-v*clamp(dot(q,v)/dot(v,v),0.0,1.0))-r;
            }
            half4 main(float2 xy) {
                float2 p=(xy-center)/density;
                float body=capsule(p,float2(0,-10),float2(0,1),4.6);
                float cradle=abs(length(float2(p.x,(p.y-1)*0.92))-8.2)-0.9;
                if(p.y<0.0)cradle=max(cradle,-p.y);
                float stem=capsule(p,float2(0,8),float2(0,13),1.0);
                float base=capsule(p,float2(-4,13),float2(4,13),0.9);
                float d=max(0.0,min(min(body,cradle),min(stem,base)));
                float halo=exp(-d*d/(20.0+30.0*energy));
                float wave=0.5+0.5*sin(atan(p.y,p.x)+phase*6.283);
                float3 ruby=mix(float3(0.30,0.035,0.13),float3(0.76,0.13,0.30),wave*0.5+0.5*energy);
                ruby=mix(ruby,float3(0.70,0.14,0.19),harmony*0.25);
                float core=exp(-d*d/5.0);
                float3 cyan=mix(float3(0.035,0.38,0.48),float3(0.15,0.71,0.79),wave);
                float3 rgb=mix(ruby,float3(0.79,0.25,0.35),core*0.55);
                rgb=mix(rgb,mix(cyan,float3(0.46,0.78,0.84),core*0.60),processing);
                float edge = 1.0 - smoothstep(18.0, 44.0, length(p));
                float a = (halo*(0.10+0.13*energy)+core*0.18) * edge;
                return half4(half3(rgb*a), half(a));
            }
        """.trimIndent()).apply {
            setFloatUniform("center", w/2f, h/2f - 4f*d)
            setFloatUniform("density",d)
            setFloatUniform("harmony",if(harmony)1f else 0f)
            setFloatUniform("processing",if(processing)1f else 0f)
        }
        fun update(shader:Shader,level:Float,phase:Float) {
            (shader as RuntimeShader).setFloatUniform("energy",level)
            shader.setFloatUniform("phase",phase)
        }
    }
}
