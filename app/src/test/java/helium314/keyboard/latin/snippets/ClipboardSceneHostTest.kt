// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.snippets

import android.app.Activity
import android.view.View
import android.widget.FrameLayout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ClipboardSceneHostTest {
    @Test fun navigationReusesOneHostAndReplacesOldHitTargets() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val parent = FrameLayout(activity)
        activity.setContentView(parent)
        val scene = ClipboardSceneHost(activity)
        parent.addView(scene)
        val glass = View(activity)
        scene.addView(glass)
        val menu = View(activity)
        scene.showPage(menu)
        val appPicker = View(activity)
        scene.showPage(appPicker)
        assertSame(parent,scene.parent)
        assertSame(scene,glass.parent)
        assertNull(menu.parent)
        assertSame(scene,appPicker.parent)
        assertEquals(2,scene.childCount)
        val editor = View(activity)
        scene.showPage(editor, true)
        assertNull(appPicker.parent)
        assertSame(scene,editor.parent)
        assertEquals(2,scene.childCount)
        var closed = false
        scene.closeAnimated { closed = true }
        assertTrue(closed) // No anchor, no animation.
        scene.cancelMotion()
        parent.removeView(scene)
        assertNull(scene.parent)
    }
}
