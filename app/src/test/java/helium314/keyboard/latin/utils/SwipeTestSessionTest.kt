// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.content.Context
import android.os.UserManager
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class SwipeTestSessionTest {
    @Test fun recordsOnlyMarkedTryoutAndBoundsAndDiscardsSession() {
        val ctx = RuntimeEnvironment.getApplication()
        val userManager = ctx.getSystemService(Context.USER_SERVICE) as UserManager
        shadowOf(userManager).setUserUnlocked(true)
        SwipeTestSession.discard()
        try {
            assertTrue(SwipeTestSession.start(ctx))
            SwipeTestSession.setTestEditor(ctx, EditorInfo().apply {
                packageName = "external.example"
                privateImeOptions = ctx.packageName + "." + SwipeTestSession.EDITOR_MARKER
            })
            SwipeTestSession.keyboardEvent("external_event_should_not_record", "")
            assertFalse(SwipeTestSession.report().contains("external_event_should_not_record"))
            SwipeTestSession.setTestEditor(ctx, EditorInfo().apply {
                packageName = ctx.packageName
                privateImeOptions = ctx.packageName + "." + SwipeTestSession.EDITOR_MARKER
            })
            SwipeTestSession.keyboardEvent("tryout_event", "moves=2")
            assertTrue(SwipeTestSession.report().contains("tryout_event moves=2"))
            repeat(350) { SwipeTestSession.event("technical_test", "index=$it") }
            assertTrue(SwipeTestSession.flush())
            SwipeTestSession.stop()
            assertFalse(SwipeTestSession.active.value)
            assertTrue(SwipeTestSession.report().contains("dropped_events="))
            assertTrue(SwipeTestSession.report().contains("test_stopped"))
        } finally {
            SwipeTestSession.discard()
        }
        assertTrue(SwipeTestSession.report().contains("No swipe test session"))
    }
}
