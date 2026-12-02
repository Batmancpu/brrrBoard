// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.view.ViewTreeObserver
import kotlin.math.ceil
import androidx.core.graphics.ColorUtils
import helium314.keyboard.latin.R

/** Small state machine that avoids re-recording an unchanged panel source. */
internal class PanelGlassRecordState {
    private var dirty = true
    private var framePending = false
    fun invalidate() { dirty = true }
    fun configurationChanged(sourceChanged: Boolean, edgeChanged: Boolean, colorChanged: Boolean): Boolean {
        if (!sourceChanged && !edgeChanged && !colorChanged) return false
        invalidate()
        return true
    }
    fun requestFrame(): Boolean {
        if (framePending) return false
        framePending = true
        return true
    }
    fun frameStarted() { framePending = false }
    fun needsRecording(hasDisplayList: Boolean): Boolean = dirty || !hasDisplayList
    fun recordingCompleted() { dirty = false }
}

/** Keep the adjoining panel action and footer slices in one undistorted source space. */
internal object PanelGlassSamplingPolicy {
    fun continuousLowerSource(id: Int): Boolean = id == R.id.emoji_pager || id == R.id.clipboard_list

    // A common parent can paint one contiguous rectangle only when the two
    // native control surfaces share horizontal bounds and have no large gap.
    fun sharedHeight(actionX: Int, actionY: Int, actionWidth: Int, actionHeight: Int,
                     footerX: Int, footerY: Int, footerWidth: Int, footerHeight: Int,
                     maxGap: Int): Int {
        if (actionWidth <= 0 || actionHeight <= 0 || footerHeight <= 0 ||
            actionX != footerX || actionWidth != footerWidth) return 0
        val gap = footerY - (actionY + actionHeight)
        if (gap !in 0..maxGap) return 0
        return footerY + footerHeight - actionY
    }

    fun useLocalLens(api: Int, continuousEmoji: Boolean): Boolean =
        api >= 33 && !continuousEmoji

    fun bleedPx(bottom: Boolean, blurPx: Float, continuousEmoji: Boolean): Int =
        if (!bottom) 0 else ceil(blurPx * if (continuousEmoji) 3f else 1.5f).toInt()
}

/**
 * An in-IME-only backdrop. Records the *current* scroll surface into a GPU
 * RenderNode, applies HWUI blur and composites crisp controls separately in
 * the parent. No bitmap, screenshot, host-app capture or persistent copy.
 *
 * The same source view supplies scroll position and content pixels: mirrored
 * emoji/category rows, toolbar tiles and clipboard cards cannot drift from
 * the live list. Each panel has two small clipped overlays, not a second list.
 */
class PanelGlassOverlayView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {
    enum class Edge { TOP, BOTTOM }

