Warning: truncated output (original token count: 54403)
Total output lines: 4031

/*
 * Copyright (C) 2013 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package helium314.keyboard.latin.inputlogic;

import static helium314.keyboard.latin.common.SuggestionSpanUtilsKt.getTextWithSuggestionSpan;

import android.graphics.Color;
import android.os.SystemClock;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.BackgroundColorSpan;
import android.text.style.SuggestionSpan;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.inputmethod.CorrectionInfo;
import android.view.inputmethod.EditorInfo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import helium314.keyboard.event.Event;
import helium314.keyboard.event.InputTransaction;
import helium314.keyboard.keyboard.Keyboard;
import helium314.keyboard.keyboard.KeyboardLayoutSet;
import helium314.keyboard.keyboard.KeyboardSwitcher;
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode;
import helium314.keyboard.latin.dictionary.Dictionary;
import helium314.keyboard.latin.dictionary.BrrPersonalDictionary;
import helium314.keyboard.latin.dictionary.EnglishApostropheLexicon;
import helium314.keyboard.latin.DictionaryFacilitator;
import helium314.keyboard.latin.dictionary.DictionaryFactory;
import helium314.keyboard.latin.LastComposedWord;
import helium314.keyboard.latin.LatinIME;
import helium314.keyboard.latin.NgramContext;
import helium314.keyboard.latin.RichInputConnection;
import helium314.keyboard.latin.brain.SwipeCorrectionLearner;
import helium314.keyboard.latin.brain.BrSuggestionBrain;
import helium314.keyboard.latin.brain.SwipeGeometryRescue;
import helium314.keyboard.latin.brain.SwipeContextWindow;
import helium314.keyboard.latin.SingleDictionaryFacilitator;
import helium314.keyboard.latin.Suggest;
import helium314.keyboard.latin.Suggest.OnGetSuggestedWordsCallback;
import helium314.keyboard.latin.SuggestedWords;
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo;
import helium314.keyboard.latin.WordComposer;
import helium314.keyboard.latin.UpstreamTypingPolicy;
import helium314.keyboard.latin.common.Constants;
import helium314.keyboard.latin.common.InputPointers;
import helium314.keyboard.latin.common.StringUtils;
import helium314.keyboard.latin.common.StringUtilsKt;
import helium314.keyboard.latin.common.SuggestionSpanUtilsKt;
import helium314.keyboard.latin.define.DebugFlags;
import helium314.keyboard.latin.settings.Settings;
import helium314.keyboard.latin.settings.SettingsValues;
import helium314.keyboard.latin.settings.SpacingAndPunctuations;
import helium314.keyboard.latin.suggestions.SuggestionStripViewAccessor;
import helium314.keyboard.latin.suggestions.SuggestionPrefixPreview;
import helium314.keyboard.latin.utils.AsyncResultHolder;
import helium314.keyboard.latin.utils.DictionaryInfoUtils;
import helium314.keyboard.latin.utils.InputTypeUtils;
import helium314.keyboard.latin.utils.IntentUtils;
import helium314.keyboard.latin.utils.Log;
import helium314.keyboard.latin.utils.RecapitalizeMode;
import helium314.keyboard.latin.utils.RecapitalizeStatus;
import helium314.keyboard.latin.utils.ScriptUtils;
import helium314.keyboard.latin.utils.StatsUtils;
import helium314.keyboard.latin.utils.TextPlacement;
import helium314.keyboard.latin.utils.TextRange;
import helium314.keyboard.latin.utils.TimestampKt;

import java.util.ArrayList;
import java.util.Locale;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * This class manages the input logic.
 */
public final class InputLogic {
    private static final String TAG = InputLogic.class.getSimpleName();
    private static final char INLINE_EMOJI_SEARCH_MARKER = ':';
    private static final int[] EMPTY_CODE_POINTS = new int[0];

    // TODO : Remove this member when we can.
    final LatinIME mLatinIME;
    private final SuggestionStripViewAccessor mSuggestionStripViewAccessor;

    @NonNull
    private final InputLogicHandler mInputLogicHandler;

    // TODO : make all these fields private as soon as possible.
    // Current space state of the input method. This can be any of the above
    // constants.
    private int mSpaceState;
    // Never null
    public SuggestedWords mSuggestedWords = SuggestedWords.getEmptyInstance();
    public Suggest mSuggest; // non-final for active gesture data gathering, revert when data gathering phase
                             // is done (end of 2026 latest)
    public DictionaryFacilitator mDictionaryFacilitator; // non-final for active gesture data gathering, revert when
                                                         // data gathering phase is done (end of 2026 latest)
    private SingleDictionaryFacilitator mEmojiDictionaryFacilitator;

    public void setFacilitator(DictionaryFacilitator facilitator) { // only for active gesture data gathering, remove
                                                                    // when data gathering phase is done (end of 2026
                                                                    // latest)
        if (mDictionaryFacilitator == facilitator)
            return;
        mDictionaryFacilitator = facilitator;
        mSuggest = new Suggest(mDictionaryFacilitator);
    }

    public LastComposedWord mLastComposedWord = LastComposedWord.NOT_A_COMPOSED_WORD;
    // This has package visibility so it can be accessed from InputLogicHandler.
    /* package */ final WordComposer mWordComposer;
    public final RichInputConnection mConnection;
    private final RecapitalizeStatus mRecapitalizeStatus = new RecapitalizeStatus();

    private int mDeleteCount;
    private long mLastKeyTime;
    // todo: this is not used, so either remove it or do something with it
    public final TreeSet<Long> mCurrentlyPressedHardwareKeys = new TreeSet<>();

    // Keeps track of most recently inserted text (multi-character key) for
    // reverting
    private String mEnteredText;

    // TODO: This boolean is persistent state and causes large side effects at
    // unexpected times.
    // Find a way to remove it for readability.
    private boolean mIsAutoCorrectionIndicatorOn;
    private long mDoubleSpacePeriodCountdownStart;

    // The word being corrected while the cursor is in the middle of the word.
    // Note: This does not have a composing span, so it must be handled separately.
    private String mWordBeingCorrectedByCursor = null;

    private boolean mJustRevertedACommit = false;
    private final CorrectionRejectionSession mCorrectionRejection;

    /** Only the transient correction receipt; do not reset normal composition or swipe state. */
    public void clearTransientCorrectionMemory() {
        clearAdaptiveTouchProof();
        mCorrectionRejection.clear();
    }

    // Proof is limited to the existing composing word. Raw tap positions never leave this UI thread.
    private helium314.keyboard.keyboard.AdaptiveTouchGeometry mAdaptiveGeometry, mPendingGeometry;
    private int mAdaptiveCount, mAdaptiveBefore, mPendingX, mPendingY, mPendingLiteral;
    private long mAdaptiveEpoch, mAdaptiveAt, mPendingEpoch;
    private boolean mAdaptiveActive, mPendingValid;
    private final int[] mAdaptiveX = new int[32], mAdaptiveY = new int[32], mAdaptiveLiteral = new int[32];
    private final Runnable mExpireAdaptiveProof = this::clearAdaptiveTouchProof;
    private SettingsValues mAdaptivePolicyValues;
    private long mAdaptivePolicyEpoch = -1;
    private boolean mAdaptivePolicyAllowed;
    private void clearAdaptiveTouchProof() {
        if (mAdaptiveCount == 0 && mAdaptiveGeometry == null) return;
        mAdaptiveCount = 0; mAdaptiveGeometry = null;
        java.util.Arrays.fill(mAdaptiveX, 0); java.util.Arrays.fill(mAdaptiveY, 0); java.util.Arrays.fill(mAdaptiveLiteral, 0);
        mLatinIME.mHandler.removeCallbacks(mExpireAdaptiveProof);
    }
    public int beginAdaptiveTap(Keyboard keyboard, int code, int x, int y) {
        mAdaptiveActive = false; mPendingGeometry = null;
        final SettingsValues sv = Settings.getValues();
        if (!sv.mAdaptiveTouchEnabled || !sv.mUsePersonalizedDicts || sv.mIncognitoModeEnabled
                || keyboard.mId.mDeviceLocked) return code;
        final long currentEpoch = mLatinIME.editorGeneration();
        // Resolve the expensive host/secure-app capability once per immutable settings/editor.
        // Confirmation revalidates the live privacy policy before submitting any aggregate.
        if (mAdaptivePolicyValues != sv || mAdaptivePolicyEpoch != currentEpoch) {
            mAdaptivePolicyValues = sv; mAdaptivePolicyEpoch = currentEpoch;
            mAdaptivePolicyAllowed = BrSuggestionBrain.adaptiveTouchAllowed(mLatinIME, sv);
        }
        if (!mAdaptivePolicyAllowed) return code;
        final helium314.keyboard.keyboard.AdaptiveTouchGeometry g =
                helium314.keyboard.keyboard.AdaptiveTouchGeometry.of(keyboard);
        if (g == null || x < 0 || y < 0) return code;
        final long epoch = mLatinIME.editorGeneration(), now = SystemClock.elapsedRealtime();
        final int before = mWordComposer.size();
        if (before == 0) clearAdaptiveTouchProof();
        mPendingValid = before == 0 || (mAdaptiveCount == before && mAdaptiveGeometry != null
                && mAdaptiveGeometry.signature == g.signature && mAdaptiveEpoch == epoch
                && now >= mAdaptiveAt && now - mAdaptiveAt < 30_000);
        mAdaptiveActive = true; mPendingGeometry = g; mAdaptiveBefore = before;
        mPendingEpoch = epoch; mPendingX = x; mPendingY = y; mPendingLiteral = code;
        return g.choose(helium314.keyboard.latin.brain.AdaptiveTouchStore.get(mLatinIME)
                .snapshot(g.signature), code, x, y);
    }
    public void endAdaptiveTap(int code) {
        if (!mAdaptiveActive) return;
        mAdaptiveActive = false;
        try {
        final String typed = mWordComposer.getTypedWord();
        if (!mPendingValid || mPendingEpoch != mLatinIME.editorGeneration()
                || mAdaptiveBefore >= 32 || mWordComposer.isBatchMode() || mWordComposer.isResumed()
                || mWordComposer.isCursorFrontOrMiddleOfComposingWord()
                || typed.length() != mAdaptiveBefore + 1
                || helium314.keyboard.keyboard.AdaptiveTouchGeometry.index(typed.charAt(typed.length()-1))
                    != helium314.keyboard.keyboard.AdaptiveTouchGeometry.index(code)
                || (mAdaptiveBefore != 0 && mAdaptiveCount != mAdaptiveBefore)) {
            clearAdaptiveTouchProof(); return;
        }
        mAdaptiveX[mAdaptiveBefore] = mPendingX; mAdaptiveY[mAdaptiveBefore] = mPendingY;
        mAdaptiveLiteral[mAdaptiveBefore] = mPendingLiteral;
        mAdaptiveCount = mAdaptiveBefore + 1; mAdaptiveGeometry = mPendingGeometry;
        mAdaptiveEpoch = mPendingEpoch; mAdaptiveAt = SystemClock.elapsedRealtime();
        mLatinIME.mHandler.removeCallbacks(mExpireAdaptiveProof);
        mLatinIME.mHandler.postDelayed(mExpireAdaptiveProof, 30_000);
        } finally { mPendingX = 0; mPendingY = 0; mPendingLiteral = 0; mPendingGeometry = null; }
    }
    private void confirmAdaptiveTouch(SettingsValues sv, String selected) {
        try {
            final long now = SystemClock.elapsedRealtime();
            final String typed = mWordComposer.getTypedWord();
            if (!sv.mAdaptiveTouchEnabled || !sv.mUsePersonalizedDicts || mAdaptiveGeometry == null
                    || mAdaptiveCount != typed.length() || mAdaptiveEpoch != mLatinIME.editorGeneration()
                    || now < mAdaptiveAt || now - mAdaptiveAt >= 30_000
                    || mWordComposer.isResumed() || mWordComposer.isBatchMode()
                    || !BrSuggestionBrain.adaptiveTouchAllowed(mLatinIME, sv)) return;
            int[] n = new int[6]; double[] x = new double[6], y = new double[6];
            helium314.keyboard.latin.brain.AdaptiveTouchEvidence evidence =
                    new helium314.keyboard.latin.brain.AdaptiveTouchEvidence();
            if (mAdaptiveGeometry.aggregate(typed, selected, mAdaptiveX, mAdaptiveY, mAdaptiveLiteral, n, x, y, evidence))
                BrSuggestionBrain.learnAdaptiveTouch(mLatinIME, sv, mAdaptiveGeometry.signature, n, x, y, evidence);
        } finally { clearAdaptiveTouchProof(); }
    }

