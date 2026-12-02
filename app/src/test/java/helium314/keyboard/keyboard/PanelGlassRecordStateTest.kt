// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelGlassRecordStateTest {
    @Test fun clipboardAndEmojiUseContinuousLowerSamplingOnly() {
        assertTrue(PanelGlassSamplingPolicy.continuousLowerSource(helium314.keyboard.latin.R.id.clipboard_list))
        assertTrue(PanelGlassSamplingPolicy.continuousLowerSource(helium314.keyboard.latin.R.id.emoji_pager))
        assertFalse(PanelGlassSamplingPolicy.continuousLowerSource(helium314.keyboard.latin.R.id.access_point_scroll))
        assertFalse(PanelGlassSamplingPolicy.continuousLowerSource(android.view.View.NO_ID))
    }

    @Test fun sharedEmojiGeometryUsesOneContinuousOutputAndRejectsMismatchedBounds() {
        fun height(footerX: Int = 10, footerY: Int = 260, footerWidth: Int = 600) =
            PanelGlassSamplingPolicy.sharedHeight(10, 100, 600, 160,
                footerX, footerY, footerWidth, 120, 8)
        org.junit.Assert.assertEquals(280, height())
        org.junit.Assert.assertEquals(283, height(footerY = 263))
        org.junit.Assert.assertEquals(0, height(footerX = 11))
        org.junit.Assert.assertEquals(0, height(footerWidth = 599))
        org.junit.Assert.assertEquals(0, height(footerY = 259))
        org.junit.Assert.assertEquals(0, height(footerY = 269))
    }
    @Test fun adjoiningEmojiSlicesUseUnwarpedSamplesAndFullBlurNeighborhood() {
        assertFalse(PanelGlassSamplingPolicy.useLocalLens(35, continuousEmoji = true))
        assertTrue(PanelGlassSamplingPolicy.useLocalLens(35, continuousEmoji = false))
        assertFalse(PanelGlassSamplingPolicy.useLocalLens(31, continuousEmoji = false))
        // 18dp at 3x density: both slices sample 3 radii on either side.
        org.junit.Assert.assertEquals(162, PanelGlassSamplingPolicy.bleedPx(true, 54f, true))
        org.junit.Assert.assertEquals(81, PanelGlassSamplingPolicy.bleedPx(true, 54f, false))
        org.junit.Assert.assertEquals(0, PanelGlassSamplingPolicy.bleedPx(false, 54f, true))
    }
    @Test fun unchangedConfigurationDoesNotDirtyAValidRecording() {
        val state = PanelGlassRecordState()
        state.recordingCompleted()
        assertFalse(state.configurationChanged(false,false,false))
        assertFalse(state.needsRecording(true))
        assertTrue(state.configurationChanged(true,false,false))
        assertTrue(state.needsRecording(true))
        state.recordingCompleted()
        assertTrue(state.configurationChanged(false,true,false))
        assertTrue(state.needsRecording(true))
        state.recordingCompleted()
        assertTrue(state.configurationChanged(false,false,true))
        assertTrue(state.needsRecording(true))
    }
    @Test fun repeatedInvalidationsShareOneFrameButKeepContentDirty() {
        val state = PanelGlassRecordState()
        state.recordingCompleted()
        state.invalidate()
        assertTrue(state.requestFrame())
        state.invalidate()
        assertFalse(state.requestFrame())
        assertTrue(state.needsRecording(true))
        state.frameStarted()
        state.recordingCompleted()
        assertFalse(state.needsRecording(true))
        assertTrue(state.requestFrame())
    }
    @Test fun hiddenSurfaceCancelsScheduledFrameAndMustRecordOnReturn() {
        val state = PanelGlassRecordState()
        state.recordingCompleted()
        assertTrue(state.requestFrame())
        // The view drops its display list, marks it dirty and clears the callback.
        state.invalidate()
        state.frameStarted()
        assertTrue(state.needsRecording(hasDisplayList = false))
        assertTrue(state.requestFrame())
        state.frameStarted()
        state.recordingCompleted()
        assertFalse(state.needsRecording(hasDisplayList = true))
    }
    @Test fun unchangedFramesReuseTheRecordingButInvalidationsRefreshIt() {
        val state = PanelGlassRecordState()
        assertTrue(state.needsRecording(hasDisplayList = false))
        state.recordingCompleted()
        assertFalse(state.needsRecording(hasDisplayList = true))

        state.invalidate()
        assertTrue(state.needsRecording(hasDisplayList = true))
        state.recordingCompleted()
        assertTrue(state.needsRecording(hasDisplayList = false))
    }
}
