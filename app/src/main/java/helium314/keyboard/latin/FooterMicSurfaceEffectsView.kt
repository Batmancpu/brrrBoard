// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.core.graphics.PathParser
import android.util.AttributeSet
import android.view.View
import androidx.core.graphics.ColorUtils
import kotlin.math.roundToInt

/** The original Phosphor fill path, shared by the microphone vector and discard morph. */
internal object FooterMicSilhouette {
    // Phosphor Icons (MIT); pinned SVG and license in docs/licenses/footer-icons/.
    private val path = requireNotNull(PathParser.createPathFromPathData("M80,128V64a48,48,0,0,1,96,0v64a48,48,0,0,1-96,0Zm128,0a8,8,0,0,0-16,0,64,64,0,0,1-128,0,8,8,0,0,0-16,0,80.11,80.11,0,0,0,72,79.6V240a8,8,0,0,0,16,0V207.6A80.11,80.11,0,0,0,208,128Z"))

    fun draw(canvas: Canvas, cx: Float, cy: Float, pixelSize: Float,
        paint: Paint, alpha: Int, scale: Float = 1f) {
        val saved = canvas.save()
        val s = pixelSize / 256f * scale
        canvas.translate(cx - 128f * s, cy - 128f * s)
        canvas.scale(s, s)
        paint.alpha = alpha.coerceIn(0, 255)
        paint.style = Paint.Style.FILL
        canvas.drawPath(path, paint)
        canvas.restoreToCount(saved)
    }
}

/** Cached local voice aura; no idle fade or background work after a terminal event. */
class FooterMicUnderlightView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : View(context, attrs) {
    enum class Phase { IDLE, RECORDING, PROCESSING }

    private var phase = Phase.IDLE
    private var dark = false
    private var intensity = 0f
    private val rubyAura = RubyMicAura(context)
    private var visibleStrength = 0f
    private var renderedHarmony=false

    fun setPhase(next: Phase, isDark: Boolean): Boolean {
        val harmony=GlassLightingOptions.current(context).harmony
        if (phase == next && dark == isDark && renderedHarmony==harmony) return false
        renderedHarmony=harmony
        phase = next
        dark = isDark
        if(next==Phase.IDLE) intensity=0f
        visibleStrength=if(next!=Phase.IDLE && isShown)1f else 0f
        if(next!=Phase.IDLE)
            rubyAura.configure(width,height,dark,renderedHarmony,next==Phase.PROCESSING)
        rubyAura.update(intensity,0f,visibleStrength)
        invalidate()
        return true
    }

    fun setPulse(level: Float) {
        val bounded = if(phase==Phase.IDLE)0f else level.coerceIn(0f, 1f)
        if (intensity == bounded) return
        intensity = bounded
        rubyAura.update(intensity, (android.os.SystemClock.uptimeMillis()%4200L)/4200f, visibleStrength)
        postInvalidateOnAnimation()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if(phase!=Phase.IDLE)
            rubyAura.configure(w,h,dark,GlassLightingOptions.current(context).harmony,phase==Phase.PROCESSING)
        rubyAura.update(intensity,0f,visibleStrength)
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        visibleStrength=if(isVisible && phase!=Phase.IDLE)1f else 0f
        rubyAura.update(intensity,0f,visibleStrength)
        invalidate()
    }

    override fun onDetachedFromWindow() {
        phase=Phase.IDLE
        visibleStrength=0f
        intensity=0f
        rubyAura.update(0f,0f,0f)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width > 0 && height > 0) rubyAura.draw(canvas)
    }
}

/** One continuous 520 ms cancel morph: bin drops, lid opens, red mic enters, white mic emerges. */
class FooterMicDiscardMorphView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : View(context, attrs) {
    private val density = resources.displayMetrics.density
    private val binPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        strokeWidth = 1.8f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val micPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var progress = 0f
    private var idleTint = Color.WHITE
    private var startingMicTint = 0xFFAC1537.toInt()
    private fun resolvedDiscardInk(): Int {
        val dark = helium314.keyboard.keyboard.KeyboardTheme.isDarkThemeActive(context)
        return if (dark) Color.WHITE else if (ColorUtils.calculateLuminance(idleTint) > 0.65) 0xFF1C1C1E.toInt() else idleTint
    }

    fun setIdleTint(color: Int) { idleTint = color }
    fun setStartingMicTint(color: Int) { startingMicTint = color }

    fun setProgress(value: Float) {
        progress = value.coerceIn(0f, 1f)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val p = progress
        val micX = width - 24f * density
        val micY = height - 48f * density + 19f * density
        val binX = micX - 23f * density + 23f * density * FooterMicMorphPolicy.returnFraction(p)
        val binY = micY - 4f * density - 45f * density * (1f - FooterMicMorphPolicy.dropFraction(p))
        val binOpacity = (255f * FooterMicMorphPolicy.binAlpha(p)).roundToInt()
        val redOpacity = (255f * FooterMicMorphPolicy.redMicAlpha(p)).roundToInt()
        val whiteOpacity = (255f * FooterMicMorphPolicy.whiteMicAlpha(p)).roundToInt()
        val discardInk = resolvedDiscardInk()

        if (redOpacity > 0) {
            val into = FooterMicMorphPolicy.swallowFraction(p)
            micPaint.color = startingMicTint
            FooterMicSilhouette.draw(canvas,
                micX - 23f * density * into,
                micY + 8f * density * into,
                31f * density, micPaint, redOpacity, 1f - .77f * into)
        }
        if (binOpacity > 0) drawBin(canvas, binX, binY, binOpacity, discardInk,
            FooterMicMorphPolicy.lidOpenFraction(p))
        if (whiteOpacity > 0) {
            micPaint.color = ColorUtils.blendARGB(discardInk, idleTint,
                FooterMicMorphPolicy.idleRevealFraction(p))
            FooterMicSilhouette.draw(canvas, micX, micY, 31f * density,
                micPaint,
                (whiteOpacity * (1f - FooterMicMorphPolicy.idleRevealFraction(p))).roundToInt(),
                .8f + .2f * FooterMicMorphPolicy.returnFraction(p))
        }
    }

    private fun drawBin(canvas: Canvas, x: Float, y: Float, opacity: Int, ink: Int, lidOpen: Float) {
        binPaint.color = ink
        binPaint.alpha = opacity
        binPaint.style = Paint.Style.STROKE
        val d = density
        canvas.drawRoundRect(x - 7f*d, y - 3f*d, x + 7f*d, y + 13f*d, 2f*d, 2f*d, binPaint)
        canvas.drawLine(x - 2f*d, y + 1f*d, x - 2f*d, y + 9f*d, binPaint)
        canvas.drawLine(x + 2f*d, y + 1f*d, x + 2f*d, y + 9f*d, binPaint)
        val saved = canvas.save()
        canvas.rotate(-63f * lidOpen, x - 8f*d, y - 5f*d)
        canvas.drawLine(x - 10f*d, y - 5f*d, x + 10f*d, y - 5f*d, binPaint)
        canvas.drawLine(x - 3f*d, y - 8f*d, x + 3f*d, y - 8f*d, binPaint)
        canvas.restoreToCount(saved)
    }
}
