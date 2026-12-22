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
        clearPendingWordChoice();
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
    private static final class TouchChoice {
        final long layout;
        final int[] counts = new int[6];
        final double[] x = new double[6], y = new double[6];
        final helium314.keyboard.latin.brain.AdaptiveTouchEvidence evidence =
                new helium314.keyboard.latin.brain.AdaptiveTouchEvidence();
        TouchChoice(long layout) { this.layout = layout; }
    }

    private TouchChoice takeAdaptiveTouchChoice(SettingsValues sv, String selected) {
        try {
            final long now = SystemClock.elapsedRealtime();
            final String typed = mWordComposer.getTypedWord();
            if (!sv.mAdaptiveTouchEnabled || !sv.mUsePersonalizedDicts || mAdaptiveGeometry == null
                    || mAdaptiveCount != typed.length() || mAdaptiveEpoch != mLatinIME.editorGeneration()
                    || now < mAdaptiveAt || now - mAdaptiveAt >= 30_000
                    || mWordComposer.isResumed() || mWordComposer.isBatchMode()
                    || !BrSuggestionBrain.adaptiveTouchAllowed(mLatinIME, sv)) return null;
            TouchChoice choice = new TouchChoice(mAdaptiveGeometry.signature);
            return mAdaptiveGeometry.aggregate(typed, selected, mAdaptiveX, mAdaptiveY,
                    mAdaptiveLiteral, choice.counts, choice.x, choice.y, choice.evidence)
                    ? choice : null;
        } finally { clearAdaptiveTouchProof(); }
    }

    private TouchChoice mStagedTouchChoice;
    private static final class PendingWordChoice {
        final ContextEditCapture capture;
        final String word, swipeSkeleton;
        final NgramContext context;
        final boolean languageConfidence, autoCapitalized;
        final TouchChoice touch;
        final long at;
        PendingWordChoice(ContextEditCapture capture, String word, String skeleton,
                NgramContext context, boolean confidence, boolean capitalized, TouchChoice touch, long at) {
            this.capture = capture; this.word = word; swipeSkeleton = skeleton;
            this.context = context; languageConfidence = confidence; autoCapitalized = capitalized;
            this.touch = touch; this.at = at;
        }
    }
    private PendingWordChoice mPendingWordChoice;

    private void clearPendingWordChoice() {
        mPendingWordChoice = null;
        mStagedTouchChoice = null;
    }

    private boolean learningAllowed(SettingsValues sv) {
        return sv != null && Settings.getValues() == sv
                && BrSuggestionBrain.rights(mLatinIME, sv).personalize
                && !mConnection.hasSlowInputConnection();
    }

    // Read only on the first forward input after a word choice. Ambiguous hosts receive no credit.
    private String pendingChoiceSeparator(PendingWordChoice p, SettingsValues sv) {
        if (p == null || !learningAllowed(sv)) return null;
        ContextEditCapture c = p.capture;
        long now = SystemClock.elapsedRealtime();
        if (now < p.at || now - p.at >= 30_000 || c.epoch != mLatinIME.editorGeneration()
                || c.connection != mLatinIME.getCurrentInputConnection()) return null;
        int end = c.start + p.word.length();
        int cursor = mConnection.getExpectedSelectionEnd();
        if (cursor != mConnection.getExpectedSelectionStart() || cursor < end || cursor > end + 1) return null;
        try {
            String separator = "";
            if (cursor == end + 1) {
                CharSequence tail = c.connection.getTextBeforeCursor(1, 0);
                if (tail == null || tail.length() != 1 || !Character.isWhitespace(tail.charAt(0))) return null;
                separator = tail.toString();
            }
            return absoluteRangeMatches(c.connection, cursor, cursor)
                    && editContextMatches(c.connection, c.prefix, p.word + separator, c.suffix)
                    ? separator : null;
        } catch (RuntimeException ignored) { return null; }
    }

    private void settleWordChoice(PendingWordChoice p, String separator, int code, SettingsValues sv) {
        if (p == null || separator == null || !learningAllowed(sv)
                || p.capture.epoch != mLatinIME.editorGeneration()
                || p.capture.connection != mLatinIME.getCurrentInputConnection()) return;
        String next = new String(Character.toChars(code));
        int end = p.capture.start + p.word.length() + separator.length() + next.length();
        if (mConnection.getExpectedSelectionStart() != end || mConnection.getExpectedSelectionEnd() != end
                || !absoluteRangeMatches(p.capture.connection, end, end)
                || !editContextMatches(p.capture.connection, p.capture.prefix, p.word + separator + next,
                        p.capture.suffix)) return;
        performAdditionToUserHistoryDictionary(sv, p.word, p.context, p.languageConfidence, p.autoCapitalized);
        if (p.swipeSkeleton != null) confirmSwipeCorrection(sv, p.swipeSkeleton, p.word);
        if (p.touch != null && BrSuggestionBrain.adaptiveTouchAllowed(mLatinIME, sv)) {
            BrSuggestionBrain.learnAdaptiveTouch(mLatinIME, sv, p.touch.layout, p.touch.counts,
                    p.touch.x, p.touch.y, p.touch.evidence);
        }
    }

    // Separate recall receipts from ordinary dictionaries, spans and rejection suppression.
    private final CorrectionSessionMemory mRecallMemory = new CorrectionSessionMemory();
    private CorrectionSessionMemory.Receipt mRecallDisplayed;
    private SuggestedWordInfo mRecallCandidate;
    private final java.util.ArrayList<SuggestedWordInfo> mRecallCandidates = new java.util.ArrayList<>(3);
    private final Runnable mExpireRecall = this::expireCorrectionRecall;
    public void clearCorrectionRecall() {
        mRecallMemory.clear();
        mLatinIME.mHandler.removeCallbacks(mExpireRecall);
        clearRecallDisplay();
    }
    private void clearRecallDisplay() {
        if (mRecallCandidate == null) return;
        mRecallCandidate = null; mRecallDisplayed = null; mRecallCandidates.clear();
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
        return mRecallCandidates.contains(info) && mRecallDisplayed != null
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

    private void releaseAcceptedCorrection(SettingsValues sv, String original, String corrected) {
        if (!mLatinIME.mayUseTransientCorrectionMemory(sv)
                || !CorrectionSessionMemory.isWord(original) || !CorrectionSessionMemory.isWord(corrected)) return;
        mCorrectionRejection.accept(original, corrected, mLatinIME.getCurrentInputEditorInfo(),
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
            if (!mRecallCandidates.contains(info) || r == null || !r.accepts(info.mWord)
                    || (r.isSwipe() && !mDictionaryFacilitator.allowsContextPrediction(info.mWord))
                    || !mRecallMemory.contains(r,SystemClock.elapsedRealtime(),epoch,ic)
                    || !mLatinIME.mayUseTransientCorrectionMemory(sv) || mConnection.hasSelection()) return tx;
            final TextRange range = mConnection.getWordRangeAtCursor(sv.mSpacingAndPunctuations, script);
            if (range == null || range.mHasUrlSpans || !r.correctedEquals(range.mWord)
                    || cursor-range.getNumberOfCharsInWordBeforeCursor()!=r.start
                    || cursor+range.getNumberOfCharsInWordAfterCursor()!=r.end) return tx;
            final ContextEditCapture swipeUndo = r.isSwipe() ? captureWordReplacement(info.mWord, "") : null;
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
                mConnection.commitText(info.mWord,1);
                // Treat recall as explicit rejection only after the host confirms the restored
                // suffix and unchanged editor/connection. This remains transient session memory.
                try {
                    final int restoredEnd = r.start + info.mWord.length();
                    if (ic == mLatinIME.getCurrentInputConnection()
                            && epoch == mLatinIME.editorGeneration()
                            && mLatinIME.mayUseTransientCorrectionMemory(sv)
                            && mConnection.getExpectedSelectionStart() == restoredEnd
                            && mConnection.getExpectedSelectionEnd() == restoredEnd
                            && TextUtils.equals(info.mWord, ic.getTextBeforeCursor(info.mWord.length(), 0))) {
                        if (r.isSwipe()) {
                            if (swipeUndo != null) finishContextEdit(swipeUndo, info.mWord, ContextEditKind.REPLACEMENT);
                        } else rememberRejectedCorrection(sv, info.mWord, r.corrected());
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

    public enum ContextEditKind { OTHER, CUT, DELETION, PASTE, DICTATION, CORRECTION, REPLACEMENT, FIX }

    public boolean canRequestDraftFix() {
        return android.os.Build.VERSION.SDK_INT >= 31
                && !mWordComposer.isComposingWord() && !mConnection.hasSlowInputConnection()
                && mLatinIME.isInputViewShown() && mLatinIME.mayUseContextualEditing()
                && Settings.getValues().mInputAttributes.mBrContext.getField()
                    == helium314.keyboard.latin.brain.BrContextPolicy.Field.GENERAL;
    }

    /** The trailing button needs a plausible change in already cached prose. */
    public boolean canShowDraftFix() {
        if (!canRequestDraftFix() || mConnection.getExpectedSelectionStart() < 0
                || mConnection.getExpectedSelectionStart() != mConnection.getExpectedSelectionEnd()) return false;
        final String suffix = mLatinIME.cachedSmartPasteSuffix();
        return suffix != null && suffix.length() <= DraftFixPolicy.MAX_CHARS
                && DraftFixPolicy.INSTANCE.propose(suffix) != null;
    }
    /** Stack-local snapshot for one explicit mutation; never serialize or log. */
    public static final class ContextEditCapture {
        private final int start, end;
        private final String before, prefix, suffix;
        private final long epoch;
        private final android.view.inputmethod.InputConnection connection;
        private ContextEditCapture(int start,int end,String before,String prefix,String suffix,long epoch,
                                   android.view.inputmethod.InputConnection connection) {
            this.start=start;this.end=end;this.before=before;this.prefix=prefix;this.suffix=suffix;
            this.epoch=epoch;this.connection=connection;
        }
    }
    /** Bounded and conservative: no capture of active composition or protected input. */
    public ContextEditCapture captureContextEdit() {
        if (!mLatinIME.isInputViewShown() || mWordComposer.isComposingWord()
                || !mLatinIME.mayUseContextualEditing()) return null;
        final android.view.inputmethod.InputConnection ic=mLatinIME.getCurrentInputConnection();
        final long epoch=mLatinIME.editorGeneration();
        final int start=mConnection.getExpectedSelectionStart(), end=mConnection.getExpectedSelectionEnd();
        if(ic==null || start<0 || end<start || end-start>EditorEditJournal.MAX_EDIT_CHARS) return null;
        try {
            final CharSequence selected=start==end?"":ic.getSelectedText(android.view.inputmethod.InputConnection.GET_TEXT_WITH_STYLES);
            if(selected instanceof android.text.Spanned styled &&
                    styled.getSpans(0,styled.length(),Object.class).length!=0) return null;
            final CharSequence pre=ic.getTextBeforeCursor(EditorEditJournal.CONTEXT,0);
            final CharSequence post=ic.getTextAfterCursor(EditorEditJournal.CONTEXT,0);
            if(selected==null || selected.length()!=end-start || pre==null || post==null
                    || pre.length()>EditorEditJournal.CONTEXT || post.length()>EditorEditJournal.CONTEXT
                    || epoch!=mLatinIME.editorGeneration() || ic!=mLatinIME.getCurrentInputConnection()
                    || mConnection.getExpectedSelectionStart()!=start || mConnection.getExpectedSelectionEnd()!=end
                    || !mLatinIME.mayUseContextualEditing()) return null;
            if(android.os.Build.VERSION.SDK_INT>=31) {
                final android.view.inputmethod.SurroundingText s=ic.getSurroundingText(0,0,0);
                if(s!=null && s.getOffset()>=0 &&
                        ((long)s.getOffset()+Math.min(s.getSelectionStart(),s.getSelectionEnd())!=start
                        || (long)s.getOffset()+Math.max(s.getSelectionStart(),s.getSelectionEnd())!=end)) return null;
            }
            return new ContextEditCapture(start,end,selected.toString(),pre.toString(),post.toString(),epoch,ic);
        } catch(RuntimeException ignored) { return null; }
    }
    private ContextEditCapture captureWordReplacement(String replacement, String separator) {
        return captureWordReplacement(replacement, separator, false);
    }

    private ContextEditCapture captureWordReplacement(String replacement, String separator, boolean learning) {
        if (!mWordComposer.isComposingWord() || mWordComposer.isResumed()
                || mWordComposer.isCursorFrontOrMiddleOfComposingWord()
                || (!learning && !mLatinIME.mayUseContextualEditing())) return null;
        final String typed=mWordComposer.getTypedWord();
        final int caret=mConnection.getExpectedSelectionEnd();
        final android.view.inputmethod.InputConnection ic=mLatinIME.getCurrentInputConnection();
        final long epoch=mLatinIME.editorGeneration();
        if(typed==null || typed.isEmpty() || (!learning && typed.equals(replacement)) || typed.length()>512 ||
                caret<typed.length() || caret!=mConnection.getExpectedSelectionStart() || ic==null) return null;
        try {
            final CharSequence left=ic.getTextBeforeCursor(typed.length()+EditorEditJournal.CONTEXT,0);
            final CharSequence right=ic.getTextAfterCursor(EditorEditJournal.CONTEXT,0);
            if(left==null || right==null || left.length()<typed.length() ||
                    left.length()>typed.length()+EditorEditJournal.CONTEXT || right.length()>EditorEditJournal.CONTEXT
                    || !left.toString().endsWith(typed) || ic!=mLatinIME.getCurrentInputConnection()
                    || epoch!=mLatinIME.editorGeneration() || caret!=mConnection.getExpectedSelectionEnd()
                    || caret!=mConnection.getExpectedSelectionStart()) return null;
            final int start=caret-typed.length();
            // The separator is a user-entered character; Undo correction restores it, not the
            // pre-keypress composition state. Only publish after exact final readback.
            return new ContextEditCapture(start,caret,typed+separator,
                    left.subSequence(0,left.length()-typed.length()).toString(),right.toString(),epoch,ic);
        } catch(RuntimeException ignored) { return null; }
    }
    /** Only accept exact post-mutation readback, never replay an uncertain host commit. */
    public boolean finishContextEdit(ContextEditCapture c,String after,ContextEditKind kind) {
        if(c==null || after==null || after.length()>EditorEditJournal.MAX_EDIT_CHARS || c.before.equals(after)
                || c.start>Integer.MAX_VALUE-after.length() || c.epoch!=mLatinIME.editorGeneration()
                || c.connection!=mLatinIME.getCurrentInputConnection()
                || !mLatinIME.mayUseContextualEditing()
                || mWordComposer.isComposingWord()) return false;
        final int expected=c.start+after.length();
        if(mConnection.getExpectedSelectionStart()!=expected || mConnection.getExpectedSelectionEnd()!=expected
                || !absoluteRangeMatches(c.connection,expected,expected)
                || !editContextMatches(c.connection,c.prefix,after,c.suffix)) return false;
        final long now=SystemClock.elapsedRealtime();
        final boolean restoreSelection=c.end>c.start && (kind==ContextEditKind.CUT
                || kind==ContextEditKind.DELETION || kind==ContextEditKind.PASTE);
        if(!mEditJournal.remember(c.start,c.before,after,c.prefix,c.suffix,now,c.epoch,c.connection,kind,restoreSelection)) return false;
        scheduleVerifiedEditExpiry(now);
        publishVerifiedEditAccessory(false);
        return true;
    }

    private ContextEditCapture mNativeSelection;
    private String mNativeSelectionRight;
    private long mNativeSelectionAt, mNativeSelectionWall;
    private final Runnable mExpireNativeSelection=this::clearNativeSelectionReceipt;
    public void clearNativeSelectionReceipt() {
        mNativeSelection=null;mNativeSelectionRight=null;mNativeSelectionAt=0;mNativeSelectionWall=0;
        mLatinIME.mHandler.removeCallbacks(mExpireNativeSelection);
    }
    /** Capture only an explicit non-empty selection, never periodically read the editor. */
    public void observeContextSelection(int start,int end) {
        clearNativeSelectionReceipt();
        if(start<0 || end<=start || end-start>2048) return;
        final ContextEditCapture c=captureContextEdit();
        if(c==null || c.start!=start || c.end!=end) return;
        try {
            final CharSequence right=c.connection.getTextAfterCursor(64,0);
            if(right==null || right.length()>64 || !right.toString().startsWith(c.suffix)) return;
            mNativeSelection=c;mNativeSelectionRight=right.toString();mNativeSelectionAt=SystemClock.elapsedRealtime();
            mNativeSelectionWall=System.currentTimeMillis();
            mLatinIME.mHandler.postDelayed(mExpireNativeSelection,30_000L);
        } catch(RuntimeException ignored) { clearNativeSelectionReceipt(); }
    }
    public void observeNativeSelectionDeletion(int oldStart,int oldEnd,int start,int end) {
        final ContextEditCapture c=mNativeSelection;
        final String right=mNativeSelectionRight;
        final long age=SystemClock.elapsedRealtime()-mNativeSelectionAt;
        final long selectedWall=mNativeSelectionWall;
        clearNativeSelectionReceipt();
        if(c==null || right==null || age<0 || age>=30_000L || oldStart!=c.start || oldEnd!=c.end
                || start!=end || start<c.start || c.connection!=mLatinIME.getCurrentInputConnection()
                || c.epoch!=mLatinIME.editorGeneration() || !mLatinIME.mayUseContextualEditing()) return;
        try {
            if(start>c.start) {
                final String inserted=mLatinIME.getClipboardHistoryManager().nativePasteProof(start-c.start);
                if(inserted!=null) finishContextEdit(c,inserted,ContextEditKind.PASTE);
                return;
            }
            final CharSequence live=c.connection.getTextAfterCursor(c.before.length()+64,0);
            // A mere selection collapse still has the selected text in front of the caret.
            // Equal/repeated boundary contents are ambiguous; do not offer an undo then.
            if(live==null || live.toString().startsWith(c.before+right) ||
                    !live.toString().startsWith(right) ||
                    (right.length()<64 && !live.toString().equals(right))) return;
            final ContextEditKind kind=mLatinIME.getClipboardHistoryManager().matchesRecentNativeCut(c.before,selectedWall)
                ? ContextEditKind.CUT : ContextEditKind.DELETION;
            finishContextEdit(c,"",kind);
        } catch(RuntimeException ignored) { /* unsupported host: no offer */ }
    }
    private ContextEditCapture mDeleteBurst;
    private String mDeleteBurstPrefix;
    private final Runnable mExpireDeleteBurst=this::cancelContextDeleteBurst;
    public void beginContextDeleteBurst() {
        if (mDeleteBurst!=null || mConnection.hasSelection()) return;
        final ContextEditCapture capture=captureContextEdit();
        if(capture==null || capture.start==0) return;
        try {
            final CharSequence before=capture.connection.getTextBeforeCursor(2048+EditorEditJournal.CONTEXT,0);
            if(before==null || before.length()>capture.start || before.length()>2048+EditorEditJournal.CONTEXT
                    || !before.toString().endsWith(capture.prefix)) return;
            mDeleteBurst=capture;mDeleteBurstPrefix=before.toString();
            mLatinIME.mHandler.postDelayed(mExpireDeleteBurst,30_000L);
        } catch(RuntimeException ignored) { cancelContextDeleteBurst(); }
    }
    public void cancelContextDeleteBurst() {
        mDeleteBurst=null;mDeleteBurstPrefix=null;
        mLatinIME.mHandler.removeCallbacks(mExpireDeleteBurst);
    }
    public void finishContextDeleteBurst() {
        final ContextEditCapture c=mDeleteBurst;
        final String before=mDeleteBurstPrefix;
        cancelContextDeleteBurst();
        if(c==null || before==null || c.epoch!=mLatinIME.editorGeneration()
                || c.connection!=mLatinIME.getCurrentInputConnection() || !mLatinIME.mayUseContextualEditing()) return;
        final int end=mConnection.getExpectedSelectionStart(), deleted=c.start-end;
        if(end<0 || end!=mConnection.getExpectedSelectionEnd() || deleted<=0 || deleted>2048
                || deleted>before.length() || mWordComposer.isComposingWord()) return;
        final int offset=before.length()-deleted;
        if(offset==0 && end!=0) return; // Cannot verify a bounded prefix for the whole deletion.
        final String removed=before.substring(offset);
        final String prefix=before.substring(Math.max(0,offset-EditorEditJournal.CONTEXT),offset);
        if(removed.codePointCount(0,removed.length())<12 && removed.trim().split("\\s+").length<2) return;
        if(!editContextMatches(c.connection,prefix,"",c.suffix)) return;
        final long now=SystemClock.elapsedRealtime();
        if(mEditJournal.remember(end,removed,"",prefix,c.suffix,now,c.epoch,c.connection,ContextEditKind.DELETION)) {
            scheduleVerifiedEditExpiry(now);
            publishVerifiedEditAccessory(false);
        }
    }

    private final EditorEditJournal mEditJournal = new EditorEditJournal();
    private boolean mOfferRedo;
    private final Runnable mExpireEditJournal = this::clearVerifiedEdits;
    public void clearVerifiedEdits() {
        clearEmojiContinuation();
        if (mEditJournal.isEmpty()) return;
        mEditJournal.clear();
        mOfferRedo=false;
        mLatinIME.mHandler.removeCallbacks(mExpireEditJournal);
        mLatinIME.clearVerifiedEditAccessory();
    }
    private void scheduleVerifiedEditExpiry(long now) {
        mLatinIME.mHandler.removeCallbacks(mExpireEditJournal);
        long delay = mEditJournal.nextExpiry(now);
        if (delay != Long.MAX_VALUE) mLatinIME.mHandler.postDelayed(mExpireEditJournal, delay);
    }
    private void publishVerifiedEditAccessory(boolean redo) {
        mOfferRedo=redo;
        refreshVerifiedEditAccessory();
    }
    public boolean refreshVerifiedEditAccessory() {
        if(mEditJournal.isEmpty() || !mLatinIME.isInputViewShown() || !mLatinIME.mayUseContextualEditing()) return false;
        final EditorEditJournal.Entry e=mEditJournal.next(mOfferRedo,SystemClock.elapsedRealtime(),
                mLatinIME.editorGeneration(),mLatinIME.getCurrentInputConnection());
        if(e==null) { mOfferRedo=false;mLatinIME.clearVerifiedEditAccessory();return false; }
        final int end=e.start+(mOfferRedo?e.beforeLength():e.afterLength());
        final boolean restored=mOfferRedo && e.restoreSelection && mConnection.getExpectedSelectionStart()==e.start
                && mConnection.getExpectedSelectionEnd()==end;
        if(!restored && (mConnection.getExpectedSelectionStart()!=end || mConnection.getExpectedSelectionEnd()!=end)) return false;
        return mLatinIME.showVerifiedEditAccessory(mOfferRedo,e.kind,e.created+EditorEditJournal.TTL,e.id);
    }

    private EditorEditJournal.Entry recentPasteCleanupEntry() {
        if(mOfferRedo || mEditJournal.isEmpty() || !mLatinIME.mayUseContextualEditing()) return null;
        final EditorEditJournal.Entry e=mEditJournal.next(false,SystemClock.elapsedRealtime(),
                mLatinIME.editorGeneration(),mLatinIME.getCurrentInputConnection());
        if(e==null || e.kind!=ContextEditKind.PASTE ||
                ContextualTextActions.recommendedWhitespaceAction(e.after())==null) return null;
        return e;
    }
    public boolean hasRecentPasteCleanup() { return recentPasteCleanupEntry()!=null; }
    public void openRecentPasteCleanup() {
        final EditorEditJournal.Entry e=recentPasteCleanupEntry();
        final android.view.inputmethod.InputConnection ic=mLatinIME.getCurrentInputConnection();
        if(e==null || ic==null || !mLatinIME.isInputViewShown()) return;
        final String pasted=e.after();
        final int end=e.start+pasted.length();
        if(mWordComposer.isComposingWord() || mConnection.getExpectedSelectionStart()!=end
                || mConnection.getExpectedSelectionEnd()!=end || !absoluteRangeMatches(ic,end,end)
                || !editContextMatches(ic,e.prefix(),pasted,e.suffix())) return;
        try {
            if(mConnection.setSelection(e.start,end) &&
                selectedContextMatches(ic,e.prefix(),pasted,e.suffix()) &&
                e.valid(SystemClock.elapsedRealtime(),mLatinIME.editorGeneration(),mLatinIME.getCurrentInputConnection())
                && mLatinIME.mayUseContextualEditing()) mLatinIME.requestContextualTextActions();
        } catch(RuntimeException ignored) { /* no mutation retry */ }
    }
    /** Contextual action never falls through to generic host undo/redo. */
    public InputTransaction contextualVerifiedEdit(boolean redo, int shiftState, long receiptId) {
        if(redo!=mOfferRedo || mEditJournal.isEmpty()) return null;
        final EditorEditJournal.Entry current=mEditJournal.next(redo,SystemClock.elapsedRealtime(),
                mLatinIME.editorGeneration(),mLatinIME.getCurrentInputConnection());
        if(current==null || current.id!=receiptId) return null;
        final SettingsValues values = Settings.getValues();
        final InputTransaction tx = new InputTransaction(values,
                Event.createSoftwareTextEvent("", redo ? KeyCode.REDO : KeyCode.UNDO, null),
                SystemClock.uptimeMillis(), mSpaceState, shiftState);
        mConnection.beginBatchEdit();
        try { return applyVerifiedEdit(redo, tx) ? tx : null; }
        finally { mConnection.endBatchEdit(); }
    }

    private boolean editContextMatches(android.view.inputmethod.InputConnection ic, String prefix, String value, String suffix) {
        try {
            return TextUtils.equals(prefix + value, ic.getTextBeforeCursor(EditorEditJournal.CONTEXT + value.length(),0))
                    && TextUtils.equals(suffix,ic.getTextAfterCursor(EditorEditJournal.CONTEXT,0));
        } catch (RuntimeException ignored) { return false; }
    }
    private boolean absoluteRangeMatches(android.view.inputmethod.InputConnection ic,int start,int end) {
        if(ic==null || start<0 || end<start) return false;
        if(android.os.Build.VERSION.SDK_INT<31) return true;
        try {
            final android.view.inputmethod.SurroundingText s=ic.getSurroundingText(EditorEditJournal.CONTEXT,EditorEditJournal.CONTEXT,0);
            return s!=null && s.getOffset()>=0
                && (long)s.getOffset()+Math.min(s.getSelectionStart(),s.getSelectionEnd())==start
                && (long)s.getOffset()+Math.max(s.getSelectionStart(),s.getSelectionEnd())==end;
        } catch(RuntimeException ignored) { return false; }
    }
    private boolean selectedContextMatches(android.view.inputmethod.InputConnection ic,String prefix,String value,String suffix) {
        try {
            return TextUtils.equals(value,ic.getSelectedText(0))
                    && TextUtils.equals(prefix,ic.getTextBeforeCursor(EditorEditJournal.CONTEXT,0))
                    && TextUtils.equals(suffix,ic.getTextAfterCursor(EditorEditJournal.CONTEXT,0));
        } catch(RuntimeException ignored) { return false; }
    }
    /** Explicit selected-text edits only; preserve existing transformation path. */
    public boolean commitVerifiedSelectionEdit(String before, String after, int start, int end, long epoch,
            android.view.inputmethod.InputConnection ic) {
        return commitVerifiedSelectionEdit(before,after,start,end,epoch,ic,ContextEditKind.OTHER);
    }
    public boolean commitVerifiedSelectionEdit(String before, String after, int start, int end, long epoch,
            android.view.inputmethod.InputConnection ic, ContextEditKind kind) {
        final SettingsValues sv=Settings.getValues();
        if (before==null || after==null || before.isEmpty() || before.equals(after)
                || before.length()>2048 || after.length()>2048 || start<0 || end-start!=before.length()
                || ic==null || ic!=mLatinIME.getCurrentInputConnection() || epoch!=mLatinIME.editorGeneration()
                || !mLatinIME.mayUseTransientCorrectionMemory(sv) || mWordComposer.isComposingWord()
                || mConnection.getExpectedSelectionStart()!=start || mConnection.getExpectedSelectionEnd()!=end) return false;
        boolean verified=false;
        try {
            if (!TextUtils.equals(before,ic.getSelectedText(0))
                    || (kind == ContextEditKind.FIX && !absoluteRangeMatches(ic,start,end))) return false;
            CharSequence pre=ic.getTextBeforeCursor(EditorEditJournal.CONTEXT,0), post=ic.getTextAfterCursor(EditorEditJournal.CONTEXT,0);
            if (pre==null || post==null || pre.length()>EditorEditJournal.CONTEXT || post.length()>EditorEditJournal.CONTEXT) return false;
            final String prefix=pre.toString(), suffix=post.toString();
            if (epoch!=mLatinIME.editorGeneration() || ic!=mLatinIME.getCurrentInputConnection()
                    || !mLatinIME.mayUseTransientCorrectionMemory(sv) || !TextUtils.equals(before,ic.getSelectedText(0))) return false;
            clearCorrectionRecall();
            invalidateSuggestionRequests();
            mConnection.beginBatchEdit();
            try {
                mConnection.commitText(after,1);
                mSpaceState=SpaceState.NONE;
                verified = epoch==mLatinIME.editorGeneration() && ic==mLatinIME.getCurrentInputConnection()
                        && mLatinIME.mayUseTransientCorrectionMemory(sv) && editContextMatches(ic,prefix,after,suffix)
                        && (kind != ContextEditKind.FIX ||
                            (mConnection.getExpectedSelectionStart() == start + after.length()
                            && mConnection.getExpectedSelectionEnd() == start + after.length()
                            && absoluteRangeMatches(ic,start + after.length(),start + after.length())));
                if (verified) {
                    long now=SystemClock.elapsedRealtime();
                    final boolean journaled = mEditJournal.remember(start,before,after,prefix,suffix,now,epoch,ic,kind);
                    if (journaled) scheduleVerifiedEditExpiry(now);
                    else if (kind == ContextEditKind.FIX) { verified = false; clearVerifiedEdits(); }
                } else clearVerifiedEdits();
            } finally { mConnection.endBatchEdit(); }
            mSuggestionStripViewAccessor.setNeutralSuggestionStrip();
            publishVerifiedEditAccessory(false);
            return verified;
        } catch (RuntimeException ignored) { clearVerifiedEdits(); return false; }
    }
    /** A short-lived, editor-local receipt for progressive deletion. Never persisted. */
    public final class ProgressiveDelete {
        private final android.view.inputmethod.InputConnection connection;
        private final long epoch, deadline;
        private final java.util.ArrayDeque<String> removed = new java.util.ArrayDeque<>();
        private int caret, units;
        private String leftProof, rightProof;
        private boolean revoked;
        private ProgressiveDelete(android.view.inputmethod.InputConnection connection, long epoch,
                int caret, String left, String right) {
            this.connection=connection; this.epoch=epoch; this.caret=caret;
            deadline=SystemClock.elapsedRealtime()+30_000L;
            leftProof=left; rightProof=right;
        }
        private String tail(String text,int limit) {
            return text.substring(Math.max(0,text.length()-limit));
        }
        private boolean current() {
            return !revoked && SystemClock.elapsedRealtime()<deadline && mLatinIME.isInputViewShown()
                    && epoch==mLatinIME.editorGeneration() && connection==mLatinIME.getCurrentInputConnection()
                    && mLatinIME.mayUseProgressiveDelete()
                    && !mWordComposer.isComposingWord()
                    && mConnection.getExpectedSelectionStart()==caret && mConnection.getExpectedSelectionEnd()==caret;
        }
        private String[] readWindow() {
            if (!current() || android.os.Build.VERSION.SDK_INT<31) return null;
            try {
                final var surrounding=connection.getSurroundingText(2304,64,
                        android.view.inputmethod.InputConnection.GET_TEXT_WITH_STYLES);
                if (surrounding==null || surrounding.getOffset()<0) return null;
                final CharSequence text=surrounding.getText();
                final int a=surrounding.getSelectionStart(), b=surrounding.getSelectionEnd();
                if (text==null || a!=b || a<0 || a>text.length() || a>2304 || text.length()-a>64
                        || (long)surrounding.getOffset()+a!=caret || a!=Math.min(caret,2304)) return null;
                if (DeleteWordBoundary.hasUnverifiableStyle(text)) return null;
                String left=text.subSequence(0,a).toString(), right=text.subSequence(a,text.length()).toString();
                if (!current()) return null;
                return new String[]{left,right};
            } catch (RuntimeException ignored) { return null; }
        }
        private String[] read() {
            final String[] live=readWindow();
            return live!=null && live[0].equals(leftProof) && live[1].equals(rightProof) ? live : null;
        }
        private boolean refreshAfterMutation(String expectedOverlap) {
            final String[] live=readWindow();
            if (live==null || !live[0].endsWith(expectedOverlap) || !live[1].equals(rightProof)) return false;
            leftProof=live[0];
            return true;
        }
        /** -1 revokes the session, 0 is a no-op, 1 is a verified mutation. */
        public int step(boolean restore, java.util.Locale locale) {
            if (!current()) { revoke(); return -1; }
            if (restore && removed.isEmpty()) return 0;
            final String[] before=read();
            if (before==null) { revoke(); return -1; }
            final String left=before[0];
            if (!restore && caret == 0) return 0;
            if (!DeleteWordBoundary.isCaretBoundary(left, before[1], locale)) { revoke(); return -1; }
            final String piece;
            if (restore) piece=removed.peekLast();
            else {
                if (removed.size()>=64 || units>=2048) { revoke(); return -1; }
                final int start=DeleteWordBoundary.precedingStart(left,caret==left.length(),locale);
                if (start<0 || start>=left.length() || left.length()-start>2048-units) {
                    revoke(); return -1;
                }
                piece=left.substring(start);
            }
            final String expected=restore ? left+piece : left.substring(0,left.length()-piece.length());
            final int next=caret+(restore?piece.length():-piece.length());
            if (!current() || next<0 || next<caret && restore) { revoke(); return -1; }
            try {
                clearCorrectionRecall();
                clearVerifiedEdits();
                invalidateSuggestionRequests();
                mLatinIME.mHandler.cancelResumeSuggestions();
                mLatinIME.mHandler.cancelUpdateSuggestionStrip();
                mConnection.beginBatchEdit();
                try {
                    if (restore) mConnection.commitText(piece,1);
                    else mConnection.deleteTextBeforeCursor(piece.length());
                    mSpaceState=SpaceState.NONE;
                } finally { mConnection.endBatchEdit(); }
                caret=next;
                // A deletion exposes additional left context, which was outside the prior window.
                // Read the next absolute window once and verify the complete overlapping proof.
                leftProof=tail(expected,2304);
                if (!refreshAfterMutation(leftProof)) { revoke(); clearVerifiedEdits(); return -1; }
                if (restore) { removed.removeLast(); units-=piece.length(); }
                else { removed.addLast(piece); units+=piece.length(); }
                return 1;
            } catch (RuntimeException ignored) { revoke(); clearVerifiedEdits(); return -1; }
        }
        public void finish() {
            if (read()!=null) finishContextDeleteBurst();
            else cancelContextDeleteBurst();
            revoke();
            mLatinIME.requestVisiblePredictionRefresh();
        }
        public void revoke() {
            revoked=true; removed.clear(); leftProof=null; rightProof=null; units=0;
        }
    }
    public ProgressiveDelete beginProgressiveDelete() {
        if (android.os.Build.VERSION.SDK_INT<31 || !mLatinIME.mayUseProgressiveDelete()) return null;
        final var ic=mLatinIME.getCurrentInputConnection();
        final long epoch=mLatinIME.editorGeneration();
        if (ic==null || mConnection.hasSelection()) return null;
        cancelContextDeleteBurst();
        finishInput();
        if (ic!=mLatinIME.getCurrentInputConnection() || epoch!=mLatinIME.editorGeneration()
                || !mLatinIME.mayUseProgressiveDelete()) return null;
        final int caret=mConnection.getExpectedSelectionStart();
        if (caret<0 || caret!=mConnection.getExpectedSelectionEnd()) return null;
        try {
            final var s=ic.getSurroundingText(2304,64,android.view.inputmethod.InputConnection.GET_TEXT_WITH_STYLES);
            if (s==null || s.getOffset()<0 || s.getSelectionStart()!=s.getSelectionEnd()
                    || (long)s.getOffset()+s.getSelectionStart()!=caret || s.getText()==null
                    || s.getSelectionStart()<0 || s.getSelectionStart()>s.getText().length()
                    || s.getSelectionStart()!=Math.min(2304,caret) || s.getText().length()-s.getSelectionEnd()>64)
                return null;
            final CharSequence text=s.getText();
            if (DeleteWordBoundary.hasUnverifiableStyle(text)) return null;
            final ProgressiveDelete session=new ProgressiveDelete(ic,epoch,caret,
                    text.subSequence(0,s.getSelectionStart()).toString(),
                    text.subSequence(s.getSelectionEnd(),text.length()).toString());
            if (!session.current()) { session.revoke(); return null; }
            beginContextDeleteBurst();
            return session;
        } catch (RuntimeException ignored) { return null; }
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
        boolean verified=false;
        try {
            if (!editContextMatches(ic,prefix,"",suffix) || epoch!=mLatinIME.editorGeneration()
                    || ic!=mLatinIME.getCurrentInputConnection()
                    || !mLatinIME.mayUseTransientCorrectionMemory(sv)) return false;
            clearCorrectionRecall();
            clearTransientCorrectionMemory();
            invalidateSuggestionRequests();
            mConnection.beginBatchEdit();
            try {
                mConnection.commitText(text,1);
                mSpaceState=SpaceState.NONE;
                verified = epoch==mLatinIME.editorGeneration() && ic==mLatinIME.getCurrentInputConnection()
                        && mLatinIME.mayUseTransientCorrectionMemory(sv) && editContextMatches(ic,prefix,text,suffix);
                if (verified) {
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
            return verified;
        } catch (RuntimeException ignored) { clearVerifiedEdits(); return false; }
    }
    private boolean applyVerifiedEdit(boolean redo, InputTransaction tx) {
        if (mEditJournal.isEmpty()) return false;
        final long epoch=mLatinIME.editorGeneration();
        final android.view.inputmethod.InputConnection ic=mLatinIME.getCurrentInputConnection();
        final EditorEditJournal.Entry e=mEditJournal.next(redo,SystemClock.elapsedRealtime(),epoch,ic);
        if(e==null) return false;
        final String from=redo?e.before():e.after(), to=redo?e.after():e.before();
        final int end=e.start+from.length();
        final boolean restoredSelection=redo && e.restoreSelection && !from.isEmpty()
                && mConnection.getExpectedSelectionStart()==e.start && mConnection.getExpectedSelectionEnd()==end;
        if (!mLatinIME.mayUseContextualEditing() || mWordComposer.isComposingWord()
                || !absoluteRangeMatches(ic,restoredSelection?e.start:end,end)
                || (restoredSelection ? !selectedContextMatches(ic,e.prefix(),from,e.suffix())
                    : mConnection.hasSelection() || mConnection.getExpectedSelectionStart()!=end
                      || mConnection.getExpectedSelectionEnd()!=end || !editContextMatches(ic,e.prefix(),from,e.suffix()))) {
            clearVerifiedEdits();return false;
        }
        // Once we attempt a selection or commit, consume the action. Never additionally invoke host undo.
        try {
            if(!from.isEmpty() && !restoredSelection &&
                    (!mConnection.setSelection(e.start,end) || !selectedContextMatches(ic,e.prefix(),from,e.suffix()))) {
                if(epoch==mLatinIME.editorGeneration() && ic==mLatinIME.getCurrentInputConnection()) mConnection.setSelection(end,end);
                clearVerifiedEdits();return true;
            }
            if(epoch!=mLatinIME.editorGeneration() || ic!=mLatinIME.getCurrentInputConnection()
                    || !e.valid(SystemClock.elapsedRealtime(),epoch,ic)
                    || !mLatinIME.mayUseContextualEditing()) {
                if(epoch==mLatinIME.editorGeneration() && ic==mLatinIME.getCurrentInputConnection()) mConnection.setSelection(end,end);
                clearVerifiedEdits();return true;
            }
            mConnection.commitText(to,1);
            if(epoch==mLatinIME.editorGeneration() && ic==mLatinIME.getCurrentInputConnection()
                    && mLatinIME.mayUseContextualEditing()
                    && absoluteRangeMatches(ic,e.start+to.length(),e.start+to.length())
                    && editContextMatches(ic,e.prefix(),to,e.suffix())) {
                if(e.kind==ContextEditKind.CORRECTION) {
                    if (redo && from.length() > 1 && to.length() > 1
                            && from.charAt(from.length() - 1) == to.charAt(to.length() - 1)
                            && !Character.isLetterOrDigit(to.charAt(to.length() - 1))) {
                        releaseAcceptedCorrection(tx.getSettingsValues(),
                                from.substring(0, from.length() - 1), to.substring(0, to.length() - 1));
                    }
                    clearCorrectionRecall();
                    mLastComposedWord=LastComposedWord.NOT_A_COMPOSED_WORD;
                    if(!redo && to.length()>1 && from.length()>1) {
                        final String original=to.substring(0,to.length()-1);
                        final String corrected=from.substring(0,from.length()-1);
                        if(CorrectionSessionMemory.isWord(original) && CorrectionSessionMemory.isWord(corrected))
                            rememberRejectedCorrection(tx.getSettingsValues(),original,corrected);
                    }
                }
                mEditJournal.applied(redo);
                if(!redo && e.restoreSelection && !to.isEmpty() && epoch==mLatinIME.editorGeneration()
                        && ic==mLatinIME.getCurrentInputConnection()) {
                    // Text restoration was verified already. Never repeat it if a host
                    // cannot restore the original selection; keep redo only on a safe state.
                    final int restoredEnd=e.start+to.length();
                    final boolean selected=mConnection.setSelection(e.start,restoredEnd)
                            && selectedContextMatches(ic,e.prefix(),to,e.suffix());
                    if(!selected) {
                        if(epoch!=mLatinIME.editorGeneration() || ic!=mLatinIME.getCurrentInputConnection()
                                || !mConnection.setSelection(restoredEnd,restoredEnd)
                                || !editContextMatches(ic,e.prefix(),to,e.suffix())) clearVerifiedEdits();
                    }
                }
                if(!mEditJournal.isEmpty()) publishVerifiedEditAccessory(!redo);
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
    private final PredictionRequestRecovery mPredictionRecovery = new PredictionRequestRecovery();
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
        clearPendingWordChoice();
        clearVerifiedEdits();
        clearPendingWordChoice();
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
        clearPendingWordChoice();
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
        clearNativeSelectionReceipt();
        cancelContextDeleteBurst();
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
        if (replaceVoiceDraft) throw new IllegalArgumentException("Live voice draft requires owned-range finalization");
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
        if (suggestionInfo.isKindOf(SuggestedWordInfo.KIND_RECOVERED_PREFIX))
            return pickRecoveredPrefix(settingsValues, suggestionInfo, keyboardShiftState, currentKeyboardScript);
        if (suggestionInfo.isKindOf(SuggestedWordInfo.KIND_SESSION_RECALL))
            return pickCorrectionRecall(settingsValues,suggestionInfo,keyboardShiftState,currentKeyboardScript,handler);
        invalidateRecallForEdit();
        if (isInlineEmojiSearchAction()) {
            deleteTextReplacedByEmoji();
        }

        final SuggestedWords suggestedWords = mSuggestedWords;
        final String suggestion = suggestionInfo.mWord;
        mStagedTouchChoice = null;
        if (!isInlineEmojiSearchAction() && !suggestionInfo.isKindOf(SuggestedWordInfo.KIND_APP_DEFINED))
            mStagedTouchChoice = takeAdaptiveTouchChoice(settingsValues, suggestion);
        else clearAdaptiveTouchProof();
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

        final ContextEditCapture replacement = !isInlineEmojiSearchAction() ?
                captureWordReplacement(suggestion,"") : null;
        commitChosenWord(settingsValues, suggestion, LastComposedWord.COMMIT_TYPE_MANUAL_PICK,
                LastComposedWord.NOT_A_SEPARATOR);
        mConnection.endBatchEdit();
        if (replacement != null && finishContextEdit(replacement, suggestion, ContextEditKind.REPLACEMENT)) {
            releaseAcceptedCorrection(settingsValues, replacement.before, suggestion);
        }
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

    // A short-lived receipt for a deliberate strip insertion. No text is persisted.
    private android.view.inputmethod.InputConnection mEmojiContinuationConnection;
    private String mEmojiContinuationText;
    private int mEmojiContinuationCursor = -1;
    private long mEmojiContinuationEpoch, mEmojiContinuationAt;

    private void clearEmojiContinuation() {
        mEmojiContinuationConnection = null;
        mEmojiContinuationText = null;
        mEmojiContinuationCursor = -1;
    }

    /** Cheap owner-thread check for presentation. Activation also requires host readback. */
    public boolean hasEmojiContinuation(final boolean verifyHost) {
        final android.view.inputmethod.InputConnection ic = mLatinIME.getCurrentInputConnection();
        final long age = SystemClock.elapsedRealtime() - mEmojiContinuationAt;
        if (ic == null || ic != mEmojiContinuationConnection || mEmojiContinuationText == null
                || mEmojiContinuationEpoch != mLatinIME.editorGeneration()
                || age < 0 || age > 5000 || !mLatinIME.isInputViewShown()
                || mConnection.getExpectedSelectionStart() != mEmojiContinuationCursor
                || mConnection.getExpectedSelectionEnd() != mEmojiContinuationCursor) return false;
        if (!verifyHost) return true;
        try {
            return android.os.Build.VERSION.SDK_INT >= 31
                    && absoluteRangeMatches(ic, mEmojiContinuationCursor, mEmojiContinuationCursor)
                    && TextUtils.equals(mEmojiContinuationText,
                            ic.getTextBeforeCursor(mEmojiContinuationText.length(), 0));
        } catch (RuntimeException ignored) { return false; }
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
        // Capture the existing word context before the insertion. Credit it only
        // after the host confirms the exact emoji.
        NgramContext emojiHistoryContext = null;
        if (helium314.keyboard.keyboard.emoji.EmojiContextEligibility.isEligible(
                mLatinIME.getCurrentInputEditorInfo(), settingsValues.mIncognitoModeEnabled)
                && mLastComposedWord != LastComposedWord.NOT_A_COMPOSED_WORD
                && !mWordComposer.isComposingWord() && settingsValues.mBigramPredictionEnabled
                && settingsValues.mInputAttributes.mBrContext.getShouldLearnPersonalizedText()
                && settingsValues.isSuggestionsEnabledPerUserSettings()
                && !mConnection.hasSlowInputConnection()) {
            emojiHistoryContext = mConnection.getNgramContextFromNthPreviousWord(
                    settingsValues.mSpacingAndPunctuations, 2);
        }
        final int emojiStart = mConnection.getExpectedSelectionStart();
        final boolean collapsed = emojiStart >= 0 && emojiStart == mConnection.getExpectedSelectionEnd();
        final android.view.inputmethod.InputConnection emojiConnection = mLatinIME.getCurrentInputConnection();
        final long emojiEpoch = mLatinIME.editorGeneration();
        mConnection.commitText(emoji, 1);
        resetComposingState(true);
        mSpaceState = SpaceState.NONE;
        mEnteredText = emoji;
        mWordBeingCorrectedByCursor = null;
        mConnection.endBatchEdit();
        // Only a confirmed host insertion can support a continuation or learning.
        if (collapsed && emojiConnection != null && emoji.length() <= 32
                && android.os.Build.VERSION.SDK_INT >= 31
                && emojiConnection == mLatinIME.getCurrentInputConnection()
                && emojiEpoch == mLatinIME.editorGeneration()) {
            mEmojiContinuationConnection = emojiConnection;
            mEmojiContinuationText = emoji;
            mEmojiContinuationCursor = emojiStart + emoji.length();
            mEmojiContinuationEpoch = emojiEpoch;
            mEmojiContinuationAt = SystemClock.elapsedRealtime();
            if (!hasEmojiContinuation(true)) clearEmojiContinuation();
        }
        if (emojiHistoryContext != null && hasEmojiContinuation(false)
                && helium314.keyboard.keyboard.emoji.EmojiContextEligibility.isEligible(
                        mLatinIME.getCurrentInputEditorInfo(), settingsValues.mIncognitoModeEnabled)) {
            mDictionaryFacilitator.addToUserHistory(emoji, false, emojiHistoryContext,
                    (int) TimeUnit.MILLISECONDS.toSeconds(System.currentTimeMillis()),
                    settingsValues.mBlockPotentiallyOffensive);
            mSuggest.clearNextWordSuggestionsCache();
        }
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
        invalidateSuggestionRequests();
        clearTransientCorrectionMemory();
        cancelContextDeleteBurst();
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
        final PendingWordChoice pendingChoice = mPendingWordChoice;
        mPendingWordChoice = null;
        final int nextCode = event.getCodePoint();
        final String choiceSeparator = pendingChoice != null && !event.isFunctionalKeyEvent()
                && Character.isValidCodePoint(nextCode) && Character.isLetterOrDigit(nextCode)
                ? pendingChoiceSeparator(pendingChoice, settingsValues) : null;
        clearNativeSelectionReceipt();
        if(event.getKeyCode()!=KeyCode.DELETE) cancelContextDeleteBurst();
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
        final Event processedEvent = mWordComposer.processEvent(event);
        final InputTransaction inputTransaction = new InputTransaction(settingsValues,
                processedEvent, SystemClock.uptimeMillis(), mSpaceState,
                getActualCapsMode(settingsValues, keyboardShiftMode));
        if (processedEvent.getKeyCode() != KeyCode.DELETE
                || inputTransaction.getTimestamp() > mLastKeyTime + Constants.LONG_PRESS_MILLISECONDS) {
            mDeleteCount = 0;
        }
        mLastKeyTime = inputTransaction.getTimestamp();
        markContextInteraction(inputTransaction.getTimestamp());
        mConnection.beginBatchEdit();
        if (!mWordComposer.isComposingWord()) {
            // TODO: is this useful? It doesn't look like it should be done here, but rather
            // after
            // a word is committed.
            mIsAutoCorrectionIndicatorOn = false;
        }

        // TODO: Consolidate the double-space period timer, mLastKeyTime, and the space
        // state.
        if (processedEvent.getCodePoint() != Constants.CODE_SPACE) {
            cancelDoubleSpacePeriodCountdown();
        }

        Event currentEvent = processedEvent;
        while (null != currentEvent) {
            if (currentEvent.isConsumed()) {
                handleConsumedEvent(currentEvent, inputTransaction);
            } else if (currentEvent.isFunctionalKeyEvent()) {
                handleFunctionalEvent(currentEvent, inputTransaction, currentKeyboardScript, handler);
            } else {
                handleNonFunctionalEvent(currentEvent, inputTransaction, handler);
            }
            currentEvent = currentEvent.getNextEvent();
        }
        // Try to record the word being corrected when the user enters a word character
        // or
        // the backspace key.
        if (!mConnection.hasSlowInputConnection() && !mWordComposer.isComposingWord()
                && (settingsValues.isWordCodePoint(processedEvent.getCodePoint())
                        || processedEvent.getKeyCode() == KeyCode.DELETE)) {
            mWordBeingCorrectedByCursor = getWordAtCursor(settingsValues, currentKeyboardScript);
        }
        if (!inputTransaction.didAutoCorrect() && processedEvent.getKeyCode() != KeyCode.SHIFT
                && processedEvent.getKeyCode() != KeyCode.CAPS_LOCK
                && processedEvent.getKeyCode() != KeyCode.SYMBOL_ALPHA
                && processedEvent.getKeyCode() != KeyCode.ALPHA
                && processedEvent.getKeyCode() != KeyCode.SYMBOL)
            mLastComposedWord.deactivate();
        if (KeyCode.DELETE != processedEvent.getKeyCode()) {
            mEnteredText = null;
        }
        mConnection.endBatchEdit();
        if (choiceSeparator != null && processedEvent.getCodePoint() == nextCode) {
            settleWordChoice(pendingChoice, choiceSeparator, nextCode, settingsValues);
        }
        return inputTransaction;
    }

    public void onStartBatchInput(final SettingsValues settingsValues,
            final KeyboardSwitcher keyboardSwitcher, final LatinIME.UIHandler handler) {
        mCurrentSwipeSkeleton = null;
        mRejectedSwipeSkeleton = null;
        mWordBeingCorrectedByCursor = null;
        clearAdaptiveTouchProof();
        clearVerifiedEdits();
        invalidateRecallForEdit();
        mInputLogicHandler.onStartBatchInput();
        handler.showGesturePreviewAndSetSuggestions(SuggestedWords.getEmptyBatchInstance(), false);
        handler.cancelUpdateSuggestionStrip();
        ++mAutoCommitSequenceNumber;
        mConnection.beginBatchEdit();
        if (mWordComposer.isComposingWord()) {
            if (mWordComposer.isCursorFrontOrMiddleOfComposingWord()) {
                // If we are in the middle of a recorrection, we need to commit the recorrection
                // first so that we can insert the batch input at the current cursor position.
                // We also need to unlearn the original word that is now being corrected.
                unlearnWord(mWordComposer.getTypedWord(), settingsValues, Constants.EVENT_BACKSPACE);
                resetEntireInputState(mConnection.getExpectedSelectionStart(), mConnection.getExpectedSelectionEnd(),
                        true);
            } else if (mWordComposer.isSingleLetter() && !isInlineEmojiSearchAction()) {
                // We auto-correct the previous (typed, not gestured) string iff it's one
                // character
                // long. The reason for this is, even in the middle of gesture typing, you'll
                // still
                // tap one-letter words and you want them auto-corrected (typically, "i" in
                // English
                // should become "I"). However for any longer word, we assume that the reason
                // for
                // tapping probably is that the word you intend to type is not in the
                // dictionary,
                // so we do not attempt to correct, on the assumption that if that was a
                // dictionary
                // word, the user would probably have gestured instead.
                commitCurrentAutoCorrection(settingsValues, LastComposedWord.NOT_A_SEPARATOR,
                        handler);
            } else {
                commitTyped(settingsValues, LastComposedWord.NOT_A_SEPARATOR);
            }
        } else if (mConnection.hasSelection()) {
            final CharSequence selectedText = mConnection.getSelectedText(0);
            if (selectedText != null)
                // set selected text as rejected to avoid glide typing resulting in exactly the
                // selected word again
                mWordComposer.setRejectedBatchModeSuggestion(selectedText.toString());
        }
        final int codePointBeforeCursor = mConnection.getCodePointBeforeCursor();
        if (Character.isLetterOrDigit(codePointBeforeCursor)
                || settingsValues.isUsuallyFollowedBySpace(codePointBeforeCursor)) {
            final boolean autoShiftHasBeenOverriden = UpstreamTypingPolicy.preserveSwipeShift(
                    keyboardSwitcher.getKeyboardShiftMode(), getCurrentAutoCapsState(settingsValues));
            if (settingsValues.mAutospaceBeforeGestureTyping)
                mSpaceState = SpaceState.PHANTOM;
            if (!autoShiftHasBeenOverriden) {
                // When we change the space state, we need to update the shift state of the
                // keyboard unless it has been overridden manually. This is happening for
                // example
                // after typing some letters and a period, then gesturing; the keyboard is not
                // in
                // caps mode yet, but since a gesture is starting, it should go in caps mode,
                // unless the user explictly said it should not.
                keyboardSwitcher.requestUpdatingShiftState(getCurrentAutoCapsState(settingsValues),
                        getCurrentRecapitalizeState());
            }
        }
        mConnection.endBatchEdit();
        mWordComposer.setCapitalizedModeAtStartComposingTime(
                getActualCapsMode(settingsValues, keyboardSwitcher.getKeyboardShiftMode()));
    }

    /*
     * The sequence number member is only used in onUpdateBatchInput. It is
     * increased each time
     * auto-commit happens. The reason we need this is, when auto-commit happens we
     * trim the
     * input pointers that are held in a singleton, and to know how much to trim we
     * rely on the
     * results of the suggestion process that is held in mSuggestedWords.
     * However, the suggestion process is asynchronous, and sometimes we may enter
     * the
     * onUpdateBatchInput method twice without having recomputed suggestions yet, or
     * having
     * received new suggestions generated from not-yet-trimmed input pointers. In
     * this case, the
     * mIndexOfTouchPointOfSecondWords member will be out of date, and we must not
     * use it lest we
     * remove an unrelated number of pointers (possibly even more than are left in
     * the input
     * pointers, leading to a crash).
     * To avoid that, we increase the sequence number each time we auto-commit and
     * trim the
     * input pointers, and we do not use any suggested words that have been
     * generated with an
     * earlier sequence number.
     */
    private int mAutoCommitSequenceNumber = 1;

    public void onUpdateBatchInput(final InputPointers batchPointers) {
        mInputLogicHandler.onUpdateBatchInput(batchPointers, mAutoCommitSequenceNumber);
    }

    public void onEndBatchInput(final InputPointers batchPointers) {
        markContextInteraction(SystemClock.uptimeMillis());
        final SettingsValues values = Settings.getValues();
        final Keyboard keyboard = KeyboardSwitcher.getInstance().getKeyboard();
        mCurrentSwipeSkeleton = null;
        final SwipeCorrectionLearner swipeLearner = swipeLearnerIfAllowed(values);
        if (swipeLearner != null && keyboard != null) {
            swipeLearner.recordSwipeAttempt();
            final java.util.List<String> hints = SwipeGeometryRescue.INSTANCE.hints(batchPointers, keyboard);
            if (!hints.isEmpty()) mCurrentSwipeSkeleton = hints.get(0);
        }
        if (helium314.keyboard.latin.BuildConfig.DEBUG)
            Log.i("GestureFixture", "tail queued points=" + batchPointers.getPointerSize());
        mInputLogicHandler.updateTailBatchInput(batchPointers, mAutoCommitSequenceNumber);
        ++mAutoCommitSequenceNumber;
    }

    public void onCancelBatchInput(final LatinIME.UIHandler handler) {
        mCurrentSwipeSkeleton = null;
        mRejectedSwipeSkeleton = null;
        mInputLogicHandler.onCancelBatchInput();
        handler.showGesturePreviewAndSetSuggestions(
                SuggestedWords.getEmptyInstance(), true /* dismissGestureFloatingPreviewText */);
    }

    public void getGestureSuggestedWordsForExternalInput(final InputPointers batchPointers,
            final Keyboard keyboard, final OnGetSuggestedWordsCallback callback) {
        if (batchPointers == null || keyboard == null) {
            callback.onGetSuggestedWords(SuggestedWords.getEmptyInstance());
            return;
        }
        final InputPointers batchPointersCopy = new InputPointers(Math.max(1, batchPointers.getPointerSize()));
        batchPointersCopy.set(batchPointers);
        mInputLogicHandler.getSuggestedWords(() -> {
            final SettingsValues settingsValues = Settings.getValues();
            final WordComposer wordComposer = new WordComposer();
            wordComposer.setBatchInputPointers(batchPointersCopy);
            wordComposer.adviseCapitalizedModeBeforeFetchingSuggestions(
                    getActualCapsMode(settingsValues,
                            KeyboardSwitcher.getInstance().getKeyboardShiftMode()));
            try {
                callback.onGetSuggestedWords(mSuggest.getSuggestedWords(wordComposer,
                        NgramContext.EMPTY_PREV_WORDS_INFO,
                        keyboard,
                        settingsValues.mSettingsValuesForSuggestion,
                        settingsValues.mAutoCorrectEnabled,
                        SuggestedWords.INPUT_STYLE_TAIL_BATCH,
                        SuggestedWords.NOT_A_SEQUENCE_NUMBER));
            } catch (Exception e) {
                Log.e(TAG, "Error fetching external gesture suggestion", e);
                callback.onGetSuggestedWords(SuggestedWords.getEmptyInstance());
            }
        });
    }

    // TODO: on the long term, this method should become private, but it will be
    // difficult.
    // Especially, how do we deal with InputMethodService.onDisplayCompletions?
    /** Resolve a rejection on the owner thread before the same snapshot is displayed. */
    public SuggestedWords applyCorrectionRejection(final SuggestedWords words,
            final SettingsValues values) {
        if (!words.mWillAutoCorrect || words.isEmpty() || !mCorrectionRejection.hasReceipt()
                || words.mInputStyle == SuggestedWords.INPUT_STYLE_UPDATE_BATCH) return words;
        final SuggestedWordInfo correction = words.getInfo(SuggestedWords.INDEX_OF_AUTO_CORRECTION);
        if (correction == null || !mWordComposer.isComposingWord()) return words;
        if (mCorrectionRejection.matchesIfEligible(mLatinIME.mayUseTransientCorrectionMemory(values),
                mWordComposer.getTypedWord(), correction.mWord, mLatinIME.getCurrentInputEditorInfo(),
                mLatinIME.getCurrentInputConnection(), SystemClock.elapsedRealtime())) {
            return words.withoutAutoCorrection();
        }
        return words;
    }

    public void setSuggestedWords(final SuggestedWords suggestedWords) {
        if (!suggestedWords.isEmpty()) {
            final SuggestedWordInfo suggestedWordInfo;
            if (suggestedWords.mWillAutoCorrect) {
                suggestedWordInfo = suggestedWords.getInfo(SuggestedWords.INDEX_OF_AUTO_CORRECTION);
            } else {
                // We can't use suggestedWords.getWord(SuggestedWords.INDEX_OF_TYPED_WORD)
                // because it may differ from mWordComposer.mTypedWord.
                suggestedWordInfo = suggestedWords.mTypedWordInfo;
            }
            mWordComposer.setAutoCorrection(suggestedWordInfo);
        }
        mSuggestedWords = suggestedWords;
        final boolean newAutoCorrectionIndicator = suggestedWords.mWillAutoCorrect;

        // Put a blue underline to a word in TextView which will be auto-corrected.
        if (mIsAutoCorrectionIndicatorOn != newAutoCorrectionIndicator && mWordComposer.isComposingWord()) {
            mIsAutoCorrectionIndicatorOn = newAutoCorrectionIndicator;
            final CharSequence textWithUnderline = getTextWithUnderline(mWordComposer.getTypedWord());
            // TODO: when called from an updateSuggestionStrip() call that results from a
            // posted
            // message, this is called outside any batch edit. Potentially, this may result
            // in some
            // janky flickering of the screen, although the display speed makes it unlikely
            // in
            // the practice.
            setComposingTextInternal(textWithUnderline, 1);
        }
    }

    /**
     * Handle a consumed event.
     * <p>
     * Consumed events represent events that have already been consumed, typically
     * by the
     * combining chain.
     *
     * @param event            The event to handle.
     * @param inputTransaction The transaction in progress.
     */
    private void handleConsumedEvent(final Event event, final InputTransaction inputTransaction) {
        // A consumed event may have text to commit and an update to the composing
        // state, so
        // we evaluate both. With some combiners, it's possible than an event contains
        // both
        // and we enter both of the following if clauses.
        final CharSequence textToCommit = event.getTextToCommit();
        if (!TextUtils.isEmpty(textToCommit)) {
            mConnection.commitText(textToCommit, 1);
            inputTransaction.setDidAffectContents();
        }
        if (mWordComposer.isComposingWord()) {
            // Khipro auto-space after suggestion: when user picks a suggestion and starts
            // composing the next word,
            // insert space automatically, but skip it if the next character is punctuation
            // (. , ; : ! ?) or word connector.
            final int codePoint = event.getCodePoint();
            final SettingsValues settingsValues = inputTransaction.getSettingsValues();
            if (SpaceState.PHANTOM == inputTransaction.getSpaceState()
                    && "bn_khipro".equals(mWordComposer.getCombiningSpec())
                    && !settingsValues.isWordConnector(codePoint)
                    && !settingsValues.isUsuallyFollowedBySpace(codePoint)) {
                insertAutomaticSpaceIfOptionsAndTextAllow(settingsValues);
                mSpaceState = SpaceState.NONE;
            }
            setComposingTextInternal(mWordComposer.getTypedWord(), 1);
            inputTransaction.setDidAffectContents();
            inputTransaction.setRequiresUpdateSuggestions();
        }
    }

    /**
     * Handles the action of pasting content from the clipboard.
     * Retrieves content from the clipboard history manager and commits it to the
     * input connection.
     *
     */
    private void handleClipboardPaste() {
        mLatinIME.getClipboardHistoryManager().requestPrimaryPaste();
    }

    /**
     * Handle a functional key event.
     * <p>
     * A functional event is a special key, like delete, shift, emoji, or the
     * settings key.
     * Non-special keys are those that generate a single code point.
     * This includes all letters, digits, punctuation, separators, emoji. It
     * excludes keys that
     * manage keyboard-related stuff like shift, language switch, settings, layout
     * switch, or
     * any key that results in multiple code points like the ".com" key.
     *
     * @param event            The event to handle.
     * @param inputTransaction The transaction in progress.
     */
    private void handleFunctionalEvent(final Event event, final InputTransaction inputTransaction,
            final String currentKeyboardScript, final LatinIME.UIHandler handler) {
        final int keyCode = event.getKeyCode();
        switch (keyCode) {
            case KeyCode.DELETE: {
                final ContextEditCapture deletion = mConnection.hasSelection() ? captureContextEdit() : null;
                handleBackspaceEvent(event, inputTransaction, currentKeyboardScript);
                if (deletion != null) finishContextEdit(deletion,"",ContextEditKind.DELETION);
                // Backspace is a functional key, but it affects the contents of the editor.
                inputTransaction.setDidAffectContents();
                break;
            }
            case KeyCode.SHIFT:
                if (KeyboardSwitcher.getInstance().getKeyboard() != null
                        && !KeyboardSwitcher.getInstance().getKeyboard().mId.isAlphabetKeyboard())
                    break; // recapitalization and follow-up code should only trigger for alphabet shift,
                           // see #1256
                performRecapitalization(inputTransaction.getSettingsValues());
                inputTransaction.requireShiftUpdate(InputTransaction.SHIFT_UPDATE_NOW);
                inputTransaction.setRequiresUpdateSuggestions();
                if (mSpaceState == SpaceState.PHANTOM && inputTransaction.getSettingsValues().mShiftRemovesAutospace)
                    mSpaceState = SpaceState.NONE;
                break;
            case KeyCode.SETTINGS:
                onSettingsKeyPressed();
                break;
            case KeyCode.ACTION_NEXT:
                performEditorAction(EditorInfo.IME_ACTION_NEXT);
                break;
            case KeyCode.ACTION_PREVIOUS:
                performEditorAction(EditorInfo.IME_ACTION_PREVIOUS);
                break;
            case KeyCode.LANGUAGE_SWITCH:
                handleLanguageSwitchKey();
                break;
            case KeyCode.CLIPBOARD:
                // Note: If clipboard history is enabled, switching to clipboard keyboard
                // is being handled in {@link KeyboardState#onEvent(Event,int)}.
                // If disabled, current clipboard content is committed.
                if (!inputTransaction.getSettingsValues().mClipboardHistoryEnabled) {
                    handleClipboardPaste();
                }
                break;
            case KeyCode.CLIPBOARD_PASTE:
                handleClipboardPaste();
                break;
            case KeyCode.SHIFT_ENTER:
                // todo: try using sendDownUpKeyEventWithMetaState() and remove the key code
                // maybe
                final Event tmpEvent = Event.createSoftwareKeypressEvent(Constants.CODE_ENTER,
                        keyCode, 0, event.getX(), event.getY(), event.isKeyRepeat());
                handleNonSpecialCharacterEvent(tmpEvent, inputTransaction, handler);
                // Shift + Enter is treated as a functional key but it results in adding a new
                // line, so that does affect the contents of the editor.
                inputTransaction.setDidAffectContents();
                break;
            case KeyCode.MULTIPLE_CODE_POINTS:
                // added in the hangul branch, createEventChainFromSequence
                // this introduces issues like space being added behind cursor, or input
                // deleting
                // a word, but the keepCursorPosition applyProcessedEvent seems to help here
                mWordComposer.applyProcessedEvent(event, true);
                break;
            case KeyCode.CLIPBOARD_SELECT_ALL:
                mConnection.selectAll();
                break;
            case KeyCode.CLIPBOARD_SELECT_WORD:
                mConnection.selectWord(inputTransaction.getSettingsValues().mSpacingAndPunctuations,
                        currentKeyboardScript);
                break;
            case KeyCode.CLIPBOARD_COPY:
                mConnection.copyText(true);
                break;
            case KeyCode.CLIPBOARD_COPY_ALL:
                mConnection.copyText(false);
                break;
            case KeyCode.CLIPBOARD_CLEAR_HISTORY:
                mLatinIME.requestClipboardClearFromShortcut();
                break;
            case KeyCode.CLIPBOARD_CUT:
                if (mConnection.hasSelection()) {
                    final ContextEditCapture cut = captureContextEdit();
                    mConnection.copyText(true);
                    // fake delete keypress to remove the text
                    final Event backspaceEvent = Event.createSoftwareKeypressEvent(KeyCode.DELETE, 0,
                            event.getX(), event.getY(), event.isKeyRepeat());
                    handleBackspaceEvent(backspaceEvent, inputTransaction, currentKeyboardScript);
                    finishContextEdit(cut,"",ContextEditKind.CUT);
                    inputTransaction.setDidAffectContents();
                }
                break;
            case KeyCode.WORD_LEFT:
                sendDownUpKeyEventWithMetaState(
                        ScriptUtils.isScriptRtl(currentKeyboardScript) ? KeyEvent.KEYCODE_DPAD_RIGHT
                                : KeyEvent.KEYCODE_DPAD_LEFT,
                        KeyEvent.META_CTRL_ON | event.getMetaState());
                break;
            case KeyCode.WORD_RIGHT:
                sendDownUpKeyEventWithMetaState(
                        ScriptUtils.isScriptRtl(currentKeyboardScript) ? KeyEvent.KEYCODE_DPAD_LEFT
                                : KeyEvent.KEYCODE_DPAD_RIGHT,
                        KeyEvent.META_CTRL_ON | event.getMetaState());
                break;
            case KeyCode.MOVE_START_OF_PAGE:
                final int selectionEnd1 = mConnection.getExpectedSelectionEnd();
                final int selectionStart1 = mConnection.getExpectedSelectionStart();
                sendDownUpKeyEventWithMetaState(KeyEvent.KEYCODE_MOVE_HOME,
                        KeyEvent.META_CTRL_ON | event.getMetaState());
                if (mConnection.getExpectedSelectionStart() == selectionStart1
                        && mConnection.getExpectedSelectionEnd() == selectionEnd1) {
                    // unchanged -> try a different method (necessary for compose fields)
                    final int newEnd = (event.getMetaState() & KeyEvent.META_SHIFT_MASK) != 0 ? selectionEnd1 : 0;
                    mConnection.setSelection(0, newEnd);
                }
                break;
            case KeyCode.MOVE_END_OF_PAGE:
                final int selectionStart2 = mConnection.getExpectedSelectionStart();
                final int selectionEnd2 = mConnection.getExpectedSelectionEnd();
                sendDownUpKeyEventWithMetaState(KeyEvent.KEYCODE_MOVE_END,
                        KeyEvent.META_CTRL_ON | event.getMetaState());
                if (mConnection.getExpectedSelectionStart() == selectionStart2
                        && mConnection.getExpectedSelectionEnd() == selectionEnd2) {
                    // unchanged, try fallback e.g. for compose fields that don't care about ctrl +
                    // end
                    // we just move to a very large index, and hope the field is prepared to deal
                    // with this
                    // getting the actual length of the text for setting the correct position can be
                    // tricky for some apps...
                    try {
                        final int newStart = (event.getMetaState() & KeyEvent.META_SHIFT_MASK) != 0 ? selectionStart2
                                : Integer.MAX_VALUE;
                        mConnection.setSelection(newStart, Integer.MAX_VALUE);
                    } catch (Exception e) {
                        // better catch potential errors and just do nothing in this case
                        Log.i(TAG, "error when trying to move cursor to last position: " + e);
                    }
                }
                break;
            case KeyCode.UNDO:
                if (!applyVerifiedEdit(false,inputTransaction)) sendDownUpKeyEventWithMetaState(KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON);
                break;
            case KeyCode.REDO:
                if (!applyVerifiedEdit(true,inputTransaction)) sendDownUpKeyEventWithMetaState(KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON | KeyEvent.META_SHIFT_ON);
                break;
            case KeyCode.SPLIT_LAYOUT:
                KeyboardSwitcher.getInstance().toggleSplitKeyboardMode();
                break;
            case KeyCode.TIMESTAMP:
                mLatinIME.onTextInput(TimestampKt.getTimestamp(mLatinIME));
                break;
            case KeyCode.EMOJI_SEARCH:
                commitTyped(Settings.getValues(), LastComposedWord.NOT_A_SEPARATOR);
                mLatinIME.launchEmojiSearch();
                break;
            case KeyCode.SEND_INTENT_ONE, KeyCode.SEND_INTENT_TWO, KeyCode.SEND_INTENT_THREE:
                IntentUtils.handleSendIntentKey(mLatinIME, event.getKeyCode());
            case KeyCode.IME_HIDE_UI:
                mLatinIME.requestHideSelf(0);
                break;
            case KeyCode.INLINE_EMOJI_SEARCH_DONE:
                setInlineEmojiSearchAction(false);
                inputTransaction.setRequiresUpdateSuggestions();
                break;
            case KeyCode.SYSTEM_INPUT_METHOD_PICKER:
                mLatinIME.showInputPickerDialog();
                break;
            case KeyCode.VOICE_INPUT:
                // switching to shortcut IME, shift state, keyboard,... is handled by LatinIME,
                // {@link KeyboardSwitcher#onEvent(Event)}, or {@link
                // #onPressKey(int,int,boolean)} and {@link #onReleaseKey(int,boolean)}.
                // We need to switch to the shortcut IME. This is handled by LatinIME since the
            case KeyCode.EMOJI, KeyCode.TOGGLE_ONE_HANDED_MODE, KeyCode.SWITCH_ONE_HANDED_MODE, KeyCode.AI_TOOLS,
                    KeyCode.ALPHA, KeyCode.NOT_SPECIFIED:
                break;
            case KeyCode.CAPS_LOCK:
                if (KeyboardSwitcher.getInstance().getKeyboard() == null
                        || KeyboardSwitcher.getInstance().getKeyboard().mId.isAlphabetKeyboard()) {
                    inputTransaction.setRequiresUpdateSuggestions();
                }
                break;
            default:
                if (KeyCode.INSTANCE.isModifier(keyCode))
                    return; // continuation of previous switch case above, but modifiers are held in a
                            // separate place
                final int keyEventCode = keyCode > 0
                        ? keyCode
                        : event.getCodePoint() >= 0
                                ? KeyCode.codePointToKeyEventCode(event.getCodePoint())
                                : KeyCode.keyCodeToKeyEventCode(keyCode);
                if (keyEventCode != KeyEvent.KEYCODE_UNKNOWN) {
                    sendDownUpKeyEventWithMetaState(keyEventCode, event.getMetaState());
                    return;
                }
                if (event.getMetaState() != 0 && event.getCodePoint() >= 32) {
                    // Try handling it as normal key event, this essentially just ignore the meta
                    // state.
                    // The conversion is good, as this way we are able to use e.g. ctrl + V. But if
                    // we don't have a codePointToKeyEventCode
                    // for that key, we will just input the normal key now, e.g. ctrl + @ will
                    // (probably) do nothing, but ctrl + _ will input _
                    // Maybe we should just return instead?
                    handleNonFunctionalEvent(event, inputTransaction, handler);
                    return;
                }
                // unknown event
                Log.e(TAG, "unknown event, key code: " + keyCode + ", codepoint " + event.getCodePoint() + ", meta: "
                        + event.getMetaState());
                if (DebugFlags.DEBUG_ENABLED)
                    throw new RuntimeException("Unknown event");
        }
    }

    /**
     * Handle an event that is not a functional event.
     * <p>
     * These events are generally events that cause input, but in some cases they
     * may do other
     * things like trigger an editor action.
     *
     * @param event            The event to handle.
     * @param inputTransaction The transaction in progress.
     */
    private void handleNonFunctionalEvent(final Event event, final InputTransaction inputTransaction,
            final LatinIME.UIHandler handler) {
        inputTransaction.setDidAffectContents();
        if (event.getCodePoint() == Constants.CODE_ENTER) {
            final EditorInfo editorInfo = getCurrentInputEditorInfo();
            final int imeOptionsActionId = InputTypeUtils.getImeOptionsActionIdFromEditorInfo(editorInfo);
            if (InputTypeUtils.IME_ACTION_CUSTOM_LABEL == imeOptionsActionId) {
                // Either we have an actionLabel and we should performEditorAction with
                // actionId regardless of its value.
                performEditorAction(editorInfo.actionId);
            } else if (EditorInfo.IME_ACTION_NONE != imeOptionsActionId) {
                // We didn't have an actionLabel, but we had another action to execute.
                // EditorInfo.IME_ACTION_NONE explicitly means no action. In contrast,
                // EditorInfo.IME_ACTION_UNSPECIFIED is the default value for an action, so it
                // means there should be an action and the app didn't bother to set a specific
                // code for it - presumably it only handles one. It does not have to be treated
                // in any specific way: anything that is not IME_ACTION_NONE should be sent to
                // performEditorAction.
                performEditorAction(imeOptionsActionId);
            } else {
                // No action label, and the action from imeOptions is NONE: this is a regular
                // enter key that should input a carriage return.
                handleNonSpecialCharacterEvent(event, inputTransaction, handler);
            }
        } else {
            handleNonSpecialCharacterEvent(event, inputTransaction, handler);
        }
    }

    /**
     * Handle inputting a code point to the editor.
     * <p>
     * Non-special keys are those that generate a single code point.
     * This includes all letters, digits, punctuation, separators, emoji. It
     * excludes keys that
     * manage keyboard-related stuff like shift, language switch, settings, layout
     * switch, or
     * any key that results in multiple code points like the ".com" key.
     *
     * @param event            The event to handle.
     * @param inputTransaction The transaction in progress.
     */
    private void handleNonSpecialCharacterEvent(final Event event,
            final InputTransaction inputTransaction,
            final LatinIME.UIHandler handler) {
        final int codePoint = event.getCodePoint();
        mSpaceState = SpaceState.NONE;
        final SettingsValues sv = inputTransaction.getSettingsValues();

        // wrap / unwrap selected text in codepoint pairs
        if (!mWordComposer.isComposingWord() && mConnection.hasSelection()) { // we should never be composing when
                                                                              // something is selected
            final int pairedCodepoint = sv.mSpacingAndPunctuations.getSecondInSymbolPair(codePoint);
            if (pairedCodepoint != Constants.NOT_A_CODE) {
                wrapSelection(codePoint, pairedCodepoint);
                inputTransaction.requireShiftUpdate(InputTransaction.SHIFT_UPDATE_NOW);
                return;
            }
        }

        // don't treat separators as for handling URLs and similar
        // otherwise it would work too, but whenever a separator is entered, the word is
        // not selected
        // until the next character is entered, and the word is added to history
        // -> the changing selection would be confusing, and adding partial URLs to
        // history is probably bad
        if (Character.getType(codePoint) == Character.OTHER_SYMBOL
                || (Character.getType(codePoint) == Character.UNASSIGNED && StringUtils.mightBeEmoji(codePoint)) // outdated
                                                                                                                 // java
                                                                                                                 // doesn't
                                                                                                                 // detect
                                                                                                                 // some
                                                                                                                 // emojis
                || (sv.isWordSeparator(codePoint)
                        && (Character.isWhitespace(codePoint) // whitespace is always a separator
                                || !textBeforeCursorMayBeUrlOrSimilar(sv, false) // if text before is not URL or
                                                                                 // similar, it's a separator
                                || (codePoint == '/' && mWordComposer.lastChar() == '/') // break composing at 2
                                                                                         // consecutive slashes
                        ))) {
            handleSeparatorEvent(event, inputTransaction, handler);
            addToHistoryIfEmoji(StringUtils.newSingleCodePointString(codePoint), sv);
        } else {
            if (SpaceState.PHANTOM == inputTransaction.getSpaceState()) {
                if (mWordComposer.isCursorFrontOrMiddleOfComposingWord()) {
                    // If we are in the middle of a recorrection, we need to commit the recorrection
                    // first so that we can insert the character at the current cursor position.
                    // We also need to unlearn the original word that is now being corrected.
                    unlearnWord(mWordComposer.getTypedWord(), sv, Constants.EVENT_BACKSPACE);
                    resetEntireInputState(mConnection.getExpectedSelectionStart(),
                            mConnection.getExpectedSelectionEnd(), true /* clearSuggestionStrip */);
                } else {
                    commitTyped(sv, LastComposedWord.NOT_A_SEPARATOR);
                }
            }
            handleNonSeparatorEvent(event, sv, inputTransaction);
        }
    }

    private void addToHistoryIfEmoji(final String text, final SettingsValues settingsValues) {
        if (!helium314.keyboard.keyboard.emoji.EmojiContextEligibility.isEligible(
                mLatinIME.getCurrentInputEditorInfo(), settingsValues.mIncognitoModeEnabled)) return;
        if (mLastComposedWord == LastComposedWord.NOT_A_COMPOSED_WORD // we want a last composed word, also to avoid
                                                                      // storing consecutive emojis
                || mWordComposer.isComposingWord() // emoji will be part of the word in this case, better do nothing
                || !settingsValues.mBigramPredictionEnabled // this is only for next word suggestions, so they need to
                                                            // be enabled
                || settingsValues.mIncognitoModeEnabled
                || !settingsValues.mInputAttributes.mBrContext.getShouldLearnPersonalizedText()
                || !settingsValues.isSuggestionsEnabledPerUserSettings() // see comment in
                                                                         // performAdditionToUserHistoryDictionary
                || !StringUtilsKt.isEmoji(text))
            return;
        if (mConnection.hasSlowInputConnection()) {
            // Since we don't unlearn when the user backspaces on a slow InputConnection,
            // turn off learning to guard against adding typos that the user later deletes.
            Log.w(TAG, "Skipping learning due to slow InputConnection.");
            return;
        }
        mLastComposedWord = LastComposedWord.NOT_A_COMPOSED_WORD; // avoid storing consecutive emojis

        // commit emoji to dictionary, so it ends up in history and can be suggested as
        // next word
        mDictionaryFacilitator.addToUserHistory(
                text,
                false,
                mConnection.getNgramContextFromNthPreviousWord(settingsValues.mSpacingAndPunctuations, 2),
                (int) TimeUnit.MILLISECONDS.toSeconds(System.currentTimeMillis()),
                settingsValues.mBlockPotentiallyOffensive);
        mSuggest.clearNextWordSuggestionsCache();
    }

    /**
     * Handle a non-separator.
     * 
     * @param event            The event to handle.
     * @param settingsValues   The current settings values.
     * @param inputTransaction The transaction in progress.
     */
    private void handleNonSeparatorEvent(final Event event, final SettingsValues settingsValues,
            final InputTransaction inputTransaction) {
        final int codePoint = event.getCodePoint();
        // TODO: refactor this method to stop flipping isComposingWord around all the
        // time, and
        // make it shorter (possibly cut into several pieces). Also factor
        // handleNonSpecialCharacterEvent which has the same name as other handle*
        // methods but is
        // not the same.
        boolean isComposingWord = mWordComposer.isComposingWord();
        mWordComposer.unsetBatchMode(); // relevant in case we continue a batch word with normal typing

        // if we continue directly after a sometimesWordConnector, restart suggestions
        // for the whole word
        // (only with URL detection and suggestions enabled)
        if (settingsValues.mUrlDetectionEnabled && settingsValues.needsToLookupSuggestions()
                && !isComposingWord
                && (SpaceState.NONE == inputTransaction.getSpaceState()
                        || SpaceState.PHANTOM == inputTransaction.getSpaceState())
                && settingsValues.mSpacingAndPunctuations
                        .isSometimesWordConnector(mConnection.getCodePointBeforeCursor())
                // but not if there are two consecutive sometimesWordConnectors (e.g. "...bla")
                && !settingsValues.mSpacingAndPunctuations
                        .isSometimesWordConnector(mConnection.getCharBeforeBeforeCursor())
                // and not if there is no letter before the separator
                && mConnection.hasLetterBeforeLastSpaceBeforeCursor()) {
            final CharSequence text = mConnection.textBeforeCursorUntilLastWhitespaceOrDoubleSlash();
            final TextRange range = new TextRange(text, 0, text.length(), text.length(), false);
            isComposingWord = true;
            restartSuggestions(range);
        }
        // TODO: remove isWordConnector() and use isUsuallyFollowedBySpace() instead.
        // See onStartBatchInput() to see how to do it.
        if (SpaceState.PHANTOM == inputTransaction.getSpaceState()
                && !isComposingWord
                && !settingsValues.isWordConnector(codePoint)
                && !settingsValues.isUsuallyFollowedBySpace(codePoint) // only relevant in rare cases
        ) {
            insertAutomaticSpaceIfOptionsAndTextAllow(settingsValues);
        }

        if (mWordComposer.isCursorInFrontOfComposingWord()) {
            // we add something in front of the composing word, this is likely for adding
            // something
            // and not for a correction
            // keep composing and don't unlearn word in this case
            resetEntireInputState(mConnection.getExpectedSelectionStart(), mConnection.getExpectedSelectionEnd(),
                    false);
            isComposingWord = false;
        } else if (mWordComposer.isCursorFrontOrMiddleOfComposingWord()) {
            // If we are in the middle of a recorrection, we need to commit the recorrection
            // first so that we can insert the character at the current cursor position.
            // We also need to unlearn the original word that is now being corrected.
            unlearnWord(mWordComposer.getTypedWord(), inputTransaction.getSettingsValues(), Constants.EVENT_BACKSPACE);
            resetEntireInputState(mConnection.getExpectedSelectionStart(), mConnection.getExpectedSelectionEnd(), true);
            isComposingWord = false;
        }
        // We want to find out whether to start composing a new word with this
        // character. If so,
        // we need to reset the composing state and switch isComposingWord. The order of
        // the
        // tests is important for good performance.
        // We only start composing if we're not already composing.
        if (!isComposingWord
                // We only start composing if this is a word code point. Essentially that means
                // it's a
                // a letter or a word connector.
                && settingsValues.isWordCodePoint(codePoint)
                // We never go into composing state if suggestions are not requested.
                && settingsValues.needsToLookupSuggestions() &&
                // In languages with spaces, we only start composing a word when we are not
                // already
                // in the middle or at the end of a word. In languages without spaces, the above
                // conditions are sufficient.
                // NOTE: If the InputConnection is slow, we skip the text-after-cursor check
                // since it
                // can incur a very expensive getTextAfterCursor() lookup, potentially making
                // the
                // keyboard UI slow and non-responsive.
                // TODO: Cache the text after the cursor so we don't need to go to the
                // InputConnection
                // each time. We are already doing this for getTextBeforeCursor().
                (!settingsValues.mSpacingAndPunctuations.mCurrentLanguageHasSpaces
                        || !mConnection.isCursorTouchingWord(settingsValues.mSpacingAndPunctuations,
                                !mConnection.hasSlowInputConnection() /* checkTextAfter */)
                        || isCursorAtStartOrAfterSeparator(settingsValues))) {
            // Reset entirely the composing state anyway, then start composing a new word
            // unless
            // the character is a word connector. The idea here is, word connectors are not
            // separators and they should be treated as normal characters, except in the
            // first
            // position where they should not start composing a word.
            isComposingWord = !settingsValues.mSpacingAndPunctuations.isWordConnector(codePoint);
            // Here we don't need to reset the last composed word. It will be reset
            // when we commit this one, if we ever do; if on the other hand we backspace
            // it entirely and resume suggestions on the previous word, we'd like to still
            // have touch coordinates for it.
            resetComposingState(false /* alsoResetLastComposedWord */);
        }

        enterInlineEmojiSearchIfNeeded(codePoint, settingsValues);

        if (isComposingWord) {
            mWordComposer.applyProcessedEvent(event);
            // If it's the first letter, make note of auto-caps state
            if (mWordComposer.isSingleLetter()) {
                mWordComposer.setCapitalizedModeAtStartComposingTime(inputTransaction.getShiftState());
            }
            setComposingTextInternal(getTextWithUnderline(mWordComposer.getTypedWord()), 1);
        } else {
            final boolean swapWeakSpace = tryStripSpaceAndReturnWhetherShouldSwapInstead(event, inputTransaction);

            if (swapWeakSpace && trySwapSwapperAndSpace(event, inputTransaction)) {
                mSpaceState = SpaceState.WEAK;
            } else if ((settingsValues.mInputAttributes.mInputType
                    & InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT
                    && codePoint >= '0' && codePoint <= '9') {
                // weird issue when committing text:
                // https://github.com/HeliBorg/HeliBoard/issues/585
                // but at the same time we don't always want to do it for numbers because it
                // might interfere with url detection
                // todo: consider always using sendDownUpKeyEvent for non-text-inputType
                sendDownUpKeyEvent(codePoint - '0' + KeyEvent.KEYCODE_0);
            } else {
                mConnection.commitCodePoint(codePoint);
            }
        }
        inputTransaction.setRequiresUpdateSuggestions();
    }

    private boolean isCursorAtStartOrAfterSeparator(SettingsValues settingsValues) {
        var codePointBeforeCursor = mConnection.getCodePointBeforeCursor();
        return codePointBeforeCursor == Constants.NOT_A_CODE
                || settingsValues.mSpacingAndPunctuations.isWordSeparator(codePointBeforeCursor);
    }

    /**
     * Handle input of a separator code point.
     * 
     * @param event            The event to handle.
     * @param inputTransaction The transaction in progress.
     */
    private void handleSeparatorEvent(final Event event, final InputTransaction inputTransaction,
            final LatinIME.UIHandler handler) {
        final int codePoint = event.getCodePoint();
        final SettingsValues settingsValues = inputTransaction.getSettingsValues();
        final boolean wasComposingWord = mWordComposer.isComposingWord();
        // We avoid sending spaces in languages without spaces if we were composing.
        final boolean shouldAvoidSendingCode = Constants.CODE_SPACE == codePoint
                && !settingsValues.mSpacingAndPunctuations.mCurrentLanguageHasSpaces
                && wasComposingWord;

        if (mWordComposer.isCursorFrontOrMiddleOfComposingWord()) {
            // If we are in the middle of a recorrection, we need to commit the recorrection
            // first so that we can insert the separator at the current cursor position.
            // We also need to unlearn the original word that is now being corrected.
            unlearnWord(mWordComposer.getTypedWord(), inputTransaction.getSettingsValues(), Constants.EVENT_BACKSPACE);
            resetEntireInputState(mConnection.getExpectedSelectionStart(),
                    mConnection.getExpectedSelectionEnd(), true /* clearSuggestionStrip */);
        }
        ContextEditCapture correctionCapture=null;
        String correctedWord=null;
        String correctionSeparator="";
        // isComposingWord() may have changed since we stored wasComposing
        if (mWordComposer.isComposingWord()) {
            if (settingsValues.mAutoCorrectEnabled && !isInlineEmojiSearchAction()) {
                final String separator = shouldAvoidSendingCode ? LastComposedWord.NOT_A_SEPARATOR
                        : StringUtils.newSingleCodePointString(codePoint);
                final SuggestedWordInfo candidate=mWordComposer.getAutoCorrectionOrNull();
                if(candidate!=null && separator.length()==1 && !mWordComposer.isBatchMode()) {
                    correctionSeparator=separator;
                    correctionCapture=captureWordReplacement(candidate.mWord,separator);
                }
                commitCurrentAutoCorrection(settingsValues, separator, handler);
                if(correctionCapture!=null && mLastComposedWord.mCommittedWord!=null)
                    correctedWord=mLastComposedWord.mCommittedWord.toString();
                inputTransaction.setDidAutoCorrect();
            } else {
                commitTyped(settingsValues, StringUtils.newSingleCodePointString(codePoint));
            }
        }

        final boolean swapWeakSpace = tryStripSpaceAndReturnWhetherShouldSwapInstead(event, inputTransaction);

        final boolean isInsideDoubleQuoteOrAfterDigit = Constants.CODE_DOUBLE_QUOTE == codePoint
                && mConnection.isInsideDoubleQuoteOrAfterDigit();

        final boolean prosePunctuationSpace = (settingsValues.mAutospaceAfterPunctuation
                || SpaceState.PHANTOM == inputTransaction.getSpaceState())
                && (isInsideDoubleQuoteOrAfterDigit
                    || helium314.keyboard.latin.brain.BrContextPolicy.isUnambiguousProseSeparator(codePoint))
                && settingsValues.shouldInsertSpacesAutomatically()
                && settingsValues.mSpacingAndPunctuations.mCurrentLanguageHasSpaces
                && settingsValues.mInputAttributes.mBrContext.getField()
                    == helium314.keyboard.latin.brain.BrContextPolicy.Field.GENERAL
                && mLatinIME.mayUseTransientCorrectionMemory(settingsValues)
                && helium314.keyboard.latin.brain.BrContextPolicy.mayArmPunctuationSpace(
                        mConnection.getTextBeforeCursor(96, 0), codePoint, isInsideDoubleQuoteOrAfterDigit);

        final boolean needsPrecedingSpace;
        if (SpaceState.PHANTOM != inputTransaction.getSpaceState()) {
            needsPrecedingSpace = false;
        } else if (Constants.CODE_DOUBLE_QUOTE == codePoint) {
            // Double quotes behave like they are usually preceded by space iff we are
            // not inside a double quote or after a digit.
            needsPrecedingSpace = !isInsideDoubleQuoteOrAfterDigit;
        } else if (settingsValues.mSpacingAndPunctuations.isClusteringSymbol(codePoint)
                && settingsValues.mSpacingAndPunctuations.isClusteringSymbol(
                        mConnection.getCodePointBeforeCursor())) {
            needsPrecedingSpace = false;
        } else {
            needsPrecedingSpace = settingsValues.isUsuallyPrecededBySpace(codePoint)
                    || StringUtilsKt.isEmoji(codePoint);
        }

        if (needsPrecedingSpace) {
            insertAutomaticSpaceIfOptionsAndTextAllow(settingsValues);
        }

        if (tryPerformDoubleSpacePeriod(event, inputTransaction)) {
            mSpaceState = SpaceState.DOUBLE;
            inputTransaction.setRequiresUpdateSuggestions();
            StatsUtils.onDoubleSpacePeriod();
        } else if (swapWeakSpace && trySwapSwapperAndSpace(event, inputTransaction)) {
            mSpaceState = SpaceState.SWAP_PUNCTUATION;
            mSuggestionStripViewAccessor.setNeutralSuggestionStrip();
        } else if (Constants.CODE_SPACE == codePoint) {
            if (!mSuggestedWords.isPunctuationSuggestions()) {
                mSpaceState = SpaceState.WEAK;
            }

            startDoubleSpacePeriodCountdown(inputTransaction);
            if (wasComposingWord || mSuggestedWords.isEmpty()) {
                inputTransaction.setRequiresUpdateSuggestions();
            }

            if (!shouldAvoidSendingCode) {
                mConnection.commitCodePoint(codePoint);
            }
        } else {
            if (SpaceState.PHANTOM == inputTransaction.getSpaceState()
                    && ((prosePunctuationSpace && settingsValues.isUsuallyFollowedBySpace(codePoint))
                        || isInsideDoubleQuoteOrAfterDigit)) {
                // If we are in phantom space state, and the user presses a separator, we want
                // to
                // stay in phantom space state so that the next keypress has a chance to add the
                // space. For example, if I type "Good dat", pick "day" from the suggestion
                // strip
                // then insert a comma and go on to typing the next word, I want the space to be
                // inserted automatically before the next word, the same way it is when I don't
                // input the comma. Also when closing a quote the phantom state should be
                // preserved.
                // The case is a little different if the separator is a space stripper. Such a
                // separator does not normally need a space on the right (that's the difference
                // between swappers and strippers), so we should not stay in phantom space state
                // if
                // the separator is a stripper. Hence the additional test above.
                mSpaceState = SpaceState.PHANTOM;
            } else {
                // mSpaceState is still SpaceState.NONE, but some characters should typically
                // be followed by space. Set phantom space state for such characters if the user
                // enabled the setting and was not composing a word. The latter avoids setting
                // phantom space state when typing decimal numbers, with the drawback of not
                // setting phantom space state after ending a sentence with a non-word.
                // A double quote behaves like it's usually followed by space if we're inside
                // a double quote.
                if (prosePunctuationSpace && (settingsValues.isUsuallyFollowedBySpace(codePoint)
                        || isInsideDoubleQuoteOrAfterDigit)) {
                    mSpaceState = SpaceState.PHANTOM;
                }
            }

            enterInlineEmojiSearchIfNeeded(codePoint, settingsValues);

            mConnection.commitCodePoint(codePoint);

            if (isInlineEmojiSearchAction()) {
                inputTransaction.setRequiresUpdateSuggestions();
            } else {
                // Set punctuation right away. onUpdateSelection will fire but tests whether it
                // is
                // already displayed or not, so it's okay.
                mSuggestionStripViewAccessor.setNeutralSuggestionStrip();
            }
        }

        if(correctionCapture!=null && correctedWord!=null &&
                !correctionCapture.before.equals(correctedWord+correctionSeparator))
            finishContextEdit(correctionCapture,correctedWord+correctionSeparator,ContextEditKind.CORRECTION);
        inputTransaction.requireShiftUpdate(InputTransaction.SHIFT_UPDATE_NOW);
    }

    /**
     * Handle a press on the backspace key.
     * 
     * @param event            The event to handle.
     * @param inputTransaction The transaction in progress.
     */
    private void handleBackspaceEvent(final Event event, final InputTransaction inputTransaction,
            final String currentKeyboardScript) {
        mSpaceState = SpaceState.NONE;
        mDeleteCount++;

        // In many cases after backspace, we need to update the shift state. Normally we
        // need
        // to do this right away to avoid the shift state being out of date in case the
        // user types
        // backspace then some other character very fast. However, in the case of
        // backspace key
        // repeat, this can lead to flashiness when the cursor flies over positions
        // where the
        // shift state should be updated, so if this is a key repeat, we update after a
        // small delay.
        // Then again, even in the case of a key repeat, if the cursor is at start of
        // text, it
        // can't go any further back, so we can update right away even if it's a key
        // repeat.
        final int shiftUpdateKind = event.isKeyRepeat() && mConnection.getExpectedSelectionStart() > 0
                ? InputTransaction.SHIFT_UPDATE_LATER
                : InputTransaction.SHIFT_UPDATE_NOW;
        inputTransaction.requireShiftUpdate(shiftUpdateKind);

        if (mWordComposer.isCursorFrontOrMiddleOfComposingWord()) {
            // If we are in the middle of a recorrection, we need to commit the recorrection
            // first so that we can remove the character at the current cursor position.
            // We also need to unlearn the original word that is now being corrected.
            unlearnWord(mWordComposer.getTypedWord(), inputTransaction.getSettingsValues(),
                    Constants.EVENT_BACKSPACE);
            resetEntireInputState(mConnection.getExpectedSelectionStart(),
                    mConnection.getExpectedSelectionEnd(), true /* clearSuggestionStrip */);
            // When we exit this if-clause, mWordComposer.isComposingWord() will return
            // false.
        }
        if (mWordComposer.isComposingWord()) {
            if (mWordComposer.isBatchMode()) {
                final String rejectedSuggestion = mWordComposer.getTypedWord();
                if (mCurrentSwipeSkeleton != null && mayLearnSwipe(inputTransaction.getSettingsValues())) {
                    mRejectedSwipeSkeleton = mCurrentSwipeSkeleton;
                    mRejectedSwipeAt = SystemClock.uptimeMillis();
                }
                mCurrentSwipeSkeleton = null;
                mWordComposer.reset();
                mWordComposer.setRejectedBatchModeSuggestion(rejectedSuggestion);
                if (!TextUtils.isEmpty(rejectedSuggestion)) {
                    unlearnWord(rejectedSuggestion, inputTransaction.getSettingsValues(),
                            Constants.EVENT_REJECTION);
                }
                StatsUtils.onBackspaceWordDelete(rejectedSuggestion.length());
            } else {
                mWordComposer.applyProcessedEvent(event);
                StatsUtils.onBackspacePressed(1);
            }
            if (mWordComposer.isComposingWord()) {
                setComposingTextInternal(getTextWithUnderline(mWordComposer.getTypedWord()), 1);
            } else {
                mConnection.commitText("", 1);
            }
            updateInlineEmojiSearch();
            inputTransaction.setRequiresUpdateSuggestions();
        } else {
            if (mLastComposedWord.canRevertCommit()
                    && inputTransaction.getSettingsValues().mBackspaceRevertsAutocorrect) {
                final String lastComposedWord = mLastComposedWord.mTypedWord;
                if (revertCommit(inputTransaction)) {
                    StatsUtils.onRevertAutoCorrect();
                    StatsUtils.onWordCommitUserTyped(lastComposedWord, mWordComposer.isBatchMode());
                    // Normal backspace already refreshes suggestions on the mismatch path.
                    if (inputTransaction.getSettingsValues().needsToLookupSuggestions()
                            && inputTransaction.getSettingsValues().mSpacingAndPunctuations.mCurrentLanguageHasSpaces) {
                        restartSuggestionsOnWordTouchedByCursor(inputTransaction.getSettingsValues(),
                                currentKeyboardScript);
                    }
                    return;
                }
            }
            // todo: this is currently disabled, as it causes inconsistencies with
            // textInput, depending whether the end
            // is part of a word (where we start composing) or not (where we end in code
            // below)
            // see https://github.com/HeliBorg/HeliBoard/issues/1019
            // with better emoji detection on backspace (getFullEmojiAtEnd), this
            // functionality might not be necessary
            // -> enable again if there are issues, otherwise delete the code, together with
            // mEnteredText
            if (false && mEnteredText != null && mConnection.sameAsTextBeforeCursor(mEnteredText)) {
                // Cancel multi-character input: remove the text we just entered.
                // This is triggered on backspace after a key that inputs multiple characters,
                // like the smiley key or the .com key.
                mConnection.deleteTextBeforeCursor(mEnteredText.length());
                StatsUtils.onDeleteMultiCharInput(mEnteredText.length());
                mEnteredText = null;
                // If we have mEnteredText, then we know that mHasUncommittedTypedChars ==
                // false.
                // In addition we know that spaceState is false, and that we should not be
                // reverting any autocorrect at this point. So we can safely return.
                return;
            }
            if (SpaceState.DOUBLE == inputTransaction.getSpaceState()) {
                cancelDoubleSpacePeriodCountdown();
                if (mConnection.revertDoubleSpacePeriod(inputTransaction.getSettingsValues().mSpacingAndPunctuations)) {
                    // No need to reset mSpaceState, it has already be done (that's why we
                    // receive it as a parameter)
                    inputTransaction.setRequiresUpdateSuggestions();
                    mWordComposer.setCapitalizedModeAtStartComposingTime(WordComposer.CAPS_MODE_OFF);
                    StatsUtils.onRevertDoubleSpacePeriod();
                    return;
                }
            } else if (SpaceState.SWAP_PUNCTUATION == inputTransaction.getSpaceState()) {
                if (mConnection.revertSwapPunctuation()) {
                    StatsUtils.onRevertSwapPunctuation();
                    // Likewise
                    return;
                }
            }

            boolean hasUnlearnedWordBeingDeleted = false;

            // No cancelling of commit/double space/swap: we have a regular backspace.
            // We should backspace one char and restart suggestion if at the end of a word.
            if (mConnection.hasSelection()) {
                // If there is a selection, remove it.
                // We also need to unlearn the selected text.
                final CharSequence selection = mConnection.getSelectedText(0 /* 0 for no styles */);
                if (!TextUtils.isEmpty(selection)) {
                    unlearnWord(selection.toString(), inputTransaction.getSettingsValues(),
                            Constants.EVENT_BACKSPACE);
                    hasUnlearnedWordBeingDeleted = true;
                }
                final int numCharsDeleted = mConnection.getExpectedSelectionEnd()
                        - mConnection.getExpectedSelectionStart();
                mConnection.setSelection(mConnection.getExpectedSelectionEnd(),
                        mConnection.getExpectedSelectionEnd());
                mConnection.deleteTextBeforeCursor(numCharsDeleted);
                StatsUtils.onBackspaceSelectedText(numCharsDeleted);
            } else {
                // There is no selection, just delete one character.
                if (inputTransaction.getSettingsValues().mInputAttributes.isTypeNull()
                        || Constants.NOT_A_CURSOR_POSITION == mConnection.getExpectedSelectionEnd()) {
                    // There are three possible reasons to send a key event: either the field has
                    // type TYPE_NULL, in which case the keyboard should send events, or we are
                    // running in backward compatibility mode, or we don't know the cursor position.
                    // Before Jelly bean, the keyboard would simulate a hardware keyboard event on
                    // pressing enter or delete. This is bad for many reasons (there are race
                    // conditions with commits) but some applications are relying on this behavior
                    // so we continue to support it for older apps, so we retain this behavior if
                    // the app has target SDK < JellyBean.
                    // As for the case where we don't know the cursor position, it can happen
                    // because of bugs in the framework. But the framework should know, so the next
                    // best thing is to leave it to whatever it thinks is best.
                    sendDownUpKeyEvent(KeyEvent.KEYCODE_DEL);
                    int totalDeletedLength = 1;
                    if (mDeleteCount > Constants.DELETE_ACCELERATE_AT) {
                        // If this is an accelerated (i.e., double) deletion, then we need to
                        // consider unlearning here because we may have already reached
                        // the previous word, and will lose it after next deletion.
                        hasUnlearnedWordBeingDeleted |= unlearnWordBeingDeleted(
                                inputTransaction.getSettingsValues(), currentKeyboardScript);
                        sendDownUpKeyEvent(KeyEvent.KEYCODE_DEL);
                        totalDeletedLength++;
                    }
                    StatsUtils.onBackspacePressed(totalDeletedLength);
                } else {
                    final int codePointBeforeCursor = mConnection.getCodePointBeforeCursor();
                    if (codePointBeforeCursor == Constants.NOT_A_CODE) {
                        // HACK for backward compatibility with broken apps that haven't realized
                        // yet that hardware keyboards are not the only way of inputting text.
                        // Nothing to delete before the cursor. We should not do anything, but many
                        // broken apps expect something to happen in this case so that they can
                        // catch it and have their broken interface react. If you need the keyboard
                        // to do this, you're doing it wrong -- please fix your app.
                        // To make this more interesting, web browsers, and apps that are basically
                        // browsers under the hood, in too many cases don't understand
                        // "deleteSurroundingText".
                        // So we try to send a backspace keypress instead.
                        if ((getCurrentInputEditorInfo().inputType
                                & InputType.TYPE_MASK_VARIATION) == InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT)
                            sendDownUpKeyEvent(KeyEvent.KEYCODE_DEL);
                        else
                            mConnection.deleteTextBeforeCursor(1);
                        // TODO: Add a new StatsUtils method onBackspaceWhenNoText()
                        return;
                    }
                    int lengthToDelete = mConnection.getCharCountToDeleteBeforeCursor();
                    mConnection.deleteTextBeforeCursor(lengthToDelete);
                    int totalDeletedLength = lengthToDelete;
                    if (mDeleteCount > Constants.DELETE_ACCELERATE_AT) {
                        // If this is an accelerated (i.e., double) deletion, then we need to
                        // consider unlearning here because we may have already reached
                        // the previous word, and will lose it after next deletion.
                        hasUnlearnedWordBeingDeleted |= unlearnWordBeingDeleted(
                                inputTransaction.getSettingsValues(), currentKeyboardScript);
                        final int codePointBeforeCursorToDeleteAgain = mConnection.getCodePointBeforeCursor();
                        if (codePointBeforeCursorToDeleteAgain != Constants.NOT_A_CODE) {
                            int lengthToDeleteAgain = mConnection.getCharCountToDeleteBeforeCursor();
                            mConnection.deleteTextBeforeCursor(lengthToDeleteAgain);
                            totalDeletedLength += lengthToDeleteAgain;
                        }
                    }
                    StatsUtils.onBackspacePressed(totalDeletedLength);
                }
            }
            if (!hasUnlearnedWordBeingDeleted) {
                // Consider unlearning the word being deleted (if we have not done so already).
                unlearnWordBeingDeleted(
                        inputTransaction.getSettingsValues(), currentKeyboardScript);
            }
            if (mConnection.hasSlowInputConnection()) {
                mSuggestionStripViewAccessor.setNeutralSuggestionStrip();
            } else if (inputTransaction.getSettingsValues().needsToLookupSuggestions()
                    && inputTransaction.getSettingsValues().mSpacingAndPunctuations.mCurrentLanguageHasSpaces) {
                restartSuggestionsOnWordTouchedByCursor(inputTransaction.getSettingsValues(), currentKeyboardScript);
            }
        }
    }

    String getWordAtCursor(final SettingsValues settingsValues, final String currentKeyboardScript) {
        if (!mConnection.hasSelection()
                && settingsValues.needsToLookupSuggestions()
                && settingsValues.mSpacingAndPunctuations.mCurrentLanguageHasSpaces) {
            final TextRange range = mConnection.getWordRangeAtCursor(settingsValues.mSpacingAndPunctuations,
                    currentKeyboardScript);
            if (range != null) {
                return range.mWord.toString();
            }
        }
        return "";
    }

    boolean unlearnWordBeingDeleted(
            final SettingsValues settingsValues, final String currentKeyboardScript) {
        if (mConnection.hasSlowInputConnection()) {
            // TODO: Refactor unlearning so that it does not incur any extra calls
            // to the InputConnection. That way it can still be performed on a slow
            // InputConnection.
            Log.w(TAG, "Skipping unlearning due to slow InputConnection.");
            return false;
        }
        // If we just started backspacing to delete a previous word (but have not
        // entered the composing state yet), unlearn the word.
        // TODO: Consider tracking whether or not this word was typed by the user.
        if (!mConnection.isCursorFollowedByWordCharacter(settingsValues.mSpacingAndPunctuations)) {
            final String wordBeingDeleted = getWordAtCursor(settingsValues, currentKeyboardScript);
            if (!TextUtils.isEmpty(wordBeingDeleted)) {
                unlearnWord(wordBeingDeleted, settingsValues, Constants.EVENT_BACKSPACE);
                return true;
            }
        }
        return false;
    }

    void unlearnWord(final String word, final SettingsValues settingsValues, final int eventType) {
        final NgramContext ngramContext = mConnection
                .getNgramContextFromNthPreviousWord(settingsValues.mSpacingAndPunctuations, 2);
        unlearnWord(word, settingsValues, eventType, ngramContext);
    }

    private void unlearnWord(final String word, final SettingsValues settingsValues, final int eventType,
            @NonNull final NgramContext ngramContext) {
        final long timeStampInSeconds = TimeUnit.MILLISECONDS.toSeconds(System.currentTimeMillis());
        mDictionaryFacilitator.unlearnFromUserHistory(word, ngramContext, timeStampInSeconds, eventType);
        // The next-word cache is keyed only by context: a history rejection
        // otherwise leaves its old ranking (including empty results) alive.
        if (eventType != Constants.EVENT_BACKSPACE && eventType != Constants.EVENT_REJECTION
                && eventType != Constants.EVENT_REVERT && mSuggest != null) {
            mSuggest.clearNextWordSuggestionsCache();
        }
    }

    /**
     * Handle a press on the language switch key (the "globe key")
     */
    private void handleLanguageSwitchKey() {
        mLatinIME.switchToNextSubtype();
    }

    /**
     * Swap a space with a space-swapping punctuation sign.
     * <p>
     * This method will check that there are two characters before the cursor and
     * that the first
     * one is a space before it does the actual swapping.
     * 
     * @param event            The event to handle.
     * @param inputTransaction The transaction in progress.
     * @return true if the swap has been performed, false if it was prevented by
     *         preliminary checks.
     */
    private boolean trySwapSwapperAndSpace(final Event event,
            final InputTransaction inputTransaction) {
        final int codePointBeforeCursor = mConnection.getCodePointBeforeCursor();
        if (Constants.CODE_SPACE != codePointBeforeCursor) {
            return false;
        }
        mConnection.deleteTextBeforeCursor(1);
        final String text = event.getTextToCommit() + " ";
        mConnection.commitText(text, 1);
        inputTransaction.requireShiftUpdate(InputTransaction.SHIFT_UPDATE_NOW);
        return true;
    }

    /*
     * Strip a trailing space if necessary and returns whether it's a swap weak
     * space situation.
     * 
     * @param event The event to handle.
     * 
     * @param inputTransaction The transaction in progress.
     * 
     * @return whether we should swap the space instead of removing it.
     */
    private boolean tryStripSpaceAndReturnWhetherShouldSwapInstead(final Event event,
            final InputTransaction inputTransaction) {
        final int codePoint = event.getCodePoint();
        final boolean isFromSuggestionStrip = event.isSuggestionStripPress();
        if (Constants.CODE_ENTER == codePoint &&
                SpaceState.SWAP_PUNCTUATION == inputTransaction.getSpaceState()) {
            mConnection.removeTrailingSpace();
            return false;
        }
        if ((SpaceState.WEAK == inputTransaction.getSpaceState()
                || SpaceState.SWAP_PUNCTUATION == inputTransaction.getSpaceState())
                && isFromSuggestionStrip) {
            if (inputTransaction.getSettingsValues().isUsuallyPrecededBySpace(codePoint)) {
                return false;
            }
            if (inputTransaction.getSettingsValues().isUsuallyFollowedBySpace(codePoint)) {
                return true;
            }
            mConnection.removeTrailingSpace();
        }
        return false;
    }

    public void startDoubleSpacePeriodCountdown(final InputTransaction inputTransaction) {
        mDoubleSpacePeriodCountdownStart = inputTransaction.getTimestamp();
    }

    public void cancelDoubleSpacePeriodCountdown() {
        mDoubleSpacePeriodCountdownStart = 0;
    }

    public boolean isDoubleSpacePeriodCountdownActive(final InputTransaction inputTransaction) {
        return inputTransaction.getTimestamp()
                - mDoubleSpacePeriodCountdownStart < inputTransaction.getSettingsValues().mDoubleSpacePeriodTimeout;
    }

    /**
     * Apply the double-space-to-period transformation if applicable.
     * <p>
     * The double-space-to-period transformation means that we replace two spaces
     * with a
     * period-space sequence of characters. This typically happens when the user
     * presses space
     * twice in a row quickly.
     * This method will check that the double-space-to-period is active in settings,
     * that the
     * two spaces have been input close enough together, that the typed character is
     * a space
     * and that the previous character allows for the transformation to take place.
     * If all of
     * these conditions are fulfilled, this method applies the transformation and
     * returns true.
     * Otherwise, it does nothing and returns false.
     *
     * @param event            The event to handle.
     * @param inputTransaction The transaction in progress.
     * @return true if we applied the double-space-to-period transformation, false
     *         otherwise.
     */
    private boolean tryPerformDoubleSpacePeriod(final Event event,
            final InputTransaction inputTransaction) {
        // Check the setting, the typed character and the countdown. If any of the
        // conditions is
        // not fulfilled, return false.
        if (Constants.CODE_SPACE != event.getCodePoint()
                || !isDoubleSpacePeriodCountdownActive(inputTransaction)
                || !inputTransaction.getSettingsValues().mUseDoubleSpacePeriod
                || !inputTransaction.getSettingsValues().mInputAttributes.mShouldInsertSpacesAutomatically
                || inputTransaction.getSettingsValues().mInputAttributes.mIsPasswordField
                || inputTransaction.getSettingsValues().mInputAttributes.mBrContext.getField()
                    == helium314.keyboard.latin.brain.BrContextPolicy.Field.SEARCH
                || inputTransaction.getSettingsValues().mInputAttributes.mBrContext.getField()
                    == helium314.keyboard.latin.brain.BrContextPolicy.Field.COMBINED_ADDRESS_SEARCH
                || inputTransaction.getSettingsValues().mInputAttributes.mBrContext.getField()
                    == helium314.keyboard.latin.brain.BrContextPolicy.Field.AMBIGUOUS_URI
                || helium314.keyboard.latin.brain.BrContextPolicy.isLiteralContextSuffix(
                        mConnection.getTextBeforeCursor(96, 0))) {
            return false;
        }
        // We only do this when we see one space and an accepted code point before the
        // cursor.
        // The code point may be a surrogate pair but the space may not, so we need 3
        // chars.
        final CharSequence lastTwo = mConnection.getTextBeforeCursor(3, 0);
        if (null == lastTwo)
            return false;
        final int length = lastTwo.length();
        if (length < 2)
            return false;
        if (lastTwo.charAt(length - 1) != Constants.CODE_SPACE) {
            return false;
        }
        // We know there is a space in pos -1, and we have at least two chars. If we
        // have only two
        // chars, isSurrogatePairs can't return true as charAt(1) is a space, so this is
        // fine.
        final int firstCodePoint = Character.isSurrogatePair(lastTwo.charAt(0), lastTwo.charAt(1))
                ? Character.codePointAt(lastTwo, length - 3)
                : lastTwo.charAt(length - 2);
        if (canBeFollowedByDoubleSpacePeriod(firstCodePoint)) {
            cancelDoubleSpacePeriodCountdown();
            mConnection.deleteTextBeforeCursor(1);
            final String textToInsert = inputTransaction
                    .getSettingsValues().mSpacingAndPunctuations.mSentenceSeparatorAndSpace;
            mConnection.commitText(textToInsert, 1);
            inputTransaction.requireShiftUpdate(InputTransaction.SHIFT_UPDATE_NOW);
            inputTransaction.setRequiresUpdateSuggestions();
            return true;
        }
        return false;
    }

    /**
     * Returns whether this code point can be followed by the double-space-to-period
     * transformation.
     * <p>
     * See #maybeDoubleSpaceToPeriod for details.
     * Generally, most word characters can be followed by the double-space-to-period
     * transformation,
     * while most punctuation can't. Some punctuation however does allow for this to
     * take place
     * after them, like the closing parenthesis for example.
     *
     * @param codePoint the code point after which we may want to apply the
     *                  transformation
     * @return whether it's fine to apply the transformation after this code point.
     */
    private static boolean canBeFollowedByDoubleSpacePeriod(final int codePoint) {
        // TODO: This should probably be a blacklist rather than a whitelist.
        // TODO: This should probably be language-dependant...
        return Character.isLetterOrDigit(codePoint)
                || codePoint == Constants.CODE_SINGLE_QUOTE
                || codePoint == Constants.CODE_DOUBLE_QUOTE
                || codePoint == Constants.CODE_CLOSING_PARENTHESIS
                || codePoint == Constants.CODE_CLOSING_SQUARE_BRACKET
                || codePoint == Constants.CODE_CLOSING_CURLY_BRACKET
                || codePoint == Constants.CODE_CLOSING_ANGLE_BRACKET
                || codePoint == Constants.CODE_PLUS
                || codePoint == Constants.CODE_PERCENT
                || Character.getType(codePoint) == Character.OTHER_SYMBOL;
    }

    /**
     * Performs a recapitalization event.
     * 
     * @param settingsValues The current settings values.
     */
    private void performRecapitalization(final SettingsValues settingsValues) {
        if (!mConnection.hasSelection() || !mRecapitalizeStatus.isEnabled()) {
            return; // No selection or recapitalize is disabled for now
        }
        final int selectionStart = mConnection.getExpectedSelectionStart();
        final int selectionEnd = mConnection.getExpectedSelectionEnd();
        final int numCharsSelected = selectionEnd - selectionStart;
        if (numCharsSelected > Constants.MAX_CHARACTERS_FOR_RECAPITALIZATION) {
            // We bail out if we have too many characters for performance reasons. We don't
            // want
            // to suck possibly multiple-megabyte data.
            return;
        }
        // If we have a recapitalize in progress, use it; otherwise, start a new one.
        if (!mRecapitalizeStatus.isStarted()
                || !mRecapitalizeStatus.isSetAt(selectionStart, selectionEnd)) {
            final CharSequence selectedText = mConnection.getSelectedText(0 /* flags, 0 for no styles */);
            if (TextUtils.isEmpty(selectedText))
                return; // Race condition with the input connection
            mRecapitalizeStatus.start(selectedText.toString(), selectionStart, settingsValues.mLocale,
                    settingsValues.mSpacingAndPunctuations.mSortedWordSeparators);
        }
        mConnection.finishComposingText();
        mRecapitalizeStatus.rotate();
        mConnection.setSelection(selectionEnd, selectionEnd);
        mConnection.deleteTextBeforeCursor(numCharsSelected);
        final TextPlacement replacement = mRecapitalizeStatus.textReplacement();
        mConnection.commitText(replacement.text, 0);
        mConnection.setSelection(replacement.selectionStart, replacement.selectionEnd());
    }

    private void performAdditionToUserHistoryDictionary(final SettingsValues settingsValues,
            final String suggestion, @NonNull final NgramContext ngramContext) {
        performAdditionToUserHistoryDictionary(settingsValues, suggestion, ngramContext,
                true /* updateLanguageConfidence */);
    }

    private void performAdditionToUserHistoryDictionary(final SettingsValues settingsValues,
            final String suggestion, @NonNull final NgramContext ngramContext,
            final boolean updateLanguageConfidence) {
        performAdditionToUserHistoryDictionary(settingsValues, suggestion, ngramContext,
                updateLanguageConfidence, mWordComposer.wasAutoCapitalized() && !mWordComposer.isMostlyCaps());
    }

    private void performAdditionToUserHistoryDictionary(final SettingsValues settingsValues,
            final String suggestion, @NonNull final NgramContext ngramContext,
            final boolean updateLanguageConfidence, final boolean wasAutoCapitalized) {
        // If correction is not enabled, we don't add words to the user history
        // dictionary.
        // That's to avoid unintended additions in some sensitive fields, or fields that
        // expect to receive non-words.
        // mInputTypeNoAutoCorrect changed to !isSuggestionsEnabledPerUserSettings
        // because this was cancelling learning way too often
        if (!settingsValues.isSuggestionsEnabledPerUserSettings() || TextUtils.isEmpty(suggestion)
                || !settingsValues.mInputAttributes.mBrContext.getShouldLearnPersonalizedText())
            return;
        final String word = helium314.keyboard.latin.common.StringUtilsKt.stripTrailingSeparatorsAndConnectors(
                suggestion, settingsValues.mSpacingAndPunctuations);
        if (word.isEmpty() || !helium314.keyboard.latin.SmartCorrectionSafety.INSTANCE.permitsAutomaticReplacement(word)
                || !UpstreamTypingPolicy.mayLearnCapitalization(
                wasAutoCapitalized, ngramContext.isBeginningOfSentenceContext())) return;
        if (settingsValues.mIncognitoModeEnabled) {
            // Strict no-trace semantics: not even transient language-confidence
            // adaptation may leak back to the next non-private editor.
            return;
        }
        if (mConnection.hasSlowInputConnection()) {
            // Since we don't unlearn when the user backspaces on a slow InputConnection,
            // turn off learning to guard against adding typos that the user later deletes.
            Log.w(TAG, "Skipping learning due to slow InputConnection.");
            // Multilingual adaptation also requires actual user confirmation.
            if (updateLanguageConfidence)
                mDictionaryFacilitator.adjustConfidences(word, wasAutoCapitalized);
            return;
        }
        final int timeStampInSeconds = (int) TimeUnit.MILLISECONDS.toSeconds(System.currentTimeMillis());
        mDictionaryFacilitator.addToUserHistory(word, wasAutoCapitalized, ngramContext,
                timeStampInSeconds, settingsValues.mBlockPotentiallyOffensive,
                updateLanguageConfidence);
        // Invalidate at accepted word boundaries, never per-key. The next
        // post-Space query must see newly learned unigrams and bigrams.
        if (mSuggest != null) {
            mSuggest.clearNextWordSuggestionsCache();
        }
    }

    /** Revoke candidates without rewriting composing text owned by the host. */
    public void discardSuggestionCandidates() {
        invalidateSuggestionRequests();
        mSuggestedWords = SuggestedWords.getEmptyInstance();
        mWordComposer.setAutoCorrection(null);
        mIsAutoCorrectionIndicatorOn = false;
    }

    /** Verified unexpected host text growth is neither recorrection nor local learning. */
    public void onExternalTextUpdate(final int newSelStart, final int newSelEnd) {
        clearPendingWordChoice();
        clearVerifiedEdits();
        clearCorrectionRecall();
        clearTransientCorrectionMemory();
        resetComposingState(true);
        mWordBeingCorrectedByCursor = null;
        mEnteredText = null;
        mSpaceState = SpaceState.NONE;
        mConnection.resetCachesUponCursorMoveAndReturnSuccess(newSelStart, newSelEnd, false);
        mRecapitalizeStatus.enable();
        mRecapitalizeStatus.stop();
        discardSuggestionCandidates();
    }

    /** A read-only suggestion query may refer to text the host no longer marks
     * as composing. Keep its authority separate from the live composer. */
    private static final class RecoveredPrefix {
        final long generation, serial;
        final int cursor;
        final String word;
        final android.view.inputmethod.InputConnection connection;
        final SettingsValues settings;
        final java.util.Set<SuggestedWordInfo> choices =
                java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        RecoveredPrefix(long generation, long serial, int cursor, String word,
                android.view.inputmethod.InputConnection connection, SettingsValues settings) {
            this.generation = generation; this.serial = serial; this.cursor = cursor;
            this.word = word; this.connection = connection; this.settings = settings;
        }
    }
    private RecoveredPrefix mRecoveredPrefix;

    /** Read only on recovery and on delivery/tap. Reject incomplete boundaries,
     * structured spans and words extending beyond the caret. */
    private String readRecoverablePrefix(final SettingsValues values, final String script) {
        if (android.os.Build.VERSION.SDK_INT < 31 || values == null || !mLatinIME.mayUseContextualEditing()
                || mLatinIME.suppressWordSuggestions() || mInputLogicHandler.isInBatchInput()
                || !mConnection.isCursorPositionKnown() || mConnection.hasSelection()) return null;
        final int cursor = mConnection.getExpectedSelectionStart();
        final android.view.inputmethod.InputConnection ic = mLatinIME.getCurrentInputConnection();
        final long generation = mLatinIME.editorGeneration();
        if (ic == null || cursor < 1 || !absoluteRangeMatches(ic, cursor, cursor)) return null;
        try {
            final TextRange range = mConnection.getWordRangeAtCursor(values.mSpacingAndPunctuations, script);
            if (range == null || range.mHasUrlSpans || range.getNumberOfCharsInWordAfterCursor() != 0
                    || range.length() < 1 || range.length() >= 40) return null;
            final String word = range.mWord.toString();
            if (!isResumableWord(values, word) || cursor < word.length()) return null;
            if (!RecoveredPrefixPolicy.validToken(word)) return null;
            final CharSequence left = ic.getTextBeforeCursor(word.length() + 1, 0);
            if (!RecoveredPrefixPolicy.knownBoundary(word, left, cursor)) return null;
            final CharSequence right = ic.getTextAfterCursor(1, 0);
            if (right == null || (right.length() > 0 && !Character.isWhitespace(right.charAt(0)))) return null;
            if (ic != mLatinIME.getCurrentInputConnection() || generation != mLatinIME.editorGeneration()
                    || cursor != mConnection.getExpectedSelectionStart()
                    || cursor != mConnection.getExpectedSelectionEnd()) return null;
            return word;
        } catch (RuntimeException unavailable) { return null; }
    }

    private void requestRecoveredPrefix(final SettingsValues values) {
        final String script = KeyboardSwitcher.getInstance().getCurrentKeyboardScript();
        final String word = readRecoverablePrefix(values, script);
        if (word == null) {
            helium314.keyboard.latin.utils.PredictionTrace.stage(
                    helium314.keyboard.latin.utils.PredictionTrace.Stage.NO_DEMAND);
            return;
        }
        final long generation = mLatinIME.editorGeneration(), serial = mSuggestionRequestSerial;
        final int cursor = mConnection.getExpectedSelectionStart();
        final RecoveredPrefix receipt = new RecoveredPrefix(generation, serial, cursor, word,
                mLatinIME.getCurrentInputConnection(), values);
        final WordComposer snapshot = new WordComposer();
        final int[] points = StringUtils.toCodePointArray(word);
        snapshot.setComposingWord(points, mLatinIME.getCoordinatesForCurrentKeyboard(points));
        mPredictionRecovery.started(generation, serial);
        helium314.keyboard.latin.utils.PredictionTrace.started(generation, serial);
        mInputLogicHandler.getSuggestedWords(() -> getSuggestedWords(
                SuggestedWords.INPUT_STYLE_RECORRECTION, SuggestedWords.NOT_A_SEQUENCE_NUMBER,
                serial, false, snapshot, values, generation, words -> mLatinIME.mHandler.post(() -> {
                    mPredictionRecovery.completed(generation, serial);
                    if (generation != mLatinIME.editorGeneration() || serial != mSuggestionRequestSerial
                            || values != Settings.getValues() || receipt.connection != mLatinIME.getCurrentInputConnection()
                            || cursor != mConnection.getExpectedSelectionStart()
                            || cursor != mConnection.getExpectedSelectionEnd() || mWordComposer.isComposingWord()
                            || !word.equals(readRecoverablePrefix(values, script))
                            || !mLatinIME.canRefreshVisiblePredictions()) return;
                    final ArrayList<SuggestedWordInfo> candidates = new ArrayList<>();
                    SuggestedWordInfo typed = null;
                    boolean alternative = false;
                    for (int i = 0; i < words.size(); i++) {
                        final SuggestedWordInfo candidate = words.getInfo(i);
                        if (candidate.isEmoji() || candidate.isKindOf(SuggestedWordInfo.KIND_APP_DEFINED)
                                || candidate.isKindOf(SuggestedWordInfo.KIND_SHORTCUT)) continue;
                        final SuggestedWordInfo manual = new SuggestedWordInfo(candidate.mWord,
                                candidate.mPrevWordsContext, candidate.mScore, SuggestedWordInfo.KIND_RECOVERED_PREFIX,
                                candidate.mSourceDict, SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE);
                        candidates.add(manual);
                        receipt.choices.add(manual);
                        if (word.equals(manual.mWord)) typed = manual;
                        else alternative = true;
                    }
                    helium314.keyboard.latin.utils.PredictionTrace.finished(generation, serial,
                            alternative && typed != null ? helium314.keyboard.latin.utils.PredictionTrace.Stage.ALTERNATIVES
                            : helium314.keyboard.latin.utils.PredictionTrace.Stage.PREFIX_ONLY);
                    if (!alternative || typed == null) return;
                    final SuggestedWords manual = new SuggestedWords(candidates, null, typed, words.mTypedWordValid,
                            false, false, SuggestedWords.INPUT_STYLE_RECORRECTION, SuggestedWords.NOT_A_SEQUENCE_NUMBER);
                    mRecoveredPrefix = receipt;
                    mSuggestionStripViewAccessor.setSuggestions(manual);
                })));
    }

    private InputTransaction pickRecoveredPrefix(final SettingsValues values, final SuggestedWordInfo choice,
            final int shift, final String script) {
        final InputTransaction tx = new InputTransaction(values, Event.createSuggestionPickedEvent(choice),
                SystemClock.uptimeMillis(), mSpaceState, shift);
        final RecoveredPrefix r = mRecoveredPrefix;
        mRecoveredPrefix = null;
        if (r == null || !r.choices.contains(choice) || r.settings != values || values != Settings.getValues()
                || r.generation != mLatinIME.editorGeneration() || r.serial != mSuggestionRequestSerial
                || r.connection != mLatinIME.getCurrentInputConnection() || mWordComposer.isComposingWord()
                || r.cursor != mConnection.getExpectedSelectionStart()
                || !r.word.equals(readRecoverablePrefix(values, script))) return rejectRecoveredPrefix(tx, r);
        final int start = r.cursor - r.word.length();
        if (start < 0 || !absoluteRangeMatches(r.connection, r.cursor, r.cursor)) return rejectRecoveredPrefix(tx, r);
        ContextEditCapture undo = null;
        try {
            final CharSequence left = r.connection.getTextBeforeCursor(r.word.length() + EditorEditJournal.CONTEXT, 0);
            final CharSequence right = r.connection.getTextAfterCursor(EditorEditJournal.CONTEXT, 0);
            if (left != null && right != null && left.toString().endsWith(r.word)
                    && left.length() <= r.word.length() + EditorEditJournal.CONTEXT
                    && right.length() <= EditorEditJournal.CONTEXT) {
                undo = new ContextEditCapture(start, r.cursor, r.word,
                        left.subSequence(0, left.length() - r.word.length()).toString(),
                        right.toString(), r.generation, r.connection);
            }
        } catch (RuntimeException unavailable) { return rejectRecoveredPrefix(tx, r); }
        mConnection.beginBatchEdit();
        try {
            mConnection.finishComposingText();
            if (!mConnection.setSelection(start, r.cursor)) {
                if (r.connection == mLatinIME.getCurrentInputConnection()
                        && r.generation == mLatinIME.editorGeneration()) mConnection.setSelection(r.cursor, r.cursor);
                return rejectRecoveredPrefix(tx, r);
            }
            boolean confirmed;
            try {
                confirmed = r.connection == mLatinIME.getCurrentInputConnection()
                        && r.generation == mLatinIME.editorGeneration()
                        && TextUtils.equals(r.word, r.connection.getSelectedText(0))
                        && absoluteRangeMatches(r.connection, start, r.cursor)
                        && mLatinIME.mayUseContextualEditing();
            } catch (RuntimeException unavailable) { confirmed = false; }
            if (!confirmed) {
                if (r.connection == mLatinIME.getCurrentInputConnection()
                        && r.generation == mLatinIME.editorGeneration()) mConnection.setSelection(r.cursor, r.cursor);
                return rejectRecoveredPrefix(tx, r);
            }
            // One commit only. A missing or ambiguous acknowledgement is never retried.
            mConnection.commitText(choice.mWord, 1);
            tx.setDidAffectContents();
            if (undo != null) finishContextEdit(undo, choice.mWord, ContextEditKind.REPLACEMENT);
        } finally { mConnection.endBatchEdit(); }
        return tx;
    }

    private InputTransaction rejectRecoveredPrefix(InputTransaction tx, RecoveredPrefix receipt) {
        if (receipt != null && receipt.generation == mLatinIME.editorGeneration()
                && receipt.serial == mSuggestionRequestSerial) {
            mSuggestionStripViewAccessor.setSuggestions(SuggestedWords.getEmptyInstance());
            mLatinIME.requestVisiblePredictionRefresh();
        }
        return tx;
    }

    /** Called on the UI thread when any newer input invalidates pending decoder results. */
    public void invalidateSuggestionRequests() {
        mRecoveredPrefix = null;
        ++mSuggestionRequestSerial;
    }

    /** Called only after a complete board dictation has settled in this editor. */
    public void resumePredictionsAfterVerifiedDictation() {
        mIgnoreOldContextUntilWordCommit = false;
        discardSuggestionCandidates();
        mSuggest.clearNextWordSuggestionsCache();
        noteOrdinaryPredictionDemand();
    }

    public void noteOrdinaryPredictionDemand() {
        mPredictionRecovery.demand(mLatinIME.mHandler.editorGeneration());
    }

    public boolean hasCurrentOrdinaryPredictionRequest() {
        return mPredictionRecovery.hasCurrent(mLatinIME.mHandler.editorGeneration(), mSuggestionRequestSerial);
    }

    public boolean isSwipePredictionActive() { return mInputLogicHandler.isInBatchInput(); }

    private void recoverAbandonedPrediction(final long generation, final long serial) {
        final LatinIME.UIHandler handler = mLatinIME.mHandler;
        if (mPredictionRecovery.claimReplacement(generation, handler.editorGeneration(), serial,
                mSuggestionRequestSerial, handler.hasPendingUpdateSuggestions() || handler.hasPendingResumeSuggestions(),
                mLatinIME.canRefreshVisiblePredictions())) {
            helium314.keyboard.latin.utils.PredictionDiagnostics.delivery(helium314.keyboard.latin.utils.PredictionDiagnostics.Delivery.RECOVERY_REQUESTED);
            handler.postRecoveredSuggestionStrip(SuggestedWords.INPUT_STYLE_TYPING);
        }
    }

    /**
     * Never leave an eligible new prefix visually empty while the decoder runs.
     * Compatible native suggestions are provisional manual choices; otherwise
     * the user's typed text is a visible, disabled fallback, never an insertion.
     */
    public void showImmediateTypedWordIfNeeded(final SettingsValues settingsValues) {
        showImmediateTypedWordIfNeeded(settingsValues, false);
    }

    /** A held row has revoked its tags even when the typed prefix did not change. */
    public void showImmediateTypedWordIfNeeded(final SettingsValues settingsValues,
            final boolean refreshHeldFrame) {
        if (!settingsValues.needsToLookupSuggestions()
                || settingsValues.isApplicationSpecifiedCompletionsOn()
                || !mWordComposer.isComposingWord()
                || mInputLogicHandler.isInBatchInput() || isInlineEmojiSearchAction()) return;
        final String typed = mWordComposer.getTypedWord();
        if (typed.isEmpty()) return;
        // The editor has advanced: old candidates are no longer an honest
        // representation of its prefix. Immediately filter the existing native
        // list to the new prefix while the next dictionary query is in flight.
        // Only a genuinely new prefix needs a UI update.
        if (!refreshHeldFrame && mSuggestedWords.mInputStyle == SuggestedWords.INPUT_STYLE_TYPING
                && mSuggestedWords.mTypedWordInfo != null
                && typed.equals(mSuggestedWords.mTypedWordInfo.mWord)) return;
        mSuggestionStripViewAccessor.setSuggestions(SuggestionPrefixPreview.forTypedPrefix(
                mSuggestedWords, typed, BrrPersonalDictionary.isNoSuggestionWord(typed)));
    }

    private void publishTypedWordFallback(final String typed) {
        mSuggestionStripViewAccessor.setSuggestions(SuggestionPrefixPreview.forTypedPrefix(
                SuggestedWords.getEmptyInstance(), typed, true));
    }

    public void performUpdateSuggestionStripAsync(final SettingsValues settingsValues, final int inputStyle) {
        // A host search watcher can request predictions during an active swipe.
        if (mInputLogicHandler.isInBatchInput()) {
            helium314.keyboard.latin.utils.PredictionTrace.stage(helium314.keyboard.latin.utils.PredictionTrace.Stage.BATCH_ACTIVE);
            return;
        }
        if (mLatinIME.suppressWordSuggestions()) {
            helium314.keyboard.latin.utils.PredictionTrace.stage(helium314.keyboard.latin.utils.PredictionTrace.Stage.ORIGIN_SUPPRESSED);
            helium314.keyboard.latin.utils.PredictionDiagnostics.delivery(helium314.keyboard.latin.utils.PredictionDiagnostics.Delivery.SUPPRESSED);
            return;
        }
        long startTimeMillis = 0;
        if (DebugFlags.DEBUG_ENABLED) {
            startTimeMillis = SystemClock.elapsedRealtime();
            Log.d(TAG, "performUpdateSuggestionStripAsync()");
        }
        // Check if we have a suggestion engine attached.
        if (!settingsValues.needsToLookupSuggestions()) {
            helium314.keyboard.latin.utils.PredictionTrace.stage(helium314.keyboard.latin.utils.PredictionTrace.Stage.POLICY_OFF);
            helium314.keyboard.latin.utils.PredictionDiagnostics.delivery(helium314.keyboard.latin.utils.PredictionDiagnostics.Delivery.NOT_ELIGIBLE);
            if (mWordComposer.isComposingWord()) {
                Log.w(TAG, "Called updateSuggestionsOrPredictions but suggestions were not "
                        + "requested!");
            }
            // Clear the suggestions strip.
            mSuggestionStripViewAccessor.setSuggestions(SuggestedWords.getEmptyInstance());
            return;
        }

        if (!mWordComposer.isComposingWord()
                && mConnection.isCursorTouchingWord(settingsValues.mSpacingAndPunctuations, false)
                && (inputStyle == SuggestedWords.INPUT_STYLE_TYPING
                || inputStyle == SuggestedWords.INPUT_STYLE_RECORRECTION)) {
            requestRecoveredPrefix(settingsValues);
            if (mPredictionRecovery.hasCurrent(mLatinIME.editorGeneration(), mSuggestionRequestSerial)) return;
        }
        if (!mWordComposer.isComposingWord() && !settingsValues.mBigramPredictionEnabled) {
            helium314.keyboard.latin.utils.PredictionTrace.stage(helium314.keyboard.latin.utils.PredictionTrace.Stage.NO_DEMAND);
            mSuggestionStripViewAccessor.setNeutralSuggestionStrip();
            return;
        }

        helium314.keyboard.latin.utils.PredictionDiagnostics.delivery(helium314.keyboard.latin.utils.PredictionDiagnostics.Delivery.REQUESTED);
        helium314.keyboard.latin.utils.PredictionTrace.stage(helium314.keyboard.latin.utils.PredictionTrace.Stage.QUEUED);
        final long requestSerial = mSuggestionRequestSerial;
        final long editorGeneration = mLatinIME.mHandler.editorGeneration();
        final String expectedTypedWord = mWordComposer.getTypedWord();
        final int selectionStart = mConnection.getExpectedSelectionStart();
        final int selectionEnd = mConnection.getExpectedSelectionEnd();
        final WordComposer snapshot = mWordComposer.snapshotForSuggestions();
        mPredictionRecovery.started(editorGeneration, requestSerial);
        // Never block the IME's UI thread or silently discard a result after 40ms.
        // The callback runs on the existing decoder thread, then returns to UI.
        mInputLogicHandler.getSuggestedWords(() -> getSuggestedWords(
                inputStyle, SuggestedWords.NOT_A_SEQUENCE_NUMBER, requestSerial, false,
                snapshot, settingsValues, editorGeneration,
                suggestedWords -> mLatinIME.mHandler.post(() -> applySuggestionResultIfCurrent(
                        editorGeneration, requestSerial, expectedTypedWord,
                        selectionStart, selectionEnd, settingsValues, suggestedWords))));
        if (DebugFlags.DEBUG_ENABLED) {
            long runTimeMillis = SystemClock.elapsedRealtime() - startTimeMillis;
            Log.d(TAG, "performUpdateSuggestionStripAsync() : " + runTimeMillis + " ms to schedule");
        }
    }

    /**
     * Space/Return commits need the best correction known at that instant.
     * Preserve the old bounded wait only for this explicit commit boundary;
     * ordinary typed-letter updates never wait for dictionary work.
     */
    private void refreshPendingCorrectionBeforeCommit(final SettingsValues settingsValues) {
        if (mLatinIME.suppressWordSuggestions()
                || !settingsValues.needsToLookupSuggestions() || !mWordComposer.isComposingWord()) return;
        final String expectedTyped = mWordComposer.getTypedWord();
        final long requestSerial = mSuggestionRequestSerial;
        final long editorGeneration = mLatinIME.mHandler.editorGeneration();
        final int selectionStart = mConnection.getExpectedSelectionStart();
        final int selectionEnd = mConnection.getExpectedSelectionEnd();
        if (!mConnection.isCursorPositionKnown() || mConnection.hasSelection()) {
            publishTypedWordFallback(expectedTyped);
            return;
        }
        final WordComposer snapshot = mWordComposer.snapshotForSuggestions();
        // Commit lookup replaces pending ordinary work on the same worker.
        mPredictionRecovery.completed(editorGeneration, requestSerial);
        final AsyncResultHolder<SuggestedWords> holder = new AsyncResultHolder<>("SuggestCommit");
        mInputLogicHandler.getSuggestedWords(() -> getSuggestedWords(
                SuggestedWords.INPUT_STYLE_TYPING, SuggestedWords.NOT_A_SEQUENCE_NUMBER,
                requestSerial, true, snapshot, settingsValues, editorGeneration, holder::set));
        final SuggestedWords fresh = holder.get(null, Constants.GET_SUGGESTED_WORDS_TIMEOUT);
        if (fresh != null && fresh.size() > 1 && settingsValues == Settings.getValues()
                && SuggestionDeliveryPolicy.isCurrent(editorGeneration, mLatinIME.mHandler.editorGeneration(),
                        requestSerial, mSuggestionRequestSerial, expectedTyped, mWordComposer.getTypedWord(),
                        selectionStart, mConnection.getExpectedSelectionStart(),
                        selectionEnd, mConnection.getExpectedSelectionEnd())) {
            mSuggestionStripViewAccessor.setSuggestions(fresh);
        } else {
            // A slow decoder must not auto-commit an obsolete correction.
            publishTypedWordFallback(expectedTyped);
        }
    }

    /** UI-thread delivery: no stale words, auto-corrections, or taps across editors. */
    private void applySuggestionResultIfCurrent(final long editorGeneration,
            final long requestSerial, final String expectedTypedWord,
            final int expectedSelectionStart, final int expectedSelectionEnd,
            final SettingsValues expectedSettings, final SuggestedWords suggestedWords) {
        mPredictionRecovery.completed(editorGeneration, requestSerial);
        helium314.keyboard.latin.utils.PredictionTrace.stageFor(editorGeneration, helium314.keyboard.latin.utils.PredictionTrace.Stage.COMPUTED);
        helium314.keyboard.latin.utils.PredictionDiagnostics.delivery(helium314.keyboard.latin.utils.PredictionDiagnostics.Delivery.COMPUTED);
        if (expectedSettings != Settings.getValues()
                || !SuggestionDeliveryPolicy.isCurrent(editorGeneration, mLatinIME.mHandler.editorGeneration(),
                requestSerial, mSuggestionRequestSerial,
                expectedTypedWord, mWordComposer.getTypedWord(),
                expectedSelectionStart, mConnection.getExpectedSelectionStart(),
                expectedSelectionEnd, mConnection.getExpectedSelectionEnd())) {
            helium314.keyboard.latin.utils.PredictionTrace.finished(editorGeneration, requestSerial,
                    helium314.keyboard.latin.utils.PredictionTrace.Stage.STALE);
            helium314.keyboard.latin.utils.PredictionDiagnostics.delivery(helium314.keyboard.latin.utils.PredictionDiagnostics.Delivery.STALE);
            recoverAbandonedPrediction(editorGeneration, requestSerial);
            return;
        }
        final SettingsValues values = Settings.getValues();
        if (mLatinIME.suppressWordSuggestions()
                || values == null || !values.needsToLookupSuggestions()
                || values.isApplicationSpecifiedCompletionsOn()) {
            helium314.keyboard.latin.utils.PredictionDiagnostics.delivery(helium314.keyboard.latin.utils.PredictionDiagnostics.Delivery.SUPPRESSED);
            return;
        }
        boolean alternative = false;
        for (int i = 0; i < suggestedWords.size(); i++) {
            if (!suggestedWords.getInfo(i).mWord.equals(expectedTypedWord)) {
                alternative = true;
                break;
            }
        }
        helium314.keyboard.latin.utils.PredictionTrace.finished(editorGeneration, requestSerial, alternative
                ? helium314.keyboard.latin.utils.PredictionTrace.Stage.ALTERNATIVES
                : helium314.keyboard.latin.utils.PredictionTrace.Stage.PREFIX_ONLY);
        // Do not resurrect obsolete completions from a previous prefix when the
        // dictionary genuinely has no candidate. The typed-word fallback stays.
        helium314.keyboard.latin.utils.PredictionDiagnostics.delivery(suggestedWords.isEmpty()
                ? helium314.keyboard.latin.utils.PredictionDiagnostics.Delivery.EMPTY
                : helium314.keyboard.latin.utils.PredictionDiagnostics.Delivery.DELIVERED);
        if (suggestedWords.isEmpty() && !expectedTypedWord.isEmpty()) {
            recoverAbandonedPrediction(editorGeneration, requestSerial);
            return;
        }
        // Clipboard/OS accessory suggestions retain their established priority.
        if (!(suggestedWords.mInputStyle == SuggestedWords.INPUT_STYLE_BEGINNING_OF_SENTENCE_PREDICTION
                && mLatinIME.tryShowClipboardSuggestion())) {
            mSuggestionStripViewAccessor.setSuggestions(suggestedWords);
        }
        if (!suggestedWords.isEmpty() && values.isSuggestionsEnabledPerUserSettings()
                && isInlineEmojiSearchAction()) {
            mSuggestionStripViewAccessor.showSuggestionStrip();
        }
    }

    /**
     * Check if the cursor is touching a word. If so, restart suggestions on this
     * word, else
     * do nothing.
     *
     * @param settingsValues the current values of the settings.
     */
    public void restartSuggestionsOnWordTouchedByCursor(final SettingsValues settingsValues,
            // TODO: remove this argument, put it into settingsValues
            final String currentKeyboardScript) {
        if (mLatinIME.suppressWordSuggestions()) return;
        // HACK: We may want to special-case some apps that exhibit bad behavior in case
        // of
        // recorrection. This is a temporary, stopgap measure that will be removed
        // later.
        // TODO: remove this.
        if (!settingsValues.mSpacingAndPunctuations.mCurrentLanguageHasSpaces
                // If no suggestions are requested, don't try restarting suggestions.
                || !settingsValues.needsToLookupSuggestions()
                // If we are currently in a batch input, we must not resume suggestions, or the
                // result
                // of the batch input will replace the new composition. This may happen in the
                // corner case
                // that the app moves the cursor on its own accord during a batch input.
                || mInputLogicHandler.isInBatchInput()
                // If the cursor is not touching a word, or if there is a selection, return
                // right away.
                || mConnection.hasSelection()
                // If we don't know the cursor location, return.
                || mConnection.getExpectedSelectionStart() < 0) {
            mSuggestionStripViewAccessor.setNeutralSuggestionStrip();
            return;
        }

        updateInlineEmojiSearch();
        if (isInlineEmojiSearchAction()) {
            requestGuardedRecorrection();
            return;
        }

        if (!mConnection.isCursorTouchingWord(settingsValues.mSpacingAndPunctuations, true /* checkTextAfter */)) {
            // Show predictions.
            mWordComposer.setCapitalizedModeAtStartComposingTime(WordComposer.CAPS_MODE_OFF);
            mLatinIME.mHandler.postUpdateSuggestionStrip(SuggestedWords.INPUT_STYLE_RECORRECTION);
            // "unselect" the previous text
            mConnection.finishComposingText();
            return;
        }
        final TextRange range = mConnection.getWordRangeAtCursor(settingsValues.mSpacingAndPunctuations,
                currentKeyboardScript);
        if (null == range) {
            // No composing-region write when the host cannot return a range.
            mLatinIME.requestVisiblePredictionRefresh();
            return;
        }
        if (range.length() <= 0) {
            // Race condition, or touching a word in a non-supported script.
            mLatinIME.setNeutralSuggestionStrip();
            mConnection.finishComposingText();
            return;
        }
        // If for some strange reason (editor bug or so) we measure the text before the
        // cursor as
        // longer than what the entire text is supposed to be, the safe thing to do is
        // bail out.
        if (range.mHasUrlSpans)
            return;
        // If there are links, we don't resume suggestions. Making
        // edits to a linkified text through batch commands would ruin the URL spans,
        // and unless
        // we take very complicated steps to preserve the whole link, we can't do things
        // right so
        // we just do not resume because it's safer.
        if (!isResumableWord(settingsValues, range.mWord.toString())) {
            mSuggestionStripViewAccessor.setNeutralSuggestionStrip();
            // "unselect" the previous text
            mConnection.finishComposingText();
            return;
        }
        restartSuggestions(range);
    }

    private void restartSuggestions(final TextRange range) {
        final int numberOfCharsInWordBeforeCursor = range.getNumberOfCharsInWordBeforeCursor();
        final int expectedCursorPosition = mConnection.getExpectedSelectionStart();
        if (numberOfCharsInWordBeforeCursor > expectedCursorPosition)
            return;
        final ArrayList<SuggestedWordInfo> suggestions = new ArrayList<>();
        final String typedWordString = range.mWord.toString();
        final SuggestedWordInfo typedWordInfo = new SuggestedWordInfo(typedWordString,
                "" /* prevWordsContext */, SuggestedWords.MAX_SUGGESTIONS + 1,
                SuggestedWordInfo.KIND_TYPED, Dictionary.DICTIONARY_USER_TYPED,
                SuggestedWordInfo.NOT_AN_INDEX /* indexOfTouchPointOfSecondWord */,
                SuggestedWordInfo.NOT_A_CONFIDENCE /* autoCommitFirstWordConfidence */);
        suggestions.add(typedWordInfo);
        clearRecallDisplay();
        if (!mRecallMemory.isEmpty() && mLatinIME.mayUseTransientCorrectionMemory(Settings.getValues()) && !range.mHasUrlSpans) {
            final CorrectionSessionMemory.Receipt recall = mRecallMemory.find(
                    expectedCursorPosition-numberOfCharsInWordBeforeCursor,
                    expectedCursorPosition+range.getNumberOfCharsInWordAfterCursor(), range.mWord,
                    SystemClock.elapsedRealtime(),mLatinIME.editorGeneration(),mLatinIME.getCurrentInputConnection());
            if (recall != null) {
                mRecallDisplayed = recall;
                for (final String choice : recall.choices()) {
                    if (recall.isSwipe() && !mDictionaryFacilitator.allowsContextPrediction(choice)) continue;
                    final SuggestedWordInfo candidate = new SuggestedWordInfo(choice,"",SuggestedWords.MAX_SUGGESTIONS,
                            SuggestedWordInfo.KIND_SESSION_RECALL,Dictionary.DICTIONARY_RESUMED,
                            SuggestedWordInfo.NOT_AN_INDEX,SuggestedWordInfo.NOT_A_CONFIDENCE);
                    if (mRecallCandidate == null) mRecallCandidate = candidate;
                    mRecallCandidates.add(candidate);
                    suggestions.add(candidate);
                }
                if (mRecallCandidate == null) mRecallDisplayed = null;
            }
        }
        int i = 0;
        for (final SuggestionSpan span : range.getSuggestionSpansAtWord()) {
            for (final String s : span.getSuggestions()) {
                ++i;
                if (!TextUtils.equals(s, typedWordString)
                        && (mRecallDisplayed == null || !mRecallDisplayed.accepts(s))) {
                    suggestions.add(new SuggestedWordInfo(s,
                            "" /* prevWordsContext */, SuggestedWords.MAX_SUGGESTIONS - i,
                            SuggestedWordInfo.KIND_RESUMED, Dictionary.DICTIONARY_RESUMED,
                            SuggestedWordInfo.NOT_AN_INDEX /* indexOfTouchPointOfSecondWord */,
                            SuggestedWordInfo.NOT_A_CONFIDENCE
                    /* autoCommitFirstWordConfidence */));
                }
            }
        }
        final int[] codePoints = StringUtils.toCodePointArray(typedWordString);
        mWordComposer.setComposingWord(codePoints, mLatinIME.getCoordinatesForCurrentKeyboard(codePoints));
        mWordComposer.setCursorPositionWithinWord(typedWordString.codePointCount(0, numberOfCharsInWordBeforeCursor));
        mConnection.setComposingRegion(expectedCursorPosition - numberOfCharsInWordBeforeCursor,
                expectedCursorPosition + range.getNumberOfCharsInWordAfterCursor());
        // Keep composition/cursor semantics, but do not launch a separate recorrection
        // lookup for every deleted prefix; the editor-scoped settle will request the latest.
        if (mLatinIME.isBackspaceSuggestionHoldActive()) return;
        if (suggestions.size() <= 1) {
            // If there weren't any suggestion spans on this word, suggestions#size() will
            // be 1
            // if shouldIncludeResumedWordInSuggestions is true, 0 otherwise. In this case,
            // we
            // have no useful suggestions, so we will try to compute some for it instead.
            requestGuardedRecorrection();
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
            guardedRecorrectionCallback().onGetSuggestedWords(suggestedWords);
        }
    }

    private void requestGuardedRecorrection() {
        final OnGetSuggestedWordsCallback callback = guardedRecorrectionCallback();
        final long serial = mSuggestionRequestSerial;
        final long generation = mLatinIME.mHandler.editorGeneration();
        final WordComposer snapshot = mWordComposer.snapshotForSuggestions();
        final SettingsValues values = Settings.getValues();
        mInputLogicHandler.getSuggestedWords(() -> getSuggestedWords(SuggestedWords.INPUT_STYLE_TYPING,
                SuggestedWords.NOT_A_SEQUENCE_NUMBER, serial, false, snapshot, values, generation, callback));
    }

    private OnGetSuggestedWordsCallback guardedRecorrectionCallback() {
        invalidateSuggestionRequests();
        final long generation = mLatinIME.mHandler.editorGeneration();
        final long serial = mSuggestionRequestSerial;
        mPredictionRecovery.demand(generation);
        mPredictionRecovery.started(generation, serial);
        final String expected = mWordComposer.getTypedWord();
        final int start = mConnection.getExpectedSelectionStart();
        final int end = mConnection.getExpectedSelectionEnd();
        final SettingsValues expectedSettings = Settings.getValues();
        return words -> mLatinIME.mHandler.post(() -> {
            mPredictionRecovery.completed(generation, serial);
            if (expectedSettings != Settings.getValues() || !SuggestionDeliveryPolicy.isCurrent(generation, mLatinIME.mHandler.editorGeneration(),
                    serial, mSuggestionRequestSerial, expected, mWordComposer.getTypedWord(),
                    start, mConnection.getExpectedSelectionStart(), end, mConnection.getExpectedSelectionEnd())) {
                helium314.keyboard.latin.utils.PredictionDiagnostics.delivery(helium314.keyboard.latin.utils.PredictionDiagnostics.Delivery.STALE);
                recoverAbandonedPrediction(generation, serial);
                return;
            }
            final SettingsValues current = Settings.getValues();
            if (mLatinIME.suppressWordSuggestions() || current == null || !current.needsToLookupSuggestions()
                    || current.isApplicationSpecifiedCompletionsOn()) return;
            mIsAutoCorrectionIndicatorOn = false;
            if (words.isEmpty() && !expected.isEmpty()) {
                recoverAbandonedPrediction(generation, serial);
                return;
            }
            mSuggestionStripViewAccessor.setSuggestions(words);
        });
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
        clearAdaptiveTouchProof();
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
        final Runnable recordPersonalSubmission = actionId == EditorInfo.IME_ACTION_PREVIOUS
                ? null : mLatinIME.capturePersonalFieldSubmission();
        if (mConnection.performEditorAction(actionId) && recordPersonalSubmission != null) {
            recordPersonalSubmission.run();
        }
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
        if (helium314.keyboard.latin.BuildConfig.DEBUG)
            Log.i("GestureFixture", "tail delivered=" + !TextUtils.isEmpty(batchInputText));
        if (helium314.keyboard.latin.utils.SwipeTestSession.isKeyboardRecording())
            helium314.keyboard.latin.utils.SwipeTestSession.keyboardEvent("tail_editor_result", "has_candidate=" + !TextUtils.isEmpty(batchInputText));
        if (TextUtils.isEmpty(batchInputText)) {
            return;
        }
        mConnection.beginBatchEdit();
        if (SpaceState.PHANTOM == mSpaceState) {
            insertAutomaticSpaceIfOptionsAndTextAllow(settingsValues);
            mSpaceState = SpaceState.NONE;
        }
        // Filter/live-search hosts may discard composing spans on every query refresh.
        // Use a single ordinary commit when their metadata explicitly requests literal search.
        final boolean directSearch = settingsValues.mInputAttributes.mBrContext.getShouldCommitSwipeDirectly();
        if (directSearch) {
            resetComposingState(true);
            mConnection.commitText(batchInputText, 1);
        } else {
            enterInlineEmojiSearchIfNeeded(batchInputText.codePointAt(0), settingsValues);
            mWordComposer.setBatchInputWord(batchInputText);
            setComposingTextInternal(batchInputText, 1);
        }
        mConnection.endBatchEdit();
        if (directSearch) {
            // The word is already committed; do not leave replaceable composing candidates.
            mSuggestionStripViewAccessor.setNeutralSuggestionStrip();
        }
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
        if (mLatinIME.suppressWordSuggestions()) discardSuggestionCandidates();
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
            rejectRepeatedCorrection = mCorrectionRejection.matchesIfEligible(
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
        String learningSkeleton = null;
        if (mRejectedSwipeSkeleton != null && !mWordComposer.isBatchMode()
                && SystemClock.uptimeMillis() >= mRejectedSwipeAt
                && SystemClock.uptimeMillis() - mRejectedSwipeAt <= 20_000L
                && (commitType == LastComposedWord.COMMIT_TYPE_MANUAL_PICK
                    || chosenWord.equals(mWordComposer.getTypedWord()))) {
            learningSkeleton = mRejectedSwipeSkeleton;
        } else if (mWordComposer.isBatchMode() && commitType == LastComposedWord.COMMIT_TYPE_MANUAL_PICK
                && !chosenWord.equalsIgnoreCase(mWordComposer.getTypedWord())) {
            learningSkeleton = mCurrentSwipeSkeleton;
        }
        mRejectedSwipeSkeleton = null;
        mCurrentSwipeSkeleton = null;
        final TouchChoice touchChoice = mStagedTouchChoice;
        mStagedTouchChoice = null;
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
        final boolean learnChoice = learningAllowed(settingsValues)
                && (commitType == LastComposedWord.COMMIT_TYPE_MANUAL_PICK
                    || chosenWord.equals(mWordComposer.getTypedWord()));
        final ContextEditCapture learningCapture = learnChoice
                ? captureWordReplacement(chosenWord, "", true) : null;
        final boolean wasAutoCapitalizedForLearning =
                mWordComposer.wasAutoCapitalized() && !mWordComposer.isMostlyCaps();
        // Snapshot only actual, eligible swipe alternatives before committing the winner.
        final java.util.ArrayList<String> swipeAlternatives = new java.util.ArrayList<>(3);
        if (mWordComposer.isBatchMode() && commitType != LastComposedWord.COMMIT_TYPE_MANUAL_PICK
                && mLatinIME.mayUseTransientCorrectionMemory(settingsValues)
                && !mConnection.hasSlowInputConnection()) {
            for (int i = 0; i < mSuggestedWords.size() && swipeAlternatives.size() < 3; i++) {
                final SuggestedWordInfo candidate = mSuggestedWords.getInfo(i);
                if ((candidate.isKindOf(SuggestedWordInfo.KIND_CORRECTION)
                        || candidate.isKindOf(SuggestedWordInfo.KIND_PREDICTION))
                        && CorrectionSessionMemory.isWord(candidate.mWord)
                        && !chosenWord.equalsIgnoreCase(candidate.mWord)
                        && mDictionaryFacilitator.allowsContextPrediction(candidate.mWord)
                        && !swipeAlternatives.contains(candidate.mWord)) swipeAlternatives.add(candidate.mWord);
            }
        }
        mConnection.commitText(chosenWordWithSuggestions, 1);
        if (!swipeAlternatives.isEmpty()) {
            try {
                final android.view.inputmethod.InputConnection ic = mLatinIME.getCurrentInputConnection();
                final int end = mConnection.getExpectedSelectionEnd();
                if (ic != null && end >= chosenWord.length()
                        && end == mConnection.getExpectedSelectionStart()
                        && TextUtils.equals(chosenWord, ic.getTextBeforeCursor(chosenWord.length(), 0))
                        && mLatinIME.mayUseTransientCorrectionMemory(settingsValues)
                        && mRecallMemory.rememberSwipe(chosenWord, swipeAlternatives, end - chosenWord.length(),
                                SystemClock.elapsedRealtime(), mLatinIME.editorGeneration(), ic)) {
                    scheduleRecallExpiry(SystemClock.elapsedRealtime());
                }
            } catch (RuntimeException ignored) { /* no receipt for an uncertain host */ }
        }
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
        // Credit only a verified surviving choice after the next forward edit.
        mPendingWordChoice = learningCapture == null ? null : new PendingWordChoice(
                learningCapture, chosenWord, learningSkeleton, ngramContext, updateLanguageConfidence,
                wasAutoCapitalizedForLearning, touchChoice, SystemClock.elapsedRealtime());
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
        getSuggestedWords(inputStyle, sequenceNumber, requestSerial, forCommit, null,
                Settings.getValues(), mLatinIME.mHandler.editorGeneration(), callback);
    }

    private void getSuggestedWords(final int inputStyle, final int sequenceNumber,
            final long requestSerial, final boolean forCommit, final WordComposer snapshot,
            final SettingsValues settingsValues, final long generation, final OnGetSuggestedWordsCallback callback) {
        // Skip obsolete queued word work before accessing composing/context state.
        // Gesture batches retain their native sequence/cancellation rules.
        if (!forCommit && inputStyle != SuggestedWords.INPUT_STYLE_UPDATE_BATCH
                && inputStyle != SuggestedWords.INPUT_STYLE_TAIL_BATCH
                && requestSerial != mSuggestionRequestSerial) {
            callback.onGetSuggestedWords(SuggestedWords.getEmptyInstance());
            return;
        }
        if (snapshot != null && (generation != mLatinIME.mHandler.editorGeneration()
                || settingsValues != Settings.getValues() || requestSerial != mSuggestionRequestSerial)) {
            callback.onGetSuggestedWords(SuggestedWords.getEmptyInstance());
            return;
        }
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
        final WordComposer queryComposer = snapshot == null ? mWordComposer : snapshot;
        try {
            queryComposer.adviseCapitalizedModeBeforeFetchingSuggestions(
                    getActualCapsMode(settingsValues, KeyboardSwitcher.getInstance().getKeyboardShiftMode()));
            final NgramContext context = getNgramContextFromNthPreviousWordForSuggestion(
                    settingsValues.mSpacingAndPunctuations, queryComposer.isComposingWord() ? 2 : 1);
            if (snapshot != null && (generation != mLatinIME.mHandler.editorGeneration()
                    || settingsValues != Settings.getValues() || requestSerial != mSuggestionRequestSerial)) {
                callback.onGetSuggestedWords(SuggestedWords.getEmptyInstance());
                return;
            }
            final SuggestedWords suggestedWords = mSuggest.getSuggestedWords(queryComposer,
                    context, keyboard, settingsValues.mSettingsValuesForSuggestion,
                    settingsValues.mAutoCorrectEnabled && (snapshot == null ||
                            (mConnection.isCursorPositionKnown() && !mConnection.hasSelection())),
                    inputStyle, sequenceNumber, requestSerial, mSuggestionRequestSerialSupplier, forCommit, generation);
            if (helium314.keyboard.latin.BuildConfig.DEBUG && inputStyle == SuggestedWords.INPUT_STYLE_TAIL_BATCH)
                Log.i("GestureFixture", "tail candidates=" + suggestedWords.size());
            callback.onGetSuggestedWords(suggestedWords);
        } catch (Exception e) {
            if (helium314.keyboard.latin.BuildConfig.DEBUG && inputStyle == SuggestedWords.INPUT_STYLE_TAIL_BATCH) {
                StackTraceElement[] frames = e.getStackTrace();
                Log.i("GestureFixture", "tail error=" + e.getClass().getSimpleName()
                        + (frames.length == 0 ? "" : " at " + frames[0].getClassName()
                        + "." + frames[0].getMethodName() + ":" + frames[0].getLineNumber()));
            }
            // No exception message or editor payload in prediction diagnostics.
            helium314.keyboard.latin.utils.PredictionTrace.failed(generation, requestSerial);
            helium314.keyboard.latin.utils.PredictionDiagnostics.delivery(helium314.keyboard.latin.utils.PredictionDiagnostics.Delivery.QUERY_FAILED);
            Log.w(TAG, "Suggestion query failed");
            callback.onGetSuggestedWords(SuggestedWords.getEmptyInstance());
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
