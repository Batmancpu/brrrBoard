// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Bounded, content-free ELF metadata for diagnosing imported native libraries. */
internal data class ElfLoadAlignmentSnapshot(
    val classBits: Int?,
    val machine: Int?,
    val loadSegments: Int,
    val minimumLoadAlignment: Long?,
    val pageSize: Long,
    val valid: Boolean,
) {
    val pageSizeCompatible: Boolean?
        get() = when {
            !valid -> null
            pageSize <= 4096L -> true
            minimumLoadAlignment == null -> false
            else -> minimumLoadAlignment >= pageSize
        }

    fun diagnosticLine(): String = "elf_valid=$valid elf_class_bits=${classBits ?: "unknown"} " +
        "elf_machine=${machine ?: "unknown"} elf_load_segments=$loadSegments " +
        "elf_min_load_alignment=${minimumLoadAlignment?.let { "0x${it.toString(16)}" } ?: "unknown"} " +
        "elf_device_page_bytes=$pageSize elf_page_size_compatible=${pageSizeCompatible ?: "unknown"}"
}

/** Reads only the ELF header and a bounded program-header table, never native code content. */
internal object ElfLoadAlignmentDiagnostics {
    private const val PT_LOAD = 1L
    private const val MAX_PROGRAM_HEADERS = 4096

    fun inspect(file: File, pageSize: Long): ElfLoadAlignmentSnapshot = runCatching {
        RandomAccessFile(file, "r").use { input ->
            val ident = ByteArray(16)
            if (input.length() < ident.size) return malformed(pageSize)
            input.readFully(ident)
            if (ident[0] != 0x7f.toByte() || ident[1] != 'E'.code.toByte() ||
                ident[2] != 'L'.code.toByte() || ident[3] != 'F'.code.toByte() ||
                (ident[5].toInt() != 1 && ident[5].toInt() != 2)) return malformed(pageSize)
            val bits = when (ident[4].toInt()) {
                1 -> 32
                2 -> 64
                else -> return malformed(pageSize)
            }
            val order = if (ident[5].toInt() == 1) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
            val headerSize = if (bits == 64) 64 else 52
            if (input.length() < headerSize) return malformed(pageSize, bits)
            val header = ByteArray(headerSize)
            input.seek(0)
            input.readFully(header)
            val view = ByteBuffer.wrap(header).order(order)
            val machine = view.getShort(18).toInt() and 0xffff
            val (programOffset, entrySize, entryCount) = if (bits == 64) {
                Triple(view.getLong(32), view.getShort(54).toInt() and 0xffff,
                    view.getShort(56).toInt() and 0xffff)
            } else {
                Triple(view.getInt(28).toLong() and 0xffffffffL,
                    view.getShort(42).toInt() and 0xffff,
                    view.getShort(44).toInt() and 0xffff)
            }
            val minimumEntrySize = if (bits == 64) 56 else 32
            val tableBytes = entrySize.toLong() * entryCount
            if (programOffset < 0L || entrySize < minimumEntrySize ||
                entryCount !in 1..MAX_PROGRAM_HEADERS || programOffset > input.length() ||
                tableBytes > input.length() - programOffset) {
                return malformed(pageSize, bits, machine)
            }
            val entry = ByteArray(entrySize)
            var loadCount = 0
            var minAlignment: Long? = null
            repeat(entryCount) { index ->
                input.seek(programOffset + entrySize.toLong() * index)
                input.readFully(entry)
                val program = ByteBuffer.wrap(entry).order(order)
                if ((program.getInt(0).toLong() and 0xffffffffL) == PT_LOAD) {
                    val alignment = if (bits == 64) program.getLong(48)
                        else program.getInt(28).toLong() and 0xffffffffL
                    if (alignment < 0L) return malformed(pageSize, bits, machine)
                    loadCount++
                    minAlignment = minAlignment?.let { minOf(it, alignment) } ?: alignment
                }
            }
            if (loadCount == 0) malformed(pageSize, bits, machine)
            else ElfLoadAlignmentSnapshot(bits, machine, loadCount, minAlignment, pageSize, true)
        }
    }.getOrElse { malformed(pageSize) }

    private fun malformed(
        pageSize: Long,
        bits: Int? = null,
        machine: Int? = null,
    ) = ElfLoadAlignmentSnapshot(bits, machine, 0, null, pageSize, false)
}
