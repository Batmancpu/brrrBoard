// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.UUID
import java.util.concurrent.Executor
import javax.crypto.spec.SecretKeySpec

class VoiceRecoveryCheckpointTest {
    @get:Rule val tmp = TemporaryFolder()
    private val codec = VoiceRecoveryCheckpointCodec
    private val key = SecretKeySpec(ByteArray(32) { (it + 1).toByte() }, "AES")
    private val created = VoiceRecoveryCheckpointCodec.Clock(1700000000000L, 1000L, 7)
    private var clock = created.copy(wall = created.wall + 100, elapsed = 1100L)
    private val id = UUID.randomUUID()
    private fun header(i: Int, bytes: Int, uuid: UUID = id) =
        VoiceRecoveryCheckpointCodec.Header(uuid, created, i, i * codec.SEGMENT_BYTES, bytes)
    private fun rejected(block: () -> Unit) {
        try { block() } catch (_: Exception) { return }
        fail("Expected rejection")
    }
    private fun store(root: File, allowed: () -> Boolean = { true }) =
        VoiceRecoveryCheckpointStore(root, key, { clock }, allowed)

    @Test fun VR_T07_T08_T22_authenticatedFormatAndOriginalBytes() {
        val pcm = ByteArray(codec.SEGMENT_BYTES) { (it * 13).toByte() }
        val h = header(0, pcm.size)
        val sealed = codec.seal(key, h, pcm)
        assertFalse(sealed.contentEquals(pcm))
        val opened = codec.open(key, sealed)
        assertEquals(h, opened.header)
        assertArrayEquals(pcm, opened.pcm)
        assertFalse(sealed.contentEquals(codec.seal(key, h, pcm)))
        for (offset in listOf(0, 12, 25, 48, 69, sealed.lastIndex)) {
            val tampered = sealed.copyOf()
            tampered[offset] = (tampered[offset].toInt() xor 1).toByte()
            rejected { codec.open(key, tampered) }
        }
        rejected { codec.open(key, sealed.copyOf(sealed.size - 1)) }
        rejected { codec.open(SecretKeySpec(ByteArray(32), "AES"), sealed) }
    }

    @Test fun VR_T18_clockExpiryRollbackAndReboot() {
        val limit = codec.RETENTION_MS
        assertTrue(codec.eligible(created, created.copy(wall = created.wall + limit - 1, elapsed = created.elapsed + limit - 1)))
        assertFalse(codec.eligible(created, created.copy(elapsed = created.elapsed + limit)))
        assertFalse(codec.eligible(created, created.copy(wall = created.wall + limit)))
        assertFalse(codec.eligible(created, created.copy(wall = created.wall - 1)))
        assertFalse(codec.eligible(created, created.copy(elapsed = created.elapsed - 1)))
        assertFalse(codec.eligible(created, created.copy(boot = 8)))
        assertFalse(codec.eligible(created.copy(boot = -1), created.copy(boot = -1)))
    }

    @Test fun VR_T07_T08_T28_restartAndSecondSlotDoNotReplaceFirst() {
        val root = tmp.newFolder()
        val first = store(root)
        val slot = first.allocate()!!
        val full = ByteArray(codec.SEGMENT_BYTES) { 27 }
        val tail = byteArrayOf(1, 2, 3, 4)
        first.write(slot, header(0, full.size), full)
        first.write(slot, header(1, tail.size), tail)
        File(root, "slot-$slot/002.brv.tmp").writeBytes(byteArrayOf(9))
        val restarted = store(root)
        val record = restarted.scan().single()
        assertEquals(2, record.checkpointCount)
        assertEquals((full.size + tail.size) / 2, record.sampleCount)
        val frames = restarted.read(record)
        assertArrayEquals(full, frames[0])
        assertArrayEquals(tail, frames[1])
        val second = restarted.allocate()!!
        restarted.write(second, header(0, tail.size, UUID.randomUUID()), tail)
        assertNull(restarted.allocate())
        assertEquals(2, restarted.scan().size)
        assertEquals(record, restarted.scan().first())
        assertTrue(restarted.revoke(record))
        assertEquals(1, restarted.scan().size)
    }

    @Test fun VR_T17_T22_discardTombstoneAndCorruptRecordFailClosed() {
        val root = tmp.newFolder()
        val s = store(root)
        val slot = s.allocate()!!
        val pcm = byteArrayOf(1, 2)
        s.write(slot, header(0, pcm.size), pcm)
        File(root, "slot-$slot/discarded.tmp").createNewFile()
        assertTrue(store(root).scan().isEmpty())
        assertFalse(File(root, "slot-$slot").exists())
        val again = s.allocate()!!
        s.write(again, header(0, pcm.size), pcm)
        val f = File(root, "slot-$again/000.brv")
        val bytes = f.readBytes()
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        f.writeBytes(bytes)
        assertTrue(store(root).scan().isEmpty())
    }

