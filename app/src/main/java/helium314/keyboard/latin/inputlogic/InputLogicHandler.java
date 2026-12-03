/*
 * Copyright (C) 2013 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package helium314.keyboard.latin.inputlogic;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.Message;

import helium314.keyboard.latin.LatinIME;
import helium314.keyboard.latin.SuggestedWords;
import helium314.keyboard.latin.common.InputPointers;

/**
 * A helper to manage deferred tasks for the input logic.
 */
class InputLogicHandler implements Handler.Callback {
    final Handler mNonUIThreadHandler;
    final LatinIME.UIHandler mLatinIMEHandler;
    final InputLogic mInputLogic;
    private final Object mLock = new Object();
    private volatile boolean mInBatchInput; // transitions synchronized using mLock.
    private volatile long mBatchSerial;
    private boolean mTailRequested; // guarded by mLock.
    private volatile long mBatchEditorGeneration = -1L;

    private static final int MSG_GET_SUGGESTED_WORDS = 1;
    private static final int MSG_GET_BATCH_WORDS = 2;

    public InputLogicHandler(final LatinIME.UIHandler latinIMEHandler, final InputLogic inputLogic) {
        final HandlerThread handlerThread = new HandlerThread(
                InputLogicHandler.class.getSimpleName());
        handlerThread.start();
        mNonUIThreadHandler = new Handler(handlerThread.getLooper(), this);
        mLatinIMEHandler = latinIMEHandler;
        mInputLogic = inputLogic;
    }

    public void reset() {
        synchronized (mLock) {
            mNonUIThreadHandler.removeCallbacksAndMessages(null);
            mInBatchInput = false;
            mTailRequested = false;
            ++mBatchSerial;
            mBatchEditorGeneration = -1L;
        }
    }

    /**
     * Handle a message.
     * @see android.os.Handler.Callback#handleMessage(android.os.Message)
     */
    // Called on the Non-UI handler thread by the Handler code.
    @Override
    public boolean handleMessage(final Message msg) {
        if (msg.what == MSG_GET_SUGGESTED_WORDS || msg.what == MSG_GET_BATCH_WORDS)
            ((Runnable)msg.obj).run();
        return true;
    }

    // Called on the UI thread by InputLogic.
    public void onStartBatchInput() {
        synchronized (mLock) {
            mNonUIThreadHandler.removeMessages(MSG_GET_BATCH_WORDS);
            ++mBatchSerial;
            mInBatchInput = true;
            mTailRequested = false;
            mBatchEditorGeneration = mLatinIMEHandler.editorGeneration();
        }
    }

    public boolean isInBatchInput() {
        return mInBatchInput;
    }

    /**
     * Fetch suggestions corresponding to an update of a batch input.
     * @param batchPointers the updated pointers, including the part that was passed last time.
     * @param sequenceNumber the sequence number associated with this batch input.
     * @param isTailBatchInput true if this is the end of a batch input, false if it's an update.
     */
    // This method can be called from any thread and will see to it that the correct threads
    // are used for parts that require it. This method will send a message to the Non-UI handler
    // thread to pull suggestions, and get the inlined callback to get called on the Non-UI
    // handler thread. If this is the end of a batch input, the callback will then proceed to
    // send a message to the UI handler in LatinIME so that showing suggestions can be done on
    // the UI thread.
    private void updateBatchInput(final InputPointers batchPointers,
            final int sequenceNumber, final boolean isTailBatchInput) {
        synchronized (mLock) {
            if (!mInBatchInput || mTailRequested
                    || mBatchEditorGeneration != mLatinIMEHandler.editorGeneration()) return;
            final long generation = mBatchEditorGeneration;
            final long serial = mBatchSerial;
            mTailRequested = isTailBatchInput;
            final InputPointers snapshot = new InputPointers(Math.max(1, batchPointers.getPointerSize()));
            snapshot.copy(batchPointers);
            // Ordinary prediction refreshes must never replace a pending swipe tail.
            // Coalesce only intermediate updates of this same gesture.
            mNonUIThreadHandler.removeMessages(MSG_GET_BATCH_WORDS);
            mNonUIThreadHandler.obtainMessage(MSG_GET_BATCH_WORDS, (Runnable) () -> {
                if (!isCurrentBatch(generation, serial)) return;
                mInputLogic.mWordComposer.setBatchInputPointers(snapshot);
                mInputLogic.getSuggestedWords(
                        isTailBatchInput ? SuggestedWords.INPUT_STYLE_TAIL_BATCH : SuggestedWords.INPUT_STYLE_UPDATE_BATCH,
                        sequenceNumber, words -> showGestureSuggestionsWithPreviewVisuals(words,
                                isTailBatchInput, generation, serial));
            }).sendToTarget();
        }
    }

