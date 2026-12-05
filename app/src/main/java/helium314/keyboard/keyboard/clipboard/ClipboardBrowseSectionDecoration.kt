// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.clipboard

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings

/** Metadata-only section labels. Existing adapter positions, cards, taps and
 * encrypted payload loading stay identical. No text/DB reads during drawing. */
internal class ClipboardBrowseSectionDecoration : RecyclerView.ItemDecoration() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
        val position = parent.getChildAdapterPosition(view)
        val heading = (parent.adapter as? ClipboardAdapter)?.compactSectionHeading(position)
        view.setTag(R.id.clipboard_section_heading_tag,
            heading?.let { parent.context.getString(it) })
        outRect.set(0, if (heading == null) 0 else (23 * parent.resources.displayMetrics.density).toInt(), 0, 0)
    }

    override fun onDraw(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        val adapter = parent.adapter as? ClipboardAdapter ?: return
        if (!adapter.compactBrowse || adapter.horizontalSearchRow || adapter.isFiltered) return
        val density = parent.resources.displayMetrics.density
        paint.textSize = 12 * parent.resources.displayMetrics.scaledDensity
        paint.color = Settings.getValues().mColors.get(ColorType.KEY_TEXT)
        paint.typeface = android.graphics.Typeface.DEFAULT_BOLD
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            val heading = child.getTag(R.id.clipboard_section_heading_tag) as? String ?: continue
            val y = child.top - 6 * density
            if (y < parent.paddingTop + paint.textSize || y >= parent.height - parent.paddingBottom) continue
            canvas.drawText(heading, child.left + 6 * density, y, paint)
        }
    }
}
