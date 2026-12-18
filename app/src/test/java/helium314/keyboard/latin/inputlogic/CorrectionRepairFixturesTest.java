// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.inputlogic;

import org.junit.Test;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import static org.junit.Assert.*;

public class CorrectionRepairFixturesTest {
    @Test public void canonicalRepairFamiliesPreserveExactPairsAndDeadlines() throws Exception {
        File root = new File(System.getProperty("user.dir")).getAbsoluteFile();
        File fixture = null;
        for (int i = 0; root != null && i < 8; i++, root = root.getParentFile()) {
            File candidate = new File(root, "docs/br-brain-2026-12-17/repair-cases.tsv");
            if (candidate.isFile()) { fixture = candidate; break; }
        }
        assertNotNull("Canonical repair fixture is required", fixture);
        var lines = Files.readAllLines(fixture.toPath(), StandardCharsets.UTF_8);
        assertEquals("id\tgroup\tleft\ttarget\trival\tother_left\tliteral", lines.get(0));
        int count = 0;
        var ids = new java.util.HashSet<String>();
        for (int i = 1; i < lines.size(); i++) {
            if (lines.get(i).isEmpty()) continue;
            String[] row = lines.get(i).split("\\t", -1);
            assertEquals(7, row.length);
            assertTrue(ids.add(row[0]));
            var editor = new Object();
            var connection = new Object();
            var policy = new CorrectionRejectionPolicy();
            policy.reject(row[3], row[4], editor, connection, 0);
            assertTrue(row[0], policy.matches(row[3], row[4], editor, connection, 5000));
            assertTrue(row[0], policy.matches(row[3], row[4], editor, connection, 15000));
            assertFalse(row[0], policy.matches(row[4], row[3], editor, connection, 16000));
            assertEquals(row[0], row[3].equals(row[6]), policy.matches(row[6], row[4], editor, connection, 17000));
            assertFalse(row[0], policy.matches(row[3], row[4], editor, connection, 30000));
            count++;
        }
        assertEquals(60, count);
    }
}
