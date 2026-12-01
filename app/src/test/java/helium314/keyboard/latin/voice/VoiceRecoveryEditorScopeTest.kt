// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceRecoveryEditorScopeTest {
    @Test fun recoverySurvivesKeyboardReopenButNotEditorChange() {
        val scope = VoiceRecoveryEditorScope()
        scope.remember(42L)
        assertTrue(scope.allows(42L))
        assertTrue(scope.allows(42L)) // repeated onStartInputView for the same editor
        assertFalse(scope.allows(43L))
        assertFalse(scope.allows(42L)) // a stale transcript cannot return to an older editor
    }

    @Test fun explicitClearRevokesTheOwner() {
        val scope = VoiceRecoveryEditorScope()
        scope.remember(7L)
        scope.clear()
        assertFalse(scope.allows(7L))
    }
}
