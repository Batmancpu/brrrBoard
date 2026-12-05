// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.inputlogic;

import org.junit.Test;
import static org.junit.Assert.*;

public class PredictionRequestRecoveryTest {
    @Test public void staleWithoutReplacementRecoversButNeverLoops() {
        PredictionRequestRecovery p = new PredictionRequestRecovery();
        p.demand(4); p.started(4, 10); p.completed(4, 10);
        assertTrue(p.claimReplacement(4,4,10,11,false,true));
        p.started(4,12); p.completed(4,12);
        assertTrue(p.claimReplacement(4,4,12,13,false,true));
        p.started(4,14); p.completed(4,14);
        assertFalse(p.claimReplacement(4,4,14,15,false,true));
        p.demand(4);
        assertTrue(p.claimReplacement(4,4,14,15,false,true));
    }

    @Test public void newerWorkAndRealBoundariesWin() {
        PredictionRequestRecovery p = new PredictionRequestRecovery();
        p.demand(4); p.started(4, 12);
        p.completed(4,10);
        assertTrue(p.hasCurrent(4,12));
        assertFalse(p.claimReplacement(4,4,10,12,false,true));
        p.completed(4,12);
        assertFalse(p.claimReplacement(4,4,10,12,false,true));
        assertFalse(p.claimReplacement(4,4,12,13,true,true));
        assertFalse(p.claimReplacement(4,4,12,13,false,false));
        assertFalse(p.claimReplacement(4,5,12,13,false,true));
        p.demand(5); p.started(5,15);
        assertFalse(p.claimReplacement(4,5,12,15,false,true));
        assertTrue(p.hasCurrent(5,15));
    }
}