    private boolean isCurrentBatch(final long generation, final long serial) {
        return mInBatchInput && generation == mBatchEditorGeneration
                && serial == mBatchSerial && generation == mLatinIMEHandler.editorGeneration();
    }

    private void showGestureSuggestionsWithPreviewVisuals(final SuggestedWords words,
            final boolean isTailBatchInput, final long generation, final long serial) {
        if (!isCurrentBatch(generation, serial)) return;
        // Never insert stale predictions from a different gesture when decoding returns empty.
        // Recheck the gesture and editor on the UI thread immediately before any delivery.
        mLatinIMEHandler.deliverGestureBatch(words, isTailBatchInput, generation, () -> {
            synchronized (mLock) {
                if (!isCurrentBatch(generation, serial)) return false;
                if (isTailBatchInput) {
                    mInBatchInput = false;
                    mTailRequested = false;
                }
                return true;
            }
        });
    }

    /**
     * Update a batch input.
     * <p>
     * This fetches suggestions and updates the suggestion strip and the floating text preview.
     *
     * @param batchPointers the updated batch pointers.
     * @param sequenceNumber the sequence number associated with this batch input.
     */
    // Called on the UI thread by InputLogic.
    public void onUpdateBatchInput(final InputPointers batchPointers,
            final int sequenceNumber) {
        updateBatchInput(batchPointers, sequenceNumber, false);
    }

    /**
     * Cancel a batch input.
     * <p>
     * Note that as opposed to updateTailBatchInput, we do the UI side of this immediately on the
     * same thread, rather than get this to call a method in LatinIME. This is because
     * canceling a batch input does not necessitate the long operation of pulling suggestions.
     */
    // Called on the UI thread by InputLogic.
    public void onCancelBatchInput() {
        synchronized (mLock) {
            mNonUIThreadHandler.removeMessages(MSG_GET_BATCH_WORDS);
            mInBatchInput = false;
            mTailRequested = false;
            ++mBatchSerial;
            mBatchEditorGeneration = -1L;
        }
    }

    /**
     * Trigger an update for a tail batch input.
     * <p>
     * A tail batch input is the last update for a gesture, the one that is triggered after the
     * user lifts their finger. This method schedules fetching suggestions on the non-UI thread,
     * then when the suggestions are computed it comes back on the UI thread to update the
     * suggestion strip, commit the first suggestion, and dismiss the floating text preview.
     *
     * @param batchPointers the updated batch pointers.
     * @param sequenceNumber the sequence number associated with this batch input.
     */
    // Called on the UI thread by InputLogic.
    public void updateTailBatchInput(final InputPointers batchPointers,
            final int sequenceNumber) {
        updateBatchInput(batchPointers, sequenceNumber, true);
    }

    public void getSuggestedWords(final Runnable callback) {
        mNonUIThreadHandler.removeMessages(MSG_GET_SUGGESTED_WORDS);
        final long expectedGeneration = mLatinIMEHandler.editorGeneration();
        mNonUIThreadHandler.obtainMessage(MSG_GET_SUGGESTED_WORDS,
                (Runnable) () -> {
                    if (expectedGeneration != mLatinIMEHandler.editorGeneration()) return;
                    callback.run();
                }).sendToTarget();
    }

    public void onDestroy() {
        mNonUIThreadHandler.removeCallbacksAndMessages(null);
        if (mNonUIThreadHandler.getLooper() != null) {
            mNonUIThreadHandler.getLooper().quit();
        }
    }
}
