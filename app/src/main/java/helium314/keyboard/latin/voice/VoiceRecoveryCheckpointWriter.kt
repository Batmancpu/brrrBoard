// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.Executor

/** Capture only copies bounded frames. One serialized storage executor owns all disk work. */
internal class VoiceRecoveryCheckpointWriter(
    private val openStore: () -> VoiceRecoveryCheckpointStore,
    private val clock: () -> VoiceRecoveryCheckpointCodec.Clock,
    private val executor: Executor,
    private val resume: VoiceRecoveryCheckpointStore.Recording? = null,
    private val onFinished: (Outcome) -> Unit,
) {
    enum class Status { SAVED, PREFIX_ONLY, EMPTY, CONFLICT, UNAVAILABLE, DISCARDED, DISCARD_FAILED }
    data class Outcome(val status: Status, val recording: VoiceRecoveryCheckpointStore.Recording?)
    private data class Pending(val index: Int, val offset: Int, val pcm: ByteArray)
    private enum class Terminal { RECORDING, KEEP, DISCARD }
    private val codec = VoiceRecoveryCheckpointCodec
    val id: UUID = resume?.id ?: UUID.randomUUID()
    private val lock = Any()
    private val queue = ArrayBlockingQueue<Pending>(8)
    private val buffer = ByteArray(codec.SEGMENT_BYTES)
    private var used = 0
    private var nextIndex = resume?.checkpointCount ?: 0
    private var nextOffset = (resume?.sampleCount ?: 0) * codec.SAMPLE_BYTES
    private val maxCheckpoints = if (resume == null) codec.MAX_SEGMENTS else codec.MAX_CHECKPOINTS
    @Volatile private var terminal = Terminal.RECORDING
    @Volatile private var exhausted = false
    @Volatile private var workerDone = false

    fun start(): Boolean = try {
        executor.execute(::run)
        true
    } catch (_: java.util.concurrent.RejectedExecutionException) {
        synchronized(lock) { workerDone = true; markExhausted(); drain() }
        onFinished(Outcome(Status.UNAVAILABLE, null))
        false
    }

    fun append(pcm: ByteArray, count: Int): Boolean = synchronized(lock) {
        if (terminal != Terminal.RECORDING || exhausted || workerDone) return@synchronized false
        if (count < 0 || count > pcm.size || count % 2 != 0) {
            markExhausted(); return@synchronized false
        }
        if (count > codec.MAX_AUDIO_BYTES - nextOffset - used) { markExhausted(); return@synchronized false }
        var cursor = 0
        while (cursor < count) {
            if (nextIndex >= maxCheckpoints) { markExhausted(); return@synchronized false }
            val n = minOf(count - cursor, buffer.size - used)
            System.arraycopy(pcm, cursor, buffer, used, n)
            cursor += n; used += n
            if (used == buffer.size && !enqueue()) return@synchronized false
        }
        true
    }

    private fun enqueue(): Boolean {
        if (used == 0) return true
        val copy = buffer.copyOf(used)
        buffer.fill(0); used = 0
        if (!queue.offer(Pending(nextIndex, nextOffset, copy))) {
            copy.fill(0); markExhausted(); return false
        }
        nextIndex++
        nextOffset += copy.size
        return true
    }
    private fun markExhausted() { exhausted = true; buffer.fill(0); used = 0 }

    fun finish() = synchronized(lock) {
        if (terminal != Terminal.RECORDING) return@synchronized
        if (!exhausted && used > 0) enqueue()
        buffer.fill(0); used = 0
        terminal = Terminal.KEEP
    }
    fun discard() = synchronized(lock) {
        terminal = Terminal.DISCARD
        buffer.fill(0); used = 0; drain()
    }
    private fun drain() { while (true) (queue.poll() ?: break).pcm.fill(0) }

    private fun run() {
        var store: VoiceRecoveryCheckpointStore? = null
        var slot: Int? = null
        var written = resume?.checkpointCount ?: 0
        var status = Status.UNAVAILABLE
        var record: VoiceRecoveryCheckpointStore.Recording? = null
        try {
            val created = resume?.created ?: clock()
            store = openStore()
            val existing = store.scan()
            if (terminal != Terminal.DISCARD) {
                // Explicit continuation extends an exact authenticated recording.
                // Never allocate over it or rewrite an existing checkpoint.
                slot = if (resume == null) store.allocate()
                    else resume.takeIf { it in existing }?.slot
            }
            if (slot == null) status = if (terminal == Terminal.DISCARD) Status.DISCARDED else Status.CONFLICT
            else {
                val ownedSlot = slot
                while (terminal != Terminal.DISCARD) {
                    val item = queue.poll(50, TimeUnit.MILLISECONDS)
                    if (item == null) {
                        if (terminal != Terminal.RECORDING && queue.isEmpty()) break
                        continue
                    }
                    try {
                        if (terminal == Terminal.DISCARD) break
                        check(item.index == written)
                        store.write(ownedSlot, VoiceRecoveryCheckpointCodec.Header(id, created, item.index,
                            item.offset, item.pcm.size,
                            if (resume == null) 2 else codec.CONTINUATION_FORMAT), item.pcm)
                        written++
                    } catch (_: Exception) {
                        synchronized(lock) { markExhausted() }; break
                    } finally { item.pcm.fill(0) }
                }
                if (terminal == Terminal.DISCARD || written == 0) {
                    store.revokeSlot(ownedSlot)
                    status = if (terminal == Terminal.DISCARD) Status.DISCARDED else Status.EMPTY
                } else {
                    record = store.scan().firstOrNull { it.slot == ownedSlot && it.id == id }
                    status = if (record == null) Status.UNAVAILABLE else if (exhausted) Status.PREFIX_ONLY else Status.SAVED
                }
            }
        } catch (_: Exception) {
            status = if (terminal == Terminal.DISCARD) Status.DISCARD_FAILED else Status.UNAVAILABLE
        } finally {
            synchronized(lock) { workerDone = true; buffer.fill(0); used = 0; drain() }
            if (terminal == Terminal.DISCARD && status != Status.DISCARDED && slot != null && store != null) {
                record = null
                status = try { store.revokeSlot(slot); Status.DISCARDED }
                    catch (_: Exception) { Status.DISCARD_FAILED }
            }
            onFinished(Outcome(status, record))
        }
    }
}
