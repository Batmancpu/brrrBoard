// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.internal

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.os.Build
import android.view.View
import helium314.keyboard.keyboard.KeyboardTheme

/** Refracts a bounded GPU display list of keyboard-owned content at preview placement.
 * A preview outside the keyboard's rendered bounds keeps its ordinary glass material.
 * No host pixels, screenshots, persistent buffers or per-frame recording. */
class KeyPreviewLens(private val owner:View) {
    private val rim=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.STROKE }
    private val tint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val bounds=RectF()
    private val clip=Path()
    private var valid=false
    private var impl:Api33?=null
    fun prepare(source:View?,x:Int,y:Int,w:Int,h:Int,originX:Int,originY:Int) {
        clear()
        if(w<=0||h<=0)return
        val d=owner.resources.displayMetrics.density
        bounds.set(d*.45f,d*.45f,w-d*.45f,h-d*.45f)
        clip.reset();clip.addRoundRect(bounds,minOf(w,h)*.5f,minOf(w,h)*.5f,Path.Direction.CW)
        val dark=KeyboardTheme.isDarkThemeActive(owner.context)
        rim.strokeWidth=d*.85f;rim.color=if(dark)0x42ffffff else 0xa0ffffff.toInt()
        tint.color=if(dark)0x330c1018 else 0x42ffffff
        valid=true
        if(Build.VERSION.SDK_INT<33||source==null||!source.isHardwareAccelerated||w>256*d||h>256*d)return
        val dx=x-originX;val dy=y-originY
        if(dx>=source.width||dy>=source.height||dx+w<=0||dy+h<=0)return
        val next=impl?:Api33().also{impl=it}
        next.record(source,dx,dy,w,h,d)
    }
    fun draw(canvas:Canvas) {
        if(!valid)return
        if(Build.VERSION.SDK_INT>=33&&canvas.isHardwareAccelerated&&impl?.ready==true) {
            val saved=canvas.save();canvas.clipPath(clip)
            impl?.draw(canvas);canvas.drawRect(bounds,tint);canvas.restoreToCount(saved)
        }
        canvas.drawPath(clip,rim)
    }
    fun clear(){valid=false;if(Build.VERSION.SDK_INT>=33)impl?.clear()}
    @android.annotation.TargetApi(33)
    private class Api33 {
        private val node=RenderNode("brrBoard popup glass")
        var ready=false
            private set
        fun record(source:View,dx:Int,dy:Int,w:Int,h:Int,d:Float) {
            ready=false
            runCatching {
                node.setPosition(0,0,w,h)
                val shader=RuntimeShader("""
                    uniform shader scene;
                    uniform float2 size;
                    uniform float rim;
                    half4 main(float2 p){
                        float2 c=size*0.5;
                        float2 q=p-c;
                        float e=clamp(min(min(p.x,p.y),min(size.x-p.x,size.y-p.y))/rim,0.0,1.0);
                        float2 v=normalize(-q+float2(0.001));
                        float2 uv=c+q/1.055+v*(1.0-e)*(1.0-e)*rim*0.28;
                        return scene.eval(clamp(uv,float2(0.0),size-float2(1.0)));
                    }
                """.trimIndent()).apply {
                    setFloatUniform("size",w.toFloat(),h.toFloat());setFloatUniform("rim",d*8f)
                }
                node.setRenderEffect(RenderEffect.createRuntimeShaderEffect(shader,"scene"))
                val canvas=node.beginRecording(w,h)
                try { canvas.translate(-dx.toFloat(),-dy.toFloat());source.draw(canvas) }
                finally { node.endRecording() }
                ready=true
            }.onFailure{clear()}
        }
        fun draw(canvas:Canvas){if(ready)canvas.drawRenderNode(node)}
        fun clear(){ready=false;node.discardDisplayList()}
    }
}