    // Separate recall receipts from ordinary dictionaries, spans and rejection suppression.
    private final CorrectionSessionMemory mRecallMemory = new CorrectionSessionMemory();
    private CorrectionSessionMemory.Receipt mRecallDisplayed;
    private SuggestedWordInfo mRecallCandidate;
    private final Runnable mExpireRecall = this::expireCorrectionRecall;
    public void clearCorrectionRecall() {
        mRecallMemory.clear();
        mLatinIME.mHandler.removeCallbacks(mExpireRecall);
        clearRecallDisplay();
    }
    private void clearRecallDisplay() {
        if (mRecallCandidate == null) return;
        mRecallCandidate = null; mRecallDisplayed = null;
        boolean containsRecall = false;
        for (int i=0;i<mSuggestedWords.size();i++)
            if (mSuggestedWords.getInfo(i).isKindOf(SuggestedWordInfo.KIND_SESSION_RECALL))
                containsRecall = true;
        if (containsRecall) {
            mSuggestedWords = SuggestedWords.getEmptyInstance();
            mLatinIME.mHandler.cancelResumeSuggestions();
            mSuggestionStripViewAccessor.setNeutralSuggestionStrip();
        }
    }
    private void expireCorrectionRecall() {
        final long now = SystemClock.elapsedRealtime();
        if (!mLatinIME.mayUseTransientCorrectionMemory(Settings.getValues())) { clearCorrectionRecall(); return; }
        mRecallMemory.prune(now, mLatinIME.editorGeneration(), mLatinIME.getCurrentInputConnection());
        if (mRecallDisplayed != null && !mRecallMemory.contains(mRecallDisplayed, now,
                mLatinIME.editorGeneration(), mLatinIME.getCurrentInputConnection())) clearRecallDisplay();
        scheduleRecallExpiry(now);
    }
    private void scheduleRecallExpiry(long now) {
        mLatinIME.mHandler.removeCallbacks(mExpireRecall);
        final long delay = mRecallMemory.nextExpiry(now);
        if (delay != Long.MAX_VALUE) mLatinIME.mHandler.postDelayed(mExpireRecall, delay);
    }
    private void invalidateRecallForEdit() {
        invalidateRecallForEdit(false);
    }
    private void invalidateRecallForEdit(boolean mayDeleteBeforeCursor) {
        if (mRecallMemory.isEmpty() && mRecallCandidate == null) return;
        clearRecallDisplay();
        final int cursor = mConnection.getExpectedSelectionStart();
        if (cursor < 0) { clearCorrectionRecall(); return; }
        // Ordinary forward typing must not erase a correction one space behind
        // the cursor. Backspace/weak-space operations conservatively reach back.
        final int start = Math.max(0, cursor - mWordComposer.getTypedWord().length()
                - (mayDeleteBeforeCursor ? 2 : 0));
        mRecallMemory.invalidateFrom(start);
    }
    public boolean isCorrectionRecallCurrent(SuggestedWordInfo info) {
        return info == mRecallCandidate && mRecallDisplayed != null
                && mRecallMemory.contains(mRecallDisplayed,SystemClock.elapsedRealtime(),
                        mLatinIME.editorGeneration(),mLatinIME.getCurrentInputConnection())
                && mLatinIME.mayUseTransientCorrectionMemory(Settings.getValues());
    }
    private void recordCorrectionRecall(SettingsValues sv, String typed, String corrected) {
        if (!CorrectionSessionMemory.isWord(typed) || !CorrectionSessionMemory.isWord(corrected)
                || !mLatinIME.mayUseTransientCorrectionMemory(sv)) return;
        final android.view.inputmethod.InputConnection ic = mLatinIME.getCurrentInputConnection();
        final int end = mConnection.getExpectedSelectionEnd();
        if (ic == null || end < corrected.length()) return;
        // Confirm the actual post-commit suffix, not merely the IME's optimistic cache.
        try {
            if (!TextUtils.equals(corrected, ic.getTextBeforeCursor(corrected.length(), 0))) return;
        } catch (RuntimeException e) { return; }
        final long now = SystemClock.elapsedRealtime();
        if (mRecallMemory.remember(typed, corrected, end-corrected.length(), now,
                mLatinIME.editorGeneration(), ic)) scheduleRecallExpiry(now);
    }
    private void rememberRejectedCorrection(SettingsValues sv, String typed, String corrected) {
        if (!mLatinIME.mayUseTransientCorrectionMemory(sv)) return;
        mCorrectionRejection.reject(typed, corrected, mLatinIME.getCurrentInputEditorInfo(),
                mLatinIME.getCurrentInputConnection(), SystemClock.elapsedRealtime());
    }

    private InputTransaction pickCorrectionRecall(SettingsValues sv, SuggestedWordInfo info,
            int shift, String script, LatinIME.UIHandler handler) {
        final InputTransaction tx = new InputTransaction(sv, Event.createSuggestionPickedEvent(info),
                SystemClock.uptimeMillis(), mSpaceState, shift);
        final CorrectionSessionMemory.Receipt r = mRecallDisplayed;
        final android.view.inputmethod.InputConnection ic = mLatinIME.getCurrentInputConnection();
        final long epoch = mLatinIME.editorGeneration();
        final int cursor = mConnection.getExpectedSelectionStart();
        try {
            if (info != mRecallCandidate || r == null || !r.originalEquals(info.mWord)
                    || !mRecallMemory.contains(r,SystemClock.elapsedRealtime(),epoch,ic)
                    || !mLatinIME.mayUseTransientCorrectionMemory(sv) || mConnection.hasSelection()) return tx;
            final TextRange range = mConnection.getWordRangeAtCursor(sv.mSpacingAndPunctuations, script);
            if (range == null || range.mHasUrlSpans || !r.correctedEquals(range.mWord)
                    || cursor-range.getNumberOfCharsInWordBeforeCursor()!=r.start
                    || cursor+range.getNumberOfCharsInWordAfterCursor()!=r.end) return tx;
            mConnection.beginBatchEdit();
            try {
                mConnection.finishComposingText();
                resetComposingState(true);
                if (!mConnection.setSelection(r.start,r.end)) {
                    if (epoch==mLatinIME.editorGeneration() && ic==mLatinIME.getCurrentInputConnection())
                        mConnection.setSelection(cursor,cursor);
                    return tx;
                }
                if (!r.correctedEquals(mConnection.getSelectedText(0))
                        || !mRecallMemory.contains(r,SystemClock.elapsedRealtime(),epoch,ic)
                        || ic != mLatinIME.getCurrentInputConnection()
                        || epoch != mLatinIME.editorGeneration()
                        || !mLatinIME.mayUseTransientCorrectionMemory(sv)) {
                    if (epoch==mLatinIME.editorGeneration() && ic==mLatinIME.getCurrentInputConnection())
                        mConnection.setSelection(cursor,cursor);
                    return tx;
                }
                // Plain commit only. No dictionary/history or persistent suggestion-span injection.
                mConnection.commitText(r.original(),1);
                // Treat recall as explicit rejection only after the host confirms the restored
                // suffix and unchanged editor/connection. This remains transient session memory.
                try {
                    final int restoredEnd = r.start + r.original().length();
                    if (ic == mLatinIME.getCurrentInputConnection()
                            && epoch == mLatinIME.editorGeneration()
                            && mLatinIME.mayUseTransientCorrectionMemory(sv)
                            && mConnection.getExpectedSelectionStart() == restoredEnd
                            && mConnection.getExpectedSelectionEnd() == restoredEnd
                            && TextUtils.equals(r.original(), ic.getTextBeforeCursor(r.original().length(), 0))) {
                        rememberRejectedCorrection(sv, r.original(), r.corrected());
                    }
                } catch (RuntimeException ignored) {
                    // A host that cannot confirm the edit contributes no rejection evidence.
                }
                mRecallMemory.invalidateFrom(r.start);
                mSpaceState = SpaceState.NONE;
                tx.setDidAffectContents();
                tx.requireShiftUpdate(InputTransaction.SHIFT_UPDATE_NOW);
                tx.setRequiresUpdateSuggestions();
            } finally { mConnection.endBatchEdit(); }
            return tx;
        } finally {
            clearRecallDisplay();
        }
    }

    private final EditorEditJournal mEditJournal = new EditorEditJournal();
    private final Runnable mExpireEditJournal = this::clearVerifiedEdits;
    public void clearVerifiedEdits() {
        if (mEditJournal.isEmpty()) return;
        mEditJournal.clear();
        mLatinIME.mHandler.removeCallbacks(mExpireEditJournal);
        mLatinIME.clearVerifiedEditAccessory();
    }
    private void scheduleVerifiedEditExpiry(long now) {
        mLatinIME.mHandler.removeCallbacks(mExpireEditJournal);
        long delay = mEditJournal.nextExpiry(now);
        if (delay != Long.MAX_VALUE) mLatinIME.mHandler.postDelayed(mExpireEditJournal, delay);
    }
    private void publishVerifiedEditAccessory(boolean redo) {
        if (!mLatinIME.isInputViewShown() || !mLatinIME.mayUseTransientCorrectionMemory(Settings.getValues())) return;
        if (mEditJournal.next(redo, SystemClock.elapsedRealtime(), mLatinIME.editorGeneration(),
                mLatinIME.getCurrentInputConnection()) != null) mLatinIME.showVerifiedEditAccessory(redo);
    }

    /** Contextual action never falls through to generic host undo/redo. */
    public InputTransaction contextualVerifiedEdit(boolean redo, int shiftState) {
        final SettingsValues values = Settings.getValues();
        final InputTransaction tx = new InputTransaction(values,
                Event.createSoftwareTextEvent("", redo ? KeyCode.REDO : KeyCode.UNDO, null),
                SystemClock.uptimeMillis(), mSpaceState, shiftState);
        return applyVerifiedEdit(redo, tx) ? tx : null;
    }

    private boolean editContextMatches(android.view.inputmethod.InputConnection ic, String prefix, String value, String suffix) {
        try {
            return TextUtils.equals(prefix + value, ic.getTextBeforeCursor(EditorEditJournal.CONTEXT + value.length(),0))
                    && TextUtils.equals(suffix,ic.getTextAfterCursor(EditorEditJournal.CONTEXT,0));
        } catch (RuntimeException ignored) { return false; }
    }
    /** Only explicit selected-text edits; never records typing, voice, clipboard or private fields. */
    public boolean commitVerifiedSelectionEdit(String before, String after, int start, int end, long epoch,
            android.view.inputmethod.InputConnection ic) {
        final SettingsValues sv=Settings.getValues();
        if (before==null || after==null || before.isEmpty() || before.equals(after)
                || before.length()>2048 || after.length()>2048 || start<0 || end-start!=before.length()
                || ic==null || ic!=mLatinIME.getCurrentInputConnection() || epoch!=mLatinIME.editorGeneration()
                || !mLatinIME.mayUseTransientCorrectionMemory(sv) || mWordComposer.isComposingWord()
                || mConnection.getExpectedSelectionStart()!=start || mConnection.getExpectedSelectionEnd()!=end) return false;
        boolean attempted=false;
        try {
            if (!TextUtils.equals(before,ic.getSelectedText(0))) return false;
            CharSequence pre=ic.getTextBeforeCursor(EditorEditJournal.CONTEXT,0), post=ic.getTextAfterCursor(EditorEditJournal.CONTEXT,0);
            if (pre==null || post==null || pre.length()>EditorEditJournal.CONTEXT || post.length()>EditorEditJournal.CONTEXT) return false;
            final String prefix=pre.toString(), suffix=post.toString();
            if (epoch!=mLatinIME.editorGeneration() || ic!=mLatinIME.getCurrentInputConnection()
                    || !mLatinIME.mayUseTransientCorrectionMemory(sv) || !TextUtils.equals(before,ic.getSelectedText(0))) return false;
            clearCorrectionRecall();
            invalidateSuggestionRequests();
            mConnection.beginBatchEdit();
            try {
                attempted=true;
                mConnection.commitText(after,1);
                mSpaceState=SpaceState.NONE;
                if (editContextMatches(ic,prefix,after,suffix)) {
                    long now=SystemClock.elapsedRealtime();
                    if (mEditJournal.remember(start,before,after,prefix,suffix,now,epoch,ic)) scheduleVerifiedEditExpiry(now);
                } else clearVerifiedEdits();
            } finally { mConnection.endBatchEdit(); }
            mSuggestionStripViewAccessor.setNeutralSuggestionStrip();
            publishVerifiedEditAccessory(false);
            return true;
        } catch (RuntimeException ignored) { clearVerifiedEdits(); return attempted; }
    }
    /** Explicit template insertion at a verified collapsed cursor, never a typing/learning event. */
    public boolean commitVerifiedTemplate(String text, int offset, int start, long epoch,
            android.view.inputmethod.InputConnection ic, String prefix, String suffix) {
        final SettingsValues sv=Settings.getValues();
        if (text==null || text.isEmpty() || text.length()>512 || offset<0 || offset>text.length()
                || start<0 || start>Integer.MAX_VALUE-text.length() || prefix==null || suffix==null
                || prefix.length()>EditorEditJournal.CONTEXT || suffix.length()>EditorEditJournal.CONTEXT
                || ic==null || ic!=mLatinIME.getCurrentInputConnection() || epoch!=mLatinIME.editorGeneration()
                || !mLatinIME.isInputViewShown() || !mLatinIME.mayUseTransientCorrectionMemory(sv)
                || mWordComposer.isComposingWord() || mConnection.getExpectedSelectionStart()!=start
                || mConnection.getExpectedSelectionEnd()!=start) return false;
        boolean attempted=false;
        try {
            if (!editContextMatches(ic,prefix,"",suffix) || epoch!=mLatinIME.editorGeneration()
                    || ic!=mLatinIME.getCurrentInputConnection()
                    || !mLatinIME.mayUseTransientCorrectionMemory(sv)) return false;
            clearCorrectionRecall();
            clearTransientCorrectionMemory();
            invalidateSuggestionRequests();
            mConnection.beginBatchEdit();
            try {
                attempted=true;
                mConnection.commitText(text,1);
                mSpaceState=SpaceState.NONE;
                if (epoch==mLatinIME.editorGeneration() && ic==mLatinIME.getCurrentInputConnection()
                        && mLatinIME.mayUseTransientCorrectionMemory(sv) && editContextMatches(ic,prefix,text,suffix)) {
                    if (offset==text.length()) {
                        long now=SystemClock.elapsedRealtime();
                        if (mEditJournal.remember(start,"",text,prefix,suffix,now,epoch,ic)) scheduleVerifiedEditExpiry(now);
                    } else {
                        // Host may not support moving the cursor; never retry insertion.
                        clearVerifiedEdits();
                        mConnection.setSelection(start+offset,start+offset);
                    }
                } else clearVerifiedEdits();
            } finally { mConnection.endBatchEdit(); }
            mSuggestionStripViewAccessor.setNeutralSuggestionStrip();
            publishVerifiedEditAccessory(false);
            return true;
        } catch (RuntimeException ignored) { clearVerifiedEdits(); return attempted; }
    }
    private boolean applyVerifiedEdit(boolean redo, InputTransaction tx) {
        if (mEditJournal.isEmpty()) return false;
        final long epoch=mLatinIME.editorGeneration();
        final android.view.inputmethod.InputConnection ic=mLatinIME.getCurrentInputConnection();
        final EditorEditJournal.Entry e=mEditJournal.next(redo,SystemClock.elapsedRealtime(),epoch,ic);
        if(e==null) return false;
        final String from=redo?e.before():e.after(), to=redo?e.after():e.before();
        final int end=e.start+from.length();
        if (!mLatinIME.mayUseTransientCorrectionMemory(tx.getSettingsValues()) || mWordComposer.isComposingWord()
                || mConnection.hasSelection() || mConnection.getExpectedSelectionStart()!=end
                || !editContextMatches(ic,e.prefix(),from,e.suffix())) {clearVerifiedEdits();return false;}
        // Once we attempt a selection or commit, consume the action. Never additionally invoke host undo.
        try {
            if(!from.isEmpty() && (!mConnection.setSelection(e.start,end) || !TextUtils.equals(from,ic.getSelectedText(0)))) {
                if(epoch==mLatinIME.editorGeneration() && ic==mLatinIME.getCurrentInputConnection()) mConnection.setSelection(end,end);
                clearVerifiedEdits();return true;
            }
            if(epoch!=mLatinIME.editorGeneration() || ic!=mLatinIME.getCurrentInputConnection()
                    || !e.valid(SystemClock.elapsedRealtime(),epoch,ic)
                    || !mLatinIME.mayUseTransientCorrectionMemory(tx.getSettingsValues())) {
                if(epoch==mLatinIME.editorGeneration() && ic==mLatinIME.getCurrentInputConnection()) mConnection.setSelection(end,end);
                clearVerifiedEdits();return true;
            }
            mConnection.commitText(to,1);
            if(editContextMatches(ic,e.prefix(),to,e.suffix())) {
                mEditJournal.applied(redo);
                publishVerifiedEditAccessory(!redo);
            } else clearVerifiedEdits();
            mSpaceState=SpaceState.NONE;
            tx.setDidAffectContents();tx.setRequiresUpdateSuggestions();
            tx.requireShiftUpdate(InputTransaction.SHIFT_UPDATE_NOW);
        } catch(RuntimeException ignored) {clearVerifiedEdits();}
        return true;
    }

