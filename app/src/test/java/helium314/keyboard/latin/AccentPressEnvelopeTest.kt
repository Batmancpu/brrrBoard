package helium314.keyboard.latin
import org.junit.Assert.*
import org.junit.Test
class AccentPressEnvelopeTest {
    @Test fun fastTapRetainsVisibleLightThenSettles() {
        val motion=AccentPressEnvelope()
        motion.event(true,100L,true)
        motion.event(false,105L,true)
        assertTrue(motion.amount>=.22f)
        for(t in 113L..900L step 8L)motion.advance(t)
        assertEquals(0f,motion.amount,0f)
    }
    @Test fun frameRatesAgree() {
        val a=AccentPressEnvelope();val b=AccentPressEnvelope()
        a.event(true,100L,true);b.event(true,100L,true)
        for(t in 116L..260L step 16L)a.advance(t)
        for(t in 108L..260L step 8L)b.advance(t)
        assertEquals(a.amount,b.amount,.012f)
        a.event(false,260L,true);b.event(false,260L,true)
        for(t in 276L..420L step 16L)a.advance(t)
        for(t in 268L..420L step 8L)b.advance(t)
        assertEquals(a.amount,b.amount,.012f)
    }
    @Test fun reducedMotionAndResetAreImmediate() {
        val m=AccentPressEnvelope();m.event(true,100L,false);assertEquals(1f,m.amount,0f)
        m.event(false,105L,false);assertEquals(0f,m.amount,0f)
        m.event(true,110L,true);m.clear();assertEquals(0f,m.amount,0f)
    }
}
