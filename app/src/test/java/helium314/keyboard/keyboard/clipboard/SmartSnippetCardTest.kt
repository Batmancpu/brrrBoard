// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.clipboard

import android.view.View
import androidx.recyclerview.widget.RecyclerView
import helium314.keyboard.latin.ClipboardHistoryEntry
import helium314.keyboard.latin.ClipboardHistoryManager
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SmartSnippetCardTest {
    @Test fun pinnedAndUnpinnedCardsOpenSameOptionsWithoutPasting() {
        val ime = Robolectric.setupService(LatinIME::class.java)
        val manager = Mockito.mock(ClipboardHistoryManager::class.java)
        val listener = Mockito.mock(OnKeyEventListener::class.java)
        val adapter = ClipboardAdapter(ClipboardLayoutParams(ime),listener)
        adapter.clipboardHistoryManager = manager
        val list = RecyclerView(ime)
        list.layoutManager = androidx.recyclerview.widget.LinearLayoutManager(ime)
        list.adapter = adapter
        val holder = adapter.onCreateViewHolder(list,0) as ClipboardAdapter.ViewHolder
        assertNull(holder.itemView.findViewById<View>(R.id.clipboard_entry_image_error))
        val imageHolder = adapter.onCreateViewHolder(list,1) as ClipboardAdapter.ViewHolder
        assertNotNull(imageHolder.itemView.findViewById<View>(R.id.clipboard_entry_image_error))
        for (pinned in listOf(true,false)) {
            holder.setContent(ClipboardHistoryEntry(42L,0L,pinned,"Example template"))
            assertTrue(holder.itemView.performLongClick())
            assertEquals(View.GONE,holder.itemView.findViewById<View>(R.id.clipboard_entry_pinned_icon).visibility)
            assertEquals(3,(holder.itemView as android.view.ViewGroup).childCount)
        }
        Mockito.verify(manager,Mockito.times(2)).openClipboardItemMenu(42L,holder.itemView)
        Mockito.verify(listener,Mockito.never()).onKeyUp(42L)
    }
}
