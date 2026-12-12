package helium314.keyboard.latin.voice;

import org.junit.Test;
import static org.junit.Assert.*;

public class VoiceRetentionPolicyTest {
    @Test public void repeatedAndRareConvergeAndRecover() {
        int value = VoiceRetentionPolicy.update(0, 60_000);
        value = VoiceRetentionPolicy.update(value, 90_000);
        assertEquals(150_000, VoiceRetentionPolicy.timeout(value, false, false, false));
        for (int i = 0; i < 4; i++) value = VoiceRetentionPolicy.update(value, 300_000);
        assertEquals(20_000, VoiceRetentionPolicy.timeout(value, false, false, false));
        assertEquals(value, VoiceRetentionPolicy.update(value, -1));
        assertEquals(value, VoiceRetentionPolicy.update(value, 86_400_000));
    }
    @Test public void safetyOverridesAndActiveLease() {
        assertEquals(90_000, VoiceRetentionPolicy.timeout(0, false, false, false));
        assertEquals(20_000, VoiceRetentionPolicy.timeout(8, true, false, false));
        assertEquals(20_000, VoiceRetentionPolicy.timeout(8, false, true, false));
        assertEquals(0, VoiceRetentionPolicy.timeout(8, false, false, true));
        assertFalse(VoiceRetentionPolicy.shouldRelease(1, true, 500_000, 0));
        assertTrue(VoiceRetentionPolicy.shouldRelease(0, true, 0, 150_000));
        assertFalse(VoiceRetentionPolicy.shouldRelease(0, false, 19_999, 20_000));
        assertTrue(VoiceRetentionPolicy.shouldRelease(0, false, 20_000, 20_000));
    }
}
