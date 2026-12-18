// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.Manifest
import android.content.pm.PackageManager
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.Toast
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.InputTypeUtils
import helium314.keyboard.latin.voice.OfflineVoiceEngine
import helium314.keyboard.latin.voice.AdaptiveVoiceRetention
import helium314.keyboard.latin.voice.PrivateVoiceStreamingPipeline
import helium314.keyboard.latin.voice.VoiceModelChoice
import helium314.keyboard.latin.voice.VoiceTranscriptDeliveryPolicy
import helium314.keyboard.latin.voice.VoiceCaptureNoiseReduction
import helium314.keyboard.latin.voice.VoiceSessionCrashTrail
import helium314.keyboard.latin.voice.VoiceNoiseChoice
import helium314.keyboard.latin.voice.VoiceGesturePreferences
import helium314.keyboard.latin.voice.VoiceStopMetrics
import helium314.keyboard.latin.voice.VoiceRecoveryCheckpointCodec
import helium314.keyboard.latin.voice.VoiceRecoveryCheckpointStore

/**
 * The blue press-and-hold path belongs wholly to brrBoard. No SpeechRecognizer, IPC, WAV,
 * network request or other dictation app is involved. A held mic captures once; release
 * ends it, and a private background worker returns one English transcript to this editor.
 * Pause-bounded PCM windows are cleaned and decoded while capture continues. Outside
 * Incognito, verified batches update one composing span in the captured editor; Incognito
 * receives only the final transcript after Stop.
 */
internal class OfflineBoardDictation(private val ime: LatinIME) {
    private enum class Phase { IDLE, STARTING, CAPTURING, DECODING, FINALIZING, VERIFYING }
    // LatinIME constructs this member before Service.attachBaseContext(). Initializing the
    // singleton here dereferences a null applicationContext in Robolectric and cold startup.
    // Resolve it on first offline action, after the IME has an attached Android Context.
    private var phase = Phase.IDLE
    private val recovery = VoiceAudioRecoveryController(ime, ::resumeCapture)
    private var source: KeyboardPcmAudioSource? = null
    private var streaming: PrivateVoiceStreamingPipeline? = null
    private var footer: BoardFooterView? = null
    private var originalConnection: InputConnection? = null
    private var originalEditorInfo: EditorInfo? = null
    private var originalEditorGeneration = -1L
    private var originalSelectionStart = -1
    private var originalSelectionEnd = -1
    private var autoSendOnComplete = false
    private var composingVoiceDraft = ""
    private var originalUndoCapture: helium314.keyboard.latin.inputlogic.InputLogic.ContextEditCapture? = null
    private var liveDraftRejected = false
    private var latestRecognized = ""
    private var recoveryEligible = false
    private var persistentRecovery = false
    private var privateRecoveryEpoch: Long? = null
    private var detachedForRecovery = false
    private var resumedFromAudio = false
    private var observedSelection = -1
    private var observedCompositionStart = -1
    private var observedCompositionEnd = -1
    private var generation = android.os.SystemClock.elapsedRealtimeNanos().coerceAtLeast(0L)
    private var settlement: Runnable? = null
    private var countdown: Runnable? = null

    private fun clearCountdown() {
        countdown?.let { ime.mHandler.removeCallbacks(it) }
        countdown = null
        footer?.setVoiceCountdown(null)
    }

    private fun startCountdown(session: Long) {
        clearCountdown()
        val task = object : Runnable {
            override fun run() {
                if (generation != session || phase != Phase.CAPTURING || countdown !== this) return
                val deadline = source?.captureDeadlineElapsedMs ?: 0L
                val now = android.os.SystemClock.elapsedRealtime()
                val quiet = streaming?.silenceRemainingMs(now)
                if (deadline > 0L) {
                    footer?.setVoiceCountdown(VoiceCountdownPolicy.warning(deadline - now, quiet))
                    if (quiet == 0L) {
                        // Automatic endpointing is a normal non-destructive Stop.
                        // Never auto-send because a timer, rather than the user, stopped capture.
                        autoSendOnComplete = false
                        stop()
                        return
                    }
                }
                ime.mHandler.postDelayed(this, 200L)
            }
        }
        countdown = task
        task.run()
    }
    private var recognizedIncomplete = true
    private var rejectedPcmBytes = 0L
    private var retentionLearningPackage: String? = null

