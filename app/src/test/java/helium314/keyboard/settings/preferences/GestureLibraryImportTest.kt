// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureLibraryImportTest {
    private fun header(bits: Int, type: Int, machine: Int) = ByteArray(20).apply {
        this[0] = 0x7f
        this[1] = 'E'.code.toByte()
        this[2] = 'L'.code.toByte()
        this[3] = 'F'.code.toByte()
        this[4] = (bits / 32).toByte()
        this[5] = 1
        this[6] = 1
        this[16] = type.toByte()
        this[18] = machine.toByte()
    }.inputStream()

    @Test fun acceptsSharedLibrariesForTheRunningAbi() {
        validateElfHeader(header(64, 3, 183), "arm64-v8a")
        validateElfHeader(header(32, 3, 40), "armeabi-v7a")
        validateElfHeader(header(64, 3, 62), "x86_64")
        validateElfHeader(header(32, 3, 3), "x86")
    }

    @Test fun identifiesBitnessAndMachineSeparately() {
        val mismatchedClass = assertThrows(GestureImportException::class.java) {
            validateElfHeader(header(32, 3, 40), "arm64-v8a")
        }
        assertTrue(mismatchedClass.message.orEmpty().contains("32-bit"))
        val mismatchedMachine = assertThrows(GestureImportException::class.java) {
            validateElfHeader(header(64, 3, 62), "arm64-v8a")
        }
        assertTrue(mismatchedMachine.message.orEmpty().contains("different CPU"))
    }

    @Test fun rejectsTruncatedHeadersAndExecutables() {
        assertThrows(GestureImportException::class.java) {
            validateElfHeader(byteArrayOf(0x7f).inputStream(), "arm64-v8a")
        }
        assertThrows(GestureImportException::class.java) {
            validateElfHeader(header(64, 2, 183), "arm64-v8a")
        }
    }
}
