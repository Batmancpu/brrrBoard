// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.database;

import android.content.Context;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import static org.junit.Assert.*;

/** Only synthetic data, on the owned CI guest. */
public final class UpgradeDeviceTest {
    private static final String TEXT = "Synthetic upgrade fixture 🙂\nSecond line";
    private Context context() { return InstrumentationRegistry.getInstrumentation().getTargetContext(); }
    private ClipboardDao dao() {
        ClipboardDao dao = ClipboardDao.Companion.getInstance(context());
        assertNotNull(dao);
        return dao;
    }
    @Test public void seed() {
        ClipboardDao dao = dao();
        dao.clear();
        dao.enableTextVault();
        dao.addClip(System.currentTimeMillis(), true, TEXT);
        assertTrue(context().getSharedPreferences("upgrade-fixture", Context.MODE_PRIVATE)
            .edit().putString("setting", "retained").commit());
        verify();
    }
    @Test public void modelSmoke() {
        // Exercise real staged native decoding in a separate process on the owned guest.
        // An invalid path must fail without touching any model generation.
        assertFalse(helium314.keyboard.latin.brain.FutoStageSmoke.INSTANCE.verify(context(), "../outside"));
        java.io.File first = helium314.keyboard.latin.brain.FutoModelStore.INSTANCE.prepare(context());
        assertTrue(first.isDirectory());
        assertEquals(first, helium314.keyboard.latin.brain.FutoModelStore.INSTANCE.prepare(context()));
    }
    @Test public void verify() {
        assertEquals("retained", context().getSharedPreferences("upgrade-fixture", Context.MODE_PRIVATE)
            .getString("setting", null));
        ClipboardHistoryEntryCheck.verify(dao(), TEXT);
    }
    private static final class ClipboardHistoryEntryCheck {
        static void verify(ClipboardDao dao, String expected) {
            helium314.keyboard.latin.ClipboardHistoryEntry entry = dao.getAt(0);
            assertNotNull(entry);
            assertEquals(expected, entry.getText());
            assertTrue(entry.isPinned());
        }
    }
}