    fun toggle(root: View?) {
        when (phase) {
            Phase.IDLE -> start(root)
            Phase.STARTING, Phase.CAPTURING -> stop()
            Phase.DECODING, Phase.FINALIZING, Phase.VERIFYING -> Unit // Ordinary Stop never discards.
        }
    }

    fun start(root: View?, holdToTalk: Boolean = false) = startInternal(root, holdToTalk, null, emptyList())

    private fun resumeCapture(recording: VoiceRecoveryCheckpointStore.Recording, frames: List<ByteArray>) =
        startInternal(null, false, recording, frames)

    private fun startInternal(root: View?, holdToTalk: Boolean,
        resume: VoiceRecoveryCheckpointStore.Recording?, frames: List<ByteArray>) {
        if (phase != Phase.IDLE || recovery.busy) return
        val remainingMs = if (resume == null) KeyboardPcmAudioSource.MAX_CAPTURE_MS
            else VoiceRecoveryCheckpointCodec.remainingCaptureMs(resume.sampleCount, resume.checkpointCount)
        if (resume != null && (remainingMs < 40L || !ime.mayShowVoiceAudioRecovery() ||
            frames.sumOf { it.size.toLong() } != resume.sampleCount * 2L)) return
        val requestedAt = android.os.SystemClock.elapsedRealtime()
        val info = ime.currentInputEditorInfo ?: return
        val connection = ime.currentInputConnection ?: return
        val currentFooter = (root?.findViewById<BoardFooterView>(R.id.board_footer)
            ?: if (resume != null) ime.voiceRecoveryFooter() else null) ?: return
        if (!ime.isInputViewShown || !Settings.getValues().mShowsVoiceInputKey || !isAllowed(info) ||
            !ime.mayStartVoiceDictation()) return
        val rich = ime.mInputLogic.mConnection
        // Paste-to-attachment conversion can invalidate or move even a previously
        // collapsed cached caret. Check live evidence on the explicit mic tap.
        if (!rich.refreshVoiceStartCaret(connection)) {
            currentFooter.showDictationError(R.string.board_voice_destination_changed)
            return
        }
        val start = rich.expectedSelectionStart
        val end = rich.expectedSelectionEnd
        // A delayed result must never overwrite selected text or commit into
        // an editor that cannot report a stable caret position.
        if (start < 0 || start != end || ime.currentInputConnection !== connection ||
            ime.currentInputEditorInfo !== info) {
            currentFooter.showDictationError(R.string.board_voice_destination_changed)
            return
        }
        if (ime.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            currentFooter.showDictationError(R.string.board_voice_permission_missing)
            return
        }
        // Never start a second audio capture or warm an ASR model while Android
        // has reported an ongoing voice/video call. OEM microphone isolation is
        // not a reliable contract on every device.
        if (VoiceCaptureNoiseReduction.callIsActive(ime)) {
            OfflineVoiceEngine.purgeIdle("call")
            currentFooter.showDictationError(R.string.board_voice_offline_failed)
            return
        }
        val modelPack = VoiceModelChoice.active(ime)
        if (modelPack == null) {
            val message = R.string.board_voice_offline_model_missing
            currentFooter.showDictationError(message)
            Toast.makeText(ime, message, Toast.LENGTH_LONG).show()
            return
        }
        ime.clearVoiceRetryAccessory()
        val selectedEngine = OfflineVoiceEngine.forKeyboard(ime, modelPack)
        VoiceStopMetrics.begin(!Settings.getValues().mIncognitoModeEnabled)
        generation++
        val id = generation
        originalConnection = connection
        originalEditorInfo = info
        originalEditorGeneration = ime.editorGeneration()
        originalSelectionStart = start
        originalSelectionEnd = end
        originalUndoCapture=ime.mInputLogic.captureContextEdit()
        autoSendOnComplete = resume == null && holdToTalk && VoiceGesturePreferences.isHoldAutoSendEnabled(ime) &&
            !Settings.getValues().mIncognitoModeEnabled
        footer = currentFooter
        composingVoiceDraft = ""
        liveDraftRejected = false
        latestRecognized = ""
        recognizedIncomplete = true
        rejectedPcmBytes = 0L
        detachedForRecovery = false
        resumedFromAudio = resume != null
        recoveryEligible = ime.mayRecoverVoiceText()
        persistentRecovery = ime.mayRecoverVoiceAudio()
        privateRecoveryEpoch = if (recoveryEligible && !persistentRecovery) ime.voiceRecoveryEditorEpoch() else null
        observedSelection = -1
        observedCompositionStart = -1
        observedCompositionEnd = -1
        var incompleteBatch = false
        val pipeline = PrivateVoiceStreamingPipeline(ime, selectedEngine,
            VoiceNoiseChoice.selected(ime), onDone = { result ->
            if (generation == id) {
                if (phase == Phase.DECODING) onTranscriptionCompleted(result, id, connection, incompleteBatch, selectedEngine)
                else if (result.isFailure) fail(R.string.board_voice_offline_failed)
            }
        }, onPartialText = { partial ->
            if (generation == id && phase != Phase.IDLE) {
                if (partial.isNotBlank() && !containsDevanagari(partial)) {
                    latestRecognized = partial
                    if (recoveryEligible) recovery.stageTranscript(id, partial, true)
                }
                // No interim host mutation in restricted privacy modes.
                if (persistentRecovery && !resumedFromAudio) updateComposingDraft(connection, partial)
            }
        }, onIncomplete = {
            if (generation == id) incompleteBatch = true
        }, detectSilence = true, replayBytes = (resume?.sampleCount ?: 0) * 2L)
        streaming = pipeline
        phase = Phase.STARTING
        ime.onBoardDictationLifecycle(true)
        VoiceSessionCrashTrail.begin(ime) // No-op unless the owner armed one real-mic test.
        currentFooter.clearContextAction()
        currentFooter.clearDictationError()
        currentFooter.showDictationStatus(R.string.board_voice_starting)
        currentFooter.setDictationCancelAvailable(true, offline = true)
        val meter=VoiceVisualMeter(responsive = true)
        currentFooter.installVoiceMeter(meter)
        val firstPcm = java.util.concurrent.atomic.AtomicBoolean(false)
        val rejected = java.util.concurrent.atomic.AtomicLong(0L)
        val checkpoint = recovery.beginCapture(start, resume)
        if (resume != null && checkpoint == null) {
            fail(R.string.board_voice_recovery_failed)
            return
        }
        // The authenticated prefix is decoded in order, before any new PCM.
        // append() copies each frame; the recovery worker then wipes its buffers.
        frames.forEach { pipeline.append(it, it.size) }
        val capture = KeyboardPcmAudioSource(
            context = ime,
            onRecordingStarted = {
                if (generation == id && phase == Phase.STARTING) {
                    if (!sameEditor(connection)) cancel() else {
                        VoiceSessionCrashTrail.note(ime, "MIC_READY")
                        phase = Phase.CAPTURING
                        if (resume == null) {
                            retentionLearningPackage = info.packageName.takeIf {
                                ime.mayRecoverVoiceAudio() && Settings.getValues().mUsePersonalizedDicts
                            }
                            AdaptiveVoiceRetention.noteUse(ime, retentionLearningPackage)
                        } else AdaptiveVoiceRetention.noteUse(ime, null)
                        footer?.showDictationActive(true, offline = true)
                        footer?.showDictationStatus(R.string.board_voice_offline_listening)
                        startCountdown(id)
                    }
                }
            },
            onCaptureFailure = {
                if (generation == id) {
                    VoiceSessionCrashTrail.note(ime, "FAILED")
                    if (recoveryEligible && (firstPcm.get() || resumedFromAudio) &&
                        (phase == Phase.STARTING || phase == Phase.CAPTURING || phase == Phase.DECODING)) {
                        // AudioRecord has released ownership. Drain the existing PCM
                        // but do not write a transcript into the now-interrupted editor.
                        autoSendOnComplete = false
                        detachedForRecovery = true
                        stop()
                    } else fail(R.string.board_voice_offline_failed)
                }
            },
            onPcmFrame = { bytes, count ->
                val audible = meter.accept(bytes,count)
                pipeline.noteCapturedAudio(count, audible)
                if (count > 0 && firstPcm.compareAndSet(false, true))
                    helium314.keyboard.latin.voice.VoiceDenoiseMetrics.microphoneStarted(
                        android.os.SystemClock.elapsedRealtime() - requestedAt)
                if (checkpoint != null && !checkpoint.append(bytes, count)) rejected.addAndGet(count.toLong())
                pipeline.append(bytes, count)
            },
            onCaptureFinished = { if (generation == id) {
                rejectedPcmBytes = rejected.get()
                finishCapture()
            } },
            toBrrSpeak = false,
            maxCaptureMs = remainingMs,
        )
        source = capture
        // Open the microphone first. The audio worker warms models only after real PCM arrives.
        capture.start()
    }

