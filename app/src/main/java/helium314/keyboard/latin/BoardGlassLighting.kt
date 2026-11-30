// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import helium314.keyboard.keyboard.Key
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.keyboard.KeyboardView
import helium314.keyboard.keyboard.MainKeyboardView
import helium314.keyboard.keyboard.emoji.EmojiPalettesView
import helium314.keyboard.latin.utils.prefs
import java.util.IdentityHashMap
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToInt

data class GlassLightingOptions(val accent: Boolean = true, val intensity: Int = 45,
    val harmony: Boolean = false, val micBleed: Boolean = true) {
    fun persist(editor: android.content.SharedPreferences.Editor) = editor
        .putBoolean("pref_glass_accent_bleed", accent)
        .putInt("pref_glass_accent_intensity", intensity.coerceIn(0,100))
        .putBoolean("pref_glass_ruby_harmony", harmony)
        .putBoolean("pref_glass_mic_bleed", micBleed)
    companion object {
        @Volatile var preview: GlassLightingOptions? = null
        fun saved(context: Context): GlassLightingOptions = context.prefs().let {
            GlassLightingOptions(it.getBoolean("pref_glass_accent_bleed", true),
                it.getInt("pref_glass_accent_intensity", 45).coerceIn(0,100),
                it.getBoolean("pref_glass_ruby_harmony", false),
                it.getBoolean("pref_glass_mic_bleed", true))
        }
        fun current(context: Context) = preview ?: saved(context)
    }
}

/** Finite, elapsed-time press envelope. Native pointer state stays authoritative. */
class AccentPressEnvelope {
    var amount = 0f
        private set
    private var held = false
    private var last = 0L
    fun event(pressed: Boolean, now: Long, motion: Boolean) {
        advance(now)
        held = pressed
        if (!motion) amount = if (pressed) 1f else 0f
        else if (pressed) amount = maxOf(amount, .22f)
        last = now
    }
    fun advance(now: Long): Boolean {
        val target = if (held) 1f else 0f
        if (last == 0L) { last = now; return false }
        val dt = (now-last).coerceIn(0L,250L)
        last = now
        amount = target+(amount-target)*exp(-dt.toFloat()/if(held) 45f else 75f)
        if (kotlin.math.abs(target-amount)<.008f) amount=target
        return amount != target
    }
    fun clear() { amount=0f; held=false; last=0L }
}

/** Single frame-owned light pass. Geometry/shaders are prepared only on changes.
 * Never samples host pixels, never changes touch rectangles, never runs an idle animation. */