    // RAM-only direct-correction receipt; no touch coordinates are persisted.
    private String mCurrentSwipeSkeleton;
    private String mRejectedSwipeSkeleton;
    private long mRejectedSwipeAt;
    private long mLastInteractionUptime;
    private boolean mIgnoreOldContextUntilWordCommit;
    // Written on UI thread and read by optional decoder work for cooperative cancellation.
    // A completed result must never revive an older prefix, keyboard session, or editor.
    private volatile long mSuggestionRequestSerial;
    // Stable reader avoids allocating a cancellation callback for each typing request.
    private final LongSupplier mSuggestionRequestSerialSupplier = () -> mSuggestionRequestSerial;

    private SwipeCorrectionLearner swipeLearnerIfAllowed(final SettingsValues values) {
        if (values == null || mConnection.hasSlowInputConnection()) return null;
        return BrSuggestionBrain.swipeLearnerIfAllowed(mLatinIME,
                mLatinIME.getCurrentInputEditorInfo(), values);
    }

    private boolean mayLearnSwipe(final SettingsValues values) {
        return swipeLearnerIfAllowed(values) != null;
    }

    /** Privacy boundaries must not carry an unfinished swipe receipt across modes. */
    public void clearPendingPrivateLearning() {
        clearVerifiedEdits();
        clearCorrectionRecall();
        clearTransientCorrectionMemory();
        mCurrentSwipeSkeleton = null;
        mRejectedSwipeSkeleton = null;
        mRejectedSwipeAt = 0L;
        mIgnoreOldContextUntilWordCommit = true;
        mLastInteractionUptime = 0L;
        if (mSuggest != null) mSuggest.clearNextWordSuggestionsCache();
    }

    private void markContextInteraction(final long now) {
        if (SwipeContextWindow.expired(mLastInteractionUptime, now)) {
            mIgnoreOldContextUntilWordCommit = true;
            mRejectedSwipeSkeleton = null;
            mCurrentSwipeSkeleton = null;
        }
        mLastInteractionUptime = now;
    }

    private void confirmSwipeCorrection(final SettingsValues values,
            final String skeleton, final String word) {
        final SwipeCorrectionLearner learner = skeleton == null ? null : swipeLearnerIfAllowed(values);
        if (learner != null) learner.confirm(skeleton, word);
    }

    /**
     * Create a new instance of the input logic.
     * 
     * @param latinIME                    the instance of the parent LatinIME. We
     *                                    should remove this when we can.
     * @param suggestionStripViewAccessor an object to access the suggestion strip
     *                                    view.
     * @param dictionaryFacilitator       facilitator for getting suggestions and
     *                                    updating user history
     *                                    dictionary.
     */
    public InputLogic(final LatinIME latinIME,
            final SuggestionStripViewAccessor suggestionStripViewAccessor,
            final DictionaryFacilitator dictionaryFacilitator) {
        mLatinIME = latinIME;
        mCorrectionRejection = new CorrectionRejectionSession(mLatinIME.mHandler);
        mSuggestionStripViewAccessor = suggestionStripViewAccessor;
        mWordComposer = new WordComposer();
        mConnection = new RichInputConnection(latinIME);
        mInputLogicHandler = new InputLogicHandler(mLatinIME.mHandler, this);
        mSuggest = new Suggest(dictionaryFacilitator);
        mDictionaryFacilitator = dictionaryFacilitator;
    }

    /**
     * Initializes the input logic for input in an editor.
     * <p>
     * Call this when input starts or restarts in some editor (typically, in
     * onStartInputView).
     *
     * @param combiningSpec  the combining spec string for this subtype (from extra
     *                       value)
     * @param settingsValues the current settings values
     */
    public void startInput(final String combiningSpec, final SettingsValues settingsValues) {
        clearVerifiedEdits();
        clearCorrectionRecall();
        invalidateSuggestionRequests();
        clearTransientCorrectionMemory();
        mCurrentSwipeSkeleton = null;
        mRejectedSwipeSkeleton = null;
        mLastInteractionUptime = 0L;
        mIgnoreOldContextUntilWordCommit = false;
        mEnteredText = null;
        mWordBeingCorrectedByCursor = null;
        mConnection.onStartInput();
        if (!mWordComposer.getTypedWord().isEmpty()) {
            // For messaging apps that offer send button, the IME does not get the
            // opportunity
            // to capture the last word. This block should capture those uncommitted words.
            // The timestamp at which it is captured is not accurate but close enough.
            StatsUtils.onWordCommitUserTyped(mWordComposer.getTypedWord(), mWordComposer.isBatchMode());
        }
        mWordComposer.restartCombining(combiningSpec);
        resetComposingState(true /* alsoResetLastComposedWord */);
        mDeleteCount = 0;
        mSpaceState = SpaceState.NONE;
        mRecapitalizeStatus.disable(); // Do not perform recapitalize until the cursor is moved once
        mCurrentlyPressedHardwareKeys.clear();
        mSuggestedWords = SuggestedWords.getEmptyInstance();
        // In some cases (e.g. after rotation of the device, or when scrolling the text
        // before bringing up keyboard)
        // editorInfo.initialSelStart is not the actual cursor position, so we try using
        // some heuristics to find the correct position.
        mConnection.tryFixIncorrectCursorPosition();
        cancelDoubleSpacePeriodCountdown();
        mInputLogicHandler.reset();
        mConnection.requestCursorUpdates(true, true);
        setInlineEmojiSearchAction(false);
    }

    /**
     * Call this when the subtype changes.
     * 
     * @param combiningSpec  the spec string for the combining rules
     * @param settingsValues the current settings values
     */
    public void onSubtypeChanged(final String combiningSpec, final SettingsValues settingsValues) {
        finishInput();
        startInput(combiningSpec, settingsValues);
    }

    /**
     * Call this when the orientation changes.
     * 
     * @param settingsValues the current values of the settings.
     */
    public void onOrientationChange(final SettingsValues settingsValues) {
        // If !isComposingWord, #commitTyped() is a no-op, but still, it's better to
        // avoid
        // the useless IPC of {begin,end}BatchEdit.
        if (mWordComposer.isComposingWord()) {
            mConnection.beginBatchEdit();
            // If we had a composition in progress, we need to commit the word so that the
            // suggestionsSpan will be added. This will allow resuming on the same
            // suggestions
            // after rotation is finished.
            commitTyped(settingsValues, LastComposedWord.NOT_A_SEPARATOR);
            mConnection.endBatchEdit();
        }
    }

    /**
     * Clean up the input logic after input is finished.
     */
    public void finishInput() {
        clearCorrectionRecall();
        invalidateSuggestionRequests();
        clearTransientCorrectionMemory();
        mCurrentSwipeSkeleton = null;
        mRejectedSwipeSkeleton = null;
        if (mWordComposer.isComposingWord()) {
            mConnection.finishComposingText();
            StatsUtils.onWordCommitUserTyped(mWordComposer.getTypedWord(), mWordComposer.isBatchMode());
        }
        resetComposingState(true);
        mInputLogicHandler.reset();
        mSpaceState = SpaceState.NONE;
    }

    /**
     * React to a string input.
     * <p>
     * This is triggered by keys that input many characters at once, like the ".com"
     * key or
     * some additional keys for example.
     *
     * @param settingsValues the current values of the settings.
     * @param event          the input event containing the data.
     * @return the complete transaction object
     */
    public InputTransaction onTextInput(final SettingsValues settingsValues, final Event event,
            final int keyboardShiftMode, final LatinIME.UIHandler handler) {
        return onTextInputWithOrigin(settingsValues, event, keyboardShiftMode, handler, false, false);
    }

    /**
     * Voice-origin text must still refresh suggestions/Emoji, but must not confirm a swipe,
     * accept an unrelated pending autocorrection or add dictated content to personal history.
     * No audio or transcript is ever stored by this insertion path.
     */
    public InputTransaction onPrivateVoiceTextInput(final SettingsValues settingsValues, final Event event,
            final int keyboardShiftMode, final LatinIME.UIHandler handler) {
        return onPrivateVoiceTextInput(settingsValues, event, keyboardShiftMode, handler, false);
    }

    public InputTransaction onPrivateVoiceTextInput(final SettingsValues settingsValues, final Event event,
            final int keyboardShiftMode, final LatinIME.UIHandler handler, final boolean replaceVoiceDraft) {
        return onTextInputWithOrigin(settingsValues, event, keyboardShiftMode, handler, true, replaceVoiceDraft);
    }

    /** Clear composition and private learning state before a direct credential commit. */
    public void preparePrivateCredential() {
        invalidateSuggestionRequests();
        preparePrivateVoiceDraft();
        clearPendingPrivateLearning();
    }

    /** Prepare one already-verified explicit BR Context edit without correction or learning. */
    public void prepareForContextualAction() {
        clearVerifiedEdits();
        invalidateRecallForEdit();
        clearAdaptiveTouchProof();
        mConnection.finishComposingText();
        resetComposingState(true);
        clearTransientCorrectionMemory();
        mCurrentSwipeSkeleton = null;
        mRejectedSwipeSkeleton = null;
        mWordBeingCorrectedByCursor = null;
        mEnteredText = null;
        mSpaceState = SpaceState.NONE;
    }

    /** Commit only the explicitly selected suffix or replacement; never train dictionaries. */
    public void commitContextualAction(final String text, final int newCursorPosition) {
        if (TextUtils.isEmpty(text)) return;
        mConnection.commitText(text, newCursorPosition);
        mSuggestionStripViewAccessor.setNeutralSuggestionStrip();
    }

    /** Finish an unrelated typed word without autocorrecting it before the first voice batch. */
    public void preparePrivateVoiceDraft() {
        mConnection.finishComposingText();
        resetComposingState(true);
        clearTransientCorrectionMemory();
        mCurrentSwipeSkeleton = null;
        mRejectedSwipeSkeleton = null;
        mWordBeingCorrectedByCursor = null;
        mSpaceState = SpaceState.NONE;
        mLatinIME.mHandler.cancelUpdateSuggestionStrip();
        mLatinIME.mHandler.cancelResumeSuggestions();
    }

    private InputTransaction onTextInputWithOrigin(final SettingsValues settingsValues, final Event event,
            final int keyboardShiftMode, final LatinIME.UIHandler handler, final boolean fromVoice,
            final boolean replaceVoiceDraft) {
        clearVerifiedEdits();
        invalidateRecallForEdit();
        clearTransientCorrectionMemory();
        // Dictated text must not confirm an unrelated swipe-correction candidate.
        mRejectedSwipeSkeleton = null;
        if (fromVoice) mCurrentSwipeSkeleton = null;
        final String rawText = event.getTextToCommit().toString();
        final InputTransaction inputTransaction = new InputTransaction(settingsValues, event,
                SystemClock.uptimeMillis(), mSpaceState,
                getActualCapsMode(settingsValues, keyboardShiftMode));
        mConnection.beginBatchEdit();
        if (fromVoice) {
            if (replaceVoiceDraft) mConnection.setComposingText("", 1);
            // Don't run commitCurrentAutoCorrection on a user's already-recognized voice phrase.
            mConnection.finishComposingText();
            resetComposingState(true /* alsoResetLastComposedWord */);
        } else if (mWordComposer.isComposingWord()) {
            if (mWordComposer.isCursorFrontOrMiddleOfComposingWord()) {
                // stop composing, otherwise the text will end up at the end of the current word
                mConnection.finishComposingText();
                resetComposingState(false);
            } else {
                commitCurrentAutoCorrection(settingsValues, rawText, handler);
                addToHistoryIfEmoji(rawText, settingsValues); // add emoji after committing text
            }
        } else {
            addToHistoryIfEmoji(rawText, settingsValues); // add emoji before resetting, otherwise lastComposedWord is
                                                          // empty
            resetComposingState(true /* alsoResetLastComposedWord */);
        }
        handler.postUpdateSuggestionStrip(SuggestedWords.INPUT_STYLE_TYPING);
        final String text = fromVoice ? rawText : performSpecificTldProcessingOnTextInput(rawText);
        if (SpaceState.PHANTOM == mSpaceState) {
            insertAutomaticSpaceIfOptionsAndTextAllow(settingsValues);
        }
        mConnection.commitText(text, 1);
        if (!fromVoice) StatsUtils.onWordCommitUserTyped(mEnteredText, mWordComposer.isBatchMode());
        mConnection.endBatchEdit();
        // Space state must be updated before calling updateShiftState
        mSpaceState = SpaceState.NONE;
        // Voice text belongs to the editor, not to a lasting IME field.
        mEnteredText = fromVoice ? null : text;
        mWordBeingCorrectedByCursor = null;
        inputTransaction.setDidAffectContents();
        inputTransaction.requireShiftUpdate(InputTransaction.SHIFT_UPDATE_NOW);
        return inputTransaction;
    }

