// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import org.junit.Assert.*
import org.junit.Test

class DiagnosticDocumentWriterTest {
    @Test fun writesExactUtf8AndRejectsMissingProvider() {
        val output = ByteArrayOutputStream()
        val text = "Synthetic 🙂\nEND BRRBOARD REPORT\n"
        assertTrue(DiagnosticDocumentWriter.write(text, { output }, {}))
        assertArrayEquals(text.toByteArray(Charsets.UTF_8), output.toByteArray())
        assertFalse(DiagnosticDocumentWriter.write(text, { null }, {}))
    }

    @Test fun writeFlushAndCloseFailuresPropagate() {
        for (failure in listOf("write", "flush", "close")) {
            val output = object : OutputStream() {
                override fun write(value: Int) { if (failure == "write") throw IOException() }
                override fun flush() { if (failure == "flush") throw IOException() }
                override fun close() { if (failure == "close") throw IOException() }
            }
            try {
                DiagnosticDocumentWriter.write("synthetic", { output }, {})
                fail("Expected $failure failure")
            } catch (_: IOException) { }
        }
    }

    @Test fun cancellationClosesTheStream() {
        var closed = false
        val output = object : ByteArrayOutputStream() {
            override fun close() { closed = true; super.close() }
        }
        var checks = 0
        try {
            DiagnosticDocumentWriter.write("synthetic", { output }, {
                if (++checks == 2) throw IllegalStateException()
            })
            fail("Expected cancellation")
        } catch (_: IllegalStateException) { }
        assertTrue(closed)
        var opened = false
        try {
            DiagnosticDocumentWriter.write("synthetic", { opened = true; output }, { throw IllegalStateException() })
            fail("Expected cancellation before opening")
        } catch (_: IllegalStateException) { }
        assertFalse(opened)
    }
}
