// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.snippets

import android.app.Activity
import android.graphics.RectF
import androidx.recyclerview.widget.RecyclerView
import android.view.View
import android.widget.FrameLayout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ClipboardSceneHostTest {
    @Test fun expandedSceneOccludesTheEntireUnderlyingViewport() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val scene = ClipboardSceneHost(activity)
        scene.fullWorkspace = true
        scene.measure(View.MeasureSpec.makeMeasureSpec(360,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(420,View.MeasureSpec.EXACTLY))
        scene.layout(0,0,360,420)
        val bounds=RectF()
        scene.occlusionPath.computeBounds(bounds,true)
        assertEquals(RectF(0f,0f,360f,420f),bounds)
        assertTrue(scene.interactionReady())
        scene.layout(0,0,360,260)
        scene.occlusionPath.computeBounds(bounds,true)
        assertEquals(RectF(0f,0f,360f,260f),bounds)
    }
    @Test fun expandedAppPickerLeavesMostOfItsHeightForList() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val p=SnippetScenePalette(activity,true)
        val apps=(1..20).associate { "test.app$it" to "Application $it" }
        val picker=SnippetAppPicker(p,apps,null,mutableSetOf(),false,{}, { true })
        picker.measure(View.MeasureSpec.makeMeasureSpec(p.dp(360),View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(p.dp(360),View.MeasureSpec.EXACTLY))
        picker.layout(0,0,p.dp(360),p.dp(360))
        val list=(0 until picker.childCount).map { picker.getChildAt(it) }.filterIsInstance<RecyclerView>().single()
        assertTrue("at least five complete app rows",list.measuredHeight >= p.dp(43)*5)
        assertEquals(20,list.adapter?.itemCount)
    }
    @Test fun appFilterPreservesExplicitTargets() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val palette = SnippetScenePalette(activity,true)
        val selected = mutableSetOf("com.anthropic.claude")
        val apps = mapOf("com.anthropic.claude" to "Claude",
            "example.clock" to "Clock", "example.other" to "Other")
        val picker = SnippetAppPicker(palette,apps,null,selected,false,{}, { true })
        val searchRow = picker.getChildAt(0) as android.widget.LinearLayout
        val input = searchRow.getChildAt(1) as android.widget.EditText
        val list = (0 until picker.childCount).map { picker.getChildAt(it) }
            .filterIsInstance<RecyclerView>().single()
        assertEquals(3,list.adapter?.itemCount)
        input.setText("cl")
        assertEquals(2,list.adapter?.itemCount)
        input.setText("other")
        assertEquals(1,list.adapter?.itemCount)
        assertEquals(setOf("com.anthropic.claude"),selected)
        assertEquals(View.VISIBLE,picker.getChildAt(1).visibility)
        input.setText("")
        assertEquals(3,list.adapter?.itemCount)
    }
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
