// SPDX-License-Identifier: GPL-3.0-only

package helium314.keyboard.keyboard.clipboard

import android.content.Context
import android.util.AttributeSet
import android.view.View
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import helium314.keyboard.latin.ClipboardHistoryEntry
import helium314.keyboard.latin.ClipboardHistoryManager

class ClipboardHistoryRecyclerView @JvmOverloads constructor(
        context: Context,
        attrs: AttributeSet? = null,
        defStyleAttr: Int = 0
) : RecyclerView(context, attrs, defStyleAttr) {

    interface OnClipDismissListener {
        fun onClipDismissed(entry: ClipboardHistoryEntry, originalPosition: Int)
    }

    var clipDismissListener: OnClipDismissListener? = null
    /** Search uses horizontal paging; don't mistake a scroll for swipe-to-delete. */
    var horizontalSearchMode: Boolean = false
    var placeholderView: View? = null
    /** The transcript recovery rail is a sibling, not an ordinary clip card. */
    var hasExternalContent: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            checkAdapterContentChange()
        }
    /** The compact recovery page temporarily owns the content viewport. */
    var contentSuppressed: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            checkAdapterContentChange()
        }
    var onEmptyStateChanged: ((Boolean) -> Unit)? = null
    val historyManager: ClipboardHistoryManager? get() = (adapter as? ClipboardAdapter?)?.clipboardHistoryManager
    @Suppress("unused")
    private val touchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT) {
        override fun onMove(recyclerView: RecyclerView, viewHolder: ViewHolder, target: ViewHolder) = false
        override fun getSwipeDirs(recyclerView: RecyclerView, viewHolder: ViewHolder): Int {
            if (horizontalSearchMode) return 0
            val position = viewHolder.absoluteAdapterPosition
            if (position == RecyclerView.NO_POSITION || historyManager?.canRemove(position) != true)
                return 0 // block swipe for pinned items
            return super.getSwipeDirs(recyclerView, viewHolder)
        }
        override fun onSwiped(viewHolder: ViewHolder, dir: Int) {
            val position = viewHolder.absoluteAdapterPosition
            if (position == RecyclerView.NO_POSITION) return
            val entry = historyManager?.getHistoryEntry(position)
            if (entry != null) {
                historyManager?.removeEntry(position)
                // DAO listener publishes a full adapter snapshot, including the
                // conditional clear footer; a second removal notification is stale.
                clipDismissListener?.onClipDismissed(entry, position)
            }
        }
    }).attachToRecyclerView(this)

    private val adapterDataObserver: AdapterDataObserver = object : AdapterDataObserver() {
        override fun onChanged() {
            checkAdapterContentChange()
        }

        override fun onItemRangeChanged(positionStart: Int, itemCount: Int) {
            checkAdapterContentChange()
        }

        override fun onItemRangeInserted(positionStart: Int, itemCount: Int) {
            checkAdapterContentChange()
        }

        override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) {
            checkAdapterContentChange()
        }
    }

    private fun checkAdapterContentChange() {
        if (placeholderView == null) return
        val adapterIsEmpty = (adapter == null || adapter?.itemCount == 0) && !hasExternalContent
        onEmptyStateChanged?.invoke(adapterIsEmpty)
        // Password-only paste explicitly owns GONE and its explanatory label.
        // Derive both other views from the snapshot, not previous visibility.
        if (visibility == GONE) return
        placeholderView?.visibility = if (adapterIsEmpty && !contentSuppressed) VISIBLE else INVISIBLE
        visibility = if (adapterIsEmpty || contentSuppressed) INVISIBLE else VISIBLE
    }

    override fun setAdapter(adapter: Adapter<*>?) {
        this.adapter?.unregisterAdapterDataObserver(adapterDataObserver)
        super.setAdapter(adapter)
        checkAdapterContentChange()
        adapter?.registerAdapterDataObserver(adapterDataObserver)
    }

}
