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
        for (pinned in listOf(true,false)) {
            holder.setContent(ClipboardHistoryEntry(42L,0L,pinned,"Example template"))
            assertTrue(holder.itemView.performLongClick())
            val options = holder.itemView.findViewById<View>(R.id.clipboard_entry_options)
            assertNotNull(options)
            assertTrue(options.performClick())
        }
        Mockito.verify(manager,Mockito.times(4)).openClipboardItemMenu(42L)
        Mockito.verify(listener,Mockito.never()).onKeyUp(42L)
    }
}
