// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Color
import android.graphics.Paint
import androidx.core.graphics.ColorUtils
import kotlin.math.roundToInt
import android.graphics.drawable.Drawable

/**
 * Scales only the microphone glyph inside its unchanged 48dp touch target.
 * FooterMicUnderlightView uses the same pulse factor under the button.
 */
internal class FooterMicPulseDrawable(private val icon: Drawable) : Drawable() {
    private var intensity = 0f
    private var privacy = 0f
    private var glyphAlpha = 255
    private var glyphInk = Color.WHITE
    private val privacyPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun setPrivacyAccent(progress: Float) {
        val next=progress.coerceIn(0f,1f)
        if(next==privacy)return
        privacy=next
        invalidateSelf()
    }

    fun setPulse(phase: Float) {
        val next = phase.coerceIn(0f, 1f)
        if (intensity == next) return
        intensity = next
        invalidateSelf()
    }

    override fun draw(canvas: Canvas) {
        val checkpoint = canvas.save()
        val scale = FooterMicPulsePolicy.scale(intensity)
        canvas.scale(scale, scale, bounds.exactCenterX(), bounds.exactCenterY())
        icon.bounds = bounds
        icon.draw(canvas)
        if(privacy>.001f) {
            // Small inset accent on the actual capsule; no external badge or background.
            val accentSave=canvas.save()
            canvas.translate(bounds.left.toFloat(),bounds.top.toFloat())
            canvas.scale(bounds.width()/256f,bounds.height()/256f)
            val a=(glyphAlpha*privacy).roundToInt()
            val edge=if(ColorUtils.calculateLuminance(glyphInk)>.35) Color.BLACK else Color.WHITE
            privacyPaint.color=ColorUtils.setAlphaComponent(edge,a)
            canvas.drawRoundRect(103f,97f,153f,121f,12f,12f,privacyPaint)
            privacyPaint.color=ColorUtils.setAlphaComponent(FooterPrivacyPalette.DANGER_RED,a)
            canvas.drawRoundRect(108f,102f,148f,116f,7f,7f,privacyPaint)
            canvas.restoreToCount(accentSave)
        }
        canvas.restoreToCount(checkpoint)
    }

    override fun setAlpha(alpha: Int) {
        glyphAlpha=alpha.coerceIn(0,255)
        icon.alpha = glyphAlpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        icon.colorFilter = colorFilter
        invalidateSelf()
    }

    override fun setTintList(tint: ColorStateList?) {
        glyphInk=tint?.defaultColor ?: Color.WHITE
        icon.setTintList(tint)
        invalidateSelf()
    }

    override fun isStateful(): Boolean = icon.isStateful
    override fun onStateChange(state: IntArray): Boolean {
        val changed = icon.setState(state)
        if (changed) invalidateSelf()
        return changed
    }

    override fun getIntrinsicWidth(): Int = icon.intrinsicWidth
    override fun getIntrinsicHeight(): Int = icon.intrinsicHeight
    override fun getOpacity(): Int = icon.opacity
}

internal object FooterMicPulsePolicy {
    fun scale(phase: Float): Float = 1f + 0.085f * phase.coerceIn(0f, 1f)
}