    private var source: View? = null
    private var edge = Edge.BOTTOM
    private var baseColor: Int = Color.rgb(35, 36, 42)
    private var emojiToneEnabled = false
    private var emojiToneDark = false
    private var emojiTonePaint: Paint? = null
    // Mask only the in-IME content; do not tint the host-app backdrop.
    private val fadeMask = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }
    private val sourcePosition = IntArray(2)
    private val overlayPosition = IntArray(2)
    private var node: RenderNode? = null
    internal fun hasRecordedLocalBlur(): Boolean = Build.VERSION.SDK_INT >= 31 &&
        isShown && node?.hasDisplayList() == true
    private var blurWidth = 0
    private var blurHeight = 0
    private var blurBleed = -1
    private var sceneRefraction = false
    private var sharedHost: View? = null
    private var sharedOwner = false
    private val footerPosition = IntArray(2)
    private val hostPosition = IntArray(2)
    private var recordedSourceX = Int.MIN_VALUE
    private var recordedSourceY = Int.MIN_VALUE

    /** Both views retain native layout and touch exclusion; only the owner records. */
    internal fun setSharedHost(host: View?, owner: Boolean = false) {
        if (sharedHost === host && sharedOwner == owner) return
        val previous = sharedHost
        sharedHost = host
        sharedOwner = owner
        unobserve()
        removeCallbacks(redrawFrame)
        recordState.frameStarted()
        dropNode()
        observe()
        invalidate()
        previous?.invalidate()
        host?.invalidate()
        invalidateSource()
    }

    internal fun sharedHeightWith(footer: PanelGlassOverlayView): Int {
        val content = source ?: return 0
        if (Build.VERSION.SDK_INT < 31 || edge != Edge.BOTTOM ||
            footer.edge != Edge.BOTTOM || footer.source !== content ||
            !PanelGlassSamplingPolicy.continuousLowerSource(content.id) ||
            !content.isAttachedToWindow || !content.isShown || sceneRefraction || footer.sceneRefraction ||
            !canDraw() || !footer.canDraw() || content.width <= 0 || content.height <= 0 ||
            alpha != 1f || footer.alpha != 1f ||
            emojiToneEnabled != footer.emojiToneEnabled ||
            (emojiToneEnabled && emojiToneDark != footer.emojiToneDark))
            return 0
        getLocationInWindow(overlayPosition)
        footer.getLocationInWindow(footerPosition)
        return PanelGlassSamplingPolicy.sharedHeight(
            overlayPosition[0], overlayPosition[1], width, height,
            footerPosition[0], footerPosition[1], footer.width, footer.height,
            (8 * resources.displayMetrics.density).toInt())
    }

    /** Draw exactly one effect once, in the common frame beneath both sets of controls. */
    internal fun drawShared(canvas: Canvas, host: View, sharedHeight: Int) {
        val content = source ?: return
        if (sharedHost !== host || !sharedOwner || sharedHeight <= 0) return
        getLocationInWindow(overlayPosition)
        host.getLocationInWindow(hostPosition)
        val saved = canvas.save()
        try {
            canvas.translate((overlayPosition[0] - hostPosition[0]).toFloat(),
                (overlayPosition[1] - hostPosition[1]).toFloat())
            drawBlurredSource(canvas, content, sharedHeight)
        } finally {
            canvas.restoreToCount(saved)
        }
    }

    /** Opt-in only for the selected clipboard scene; never changes existing panel glass. */
    fun setSceneRefraction(enabled: Boolean) {
        if (sceneRefraction == enabled) return
        sceneRefraction = enabled
        dropNode()
        invalidateSource()
    }
    private var headerMaskShader: LinearGradient? = null
    private var registeredObserver: ViewTreeObserver? = null
    private val scrollObserver = ViewTreeObserver.OnScrollChangedListener { invalidateSource() }
    private val recordState = PanelGlassRecordState()
    // Clear the scheduling flag at the frame callback even if Android skips
    // onDraw (hidden view, reused display list or interrupted traversal).
    private val redrawFrame = Runnable {
        recordState.frameStarted()
        if (canDraw()) {
            val host = sharedHost
            if (host != null && sharedOwner) host.invalidate()
            else if (host == null) invalidate()
        }
    }
    private val sourceLayoutListener = OnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
        if (l != ol || t != ot || r != or || b != ob) invalidateSource()
    }
    private val overlayLayoutListener = OnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
        if (l != ol || t != ot || r != or || b != ob) invalidateSource()
    }
    private val globalLayoutObserver = ViewTreeObserver.OnGlobalLayoutListener { invalidateSource() }

    init {
        // Fixed glass is a touch-exclusion region for covered list items.
        // Foreground controls are later siblings and keep their hit targets.
        isClickable = true
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setWillNotDraw(false)
        addOnLayoutChangeListener(overlayLayoutListener)
    }

    fun configure(content: View?, edge: Edge, color: Int) {
        val newBase = ColorUtils.setAlphaComponent(color, 255)
        val sourceChanged = source !== content
        if (!recordState.configurationChanged(sourceChanged, this.edge != edge, baseColor != newBase)) return
        if (sourceChanged) {
            sharedHost?.invalidate()
            unobserve()
            removeCallbacks(redrawFrame)
            recordState.frameStarted()
            dropNode()
            source = content
            observe()
        }
        if (this.edge != edge || newBase != baseColor) headerMaskShader = null
        this.edge = edge
        baseColor = newBase
        // A null source still needs a final invalidation to erase old pixels.
        if (content == null) {
            if (canDraw()) invalidate()
        } else invalidateSource()
    }

    /**
     * Emoji panel/footer opt-in only. A GPU layer with a color filter modifies
     * the RenderNode's own blurred pixels (including their existing alpha),
     * rather than drawing a second dark/white overlay over the host backdrop.
     * Other panels never call this with enabled=true.
     */
    fun setEmojiContentTone(enabled: Boolean, dark: Boolean) {
        if (emojiToneEnabled == enabled && emojiToneDark == dark) return
        emojiToneEnabled = enabled
        emojiToneDark = dark
        emojiTonePaint = EmojiGlassTonePolicy.matrix(enabled, dark)?.let { matrix ->
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(matrix)
            }
        }
        if (canDraw()) {
            sharedHost?.postInvalidateOnAnimation()
            postInvalidateOnAnimation()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        headerMaskShader = null
        recordState.invalidate()
        sharedHost?.invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        observe()
        invalidateSource()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible && isAttachedToWindow) {
            observe()
            invalidateSource()
        } else {
            releaseHiddenRecording()
        }
    }

    override fun onDetachedFromWindow() {
        releaseHiddenRecording()
        super.onDetachedFromWindow()
    }

    private fun releaseHiddenRecording() {
        sharedHost?.invalidate()
        unobserve()
        dropNode()
        removeCallbacks(redrawFrame)
        recordState.frameStarted()
    }

    private fun dropNode() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) node?.discardDisplayList()
        node = null
        // A new RenderNode must receive its position and blur effect even
        // when the reattached view has exactly the previous dimensions.
        blurWidth = 0
        blurHeight = 0
        blurBleed = -1
        recordedSourceX = Int.MIN_VALUE
        recordedSourceY = Int.MIN_VALUE
        recordState.invalidate()
    }

    private fun observe() {
        if ((sharedHost != null && !sharedOwner) ||
            !isAttachedToWindow || !isShown || windowVisibility != VISIBLE ||
            source == null || registeredObserver != null) return
        val observer = source!!.viewTreeObserver
        if (observer.isAlive) {
            source?.addOnLayoutChangeListener(sourceLayoutListener)
            observer.addOnScrollChangedListener(scrollObserver)
            observer.addOnGlobalLayoutListener(globalLayoutObserver)
            registeredObserver = observer
        }
    }

    private fun unobserve() {
        source?.removeOnLayoutChangeListener(sourceLayoutListener)
        registeredObserver?.takeIf { it.isAlive }?.let {
            it.removeOnScrollChangedListener(scrollObserver)
            it.removeOnGlobalLayoutListener(globalLayoutObserver)
        }
        registeredObserver = null
    }

    private fun canDraw() = isAttachedToWindow && isShown && windowVisibility == VISIBLE

    /** Mark only content/geometry changes dirty; unchanged frames reuse the GPU display list. */
    fun invalidateSource() {
        if (sharedHost != null && !sharedOwner) return
        recordState.invalidate()
        if (source != null && canDraw() && recordState.requestFrame()) {
            postOnAnimation(redrawFrame)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (sharedHost != null || width <= 0 || height <= 0) return

        // IME-window glass blurs the host. This second layer blurs ONLY our own
        // Emoji/Clipboard/Toolbar scroll pixels. Empty regions remain identical
        // to the rest of the keyboard: no gray fill or double-tint slab.
        val content = source ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            !canvas.isHardwareAccelerated || !content.isAttachedToWindow ||
            !content.isShown ||
            content.width <= 0 || content.height <= 0) return

        if (edge == Edge.BOTTOM) {
            // No background/tint: only moving, truly blurred list content.
            drawBlurredSource(canvas, content)
            return
        }

        // The top progressively softens underneath the fixed sharp title.
        // DST_IN masks only the blurred content layer, not the host backdrop.
        val saved = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
        try {
            drawBlurredSource(canvas, content)
            fadeMask.shader = headerMaskShader ?: LinearGradient(
                0f, 0f, 0f, height.toFloat(),
                // Begin translucent immediately; a fully opaque plateau at
                // the top reads like a static ribbon instead of receding glass.
                intArrayOf(0xE8FFFFFF.toInt(), 0xD0FFFFFF.toInt(),
                    0x9CFFFFFF.toInt(), 0x4EFFFFFF, Color.TRANSPARENT),
                floatArrayOf(0f, 0.18f, 0.42f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            ).also { headerMaskShader = it }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fadeMask)
            fadeMask.shader = null
        } finally {
            canvas.restoreToCount(saved)
        }
    }

    private fun drawBlurredSource(canvas: Canvas, content: View, outputHeight: Int = height) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val renderNode = node ?: RenderNode("brrBoard internal panel glass").also { node = it }
        val blur = (if (sceneRefraction) 30f else 18f) * resources.displayMetrics.density
        // Bottom action glass and the separate ABC/mic glass each record the
        // same live source. If each GPU effect ends exactly at its own edge,
        // DECAL samples transparent pixels there, creating a visible seam.
        // Add *source pixels* above/below each window, then crop only the
        // final composited result. The host backdrop, tint and sharp keys are
        // unchanged. Top fading remains deliberately clipped to its header.
        // Both lower strips receive the same live scroll source, regardless of the
        // optional color-tone preference. A lens centered separately in each
        // strip warps opposite sides of the join in opposite directions.
        val continuousLower = edge == Edge.BOTTOM && !sceneRefraction &&
            PanelGlassSamplingPolicy.continuousLowerSource(content.id)
        // Include the Gaussian's full practical neighborhood across the join,
        // so neither slice samples its own transparent recording boundary.
        val bleed = PanelGlassSamplingPolicy.bleedPx(edge == Edge.BOTTOM, blur, continuousLower)
        val recordedHeight = outputHeight + bleed * 2
        if (blurWidth != width || blurHeight != outputHeight || blurBleed != bleed) {
            blurWidth = width
            blurHeight = outputHeight
            blurBleed = bleed
            recordState.invalidate()
            renderNode.setPosition(0, 0, width, recordedHeight)
            val baseEffect = RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.DECAL)
            renderNode.setRenderEffect(if (PanelGlassSamplingPolicy.useLocalLens(Build.VERSION.SDK_INT, continuousLower) && Build.VERSION.SDK_INT >= 33)
                ClipboardSceneLens.effect(baseEffect,width,recordedHeight,bleed,resources.displayMetrics.density)
                else baseEffect)
        }
        // RecordingCanvas captures GPU drawing commands only; no bitmap or
        // clipboard screenshot is stored. Both bottom strips now use the same
        // continuous source sampling neighborhood around their shared edge.
        content.getLocationInWindow(sourcePosition)
        getLocationInWindow(overlayPosition)
        val sourceX = sourcePosition[0] - overlayPosition[0]
        val sourceY = sourcePosition[1] - overlayPosition[1]
        if (sourceX != recordedSourceX || sourceY != recordedSourceY) recordState.invalidate()
        if (recordState.needsRecording(renderNode.hasDisplayList())) {
            val recording = renderNode.beginRecording(width, recordedHeight)
            try {
                val save = recording.save()
                try {
                    recording.translate(sourceX.toFloat(), (sourceY + bleed).toFloat())
                    content.draw(recording)
                } finally {
                    recording.restoreToCount(save)
                }
            } finally {
                renderNode.endRecording()
            }
            recordedSourceX = sourceX
            recordedSourceY = sourceY
            recordState.recordingCompleted()
        }
        // saveLayer's filter is applied only to nontransparent RenderNode
        // samples. In particular, alpha-zero areas remain alpha-zero so the
        // IME's existing host wallpaper blur is never tinted a second time.
        val tonePaint = emojiTonePaint
        val saved = if (tonePaint != null)
            canvas.saveLayer(0f, 0f, width.toFloat(), outputHeight.toFloat(), tonePaint)
        else canvas.save()
        try {
            canvas.clipRect(0f, 0f, width.toFloat(), outputHeight.toFloat())
            canvas.translate(0f, -bleed.toFloat())
            canvas.drawRenderNode(renderNode)
        } finally {
            canvas.restoreToCount(saved)
        }
    }
}
