// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.keyboard.OpticalScrimDrawable
import helium314.keyboard.keyboard.PanelGlassOverlayView
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import java.util.WeakHashMap

/** Bounded, structural, RAM-only diagnostic snapshot. No editor/clipboard content. */
object GlassDiagnostics {
    private var contentTop = -1
    private var visibleTop = -1
    private var touchable = -1
    private val resizeEffects = WeakHashMap<View, Boolean>()
    var lastSnapshot = "lastImeSnapshot: not yet captured — open keyboard once then retry"
        private set

    @JvmStatic fun noteResizeEffect(view: View, active: Boolean) {
        if (active) resizeEffects[view] = true else resizeEffects.remove(view)
    }

    @JvmStatic fun noteInsets(service: InputMethodService, content: Int, visible: Int, mode: Int) {
        val changed = contentTop != content || visibleTop != visible || touchable != mode
        contentTop = content
        visibleTop = visible
        touchable = mode
        if (changed && service.isInputViewShown) capture(service)
    }

    @JvmStatic fun capture(service: InputMethodService) {
        service.window?.window?.let { captureWindow(service, it) }
    }

    internal fun romProperty(key: String): String = runCatching {
        System.getProperty(key)?.takeIf { it.isNotBlank() }?.take(120) ?: "unavailable"
    }.getOrDefault("unavailable")

    private fun bounds(view: View, screen: Boolean = false): Rect {
        val xy = IntArray(2)
        if (screen) view.getLocationOnScreen(xy) else view.getLocationInWindow(xy)
        return Rect(xy[0], xy[1], xy[0] + view.width, xy[1] + view.height)
    }

    private fun safeName(view: View): String {
        val type = view.javaClass
        val name = if (type.name.startsWith("helium314.") || type.name.startsWith("android.") ||
            type.name.startsWith("androidx.")) type.simpleName else "externalView"
        val id = runCatching {
            if (view.resources.getResourcePackageName(view.id) in setOf(view.context.packageName, "android"))
                view.resources.getResourceEntryName(view.id) else "external"
        }.getOrDefault("none")
        return "$name/$id"
    }

    private fun alpha(view: View): Int {
        val bg = view.background ?: return 0
        return when (bg) {
            is ColorDrawable -> Color.alpha(bg.color)
            is GradientDrawable -> if (Build.VERSION.SDK_INT >= 24) bg.colors?.maxOfOrNull { Color.alpha(it) }
                ?: bg.color?.defaultColor?.let { Color.alpha(it) } ?: bg.alpha else bg.alpha
            else -> bg.alpha
        }
    }