    fun stop() {
        when (phase) {
            Phase.IDLE, Phase.DECODING, Phase.FINALIZING, Phase.VERIFYING -> return
            Phase.STARTING, Phase.CAPTURING -> {
                phase = Phase.DECODING
                clearCountdown()
                VoiceStopMetrics.stop()
                source?.stop()
            }
        }
    }

    private fun finishCapture() {
        if (phase == Phase.CAPTURING) {
            // The 170s recording cap is a normal end, not a discarded take.
            autoSendOnComplete = false
            phase = Phase.DECODING
            VoiceStopMetrics.stop()
        }
        if (phase == Phase.FINALIZING || phase == Phase.VERIFYING || phase == Phase.IDLE) return
        if (phase != Phase.DECODING) {
            cancel()
            return
        }
        clearCountdown()
        footer?.showDictationProcessing(offline = true)
        VoiceStopMetrics.captureReleased()
        VoiceSessionCrashTrail.note(ime, "MIC_CAPTURE_STOPPED")
        source = null
        recovery.captureFinished()
        streaming?.finishCapture()
    }

    private fun onTranscriptionCompleted(answer: Result<String>, id: Long,
                                         connection: InputConnection, incomplete: Boolean, engine: OfflineVoiceEngine) {
            if (id != generation || phase != Phase.DECODING) return
            VoiceStopMetrics.resultReady()
            if (ime.isVoiceRecoveryDeviceLocked()) { onScreenOff(); return }
            val validEditor = sameEditor(connection)
            val finalPhrase = answer.getOrNull().orEmpty().trim()
            val finalValid = finalPhrase.isNotBlank() && !containsDevanagari(finalPhrase)
            val phrase = if (finalValid) finalPhrase else latestRecognized
            val partialResult = incomplete || !finalValid || answer.isFailure
            recognizedIncomplete = partialResult
            latestRecognized = phrase
            if ((privateRecoveryEpoch != null && privateRecoveryEpoch != ime.voiceRecoveryEditorEpoch()) ||
                (validEditor && (!ime.mayStartVoiceDictation() || (recoveryEligible &&
                    (!ime.mayRecoverVoiceText() || persistentRecovery != ime.mayRecoverVoiceAudio()))))) {
                invalidatePrivateRecovery()
                return
            }
            if (recoveryEligible) recovery.stageTranscript(id, phrase, partialResult)
            if (id != generation) return
            phase = Phase.FINALIZING
            val validDestination = validEditor &&
                (destinationUnchanged() || composingDraftStillAtOriginalCursor())
            val outcome = VoiceTranscriptDeliveryPolicy.choose(
                detached = detachedForRecovery || resumedFromAudio,
                sameEditor = validEditor,
                sameSelection = validDestination,
                validTranscript = phrase.isNotEmpty() && !containsDevanagari(phrase),
            )
            VoiceSessionCrashTrail.note(ime, "RESULT_CHECK")
            // Completion means the private recognition pipeline returned;
            // it does not record the transcript, editor, or insertion contents.
            VoiceSessionCrashTrail.note(ime, if (answer.isSuccess) "COMPLETE" else "FAILED")
            val statusFooter = footer
            val hadLiveDraft = composingVoiceDraft.isNotEmpty()
            val insert = outcome == VoiceTranscriptDeliveryPolicy.Outcome.INSERT
            val verified = if (insert) {
                recovery.partialWritten() // Dispatch can become ambiguous even before a host receipt.
                runCatching {
                    if (hadLiveDraft) ime.commitExistingVoiceDraftWithReceipt(phrase, composingVoiceDraft,
                        connection, originalEditorGeneration, originalSelectionStart, observedOwnedComposition(), originalUndoCapture)
                    else if (!liveDraftRejected) ime.commitFinalVoiceWithReceipt(phrase, false, connection,
                        originalEditorGeneration, originalSelectionStart, originalUndoCapture)
                    else false // An earlier composing mutation may have reached the host despite rejection.
                }.getOrDefault(false)
            } else false
            if (insert) VoiceStopMetrics.dispatchReturned()
            if (id != generation) return
            if (!verified || !sameEditor(connection)) {
                val resumed = resumedFromAudio
                finish(OfflineDictationExit.OTHER, completeText = phrase)
                if (phrase.isNotBlank() && validEditor) recovery.refresh()
                if (validEditor && (!resumed || partialResult)) statusFooter?.showDictationError(if (partialResult)
                    R.string.board_voice_partial_transcript else R.string.board_voice_recovery_uncertain)
                return
            }
            // Immediate readback is insufficient for a host that reconciles its editor later.
            phase = Phase.VERIFYING
            val anchor = originalSelectionStart
            val epoch = originalEditorGeneration
            val expected = ime.mInputLogic.mConnection.expectedSelectionStart
            val exact = if (!hadLiveDraft && expected == anchor + phrase.length + 1) " $phrase" else phrase
            val shouldSend = OfflineDictationAutoSendPolicy.shouldSend(
                requested = autoSendOnComplete && !partialResult, validDestination = true,
                privateMode = Settings.getValues().mIncognitoModeEnabled, imeOptions = originalEditorInfo?.imeOptions ?: 0)
            var consecutiveMatches = 0
            var checks = 0
            val task = object : Runnable {
                override fun run() {
                    if (id != generation || phase != Phase.VERIFYING) return
                    val match = sameEditor(connection) && ime.mInputLogic.mConnection.verifySettledVoiceText(
                        connection, anchor, exact, observedSelection, observedCompositionStart, observedCompositionEnd)
                    checks++
                    consecutiveMatches = if (match) consecutiveMatches + 1 else 0
                    val settled = consecutiveMatches >= 2
                    // Permit one transient initial readback mismatch, but still
                    // require two consecutive exact observations. Never replay text.
                    if (!settled && checks < 3 && sameEditor(connection)) {
                        ime.mHandler.postDelayed(this, 500L)
                        return
                    }
                    val send = settled && shouldSend && checks == 2 && sameEditor(connection)
                    if (settled && !partialResult) engine.onVerifiedDelivery()
                    finish(OfflineDictationExit.OTHER, successful = settled && !partialResult, completeText = phrase)
                    if (settled && !partialResult && sameEditor(connection))
                        ime.onVerifiedBoardDictation(connection, epoch)
                    if ((!settled || partialResult) && phrase.isNotBlank() && validEditor)
                        recovery.refresh()
                    if (partialResult) statusFooter?.showDictationError(R.string.board_voice_partial_transcript)
                    else if (!settled) statusFooter?.showDictationError(R.string.board_voice_recovery_uncertain)
                    if (send && ime.currentInputConnection === connection && ime.isInputViewShown &&
                        ime.editorGeneration() == epoch && ime.mayRecoverVoiceAudio())
                        connection.performEditorAction(EditorInfo.IME_ACTION_SEND)
                }
            }
            settlement = task
            ime.mHandler.postDelayed(task, 150L)
    }

