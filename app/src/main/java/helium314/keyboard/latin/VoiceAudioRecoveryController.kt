// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.inputmethod.InputConnection
import android.widget.Toast
import helium314.keyboard.latin.voice.AndroidVoiceRecoveryStoreFactory
import helium314.keyboard.latin.voice.OfflineVoiceEngine
import helium314.keyboard.latin.voice.PrivateVoiceStreamingPipeline
import helium314.keyboard.latin.voice.VoiceModelChoice
import helium314.keyboard.latin.voice.VoiceNoiseChoice
import helium314.keyboard.latin.voice.VoiceRecoveryCheckpointCodec
import helium314.keyboard.latin.voice.VoiceRecoveryCheckpointStore
import helium314.keyboard.latin.voice.VoiceRecoveryCheckpointWriter
import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean

/** Main-looper owner of saved-audio affordance and one explicit recovery job.
 * Storage and original PCM replay are serialized off main. No editor text or
 * identity is written to disk. An unmatchable destination always needs consent.
 */
internal class VoiceAudioRecoveryController(private val ime: LatinIME) {
    private val main = Handler(Looper.getMainLooper())
    private var writer: VoiceRecoveryCheckpointWriter? = null
    private var writerPrivacy: AtomicBoolean? = null
    private var recording = false
    private var scanPending = false
    private var records = emptyList<VoiceRecoveryCheckpointStore.Recording>()
    private val revoked = LinkedHashSet<UUID>()
    private var origin: Origin? = null
    private var cachedResult: Pair<UUID, String>? = null
    private var pipeline: PrivateVoiceStreamingPipeline? = null
    private var recovering: UUID? = null
    private var confirmationPending = false
    @Volatile private var generation = 0L
    private var footer: BoardFooterView? = null
    private var expiryId: UUID? = null
    // Process-local presentation windows; separate from encrypted checkpoint retention.
    // Never evict a live ID just to renew its offer. The store has only two slots.
    private val offerDeadlines = LinkedHashMap<UUID,Long>()
    private val successfulGrace = LinkedHashMap<UUID, Runnable>()
    private val failedText = helium314.keyboard.latin.voice.FailedVoiceRecoveryWindow()
    private val textExpiry = Runnable { scheduleTextExpiry(); ime.notifySavedVoiceAudioChanged() }

    private fun scheduleTextExpiry() {
        main.removeCallbacks(textExpiry)
        val now = SystemClock.elapsedRealtime()
        val next = failedText.all(now).minOfOrNull { it.timestamp } ?: return
        main.postDelayed(textExpiry, (next + helium314.keyboard.latin.voice.FailedVoiceRecoveryWindow.RETENTION_MS - now).coerceAtLeast(1))
    }

    fun stageTranscript(session: Long, text: String, partial: Boolean) {
        if (text.isBlank()) return
        if (!failedText.stage(session, text, partial, SystemClock.elapsedRealtime(), writer?.id?.toString())) {
            VoiceAudioRecoveryDiagnostics.outcome = "TEXT_RECOVERY_CAPACITY"
            if (ime.isInputViewShown) toast(R.string.board_voice_text_recovery_capacity)
        }
        scheduleTextExpiry()
        ime.notifySavedVoiceAudioChanged()
    }
    private fun offerDeadline(id: UUID, now: Long): Long {
        offerDeadlines[id]?.let { return it }
        if (offerDeadlines.size >= 32) return 0L
        return (now + 60_000L).also { offerDeadlines[id] = it }
    }
    private val expiry = Runnable { expiryId = null; cancelRecovery(); refresh(); scan() }

    private data class Origin(val id: UUID, val epoch: Long, val selection: Int, var partial: Boolean)
    private data class Destination(val connection: InputConnection, val epoch: Long,
        val selectionEpoch: Long, val start: Int, val suffix: String?)
    val busy: Boolean get() = recovering != null || confirmationPending

