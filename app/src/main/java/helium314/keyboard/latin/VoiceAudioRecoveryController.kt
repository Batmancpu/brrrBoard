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
import helium314.keyboard.latin.voice.VoiceRecoveryTextPolicy
import helium314.keyboard.latin.voice.EncryptedVoiceTranscriptStore
import helium314.keyboard.latin.voice.FailedVoiceRecoveryWindow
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
internal class VoiceAudioRecoveryController(private val ime: LatinIME,
    private val onResume: (VoiceRecoveryCheckpointStore.Recording, List<ByteArray>) -> Unit = { _, _ -> }) {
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
    // Restricted identity stays in RAM; normal transcript scope is encrypted on disk.
    private var capturePackage: String? = null
    private var capturePrivateEpoch: Long? = null
    private var captureResumeId: UUID? = null
    private var captureTranscriptSession: Long? = null
    private var pendingResumeReview: Pair<UUID, Destination>? = null
    private var captureTextPermission: AtomicBoolean? = null
    private var textScanPending = false
    private var textRevision = 0L
    private var lastCheckpoint: FailedVoiceRecoveryWindow.Entry? = null
    private val retiredText = LinkedHashSet<Long>()
    private val audioOriginPackages = LinkedHashMap<UUID, String>()
    private val failedText = helium314.keyboard.latin.voice.FailedVoiceRecoveryWindow()
    private val textExpiry = Runnable { scheduleTextExpiry(); ime.notifySavedVoiceAudioChanged(); refresh() }

    private fun scheduleTextExpiry() {
        main.removeCallbacks(textExpiry)
        val now = SystemClock.elapsedRealtime()
        val next = failedText.all(now).minOfOrNull { it.deadline } ?: return
        main.postDelayed(textExpiry, (next - now).coerceAtLeast(1))
    }

    fun stageTranscript(session: Long, text: String, partial: Boolean) {
        val packageName = capturePackage ?: return
        if (text.isBlank()) return
        val now = SystemClock.elapsedRealtime()
        val textSession = captureTranscriptSession ?: session
        val prior = failedText.get(textSession, now)
        // A partial re-decode must not replace a more complete old checkpoint.
        if (captureResumeId != null && partial && prior != null &&
            (text == prior.text || !text.startsWith(prior.text))) return
        if (!failedText.stage(textSession, text, partial, now, writer?.id?.toString(), packageName, capturePrivateEpoch)) {
            VoiceAudioRecoveryDiagnostics.outcome = "TEXT_RECOVERY_CAPACITY"
            if (ime.isInputViewShown) toast(R.string.board_voice_text_recovery_capacity)
            return
        }
        textRevision++
        val entry = failedText.get(textSession, now)
        val permission = captureTextPermission
        if (entry != null && entry.privateEpoch == null && permission != null && lastCheckpoint != entry) {
            lastCheckpoint = entry
            if (!submitText {
                val ok = runCatching { EncryptedVoiceTranscriptStore.write(ime, entry) { permission.get() } }.isSuccess
                if (!ok && permission.get()) main.post {
                    VoiceAudioRecoveryDiagnostics.outcome = "TEXT_CHECKPOINT_FAILED"
                    if (lastCheckpoint == entry) lastCheckpoint = null
                }
            }) {
                lastCheckpoint = null
                VoiceAudioRecoveryDiagnostics.outcome = "TEXT_CHECKPOINT_QUEUE_FULL"
            }
        }
        scheduleTextExpiry()
        if (!recording) ime.notifySavedVoiceAudioChanged()
    }

    private fun currentPrivateEpoch(): Long? =
        if (ime.mayRecoverVoiceAudio()) null else ime.voiceRecoveryEditorEpoch()

    private fun visibleText(now: Long): List<FailedVoiceRecoveryWindow.Entry> =
        if (!ime.mayRecoverVoiceText()) emptyList()
        else failedText.forPackage(now, ime.currentInputEditorInfo?.packageName, currentPrivateEpoch())

    private fun visibleText(id: Long, now: Long): FailedVoiceRecoveryWindow.Entry? =
        visibleText(now).firstOrNull { it.session == id }

    private fun removeText(id: Long) {
        val entry = failedText.get(id, SystemClock.elapsedRealtime())
        failedText.remove(id)
        textRevision++
        if (entry?.privateEpoch != null) return
        retiredText.add(id)
        if (!submitText {
            val result = runCatching { EncryptedVoiceTranscriptStore.delete(ime, id) }
            main.post {
                if (result.isSuccess) retiredText.remove(id)
                else VoiceAudioRecoveryDiagnostics.outcome = "TEXT_CLEANUP_FAILED"
            }
        }) VoiceAudioRecoveryDiagnostics.outcome = "TEXT_CLEANUP_FAILED"
    }

    private fun scanText() {
        if (recording || textScanPending || !ime.mayRecoverVoiceAudio()) return
        val revision = textRevision
        textScanPending = true
        if (!submitText {
            val result = runCatching { EncryptedVoiceTranscriptStore.scan(ime) }
            main.post {
                textScanPending = false
                if (revision != textRevision || recording || !ime.mayRecoverVoiceAudio()) return@post
                if (result.isFailure) {
                    VoiceAudioRecoveryDiagnostics.outcome = "TEXT_SCAN_FAILED"
                    return@post
                }
                val now = SystemClock.elapsedRealtime()
                result.getOrNull().orEmpty().filterNot { it.session in retiredText }.forEach {
                    failedText.restore(it, now)
                }
                scheduleTextExpiry()
                ime.notifySavedVoiceAudioChanged()
                refresh()
            }
        }) textScanPending = false
    }
    private val expiry = Runnable { expiryId = null; cancelRecovery(); refresh(); scan() }

    private data class Origin(val id: UUID, val epoch: Long, val selection: Int, var partial: Boolean)
    private data class Destination(val connection: InputConnection, val epoch: Long,
        val selectionEpoch: Long, val start: Int, val suffix: String?)
    val busy: Boolean get() = recovering != null || confirmationPending

    fun beginCapture(selection: Int, resume: VoiceRecoveryCheckpointStore.Recording? = null) : VoiceRecoveryCheckpointWriter? {
        if (busy) return null
        // An immediately verified prior result may yield its slot to a new recording.
        // Never reclaim failed or uncertain recordings.
        recording = true
        capturePackage = if (ime.mayRecoverVoiceText()) ime.currentInputEditorInfo?.packageName else null
        capturePrivateEpoch = if (capturePackage != null && !ime.mayRecoverVoiceAudio()) ime.voiceRecoveryEditorEpoch() else null
        captureTextPermission = if (capturePackage != null && capturePrivateEpoch == null) AtomicBoolean(true) else null
        captureResumeId = resume?.id
        captureTranscriptSession = resume?.let { item -> visibleText(SystemClock.elapsedRealtime())
            .firstOrNull { it.audioId == item.id.toString() }?.session }
        pendingResumeReview = null
        lastCheckpoint = null
        textRevision++
        ime.clearAudioRecoveryAccessory()
        if (!ime.mayRecoverVoiceAudio()) return null
        val permitted = AtomicBoolean(true)
        val capturedWall = System.currentTimeMillis()
        val capturedElapsed = SystemClock.elapsedRealtime()
        val w = VoiceRecoveryCheckpointWriter(
            { AndroidVoiceRecoveryStoreFactory.open(ime) { permitted.get() } },
            { AndroidVoiceRecoveryStoreFactory.clock(ime).copy(wall = capturedWall, elapsed = capturedElapsed) }, storage, resume = resume,
            onFinished = { outcome -> main.post {
                VoiceAudioRecoveryDiagnostics.outcome = outcome.status.name
                if (outcome.status == VoiceRecoveryCheckpointWriter.Status.CONFLICT && ime.isInputViewShown)
                    toast(R.string.board_voice_recovery_conflict)
                if (!recording) scan()
            } })
        writer = w
        capturePackage?.let { audioOriginPackages[w.id] = it }
        writerPrivacy = permitted
        origin = Origin(w.id, ime.editorGeneration(), selection, false)
        cachedResult = null
        if (!w.start()) {
            writer = null
            audioOriginPackages.remove(w.id)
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
                   partial: Boolean = true, rejectedBytes: Long = 0L, reviewResumed: Boolean = false) {
        val w = writer
        VoiceAudioRecoveryDiagnostics.rejectedBytes = rejectedBytes
        val textSession = captureTranscriptSession ?: session
        if (reviewResumed && w != null && !partial && !completeText.isNullOrBlank())
            destination()?.let { pendingResumeReview = w.id to it }
        if (privacy) {
            captureTextPermission?.set(false)
            if (capturePrivateEpoch == null && capturePackage != null) removeText(textSession)
            failedText.clearPrivate()
        } else if (remove || immediatelyVerified) {
            if (capturePrivateEpoch != null) failedText.remove(textSession)
            else if (capturePackage != null) removeText(textSession)
        } else if (!completeText.isNullOrBlank()) stageTranscript(session, completeText, partial)
        scheduleTextExpiry()
        writer = null
        captureResumeId = null
        captureTranscriptSession = null
        capturePackage = null
        capturePrivateEpoch = null
        captureTextPermission = null
        lastCheckpoint = null
        recording = false
        if (privacy) writerPrivacy?.set(false)
        writerPrivacy = null
        if (w != null) {
            if (remove || privacy || immediatelyVerified) {
                w.discard()
                revoke(w.id)
                if (origin?.id == w.id) origin = null
                cachedResult = null
            } else {
                w.finish()
                cachedResult = completeText?.takeIf { !partial && it.length <= 262144 }?.let { w.id to it }
            }
        }
        ime.notifySavedVoiceAudioChanged()
        refresh()
        scan()
    }

    fun onEditorLost() {
        pendingResumeReview = null
        main.removeCallbacks(expiry)
        expiryId = null
        cancelRecovery()
        origin = null
        cachedResult = null
        ime.clearAudioRecoveryAccessory()
    }

    fun clearPrivateText() {
        failedText.clearPrivate()
        textRevision++
        scheduleTextExpiry()
        ime.clearAudioRecoveryAccessory()
    }

    fun privacyBoundary() {
        pendingResumeReview = null
        captureResumeId = null
        captureTranscriptSession = null
        captureTextPermission?.set(false)
        capturePackage = null
        capturePrivateEpoch = null
        captureTextPermission = null
        lastCheckpoint = null
        textRevision++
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
        scanText()
        if (recording || scanPending || !ime.mayRecoverVoiceAudio()) return
        scanPending = true
        if (!submit {
            val result = runCatching { AndroidVoiceRecoveryStoreFactory.scan(ime) }
            main.post {
                scanPending = false
                val available = result.getOrNull()
                if (available != null) {
                    val live = available.map { it.id }.toSet()
                    revoked.retainAll(live)
                    if (!recording) audioOriginPackages.keys.retainAll(live)
                }
                records = available.orEmpty().filterNot { it.id in revoked }
                ime.notifySavedVoiceAudioChanged()
                VoiceAudioRecoveryDiagnostics.count = records.size
                VoiceAudioRecoveryDiagnostics.checkpoints = records.firstOrNull()?.checkpointCount ?: 0
                VoiceAudioRecoveryDiagnostics.durationMs = (records.firstOrNull()?.sampleCount ?: 0) * 1000L / 16000L
                refresh()
                val review = pendingResumeReview
                pendingResumeReview = null
                if (review != null && !recording && !busy && current(review.second)) {
                    records.firstOrNull { it.id == review.first && audioAllowed(it, false) }?.let(::recover)
                }
            }
        }) scanPending = false
    }

    /** Legacy/unscoped audio is available only via explicit recovery browsing.
     * Known other-app records are not exposed in this application. */
    private fun audioAllowed(item: VoiceRecoveryCheckpointStore.Recording, manual: Boolean): Boolean {
        if (!ime.mayRecoverVoiceAudio() || item.id in revoked || !isFresh(item)) return false
        val pkg = audioOriginPackages[item.id] ?: failedText.all(SystemClock.elapsedRealtime())
            .firstOrNull { it.audioId == item.id.toString() && it.privateEpoch == null }?.originPackage
        return if (pkg == null) manual else pkg == ime.currentInputEditorInfo?.packageName
    }

    private fun resumeAllowed(item: VoiceRecoveryCheckpointStore.Recording, manual: Boolean): Boolean =
        audioAllowed(item, manual) &&
            VoiceRecoveryCheckpointCodec.remainingCaptureMs(item.sampleCount, item.checkpointCount) >= 40L

    fun hasSavedAudio(): Boolean = records.any { audioAllowed(it, true) }

    fun recoveryOptions(): List<VoiceRecoveryChoice> {
        val existing = recoveryChoices()
        if (existing.isEmpty()) return existing
        val resume = records.filter { resumeAllowed(it, true) }.map {
            VoiceRecoveryChoice("resume:" + it.id, ime.getString(R.string.board_voice_resume_entry,
                it.sampleCount / 16000))
        }
        return resume + existing + VoiceRecoveryChoice("discard-picker", ime.getString(R.string.board_voice_discard_choice))
    }

    private fun prepareResume(item: VoiceRecoveryCheckpointStore.Recording, manual: Boolean) {
        if (recording || busy || !ime.mayShowVoiceAudioRecovery() || !resumeAllowed(item, manual) || item !in records) return
        val d = destination() ?: return
        recovering = item.id
        val job = ++generation
        footer = ime.voiceRecoveryFooter()
        footer?.showDictationProcessing(offline = true)
        refresh()
        if (!submit {
            try {
                val frames = AndroidVoiceRecoveryStoreFactory.open(ime) { generation == job }.read(item)
                if (!main.post {
                    try {
                        if (generation != job || recovering != item.id || !current(d) || !resumeAllowed(item, manual)) {
                            if (generation == job) failed(job, false)
                            return@post
                        }
                        finishJob()
                        if (current(d) && resumeAllowed(item, manual)) onResume(item, frames)
                        else refresh()
                    } finally { frames.forEach { it.fill(0) } }
                }) frames.forEach { it.fill(0) }
            } catch (_: Exception) {
                main.post { if (generation == job) failed(job) }
            }
        }) failed(job)
    }

    fun recoveryChoices(): List<VoiceRecoveryChoice> {
        if (!ime.mayRecoverVoiceText() || recording) return emptyList()
        val now = SystemClock.elapsedRealtime()
        val texts = visibleText(now).map {
            VoiceRecoveryChoice("text:" + it.session, ime.getString(
                if (it.partial) R.string.board_voice_recover_partial_text else R.string.board_voice_recover_complete_text,
                ((now - it.timestamp) / 1000).coerceAtLeast(0)))
        }
        val saved = if (!ime.mayRecoverVoiceAudio()) emptyList() else records.filter {
            audioAllowed(it, true)
        }.map {
            VoiceRecoveryChoice("audio:" + it.id, ime.getString(R.string.board_voice_recover_audio_entry,
                it.sampleCount / 16000, ((now - it.created.elapsed) / 1000).coerceAtLeast(0)))
        }
        return texts + saved
    }

    fun recoverChoice(key: String) {
        if (recording || busy || !ime.mayShowVoiceRecovery()) return
        if (key == "discard-picker") { ime.openVoiceRecoveryChoices(true); return }
        if (key.startsWith("resume:")) {
            records.firstOrNull { "resume:" + it.id == key }?.let { prepareResume(it, true) }
            return
        }
        if (key.startsWith("audio:")) {
            if (!ime.mayShowVoiceAudioRecovery()) return
            records.firstOrNull { "audio:" + it.id == key && audioAllowed(it, true) }?.let(::recover)
            return
        }
        val id = key.removePrefix("text:").toLongOrNull() ?: return
        val item = visibleText(id, SystemClock.elapsedRealtime()) ?: return
        val d = destination() ?: return
        if (d.suffix == null) { toast(R.string.board_voice_destination_changed); return }
        // Read a bounded suffix only on this explicit recovery action. Preview
        // exactly the proposed insertion; never silently replay the entire draft
        // over a long matching prefix or remove an already-present transcript.
        val payload = recoveredPayload(item.text, d) ?: return
        if (payload.isEmpty()) {
            toast(R.string.board_voice_recovery_already_present)
            return
        }
        val job = ++generation
        confirmationPending = true
        if (!ime.confirmAudioRecoveryInsertEditable(payload, item.text, java.util.function.Consumer { edited ->
            if (generation != job || !current(d) || edited.isNullOrBlank() ||
                edited.length > FailedVoiceRecoveryWindow.MAX_CHARS ||
                visibleText(id, SystemClock.elapsedRealtime()) != item ||
                recoveredPayload(item.text, d) != payload) {
                failed(job); return@Consumer
            }
            val verified = runCatching { ime.commitAudioRecoveryText(edited, d.connection, d.epoch, d.start) }.getOrDefault(false)
            if (verified) {
                main.postDelayed({
                    if (generation != job) return@postDelayed
                    val settled = ime.verifyRecoveredVoiceDelivery(edited, d.connection, d.epoch, d.start)
                    finishJob()
                    if (settled) {
                        removeText(id)
                        scheduleTextExpiry()
                        if (!item.partial) item.audioId?.let { raw ->
                            runCatching { UUID.fromString(raw) }.getOrNull()?.let(::revoke)
                        }
                        ime.notifySavedVoiceAudioChanged()
                    } else toast(R.string.board_voice_recovery_uncertain)
                    refresh()
                }, 500L)
            } else {
                finishJob()
                toast(R.string.board_voice_recovery_uncertain)
                refresh()
            }
        }, Runnable { failed(job, false) })) failed(job, false)
    }

    private fun recoveredPayload(text: String, d: Destination): String? {
        if (!current(d)) return null
        val before = runCatching { d.connection.getTextBeforeCursor(minOf(16_384, text.length), 0)?.toString() }.getOrNull()
        if (!current(d)) return null
        return VoiceRecoveryTextPolicy.missingTail(text, before)
    }

    fun discardChoice(key: String) {
        if (recording || busy || !ime.mayRecoverVoiceText()) return
        if (key.startsWith("audio:")) {
            if (!ime.mayRecoverVoiceAudio()) return
            records.firstOrNull { "audio:" + it.id == key && audioAllowed(it, true) }?.let { discard(it, true) }
            return
        }
        val id = key.removePrefix("text:").toLongOrNull() ?: return
        val item = visibleText(id, SystemClock.elapsedRealtime()) ?: return
        removeText(id)
        item.audioId?.let { raw -> runCatching { UUID.fromString(raw) }.getOrNull()?.let(::revoke) }
        scheduleTextExpiry()
        ime.notifySavedVoiceAudioChanged()
        refresh()
    }

    fun recoverOldest() {
        if (!ime.mayShowVoiceAudioRecovery()) return
        records.firstOrNull { audioAllowed(it, true) }?.let(::recover)
    }
    fun discardOldest() {
        if (!ime.mayRecoverVoiceAudio() || busy || recording) return
        records.firstOrNull { audioAllowed(it, true) }?.let { discard(it,true) }
    }

    private fun isFresh(record: VoiceRecoveryCheckpointStore.Recording): Boolean {
        // These records came from an authenticated same-process scan. Reboot
        // cannot occur while this controller lives; use local clocks on the UI path.
        val created = record.created
        return VoiceRecoveryCheckpointCodec.eligible(created,
            VoiceRecoveryCheckpointCodec.Clock(System.currentTimeMillis(),
                SystemClock.elapsedRealtime(), created.boot))
    }

    fun refresh(): Boolean {
        if (recording || !ime.mayShowVoiceRecovery()) {
            ime.clearAudioRecoveryAccessory()
            return false
        }
        val now = SystemClock.elapsedRealtime()
        // Known same-app audio gets the explicit mic+play continuation shortcut.
        // Unscoped recordings remain available only from the recovery picker.
        val resume = if (!busy && ime.mayShowVoiceAudioRecovery())
            records.firstOrNull { resumeAllowed(it, false) } else null
        if (resume != null) {
            val deadline = resume.created.elapsed + VoiceRecoveryCheckpointCodec.RETENTION_MS
            if (expiryId != resume.id) {
                main.removeCallbacks(expiry)
                expiryId = resume.id
                main.postDelayed(expiry, (deadline - now).coerceAtLeast(1))
            }
            return ime.showAudioRecoveryAccessory("resume:" + resume.id, false, deadline,
                Runnable { prepareResume(resume, false) },
                Runnable { ime.openVoiceRecoveryChoices(false) })
        }
        // Prefer a same-app decoded transcript. Its original retention deadline
        // is fixed, even when the keyboard is dismissed and reopened.
        val text = if (recovering == null) visibleText(now).firstOrNull() else null
        if (text != null) {
            main.removeCallbacks(expiry)
            expiryId = null
            val key = "text:" + text.session
            val deadline = text.deadline
            return ime.showAudioRecoveryAccessory(key, false, deadline,
                Runnable {
                    if (recoveryChoices().size > 1) ime.openVoiceRecoveryChoices(false)
                    else recoverChoice(key)
                }, Runnable { ime.openVoiceRecoveryChoices(false) })
        }
        if (!ime.mayShowVoiceAudioRecovery()) {
            ime.clearAudioRecoveryAccessory()
            return false
        }
        val item = records.firstOrNull { it.id == recovering && audioAllowed(it, true) }
            ?: records.firstOrNull { audioAllowed(it, false) }
        if (item == null) {
            ime.clearAudioRecoveryAccessory()
            return false
        }
        // Unresolved audio is available for the authenticated store's finite
        // retention period, not a 60-second presentation-only timeout.
        val deadline = item.created.elapsed + VoiceRecoveryCheckpointCodec.RETENTION_MS
        if (expiryId != item.id) {
            main.removeCallbacks(expiry)
            expiryId = item.id
            main.postDelayed(expiry, (deadline - now).coerceAtLeast(1))
        }
        if (now >= deadline) {
            ime.clearAudioRecoveryAccessory()
            return false
        }
        return ime.showAudioRecoveryAccessory(item.id.toString(), recovering != null && !confirmationPending, deadline,
            Runnable {
                if (SystemClock.elapsedRealtime() < deadline && audioAllowed(item, false)) {
                    if (recoveryChoices().size > 1) ime.openVoiceRecoveryChoices(false)
                    else recover(item)
                }
            },
            Runnable { ime.openVoiceRecoveryChoices(false) })
    }

    private fun destination(): Destination? {
        if (!ime.mayShowVoiceRecovery()) return null
        val c = ime.currentInputConnection ?: return null
        val rich = ime.mInputLogic.mConnection
        val start = rich.expectedSelectionStart
        if (start < 0 || start != rich.expectedSelectionEnd) return null
        val suffix = runCatching { c.getTextBeforeCursor(32, 0)?.toString() }.getOrNull()
        return Destination(c, ime.editorGeneration(), ime.voiceRecoverySelectionGeneration(), start, suffix)
    }
    private fun current(d: Destination): Boolean {
        if (!ime.mayShowVoiceRecovery() || ime.currentInputConnection !== d.connection ||
            ime.editorGeneration() != d.epoch || ime.voiceRecoverySelectionGeneration() != d.selectionEpoch) return false
        val rich = ime.mInputLogic.mConnection
        return d.suffix != null && rich.expectedSelectionStart == d.start && rich.expectedSelectionEnd == d.start &&
            runCatching { d.connection.getTextBeforeCursor(32, 0)?.toString() == d.suffix }.getOrDefault(false)
    }

    private fun recover(item: VoiceRecoveryCheckpointStore.Recording) {
        if (recording || busy || !ime.mayShowVoiceAudioRecovery() || !audioAllowed(item, true) || item !in records) return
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
        // Explicit saved-audio replay does not train per-app mic reuse.
        helium314.keyboard.latin.voice.AdaptiveVoiceRetention.noteUse(ime, null)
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
        // Audio may outlive the original editor or process. Every replay needs
        // an explicit preview, even when the original destination looks intact.
        val payload = recoveredPayload(text, d) ?: run { failed(job); return }
        if (payload.isEmpty()) {
            finishJob()
            toast(R.string.board_voice_recovery_already_present)
            refresh()
            return
        }
        footer?.showDictationProcessing(false)
        footer = null
        fun insert(edited: String?) {
            if (generation != job || recovering != item.id || item.id in revoked || !isFresh(item) ||
                edited.isNullOrBlank() || edited.length > FailedVoiceRecoveryWindow.MAX_CHARS ||
                !ime.mayShowVoiceAudioRecovery() || !current(d) || recoveredPayload(text, d) != payload) {
                failed(job); return
            }
            val verified = runCatching { ime.commitAudioRecoveryText(edited, d.connection, d.epoch, d.start) }.getOrDefault(false)
            if (verified) {
                main.postDelayed({
                    if (generation != job) return@postDelayed
                    val settled = ime.verifyRecoveredVoiceDelivery(edited, d.connection, d.epoch, d.start)
                    finishJob()
                    if (settled) {
                        VoiceAudioRecoveryDiagnostics.outcome = "INSERTED"
                        failedText.all(SystemClock.elapsedRealtime()).filter { it.audioId == item.id.toString() }
                            .forEach { removeText(it.session) }
                        scheduleTextExpiry()
                        revoke(item.id)
                    } else {
                        VoiceAudioRecoveryDiagnostics.outcome = "INSERT_UNCERTAIN"
                        toast(R.string.board_voice_recovery_uncertain)
                    }
                    refresh()
                }, 500L)
            } else {
                finishJob()
                origin?.takeIf { it.id == item.id }?.partial = true
                VoiceAudioRecoveryDiagnostics.outcome = "INSERT_UNCERTAIN"
                toast(R.string.board_voice_recovery_uncertain)
                refresh()
            }
        }
        confirmationPending = true
        refresh()
        if (!ime.confirmAudioRecoveryInsertEditable(payload, text, java.util.function.Consumer { insert(it) },
                Runnable { failed(job, false) })) failed(job, false)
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
        failedText.all(SystemClock.elapsedRealtime()).filter { it.audioId == item.id.toString() }
            .forEach { removeText(it.session) }
        scheduleTextExpiry()
        revoke(item.id)
    }

    private fun revoke(id: UUID) {
        revoked.add(id)
        audioOriginPackages.remove(id)
        if (cachedResult?.first == id) cachedResult = null
        records = records.filterNot { it.id == id }
        ime.notifySavedVoiceAudioChanged()
        ime.clearAudioRecoveryAccessory()
        if (!submit {
            val result = runCatching { AndroidVoiceRecoveryStoreFactory.revoke(ime, id) }
            main.post {
                VoiceAudioRecoveryDiagnostics.outcome = if (result.isSuccess) "REVOKED" else "REVOKE_FAILED"
                if (result.isSuccess) { revoked.remove(id) }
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
        private val textStorage = ThreadPoolExecutor(1, 1, 30L, TimeUnit.SECONDS,
            ArrayBlockingQueue(16), { work ->
                Thread(work, "brrBoard-text-recovery").apply { isDaemon = true }
            }).apply { allowCoreThreadTimeOut(true) }
        private fun submitText(work: () -> Unit): Boolean = try {
            textStorage.execute { work() }
            true
        } catch (_: RejectedExecutionException) { false }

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