class BoardGlassLighting(private val host: RoundedKeyboardFrameView) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hostLocation = IntArray(2)
    private val childLocation = IntArray(2)
    private val rect = RectF()
    private val anchorRect = RectF()
    private val micRect = RectF()
    private val edges = IdentityHashMap<Key, Edge>()
    private data class Edge(val path: Path, val accent: Shader?, val voice: Shader?)
    private var active: KeyboardView? = null
    private var anchor: Key? = null
    private var accentColor = 0
    private var voiceColor = 0
    private var accentBed: Shader? = null
    private var voiceBed: Shader? = null
    private var dark = true
    private var options = GlassLightingOptions()
    private var voiceLevel = 0f
    private var voiceFadeStart=0L
    private var voiceFadeFrom=0f
    private var footer:BoardFooterView?=null
    private var utilityWeight=0f
    private val accentMatrix=android.graphics.Matrix()
    private val utilityRect=RectF()
    private var queued = false
    private var frameQueued = false
    private val envelope = AccentPressEnvelope()
    private val geometry = Runnable { queued=false; refresh() }
    private val frame = object : Runnable {
        override fun run() {
            frameQueued=false
            if (!host.isShown || !host.isAttachedToWindow || !KeyboardMotionSpec.motionFrameAllowed(host.context)) {
                envelope.clear(); voiceLevel=0f; voiceFadeStart=0L; redraw(); return
            }
            val now=SystemClock.uptimeMillis()
            val more=envelope.advance(now)
            if(voiceFadeStart!=0L) {
                val t=((now-voiceFadeStart)/190f).coerceIn(0f,1f)
                voiceLevel=voiceFadeFrom*(1f-t)*(1f-t)
                if(t>=1f)voiceFadeStart=0L
            }
            redraw()
            if (more || voiceFadeStart!=0L) scheduleFrame()
        }
    }
    private fun scheduleFrame() { if (!frameQueued) { frameQueued=true; host.postOnAnimation(frame) } }
    fun requestGeometry() { if(!queued) { queued=true; host.post(geometry) } }
    fun close() {
        host.removeCallbacks(geometry); host.removeCallbacks(frame); queued=false; frameQueued=false
        active?.setGlassLighting(null); active=null; anchor=null; edges.clear()
        accentBed=null; voiceBed=null; voiceLevel=0f; voiceFadeStart=0L; envelope.clear()
        footer?.setOpticalEmojiInk(0,0f); footer=null; utilityWeight=0f
    }
    private fun alpha(c: Int,a: Int) = (c and 0xffffff) or (a.coerceIn(0,255) shl 24)
    private fun radial(cx: Float,cy: Float,radius: Float,color: Int): Shader =
        RadialGradient(cx,cy,maxOf(1f,radius),intArrayOf(alpha(color,255),alpha(color,96),alpha(color,0)),
            floatArrayOf(0f,.52f,1f),Shader.TileMode.CLAMP)
    private fun distance(a: RectF,b: RectF): Float =
        hypot(maxOf(a.left-b.right,b.left-a.right,0f),maxOf(a.top-b.bottom,b.top-a.bottom,0f))
    private fun position(v: View, dst: RectF) {
        v.getLocationInWindow(childLocation)
        val x=(childLocation[0]-hostLocation[0]).toFloat()
        val y=(childLocation[1]-hostLocation[1]).toFloat()
        dst.set(x,y,x+v.width,y+v.height)
    }
    fun refresh() {
        if (!host.isAttachedToWindow) return
        val emoji=host.findViewById<EmojiPalettesView>(R.id.emoji_palettes_view)
        val primary=host.findViewById<MainKeyboardView>(R.id.keyboard_view)
        val next=if(emoji?.isShown==true) emoji.getGlassBottomRowKeyboard()?.takeIf{it.isShown}
            ?: primary?.takeIf{it.isShown} else primary?.takeIf{it.isShown}
        val newAnchor=next?.opticalAnchorKey
        if (next!==active || newAnchor!==anchor) envelope.clear()
        if(next!==active) active?.setGlassLighting(null)
        active=next; anchor=newAnchor; active?.setGlassLighting(this)
        options=GlassLightingOptions.current(host.context)
        dark=KeyboardTheme.isDarkThemeActive(host.context)
        accentColor=next?.opticalAccentColor ?: 0
        voiceColor=RubyVoicePalette.ink(dark,options.harmony,accentColor)
        footer=host.findViewById<BoardFooterView>(R.id.board_footer)
        utilityWeight=0f
        host.getLocationInWindow(hostLocation)
        edges.clear(); accentBed=null; voiceBed=null
        if(next==null) { redraw();return }
        next.getLocationInWindow(childLocation)
        val ox=(childLocation[0]-hostLocation[0]).toFloat()
        val oy=(childLocation[1]-hostLocation[1]).toFloat()
        val mic=host.findViewById<View>(R.id.board_footer_mic)
        if(mic?.isShown==true) {
            position(mic,micRect)
            if(options.micBleed) voiceBed=radial(micRect.centerX(),micRect.centerY(),micRect.width()*3.2f,voiceColor)
        } else { micRect.setEmpty(); voiceLevel=0f }
        if(newAnchor!=null && accentColor!=0 && options.accent) {
            next.getOpticalKeyBounds(newAnchor,anchorRect); anchorRect.offset(ox,oy)
            accentBed=radial(0f,0f,1f,accentColor)
            val utility=host.findViewById<View>(R.id.board_footer_globe)
            if(utility?.isShown==true) {
                position(utility,utilityRect)
                val reach=anchorRect.width()*1.3f
                if(reach>0f)utilityWeight=(1f-distance(utilityRect,anchorRect)/reach).coerceIn(0f,1f).let{it*it*it}
            }
        } else anchorRect.setEmpty()
        val dp=host.resources.displayMetrics.density
        val keys=next.keyboard?.sortedKeys ?: emptyList()
        for(key in keys) {
            if(key.isSpacer) continue
            next.getOpticalKeyBounds(key,rect)
            val global=RectF(rect);global.offset(ox,oy)
            val a=if(key!==newAnchor && !anchorRect.isEmpty) edgeShader(global,anchorRect,rect,accentColor,dp,1.3f) else null
            val m=if(!micRect.isEmpty && options.micBleed) edgeShader(global,micRect,rect,voiceColor,dp,2.2f) else null
            if(a==null && m==null) continue
            val local=RectF(rect)
            local.offset(-(key.drawX+next.paddingLeft).toFloat(),-(key.y+next.paddingTop).toFloat())
            val path=Path()
            val radius=minOf(local.width()/2,local.height()/2,dp*7f)
            path.addRoundRect(local,radius,radius,Path.Direction.CW)
            edges[key]=Edge(path,a,m)
        }
        redraw()
    }
    private fun edgeShader(global:RectF,source:RectF,local:RectF,color:Int,dp:Float,reachFactor:Float):Shader? {
        val reach=maxOf(source.width(),source.height())*reachFactor
        val d=distance(global,source)
        if(d>=reach || reach<=0f)return null
        val strength=(1f-d/reach).let{it*it*it}
        // Shader coordinates are key-local; actual nearest edge determines direction.
        val dx=source.centerX()-global.centerX()
        val dy=source.centerY()-global.centerY()
        val w=local.width();val h=local.height()
        val depth=dp*9f
        val x=if(dx>=0f)w else 0f
        val y=if(dy>=0f)h else 0f
        val horizontal=kotlin.math.abs(dx)/maxOf(1f,w)>kotlin.math.abs(dy)/maxOf(1f,h)
        val startX=if(horizontal)x else w/2
        val startY=if(horizontal)h/2 else y
        val endX=if(horizontal)x+(if(dx>=0f)-depth else depth) else startX
        val endY=if(horizontal)startY else y+(if(dy>=0f)-depth else depth)
        return LinearGradient(startX,startY,endX,endY,alpha(color,(255*strength).roundToInt()),alpha(color,0),Shader.TileMode.CLAMP)
    }
    fun pressed(view:KeyboardView,key:Key,down:Boolean) {
        if(view!==active || key!==anchor || accentBed==null)return
        envelope.event(down,SystemClock.uptimeMillis(),KeyboardMotionSpec.decorativeMotion(host.context))
        redraw()
        if(KeyboardMotionSpec.decorativeMotion(host.context))scheduleFrame()
    }
    fun voiceFrame(level:Float) {
        val n=level.coerceIn(0f,1f)
        if(n==0f && voiceLevel>0f && host.isShown && KeyboardMotionSpec.decorativeMotion(host.context)) {
            if(voiceFadeStart==0L){voiceFadeStart=SystemClock.uptimeMillis();voiceFadeFrom=voiceLevel;scheduleFrame()}
            return
        }
        voiceFadeStart=0L
        if(n==voiceLevel)return
        voiceLevel=n
        if(n>0f && voiceBed==null) requestGeometry()
        redraw()
    }
    private fun redraw(){
        accentBed?.let {
            val swell=1f+.10f*envelope.amount
            accentMatrix.setScale(anchorRect.width()*1.55f*swell,anchorRect.height()*1.55f*swell)
            accentMatrix.postTranslate(anchorRect.centerX(),anchorRect.centerY())
            it.setLocalMatrix(accentMatrix)
        }
        footer?.setOpticalEmojiInk(accentColor,utilityWeight*strength()*if(dark).10f else .055f)
        host.invalidate();active?.invalidateAllKeys()
    }
    private fun strength()=(options.intensity/100f*(.72f+.73f*envelope.amount)).coerceIn(0f,1f)
    private fun drawBedLight(canvas:Canvas,shader:Shader?,opacity:Float) {
        if(shader==null||opacity<=0f)return
        paint.shader=shader;paint.alpha=(255*opacity).roundToInt().coerceIn(0,255)
        canvas.drawRect(0f,0f,host.width.toFloat(),host.height.toFloat(),paint)
        paint.shader=null
    }
    fun drawBed(canvas:Canvas) {
        drawBedLight(canvas,accentBed,strength()*if(dark).18f else .10f)
        drawBedLight(canvas,voiceBed,voiceLevel*if(dark).20f else .11f)
    }
    fun drawKeyEdge(canvas:Canvas,key:Key) {
        val edge=edges[key]?:return
        val a=strength()*if(dark).18f else .095f
        val v=voiceLevel*if(dark).19f else .10f
        if(edge.accent!=null && a>0f){paint.shader=edge.accent;paint.alpha=(a*255).roundToInt();canvas.drawPath(edge.path,paint)}
        if(edge.voice!=null && v>0f){paint.shader=edge.voice;paint.alpha=(v*255).roundToInt();canvas.drawPath(edge.path,paint)}
        paint.shader=null
    }
}

object RubyVoicePalette {
    fun ink(dark:Boolean,harmony:Boolean=false,accent:Int=0):Int = if(dark) {
        if(harmony) { if(Color.red(accent)>Color.blue(accent)) 0xffff827d.toInt() else 0xffff597f.toInt() } else 0xffff6579.toInt()
    } else if(harmony) { if(Color.red(accent)>Color.blue(accent)) 0xffa82f42.toInt() else 0xffb22558.toInt() } else 0xffbd2449.toInt()
}