    fun beginCapture(selection: Int) : VoiceRecoveryCheckpointWriter? {
        if (busy) return null
        // An immediately verified prior result may yield its slot to a new recording.
        // Never reclaim failed or uncertain recordings.
        recording = true
        ime.clearAudioRecoveryAccessory()
        if (!ime.mayRecoverVoiceAudio()) return null
        if (records.size >= 2) successfulGrace.keys.firstOrNull()?.let(::revoke)
        val permitted = AtomicBoolean(true)
        val capturedWall = System.currentTimeMillis()
        val capturedElapsed = SystemClock.elapsedRealtime()
        val w = VoiceRecoveryCheckpointWriter(
            { AndroidVoiceRecoveryStoreFactory.open(ime) { permitted.get() } },
            { AndroidVoiceRecoveryStoreFactory.clock(ime).copy(wall = capturedWall, elapsed = capturedElapsed) }, storage,
            { outcome -> main.post {
                VoiceAudioRecoveryDiagnostics.outcome = outcome.status.name
                if (outcome.status == VoiceRecoveryCheckpointWriter.Status.CONFLICT && ime.isInputViewShown)
                    toast(R.string.board_voice_recovery_conflict)
                if (!recording) scan()
            } })
        writer = w
        writerPrivacy = permitted
        origin = Origin(w.id, ime.editorGeneration(), selection, false)
        cachedResult = null
        if (!w.start()) {
            writer = null
            writerPrivacy = null
            origin = null
            toast(R.string.board_voice_recovery_failed)
            return null
        }
        return w
    }

    fun partialWritten() { origin?.partial = true }
    fun captureFinished() { writer?.finish() }

    /** Capture has stopped. Preserve eligible undelivered text independently of saved audio. */
    fun endCapture(remove: Boolean, completeText: String? = null, privacy: Boolean = false,
                   immediatelyVerified: Boolean = false, session: Long = -1L,
                   partial: Boolean = true, rejectedBytes: Long = 0L) {
        val w = writer
        VoiceAudioRecoveryDiagnostics.rejectedBytes = rejectedBytes
        if (privacy) failedText.clear()
        else if (remove || immediatelyVerified) failedText.remove(session)
        else if (!completeText.isNullOrBlank()) stageTranscript(session, completeText, partial)
        scheduleTextExpiry()
        writer = null
        recording = false
        if (privacy) writerPrivacy?.set(false)
        writerPrivacy = null
        if (w != null) {
            if (remove || privacy) {
                w.discard()
                revoke(w.id)
                if (origin?.id == w.id) origin = null
                cachedResult = null
            } else {
                w.finish()
                cachedResult = completeText?.takeIf { !partial && it.length <= 262144 }?.let { w.id to it }
                if (immediatelyVerified) {
                    val id = w.id
                    val expiry = Runnable { revoke(id) }
                    successfulGrace[id] = expiry
                    main.postDelayed(expiry, 5 * 60_000L)
                }
            }
        }
        ime.notifySavedVoiceAudioChanged()
        scan()
    }

    fun onEditorLost() {
        main.removeCallbacks(expiry)
        expiryId = null
        cancelRecovery()
        origin = null
        cachedResult = null
        ime.clearAudioRecoveryAccessory()
    }

    fun privacyBoundary() {
        failedText.clear()
        main.removeCallbacks(textExpiry)
        ime.notifySavedVoiceAudioChanged()
        main.removeCallbacks(expiry)
        expiryId = null
        cancelRecovery()
        cachedResult = null
        origin = null
        ime.clearAudioRecoveryAccessory()
    }

    /** Lifecycle/terminal calls only; the suggestion hot path uses cached metadata. */
    fun scan() {
        if (recording || scanPending || !ime.mayRecoverVoiceAudio()) return
        scanPending = true
        if (!submit {
            val result = runCatching { AndroidVoiceRecoveryStoreFactory.scan(ime) }
            main.post {
                scanPending = false
                val available = result.getOrNull()
                if (available != null) revoked.retainAll(available.map { it.id }.toSet())
                records = available.orEmpty().filterNot { it.id in revoked }
                if (available != null) offerDeadlines.keys.retainAll(available.map { it.id }.toSet())
                ime.notifySavedVoiceAudioChanged()
                VoiceAudioRecoveryDiagnostics.count = records.size
                VoiceAudioRecoveryDiagnostics.checkpoints = records.firstOrNull()?.checkpointCount ?: 0
                VoiceAudioRecoveryDiagnostics.durationMs = (records.firstOrNull()?.sampleCount ?: 0) * 1000L / 16000L
                refresh()
            }
        }) scanPending = false
    }

    fun hasSavedAudio(): Boolean = ime.mayRecoverVoiceAudio() &&
        records.any { it.id !in revoked && isFresh(it) }

