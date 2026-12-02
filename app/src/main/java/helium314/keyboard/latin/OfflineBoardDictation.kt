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
import helium314.keyboard.latin.voice.PrivateVoiceStreamingPipeline
import helium314.keyboard.latin.voice.VoiceModelChoice
import helium314.keyboard.latin.voice.VoiceTranscriptDeliveryPolicy
import helium314.keyboard.latin.voice.VoiceCaptureNoiseReduction
import helium314.keyboard.latin.voice.VoiceSessionCrashTrail
import helium314.keyboard.latin.voice.VoiceNoiseChoice
import helium314.keyboard.latin.voice.VoiceGesturePreferences
import helium314.keyboard.latin.voice.VoiceStopMetrics

/**
 * The blue press-and-hold path belongs wholly to brrBoard. No SpeechRecognizer, IPC, WAV,
 * network request or other dictation app is involved. A held mic captures once; release
 * ends it, and a private background worker returns one English transcript to this editor.
 * Pause-bounded PCM windows are cleaned and decoded while capture continues. Outside
 * Incognito, verified batches update one composing span in the captured editor; Incognito
 * receives only the final transcript after Stop.
 */
internal class OfflineBoardDictation(private val ime: LatinIME) {
    private enum class Phase { IDLE, STARTING, CAPTURING, DECODING }
    // LatinIME constructs this member before Service.attachBaseContext(). Initializing the
    // singleton here dereferences a null applicationContext in Robolectric and cold startup.
    // Resolve it on first offline action, after the IME has an attached Android Context.
    private var phase = Phase.IDLE
    private val recovery = VoiceAudioRecoveryController(ime)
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
    private var generation = 0L

    fun toggle(root: View?) {
        when (phase) {
            Phase.IDLE -> start(root)
            Phase.STARTING, Phase.CAPTURING -> stop()
            Phase.DECODING -> cancelFromUser() // A tap explicitly discards the pending result.
        }
    }

