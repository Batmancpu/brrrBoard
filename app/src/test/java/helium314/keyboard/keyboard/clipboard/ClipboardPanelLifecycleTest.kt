// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.clipboard

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.EditText
import android.widget.ImageButton
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

/** Reproduces B14V's synchronous setAdapter -> empty-state callback crash. */
@RunWith(RobolectricTestRunner::class)
class ClipboardPanelLifecycleTest {
    @Test fun headerBindingSurvivesEmptyItemsAndRepeatedPanelReattachment() {
        val ime = Robolectric.setupService(LatinIME::class.java)
        val panel = LayoutInflater.from(ime).inflate(R.layout.clipboard_history_view, null)
                as ClipboardHistoryView
        val header = panel.findViewById<View>(R.id.clipboard_header_scrim)
        val list = panel.findViewById<ClipboardHistoryRecyclerView>(R.id.clipboard_list)
        assertNotNull(header)
        // The B14V lookup mistakenly resolved the header relative to *list*.
        assertEquals(null, list.findViewById<View>(R.id.clipboard_header_scrim))

        val initialize = ClipboardHistoryView::class.java.getDeclaredMethod("initialize")
        initialize.isAccessible = true
        initialize.invoke(panel)

        val items = MutableRows()
        repeat(12) {
            // Closing/reopening (including IME hide/show) detaches and reattaches
            // the adapter and executes the callback synchronously each time.
            list.adapter = null
            list.adapter = items
            assertEquals(View.INVISIBLE, header.visibility)
            items.rows = 2
            items.notifyDataSetChanged()
            assertEquals(View.VISIBLE, header.visibility)
            items.rows = 0
            items.notifyDataSetChanged()
            assertEquals(View.INVISIBLE, header.visibility)
        }
    }

    @Test fun searchUsesKeyboardAnchoredHorizontalRowAndRestoresBrowseGrid() {
        val ime = Robolectric.setupService(LatinIME::class.java)
        val panel = LayoutInflater.from(ime).inflate(R.layout.clipboard_history_view, null)
            as ClipboardHistoryView
        val initialize = ClipboardHistoryView::class.java.getDeclaredMethod("initialize")
        initialize.isAccessible = true
        initialize.invoke(panel)
        val layout = ClipboardHistoryView::class.java.getDeclaredMethod(
            "applySearchResultsLayout", Boolean::class.javaPrimitiveType)
        layout.isAccessible = true
        val list = panel.findViewById<ClipboardHistoryRecyclerView>(R.id.clipboard_list)
        layout.invoke(panel, true)
        assertTrue(list.horizontalSearchMode)
        assertEquals(RecyclerView.HORIZONTAL, (list.layoutManager as LinearLayoutManager).orientation)
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, list.layoutParams.height)
        assertEquals((48 * ime.resources.displayMetrics.density).toInt(),
            (list.layoutParams as FrameLayout.LayoutParams).topMargin)
        layout.invoke(panel, false)
        assertEquals(false, list.horizontalSearchMode)
        assertEquals(StaggeredGridLayoutManager.VERTICAL,
            (list.layoutManager as StaggeredGridLayoutManager).orientation)
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, list.layoutParams.height)
    }

    @Test fun searchClearMorphLivesInsideFixedWidthGlassField() {
        val ime = Robolectric.setupService(LatinIME::class.java)
        val panel = LayoutInflater.from(ime).inflate(R.layout.clipboard_history_view, null)
            as ClipboardHistoryView
        val initialize = ClipboardHistoryView::class.java.getDeclaredMethod("initialize")
        initialize.isAccessible = true
        initialize.invoke(panel)
        val field = panel.findViewById<FrameLayout>(R.id.clipboard_search_field)
        val clear = panel.findViewById<ImageButton>(R.id.clipboard_search_clear)
        val input = panel.findViewById<EditText>(R.id.clipboard_search_text)
        assertEquals(field, clear.parent)
        val originalWeight = (field.layoutParams as android.widget.LinearLayout.LayoutParams).weight
        input.setText("test")
        assertEquals(View.VISIBLE, clear.visibility)
        assertEquals(originalWeight,
            (field.layoutParams as android.widget.LinearLayout.LayoutParams).weight)
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, input.layoutParams.width)
    }

    @Test fun recoveryStartsHiddenAndUsesCompactHeight() {
        val ime = Robolectric.setupService(LatinIME::class.java)
        val panel = LayoutInflater.from(ime).inflate(R.layout.clipboard_history_view, null)
        val recovery = panel.findViewById<RecoveredTranscriptSectionView>(R.id.clipboard_recovered_transcripts)
        assertEquals(View.GONE, recovery.visibility)
        assertEquals((56 * ime.resources.displayMetrics.density + 0.5f).toInt(), recovery.layoutParams.height)
        recovery.bind(emptyList(), {}, {})
        assertEquals(View.GONE, recovery.visibility)
        assertEquals(0, recovery.childCount)
    }

    @Test fun stalePlaceholderCannotOverlapClipsAfterReopen() {
        val ime = Robolectric.setupService(LatinIME::class.java)
        val panel = LayoutInflater.from(ime).inflate(R.layout.clipboard_history_view, null) as ClipboardHistoryView
        ClipboardHistoryView::class.java.getDeclaredMethod("initialize").apply {
            isAccessible = true
        }.invoke(panel)
        val list = panel.findViewById<ClipboardHistoryRecyclerView>(R.id.clipboard_list)
        val empty = panel.findViewById<View>(R.id.clipboard_empty_view)
        val rows = MutableRows()
        list.adapter = rows
        assertEquals(View.VISIBLE, empty.visibility)
        // startClipboardHistory resets list visibility before installing data.
        list.visibility = View.VISIBLE
        rows.rows = 1
        rows.notifyDataSetChanged()
        assertEquals(View.INVISIBLE, empty.visibility)
        assertEquals(View.VISIBLE, list.visibility)
        list.contentSuppressed = true
        assertEquals(View.INVISIBLE, list.visibility)
        assertEquals(View.INVISIBLE, empty.visibility)
        list.contentSuppressed = false
        assertEquals(View.VISIBLE, list.visibility)
        rows.rows = 0
        rows.notifyDataSetChanged()
        assertEquals(View.VISIBLE, empty.visibility)
    }

    @Test fun compactBrowseReturnsToSingleColumnAfterSearch() {
        val ime = Robolectric.setupService(LatinIME::class.java)
        val panel = LayoutInflater.from(ime).inflate(R.layout.clipboard_history_view, null) as ClipboardHistoryView
        ClipboardHistoryView::class.java.getDeclaredMethod("initialize").apply {
            isAccessible = true
        }.invoke(panel)
        ClipboardHistoryView::class.java.getDeclaredField("compactLayout").apply {
            isAccessible = true
            setBoolean(panel, true)
        }
        val layout = ClipboardHistoryView::class.java.getDeclaredMethod(
            "applySearchResultsLayout", Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        val list = panel.findViewById<ClipboardHistoryRecyclerView>(R.id.clipboard_list)
        layout.invoke(panel, true)
        assertEquals(RecyclerView.HORIZONTAL, (list.layoutManager as LinearLayoutManager).orientation)
        layout.invoke(panel, false)
        assertEquals(1, (list.layoutManager as StaggeredGridLayoutManager).spanCount)
        assertEquals(View.GONE, panel.findViewById<View>(R.id.clipboard_compact_recovery_button).visibility)
    }

    private class MutableRows : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        var rows = 0
        override fun getItemCount() = rows
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            object : RecyclerView.ViewHolder(FrameLayout(parent.context)) {}
        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {}
    }
}