    /**
     * A suggestion was picked from the suggestion strip.
     * 
     * @param settingsValues     the current values of the settings.
     * @param suggestionInfo     the suggestion info.
     * @param keyboardShiftState the shift state of the keyboard, as returned by
     *                           {@link helium314.keyboard.keyboard.KeyboardSwitcher#getKeyboardShiftMode()}
     * @return the complete transaction object
     */
    // Called from {@link SuggestionStripView} through the {@link
    // SuggestionStripView#Listener}
    // interface
    public InputTransaction onPickSuggestionManually(final SettingsValues settingsValues,
            final SuggestedWordInfo suggestionInfo, final int keyboardShiftState,
            final String currentKeyboardScript, final LatinIME.UIHandler handler) {
        clearVerifiedEdits();
        if (suggestionInfo.isKindOf(SuggestedWordInfo.KIND_SESSION_RECALL))
            return pickCorrectionRecall(settingsValues,suggestionInfo,keyboardShiftState,currentKeyboardScript,handler);
        invalidateRecallForEdit();
        if (isInlineEmojiSearchAction()) {
            deleteTextReplacedByEmoji();
        }

        final SuggestedWords suggestedWords = mSuggestedWords;
        final String suggestion = suggestionInfo.mWord;
        if (!isInlineEmojiSearchAction() && !suggestionInfo.isKindOf(SuggestedWordInfo.KIND_APP_DEFINED))
            confirmAdaptiveTouch(settingsValues, suggestion);
        else clearAdaptiveTouchProof();
        if (mWordComposer.isBatchMode() && mCurrentSwipeSkeleton != null
                && !suggestion.equalsIgnoreCase(mWordComposer.getTypedWord())) {
            confirmSwipeCorrection(settingsValues, mCurrentSwipeSkeleton, suggestion);
        }
        mCurrentSwipeSkeleton = null;
        mRejectedSwipeSkeleton = null;
        // If this is a punctuation picked from the suggestion strip, pass it to
        // onCodeInput
        if (suggestion.length() == 1 && suggestedWords.isPunctuationSuggestions()) {
            // We still want to log a suggestion click.
            StatsUtils.onPickSuggestionManually(mSuggestedWords, suggestionInfo, mDictionaryFacilitator);
            // Word separators are suggested before the user inputs something.
            // Rely on onCodeInput to do the complicated swapping/stripping logic
            // consistently.
            final Event event = Event.createPunctuationSuggestionPickedEvent(suggestionInfo);
            return onCodeInput(settingsValues, event, keyboardShiftState, currentKeyboardScript, handler);
        }

        final Event event = Event.createSuggestionPickedEvent(suggestionInfo);
        final InputTransaction inputTransaction = new InputTransaction(settingsValues,
                event, SystemClock.uptimeMillis(), mSpaceState, keyboardShiftState);
        // Manual pick affects the contents of the editor, so we take note of this. It's
        // important
        // for the sequence of language switching.
        inputTransaction.setDidAffectContents();
        mConnection.beginBatchEdit();
        if (SpaceState.PHANTOM == mSpaceState && suggestion.length() > 0
        // In the batch input mode, a manually picked suggested word should just replace
        // the current batch input text and there is no need for a phantom space.
                && !mWordComposer.isBatchMode()
                // when a commit was reverted and user chose a different suggestion, we don't
                // want
                // to insert a space before the picked word
                && !mJustRevertedACommit) {
            final int firstChar = Character.codePointAt(suggestion, 0);
            if (!settingsValues.isWordSeparator(firstChar)
                    || settingsValues.isUsuallyPrecededBySpace(firstChar)) {
                insertAutomaticSpaceIfOptionsAndTextAllow(settingsValues);
            }
        }
        mJustRevertedACommit = false;

        // TODO: We should not need the following branch. We should be able to take the
        // same
        // code path as for other kinds, use commitChosenWord, and do everything
        // normally. We will
        // however need to reset the suggestion strip right away, because we know we
        // can't take
        // the risk of calling commitCompletion twice because we don't know how the app
        // will react.
        if (suggestionInfo.isKindOf(SuggestedWordInfo.KIND_APP_DEFINED)) {
            mSuggestedWords = SuggestedWords.getEmptyInstance();
            mSuggestionStripViewAccessor.setNeutralSuggestionStrip();
            inputTransaction.requireShiftUpdate(InputTransaction.SHIFT_UPDATE_NOW);
            resetComposingState(true /* alsoResetLastComposedWord */);
            mConnection.commitCompletion(suggestionInfo.mApplicationSpecifiedCompletionInfo);
            mConnection.endBatchEdit();
            return inputTransaction;
        }

        commitChosenWord(settingsValues, suggestion, LastComposedWord.COMMIT_TYPE_MANUAL_PICK,
                LastComposedWord.NOT_A_SEPARATOR);
        mConnection.endBatchEdit();
        // Don't allow cancellation of manual pick
        mLastComposedWord.deactivate();
        // Space state must be updated before calling updateShiftState
        if (settingsValues.mAutospaceAfterSuggestion)
            mSpaceState = SpaceState.PHANTOM;
        inputTransaction.requireShiftUpdate(InputTransaction.SHIFT_UPDATE_NOW);
        setInlineEmojiSearchAction(false);

        // If we're not showing the "Touch again to save", then update the suggestion
        // strip.
        // That's going to be predictions (or punctuation suggestions), so
        // INPUT_STYLE_NONE.
        handler.postUpdateSuggestionStrip(SuggestedWords.INPUT_STYLE_NONE);

        StatsUtils.onPickSuggestionManually(mSuggestedWords, suggestionInfo, mDictionaryFacilitator);
        StatsUtils.onWordCommitSuggestionPickedManually(suggestionInfo.mWord, mWordComposer.isBatchMode());
        return inputTransaction;
    }

    /**
     * A contextual Emoji suggestion is an insertion, not a spelling correction.
     * Finish the exact composing word first; then insert at the editor cursor with
     * one optional separating space. Do not route Emoji through commitChosenWord.
     */
    public InputTransaction onInsertEmojiSuggestion(final SettingsValues settingsValues,
            final String emoji, final int keyboardShiftState, final LatinIME.UIHandler handler) {
        clearVerifiedEdits();
        invalidateRecallForEdit();
        clearAdaptiveTouchProof();
        final Event event = Event.createSoftwareTextEvent(emoji, KeyCode.MULTIPLE_CODE_POINTS, null);
        final InputTransaction transaction = new InputTransaction(settingsValues, event,
                SystemClock.uptimeMillis(), mSpaceState, keyboardShiftState);
        mConnection.beginBatchEdit();
        if (mWordComposer.isComposingWord()) {
            if (mWordComposer.isCursorFrontOrMiddleOfComposingWord()) {
                mConnection.finishComposingText();
                resetComposingState(false);
            } else {
                // Do not auto-correct "happy" into an unrelated word when the
                // owner explicitly chose 🎉 instead of a text candidate.
                commitTyped(settingsValues, LastComposedWord.NOT_A_SEPARATOR);
            }
        }
        final CharSequence preceding = mConnection.getTextBeforeCursor(2, 0);
        if (EmojiSuggestionInsertPolicy.needsSpace(preceding,
                settingsValues.mInputAttributes.mShouldInsertSpacesAutomatically)) {
            mConnection.commitText(" ", 1);
        }
        // Reuse the native last-word -> Emoji history path before clearing it.
        addToHistoryIfEmoji(emoji, settingsValues);
        mConnection.commitText(emoji, 1);
        resetComposingState(true);
        mSpaceState = SpaceState.NONE;
        mEnteredText = emoji;
        mWordBeingCorrectedByCursor = null;
        mConnection.endBatchEdit();
        transaction.setDidAffectContents();
        transaction.requireShiftUpdate(InputTransaction.SHIFT_UPDATE_NOW);
        handler.postUpdateSuggestionStrip(SuggestedWords.INPUT_STYLE_TYPING);
        return transaction;
    }

    /**
     * Consider an update to the cursor position. Evaluate whether this update has
     * happened as
     * part of normal typing or whether it was an explicit cursor move by the user.
     * In any case,
     * do the necessary adjustments.
     * 
     * @param oldSelStart    old selection start
     * @param oldSelEnd      old selection end
     * @param newSelStart    new selection start
     * @param newSelEnd      new selection end
     * @param settingsValues the current values of the settings.
     * @return whether the cursor has moved as a result of user interaction.
     */
    public boolean onUpdateSelection(final int oldSelStart, final int oldSelEnd, final int newSelStart,
            final int newSelEnd, final int composingSpanStart, final int composingSpanEnd,
            final SettingsValues settingsValues) {
        if (mConnection.isBelatedExpectedUpdate(oldSelStart, newSelStart, oldSelEnd, newSelEnd, composingSpanStart,
                composingSpanEnd)) {
            return false;
        }
        clearTransientCorrectionMemory();
        clearVerifiedEdits();
        clearRecallDisplay();
        if (newSelStart != newSelEnd || (oldSelStart == newSelStart && oldSelEnd == newSelEnd))
            clearCorrectionRecall();
        // TODO: the following is probably better done in resetEntireInputState().
        // it should only happen when the cursor moved, and the very purpose of the
        // test below is to narrow down whether this happened or not. Likewise with
        // the call to updateShiftState.
        // We set this to NONE because after a cursor move, we don't want the space
        // state-related special processing to kick in.
        mSpaceState = SpaceState.NONE;

        final boolean selectionChangedOrSafeToReset = oldSelStart != newSelStart || oldSelEnd != newSelEnd // selection
                                                                                                           // changed
                || !mWordComposer.isComposingWord(); // safe to reset
        final boolean hasOrHadSelection = (oldSelStart != oldSelEnd || newSelStart != newSelEnd);
        final int moveAmount = newSelStart - oldSelStart;
        // As an added small gift from the framework, it happens upon rotation when
        // there
        // is a selection that we get a wrong cursor position delivered to startInput()
        // that
        // does not get reflected in the oldSel{Start,End} parameters to the next call
        // to
        // onUpdateSelection. In this case, we may have set a composition, and when
        // we're here
        // we realize we shouldn't have. In theory, in this case,
        // selectionChangedOrSafeToReset
        // should be true, but that is if the framework had taken that wrong cursor
        // position
        // into account, which means we have to reset the entire composing state
        // whenever there
        // is or was a selection regardless of whether it changed or not.
        if (hasOrHadSelection || !settingsValues.needsToLookupSuggestions()
                || (selectionChangedOrSafeToReset
                        && !mWordComposer.moveCursorByAndReturnIfInsideComposingWord(moveAmount))) {
            // If we are composing a word and moving the cursor, we would want to set a
            // suggestion span for recorrection to work correctly. Unfortunately, that
            // would involve the keyboard committing some new text, which would move the
            // cursor back to where it was. Latin IME could then fix the position of the
            // cursor
            // again, but the asynchronous nature of the calls results in this wreaking
            // havoc
            // with selection on double tap and the like.
            // Another option would be to send suggestions each time we set the composing
            // text, but that is probably too expensive to do, so we decided to leave things
            // as is.
            // Also, we're posting a resume suggestions message, and this will update the
            // suggestions strip in a few milliseconds, so if we cleared the suggestion
            // strip here
            // we'd have the suggestion strip noticeably janky. To avoid that, we don't
            // clear
            // it here, which means we'll keep outdated suggestions for a split second but
            // the
            // visual result is better.
            resetEntireInputState(newSelStart, newSelEnd, false /* clearSuggestionStrip */);
            // If the user is in the middle of correcting a word, we should learn it before
            // moving
            // the cursor away.
            if (!TextUtils.isEmpty(mWordBeingCorrectedByCursor)) {
                performAdditionToUserHistoryDictionary(settingsValues, mWordBeingCorrectedByCursor,
                        NgramContext.EMPTY_PREV_WORDS_INFO);
            }
        } else {
            // resetEntireInputState calls resetCachesUponCursorMove, but forcing the
            // composition to end. But in all cases where we don't reset the entire input
            // state, we still want to tell the rich input connection about the new cursor
            // position so that it can update its caches.
            mConnection.resetCachesUponCursorMoveAndReturnSuccess(
                    newSelStart, newSelEnd, false /* shouldFinishComposition */);
        }

        // The cursor has been moved : we now accept to perform recapitalization
        mRecapitalizeStatus.enable();
        // We moved the cursor. If we are touching a word, we need to resume suggestion.
        mLatinIME.mHandler.postResumeSuggestions(true /* shouldDelay */);
        // Stop the last recapitalization, if started.
        mRecapitalizeStatus.stop();
        mWordBeingCorrectedByCursor = null;
        return true;
    }

    public boolean moveCursorByAndReturnIfInsideComposingWord(int distance) {
        return mWordComposer.moveCursorByAndReturnIfInsideComposingWord(distance);
    }

