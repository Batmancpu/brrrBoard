// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice;

import org.junit.Test;
import java.io.File;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import static org.junit.Assert.*;

public class ArchiveSafetyTest {
    @Test public void rejectsUnsafeNames() {
        for (String name : new String[]{"../x", "/x", "a/../x", "a//x", "a\\b", "./x", ""})
            assertFalse(name, ArchiveSafety.safeName(name));
        assertTrue(ArchiveSafety.safeName("assets/voice/model.onnx"));
        assertTrue(ArchiveSafety.safeName("assets/"));
    }

    @Test public void rejectsSymlinkAttributesAndMismatchedLocalName() throws Exception {
        File file = File.createTempFile("archive-safety", ".apk");
        try {
            try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(file))) {
                out.putNextEntry(new ZipEntry("assets/model"));
                out.write(new byte[]{1, 2, 3}); out.closeEntry();
            }
            ArchiveSafety.validate(file);
            try (RandomAccessFile io = new RandomAccessFile(file, "rw")) {
                byte[] all = new byte[(int) io.length()]; io.readFully(all);
                int central = -1;
                for (int i = 0; i < all.length - 4; i++)
                    if (all[i] == 0x50 && all[i+1] == 0x4b && all[i+2] == 1 && all[i+3] == 2) { central = i; break; }
                assertTrue(central > 0);
                io.seek(central + 40); io.write(0); io.write(0xa0); // Unix symlink mode.
                try { ArchiveSafety.validate(file); fail("Accepted symlink"); }
                catch (java.io.IOException expected) { }
                io.seek(central + 40); io.write(0); io.write(0);
                io.seek(30); io.write('X');
                try { ArchiveSafety.validate(file); fail("Accepted mismatched local name"); }
                catch (java.io.IOException expected) { }
            }
        } finally { assertTrue(file.delete()); }
    }
}