    fun recoveryChoices(): List<VoiceRecoveryChoice> {
        if (!ime.mayRecoverVoiceAudio() || recording) return emptyList()
        val now = SystemClock.elapsedRealtime()
        val texts = failedText.all(now).map {
            VoiceRecoveryChoice("text:" + it.session, ime.getString(
                if (it.partial) R.string.board_voice_recover_partial_text else R.string.board_voice_recover_complete_text,
                ((now - it.timestamp) / 1000).coerceAtLeast(0)))
        }
        val saved = records.filter { it.id !in revoked && isFresh(it) }.map {
            VoiceRecoveryChoice("audio:" + it.id, ime.getString(R.string.board_voice_recover_audio_entry,
                it.sampleCount / 16000, ((now - it.created.elapsed) / 1000).coerceAtLeast(0)))
        }
        return texts + saved
    }

    fun recoverChoice(key: String) {
        if (recording || busy || !ime.mayShowVoiceAudioRecovery()) return
        if (key.startsWith("audio:")) {
            records.firstOrNull { "audio:" + it.id == key && it.id !in revoked && isFresh(it) }?.let(::recover)
            return
        }
        val id = key.removePrefix("text:").toLongOrNull() ?: return
        val item = failedText.get(id, SystemClock.elapsedRealtime()) ?: return
        val d = destination() ?: return
        if (d.suffix == null) { toast(R.string.board_voice_destination_changed); return }
        val job = ++generation
        confirmationPending = true
        if (!ime.confirmAudioRecoveryInsert(Runnable {
            if (generation != job || !current(d) || failedText.get(id, SystemClock.elapsedRealtime()) != item) {
                failed(job); return@Runnable
            }
            val verified = runCatching { ime.commitAudioRecoveryText(item.text, d.connection, d.epoch, d.start) }.getOrDefault(false)
            finishJob()
            if (!verified) toast(R.string.board_voice_recovery_uncertain)
        }, Runnable { failed(job, false) })) failed(job, false)
    }

    fun discardChoice(key: String) {
        if (recording || busy || !ime.mayRecoverVoiceAudio()) return
        if (key.startsWith("audio:")) {
            records.firstOrNull { "audio:" + it.id == key && it.id !in revoked && isFresh(it) }?.let { discard(it, true) }
            return
        }
        val id = key.removePrefix("text:").toLongOrNull() ?: return
        if (failedText.remove(id)) {
            scheduleTextExpiry()
            ime.notifySavedVoiceAudioChanged()
        }
    }

    fun recoverOldest() {
        if (!ime.mayShowVoiceAudioRecovery()) return
        records.firstOrNull { it.id !in revoked && isFresh(it) }?.let(::recover)
    }
    fun discardOldest() {
        if (!ime.mayRecoverVoiceAudio() || busy || recording) return
        records.firstOrNull { it.id !in revoked && isFresh(it) }?.let { discard(it,true) }
    }

    private fun isFresh(record: VoiceRecoveryCheckpointStore.Recording): Boolean {
        return runCatching {
            VoiceRecoveryCheckpointCodec.eligible(record.created, AndroidVoiceRecoveryStoreFactory.clock(ime))
        }.getOrDefault(false)
    }

    fun refresh(): Boolean {
        val item = records.firstOrNull { it.id !in revoked && isFresh(it) }
        if (recording || item == null || !ime.mayShowVoiceAudioRecovery()) {
            ime.clearAudioRecoveryAccessory()
            return false
        }
        if (expiryId != item.id) {
            main.removeCallbacks(expiry)
            expiryId = item.id
            main.postDelayed(expiry, (item.created.elapsed + VoiceRecoveryCheckpointCodec.RETENTION_MS -
                SystemClock.elapsedRealtime()).coerceAtLeast(1))
        }
        val now = SystemClock.elapsedRealtime()
        val deadline = if (offerDeadlines.containsKey(item.id)) offerDeadline(item.id,now)
            else if (origin?.id == item.id) offerDeadline(item.id,now)
            else if (now-item.created.elapsed in 0L until 60_000L)
                (item.created.elapsed+60_000L).also { offerDeadlines[item.id]=it }
            else 0L
        if (now >= deadline) {
            ime.clearAudioRecoveryAccessory()
            return false
        }
        return ime.showAudioRecoveryAccessory(item.id.toString(), recovering != null && !confirmationPending, deadline,
            Runnable { if (SystemClock.elapsedRealtime() < deadline) recover(item) },
            Runnable { if (SystemClock.elapsedRealtime() < deadline) discard(item) })
    }

