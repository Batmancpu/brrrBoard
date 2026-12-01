// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ElfLoadAlignmentDiagnosticsTest {
    private fun syntheticArm64Elf(loadAlignment: Long): File {
        val bytes = ByteArray(64 + 56)
        val elf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        elf.put(0, 0x7f.toByte())
        elf.put(1, 'E'.code.toByte())
        elf.put(2, 'L'.code.toByte())
        elf.put(3, 'F'.code.toByte())
        elf.put(4, 2) // ELF64
        elf.put(5, 1) // little endian
        elf.put(6, 1)
        elf.putShort(18, 183.toShort()) // EM_AARCH64
        elf.putLong(32, 64L) // program header table
        elf.putShort(52, 64.toShort())
        elf.putShort(54, 56.toShort())
        elf.putShort(56, 1.toShort())
        elf.putInt(64, 1) // PT_LOAD
        elf.putLong(64 + 48, loadAlignment)
        return File.createTempFile("brr-elf-test-", ".so").apply { writeBytes(bytes) }
    }

    @Test fun reportsPageCompatibilityWithoutRejectingTheLibrary() {
        val aligned = syntheticArm64Elf(16_384L)
        val legacy = syntheticArm64Elf(4096L)
        try {
            val alignedSnapshot = ElfLoadAlignmentDiagnostics.inspect(aligned, 16_384L)
            assertTrue(alignedSnapshot.valid)
            assertEquals(64, alignedSnapshot.classBits)
            assertEquals(183, alignedSnapshot.machine)
            assertEquals(1, alignedSnapshot.loadSegments)
            assertEquals(16_384L, alignedSnapshot.minimumLoadAlignment)
            assertEquals(true, alignedSnapshot.pageSizeCompatible)

            val legacySnapshot = ElfLoadAlignmentDiagnostics.inspect(legacy, 16_384L)
            assertTrue(legacySnapshot.valid)
            assertFalse(legacySnapshot.pageSizeCompatible!!)
            assertTrue(legacySnapshot.diagnosticLine().contains("elf_page_size_compatible=false"))
            assertTrue(ElfLoadAlignmentDiagnostics.inspect(legacy, 4096L).pageSizeCompatible!!)
        } finally {
            aligned.delete()
            legacy.delete()
        }
    }
}
