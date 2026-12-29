// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.snippets

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import androidx.core.graphics.PathParser

/**
 * Curated Shortcuts-style outline glyph catalog for Smart Snippets.
 * All paths are original 24x24 single-stroke geometric vectors; no external font assets.
 */
internal object SnippetIcons {
    const val DEFAULT = "pencil"

    data class Spec(val key: String, val label: String, val pathData: String)

    val all: List<Spec> = listOf(
        Spec("pencil", "Pencil", "M4,20 H8 L19,9 L15,5 L4,16 Z M13.5,6.5 L17.5,10.5"),
        Spec("star", "Star", "M12,3 L14.8,8.7 L21,9.6 L16.5,14 L17.6,20.2 L12,17.2 L6.4,20.2 L7.5,14 L3,9.6 L9.2,8.7 Z"),
        Spec("heart", "Heart", "M12,20.2 C12,20.2 4,14.8 4,9.2 A4.3,4.3 0 0,1 12,6.8 A4.3,4.3 0 0,1 20,9.2 C20,14.8 12,20.2 12,20.2 Z"),
        Spec("bolt", "Bolt", "M13,2 L4.5,13.5 H11 L10,22 L19.5,10.5 H13 Z"),
        Spec("sparkles", "Sparkles", "M12,3 L13.8,8.2 L19,10 L13.8,11.8 L12,17 L10.2,11.8 L5,10 L10.2,8.2 Z M18.5,15.5 L19.2,17.8 L21.5,18.5 L19.2,19.2 L18.5,21.5 L17.8,19.2 L15.5,18.5 L17.8,17.8 Z"),
        Spec("briefcase", "Work", "M4,8 H20 A1.5,1.5 0 0,1 21.5,9.5 V18.5 A1.5,1.5 0 0,1 20,20 H4 A1.5,1.5 0 0,1 2.5,18.5 V9.5 A1.5,1.5 0 0,1 4,8 Z M8.5,8 V6 A1.5,1.5 0 0,1 10,4.5 H14 A1.5,1.5 0 0,1 15.5,6 V8 M2.5,12.5 H21.5"),
        Spec("mail", "Mail", "M3,6.5 H21 A1.5,1.5 0 0,1 22.5,8 V16 A1.5,1.5 0 0,1 21,17.5 H3 A1.5,1.5 0 0,1 1.5,16 V8 A1.5,1.5 0 0,1 3,6.5 Z M2.5,7.5 L12,13.5 L21.5,7.5"),
        Spec("message", "Message", "M4,5 H20 A1.5,1.5 0 0,1 21.5,6.5 V15 A1.5,1.5 0 0,1 20,16.5 H9 L4.5,20 V16.5 H4 A1.5,1.5 0 0,1 2.5,15 V6.5 A1.5,1.5 0 0,1 4,5 Z"),
        Spec("phone", "Phone", "M6.5,3.5 H9.5 L11,8 L8.8,9.8 C9.9,12.1 11.9,14.1 14.2,15.2 L16,13 L20.5,14.5 V17.5 A2,2 0 0,1 18.5,19.5 C10.8,19.5 4.5,13.2 4.5,5.5 A2,2 0 0,1 6.5,3.5 Z"),
        Spec("link", "Link", "M10,14 L14,10 M9,16.5 L7,18.5 A3.5,3.5 0 0,1 2,13.5 L5,10.5 A3.5,3.5 0 0,1 10,10.5 M15,7.5 L17,5.5 A3.5,3.5 0 0,1 22,10.5 L19,13.5 A3.5,3.5 0 0,1 14,13.5"),
        Spec("pin", "Pin", "M12,21 C12,21 6,15 6,9.5 A6,6 0 0,1 18,9.5 C18,15 12,21 12,21 Z M12,7.2 A2.3,2.3 0 1,0 12,11.8 A2.3,2.3 0 1,0 12,7.2 Z"),
        Spec("bookmark", "Bookmark", "M6.5,3.5 H17.5 A1,1 0 0,1 18.5,4.5 V20.5 L12,16.2 L5.5,20.5 V4.5 A1,1 0 0,1 6.5,3.5 Z"),
        Spec("tag", "Tag", "M4,4 H11.5 L20,12.5 L12.5,20 L4,11.5 Z M8.2,8.2 A1.1,1.1 0 1,0 8.2,8.3"),
        Spec("globe", "Globe", "M12,3 A9,9 0 1,0 12,21 A9,9 0 1,0 12,3 Z M3,12 H21 M12,3 C9.2,6.2 8,9 8,12 C8,15 9.2,17.8 12,21 M12,3 C14.8,6.2 16,9 16,12 C16,15 14.8,17.8 12,21"),
        Spec("home", "Home", "M3.5,11 L12,3.5 L20.5,11 M6,9.5 V19.5 H18 V9.5 M10,19.5 V14 H14 V19.5"),
        Spec("calendar", "Calendar", "M4,6 H20 A1.5,1.5 0 0,1 21.5,7.5 V19 A1.5,1.5 0 0,1 20,20.5 H4 A1.5,1.5 0 0,1 2.5,19 V7.5 A1.5,1.5 0 0,1 4,6 Z M2.5,10.5 H21.5 M8,3.5 V7 M16,3.5 V7"),
        Spec("clock", "Clock", "M12,3 A9,9 0 1,0 12,21 A9,9 0 1,0 12,3 Z M12,7 V12.5 L15.5,14.5"),
        Spec("camera", "Camera", "M3.5,8 H7 L9,5 H15 L17,8 H20.5 A1,1 0 0,1 21.5,9 V18.5 A1,1 0 0,1 20.5,19.5 H3.5 A1,1 0 0,1 2.5,18.5 V9 A1,1 0 0,1 3.5,8 Z M12,10.2 A3.6,3.6 0 1,0 12,17.4 A3.6,3.6 0 1,0 12,10.2 Z"),
        Spec("music", "Music", "M9,18.2 V6.2 L19.5,4 V16 M9,18.2 A2.3,2.3 0 1,1 4.4,18.2 A2.3,2.3 0 1,1 9,18.2 M19.5,16 A2.3,2.3 0 1,1 14.9,16 A2.3,2.3 0 1,1 19.5,16"),
        Spec("cart", "Cart", "M3,4.5 H5.5 L7.8,14.5 H18.5 L20.5,7.5 H6.5 M9.5,18.5 A1.2,1.2 0 1,0 9.5,18.6 M17.5,18.5 A1.2,1.2 0 1,0 17.5,18.6"),
        Spec("plane", "Travel", "M21,12 L13.5,14 L9.5,20.5 L7.5,20 L9.8,14 L5.5,13.5 L3.8,16 L2.3,15.5 L3.5,12 L2.3,8.5 L3.8,8 L5.5,10.5 L9.8,10 L7.5,4 L9.5,3.5 L13.5,10 Z"),
        Spec("code", "Code", "M8,8 L3.5,12 L8,16 M16,8 L20.5,12 L16,16 M13.5,6 L10.5,18"),
        Spec("folder", "Folder", "M3,6.5 H9.5 L11.5,9 H21 A1,1 0 0,1 22,10 V18.5 A1,1 0 0,1 21,19.5 H3 A1,1 0 0,1 2,18.5 V7.5 A1,1 0 0,1 3,6.5 Z"),
        Spec("lock", "Lock", "M6,11 H18 A1.5,1.5 0 0,1 19.5,12.5 V19 A1.5,1.5 0 0,1 18,20.5 H6 A1.5,1.5 0 0,1 4.5,19 V12.5 A1.5,1.5 0 0,1 6,11 Z M8.2,11 V7.8 A3.8,3.8 0 0,1 15.8,7.8 V11"),
    )

