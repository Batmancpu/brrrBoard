package helium314.keyboard.latin

import org.junit.Assert.*
import org.junit.Test

class ScreenshotCaptureWindowTest {
    @Test fun safRequiresPriorBaselineAndOriginalCaptureName() {
        val captured = ScreenshotCaptureWindow.namedCaptureTime("Screenshot_20261202-160812.png")!!
        assertEquals(captured,ScreenshotCaptureWindow.namedCaptureTime("Screenshot_2026-12-02-16-08-12-123_app.png"))
        assertNull(ScreenshotCaptureWindow.namedCaptureTime("Screenshot_2026-02-30-16-08-12.png"))
        assertNull(ScreenshotCaptureWindow.namedCaptureTime("old-image.png"))
        val name = "Screenshot_20261202-160812.png"
        val now = captured + 2000
        assertEquals(captured,ScreenshotCaptureWindow.admitsSafFallback(name,true,captured-1000,captured+1000,captured-2000,now))
        assertNull(ScreenshotCaptureWindow.admitsSafFallback(name,false,captured-1000,captured+1000,captured-2000,now))
        assertNull(ScreenshotCaptureWindow.admitsSafFallback(name,true,0,captured+1000,captured-2000,now))
        assertNull(ScreenshotCaptureWindow.admitsSafFallback(name,true,captured+1,captured+1000,captured-2000,now))
        assertNull(ScreenshotCaptureWindow.admitsSafFallback(name,true,captured-1000,captured+1000,captured+1,now))
    }
    @Test fun onlyCaptureInsideObservedWindowIsAdmitted() {
        assertTrue(ScreenshotCaptureWindow.admits(1001,1000,2000))
        assertFalse(ScreenshotCaptureWindow.admits(999,1000,2000))
        assertFalse(ScreenshotCaptureWindow.admits(0,1000,2000))
        assertFalse(ScreenshotCaptureWindow.admits(1001,0,2000))
        assertFalse(ScreenshotCaptureWindow.admits(2001,1000,2000))
        assertFalse(ScreenshotCaptureWindow.admits(1001,1000,301002))
    }
}
