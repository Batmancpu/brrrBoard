// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.view.View
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class TransitionDiagnosticsTest {
    @Test fun copyProducesOneSafePlainTextClipAndDoesNotReadViewText() {
        val ctx = Robolectric.buildActivity(Activity::class.java).setup().get()
        val root = android.widget.FrameLayout(ctx)
        val text = android.widget.EditText(ctx).apply {
            id = helium314.keyboard.latin.R.id.emoji_search_bar_container
            setText("DO_NOT_EXPORT_PRIVATE_TEXT")
            contentDescription = "DO_NOT_EXPORT_DESCRIPTION"
        }
        root.addView(text)
        TransitionDiagnostics.begin(TransitionDiagnostics.Event.ENTER_SEARCH)
        TransitionDiagnostics.measure()
        TransitionDiagnostics.frame(root)
        val trace = TransitionDiagnostics.traceText()
        assertTrue(trace.contains("draw=1"))
        assertTrue(trace.contains("measure=1"))
        assertFalse(trace.contains("DO_NOT_EXPORT"))
        assertTrue(SafeDiagnosticCopy.copy(ctx, CoroutineScope(Dispatchers.Unconfined), TransitionDiagnostics.reportText(ctx)))
        val clip = (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip!!
        assertEquals(1, clip.itemCount)
        assertTrue(clip.description.hasMimeType("text/plain"))
        assertFalse(clip.description.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true)
        val report = clip.getItemAt(0).text.toString()
        assertTrue(report.contains("brrBoard diagnostic report v4"))
        assertTrue(report.contains("rolling performance day (main-process aggregates)"))
        assertTrue(report.contains("recent transitions"))
        assertTrue(report.contains("blur capability and renderer"))
        assertTrue(report.contains("spellchecker (content-free counters)"))
        assertTrue(report.contains("safe crash and configuration"))
        assertFalse(report.contains("DO_NOT_EXPORT"))
    }
    @Test fun clipboardAndRetargetReasonsAreContentFree() {
        TransitionDiagnostics.begin(TransitionDiagnostics.Event.ENTER_CLIPBOARD)
        TransitionDiagnostics.event(TransitionDiagnostics.Event.MORPH_INTERRUPTED)
        TransitionDiagnostics.event(TransitionDiagnostics.Event.MORPH_GEOMETRY_RETARGET)
        TransitionDiagnostics.event(TransitionDiagnostics.Event.MORPH_BUDGET_FALLBACK)
        val trace = TransitionDiagnostics.traceText()
        assertTrue(trace.contains("ENTER_CLIPBOARD"))
        assertTrue(trace.contains("MORPH_INTERRUPTED"))
        assertTrue(trace.contains("MORPH_GEOMETRY_RETARGET"))
        assertTrue(trace.contains("MORPH_BUDGET_FALLBACK"))
    }
    @Test fun traceIsBoundedAndDoesNotRunOnOrdinaryTypingForever() {
        repeat(150) {
            TransitionDiagnostics.begin(TransitionDiagnostics.Event.ENTER_BROWSE)
            TransitionDiagnostics.event(TransitionDiagnostics.Event.PANEL_COMMITTED)
        }
        assertTrue(TransitionDiagnostics.traceText().lines().size <= 96)
    }
}
