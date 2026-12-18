// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.inputlogic;

import org.junit.Test;
import static org.junit.Assert.*;

public class CorrectionRejectionPolicyTest {
    @Test public void repeatedPairsSurviveUntilTheirOwnDeadline() {
        var policy = new CorrectionRejectionPolicy();
        var editor = new Object();
        var connection = new Object();
        policy.reject("fir", "for", editor, connection, 0);
        policy.reject("kal", "call", editor, connection, 2000);
        assertTrue(policy.matches("fir", "for", editor, connection, 5000));
        assertTrue(policy.matches("fir", "for", editor, connection, 15000));
        policy.reject("fir", "for", editor, connection, 16000);
        assertFalse(policy.matches("for", "fir", editor, connection, 17000));
        assertFalse(policy.matches("fir", "for", editor, connection, 30000));
        assertTrue(policy.matches("kal", "call", editor, connection, 31999));
        assertFalse(policy.matches("kal", "call", editor, connection, 32000));
        assertFalse(policy.hasReceipt());
    }

    @Test public void exactIdentityAndClockBoundaries() {
        var policy = new CorrectionRejectionPolicy();
        var editor = new Object();
        var connection = new Object();
        policy.reject("Teh", "The", editor, connection, 100);
        assertFalse(policy.matches("teh", "the", editor, connection, 101));
        assertFalse(policy.matches("Teh", "The", new Object(), connection, 102));
        assertFalse(policy.matches("Teh", "The", editor, connection, 103));
        policy.reject("Teh", "The", editor, connection, 100);
        assertFalse(policy.matches("Teh", "The", editor, connection, 99));
    }

    @Test public void verifiedAcceptanceReleasesOnlyItsPair() {
        var policy = new CorrectionRejectionPolicy();
        var editor = new Object();
        var connection = new Object();
        policy.reject("fir", "for", editor, connection, 0);
        policy.reject("kal", "call", editor, connection, 2000);
        policy.accept("fir", "for", editor, connection, 5000);
        assertFalse(policy.matches("fir", "for", editor, connection, 6000));
        assertTrue(policy.matches("kal", "call", editor, connection, 6000));
    }

    @Test public void boundedReceiptsEvictOldest() {
        var policy = new CorrectionRejectionPolicy();
        var editor = new Object();
        var connection = new Object();
        for (int i = 0; i < 5; i++) policy.reject("a" + i, "b" + i, editor, connection, 100 + i);
        assertEquals(4, policy.receiptCount());
        assertFalse(policy.matches("a0", "b0", editor, connection, 200));
        for (int i = 1; i < 5; i++) assertTrue(policy.matches("a" + i, "b" + i, editor, connection, 200));
        policy.clear();
        assertFalse(policy.hasReceipt());
    }
}
