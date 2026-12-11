// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.GeneralSecurityException
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Independent authenticated original PCM segments; no transcript or editor text. */
internal object VoiceRecoveryCheckpointCodec {
    const val SAMPLE_RATE = 16_000
    const val CHANNELS = 1
    const val SAMPLE_BYTES = 2
    const val SEGMENT_BYTES = SAMPLE_RATE * CHANNELS * SAMPLE_BYTES
    const val MAX_SEGMENTS = 170
    const val MAX_AUDIO_BYTES = SEGMENT_BYTES * MAX_SEGMENTS
    // Continuations may end at non-second boundaries. Keep the same audio byte cap.
    const val MAX_CHECKPOINTS = 512
    const val RETENTION_MS = 24L * 60 * 60 * 1000
    private const val MAGIC = 0x42525631
    private const val LEGACY_FORMAT = 2
    const val CONTINUATION_FORMAT = 3
    private const val NONCE_BYTES = 12
    private const val TAG_BYTES = 16
    private const val HEADER_BYTES = 4 + 4 + 16 + 8 + 8 + 4 + 4 + 4 + 4 + 4 + 4 + 4
    const val MAX_SEALED_BYTES = HEADER_BYTES + NONCE_BYTES + SEGMENT_BYTES + TAG_BYTES

    data class Clock(val wall: Long, val elapsed: Long, val boot: Int)
    data class Header(val id: UUID, val created: Clock, val index: Int, val offset: Int, val bytes: Int,
                      val format: Int = LEGACY_FORMAT)
    data class Segment(val header: Header, val pcm: ByteArray)

    private fun validate(h: Header) {
        require(h.created.wall > 0 && h.created.elapsed >= 0 && h.created.boot >= 0)
        require(h.format == LEGACY_FORMAT || h.format == CONTINUATION_FORMAT)
        require(h.index in 0 until (if (h.format == LEGACY_FORMAT) MAX_SEGMENTS else MAX_CHECKPOINTS))
        if (h.format == LEGACY_FORMAT) require(h.offset == h.index * SEGMENT_BYTES)
        require(h.bytes in SAMPLE_BYTES..SEGMENT_BYTES && h.bytes % SAMPLE_BYTES == 0)
        require(h.offset >= 0 && h.offset % SAMPLE_BYTES == 0 && h.offset <= MAX_AUDIO_BYTES - h.bytes)
    }

    private fun headerBytes(h: Header): ByteArray {
        validate(h)
        return ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.BIG_ENDIAN)
            .putInt(MAGIC).putInt(h.format)
            .putLong(h.id.mostSignificantBits).putLong(h.id.leastSignificantBits)
            .putLong(h.created.wall).putLong(h.created.elapsed).putInt(h.created.boot)
            .putInt(h.index).putInt(h.offset).putInt(h.bytes)
            .putInt(SAMPLE_RATE).putInt(CHANNELS).putInt(SAMPLE_BYTES).array()
    }

    fun seal(key: SecretKey, header: Header, pcm: ByteArray): ByteArray {
        require(pcm.size == header.bytes)
        val aad = headerBytes(header)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val nonce = cipher.iv
        require(nonce.size == NONCE_BYTES)
        cipher.updateAAD(aad)
        return aad + nonce + cipher.doFinal(pcm)
    }

    /** Header inspection is only for fail-closed cleanup, never authentication. */
    fun inspectHeader(input: java.io.InputStream): Header {
        val bytes = ByteArray(HEADER_BYTES)
        var offset = 0
        while (offset < bytes.size) {
            val n = input.read(bytes, offset, bytes.size - offset)
            require(n > 0)
            offset += n
        }
        return parseHeader(bytes)
    }

    private fun parseHeader(aad: ByteArray): Header {
        val b = ByteBuffer.wrap(aad).order(ByteOrder.BIG_ENDIAN)
        require(b.int == MAGIC)
        val format = b.int
        val h = Header(UUID(b.long, b.long), Clock(b.long, b.long, b.int), b.int, b.int, b.int, format)
        require(b.int == SAMPLE_RATE && b.int == CHANNELS && b.int == SAMPLE_BYTES)
        validate(h)
        return h
    }

    fun open(key: SecretKey, sealed: ByteArray): Segment {
        require(sealed.size in (HEADER_BYTES + NONCE_BYTES + TAG_BYTES + SAMPLE_BYTES)..MAX_SEALED_BYTES)
        val aad = sealed.copyOfRange(0, HEADER_BYTES)
        val h = parseHeader(aad)
        require(sealed.size == HEADER_BYTES + NONCE_BYTES + h.bytes + TAG_BYTES)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BYTES * 8, sealed, HEADER_BYTES, NONCE_BYTES))
        cipher.updateAAD(aad)
        val pcm = cipher.doFinal(sealed, HEADER_BYTES + NONCE_BYTES, h.bytes + TAG_BYTES)
        if (pcm.size != h.bytes) {
            pcm.fill(0)
            throw GeneralSecurityException("Checkpoint length mismatch")
        }
        return Segment(h, pcm)
    }

    // Fail closed after reboot or clock rollback. Elapsed time prevents a wall-clock
    // adjustment from extending eligibility during the same boot.
    fun eligible(created: Clock, now: Clock): Boolean =
        created.wall > 0 && created.elapsed >= 0 && created.boot >= 0 &&
        created.boot == now.boot && now.wall >= created.wall && now.elapsed >= created.elapsed &&
        now.wall - created.wall < RETENTION_MS && now.elapsed - created.elapsed < RETENTION_MS

    fun remainingCaptureMs(sampleCount: Int, checkpointCount: Int): Long {
        if (sampleCount !in 1..MAX_AUDIO_BYTES / SAMPLE_BYTES || checkpointCount !in 1 until MAX_CHECKPOINTS) return 0L
        val bytes = minOf(MAX_AUDIO_BYTES - sampleCount * SAMPLE_BYTES,
            (MAX_CHECKPOINTS - checkpointCount) * SEGMENT_BYTES)
        return bytes.toLong() * 1000L / SEGMENT_BYTES
    }

    class Sequence(private val now: Clock) {
        private var recordingId: UUID? = null
        private var stamp: Clock? = null
        private var index = 0
        private var offset = 0
        private var shortFinal = false
        private var lastFormat = LEGACY_FORMAT
        val sampleCount: Int get() = offset / SAMPLE_BYTES
        val checkpointCount: Int get() = index
        val id: UUID? get() = recordingId
        val created: Clock? get() = stamp

        fun accept(h: Header) {
            validate(h)
            require(eligible(h.created, now))
            require(index < MAX_CHECKPOINTS && h.format >= lastFormat)
            require(!shortFinal || h.format == CONTINUATION_FORMAT)
            lastFormat = h.format
            require(h.index == index && h.offset == offset)
            if (recordingId == null) { recordingId = h.id; stamp = h.created }
            else require(h.id == recordingId && h.created == stamp)
            offset += h.bytes
            index++
            shortFinal = h.bytes != SEGMENT_BYTES
        }
    }
}
