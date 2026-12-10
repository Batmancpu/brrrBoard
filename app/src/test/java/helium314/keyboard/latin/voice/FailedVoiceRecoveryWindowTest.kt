// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice
import org.junit.Assert.*
import org.junit.Test
class FailedVoiceRecoveryWindowTest {
    @Test fun fixedDeadlineAndNoSilentEviction() {
        val w = FailedVoiceRecoveryWindow()
        repeat(4) { assertTrue(w.stage(it.toLong(), "text $it", false, 100, null)) }
        assertFalse(w.stage(5, "overflow", false, 101, null))
        assertTrue(w.stage(0, "new result", true, 200, null))
        assertEquals(100L, w.get(0, 201)?.timestamp)
        assertEquals(4, w.all(599999).size)
        assertTrue(w.all(100 + FailedVoiceRecoveryWindow.RETENTION_MS).isEmpty())
    }
    @Test fun failedTranscriptCannotCrossApplicationScope() {
        val w = FailedVoiceRecoveryWindow()
        assertTrue(w.stage(1, "draft", false, 1, null, "example.origin"))
        assertTrue(w.forPackage(2, "example.other").isEmpty())
        assertNull(w.getForPackage(1, 2, null))
        assertEquals("draft", w.getForPackage(1, 2, "example.origin")?.text)
        assertFalse(w.stage(1, "other", false, 2, null, "example.other"))
        assertEquals(1L, w.getForPackage(1, 2, "example.origin")?.timestamp)
    }
    @Test fun confirmedAudioRecoveryRetiresOnlyLinkedTranscripts() {
        val w = FailedVoiceRecoveryWindow()
        assertTrue(w.stage(1, "first", true, 1, "a", "example.origin"))
        assertTrue(w.stage(2, "second", true, 2, "b", "example.origin"))
        w.removeForAudio("a")
        assertEquals(listOf(2L), w.forPackage(3, "example.origin").map { it.session })
    }
    @Test fun restrictedDraftsCannotCrossEpochOrMode() {
        val w = FailedVoiceRecoveryWindow()
        assertTrue(w.stage(1, "private draft", true, 10, null, "example.origin", 42))
        assertTrue(w.forPackage(11, "example.origin").isEmpty())
        assertTrue(w.forPackage(11, "example.origin", 43).isEmpty())
        assertEquals("private draft", w.getForPackage(1, 11, "example.origin", 42)?.text)
        assertFalse(w.restore(w.get(1, 11)!!, 11))
        assertTrue(w.all(10 + FailedVoiceRecoveryWindow.PRIVATE_RETENTION_MS).isEmpty())
    }
    @Test fun persistentRestoreDoesNotOverwriteLiveEntry() {
        val w = FailedVoiceRecoveryWindow()
        assertTrue(w.stage(9, "newer", false, 100, null, "example.origin"))
        val old = FailedVoiceRecoveryWindow.Entry(9, "old", true, 90, null, "example.origin")
        assertTrue(w.restore(old, 101))
        assertEquals("newer", w.get(9, 101)?.text)
        assertFalse(w.restore(old.copy(session = 10), 90 + FailedVoiceRecoveryWindow.RETENTION_MS))
    }
    @Test fun oversizedAndExplicitRemoval() {
        val w = FailedVoiceRecoveryWindow()
        assertFalse(w.stage(1, "x".repeat(262145), false, 1, null))
        assertTrue(w.stage(1, "first", false, 1, null))
        assertTrue(w.stage(2, "second", true, 2, null))
        assertTrue(w.remove(1))
        assertEquals(listOf(2L), w.all(3).map { it.session })
        w.clear()
        assertTrue(w.all(3).isEmpty())
    }
}