    private fun destination(): Destination? {
        if (!ime.mayShowVoiceAudioRecovery()) return null
        val c = ime.currentInputConnection ?: return null
        val rich = ime.mInputLogic.mConnection
        val start = rich.expectedSelectionStart
        if (start < 0 || start != rich.expectedSelectionEnd) return null
        val suffix = runCatching { c.getTextBeforeCursor(32, 0)?.toString() }.getOrNull()
        return Destination(c, ime.editorGeneration(), ime.voiceRecoverySelectionGeneration(), start, suffix)
    }
    private fun current(d: Destination): Boolean {
        if (!ime.mayShowVoiceAudioRecovery() || ime.currentInputConnection !== d.connection ||
            ime.editorGeneration() != d.epoch || ime.voiceRecoverySelectionGeneration() != d.selectionEpoch) return false
        val rich = ime.mInputLogic.mConnection
        return d.suffix != null && rich.expectedSelectionStart == d.start && rich.expectedSelectionEnd == d.start &&
            runCatching { d.connection.getTextBeforeCursor(32, 0)?.toString() == d.suffix }.getOrDefault(false)
    }

    private fun recover(item: VoiceRecoveryCheckpointStore.Recording) {
        if (recording || busy || item.id in revoked || !isFresh(item) || item !in records) return
        val d = destination() ?: return
        val known = cachedResult?.takeIf { it.first == item.id }?.second
        val model = if (known == null) VoiceModelChoice.active(ime) else null
        if (known == null && model == null) { toast(R.string.board_voice_offline_model_missing); return }
        recovering = item.id
        val job = ++generation
        footer = ime.voiceRecoveryFooter()
        footer?.showDictationProcessing(offline = true)
        VoiceAudioRecoveryDiagnostics.outcome = "DECODING"
        refresh()
        var incomplete = false
        val decoder = model?.let { pack -> PrivateVoiceStreamingPipeline(ime, OfflineVoiceEngine.forKeyboard(ime, pack),
            VoiceNoiseChoice.selected(ime), onDone = { answer ->
                if (generation == job && recovering == item.id) {
                    pipeline = null
                    val text = answer.getOrNull()?.trim().orEmpty()
                    if (incomplete || text.isBlank() || text.length > 262144 ||
                        text.any { it in '\u0900'..'\u097F' || it in '\uA8E0'..'\uA8FF' }) {
                        failed(job)
                    } else {
                        // Keep a bounded, process-local decode result before asking
                        // for confirmation. A tap outside the dialog must not force
                        // the user to decode the encrypted audio again.
                        cachedResult = item.id to text
                        deliver(item, d, text, job)
                    }
                }
            }, onIncomplete = { incomplete = true }) }
        pipeline = decoder
        if (!submit {
            var frames: List<ByteArray> = emptyList()
            try {
                // Verify every checkpoint, even when a complete in-memory result can be reused.
                frames = AndroidVoiceRecoveryStoreFactory.open(ime) { generation == job }.read(item)
                if (generation != job) return@submit
                if (known != null && known.isNotBlank()) {
                    main.post {
                        if (generation == job && recovering == item.id) {
                            decoder?.cancel()
                            pipeline = null
                            deliver(item, d, known, job)
                        }
                    }
                } else {
                    for (frame in frames) {
                        if (generation != job) return@submit
                        checkNotNull(decoder).append(frame, frame.size)
                    }
                    if (generation == job) checkNotNull(decoder).finishCapture()
                }
            } catch (_: Exception) {
                main.post { if (generation == job) failed(job) }
            } finally { frames.forEach { it.fill(0) } }
        }) failed(job)
    }

    private fun deliver(item: VoiceRecoveryCheckpointStore.Recording, d: Destination, text: String, job: Long) {
        if (generation != job || item.id in revoked || !isFresh(item) || !current(d)) {
            failed(job); return
        }
        val o = origin
        // A process restart, moved destination, or possibly committed live draft is
        // ambiguous. Never append the full paragraph without deliberate consent.
        val ambiguous = VoiceRecoveryDeliverySafety.requiresConfirmation(
            o != null && o.id == item.id && o.epoch == d.epoch && o.selection == d.start,
            o?.partial != false, d.suffix == null,
            d.suffix?.endsWith(text.takeLast(minOf(32, text.length))) == true)
        footer?.showDictationProcessing(false)
        footer = null
        fun insert() {
            if (generation != job || recovering != item.id || item.id in revoked || !isFresh(item) || !current(d)) {
                failed(job); return
            }
            val verified = runCatching { ime.commitAudioRecoveryText(text, d.connection, d.epoch, d.start) }.getOrDefault(false)
            finishJob()
            if (verified) {
                VoiceAudioRecoveryDiagnostics.outcome = "INSERTED"
                // Keep the verified transcript alongside retained audio so a
                // dismissed/reopened recovery can be retried without re-decoding.
            } else {
                origin?.takeIf { it.id == item.id }?.partial = true
                VoiceAudioRecoveryDiagnostics.outcome = "INSERT_UNCERTAIN"
                toast(R.string.board_voice_recovery_uncertain)
            }
            refresh()
        }
        if (ambiguous) {
            confirmationPending = true
            refresh()
            if (!ime.confirmAudioRecoveryInsert(Runnable { insert() }, Runnable { failed(job, false) })) failed(job, false)
        } else insert()
    }

