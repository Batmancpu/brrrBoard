package helium314.keyboard.latin

import org.junit.Assert.*
import org.junit.Test

class FridayMicLeaseTest {
    @Test fun unresolvedHandoverBlocksRecording() {
        assertTrue(FridayMicLease.rejectsCapture(FridayMicLease.BUSY))
        assertFalse(FridayMicLease.rejectsCapture(FridayMicLease.NO_PEER))
        assertTrue(FridayMicLease.rejectsCapture(FridayMicLease.DENIED))
        assertTrue(FridayMicLease.rejectsCapture(FridayMicLease.TIMED_OUT))
        assertTrue(FridayMicLease.rejectsCapture(999))
        assertFalse(FridayMicLease.rejectsCapture(FridayMicLease.ACK))
    }
    @Test fun wireContractMatchesFriday() {
        assertEquals("com.mangoloads.siri.MIC_BEGIN", FridayMicLease.BEGIN)
        assertEquals("com.mangoloads.siri.MIC_RENEW", FridayMicLease.RENEW)
        assertEquals("com.mangoloads.siri.MIC_END", FridayMicLease.END)
        assertEquals(210, FridayMicLease.ACK)
        assertEquals(211, FridayMicLease.BUSY)
        assertEquals(212, FridayMicLease.DENIED)
        assertTrue(FridayMicLease.HEARTBEAT_MS < 8_000L)
    }
}