    private val byKey: Map<String, Spec> = all.associateBy { it.key }
    private val keyRegex = Regex("[a-z0-9_]+")

    fun normalize(key: String?): String =
        if (key != null && key in byKey) key else DEFAULT

    fun isValidKey(key: String): Boolean =
        key.length in 1..24 && keyRegex.matches(key)

    fun label(key: String?): String = byKey[normalize(key)]?.label ?: "Pencil"

    fun pathData(key: String?): String = byKey[normalize(key)]?.pathData ?: byKey.getValue(DEFAULT).pathData

    fun drawable(context: Context, key: String?, sizePx: Int, tintColor: Int): Drawable {
        val path = requireNotNull(PathParser.createPathFromPathData(pathData(key)))
        return VectorGlyphDrawable(path, sizePx.coerceAtLeast(1), tintColor)
    }

    private class VectorGlyphDrawable(
        private val path: Path,
        private val sizePx: Int,
        color: Int,
    ) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = 1.85f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        override fun getIntrinsicWidth(): Int = sizePx
        override fun getIntrinsicHeight(): Int = sizePx
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

        override fun draw(canvas: Canvas) {
            if (bounds.isEmpty) return
            val saved = canvas.save()
            canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
            canvas.scale(bounds.width() / 24f, bounds.height() / 24f)
            canvas.drawPath(path, paint)
            canvas.restoreToCount(saved)
        }

        override fun setAlpha(alpha: Int) { paint.alpha = alpha; invalidateSelf() }
        override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter; invalidateSelf() }
    }
}
