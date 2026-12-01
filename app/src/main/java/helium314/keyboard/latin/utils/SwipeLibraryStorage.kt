// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import java.io.File
import java.io.IOException

/** Android may deny hard links to read-only app code. Publish independent,
 * verified read-only copies using a temporary file in the destination directory. */
internal object SwipeLibraryStorage {
    private const val MAX_BYTES = 8 * 1024 * 1024L

    @JvmStatic
    @Throws(IOException::class)
    fun copyVerified(source: File, destination: File, expectedChecksum: String) {
        if (expectedChecksum.isBlank() || !source.isFile || source.length() !in 1..MAX_BYTES ||
            ChecksumCalculator.checksum(source) != expectedChecksum) throw IOException("Unapproved swipe backup source")
        val parent = destination.parentFile ?: throw IOException("Swipe backup directory unavailable")
        val temp = File.createTempFile("gesture-copy-", ".tmp", parent)
        try {
            source.inputStream().use { input ->
                temp.outputStream().use { output ->
                    // Set permissions before writing dynamic code, using the already open FD.
                    if (!temp.setReadOnly()) throw IOException("Cannot protect swipe backup")
                    val buffer = ByteArray(8192)
                    var total = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        total += n
                        if (total > MAX_BYTES) throw IOException("Swipe backup exceeds limit")
                        output.write(buffer, 0, n)
                    }
                    output.fd.sync()
                }
            }
            if (ChecksumCalculator.checksum(temp) != expectedChecksum)
                throw IOException("Swipe backup checksum changed")
            if (!temp.renameTo(destination)) throw IOException("Cannot publish swipe backup")
        } finally {
            temp.delete()
        }
    }
}