    /**
     * React to a code input. It may be a code point to insert, or a symbolic value
     * that influences
     * the keyboard behavior.
     * <p>
     * Typically, this is called whenever a key is pressed on the software keyboard.
     * This is not
     * the entry point for gesture input; see the onBatchInput* family of functions
     * for this.
     *
     * @param settingsValues    the current settings values.
     * @param event             the event to handle.
     * @param keyboardShiftMode the current shift mode of the keyboard, as returned
     *                          by
     *                          {@link helium314.keyboard.keyboard.KeyboardSwitcher#getKeyboardShiftMode()}
     * @return the complete transaction object
     */
    public InputTransaction onCodeInput(final SettingsValues settingsValues,
            @NonNull final Event event, final int keyboardShiftMode,
            final String currentKeyboardScript, final LatinIME.UIHandler handler) {
        if (event.getKeyCode()!=KeyCode.UNDO && event.getKeyCode()!=KeyCode.REDO) clearVerifiedEdits();
        if (!mRecallMemory.isEmpty() || mRecallCandidate != null) {
            if (event.isFunctionalKeyEvent() && event.getKeyCode() != KeyCode.DELETE) {
                // Unknown functional operations may replace or delete an unbounded range.
                clearCorrectionRecall();
            } else invalidateRecallForEdit(event.getKeyCode() == KeyCode.DELETE);
        }
        if (!mAdaptiveActive) clearAdaptiveTouchProof();
        mWordBeingCorrectedByCursor = null;
        mJustRevertedACommit = false;
        final Event processedEvent = mWordComposer.…24403 tokens truncated…or every deleted prefix; the editor-scoped settle will request the latest.
        if (mLatinIME.isBackspaceSuggestionHoldActive()) return;
        if (suggestions.size() <= 1) {
            // If there weren't any suggestion spans on this word, suggestions#size() will
            // be 1
            // if shouldIncludeResumedWordInSuggestions is true, 0 otherwise. In this case,
            // we
            // have no useful suggestions, so we will try to compute some for it instead.
            mInputLogicHandler.getSuggestedWords(() -> getSuggestedWords(SuggestedWords.INPUT_STYLE_TYPING,
                    SuggestedWords.NOT_A_SEQUENCE_NUMBER, this::doShowSuggestionsAndClearAutoCorrectionIndicator));
        } else {
            // We found suggestion spans in the word. We'll create the SuggestedWords out of
            // them, and make willAutoCorrect false. We make typedWordValid false, because
            // the
            // color of the word in the suggestion strip changes according to this
            // parameter,
            // and false gives the correct color.
            final SuggestedWords suggestedWords = new SuggestedWords(suggestions,
                    null /* rawSuggestions */, typedWordInfo, false /* typedWordValid */,
                    false /* willAutoCorrect */, false /* isObsoleteSuggestions */,
                    SuggestedWords.INPUT_STYLE_RECORRECTION, SuggestedWords.NOT_A_SEQUENCE_NUMBER);
            doShowSuggestionsAndClearAutoCorrectionIndicator(suggestedWords);
        }
    }

    private void doShowSuggestionsAndClearAutoCorrectionIndicator(final SuggestedWords suggestedWords) {
        mIsAutoCorrectionIndicatorOn = false;
        mLatinIME.mHandler.setSuggestions(suggestedWords);
    }

    /**
     * Reverts a previous commit with auto-correction.
     * <p>
     * This is triggered upon pressing backspace just after a commit with
     * auto-correction.
     *
     * @param inputTransaction The transaction in progress.
     */
    private boolean revertCommit(final InputTransaction inputTransaction) {
        final android.view.inputmethod.InputConnection revertConnection = mLatinIME.getCurrentInputConnection();
        final long revertEditorGeneration = mLatinIME.editorGeneration();
        final CharSequence originallyTypedWord = mLastComposedWord.mTypedWord;
        final CharSequence committedWord = mLastComposedWord.mCommittedWord;
        final String committedWordString = committedWord.toString();
        final int cancelLength = committedWord.length();
        final String separatorString = mLastComposedWord.mSeparatorString;
        // If our separator is a space, we won't actually commit it,
        // but set the space state to PHANTOM so that a space will be inserted
        // on the next keypress
        final boolean usePhantomSpace = separatorString.equals(Constants.STRING_SPACE);
        // We want java chars, not codepoints for the following.
        final int separatorLength = separatorString.length();
        final int deleteLength = cancelLength + separatorLength;
        final String stringToCommit = originallyTypedWord
                + (usePhantomSpace ? "" : separatorString);
        // Retain only a bounded editor suffix in this method's transient stack so
        // both sides of the undo transaction can be verified against the host.
        final CharSequence actual;
        try {
            actual = revertConnection == null ? null
                    : revertConnection.getTextBeforeCursor(deleteLength + 64, 0);
        } catch (Exception ignored) {
            mLastComposedWord = LastComposedWord.NOT_A_COMPOSED_WORD;
            return false;
        }
        if (mWordComposer.isComposingWord() || revertConnection == null
                || revertEditorGeneration != mLatinIME.editorGeneration()
                || revertConnection != mLatinIME.getCurrentInputConnection()
                || mConnection.hasSelection()
                || !CorrectionRevertGuard.matchesSuffix(actual, committedWord, separatorString)) {
            mLastComposedWord = LastComposedWord.NOT_A_COMPOSED_WORD;
            return false;
        }
        final int precedingLength = actual.length() - deleteLength;
        mConnection.deleteTextBeforeCursor(deleteLength);
        final CharSequence hostPrefixAfterDelete;
        try {
            hostPrefixAfterDelete = revertConnection.getTextBeforeCursor(precedingLength, 0);
        } catch (Exception ignored) {
            mLastComposedWord = LastComposedWord.NOT_A_COMPOSED_WORD;
            return false;
        }
        if (revertConnection != mLatinIME.getCurrentInputConnection()
                || revertEditorGeneration != mLatinIME.editorGeneration()
                || mConnection.hasSelection()
                || !CorrectionRevertGuard.matchesPrefixAfterDeletion(actual, hostPrefixAfterDelete,
                        committedWord, separatorString)) {
            mLastComposedWord = LastComposedWord.NOT_A_COMPOSED_WORD;
            return false;
        }
        // Preserve the context used by the former immediate unlearn call; after restoration,
        // this word would otherwise appear as the previous word in its own history removal.
        final NgramContext revertNgramContext = mConnection.getNgramContextFromNthPreviousWord(
                inputTransaction.getSettingsValues().mSpacingAndPunctuations, 2);
        final SpannableString textToCommit = new SpannableString(stringToCommit);
        if (committedWord instanceof SpannableString committedWordWithSuggestionSpans) {
            final Object[] spans = committedWordWithSuggestionSpans.getSpans(0,
                    committedWord.length(), Object.class);
            final int lastCharIndex = textToCommit.length() - 1;
            // We will collect all suggestions in the following array.
            final ArrayList<String> suggestions = new ArrayList<>();
            // First, add the committed word to the list of suggestions.
            suggestions.add(committedWordString);
            for (final Object span : spans) {
                // If this is a suggestion span, we check that the word is not the committed
                // word.
                // That should mostly be the case.
                // Given this, we add it to the list of suggestions, otherwise we discard it.
                if (span instanceof final SuggestionSpan suggestionSpan) {
                    for (final String suggestion : suggestionSpan.getSuggestions()) {
                        if (!suggestion.equals(committedWordString)) {
                            suggestions.add(suggestion);
                        }
                    }
                } else {
                    // If this is not a suggestion span, we just add it as is.
                    textToCommit.setSpan(span, 0, lastCharIndex, committedWordWithSuggestionSpans.getSpanFlags(span));
                }
            }
            // Add the suggestion list to the list of suggestions.
            textToCommit.setSpan(new SuggestionSpan(mLatinIME, inputTransaction.getSettingsValues().mLocale,
                    suggestions.toArray(new String[0]), 0, null),
                    0, lastCharIndex, 0);
        }

        if (inputTransaction.getSettingsValues().mSpacingAndPunctuations.mCurrentLanguageHasSpaces) {
            mConnection.commitText(textToCommit, 1);
            if (usePhantomSpace) {
                mJustRevertedACommit = true;
                mSpaceState = SpaceState.PHANTOM;
            }
        } else {
            // For languages without spaces, we revert the typed string but the cursor is
            // flush
            // with the typed word, so we need to resume suggestions right away.
            final int[] codePoints = StringUtils.toCodePointArray(stringToCommit);
            mWordComposer.setComposingWord(codePoints, mLatinIME.getCoordinatesForCurrentKeyboard(codePoints));
            setComposingTextInternal(textToCommit, 1);
        }
        // Don't restart suggestion yet. We'll restart if the user deletes the
        // separator.
        mLastComposedWord = LastComposedWord.NOT_A_COMPOSED_WORD;

        // We have a separator between the word and the cursor: we should show
        // predictions.
        clearTransientCorrectionMemory();
        final SettingsValues profileValues = inputTransaction.getSettingsValues();
        boolean restoredInHost = false;
        if (revertConnection == mLatinIME.getCurrentInputConnection()
                && revertEditorGeneration == mLatinIME.editorGeneration()) {
            try {
                final CharSequence hostText = revertConnection.getTextBeforeCursor(
                        precedingLength + stringToCommit.length(), 0);
                restoredInHost = CorrectionRevertGuard.confirmsRestoration(actual, hostText,
                        committedWord, separatorString, stringToCommit,
                        revertConnection == mLatinIME.getCurrentInputConnection() && !mConnection.hasSelection(),
                        revertEditorGeneration == mLatinIME.editorGeneration());
            } catch (Exception ignored) {
                // A host that cannot confirm the restored text contributes no rejection evidence.
            }
        }
        if (restoredInHost) {
            if (!TextUtils.isEmpty(committedWord)) {
                unlearnWord(committedWordString, profileValues, Constants.EVENT_REVERT, revertNgramContext);
            }
            if (mLatinIME.mayUseTransientCorrectionMemory(profileValues)
                    && !mConnection.hasSlowInputConnection()) {
                final EditorInfo profileEditor = mLatinIME.getCurrentInputEditorInfo();
                if (profileEditor != null && profileEditor.packageName != null
                        && profileEditor.packageName.equals(profileValues.mInputAttributes.mTargetApplicationPackageName)
                        && !originallyTypedWord.toString().equals(committedWordString)) {
                    helium314.keyboard.latin.settings.AppProfileStore.noteRejection(mLatinIME,
                            profileEditor.packageName, revertEditorGeneration,
                            SystemClock.elapsedRealtime(), profileValues);
                }
                rememberRejectedCorrection(profileValues, originallyTypedWord.toString(), committedWordString);
            }
        }
        inputTransaction.setRequiresUpdateSuggestions();
        return true;
    }

    /**
     * Factor in auto-caps and manual caps and compute the current caps mode.
     * 
     * @param settingsValues    the current settings values.
     * @param keyboardShiftMode the current shift mode of the keyboard. See
     *                          KeyboardSwitcher#getKeyboardShiftMode() for possible
     *                          values.
     * @return the actual caps mode the keyboard is in right now.
     */
    private int getActualCapsMode(final SettingsValues settingsValues,
            final int keyboardShiftMode) {
        if (keyboardShiftMode != WordComposer.CAPS_MODE_AUTO_SHIFTED) {
            return keyboardShiftMode;
        }
        final int auto = getCurrentAutoCapsState(settingsValues);
        if (0 != (auto & TextUtils.CAP_MODE_CHARACTERS)) {
            return WordComposer.CAPS_MODE_AUTO_SHIFT_LOCKED;
        }
        if (0 != auto) {
            return WordComposer.CAPS_MODE_AUTO_SHIFTED;
        }
        return WordComposer.CAPS_MODE_OFF;
    }

    /**
     * Gets the current auto-caps state, factoring in the space state.
     * <p>
     * This method tries its best to do this in the most efficient possible manner.
     * It avoids
     * getting text from the editor if possible at all.
     * This is called from the KeyboardSwitcher (through a trampoline in LatinIME)
     * because it
     * needs to know auto caps state to display the right layout.
     *
     * @param settingsValues the relevant settings values
     * @return a caps mode from TextUtils.CAP_MODE_* or
     *         Constants.TextUtils.CAP_MODE_OFF.
     */
    public int getCurrentAutoCapsState(final SettingsValues settingsValues) {
        if (!settingsValues.mAutoCap)
            return Constants.TextUtils.CAP_MODE_OFF;

        final EditorInfo ei = getCurrentInputEditorInfo();
        if (ei == null)
            return Constants.TextUtils.CAP_MODE_OFF;
        final int inputType = settingsValues.mInputAttributes.mInputType;
        // Warning: this depends on mSpaceState, which may not be the most current
        // value. If
        // mSpaceState gets updated later, whoever called this may need to be told about
        // it.
        return mConnection.getCursorCapsMode(inputType, settingsValues.mSpacingAndPunctuations,
                SpaceState.PHANTOM == mSpaceState);
    }

    @Nullable
    public RecapitalizeMode getCurrentRecapitalizeState() {
        if (!mRecapitalizeStatus.isStarted()
                || !mRecapitalizeStatus.isSetAt(mConnection.getExpectedSelectionStart(),
                        mConnection.getExpectedSelectionEnd())) {
            // Not recapitalizing at the moment
            return null;
        }
        return mRecapitalizeStatus.getCurrentMode();
    }

    /**
     * @return the editor info for the current editor
     */
    private EditorInfo getCurrentInputEditorInfo() {
        return mLatinIME.getCurrentInputEditorInfo();
    }

