// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;

/** Strict APK ZIP structure checks before reading any selected model entries. */
final class ArchiveSafety {
    private ArchiveSafety() {}
    private static int u16(byte[] b, int p) { return (b[p] & 255) | ((b[p + 1] & 255) << 8); }
    private static long u32(byte[] b, int p) {
        return (u16(b, p) & 0xffffL) | ((long) u16(b, p + 2) << 16);
    }
    private static void require(boolean valid) throws IOException {
        if (!valid) throw new IOException("Invalid APK archive structure");
    }
    static boolean safeName(String name) {
        if (name.isEmpty() || name.startsWith("/") || name.indexOf('\\') >= 0 ||
                name.indexOf('\0') >= 0) return false;
        String path = name.endsWith("/") ? name.substring(0, name.length() - 1) : name;
        for (String part : path.split("/", -1))
            if (part.isEmpty() || part.equals(".") || part.equals("..")) return false;
        return true;
    }

    static void validate(File file) throws IOException {
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            long length = in.length();
            require(length >= 22 && length <= 1_500_000_000L);
            int tailSize = (int) Math.min(length, 65557);
            byte[] tail = new byte[tailSize];
            in.seek(length - tailSize);
            in.readFully(tail);
            int end = -1;
            for (int i = tail.length - 22; i >= 0; i--) {
                if (u32(tail, i) == 0x06054b50L && i + 22 + u16(tail, i + 20) == tail.length) {
                    end = i; break;
                }
            }
            require(end >= 0 && u16(tail, end + 4) == 0 && u16(tail, end + 6) == 0);
            int count = u16(tail, end + 10);
            require(count > 0 && count < 65535 && count == u16(tail, end + 8));
            long centralSize = u32(tail, end + 12), central = u32(tail, end + 16);
            long endOffset = length - tailSize + end;
            require(centralSize <= 64L * 1024 * 1024 && central + centralSize == endOffset);
            HashSet<String> names = new HashSet<>();
            long pos = central;
            byte[] header = new byte[46], local = new byte[30];
            for (int i = 0; i < count; i++) {
                require(pos + 46 <= endOffset);
                in.seek(pos); in.readFully(header);
                require(u32(header, 0) == 0x02014b50L);
                int flags = u16(header, 8), method = u16(header, 10);
                int nameSize = u16(header, 28), extra = u16(header, 30), comment = u16(header, 32);
                long compressed = u32(header, 20), size = u32(header, 24), offset = u32(header, 42);
                require((flags & 1) == 0 && (method == 0 || method == 8) &&
                        compressed != 0xffffffffL && size != 0xffffffffL && offset != 0xffffffffL);
                require(nameSize > 0 && nameSize <= 4096 && pos + 46 + nameSize + extra + comment <= endOffset);
                byte[] raw = new byte[nameSize];
                in.readFully(raw);
                String name;
                try { name = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(raw)).toString(); }
                catch (CharacterCodingException error) { throw new IOException("Invalid ZIP name", error); }
                require(safeName(name) && names.add(name));
                int type = (int) (u32(header, 38) >>> 16) & 0xf000;
                require(type == 0 || type == (name.endsWith("/") ? 0x4000 : 0x8000));
                require(offset + 30 <= central);
                in.seek(offset); in.readFully(local);
                require(u32(local, 0) == 0x04034b50L && u16(local, 26) == nameSize &&
                        u16(local, 8) == method && (u16(local, 6) & 1) == 0);
                byte[] localName = new byte[nameSize];
                in.readFully(localName);
                require(Arrays.equals(raw, localName) &&
                        offset + 30 + nameSize + u16(local, 28) + compressed <= central);
                pos += 46L + nameSize + extra + comment;
            }
            require(pos == endOffset);
        }
    }
}