    @Test fun VR_T19_T20_T23_storageRefusalDoesNotCreatePlaintext() {
        val root = tmp.newFolder()
        val denied = store(root) { false }
        rejected { denied.allocate() }
        assertTrue(root.list()!!.isEmpty())
        val blocked = File(root, "notDirectory").apply { writeText("blocked") }
        rejected { store(blocked).allocate() }
        assertEquals("blocked", blocked.readText())
    }

    @Test fun VR_T07_T23_T37_writerBoundsQueueAndPersistsOnlyContiguousPrefix() {
        val root = tmp.newFolder()
        var pending: Runnable? = null
        var outcome: VoiceRecoveryCheckpointWriter.Outcome? = null
        val w = VoiceRecoveryCheckpointWriter({ store(root) }, { created }, Executor { pending = it }) { outcome = it }
        assertTrue(w.start())
        val pcm = ByteArray(codec.SEGMENT_BYTES) { 42 }
        repeat(8) { assertTrue(w.append(pcm, pcm.size)) }
        assertFalse(w.append(pcm, pcm.size))
        assertFalse(w.append(pcm, pcm.size))
        w.finish()
        pending!!.run()
        assertEquals(VoiceRecoveryCheckpointWriter.Status.PREFIX_ONLY, outcome!!.status)
        assertEquals(8, store(root).scan().single().checkpointCount)
        val record = store(root).scan().single()
        VoiceRecoveryCheckpointStore.revokeById(root, record.id)
        assertTrue(store(root).scan().isEmpty())
    }

    @Test fun continuationRetainsShortCheckpointAndExactAudioAcrossRestarts() {
        val root = tmp.newFolder()
        val s = store(root)
        val slot = s.allocate()!!
        val first = byteArrayOf(1, 2, 3, 4)
        s.write(slot, header(0, first.size), first)
        val original = s.scan().single()
        var task: Runnable? = null
        var outcome: VoiceRecoveryCheckpointWriter.Outcome? = null
        val next = byteArrayOf(5, 6, 7, 8, 9, 10)
        val writer = VoiceRecoveryCheckpointWriter({ store(root) }, { created },
            Executor { task = it }, resume = original) { outcome = it }
        assertTrue(writer.start())
        assertTrue(writer.append(next, next.size))
        writer.finish()
        task!!.run()
        assertEquals(VoiceRecoveryCheckpointWriter.Status.SAVED, outcome!!.status)
        val combined = store(root).scan().single()
        assertEquals(original.id, combined.id)
        assertEquals(original.created, combined.created)
        assertEquals(original.slot, combined.slot)
        assertEquals(5, combined.sampleCount)
        assertEquals(2, combined.checkpointCount)
        val frames = store(root).read(combined)
        assertArrayEquals(first, frames[0])
        assertArrayEquals(next, frames[1])
        assertEquals(0L, codec.remainingCaptureMs(codec.MAX_AUDIO_BYTES / 2, 170))
        assertEquals(0L, codec.remainingCaptureMs(1, codec.MAX_CHECKPOINTS))
    }

    @Test fun continuationCannotOverwriteOrExtendStaleRecord() {
        val root = tmp.newFolder()
        val s = store(root)
        val slot = s.allocate()!!
        val pcm = byteArrayOf(1, 2)
        s.write(slot, header(0, pcm.size), pcm)
        val old = s.scan().single()
        s.write(slot, VoiceRecoveryCheckpointCodec.Header(id, created, 1, 2, 2,
            codec.CONTINUATION_FORMAT), pcm)
        val updated = s.scan().single()
        var task: Runnable? = null
        var outcome: VoiceRecoveryCheckpointWriter.Outcome? = null
        val writer = VoiceRecoveryCheckpointWriter({ store(root) }, { created },
            Executor { task = it }, resume = old) { outcome = it }
        writer.start()
        writer.append(pcm, pcm.size)
        writer.finish()
        task!!.run()
        assertEquals(VoiceRecoveryCheckpointWriter.Status.CONFLICT, outcome!!.status)
        assertEquals(updated, store(root).scan().single())
    }

    @Test fun VR_T17_T37_writerFinishAndDiscardAreIndependent() {
        val root = tmp.newFolder()
        var task: Runnable? = null
        val executor = Executor { task = it }
        var outcome: VoiceRecoveryCheckpointWriter.Outcome? = null
        val w = VoiceRecoveryCheckpointWriter({ store(root) }, { created }, executor) { outcome = it }
        w.start()
        val pcm = byteArrayOf(1, 2, 3, 4)
        w.append(pcm, pcm.size); w.finish(); task!!.run()
        assertEquals(VoiceRecoveryCheckpointWriter.Status.SAVED, outcome!!.status)
        val previous = store(root).scan().single()
        val discarded = VoiceRecoveryCheckpointWriter({ store(root) }, { created }, executor) { outcome = it }
        discarded.start(); discarded.append(pcm, pcm.size); discarded.discard(); task!!.run()
        assertEquals(VoiceRecoveryCheckpointWriter.Status.DISCARDED, outcome!!.status)
        assertEquals(previous, store(root).scan().single())
    }
}
