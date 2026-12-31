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
import helium314.keyboard.keyboard.KeyboardTheme
import kotlin.math.roundToInt

/** Reference-inspired filled smile with a continuous Phosphor sunglasses transformation. */
internal class FooterIncognitoEmojiDrawable(private val context: Context) : Drawable() {
    private val iconPx = (34f * context.resources.displayMetrics.density).roundToInt()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    // Original approved reference-inspired geometry, identical to ic_board_emoji.
    private fun referencePath(data: String): Path = requireNotNull(PathParser.createPathFromPathData(data)).apply {
        fillType = Path.FillType.EVEN_ODD
    }
    private val smile = referencePath("M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20Z M8.7 8.4a1.25 1.25 0 1 0 0 2.5 1.25 1.25 0 0 0 0-2.5Z M15.3 8.4a1.25 1.25 0 1 0 0 2.5 1.25 1.25 0 0 0 0-2.5Z M5.4 12.5Q12 15 18.6 12.5 17.4 19 12 19 6.6 19 5.4 12.5Z M6.8 13.9Q12 15.7 17.2 13.9L16.5 15.1Q12 16.6 7.5 15.1Z")
    private val eyes = referencePath("M8.7 8.4a1.25 1.25 0 1 0 0 2.5 1.25 1.25 0 0 0 0-2.5Z M15.3 8.4a1.25 1.25 0 1 0 0 2.5 1.25 1.25 0 0 0 0-2.5Z")
    // Owner screenshot: outlined face and grin with the lower half filled dark.
    private val lightSmileRing = requireNotNull(PathParser.createPathFromPathData(
        "M12 2.8a9.2 9.2 0 1 0 0 18.4 9.2 9.2 0 0 0 0-18.4Z"
    ))
    private val lightSmileMouthFill = referencePath(
        "M6.95 15.25 C8.55 16.05 10.25 16.45 12 16.45 C13.75 16.45 15.45 16.05 17.05 15.25 C16.35 17.1 14.45 17.75 12 17.75 C9.55 17.75 7.65 17.1 6.95 15.25 Z"
    )
    private val lightSmileMouthOutline = requireNotNull(PathParser.createPathFromPathData(
        "M6.05 12.65 H17.95 C17.7 16.05 15.2 18.2 12 18.2 C8.8 18.2 6.3 16.05 6.05 12.65 Z"
    ))
    private val lightSmileEyes = referencePath(
        "M8.7 8.1a1.15 1.15 0 1 0 0 2.3 1.15 1.15 0 0 0 0-2.3Z M15.3 8.1a1.15 1.15 0 1 0 0 2.3 1.15 1.15 0 0 0 0-2.3Z"
    )
    // Phosphor sunglasses fill (MIT), proportioned to the reference face's eyes.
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
        val isLightMode = !KeyboardTheme.isDarkThemeActive(context)
        fill.colorFilter = suppliedFilter
        fill.color = ColorUtils.setAlphaComponent(tint, alphaValue)
        if (isLightMode) {
            // Exact screenshot treatment: outline ring, dot eyes, open grin and filled lower half.
            fill.style = Paint.Style.FILL
            canvas.drawPath(lightSmileMouthFill, fill)
            fill.style = Paint.Style.STROKE
            fill.strokeWidth = 1.55f
            fill.strokeCap = Paint.Cap.ROUND
            fill.strokeJoin = Paint.Join.ROUND
            canvas.drawPath(lightSmileRing, fill)
            fill.strokeWidth = 1.45f
            canvas.drawPath(lightSmileMouthOutline, fill)
            fill.style = Paint.Style.FILL
            canvas.drawPath(lightSmileEyes, fill)
        } else {
            // Dark mode: unchanged original filled smiley face.
            fill.style = Paint.Style.FILL
            canvas.drawPath(smile, fill)
        }
        val progress = frame.shield.coerceIn(0f, 1f)
        if (progress > .001f) {
            if (!isLightMode) {
                // Close the original eye cutouts while the sunglasses resolve into place.
                fill.style = Paint.Style.FILL
                fill.color = ColorUtils.setAlphaComponent(tint, (alphaValue * progress).roundToInt())
                canvas.drawPath(eyes, fill)
            }
            fill.style = Paint.Style.FILL
            fill.colorFilter = null
            val accent = if (ColorUtils.calculateContrast(FooterPrivacyPalette.DANGER_RED, tint or 0xff000000.toInt()) >= 3.0)
                FooterPrivacyPalette.DANGER_RED
            else if (ColorUtils.calculateLuminance(tint) > .18) 0xFFB00029.toInt() else 0xFFFF788D.toInt()
            fill.color = ColorUtils.setAlphaComponent(accent, (alphaValue * progress).roundToInt())
            canvas.drawPath(glasses, fill)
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
