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
        assertTrue(w.all(600100).isEmpty())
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
