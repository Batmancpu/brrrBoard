// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Matrix
import androidx.core.graphics.PathParser
import android.graphics.drawable.Drawable
import androidx.core.graphics.ColorUtils
import android.view.animation.LinearInterpolator
import kotlin.math.roundToInt

/** Filled Material smile with a continuous Phosphor sunglasses transformation. */
internal class FooterIncognitoEmojiDrawable(private val context: Context) : Drawable() {
    private val iconPx = (34f * context.resources.displayMetrics.density).roundToInt()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    // Original Material Symbols Rounded fill (Apache-2.0); normalize once.
    private fun materialPath(data: String): Path = requireNotNull(PathParser.createPathFromPathData(data)).apply {
        fillType=Path.FillType.EVEN_ODD
        transform(Matrix().apply { setScale(1f/40f,1f/40f); postTranslate(0f,24f) })
    }
    private val smile=materialPath("M480-260q53 0 100.5-23t76.5-67q11-17 3-33.5T634-400q-8 0-14.5 3.5T609-386q-23 31-57 48.5T480-320q-38 0-72-17.5T351-386q-5-7-11.5-10.5T325-400q-18 0-26 16t3 32q29 45 76.5 68.5T480-260Zm140-260q25 0 42.5-17.5T680-580q0-25-17.5-42.5T620-640q-25 0-42.5 17.5T560-580q0 25 17.5 42.5T620-520Zm-280 0q25 0 42.5-17.5T400-580q0-25-17.5-42.5T340-640q-25 0-42.5 17.5T280-580q0 25 17.5 42.5T340-520ZM480-80q-83 0-156-31.5T197-197q-54-54-85.5-127T80-480q0-83 31.5-156T197-763q54-54 127-85.5T480-880q83 0 156 31.5T763-763q54 54 85.5 127T880-480q0 83-31.5 156T763-197q-54 54-127 85.5T480-80Z")
    private val eyes=materialPath("M620-520q25 0 42.5-17.5T680-580q0-25-17.5-42.5T620-640q-25 0-42.5 17.5T560-580q0 25 17.5 42.5T620-520ZM340-520q25 0 42.5-17.5T400-580q0-25-17.5-42.5T340-640q-25 0-42.5 17.5T280-580q0 25 17.5 42.5T340-520Z")
    // Phosphor sunglasses fill (MIT), proportioned to the Material face's eyes.
    private val glasses=requireNotNull(PathParser.createPathFromPathData("M200,40a8,8,0,0,0,0,16,16,16,0,0,1,16,16v56H40V72A16,16,0,0,1,56,56a8,8,0,0,0,0-16A32,32,0,0,0,24,72v92a44,44,0,0,0,88,0V144h32v20a44,44,0,0,0,88,0V72A32,32,0,0,0,200,40ZM91.22,179.22a8,8,0,0,1-11.31,0L58.34,157.66a8,8,0,0,1,11.32-11.32l21.56,21.57A8,8,0,0,1,91.22,179.22Zm120,0a8,8,0,0,1-11.31,0l-21.57-21.56a8,8,0,0,1,11.32-11.32l21.56,21.57A8,8,0,0,1,211.22,179.22Z")).apply {
        fillType=Path.FillType.EVEN_ODD
        val sx=13.5f/208f
        val sy=6.2f/168f
        transform(Matrix().apply { setScale(sx,sy); postTranslate(12f-128f*sx,8.8f-124f*sy) })
    }
    private var themeInk = Color.WHITE
    private var alphaValue = 255
    private var suppliedFilter: ColorFilter? = null
    private var pose = FooterIncognitoMotion.Frame()
    private var wantedIncognito = false
    private var animator: ValueAnimator? = null
    private var frameListener: ((FooterIncognitoMotion.Frame) -> Unit)? = null
    private var denialFraction = 0f

    override fun getIntrinsicWidth(): Int = iconPx
    override fun getIntrinsicHeight(): Int = iconPx
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    fun setThemeInk(color: Int) {
        if (themeInk != color) { themeInk = color; invalidateSelf() }
    }