    internal fun captureWindow(context: Context, window: Window) {
        runCatching {
            val decor = window.decorView
            val frame = decor.findViewById<View>(R.id.main_keyboard_frame) ?: return
            if (!frame.isShown || frame.width <= 0 || frame.height <= 0) return
            val dm = context.resources.displayMetrics
            val density = dm.density
            val frameBounds = bounds(frame)
            val root = frame as? RoundedKeyboardFrameView
            val material = frame.background as? OpticalScrimDrawable
            val optics = material?.options ?: helium314.keyboard.keyboard.OpticalGlassPreferences.current(context, KeyboardTheme.isDarkThemeActive(context))
            val cross = Build.VERSION.SDK_INT >= 31 &&
                context.getSystemService(WindowManager::class.java)?.isCrossWindowBlurEnabled == true
            val lastRadius = FrostedGlassHelper.lastRequestedNativeRadius(window)
            val requested = FrostedGlassHelper.blurRadius(context)
            val attrs = window.attributes
            val outline = Outline()
            decor.background?.getOutline(outline)
            val outlineRect = Rect()
            val outlineDescription = if (Build.VERSION.SDK_INT >= 24 && outline.getRect(outlineRect))
                "$outlineRect radiusPx=${outline.radius}" else "non-rectangular or unavailable"
            val cornerDp = Settings.readKeyboardCornerRadius(context.prefs())
            val translucent = context.obtainStyledAttributes(intArrayOf(android.R.attr.windowIsTranslucent)).let {
                try { it.getBoolean(0, false) } finally { it.recycle() }
            }
            val blockers = ArrayList<String>()
            var localNodes = 0
            var resizeNodes = 0
            var extraBlurDrawables = 0
            var visited = 0
            val bleedBottom = frameBounds.top + (48f * density).toInt()
            fun scan(v: View) {
                if (!v.isShown || v.visibility != View.VISIBLE || v.alpha <= 0f || visited >= 400) return
                visited++
                val b = bounds(v)
                val bg = v.background
                val recorded = (v as? PanelGlassOverlayView)?.hasRecordedLocalBlur() == true
                val resize = resizeEffects[v] == true
                val additionalBlur = bg?.javaClass?.simpleName == "BackgroundBlurDrawable"
                if (recorded) localNodes++
                if (resize) resizeNodes++
                if (additionalBlur) extraBlurDrawables++
                val a = alpha(v)
                val coversTop = b.top < bleedBottom && b.bottom > frameBounds.top &&
                    b.left < frameBounds.right && b.right > frameBounds.left
                if ((coversTop && a > 0x20 && bg !is OpticalScrimDrawable) || recorded || resize || additionalBlur) {
                    if (blockers.size < 64) blockers.add("${safeName(v)} relativeBounds=[${b.left-frameBounds.left},${b.top-frameBounds.top},${b.right-frameBounds.left},${b.bottom-frameBounds.top}] background=${bg?.javaClass?.simpleName ?: "none"} nominalAlpha=$a hasRenderEffect=${if (recorded || resize) "true (tracked)" else "unknown"}")
                }
                if (v is ViewGroup) for (i in 0 until v.childCount) scan(v.getChildAt(i))
            }
            scan(frame)
            val settings = Settings.getValues()
            val panel = when {
                frame.findViewById<View>(R.id.emoji_palettes_view)?.isShown == true -> "emoji"
                frame.findViewById<View>(R.id.clipboard_history_view)?.isShown == true -> "clipboard"
                frame.findViewById<View>(R.id.access_point_menu_view)?.isShown == true -> "access menu"
                else -> "main"
            }
            lastSnapshot = buildString {
                appendLine("lastImeSnapshot: last visible geometry and material (RAM only)")
                appendLine("density=$density densityDpi=${dm.densityDpi} crossWindowBlurEnabledAtSnapshot=$cross")
                appendLine("requestedBackgroundBlurRadiusPx=$requested dp=${requested / density}")
                appendLine("lastSuccessfulWindowRequestPx=$lastRadius dp=${lastRadius?.div(density)} compositorAppliedRadius=unavailable (no public readback)")
                appendLine("knownHostBlurSources=${(if (cross && (lastRadius ?: 0) > 0 && root?.opticalHostBlurActive == true) 1 else 0) + extraBlurDrawables} localPanelRenderNodes=$localNodes resizeRenderEffects=$resizeNodes (not host sampling)")
                appendLine("blurBehindRadiusPx=${if (Build.VERSION.SDK_INT >= 31) attrs.blurBehindRadius else 0} flagBlurBehind=${attrs.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND != 0}")
                appendLine("windowPixelFormat=${attrs.format} windowIsTranslucent=$translucent decorScreenBounds=${bounds(decor, true)} decorWindowBounds=${bounds(decor)} keyboardWindowBounds=$frameBounds")
                appendLine("keyboardCornerRadiusDp=$cornerDp px=${cornerDp*density} windowBackgroundOutline=$outlineDescription")
                appendLine("contentTopInsets=$contentTop visibleTopInsets=$visibleTop touchableInsets=$touchable")
                appendLine("mode=${if (KeyboardTheme.isDarkThemeActive(context)) "dark" else "light"} nativeOpticalMaterial=${material != null} renderer=${FrostedGlassHelper.lastRenderer}")
                appendLine("bleedIntensityPercent=${optics.intensity} bleedDepthDp=${optics.depthDp} bleedSpreadDp=${optics.spreadDp} blurRadiusPx(lastSuccessfulWindowRequest)=$lastRadius")
                appendLine("topEdgeAlpha=${material?.topEdgeAlpha} (${material?.topEdgeAlpha?.let { it * 100f / 255f }}%) keyBedAlpha=${material?.keyBedAlpha} (${material?.keyBedAlpha?.let { it * 100f / 255f }}%)")
                appendLine("scrimStops=${material?.describeStops() ?: "not active (solid/OEM/custom background or non-frosted mode)"}")
                appendLine("orientation=${if (context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) "landscape" else "portrait"} oneHanded=${settings?.mOneHandedModeEnabled} split=${settings?.mIsSplitKeyboardEnabled} floating=not exposed panel=$panel")
                appendLine("Blocker scan (nominal drawable alpha, may differ after tint/filter; arbitrary view RenderEffect readback unavailable):")
                if (blockers.isEmpty()) appendLine("none detected") else blockers.forEach { appendLine(it) }
                appendLine("viewsVisited=$visited scanLimit=400 reportLimit=64")
            }
        }
    }
}