    /** Only an explicit Cancel/mic-discard gesture may play the discard feedback. */
    fun cancelFromUser() = finish(OfflineDictationExit.USER_CANCEL)

    /** Editor loss, IME dismissal, failures and successful commits never imply Cancel. */
    fun cancel() = finish(OfflineDictationExit.OTHER)

    /** Stop requesting microphone frames at an editor boundary, but drain
     * already captured normal-mode audio without ever writing to a detached editor. */
    fun onEditorLost() {
        if (ime.isVoiceRecoveryDeviceLocked()) {
            onScreenOff()
        } else if (privateRecoveryEpoch != null && privateRecoveryEpoch != ime.voiceRecoveryEditorEpoch()) {
            invalidatePrivateRecovery()
        } else if (recoveryEligible && (phase == Phase.STARTING || phase == Phase.CAPTURING || phase == Phase.DECODING)) {
            if (!detachedForRecovery) {
                detachedForRecovery = true
                autoSendOnComplete = false
                footer?.showDictationActive(false)
                footer?.showDictationProcessing(false)
                footer?.setDictationCancelAvailable(false)
                footer?.clearDictationError()
                footer = null
                ime.onBoardDictationLifecycle(false)
                stop()
            }
        } else cancel()
        recovery.onEditorLost()
    }

