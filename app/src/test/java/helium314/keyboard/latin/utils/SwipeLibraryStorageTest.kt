// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeLibraryStorageTest {
    @Test fun copiesReadOnlyLibraryAndReplacesPreviousCopyWithoutHardLinks() {
        val dir = java.nio.file.Files.createTempDirectory("swipe-storage-test").toFile()
        try {
            val source = File(dir, "source.so").apply { writeText("approved"); setReadOnly() }
            val dest = File(dir, "recovery.so").apply { writeText("old"); setReadOnly() }
            val hash = ChecksumCalculator.checksum(source)!!
            SwipeLibraryStorage.copyVerified(source, dest, hash)
            assertEquals(hash, ChecksumCalculator.checksum(dest))
            assertTrue(source.delete())
            assertEquals(hash, ChecksumCalculator.checksum(dest))
        } finally { dir.deleteRecursively() }
    }

    @Test fun rejectsUnapprovedCopyWithoutChangingExistingBackup() {
        val dir = java.nio.file.Files.createTempDirectory("swipe-storage-test").toFile()
        try {
            val source = File(dir, "source.so").apply { writeText("candidate") }
            val dest = File(dir, "recovery.so").apply { writeText("approved") }
            val original = ChecksumCalculator.checksum(dest)
            assertTrue(runCatching { SwipeLibraryStorage.copyVerified(source, dest, "wrong") }.exceptionOrNull() is IOException)
            assertEquals(original, ChecksumCalculator.checksum(dest))
        } finally { dir.deleteRecursively() }
    }
}
