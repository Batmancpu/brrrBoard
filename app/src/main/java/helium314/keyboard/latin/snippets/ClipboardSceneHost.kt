// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.snippets

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.Paint
import android.graphics.LinearGradient
import android.graphics.Shader
import android.view.MotionEvent
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.os.Build
import android.provider.Settings

/** One window-local scene, clipping a stable layout rather than relaying out on each frame.
 *  Container-transform reference: material-components-android Motion.md.
 *  Spring-like settling reference: styropyr0/Prismal; bounded monotonic geometry.
 */
internal class ClipboardSceneHost(context: Context) : FrameLayout(context) {
    private val mask = Path()
    // The parent clips its sharp source against exactly this same path.
    val occlusionPath: Path get() = mask
    var fullWorkspace = false
    private var anchorReferenceHeight = 0
    fun interactionReady() = active && progress >= .999f
    private val rect = RectF()
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.STROKE }
    private var darkRim = true
    fun setRim(dark: Boolean) { darkRim=dark; updateRim(); invalidate() }
    private fun updateRim() {
        rimPaint.strokeWidth = resources.displayMetrics.density
        if(width>0 && height>0) rimPaint.shader = LinearGradient(0f,0f,width.toFloat(),height.toFloat(),
            if(darkRim) intArrayOf(0xB5FFFFFF.toInt(),0x30D3DFFF,0x85B6CDFF.toInt())
            else intArrayOf(0xC0FFFFFF.toInt(),0x35768BAE,0x809AAED0.toInt()),
            floatArrayOf(0f,.55f,1f),Shader.TileMode.CLAMP)
    }
    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int) {
        super.onSizeChanged(w,h,oldw,oldh); updateRim(); updateMask(); (parent as? View)?.invalidate()
    }
    private var anchorBounds: RectF? = null
    private var progress = 1f
    private var animator: ValueAnimator? = null
    private var page: View? = null
    private val density = resources.displayMetrics.density
    private var active = true
    init { isClickable = true; isFocusable = false; setWillNotDraw(false) }

    fun openFrom(anchor: View?, parent: ViewGroup) {
        if (anchor == null || !anchor.isAttachedToWindow || anchor.width == 0 ||
            parent.width == 0 || parent.height == 0 || !motionEnabled()) return
        val p = IntArray(2); val a = IntArray(2)
        parent.getLocationInWindow(p); anchor.getLocationInWindow(a)
        val bounds = RectF((a[0]-p[0]).toFloat(),(a[1]-p[1]).toFloat(),
            (a[0]-p[0]+anchor.width).toFloat(),(a[1]-p[1]+anchor.height).toFloat())
        if (!bounds.intersect(0f,0f,parent.width.toFloat(),parent.height.toFloat())) return
        anchorBounds = bounds
        anchorReferenceHeight = parent.height
        progress = 0f
        updateMask()
        animateProgress(1f,280L) {}
    }
    private fun motionEnabled() = if (Build.VERSION.SDK_INT >= 26) ValueAnimator.areAnimatorsEnabled()
        else Settings.Global.getFloat(context.contentResolver,Settings.Global.ANIMATOR_DURATION_SCALE,1f) > 0f
    fun showPage(next: View, backwards: Boolean = false) {
        val previous = page
        previous?.animate()?.cancel()
        if (previous != null) removeView(previous)
        page = next
        addView(next,LayoutParams(-1,-1))
        if(previous==null && progress<1f) next.alpha=0f
        if (previous != null && motionEnabled()) {
            next.translationX = (if(backwards) -12 else 12)*density
            next.alpha = .55f
            next.animate().translationX(0f).alpha(1f).setDuration(170L)
                .setInterpolator(PathInterpolator(.2f,.8f,.2f,1f)).start()
        }
    }
    fun closeAnimated(done: () -> Unit) {
        if (anchorBounds == null || !motionEnabled()) { done(); return }
        animateProgress(0f,190L,done)
    }
    fun cancelMotion() {
        active = false
        animator?.removeAllUpdateListeners(); animator?.removeAllListeners(); animator?.cancel(); animator = null
        page?.animate()?.cancel()
    }
    private fun animateProgress(target: Float,duration: Long,done: () -> Unit) {
        animator?.removeAllListeners(); animator?.cancel()
        animator = ValueAnimator.ofFloat(progress,target).apply {
            this.duration = duration
            interpolator = PathInterpolator(.16f,1f,.30f,1f)
            addUpdateListener {
                progress = it.animatedValue as Float
                page?.alpha = ((progress-.18f)/.65f).coerceIn(0f,1f)
                updateMask(); (parent as? View)?.invalidate(); invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (active) done()
                }
            })
            start()
        }
    }
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if(progress<.999f) return true // No invisible hit targets while bounds are moving.
        return super.dispatchTouchEvent(event)
    }
    private fun updateMask() {
        val start = anchorBounds
        val margin = if(fullWorkspace) 0f else 4f*density
        if (start == null) rect.set(margin,margin,width-margin,height-margin)
        else {
            fun lerp(a: Float,b: Float) = a+(b-a)*progress
            // Expansion is bottom anchored, like the existing Emoji viewport.
            val offset = if(fullWorkspace) (height-anchorReferenceHeight).toFloat() else 0f
            rect.set(lerp(start.left,margin),lerp(start.top+offset,margin),
                lerp(start.right,width-margin),lerp(start.bottom+offset,height-margin))
        }
        val radius = (if(fullWorkspace) 16f*(1f-progress) else 16f+8f*progress)*density
        mask.reset(); if(width>0 && height>0) mask.addRoundRect(rect,radius,radius,Path.Direction.CW)
    }
    override fun dispatchDraw(canvas: Canvas) {
        val save = canvas.save()
        canvas.clipPath(mask)
        super.dispatchDraw(canvas)
        canvas.restoreToCount(save)
        if(!fullWorkspace) canvas.drawPath(mask,rimPaint)
    }
    override fun onDetachedFromWindow() { cancelMotion(); super.onDetachedFromWindow() }
}