    fun onActualEditorBoundary() {
        if (privateRecoveryEpoch != null) invalidatePrivateRecovery() else {
            recovery.clearPrivateText()
            onEditorLost()
        }
    }

    fun onScreenOff() {
        // Ordinary already-encrypted checkpoints survive screen off. Private
        // text is still revoked at its existing hard privacy boundary.
        if (persistentRecovery && phase != Phase.IDLE) {
            detachedForRecovery = true
            autoSendOnComplete = false
            finish(OfflineDictationExit.OTHER)
            recovery.privacyBoundary()
        } else invalidatePrivateRecovery()
    }

    fun onServiceDestroyed() {
        if (ime.isVoiceRecoveryDeviceLocked()) onScreenOff()
        else if (privateRecoveryEpoch != null) invalidatePrivateRecovery() else cancel()
        recovery.privacyBoundary()
    }

    fun isForegroundActive(): Boolean = phase != Phase.IDLE && !detachedForRecovery

    fun invalidatePrivateRecovery() {
        finish(OfflineDictationExit.OTHER, privacy = true)
        recovery.privacyBoundary()
    }

    fun scanRecovery() = recovery.scan()
    fun refreshRecoveryAccessory(): Boolean = recovery.refresh()
    fun hasSavedAudio(): Boolean = recovery.hasSavedAudio()
    fun recoverSavedAudio() = recovery.recoverOldest()
    fun discardSavedAudio() = recovery.discardOldest()
    fun recoveryChoices() = recovery.recoveryChoices()
    fun recoveryOptions() = recovery.recoveryOptions()
    fun recoverChoice(key: String) = recovery.recoverChoice(key)
    fun discardChoice(key: String) = recovery.discardChoice(key)

