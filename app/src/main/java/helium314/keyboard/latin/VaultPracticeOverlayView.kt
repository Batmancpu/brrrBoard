// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

/**
 * Transient overlay attached inside InputView only while VaultPracticeSession is active.
 * Renders the "Start here" footer guide and live stroke trail over the real keyboard.
 * Never visible or active during normal WhatsApp use.
 */
class VaultPracticeOverlayView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val footerRect = RectF()
    private val trail = Path()
    private var tracking = false
    private var hasFooterBounds = false
    private val footerLoc = IntArray(2)
    private val selfLoc = IntArray(2)

    private val accentColor = 0xff007aff.toInt()
    private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.75f * density
        color = accentColor
    }
    private val guideFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 11f * density
        color = accentColor
        isFakeBoldText = true
    }
    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 4.5f * density
        color = (accentColor and 0x00ffffff) or 0xCC000000.toInt()
    }

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun updateFooterBounds(footer: View?) {
        if (footer == null || !footer.isShown || footer.width <= 0 || footer.height <= 0 || !isShown) {
            hasFooterBounds = false
            invalidate()
            return
        }
        footer.getLocationOnScreen(footerLoc)
        getLocationOnScreen(selfLoc)
        val centerWidth = VaultStrokeCapture.safeCenterWidth(footer.width, density).toFloat()
        val leftOffset = (footer.width - centerWidth) / 2f
        val x = (footerLoc[0] - selfLoc[0]) + leftOffset
        val y = (footerLoc[1] - selfLoc[1]).toFloat()
        val pad = 2f * density
        footerRect.set(x, y + pad, x + centerWidth, y + footer.height - pad)
        hasFooterBounds = centerWidth > 0f && footer.height > 0
        invalidate()
    }

    fun onPracticeTouch(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                tracking = true
                trail.reset()
                trail.moveTo(event.x, event.y)
            }
            MotionEvent.ACTION_MOVE -> if (tracking && event.pointerCount == 1) {
                for (i in 0 until event.historySize) {
                    trail.lineTo(event.getHistoricalX(0, i), event.getHistoricalY(0, i))
                }
                trail.lineTo(event.x, event.y)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                tracking = false
                trail.reset()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                tracking = false
                trail.reset()
            }
        }
        invalidate()
    }

    fun clearTrail() {
        tracking = false
        trail.reset()
        invalidate()
    }

    override fun onDetachedFromWindow() {
        tracking = false
        trail.reset()
        hasFooterBounds = false
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        if (!VaultPracticeSession.isActive()) return
        if (hasFooterBounds) {
            val radius = 10f * density
            guideFillPaint.color = (accentColor and 0x00ffffff) or if (tracking) 0x3A000000 else 0x1A000000
            canvas.drawRoundRect(footerRect, radius, radius, guideFillPaint)
            canvas.drawRoundRect(footerRect, radius, radius, guidePaint)
            val label = if (tracking) "Keep drawing…" else "Start here"
            val cy = footerRect.centerY() - (labelPaint.ascent() + labelPaint.descent()) / 2f
            canvas.drawText(label, footerRect.centerX(), cy, labelPaint)
        }
        if (tracking && !trail.isEmpty) {
            canvas.drawPath(trail, trailPaint)
        }
    }
}
