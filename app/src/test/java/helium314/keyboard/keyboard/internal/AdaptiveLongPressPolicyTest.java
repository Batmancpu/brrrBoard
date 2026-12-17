package helium314.keyboard.keyboard.internal;
import org.junit.Test;
import static org.junit.Assert.*;
public class AdaptiveLongPressPolicyTest {
    @Test public void boundsHysteresisAndExplicitOverride() {
        AdaptiveLongPressPolicy p = new AdaptiveLongPressPolicy();
        for (int i=0;i<7;i++) p.observe(true);
        assertEquals(300,p.timeout(300,true));
        p.observe(true);
        assertEquals(285,p.timeout(300,true));
        for(int i=0;i<100;i++) p.observe(true);
        assertEquals(255,p.timeout(300,true));
        assertEquals(300,p.timeout(300,false));
        for(int i=0;i<100;i++) p.observe(false);
        assertEquals(345,p.timeout(300,true));
        p.clear(); assertEquals(300,p.timeout(300,true));
    }
    @Test public void previewCadenceDoesNotActivateOnSingleTapOrAfterPause() {
        PreviewCadence c=new PreviewCadence();
        assertFalse(c.onPress(100)); assertFalse(c.onPress(180)); assertFalse(c.onPress(260));
        assertTrue(c.onPress(340)); assertFalse(c.onPress(600));
        c.clear(); assertFalse(c.onPress(680));
    }
}