    private fun finish(reason: OfflineDictationExit,
                       successful: Boolean = false, completeText: String? = null,
                       privacy: Boolean = false) {
        val wasActive = phase != Phase.IDLE
        val wasProcessing = (phase == Phase.DECODING || phase == Phase.FINALIZING || phase == Phase.VERIFYING) && source == null
        val session = generation
        settlement?.let { ime.mHandler.removeCallbacks(it) }
        settlement = null
        clearCountdown()
        generation++ // Revoke asynchronous ownership before stopping workers.
        val explicitDiscard = OfflineDictationFeedbackPolicy.showDiscard(reason, wasActive)
        val reviewResumed = resumedFromAudio && !detachedForRecovery && !privacy && !explicitDiscard &&
            phase == Phase.FINALIZING && !recognizedIncomplete && !completeText.isNullOrBlank()
        source?.close() // Stop requesting microphone frames before touching a possibly dead editor.
        source = null
        if (explicitDiscard) {
            VoiceSessionCrashTrail.note(ime, "CANCELLED")
            // One session-owned confirmation for tap, hold-release and TalkBack.
            // A system/editor shutdown must never masquerade as a user discard.
            AudioAndHapticFeedbackManager.getInstance().performImportantActionConfirmation()
        }
        val statusFooter = footer
        // Only deliberate discard may remove a verified, still-owned composing range.
        if (explicitDiscard && !privacy && composingVoiceDraft.isNotEmpty() && originalConnection != null &&
            sameEditor(originalConnection!!) && observedOwnedComposition() && composingDraftStillAtOriginalCursor()) {
            runCatching {
                val rich = ime.mInputLogic.mConnection
                rich.beginBatchEdit()
                try {
                    if (rich.setVoiceComposingText(originalSelectionStart, composingVoiceDraft, ""))
                        rich.finishComposingText()
                } finally {
                    rich.endBatchEdit()
                }
            }
        }
        // If an interrupted session still owns a verified draft, end its span without
        // reinserting or deleting it so ordinary typing cannot replace that draft.
        if (!explicitDiscard && !privacy && !successful && (phase == Phase.STARTING || phase == Phase.CAPTURING || phase == Phase.DECODING) && composingVoiceDraft.isNotEmpty() &&
            originalConnection?.let { sameEditor(it) } == true && composingDraftStillAtOriginalCursor()) {
            runCatching { ime.mInputLogic.mConnection.finalizeVoiceDraft(originalConnection,
                originalSelectionStart, composingVoiceDraft, composingVoiceDraft, observedOwnedComposition()) }
        }
        val recoverable = if (recoveryEligible && !privacy && !explicitDiscard)
            completeText ?: latestRecognized.takeIf { it.isNotBlank() } else null
        composingVoiceDraft = ""
        latestRecognized = ""
        recoveryEligible = false
        persistentRecovery = false
        privateRecoveryEpoch = null
        detachedForRecovery = false
        resumedFromAudio = false
        observedSelection = -1
        observedCompositionStart = -1
        observedCompositionEnd = -1
        liveDraftRejected = false
        phase = Phase.IDLE
        if (wasActive) ime.onBoardDictationLifecycle(false)
        streaming?.cancel()
        streaming = null
        val learnedPackage = retentionLearningPackage
        retentionLearningPackage = null
        if (learnedPackage != null && !privacy) AdaptiveVoiceRetention.noteEnd(ime, learnedPackage)
        if (wasActive) recovery.endCapture(explicitDiscard, recoverable, privacy, successful,
            session, recognizedIncomplete, rejectedPcmBytes, reviewResumed)
        originalConnection = null
        originalEditorInfo = null
        originalEditorGeneration = -1L
        originalSelectionStart = -1
        originalSelectionEnd = -1
        originalUndoCapture=null
        autoSendOnComplete = false
        statusFooter?.showDictationActive(false)
        statusFooter?.showDictationProcessing(false)
        statusFooter?.setDictationCancelAvailable(false)
        // The old Cancel/Transcribing label was never dismissed on success or
        // cancel. Clear it synchronously before the next editor can be shown.
        statusFooter?.clearDictationError()
        footer = null
        if (explicitDiscard) {
            statusFooter?.showDictationDiscarded(wasProcessing)
        }
    }

