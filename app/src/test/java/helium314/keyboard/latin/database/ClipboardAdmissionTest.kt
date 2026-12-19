// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.database

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ClipboardAdmissionTest {
    private val dao get() = requireNotNull(ClipboardDao.getInstance(ApplicationProvider.getApplicationContext<Context>()))
    @After fun clean() { dao.clear() }

    @Test fun verifiesReadbackAndRejectsStaleOrPrivateAdmissions() {
        dao.clear()
        val token = ClipboardDao.reportAdmissionToken()
        val text = "Synthetic paragraph 🙂\r\n".repeat(3000)
        assertEquals(ClipboardDao.ReportSave.INSERTED, dao.admitText(100, text, token) { true })
        assertEquals(text, dao.getAt(0)?.text)
        assertEquals(dao.getAt(0)?.id, dao.browseIndex().single().id)
        assertFalse(dao.browseIndex().single().isPinned)
        assertEquals(ClipboardDao.ReportSave.UNCHANGED, dao.admitText(100, text, token) { true })
        assertEquals(ClipboardDao.ReportSave.PROMOTED, dao.admitText(200, text, token) { true })
        assertEquals(ClipboardDao.ReportSave.BLOCKED, dao.admitText(300, "private", token) { false })
        dao.clearNonPinned()
        assertEquals(ClipboardDao.ReportSave.BLOCKED, dao.admitText(400, "stale", token) { true })
        assertEquals(0, dao.count())
    }
}