    /**
     * Get n-gram context from the nth previous word before the cursor as context
     * for the suggestion process.
     * 
     * @param spacingAndPunctuations the current spacing and punctuations settings.
     * @param nthPreviousWord        reverse index of the word to get (1-indexed)
     * @return the information of previous words
     */
    public NgramContext getNgramContextFromNthPreviousWordForSuggestion(
            final SpacingAndPunctuations spacingAndPunctuations, final int nthPreviousWord) {
        if (mIgnoreOldContextUntilWordCommit || Settings.getValues().mInputAttributes.mVaultPrivateEditor) return NgramContext.BEGINNING_OF_SENTENCE;
        if (spacingAndPunctuations.mCurrentLanguageHasSpaces) {
            // If we are typing in a language with spaces we can just look up the previous
            // word information from textview.
            return mConnection.getNgramContextFromNthPreviousWord(spacingAndPunctuations, nthPreviousWord);
        }
        if (LastComposedWord.NOT_A_COMPOSED_WORD == mLastComposedWord) {
            return NgramContext.BEGINNING_OF_SENTENCE;
        }
        return new NgramContext(new NgramContext.WordInfo(mLastComposedWord.mCommittedWord.toString()));
    }

    /**
     * Tests the passed word for resumability.
     * <p>
     * We can resume suggestions on words whose first code point is a word code
     * point (with some
     * nuances: check the code for details).
     *
     * @param settings the current values of the settings.
     * @param word     the word to evaluate.
     * @return whether it's fine to resume suggestions on this word.
     */
    private static boolean isResumableWord(final SettingsValues settings, final String word) {
        final int firstCodePoint = word.codePointAt(0);
        return settings.isWordCodePoint(firstCodePoint)
                && Constants.CODE_SINGLE_QUOTE != firstCodePoint
                && Constants.CODE_DASH != firstCodePoint;
    }

    /**
     * @param actionId the action to perform
     */
    private void performEditorAction(final int actionId) {
        mConnection.performEditorAction(actionId);
    }

    /**
     * Perform the processing specific to inputting TLDs.
     * <p>
     * Some keys input a TLD (specifically, the ".com" key) and this warrants some
     * specific
     * processing. First, if this is a TLD, we ignore PHANTOM spaces -- this is done
     * by type
     * of character in onCodeInput, but since this gets inputted as a whole string
     * we need to
     * do it here specifically. Then, if the last character before the cursor is a
     * period, then
     * we cut the dot at the start of ".com". This is because humans tend to type
     * "www.google."
     * and then press the ".com" key and instinctively don't expect to get
     * "www.google..com".
     *
     * @param text the raw text supplied to onTextInput
     * @return the text to actually send to the editor
     */
    private String performSpecificTldProcessingOnTextInput(final String text) {
        if (text.length() <= 1 || text.charAt(0) != Constants.CODE_PERIOD
                || !Character.isLetter(text.charAt(1))) {
            // Not a tld: do nothing.
            return text;
        }
        // We have a TLD (or something that looks like this): make sure we don't add
        // a space even if currently in phantom mode.
        mSpaceState = SpaceState.NONE;
        final int codePointBeforeCursor = mConnection.getCodePointBeforeCursor();
        // If no code point, #getCodePointBeforeCursor returns NOT_A_CODE_POINT.
        if (Constants.CODE_PERIOD == codePointBeforeCursor) {
            return text.substring(1);
        }
        return text;
    }

    /**
     * Handle a press on the settings key.
     */
    private void onSettingsKeyPressed() {
        mLatinIME.displaySettingsDialog();
    }

    /**
     * Resets the whole input state to the starting state.
     * <p>
     * This will clear the composing word, reset the last composed word, clear the
     * suggestion
     * strip and tell the input connection about it so that it can refresh its
     * caches.
     *
     * @param newSelStart          the new selection start, in java characters.
     * @param newSelEnd            the new selection end, in java characters.
     * @param clearSuggestionStrip whether this method should clear the suggestion
     *                             strip.
     */
    // TODO: how is this different from startInput ?!
    private void resetEntireInputState(final int newSelStart, final int newSelEnd,
            final boolean clearSuggestionStrip) {
        final boolean shouldFinishComposition = mWordComposer.isComposingWord();
        resetComposingState(true /* alsoResetLastComposedWord */);
        if (clearSuggestionStrip) {
            mSuggestionStripViewAccessor.setNeutralSuggestionStrip();
        }
        mConnection.resetCachesUponCursorMoveAndReturnSuccess(newSelStart, newSelEnd, shouldFinishComposition);
    }

    /**
     * Resets only the composing state.
     * <p>
     * Compare #resetEntireInputState, which also clears the suggestion strip and
     * resets the
     * input connection caches. This only deals with the composing state.
     *
     * @param alsoResetLastComposedWord whether to also reset the last composed
     *                                  word.
     */
    private void resetComposingState(final boolean alsoResetLastComposedWord) {
        clearAdaptiveTouchProof();
        mWordComposer.reset();
        if (alsoResetLastComposedWord) {
            mLastComposedWord = LastComposedWord.NOT_A_COMPOSED_WORD;
        }
    }

    /**
     * Make a {@link helium314.keyboard.latin.SuggestedWords} object containing a
     * typed word
     * and obsolete suggestions.
     * See
     * {@link helium314.keyboard.latin.SuggestedWords#getTypedWordAndPreviousSuggestions(
     * SuggestedWordInfo, helium314.keyboard.latin.SuggestedWords)}.
     * 
     * @param typedWordInfo          The typed word as a SuggestedWordInfo.
     * @param previousSuggestedWords The previously suggested words.
     * @return Obsolete suggestions with the newly typed word.
     */
    static SuggestedWords retrieveOlderSuggestions(final SuggestedWordInfo typedWordInfo,
            final SuggestedWords previousSuggestedWords) {
        final SuggestedWords oldSuggestedWords = previousSuggestedWords.isPunctuationSuggestions()
                ? SuggestedWords.getEmptyInstance()
                : previousSuggestedWords;
        final ArrayList<SuggestedWords.SuggestedWordInfo> typedWordAndPreviousSuggestions = SuggestedWords
                .getTypedWordAndPreviousSuggestions(typedWordInfo, oldSuggestedWords);
        return new SuggestedWords(typedWordAndPreviousSuggestions, null /* rawSuggestions */,
                typedWordInfo, false /* typedWordValid */, false /* hasAutoCorrectionCandidate */,
                true /* isObsoleteSuggestions */, oldSuggestedWords.mInputStyle,
                SuggestedWords.NOT_A_SEQUENCE_NUMBER);
    }

    /**
     * @return the current {@link Locale} of the {@link #mDictionaryFacilitator} if
     *         available. Otherwise
     *         {@link Locale#ROOT}.
     */
    @NonNull
    private Locale getDictionaryFacilitatorLocale() {
        return mDictionaryFacilitator != null ? mDictionaryFacilitator.getCurrentLocale() : Locale.ROOT;
    }

    /**
     * Gets a chunk of text with or the auto-correction indicator underline span as
     * appropriate.
     * <p>
     * This method looks at the old state of the auto-correction indicator to put or
     * not put
     * the underline span as appropriate. It is important to note that this does not
     * correspond
     * exactly to whether this word will be auto-corrected to or not: what's
     * important here is
     * to keep the same indication as before.
     * When we add a new code point to a composing word, we don't know yet if we are
     * going to
     * auto-correct it until the suggestions are computed. But in the mean time, we
     * still need
     * to display the character and to extend the previous underline. To avoid any
     * flickering,
     * the underline should keep the same color it used to have, even if that's not
     * ultimately
     * the correct color for this new word. When the suggestions are finished
     * evaluating, we
     * will call this method again to fix the color of the underline.
     *
     * @param text the text on which to maybe apply the span.
     * @return the same text, with the auto-correction underline span if that's
     *         appropriate.
     */
    // TODO: Shouldn't this go in some *Utils class instead?
    private CharSequence getTextWithUnderline(final String text) {
        // TODO: Locale should be determined based on context and the text given.
        return mIsAutoCorrectionIndicatorOn
                ? SuggestionSpanUtilsKt.getTextWithAutoCorrectionIndicatorUnderline(
                        mLatinIME, text, getDictionaryFacilitatorLocale())
                : text;
    }

    /**
     * Sends a DOWN key event followed by an UP key event to the editor.
     * <p>
     * If possible at all, avoid using this method. It causes all sorts of race
     * conditions with
     * the text view because it goes through a different, asynchronous binder. Also,
     * batch edits
     * are ignored for key events. Use the normal software input methods instead.
     *
     * @param keyCode the key code to send inside the key event.
     */
    public void sendDownUpKeyEvent(final int keyCode) {
        sendDownUpKeyEventWithMetaState(keyCode, 0);
    }

    /**
     * Sends a DOWN key event followed by an UP key event to the editor.
     * <p>
     * If possible at all, avoid using this method. It causes all sorts of race
     * conditions with
     * the text view because it goes through a different, asynchronous binder. Also,
     * batch edits
     * are ignored for key events. Use the normal software input methods instead.
     *
     * @param keyCode   the key code to send inside the key event.
     * @param metaState the meta state to send inside the key event, e.g.
     *                  KeyEvent.META_CTRL_ON
     */
    public void sendDownUpKeyEventWithMetaState(final int keyCode, final int metaState) {
        final long eventTime = SystemClock.uptimeMillis();
        mConnection.sendKeyEvent(new KeyEvent(eventTime, eventTime,
                KeyEvent.ACTION_DOWN, keyCode, 0, metaState, KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
                KeyEvent.FLAG_SOFT_KEYBOARD | KeyEvent.FLAG_KEEP_TOUCH_MODE));
        mConnection.sendKeyEvent(new KeyEvent(SystemClock.uptimeMillis(), eventTime,
                KeyEvent.ACTION_UP, keyCode, 0, metaState, KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
                KeyEvent.FLAG_SOFT_KEYBOARD | KeyEvent.FLAG_KEEP_TOUCH_MODE));
    }

    /**
     * Insert an automatic space, if the options allow it.
     * <p>
     * This checks the options and the text before the cursor are appropriate before
     * inserting
     * an automatic space.
     *
     * @param settingsValues the current values of the settings.
     */
    private void insertAutomaticSpaceIfOptionsAndTextAllow(final SettingsValues settingsValues) {
        if (settingsValues.shouldInsertSpacesAutomatically()
                && settingsValues.mSpacingAndPunctuations.mCurrentLanguageHasSpaces
                && !helium314.keyboard.latin.brain.BrContextPolicy.isLiteralContextSuffix(
                        mConnection.getTextBeforeCursor(96, 0))
                && !textBeforeCursorMayBeUrlOrSimilar(settingsValues, true)
                && !mConnection.textBeforeCursorLooksLikeURL() // adding this check to textBeforeCursorMayBeUrlOrSimilar
                                                               // might not be wanted for word continuation (see effect
                                                               // on unit tests)
                && !(mConnection.getCodePointBeforeCursor() == Constants.CODE_PERIOD
                        && mConnection.wordBeforeCursorMayBeEmail())) {
            mConnection.commitCodePoint(Constants.CODE_SPACE);
            // todo: why not remove phantom space state?
        }
    }

    private boolean textBeforeCursorMayBeUrlOrSimilar(final SettingsValues settingsValues, final Boolean forAutoSpace) {
        // URL / mail field and no space -> may be URL
        if (InputTypeUtils.isUriOrEmailType(settingsValues.mInputAttributes.mInputType) &&
        // we never want to commit the first part of the url, but we want to insert
        // autospace if text might be a normal word
                (forAutoSpace
                        ? mConnection.nonWordCodePointAndNoSpaceBeforeCursor(settingsValues.mSpacingAndPunctuations) // avoid
                                                                                                                     // detecting
                                                                                                                     // URL
                                                                                                                     // if
                                                                                                                     // it
                                                                                                                     // could
                                                                                                                     // be
                                                                                                                     // a
                                                                                                                     // word
                        : !mConnection.spaceBeforeCursor()))
            return true;
        // already contains a SometimesWordConnector -> may be URL (not so sure, only do
        // with detection enabled
        if (settingsValues.mUrlDetectionEnabled
                && settingsValues.mSpacingAndPunctuations.containsSometimesWordConnector(mWordComposer.getTypedWord()))
            return true;
        // "://" before typed word -> very much looks like URL
        final CharSequence textBeforeCursor = mConnection.getTextBeforeCursor(mWordComposer.getTypedWord().length() + 3,
                0);
        if (textBeforeCursor != null && textBeforeCursor.toString().startsWith("://"))
            return true;
        return false;
    }

    /**
     * Do the final processing after a batch input has ended. This commits the word
     * to the editor.
     * 
     * @param settingsValues the current values of the settings.
     * @param suggestedWords suggestedWords to use.
     */
    public void onUpdateTailBatchInputCompleted(final SettingsValues settingsValues,
            final SuggestedWords suggestedWords, final KeyboardSwitcher keyboardSwitcher) {
        final String batchInputText = suggestedWords.isEmpty() ? null : suggestedWords.getWord(0);
        if (TextUtils.isEmpty(batchInputText)) {
            return;
        }
        mConnection.beginBatchEdit();
        if (SpaceState.PHANTOM == mSpaceState) {
            insertAutomaticSpaceIfOptionsAndTextAllow(settingsValues);
            mSpaceState = SpaceState.NONE;
        }
        enterInlineEmojiSearchIfNeeded(batchInputText.codePointAt(0), settingsValues);
        mWordComposer.setBatchInputWord(batchInputText);
        setComposingTextInternal(batchInputText, 1);
        mConnection.endBatchEdit();
        // Space state must be updated before calling updateShiftState
        if (settingsValues.mAutospaceAfterGestureTyping)
            mSpaceState = SpaceState.PHANTOM;
        keyboardSwitcher.requestUpdatingShiftState(getCurrentAutoCapsState(settingsValues),
                getCurrentRecapitalizeState());

        if (isInlineEmojiSearchAction()) {
            searchForEmojiInline(SuggestedWords.NOT_A_SEQUENCE_NUMBER, mLatinIME::setSuggestions);
        }
    }