    private fun fail(message: Int) {
        val f = footer
        val eligible = originalConnection?.let { sameEditor(it) } == true
        VoiceSessionCrashTrail.note(ime, "FAILED")
        cancel()
        f?.showDictationError(message)
        if (eligible && message == R.string.board_voice_offline_failed) recovery.refresh()
    }

    private fun sameEditor(connection: InputConnection): Boolean =
        !detachedForRecovery && ime.isInputViewShown && ime.currentInputConnection === connection &&
            originalConnection === connection &&
            ime.currentInputEditorInfo === originalEditorInfo &&
            ime.editorGeneration() == originalEditorGeneration

    private fun destinationUnchanged(): Boolean {
        val rich = ime.mInputLogic.mConnection
        return rich.expectedSelectionStart == originalSelectionStart &&
            rich.expectedSelectionEnd == originalSelectionEnd
    }

    fun observeSelection(start: Int, end: Int, composingStart: Int, composingEnd: Int) {
        if (phase == Phase.IDLE || originalConnection?.let { sameEditor(it) } != true) return
        observedSelection = if (start == end) start else -1
        observedCompositionStart = composingStart
        observedCompositionEnd = composingEnd
    }

    private fun observedOwnedComposition(): Boolean = composingVoiceDraft.isNotEmpty() &&
        observedSelection == originalSelectionStart + composingVoiceDraft.length &&
        observedCompositionStart == originalSelectionStart && observedCompositionEnd == observedSelection