    /** The microphone accent is driven by this same frame and clock. */
    fun setFrameListener(listener: ((FooterIncognitoMotion.Frame) -> Unit)?) {
        frameListener = listener
        listener?.invoke(pose)
    }

    fun setDenialFraction(amount: Float) {
        denialFraction = amount.coerceIn(0f, 1f)
        invalidateSelf()
    }

    private fun publishPose() {
        frameListener?.invoke(pose)
        invalidateSelf()
    }

    fun setIncognito(enabled: Boolean, animated: Boolean) {
        if (enabled == wantedIncognito && animator?.isRunning == true && KeyboardMotionSpec.decorativeMotion(context)) return
        if (enabled == wantedIncognito && pose == FooterIncognitoMotion.settled(enabled)) return
        val from = pose
        val oldAnimator = animator
        animator = null
        oldAnimator?.cancel()
        wantedIncognito = enabled
        if (!animated || !KeyboardMotionSpec.decorativeMotion(context)) {
            pose = FooterIncognitoMotion.settled(enabled)
            publishPose()
            return
        }
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (enabled) FooterIncognitoMotion.ENTER_MS else FooterIncognitoMotion.EXIT_MS
            interpolator = LinearInterpolator()
            addUpdateListener {
                if (!KeyboardMotionSpec.decorativeMotion(context)) {
                    stopAnimation()
                    return@addUpdateListener
                }
                pose = FooterIncognitoMotion.at(from, enabled, it.animatedValue as Float)
                publishPose()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (animator === animation) {
                        animator = null
                        pose = FooterIncognitoMotion.settled(enabled)
                        publishPose()
                    }
                }
            })
        }
        animator?.start()
    }

    fun stopAnimation() {
        if (animator == null && pose == FooterIncognitoMotion.settled(wantedIncognito) &&
            denialFraction == 0f) return
        val oldAnimator = animator
        animator = null
        oldAnimator?.cancel()
        pose = FooterIncognitoMotion.settled(wantedIncognito)
        denialFraction = 0f
        publishPose()
    }

    override fun draw(canvas: Canvas) {
        if (bounds.isEmpty) return
        val saved = canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        canvas.scale(bounds.width() / 24f, bounds.height() / 24f)
        drawSmile(canvas, pose)
        canvas.restoreToCount(saved)
    }

    private fun drawSmile(canvas: Canvas, frame: FooterIncognitoMotion.Frame) {
        val tint = if (denialFraction > .01f) ColorUtils.blendARGB(
            themeInk, 0xFFFF7378.toInt(), .25f * denialFraction
        ) else themeInk
        fill.style = Paint.Style.FILL
        fill.color = ColorUtils.setAlphaComponent(tint, alphaValue)
        fill.colorFilter = suppliedFilter
        canvas.drawPath(smile, fill)
        val progress=frame.shield.coerceIn(0f,1f)
        if(progress>.001f) {
            // Close the original eye cutouts while the sunglasses resolve into place.
            fill.color=ColorUtils.setAlphaComponent(tint,(alphaValue*progress).roundToInt())
            canvas.drawPath(eyes,fill)
            fill.colorFilter=null
            val accent=if(ColorUtils.calculateContrast(FooterPrivacyPalette.DANGER_RED,tint or 0xff000000.toInt())>=3.0)
                FooterPrivacyPalette.DANGER_RED
                else if(ColorUtils.calculateLuminance(tint)>.18) 0xFFB00029.toInt() else 0xFFFF788D.toInt()
            fill.color=ColorUtils.setAlphaComponent(accent,(alphaValue*progress).roundToInt())
            canvas.drawPath(glasses,fill)
        }
        if (frame.glow > .001f) {
            fill.colorFilter = null
            fill.style = Paint.Style.STROKE
            fill.strokeWidth = .75f
            fill.color = ColorUtils.setAlphaComponent(FooterPrivacyPalette.HIGHLIGHT,
                (70f * frame.glow * alphaValue / 255f).roundToInt())
            canvas.drawCircle(12f, 12f, 10.1f, fill)
        }
    }

    override fun setAlpha(alpha: Int) {
        alphaValue = alpha.coerceIn(0, 255)
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        suppliedFilter = colorFilter
        invalidateSelf()
    }
}
