package helium314.keyboard.latin.utils;

import org.junit.Test;
import static org.junit.Assert.*;

public class PerformanceWindowTest {
    @Test public void rollingWindowAndClockChanges() {
        assertTrue(PerformanceWindow.inWindow(77, 100));
        assertFalse(PerformanceWindow.inWindow(76, 100));
        assertFalse(PerformanceWindow.inWindow(101, 100));
        assertTrue(PerformanceWindow.validInterval(60_000,60_000,120_000,8));
        assertFalse(PerformanceWindow.validInterval(90_000,60_000,1,8));
        assertFalse(PerformanceWindow.validInterval(60_000,60_000,-1,8));
    }
    @Test public void exactTotalAcrossBoundary() {
        long first = PerformanceWindow.apportioned(101,0,10,60);
        long second = PerformanceWindow.apportioned(101,10,50,60);
        assertEquals(101,first+second);
        assertEquals(0,PerformanceWindow.apportioned(100,-1,10,60));
    }
}