    private fun failed(job: Long, feedback: Boolean = true) {
        if (generation != job) return
        finishJob()
        VoiceAudioRecoveryDiagnostics.outcome = "RETRY_AVAILABLE"
        if (feedback && ime.isInputViewShown) toast(R.string.board_voice_recovery_failed)
        refresh()
    }

    private fun finishJob() {
        generation++
        pipeline?.cancel()
        pipeline = null
        recovering = null
        confirmationPending = false
        ime.dismissAudioRecoveryConfirmation()
        footer?.showDictationProcessing(false)
        footer = null
    }
    fun cancelRecovery() {
        if (busy) finishJob()
    }

    private fun discard(item: VoiceRecoveryCheckpointStore.Recording, manual: Boolean = false) {
        if (records.none { it.id == item.id } ||
            !(if (manual) ime.mayRecoverVoiceAudio() else ime.mayShowVoiceAudioRecovery())) return
        cancelRecovery()
        if (origin?.id == item.id) origin = null
        if (cachedResult?.first == item.id) cachedResult = null
        AudioAndHapticFeedbackManager.getInstance().performImportantActionConfirmation()
        revoke(item.id)
    }

    private fun revoke(id: UUID) {
        successfulGrace.remove(id)?.let { main.removeCallbacks(it) }
        revoked.add(id)
        records = records.filterNot { it.id == id }
        ime.notifySavedVoiceAudioChanged()
        ime.clearAudioRecoveryAccessory()
        if (!submit {
            val result = runCatching { AndroidVoiceRecoveryStoreFactory.revoke(ime, id) }
            main.post {
                VoiceAudioRecoveryDiagnostics.outcome = if (result.isSuccess) "REVOKED" else "REVOKE_FAILED"
                if (result.isSuccess) { revoked.remove(id); offerDeadlines.remove(id) }
                if (result.isFailure && ime.isInputViewShown) toast(R.string.board_voice_recovery_cleanup_failed)
                scan()
            }
        }) {
            VoiceAudioRecoveryDiagnostics.outcome = "REVOKE_FAILED"
            toast(R.string.board_voice_recovery_cleanup_failed)
        }
        refresh()
    }
    private fun toast(message: Int) { Toast.makeText(ime, message, Toast.LENGTH_SHORT).show() }

    companion object {
        // One process-wide executor prevents simultaneous writer/scan/delete races.
        private val storage = ThreadPoolExecutor(1, 1, 30L, TimeUnit.SECONDS,
            ArrayBlockingQueue(16), { work ->
                Thread(work, "brrBoard-audio-recovery").apply { isDaemon = true }
            }).apply { allowCoreThreadTimeOut(true) }
        private fun submit(work: () -> Unit): Boolean = try {
            storage.execute { work() }
            true
        } catch (_: RejectedExecutionException) { false }
    }
}

data class VoiceRecoveryChoice(val key: String, val label: String)

internal object VoiceRecoveryDeliverySafety {
    fun requiresConfirmation(originalDestination: Boolean, priorInsertionPossible: Boolean,
                             unknownSuffix: Boolean, matchingSuffix: Boolean): Boolean =
        !originalDestination || priorInsertionPossible || unknownSuffix || matchingSuffix
}

/** Content-free bounded diagnostics only. */
internal object VoiceAudioRecoveryDiagnostics {
    @Volatile var outcome = "IDLE"
    @Volatile var count = 0
    @Volatile var checkpoints = 0
    @Volatile var durationMs = 0L
    @Volatile var rejectedBytes = 0L
    fun report() = "voice_recovery=" + outcome + " available=" + count +
        " checkpoints=" + checkpoints + " duration_ms=" + durationMs + " rejected_bytes=" + rejectedBytes + " format=pcm16_mono_16000"
}
