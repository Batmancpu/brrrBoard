// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import java.io.OutputStream

/** Writes the canonical snapshot. A failed flush or close remains a failure. */
internal object DiagnosticDocumentWriter {
    fun write(text: String, open: () -> OutputStream?, checkActive: () -> Unit): Boolean {
        checkActive()
        val bytes = text.toByteArray(Charsets.UTF_8)
        val output = open() ?: return false
        output.use {
            var offset = 0
            while (offset < bytes.size) {
                checkActive()
                val count = minOf(8192, bytes.size - offset)
                it.write(bytes, offset, count)
                offset += count
            }
            checkActive()
            it.flush()
        }
        return true
    }
}
