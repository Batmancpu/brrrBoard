// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import javax.crypto.SecretKey

/** Worker-only; two fixed slots, no replacement. Only verified contiguous segments are replayed. */
internal class VoiceRecoveryCheckpointStore(
    private val root: File,
    private val key: SecretKey,
    private val now: () -> VoiceRecoveryCheckpointCodec.Clock,
    private val eligible: () -> Boolean,
) {
    data class Recording(val slot: Int, val id: UUID, val created: VoiceRecoveryCheckpointCodec.Clock,
                         val sampleCount: Int, val checkpointCount: Int)
    private val codec = VoiceRecoveryCheckpointCodec
    private fun permitted() { check(eligible()) }
    private fun slot(index: Int): File {
        require(index in 0..1)
        return File(root, "slot-" + index)
    }
    private fun file(dir: File, index: Int): File {
        require(index in 0 until codec.MAX_CHECKPOINTS)
        return File(dir, index.toString().padStart(3, '0') + ".brv")
    }
    @Synchronized fun allocate(): Int? {
        permitted()
        if (!root.isDirectory && !root.mkdirs()) throw IOException("Recovery directory unavailable")
        for (index in 0..1) {
            val dir = slot(index)
            if (!dir.exists() && dir.mkdir()) return index
        }
        return null
    }

    @Synchronized fun write(slot: Int, h: VoiceRecoveryCheckpointCodec.Header, pcm: ByteArray) {
        permitted()
        require(codec.eligible(h.created, now()))
        val dir = slot(slot)
        require(dir.isDirectory && !File(dir, "discarded").exists())
        val target = file(dir, h.index)
        require(!target.exists())
        if (h.index > 0) require(file(dir, h.index - 1).isFile)
        val sealed = codec.seal(key, h, pcm)
        try { permitted(); writeAtomic(target, sealed) } finally { sealed.fill(0) }
    }
    private fun writeAtomic(target: File, bytes: ByteArray) {
        val temp = File(target.parentFile, target.name + ".tmp")
        if (temp.exists() && !temp.delete()) throw IOException("Recovery temp unavailable")
        try {
            FileOutputStream(temp).use { out -> out.write(bytes); out.fd.sync() }
            permitted()
            if (target.exists() || !temp.renameTo(target)) throw IOException("Recovery publication failed")
        } finally { if (temp.exists()) temp.delete() }
    }
    private fun readSegment(f: File): VoiceRecoveryCheckpointCodec.Segment {
        val length = f.length()
        require(f.isFile && length in 1L..codec.MAX_SEALED_BYTES.toLong())
        val data = ByteArray(length.toInt())
        try {
            f.inputStream().use { input ->
                var offset = 0
                while (offset < data.size) {
                    val n = input.read(data, offset, data.size - offset)
                    if (n <= 0) throw IOException("Incomplete checkpoint")
                    offset += n
                }
                require(input.read() == -1)
            }
            return codec.open(key, data)
        } finally { data.fill(0) }
    }

    private fun verify(index: Int, collect: MutableList<ByteArray>? = null): Recording? {
        permitted()
        val dir = slot(index)
        if (!dir.isDirectory || File(dir, "discarded").exists() || File(dir, "discarded.tmp").exists()) return null
        val seq = VoiceRecoveryCheckpointCodec.Sequence(now())
        var gap = false
        for (i in 0 until codec.MAX_CHECKPOINTS) {
            val f = file(dir, i)
            if (!f.exists()) { gap = true; continue }
            require(!gap)
            permitted()
            val s = readSegment(f)
            try {
                seq.accept(s.header)
                if (collect != null) collect.add(s.pcm) else s.pcm.fill(0)
            } catch (e: Exception) { s.pcm.fill(0); throw e }
        }
        val id = seq.id ?: return null
        return Recording(index, id, checkNotNull(seq.created), seq.sampleCount, seq.checkpointCount)
    }

    @Synchronized fun scan(): List<Recording> {
        permitted()
        val result = ArrayList<Recording>(2)
        for (i in 0..1) {
            if (!slot(i).exists()) continue
            val recording = try { verify(i) }
                catch (_: IllegalArgumentException) { permitted(); null }
                catch (_: javax.crypto.AEADBadTagException) { permitted(); null }
                catch (_: IOException) { permitted(); null }
            if (recording == null) revokeSlot(i) else result.add(recording)
        }
        return result.sortedBy { it.created.elapsed }
    }

    @Synchronized fun read(recording: Recording): List<ByteArray> {
        permitted()
        val pcm = ArrayList<ByteArray>(recording.checkpointCount)
        try {
            require(verify(recording.slot, pcm) == recording)
            permitted()
            return pcm
        } catch (e: Exception) { pcm.forEach { it.fill(0) }; throw e }
    }

    @Synchronized fun revoke(recording: Recording): Boolean {
        permitted()
        if (verify(recording.slot) != recording) return false
        revokeSlot(recording.slot)
        return true
    }

    /** Tombstone first. Even a crash in the temp write revokes the entry on next scan. */
    @Synchronized fun revokeSlot(index: Int) = removeSlot(slot(index))

    companion object {
        private fun segment(dir: File, index: Int) =
            File(dir, index.toString().padStart(3, '0') + ".brv")

        /** Deletion-only use of untrusted headers. Never expose or decode audio from them.
         * A key failure must not prevent explicit revocation of a known recording. */
        fun revokeById(root: File, id: UUID) {
            for (i in 0..1) {
                val dir = File(root, "slot-" + i)
                if (!dir.isDirectory) continue
                val h = runCatching { segment(dir, 0).inputStream().use(VoiceRecoveryCheckpointCodec::inspectHeader) }.getOrNull()
                if (h?.id == id) removeSlot(dir)
            }
        }

        /** Even when the key is unavailable, expired/malformed files cannot become immortal.
         * Only the two dedicated directories and known checkpoint names are ever deleted. */
        fun pruneUnavailable(root: File, now: VoiceRecoveryCheckpointCodec.Clock) {
            for (i in 0..1) {
                val dir = File(root, "slot-" + i)
                if (!dir.isDirectory) continue
                val h = runCatching { segment(dir, 0).inputStream().use(VoiceRecoveryCheckpointCodec::inspectHeader) }.getOrNull()
                if (h == null || !VoiceRecoveryCheckpointCodec.eligible(h.created, now) ||
                    File(dir, "discarded").exists() || File(dir, "discarded.tmp").exists()) removeSlot(dir)
            }
        }

        private fun removeSlot(dir: File) {
            if (!dir.exists()) return
            require(dir.isDirectory)
            val marker = File(dir, "discarded")
            val temporaryMarker = File(dir, "discarded.tmp")
            if (!marker.exists() && !temporaryMarker.exists()) {
                FileOutputStream(temporaryMarker).use { out -> out.write(1); out.fd.sync() }
            }
            // Even the temporary marker revokes recovery, including interruption before rename.
            if (!marker.exists() && !temporaryMarker.renameTo(marker)) throw IOException("Recovery revocation failed")
            for (i in 0 until VoiceRecoveryCheckpointCodec.MAX_CHECKPOINTS) {
                val target = segment(dir, i)
                val temp = File(dir, target.name + ".tmp")
                if (target.exists() && !target.delete()) throw IOException("Checkpoint deletion failed")
                if (temp.exists() && !temp.delete()) throw IOException("Checkpoint cleanup failed")
            }
            if (temporaryMarker.exists() && !temporaryMarker.delete()) throw IOException("Tombstone cleanup failed")
            val remaining = dir.list() ?: throw IOException("Recovery directory unavailable")
            if (remaining.any { it != marker.name }) throw IOException("Unexpected recovery artifact")
            if (!marker.delete() || !dir.delete()) throw IOException("Recovery cleanup failed")
        }
    }
}
