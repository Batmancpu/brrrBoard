// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable

/** One SRC_OVER tint on the already-composited IME surface. The frame owns
 * its existing top-corner clip; this drawable does not own a blur or a window. */
internal class OpticalScrimDrawable(
    val tint: Int, val dark: Boolean, val density: Float, val options: OpticalGlassOptions
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val offsets = OpticalGlassPolicy.offsetsDp(options.depthDp)
    private val alphas = OpticalGlassPolicy.alphas(Color.alpha(tint), dark, options.intensity)
    val topEdgeAlpha: Int get() = alphas.first()
    val keyBedAlpha: Int get() = alphas.last()
    private val colors = IntArray(alphas.size) { (tint and 0x00ffffff) or (alphas[it] shl 24) }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        if (bounds.isEmpty) {
            paint.shader = null
            return
        }
        // Clamp to the configured bed immediately after the selected depth.
        paint.shader = LinearGradient(0f, bounds.top.toFloat(), 0f,
            bounds.top + options.depthDp * density, colors,
            FloatArray(offsets.size) { offsets[it] / options.depthDp }, Shader.TileMode.CLAMP)
    }

    override fun draw(canvas: Canvas) {
        if (!bounds.isEmpty) canvas.drawRect(bounds, paint)
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha; invalidateSelf() }
    override fun getAlpha(): Int = paint.alpha
    override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter; invalidateSelf() }
    @Suppress("DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    fun describeStops(): String = offsets.indices.joinToString("; ") { i ->
        "${offsets[i]}dp=0x${colors[i].toUInt().toString(16).padStart(8, '0')} (${alphas[i] * 100 / 255}%)"
    }
}