    /**
     * Commit the typed string to the editor.
     * <p>
     * This is typically called when we should commit the currently composing word
     * without applying
     * auto-correction to it. Typically, we come here upon pressing a separator when
     * the keyboard
     * is configured to not do auto-correction at all (because of the settings or
     * the properties of
     * the editor). In this case, `separatorString' is set to the separator that was
     * pressed.
     * We also come here in a variety of cases with external user action. For
     * example, when the
     * cursor is moved while there is a composition, or when the keyboard is closed,
     * or when the
     * user presses the Send button for an SMS, we don't auto-correct as that would
     * be unexpected.
     * In this case, `separatorString' is set to NOT_A_SEPARATOR.
     *
     * @param settingsValues  the current values of the settings.
     * @param separatorString the separator that's causing the commit, or
     *                        NOT_A_SEPARATOR if none.
     */
    public void commitTyped(final SettingsValues settingsValues, final String separatorString) {
        if (!mWordComposer.isComposingWord())
            return;
        final String typedWord = mWordComposer.getTypedWord();
        if (typedWord.length() > 0) {
            final boolean isBatchMode = mWordComposer.isBatchMode();
            commitChosenWord(settingsValues, typedWord, LastComposedWord.COMMIT_TYPE_USER_TYPED_WORD, separatorString);
            StatsUtils.onWordCommitUserTyped(typedWord, isBatchMode);
        }
    }

    /**
     * Commit the current auto-correction.
     * <p>
     * This will commit the best guess of the keyboard regarding what the user meant
     * by typing
     * the currently composing word. The IME computes suggestions and assigns a
     * confidence score
     * to each of them; when it's confident enough in one suggestion, it replaces
     * the typed string
     * by this suggestion at commit time. When it's not confident enough, or when it
     * has no
     * suggestions, or when the settings or environment does not allow for
     * auto-correction, then
     * this method just commits the typed string.
     * Note that if suggestions are currently being computed in the background, this
     * method will
     * block until the computation returns. This is necessary for consistency (it
     * would be very
     * strange if pressing space would commit a different word depending on how fast
     * you press).
     *
     * @param settingsValues the current value of the settings.
     * @param separator      the separator that's causing the commit to happen.
     */
    private void commitCurrentAutoCorrection(final SettingsValues settingsValues,
            final String separator, final LatinIME.UIHandler handler) {
        // Complete any pending suggestions query first
        if (handler.hasPendingUpdateSuggestions()) {
            handler.cancelUpdateSuggestionStrip();
            // To know the input style here, we should retrieve the in-flight "update
            // suggestions"
            // message and read its arg1 member here. However, the Handler class does not
            // let
            // us retrieve this message, so we can't do that. But in fact, we notice that
            // we only ever come here when the input style was typing. In the case of batch
            // input, we update the suggestions synchronously when the tail batch comes.
            // Likewise
            // for application-specified completions. As for recorrections, we never
            // auto-correct,
            // so we don't come here either. Hence, the input style is necessarily
            // INPUT_STYLE_TYPING.
            invalidateSuggestionRequests();
            refreshPendingCorrectionBeforeCommit(settingsValues);
        }
        // A worker result for a shorter prefix may still be in flight. A
        // separator must not accept that previous word's correction.
        final SuggestedWordInfo displayedTyped = mSuggestedWords.mTypedWordInfo;
        if (mWordComposer.isComposingWord()
                && (displayedTyped == null
                    || !mWordComposer.getTypedWord().equalsIgnoreCase(displayedTyped.mWord))) {
            invalidateSuggestionRequests();
            publishTypedWordFallback(mWordComposer.getTypedWord());
        }
        final SuggestedWordInfo autoCorrectionOrNull = mWordComposer.getAutoCorrectionOrNull();
        final String typedWord = mWordComposer.getTypedWord();
        final boolean offlinePolicyApplies = autoCorrectionOrNull != null
                && !mWordComposer.isBatchMode()
                && (autoCorrectionOrNull.isKindOf(SuggestedWordInfo.KIND_OFFLINE_ALIAS)
                    || EnglishApostropheLexicon.isAmbiguousOmission(typedWord, autoCorrectionOrNull.mWord)
                    || EnglishApostropheLexicon.altersTypedApostropheSurface(typedWord, autoCorrectionOrNull.mWord)
                    || BrrPersonalDictionary.requiresPrefix(autoCorrectionOrNull.mWord));
        final boolean blockedByOfflinePolicy = offlinePolicyApplies && Suggest.blocksOfflineReplacement(
                typedWord, autoCorrectionOrNull,
                settingsValues.mAutoCorrectEnabled && !mWordComposer.isResumed()
                    && BrSuggestionBrain.isOfflineTextEligible(mLatinIME, settingsValues,
                            mLatinIME.editorGeneration()));
        final String proposedCorrection = autoCorrectionOrNull != null && !blockedByOfflinePolicy
                ? autoCorrectionOrNull.mWord : typedWord;
        boolean rejectRepeatedCorrection = false;
        if (mCorrectionRejection.hasReceipt()) {
            rejectRepeatedCorrection = mCorrectionRejection.consumeIfEligible(
                    mLatinIME.mayUseTransientCorrectionMemory(settingsValues),
                    typedWord, proposedCorrection, mLatinIME.getCurrentInputEditorInfo(),
                    mLatinIME.getCurrentInputConnection(), SystemClock.elapsedRealtime());
        }
        final String stringToCommit = rejectRepeatedCorrection ? typedWord : proposedCorrection;
        if (stringToCommit != null) {
            final boolean isBatchMode = mWordComposer.isBatchMode();
            final boolean canRecall = !isBatchMode && !mWordComposer.isResumed() && separator != null
                    && separator.length()==1 && (Character.isWhitespace(separator.charAt(0)) || ".,!?;:".indexOf(separator.charAt(0))>=0);
            commitChosenWord(settingsValues, stringToCommit, LastComposedWord.COMMIT_TYPE_DECIDED_WORD, separator);
            if (!typedWord.equals(stringToCommit)) {
                if (canRecall) recordCorrectionRecall(settingsValues,typedWord,stringToCommit);
                // This will make the correction flash for a short while as a visual clue
                // to the user that auto-correction happened. It has no other effect; in
                // particular
                // note that this won't affect the text inside the text field AT ALL: it only
                // makes
                // the segment of text starting at the supplied index and running for the length
                // of the auto-correction flash. At this moment, the "typedWord" argument is
                // ignored by TextView.
                mConnection.commitCorrection(new CorrectionInfo(
                        mConnection.getExpectedSelectionEnd() - stringToCommit.length(),
                        typedWord, stringToCommit));
                final String prevWordsContext = (autoCorrectionOrNull != null)
                        ? autoCorrectionOrNull.mPrevWordsContext
                        : "";
                StatsUtils.onAutoCorrection(typedWord, stringToCommit, isBatchMode,
                        mDictionaryFacilitator, prevWordsContext);
                StatsUtils.onWordCommitAutoCorrect(stringToCommit, isBatchMode);
            } else {
                StatsUtils.onWordCommitUserTyped(stringToCommit, isBatchMode);
            }
        }
    }

    /**
     * Commits the chosen word to the text field and saves it for later retrieval.
     *
     * @param settingsValues  the current values of the settings.
     * @param chosenWord      the word we want to commit.
     * @param commitType      the type of the commit, as one of
     *                        LastComposedWord.COMMIT_TYPE_*
     * @param separatorString the separator that's causing the commit, or
     *                        NOT_A_SEPARATOR if none.
     */
    private void commitChosenWord(final SettingsValues settingsValues, final String chosenWord,
            final int commitType, final String separatorString) {
        if (mRejectedSwipeSkeleton != null) {
            // The first *typed* word directly after deleting a bad swipe can
            // confirm the intended target. A later/pasted/swiped word cannot.
            if (!mWordComposer.isBatchMode() && SystemClock.uptimeMillis() - mRejectedSwipeAt <= 20_000L
                    && (commitType == LastComposedWord.COMMIT_TYPE_MANUAL_PICK
                        || chosenWord.equals(mWordComposer.getTypedWord()))) {
                confirmSwipeCorrection(settingsValues, mRejectedSwipeSkeleton, chosenWord);
            }
            mRejectedSwipeSkeleton = null;
        }
        if (mWordComposer.isBatchMode()) mCurrentSwipeSkeleton = null;
        long startTimeMillis = 0;
        if (DebugFlags.DEBUG_ENABLED) {
            startTimeMillis = SystemClock.elapsedRealtime();
            Log.d(TAG, "commitChosenWord() started");
        }
        // essentially reverted
        // https://github.com/lineageos/android_packages_inputmethods_LatinIME/commit/ee6de1466bc98e27bd414c9a7451f2aee3f9e721
        // can't find any drawback (performance, neither when setting nor when reading)
        final CharSequence chosenWordWithSuggestions = getTextWithSuggestionSpan(mLatinIME, chosenWord,
                mSuggestedWords, getDictionaryFacilitatorLocale());
        if (DebugFlags.DEBUG_ENABLED) {
            long runTimeMillis = SystemClock.elapsedRealtime() - startTimeMillis;
            Log.d(TAG, "commitChosenWord() : " + runTimeMillis + " ms to run "
                    + "SuggestionSpanUtils.getTextWithSuggestionSpan()");
            startTimeMillis = SystemClock.elapsedRealtime();
        }
        // When we are composing word, get n-gram context from the 2nd previous word
        // because the
        // 1st previous word is the word to be committed. Otherwise get n-gram context
        // from the 1st
        // previous word.
        final NgramContext ngramContext = mIgnoreOldContextUntilWordCommit
                ? NgramContext.BEGINNING_OF_SENTENCE
                : mConnection.getNgramContextFromNthPreviousWord(
                    settingsValues.mSpacingAndPunctuations, mWordComposer.isComposingWord() ? 2 : 1);
        if (DebugFlags.DEBUG_ENABLED) {
            long runTimeMillis = SystemClock.elapsedRealtime() - startTimeMillis;
            Log.d(TAG, "commitChosenWord() : " + runTimeMillis + " ms to run "
                    + "Connection.getNgramContextFromNthPreviousWord()");
            Log.d(TAG, "commitChosenWord() : previous-word context collected");
            startTimeMillis = SystemClock.elapsedRealtime();
        }
        mConnection.commitText(chosenWordWithSuggestions, 1);
        if (DebugFlags.DEBUG_ENABLED) {
            long runTimeMillis = SystemClock.elapsedRealtime() - startTimeMillis;
            Log.d(TAG, "commitChosenWord() : " + runTimeMillis + " ms to run "
                    + "Connection.commitText");
            startTimeMillis = SystemClock.elapsedRealtime();
        }
        // Keep native history behavior, but a changed automatic correction is not
        // confirmed evidence for switching the active language preference.
        final boolean updateLanguageConfidence = LanguageConfidenceEvidencePolicy.shouldUse(
                commitType, chosenWord, mWordComposer.getTypedWord());
        // Add the word to the user history dictionary
        performAdditionToUserHistoryDictionary(settingsValues, chosenWord, ngramContext,
                updateLanguageConfidence);
        mIgnoreOldContextUntilWordCommit = false;
        if (DebugFlags.DEBUG_ENABLED) {
            long runTimeMillis = SystemClock.elapsedRealtime() - startTimeMillis;
            Log.d(TAG, "commitChosenWord() : " + runTimeMillis + " ms to run "
                    + "performAdditionToUserHistoryDictionary()");
            startTimeMillis = SystemClock.elapsedRealtime();
        }
        // TODO: figure out here if this is an auto-correct or if the best word is
        // actually
        // what user typed. Note: currently this is done much later in
        // LastComposedWord#didCommitTypedWord by string equality of the remembered
        // strings.
        mLastComposedWord = mWordComposer.commitWord(commitType, chosenWord, separatorString, ngramContext);
        if (DebugFlags.DEBUG_ENABLED) {
            long runTimeMillis = SystemClock.elapsedRealtime() - startTimeMillis;
            Log.d(TAG, "commitChosenWord() : " + runTimeMillis + " ms to run "
                    + "WordComposer.commitWord()");
        }
    }

    /**
     * Wraps the selected text into the codepoints. If the same codepoints are
     * already present before and after the selection, they are removed instead.
     * (unfortunately Android long-press selection may select one of those
     * codepoints, so unwrap may not work well)
     */
    private void wrapSelection(final int start, final int end) {
        final CharSequence selected = mConnection.getSelectedText(0);
        if (mConnection.getCodePointBeforeCursor() == start) {
            // maybe we want to revert it
            final CharSequence afterCursor = mConnection.getTextAfterCursor(1, 0);
            if (afterCursor.length() > 0 && afterCursor.charAt(0) == end) {
                mConnection.setSelection(mConnection.getExpectedSelectionStart() - 1,
                        mConnection.getExpectedSelectionEnd() + 1);
                mConnection.commitText(selected, 1);
                return;
            }
        }
        mConnection.commitText(
                StringUtils.newSingleCodePointString(start) + selected + StringUtils.newSingleCodePointString(end), 1);
    }

    /**
     * Retry resetting caches in the rich input connection.
     * <p>
     * When the editor can't be accessed we can't reset the caches, so we schedule a
     * retry.
     * This method handles the retry, and re-schedules a new retry if we still can't
     * access.
     * We only retry up to 5 times before giving up.
     *
     * @param tryResumeSuggestions Whether we should resume suggestions or not.
     * @param remainingTries       How many times we may try again before giving up.
     * @return whether true if the caches were successfully reset, false otherwise.
     */
    public boolean retryResetCachesAndReturnSuccess(final boolean tryResumeSuggestions,
            final int remainingTries, final LatinIME.UIHandler handler) {
        final boolean shouldFinishComposition = mConnection.hasSelection()
                || !mConnection.isCursorPositionKnown();
        if (!mConnection.resetCachesUponCursorMoveAndReturnSuccess(
                mConnection.getExpectedSelectionStart(), mConnection.getExpectedSelectionEnd(),
                shouldFinishComposition)) {
            if (0 < remainingTries) {
                handler.postResetCaches(tryResumeSuggestions, remainingTries - 1);
                return false;
            }
            // If remainingTries is 0, we should stop waiting for new tries, however we'll
            // still
            // return true as we need to perform other tasks (for example, loading the
            // keyboard).
        }
        mConnection.tryFixIncorrectCursorPosition();
        if (tryResumeSuggestions) {
            handler.postResumeSuggestions(true /* shouldDelay */);
        }
        return true;
    }