    fun start(root: View?, holdToTalk: Boolean = false) {
        if (phase != Phase.IDLE || recovery.busy) return
        val requestedAt = android.os.SystemClock.elapsedRealtime()
        val info = ime.currentInputEditorInfo ?: return
        val connection = ime.currentInputConnection ?: return
        val start = ime.mInputLogic.mConnection.expectedSelectionStart
        val end = ime.mInputLogic.mConnection.expectedSelectionEnd
        val currentFooter = root?.findViewById<BoardFooterView>(R.id.board_footer) ?: return
        if (!ime.isInputViewShown || !Settings.getValues().mShowsVoiceInputKey || !isAllowed(info)) return
        // A delayed result must never overwrite selected text or commit into
        // an editor that cannot report a stable caret position.
        if (start < 0 || start != end) {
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
        autoSendOnComplete = holdToTalk && VoiceGesturePreferences.isHoldAutoSendEnabled(ime) &&
            !Settings.getValues().mIncognitoModeEnabled
        footer = currentFooter
        composingVoiceDraft = ""
        liveDraftRejected = false
        var incompleteBatch = false
        val pipeline = PrivateVoiceStreamingPipeline(ime, selectedEngine,
            VoiceNoiseChoice.selected(ime), onDone = { result ->
            if (generation == id) {
                if (phase == Phase.DECODING) onTranscriptionCompleted(result, id, connection, incompleteBatch)
                else if (result.isFailure) fail(R.string.board_voice_offline_failed)
            }
        }, onPartialText = { partial ->
            if (generation == id && !Settings.getValues().mIncognitoModeEnabled)
                updateComposingDraft(connection, partial)
        }, onIncomplete = {
            if (generation == id) incompleteBatch = true
        })
        streaming = pipeline
        phase = Phase.STARTING
        ime.onBoardDictationLifecycle(true)
        VoiceSessionCrashTrail.begin(ime) // No-op unless the owner armed one real-mic test.
        currentFooter.clearContextAction()
        currentFooter.clearDictationError()
        currentFooter.showDictationStatus(R.string.board_voice_starting)
        currentFooter.setDictationCancelAvailable(true, offline = true)
        val meter=VoiceVisualMeter()
        currentFooter.installVoiceMeter(meter)
        val firstPcm = java.util.concurrent.atomic.AtomicBoolean(false)
        val checkpoint = recovery.beginCapture(start)
        val capture = KeyboardPcmAudioSource(
            context = ime,
            onRecordingStarted = {
                if (generation == id && phase == Phase.STARTING) {
                    if (!sameEditor(connection)) cancel() else {
                        VoiceSessionCrashTrail.note(ime, "MIC_READY")
                        phase = Phase.CAPTURING
                        footer?.showDictationActive(true, offline = true)
                        footer?.showDictationStatus(R.string.board_voice_offline_listening)
                    }
                }
            },
            onCaptureFailure = {
                if (generation == id) {
                    VoiceSessionCrashTrail.note(ime, "FAILED")
                    fail(R.string.board_voice_offline_failed)
                }
            },
            onPcmFrame = { bytes, count ->
                meter.accept(bytes,count)
                if (count > 0 && firstPcm.compareAndSet(false, true))
                    helium314.keyboard.latin.voice.VoiceDenoiseMetrics.microphoneStarted(
                        android.os.SystemClock.elapsedRealtime() - requestedAt)
                checkpoint?.append(bytes, count)
                pipeline.append(bytes, count)
            },
            onCaptureFinished = { if (generation == id) finishCapture() },
            toBrrSpeak = false,
        )
        source = capture
        // Open the microphone first. The audio worker warms models only after real PCM arrives.
        capture.start()
    }

    fun stop() {
        when (phase) {
            Phase.IDLE, Phase.DECODING -> return
            Phase.STARTING, Phase.CAPTURING -> {
                phase = Phase.DECODING
                VoiceStopMetrics.stop()
                source?.stop()
            }
        }
    }

    private fun finishCapture() {
        if (phase == Phase.CAPTURING) {
            // The 170s recording cap is a normal end, not a discarded take.
            phase = Phase.DECODING
            VoiceStopMetrics.stop()
        }
        if (phase != Phase.DECODING) {
            cancel()
            return
        }
        footer?.showDictationProcessing(offline = true)
        VoiceStopMetrics.captureReleased()
        VoiceSessionCrashTrail.note(ime, "MIC_CAPTURE_STOPPED")
        source = null
        recovery.captureFinished()
        streaming?.finishCapture()
    }

    private fun onTranscriptionCompleted(answer: Result<String>, id: Long,
                                         connection: InputConnection, incomplete: Boolean = false) {
            if (id != generation || phase != Phase.DECODING) return
            VoiceStopMetrics.resultReady()
            val validEditor = sameEditor(connection)
            val phrase = answer.getOrNull().orEmpty().trim()
            val validDestination = validEditor &&
                (destinationUnchanged() || composingDraftStillAtOriginalCursor())
            val outcome = VoiceTranscriptDeliveryPolicy.choose(
                detached = false,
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
            val shouldSend = OfflineDictationAutoSendPolicy.shouldSend(
                requested = autoSendOnComplete && !incomplete,
                validDestination = validDestination,
                privateMode = Settings.getValues().mIncognitoModeEnabled,
                imeOptions = originalEditorInfo?.imeOptions ?: 0,
            )
            val insert = outcome == VoiceTranscriptDeliveryPolicy.Outcome.INSERT
            val verified = if (insert) {
                recovery.partialWritten() // Dispatch can become ambiguous even before a host receipt.
                runCatching { ime.commitFinalVoiceWithReceipt(phrase, hadLiveDraft, connection, originalEditorGeneration, originalSelectionStart,originalUndoCapture) }.getOrDefault(false)
            } else false
            if (insert) VoiceStopMetrics.dispatchReturned()
            finish(OfflineDictationExit.OTHER, clearDraft = !insert,
                successful = verified && !incomplete,
                completeText = phrase.takeIf { !incomplete && it.isNotBlank() && !containsDevanagari(it) })
            if (insert) {
                if (shouldSend && verified && ime.currentInputConnection === connection)
                    connection.performEditorAction(EditorInfo.IME_ACTION_SEND)
                if (incomplete) statusFooter?.showDictationError(R.string.board_voice_partial_transcript)
                else if (!verified) statusFooter?.showDictationError(R.string.board_voice_recovery_uncertain)
            } else if (validEditor) {
                statusFooter?.showDictationError(R.string.board_voice_offline_failed)
            }
    }

    /** Only an explicit Cancel/mic-discard gesture may play the discard feedback. */
    fun cancelFromUser() = finish(OfflineDictationExit.USER_CANCEL)

    /** Editor loss, IME dismissal, failures and successful commits never imply Cancel. */
    fun cancel() = finish(OfflineDictationExit.OTHER)

    /** Interrupt capture immediately; retain eligible checkpointed original PCM. */
    fun onEditorLost() {
        if (ime.isVoiceRecoveryDeviceLocked()) invalidatePrivateRecovery() else cancel()
        recovery.onEditorLost()
    }

    fun invalidatePrivateRecovery() {
        finish(OfflineDictationExit.OTHER, privacy = true)
        recovery.privacyBoundary()
    }

    fun scanRecovery() = recovery.scan()
    fun refreshRecoveryAccessory(): Boolean = recovery.refresh()
    fun hasSavedAudio(): Boolean = recovery.hasSavedAudio()
    fun recoverSavedAudio() = recovery.recoverOldest()
    fun discardSavedAudio() = recovery.discardOldest()

    private fun finish(reason: OfflineDictationExit, clearDraft: Boolean = true,
                       successful: Boolean = false, completeText: String? = null,
                       privacy: Boolean = false) {
        val wasActive = phase != Phase.IDLE
        val wasProcessing = phase == Phase.DECODING && source == null
        val explicitDiscard = OfflineDictationFeedbackPolicy.showDiscard(reason, wasActive)
        source?.close() // Stop requesting microphone frames before touching a possibly dead editor.
        source = null
        if (explicitDiscard) {
            VoiceSessionCrashTrail.note(ime, "CANCELLED")
            // One session-owned confirmation for tap, hold-release and TalkBack.
            // A system/editor shutdown must never masquerade as a user discard.
            AudioAndHapticFeedbackManager.getInstance().performImportantActionConfirmation()
        }
        val statusFooter = footer
        if (clearDraft && composingVoiceDraft.isNotEmpty() && originalConnection != null &&
            sameEditor(originalConnection!!) && composingDraftStillAtOriginalCursor()) {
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
        composingVoiceDraft = ""
        liveDraftRejected = false
        generation++
        phase = Phase.IDLE
        if (wasActive) ime.onBoardDictationLifecycle(false)
        streaming?.cancel()
        streaming = null
        if (wasActive) recovery.endCapture(explicitDiscard || successful, completeText, privacy)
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
        ime.isInputViewShown && ime.currentInputConnection === connection &&
            originalConnection === connection &&
            ime.currentInputEditorInfo === originalEditorInfo &&
            ime.editorGeneration() == originalEditorGeneration

    private fun destinationUnchanged(): Boolean {
        val rich = ime.mInputLogic.mConnection
        return rich.expectedSelectionStart == originalSelectionStart &&
            rich.expectedSelectionEnd == originalSelectionEnd
    }

    private fun composingDraftStillAtOriginalCursor(): Boolean {
        if (composingVoiceDraft.isEmpty()) return false
        val rich = ime.mInputLogic.mConnection
        val expected = originalSelectionStart + composingVoiceDraft.length
        if (rich.expectedSelectionStart != expected || rich.expectedSelectionEnd != expected ||
            !rich.hasVoiceComposingText(originalSelectionStart, composingVoiceDraft)) return false
        // Revalidate the captured editor, selection, and exact composing text:
        // a same-length manual edit can leave the caret at the expected offset.
        return originalConnection?.getTextBeforeCursor(composingVoiceDraft.length, 0)?.toString() ==
            composingVoiceDraft
    }

    private fun updateComposingDraft(connection: InputConnection, text: String) {
        // Deliver completed batches during Stop drain with the same editor/range guard.
        if ((phase != Phase.CAPTURING && phase != Phase.DECODING) || liveDraftRejected ||
            text == composingVoiceDraft || !sameEditor(connection)) return
        val destinationSafe = if (composingVoiceDraft.isEmpty()) destinationUnchanged()
            else composingDraftStillAtOriginalCursor()
        if (!destinationSafe) {
            cancel()
            return
        }
        // Bypassing RichInputConnection makes our own selection update look like a
        // user cursor move. InputLogic then finishes the composition and the next
        // batch cancels the whole microphone session. Keep the editor and cache in
        // the same transaction, so an interim result never acts as Stop.
        ime.onBoardDictationDraft()
        val rich = ime.mInputLogic.mConnection
        rich.beginBatchEdit()
        try {
            if (composingVoiceDraft.isEmpty()) ime.mInputLogic.preparePrivateVoiceDraft()
            if (rich.setVoiceComposingText(originalSelectionStart, composingVoiceDraft, text)) {
                composingVoiceDraft = text
                recovery.partialWritten()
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
