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
import helium314.keyboard.keyboard.clipboard.ClipboardHistoryView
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
    private val globalRect = RectF()
    private val localRect = RectF()
    private var geometryStamp: GeometryStamp? = null
    private var shaderConfig: LightingShaderConfig? = null
    private var matrixAmount = Float.NaN
    private var accentStrength = 0f

    // Only the current scene is retained. Compare actual optical bounds as well
    // as key identity: a mutable grid can move existing Key instances.
    private class GeometryStamp(
        val view: KeyboardView, val anchor: Key?, val keyboard: Any?,
        val width: Int, val height: Int, val ox: Float, val oy: Float, val density: Float,
        val anchorBounds: RectF, val micBounds: RectF, val utilityBounds: RectF,
        val micVisible: Boolean, val utilityVisible: Boolean,
        val keys: List<Key>, val bounds: FloatArray
    ) {
        fun matchesKeys(next: KeyboardView, current: List<Key>, scratch: RectF): Boolean {
            if (keys.size != current.size) return false
            for (i in current.indices) {
                val key = current[i]
                if (keys[i] !== key) return false
                next.getOpticalKeyBounds(key, scratch)
                val j = i * 6
                if (bounds[j] != scratch.left || bounds[j+1] != scratch.top ||
                    bounds[j+2] != scratch.right || bounds[j+3] != scratch.bottom ||
                    bounds[j+4] != (key.drawX + next.paddingLeft).toFloat() ||
                    bounds[j+5] != (key.y + next.paddingTop).toFloat()) return false
            }
            return true
        }
    }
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
    private var voiceProcessing=false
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
            if (!visible()) {
                envelope.clear(); voiceLevel=0f; return
            }
            if (!KeyboardMotionSpec.motionFrameAllowed(host.context)) {
                envelope.clear(); redraw(); return
            }
            val now=SystemClock.uptimeMillis()
            val more=envelope.advance(now)
            redraw()
            if (more) scheduleFrame()
        }
    }
    private fun visible() = host.isAttachedToWindow && host.isShown && host.windowVisibility == View.VISIBLE
    private fun scheduleFrame() { if (!frameQueued && visible()) { frameQueued=true; host.postOnAnimation(frame) } }
    fun requestGeometry() { if(!queued && visible()) { queued=true; host.post(geometry) } }
    fun close() {
        host.removeCallbacks(geometry); host.removeCallbacks(frame); queued=false; frameQueued=false
        active?.setGlassLighting(null); active=null; anchor=null; edges.clear()
        accentBed=null; voiceBed=null; voiceLevel=0f; voiceProcessing=false; envelope.clear()
        geometryStamp=null; shaderConfig=null; matrixAmount=Float.NaN; accentStrength=0f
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
    fun refresh() = refreshInternal(false)

    private fun refreshInternal(forceRedraw: Boolean) {
        if (!visible()) return
        val emoji=host.findViewById<EmojiPalettesView>(R.id.emoji_palettes_view)
        val primary=host.findViewById<MainKeyboardView>(R.id.keyboard_view)
        val clipboard=host.findViewById<ClipboardHistoryView>(R.id.clipboard_history_view)
        fun visibleSurface(view: MainKeyboardView?) = view?.takeIf { it.isAttachedToWindow &&
            it.isShown && it.windowVisibility == View.VISIBLE && it.keyboard != null }
        val next=when {
            clipboard?.isShown == true -> visibleSurface(clipboard.glassKeyboardSurface())
            emoji?.isShown == true -> visibleSurface(emoji.getGlassBottomRowKeyboard())
                ?: visibleSurface(primary)
            else -> visibleSurface(primary)
        }
        val newAnchor=next?.opticalAnchorKey
        val oldDark=dark
        val oldIntensity=options.intensity
        val oldAmount=envelope.amount
        val oldVoiceLevel=voiceLevel
        val ownerChanged=next!==active
        if (ownerChanged || newAnchor!==anchor) envelope.clear()
        if(ownerChanged) {
            active?.setGlassLighting(null)
            active?.invalidateAllKeys()
        }
        active=next; anchor=newAnchor; active?.setGlassLighting(this)
        options=GlassLightingOptions.current(host.context)
        dark=KeyboardTheme.isDarkThemeActive(host.context)
        accentColor=next?.opticalAccentColor ?: 0
        voiceColor=if(voiceProcessing) FooterIndicatorPolicy.processingTint(dark)
            else RubyVoicePalette.ink(dark,options.harmony,accentColor)
        footer=host.findViewById<BoardFooterView>(R.id.board_footer)
        if(next==null) {
            val hadGeometry=geometryStamp!=null
            geometryStamp=null; shaderConfig=null; edges.clear()
            accentBed=null; voiceBed=null; matrixAmount=Float.NaN; utilityWeight=0f
            redraw(forceRedraw || hadGeometry || ownerChanged)
            return
        }
        host.getLocationInWindow(hostLocation)
        next.getLocationInWindow(childLocation)
        val ox=(childLocation[0]-hostLocation[0]).toFloat()
        val oy=(childLocation[1]-hostLocation[1]).toFloat()
        val mic=host.findViewById<View>(R.id.board_footer_mic)
        val micVisible=mic?.isShown==true
        if(micVisible && mic!=null) position(mic,micRect)
        else { micRect.setEmpty(); voiceLevel=0f }
        if(newAnchor!=null) {
            next.getOpticalKeyBounds(newAnchor,anchorRect); anchorRect.offset(ox,oy)
        } else anchorRect.setEmpty()
        val utility=host.findViewById<View>(R.id.board_footer_globe)
        val utilityVisible=utility?.isShown==true
        if(utilityVisible && utility!=null) position(utility,utilityRect) else utilityRect.setEmpty()
        val dp=host.resources.displayMetrics.density
        val keyboard=next.keyboard
        val keys=keyboard?.sortedKeys ?: emptyList()
        val previous=geometryStamp
        val changed=previous==null || previous.view!==next || previous.keyboard!==keyboard ||
            previous.anchor!==newAnchor || previous.width!=host.width || previous.height!=host.height ||
            previous.ox!=ox || previous.oy!=oy || previous.density!=dp ||
            previous.anchorBounds!=anchorRect || previous.micBounds!=micRect ||
            previous.utilityBounds!=utilityRect || previous.micVisible!=micVisible ||
            previous.utilityVisible!=utilityVisible || !previous.matchesKeys(next,keys,rect)
        val config=LightingShaderConfig(newAnchor!=null && accentColor!=0 && options.accent,
            accentColor, micVisible && options.micBleed, voiceColor)
        val rebuild=LightingReusePolicy.rebuild(shaderConfig,config,changed)
        shaderConfig=config
        if(changed) {
            val bounds=FloatArray(keys.size*6)
            for(i in keys.indices) {
                val key=keys[i]
                next.getOpticalKeyBounds(key,rect)
                val j=i*6
                bounds[j]=rect.left; bounds[j+1]=rect.top; bounds[j+2]=rect.right; bounds[j+3]=rect.bottom
                bounds[j+4]=(key.drawX+next.paddingLeft).toFloat()
                bounds[j+5]=(key.y+next.paddingTop).toFloat()
            }
            geometryStamp=GeometryStamp(next,newAnchor,keyboard,host.width,host.height,ox,oy,dp,
                RectF(anchorRect),RectF(micRect),RectF(utilityRect),micVisible,utilityVisible,keys.toList(),bounds)
            edges.clear()
        }
        if(rebuild.accent) {
            accentBed=if(config.accentEnabled) radial(0f,0f,1f,accentColor) else null
            matrixAmount=Float.NaN
            utilityWeight=0f
            if(config.accentEnabled && utilityVisible) {
                val reach=anchorRect.width()*1.3f
                if(reach>0f)utilityWeight=(1f-distance(utilityRect,anchorRect)/reach).coerceIn(0f,1f).let{it*it*it}
            }
        }
        if(rebuild.voice) voiceBed=if(config.voiceEnabled)
            radial(micRect.centerX(),micRect.centerY(),micRect.width()*3.2f,voiceColor) else null
        if(rebuild.accent || rebuild.voice) for(key in keys) {
            if(key.isSpacer) continue
            next.getOpticalKeyBounds(key,rect)
            globalRect.set(rect);globalRect.offset(ox,oy)
            val existing=edges[key]
            val a=if(rebuild.accent) {
                if(config.accentEnabled && key!==newAnchor && !anchorRect.isEmpty)
                    edgeShader(globalRect,anchorRect,rect,accentColor,dp,1.3f) else null
            } else existing?.accent
            val m=if(rebuild.voice) {
                if(config.voiceEnabled && !micRect.isEmpty)
                    edgeShader(globalRect,micRect,rect,voiceColor,dp,2.2f) else null
            } else existing?.voice
            if(a==null && m==null) { edges.remove(key); continue }
            val path=existing?.path ?: Path().apply {
                localRect.set(rect)
                localRect.offset(-(key.drawX+next.paddingLeft).toFloat(),-(key.y+next.paddingTop).toFloat())
                val radius=minOf(localRect.width()/2,localRect.height()/2,dp*7f)
                addRoundRect(localRect,radius,radius,Path.Direction.CW)
            }
            edges[key]=Edge(path,a,m)
        }
        redraw(forceRedraw || rebuild.accent || rebuild.voice || oldDark!=dark || oldIntensity!=options.intensity ||
            oldAmount!=envelope.amount || oldVoiceLevel!=voiceLevel)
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
        if(!visible() || view!==active || key!==anchor || accentBed==null)return
        val motion=KeyboardMotionSpec.decorativeMotion(host.context)
        envelope.event(down,SystemClock.uptimeMillis(),motion)
        redraw()
        if(motion)scheduleFrame()
    }
    /** Rebuild the existing lighting geometry only when the live voice color changes. */
    fun voiceFrame(level:Float, processing:Boolean=false) {
        if(!visible()) return
        val n=level.coerceIn(0f,1f)
        val phaseChanged=n>0f && voiceProcessing!=processing
        if(phaseChanged) voiceProcessing=processing
        if(n==voiceLevel && !phaseChanged)return
        voiceLevel=n
        if(phaseChanged) refreshInternal(true)
        else {
            if(n>0f && voiceBed==null && options.micBleed) requestGeometry()
            redraw()
        }
    }
    private fun redraw(invalidate:Boolean=true){
        accentStrength=(options.intensity/100f*(.72f+.73f*envelope.amount)).coerceIn(0f,1f)
        accentBed?.let {
            if(matrixAmount!=envelope.amount) {
                val swell=1f+.10f*envelope.amount
                accentMatrix.setScale(anchorRect.width()*1.55f*swell,anchorRect.height()*1.55f*swell)
                accentMatrix.postTranslate(anchorRect.centerX(),anchorRect.centerY())
                it.setLocalMatrix(accentMatrix)
                matrixAmount=envelope.amount
            }
        }
        footer?.setOpticalEmojiInk(accentColor,utilityWeight*accentStrength*if(dark).10f else .055f)
        if(invalidate) { host.invalidate();active?.invalidateAllKeys() }
    }
    private fun drawBedLight(canvas:Canvas,shader:Shader?,opacity:Float) {
        if(shader==null||opacity<=0f)return
        paint.shader=shader;paint.alpha=(255*opacity).roundToInt().coerceIn(0,255)
        canvas.drawRect(0f,0f,host.width.toFloat(),host.height.toFloat(),paint)
        paint.shader=null
    }
    fun drawBed(canvas:Canvas) {
        drawBedLight(canvas,accentBed,accentStrength*if(dark).18f else .10f)
        drawBedLight(canvas,voiceBed,voiceLevel*if(dark).20f else .11f)
    }
    fun drawKeyEdge(canvas:Canvas,key:Key) {
        val edge=edges[key]?:return
        val a=accentStrength*if(dark).18f else .095f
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