    // we used to provide keyboard, settingsValues and keyboardShiftMode, but every
    // time read it from current instance anyway
    void getSuggestedWords(final int inputStyle, final int sequenceNumber, final OnGetSuggestedWordsCallback callback) {
        getSuggestedWords(inputStyle, sequenceNumber, mSuggestionRequestSerial, callback);
    }

    void getSuggestedWords(final int inputStyle, final int sequenceNumber,
            final long requestSerial, final OnGetSuggestedWordsCallback callback) {
        getSuggestedWords(inputStyle, sequenceNumber, requestSerial, false, callback);
    }

    private void getSuggestedWords(final int inputStyle, final int sequenceNumber,
            final long requestSerial, final boolean forCommit, final OnGetSuggestedWordsCallback callback) {
        final Keyboard keyboard = KeyboardSwitcher.getInstance().getKeyboard();
        if (keyboard == null) {
            callback.onGetSuggestedWords(SuggestedWords.getEmptyInstance());
            return;
        }
        if (inputStyle != SuggestedWords.INPUT_STYLE_UPDATE_BATCH && inputStyle != SuggestedWords.INPUT_STYLE_TAIL_BATCH
                && isInlineEmojiSearchAction()) {
            searchForEmojiInline(sequenceNumber, callback);
            return;
        }
        final SettingsValues settingsValues = Settings.getValues();
        mWordComposer.adviseCapitalizedModeBeforeFetchingSuggestions(
                getActualCapsMode(settingsValues, KeyboardSwitcher.getInstance().getKeyboardShiftMode()));
        try {
            final SuggestedWords suggestedWords = mSuggest.getSuggestedWords(mWordComposer,
                    getNgramContextFromNthPreviousWordForSuggestion(
                            settingsValues.mSpacingAndPunctuations,
                            // Get the word on which we should search the bigrams. If we are composing
                            // a word, it's whatever is *before* the half-committed word in the buffer,
                            // hence 2; if we aren't, we should just skip whitespace if any, so 1.
                            mWordComposer.isComposingWord() ? 2 : 1),
                    keyboard,
                    settingsValues.mSettingsValuesForSuggestion,
                    settingsValues.mAutoCorrectEnabled,
                    inputStyle, sequenceNumber, requestSerial, mSuggestionRequestSerialSupplier, forCommit);
            callback.onGetSuggestedWords(suggestedWords);
        } catch (Exception e) {
            // better go without suggestions than have the keyboard crash
            Log.e(TAG, "Error fetching suggested words, using empty words instead", e);
            callback.onGetSuggestedWords(SuggestedWords.getEmptyInstance());
            KeyboardSwitcher.getInstance().showToast("Error getting suggestions", true);
        }
    }

    /**
     * Used as an injection point for each call of
     * {@link RichInputConnection#setComposingText(CharSequence, int)}.
     *
     * <p>
     * Currently using this method is optional and you can still directly call
     * {@link RichInputConnection#setComposingText(CharSequence, int)}, but it is
     * recommended to
     * use this method whenever possible.
     * <p>
     * <p>
     * TODO: Should we move this mechanism to {@link RichInputConnection}?
     * </p>
     *
     * @param newComposingText  the composing text to be set
     * @param newCursorPosition the new cursor position
     */
    private void setComposingTextInternal(final CharSequence newComposingText,
            final int newCursorPosition) {
        setComposingTextInternalWithBackgroundColor(newComposingText, newCursorPosition,
                Color.TRANSPARENT, newComposingText.length());
    }

    /**
     * Equivalent to {@link #setComposingTextInternal(CharSequence, int)} except
     * that this method
     * allows to set {@link BackgroundColorSpan} to the composing text with the
     * given color.
     *
     * <p>
     * TODO: Currently the background color is exclusive with the black underline,
     * which is
     * automatically added by the framework. We need to change the framework if we
     * need to have both
     * of them at the same time.
     * </p>
     * <p>
     * TODO: Should we move this method to {@link RichInputConnection}?
     * </p>
     *
     * @param newComposingText  the composing text to be set
     * @param newCursorPosition the new cursor position
     * @param backgroundColor   the background color to be set to the composing
     *                          text. Set
     *                          {@link Color#TRANSPARENT} to disable the background
     *                          color.
     * @param coloredTextLength the length of text, in Java chars, which should be
     *                          rendered with
     *                          the given background color.
     */
    private void setComposingTextInternalWithBackgroundColor(final CharSequence newComposingText,
            final int newCursorPosition, final int backgroundColor, final int coloredTextLength) {
        final CharSequence composingTextToBeSet;
        if (backgroundColor == Color.TRANSPARENT) {
            composingTextToBeSet = newComposingText;
        } else {
            final SpannableString spannable = new SpannableString(newComposingText);
            final BackgroundColorSpan backgroundColorSpan = new BackgroundColorSpan(backgroundColor);
            final int spanLength = Math.min(coloredTextLength, spannable.length());
            spannable.setSpan(backgroundColorSpan, 0, spanLength,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE | Spanned.SPAN_COMPOSING);
            composingTextToBeSet = spannable;
        }
        if (!mConnection.setComposingText(composingTextToBeSet, newCursorPosition))
            // inconsistency in set and found composing text, better cancel composing
            // (should be restarted automatically)
            mWordComposer.reset();
    }

    /**
     * Gets an object allowing private IME commands to be sent to the
     * underlying editor.
     * 
     * @return An object for sending private commands to the underlying editor.
     */
    public PrivateCommandPerformer getPrivateCommandPerformer() {
        return mConnection;
    }

    /**
     * Gets the expected index of the first char of the composing span within the
     * editor's text.
     * Returns a negative value in case there appears to be no valid composing span.
     *
     * @see #getComposingLength()
     * @see RichInputConnection#hasSelection()
     * @see RichInputConnection#isCursorPositionKnown()
     * @see RichInputConnection#getExpectedSelectionStart()
     * @see RichInputConnection#getExpectedSelectionEnd()
     * @return The expected index in Java chars of the first char of the composing
     *         span.
     */
    // TODO: try and see if we can get rid of this method. Ideally the users of this
    // class should
    // never need to know this.
    public int getComposingStart() {
        if (!mConnection.isCursorPositionKnown() || mConnection.hasSelection()) {
            return -1;
        }
        return mConnection.getExpectedSelectionStart() - mWordComposer.size();
    }

    /**
     * Gets the expected length in Java chars of the composing span.
     * May be 0 if there is no valid composing span.
     * 
     * @see #getComposingStart()
     * @return The expected length of the composing span.
     */
    // TODO: try and see if we can get rid of this method. Ideally the users of this
    // class should
    // never need to know this.
    public int getComposingLength() {
        return mWordComposer.size();
    }

    private void enterInlineEmojiSearchIfNeeded(int codePoint, SettingsValues settingsValues) {
        if (mEmojiDictionaryFacilitator == null || isInlineEmojiSearchAction()) {
            return;
        }

        if (isStartOfInlineEmojiSearch(codePoint, mConnection.getCodePointBeforeCursor(),
                mConnection.getCharBeforeBeforeCursor(),
                settingsValues)) {
            setInlineEmojiSearchAction(true);
        }
    }

    private void updateInlineEmojiSearch() {
        setInlineEmojiSearchAction(getInlineEmojiSearchString() != null);
    }

    private void setInlineEmojiSearchAction(boolean on) {
        if (on != isInlineEmojiSearchAction()) {
            KeyboardSwitcher.getInstance().loadKeyboard(mLatinIME.getCurrentInputEditorInfo(), Settings.getValues(),
                    mLatinIME.getCurrentAutoCapsState(), mLatinIME.getCurrentRecapitalizeState(),
                    on ? new KeyboardLayoutSet.InternalAction(KeyCode.INLINE_EMOJI_SEARCH_DONE, "!icon/close_history")
                            : null);
        }
    }

    private static boolean isInlineEmojiSearchAction() {
        var keyboard = KeyboardSwitcher.getInstance().getKeyboard();
        var internalAction = keyboard != null ? keyboard.mId.mInternalAction : null;
        return internalAction != null && internalAction.code() == KeyCode.INLINE_EMOJI_SEARCH_DONE;
    }

    private void searchForEmojiInline(int sequenceNumber, OnGetSuggestedWordsCallback callback) {
        var input = getInlineEmojiSearchString();
        if (StringUtils.isEmpty(input)) {
            callback.onGetSuggestedWords(SuggestedWords.getEmptyInstance());
            return;
        }

        var suggestions = mEmojiDictionaryFacilitator.getSuggestions(StringUtilsKt.splitOnWhitespace(input));
        if (suggestions.isEmpty()) {
            callback.onGetSuggestedWords(SuggestedWords.getEmptyInstance());
            return;
        }

        var typedWordInfo = new SuggestedWordInfo(input, "", SuggestedWordInfo.MAX_SCORE, SuggestedWordInfo.KIND_TYPED,
                Dictionary.DICTIONARY_USER_TYPED, SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE);
        var suggestedWordInfos = new ArrayList<SuggestedWordInfo>(suggestions.size() + 1);
        suggestedWordInfos.add(typedWordInfo);
        for (var suggestion : suggestions) {
            if (suggestion.isEmoji()) {
                Suggest.addDebugInfo(suggestion, input);
                suggestedWordInfos.add(Suggest.useDefaultEmojiSkinTone(suggestion));
            }
        }
        callback.onGetSuggestedWords(new SuggestedWords(suggestedWordInfos, suggestions.mRawSuggestions, typedWordInfo,
                false /* typedWordValid */, false /* autoCorrectEnabled */,
                false /* isObsoleteSuggestions */, SuggestedWords.INPUT_STYLE_TYPING, sequenceNumber));
    }

    private void deleteTextReplacedByEmoji() {
        mConnection.finishComposingText();
        var inlineEmojiSearchString = getInlineEmojiSearchString();
        if (inlineEmojiSearchString != null) {
            mConnection.deleteTextBeforeCursor(inlineEmojiSearchString.length() + 1);
        } else {
            Log.e("inlineEmojiSearch", "Inconsistent state - inlineEmojiSearchString is null");
        }
    }

    private String getInlineEmojiSearchString() {
        if (mEmojiDictionaryFacilitator == null) {
            return null;
        }

        return getInlineEmojiSearchString(mConnection.getTextBeforeCursor(50, 0));
    }

    /**
     * Gets the inline emoji search string. Rules:
     * - string starts with last colon before the cursor
     * - the character before the colon has to be non-word, non-digit
     * - the character after the colon has to be non-space
     * - the string cannot contain newlines
     * <p>
     * Public for testing.
     */
    public static String getInlineEmojiSearchString(CharSequence textBeforeCursor) {
        if (textBeforeCursor == null) {
            return null;
        }

        var text = textBeforeCursor.toString();
        var markerIndex = text.lastIndexOf(INLINE_EMOJI_SEARCH_MARKER);
        if (markerIndex < 0 || text.length() < markerIndex + 2) {
            return null;
        }

        if (markerIndex > 0
                && !isValidInlineEmojiSearchPreviousChar(text.codePointAt(markerIndex - 1), Settings.getValues())) {
            return null;
        }

        if (Character.isWhitespace(text.codePointAt(markerIndex + 1))) {
            return null;
        }

        if (text.indexOf('\n', markerIndex + 2) >= 0) {
            return null;
        }

        return text.substring(markerIndex + 1);
    }

    // public for testing
    public static boolean isStartOfInlineEmojiSearch(int codePoint, int codePointBeforeCursor,
            int charBeforeBeforeCursor,
            SettingsValues settingsValues) {
        return codePointBeforeCursor == INLINE_EMOJI_SEARCH_MARKER && codePoint != INLINE_EMOJI_SEARCH_MARKER
                && !Character.isWhitespace(codePoint)
                && isValidInlineEmojiSearchPreviousChar(charBeforeBeforeCursor, settingsValues);
    }

    private static boolean isValidInlineEmojiSearchPreviousChar(int charBeforeBeforeCursor,
            SettingsValues settingsValues) {
        return !Character.isDigit(charBeforeBeforeCursor) && !settingsValues.isWordCodePoint(charBeforeBeforeCursor);
    }

    public void updateEmojiDictionary(Locale locale) {
        if (Settings.getValues().mInlineEmojiSearch && Settings.getValues().needsToLookupSuggestions()
                && !mLatinIME.isEmojiSearch()) {
            if (mEmojiDictionaryFacilitator == null || !mEmojiDictionaryFacilitator.isForLocale(locale)) {
                closeEmojiDictionary();
                var dictFile = DictionaryInfoUtils.getCachedDictForLocaleAndType(locale, "emoji", mLatinIME);
                var dictionary = dictFile != null ? DictionaryFactory.getDictionary(dictFile, locale) : null;
                mEmojiDictionaryFacilitator = dictionary != null ? new SingleDictionaryFacilitator(dictionary) : null;
            }
        } else {
            closeEmojiDictionary();
        }
    }

    private void closeEmojiDictionary() {
        if (mEmojiDictionaryFacilitator != null) {
            mEmojiDictionaryFacilitator.closeDictionaries();
            mEmojiDictionaryFacilitator = null;
        }
    }

    public void onDestroy() {
        clearVerifiedEdits();
        clearCorrectionRecall();
        finishInput();
        mInputLogicHandler.onDestroy();
        closeEmojiDictionary();
    }
}