    private fun composingDraftStillAtOriginalCursor(): Boolean {
        if (composingVoiceDraft.isEmpty()) return false
        val rich = ime.mInputLogic.mConnection
        val expected = originalSelectionStart + composingVoiceDraft.length
        if (rich.expectedSelectionStart != expected || rich.expectedSelectionEnd != expected) return false
        // Revalidate the captured editor, selection, and exact composing text:
        // a same-length manual edit can leave the caret at the expected offset.
        return runCatching {
            composingVoiceDraft.length <= 16_384 &&
                originalConnection?.getTextBeforeCursor(composingVoiceDraft.length, 0)?.toString() == composingVoiceDraft
        }.getOrDefault(false)
    }

    private fun updateComposingDraft(connection: InputConnection, text: String) {
        // Deliver completed batches during Stop drain with the same editor/range guard.
        if ((phase != Phase.CAPTURING && phase != Phase.DECODING) || liveDraftRejected ||
            text == composingVoiceDraft || !sameEditor(connection)) return
        val destinationSafe = if (composingVoiceDraft.isEmpty()) destinationUnchanged()
            else composingDraftStillAtOriginalCursor()
        if (!destinationSafe) {
            // Preserve the recognized result independently of presentation. Do not
            // terminate the recognizer merely because readback is unavailable.
            liveDraftRejected = true
            return
        }
        if (composingVoiceDraft.isNotEmpty() && !observedOwnedComposition()) return
        // Bypassing RichInputConnection makes our own selection update look like a
        // user cursor move. InputLogic then finishes the composition and the next
        // batch cancels the whole microphone session. Keep the editor and cache in
        // the same transaction, so an interim result never acts as Stop.
        ime.onBoardDictationDraft()
        val rich = ime.mInputLogic.mConnection
        rich.beginBatchEdit()
        try {
            if (composingVoiceDraft.isEmpty()) ime.mInputLogic.preparePrivateVoiceDraft()
            recovery.partialWritten() // False/exception is not proof that the host did nothing.
            if (rich.setVoiceComposingText(originalSelectionStart, composingVoiceDraft, text)) {
                composingVoiceDraft = text
                if (phase == Phase.DECODING) VoiceStopMetrics.drainPartial()
            } else {
                // Editors can reject composing spans. Keep recording and defer delivery
                // to Stop, rather than repeatedly attempting an unsupported live write.
                liveDraftRejected = true
            }
        } finally {
            rich.endBatchEdit()
        }
    }

    private fun isAllowed(info: EditorInfo): Boolean =
        info.inputType != 0 &&
            !InputTypeUtils.isPasswordInputType(info.inputType) &&
            !InputTypeUtils.isVisiblePasswordInputType(info.inputType)

    private fun containsDevanagari(text: String): Boolean = text.any {
        it in '\u0900'..'\u097F' || it in '\uA8E0'..'\uA8FF'
    }

}
