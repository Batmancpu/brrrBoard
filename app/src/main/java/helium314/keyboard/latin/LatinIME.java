Warning: truncated output (original token count: 46377)
Total output lines: 3701

/*
 * Copyright (C) 2008 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package helium314.keyboard.latin;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ClipDescription;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Region;
import android.inputmethodservice.InputMethodService;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Debug;
import android.os.Message;
import android.os.PowerManager;
import android.os.Process;
import android.os.Trace;
import android.os.UserManager;
import android.util.PrintWriterPrinter;
import android.util.Printer;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.CompletionInfo;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InlineSuggestion;
import android.view.inputmethod.InlineSuggestionsRequest;
import android.view.inputmethod.InlineSuggestionsResponse;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputContentInfo;
import android.view.inputmethod.InputMethodSubtype;

import helium314.keyboard.accessibility.AccessibilityUtils;
import helium314.keyboard.compat.ConfigurationCompatKt;
import helium314.keyboard.compat.EditorInfoCompatUtils;
import helium314.keyboard.compat.ImeCompat;
import helium314.keyboard.event.HapticEvent;
import helium314.keyboard.keyboard.KeyboardActionListener;
import helium314.keyboard.keyboard.KeyboardActionListenerImpl;
import helium314.keyboard.keyboard.emoji.EmojiPalettesView;
import helium314.keyboard.latin.brain.BrContextLmExperiment;
import helium314.keyboard.latin.brain.BrOfflineContext;
import helium314.keyboard.latin.brain.BrSuggestionBrain;
import helium314.keyboard.keyboard.internal.KeyboardIconsSet;
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode;
import helium314.keyboard.latin.common.InsetsOutlineProvider;
import helium314.keyboard.dictionarypack.DictionaryPackConstants;
import helium314.keyboard.event.Event;
import helium314.keyboard.event.InputTransaction;
import helium314.keyboard.keyboard.Keyboard;
import helium314.keyboard.keyboard.KeyboardId;
import helium314.keyboard.keyboard.KeyboardLayoutSet;
import helium314.keyboard.keyboard.KeyboardSwitcher;
import helium314.keyboard.keyboard.KlipyPalettesView;
import helium314.keyboard.keyboard.MainKeyboardView;
import helium314.keyboard.keyboard.clipboard.ClipboardHistoryView;
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo;
import helium314.keyboard.latin.common.ColorType;
import helium314.keyboard.latin.common.Constants;
import helium314.keyboard.latin.common.CoordinateUtils;
import helium314.keyboard.latin.common.InputPointers;
import helium314.keyboard.latin.common.ViewOutlineProviderUtilsKt;
import helium314.keyboard.latin.define.DebugFlags;
import helium314.keyboard.latin.inputlogic.InputLogic;
import helium314.keyboard.latin.personalization.PersonalizationHelper;
import helium314.keyboard.latin.settings.Settings;
import helium314.keyboard.latin.settings.SettingsValues;
import helium314.keyboard.latin.settings.Defaults;
import helium314.keyboard.latin.settings.SecureAppsPolicy;
import helium314.keyboard.latin.settings.SecureAppTemporaryOptOut;
import helium314.keyboard.latin.suggestions.SuggestionStripView;
import helium314.keyboard.latin.suggestions.AccessoryPriorityPolicy;
import helium314.keyboard.latin.suggestions.SuggestionStripViewAccessor;
import helium314.keyboard.latin.suggestions.ChatGptVoiceSuggestionStability;
import helium314.keyboard.latin.touchinputconsumer.GestureConsumer;
import helium314.keyboard.latin.utils.ColorUtilKt;
import helium314.keyboard.latin.utils.FoldableUtils;
import helium314.keyboard.latin.utils.InlineAutofillUtils;
import helium314.keyboard.latin.utils.InputMethodPickerKt;
import helium314.keyboard.latin.utils.JniUtils;
import helium314.keyboard.latin.utils.KtxKt;
import helium314.keyboard.latin.utils.LeakGuardHandlerWrapper;
import helium314.keyboard.latin.utils.Log;
import helium314.keyboard.latin.utils.RecapitalizeMode;
import helium314.keyboard.latin.utils.StatsUtils;
import helium314.keyboard.latin.utils.StatsUtilsManager;
import helium314.keyboard.latin.utils.SubtypeLocaleUtils;
import helium314.keyboard.latin.utils.SubtypeSettings;
import helium314.keyboard.latin.utils.SubtypeState;
import helium314.keyboard.latin.utils.ToolbarMode;
import helium314.keyboard.settings.SettingsActivity2;
import kotlin.Unit;

import java.io.FileDescriptor;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.core.content.ContextCompat;
import androidx.core.view.inputmethod.EditorInfoCompat;
import androidx.core.view.inputmethod.InputConnectionCompat;
import androidx.core.view.inputmethod.InputContentInfoCompat;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.LifecycleRegistry;
import androidx.lifecycle.ViewModelStore;
import androidx.lifecycle.ViewModelStoreOwner;
import androidx.lifecycle.ViewTreeLifecycleOwner;
import androidx.lifecycle.ViewTreeViewModelStoreOwner;
import androidx.savedstate.SavedStateRegistry;
import androidx.savedstate.SavedStateRegistryController;
import androidx.savedstate.SavedStateRegistryOwner;
import androidx.savedstate.ViewTreeSavedStateRegistryOwner;

/**
 * Input method implementation for Qwerty'ish keyboard.
 */
public class LatinIME extends InputMethodService implements
        SuggestionStripView.Listener, SuggestionStripViewAccessor,
        DictionaryFacilitator.DictionaryInitializationListener,
        LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    static final String TAG = LatinIME.class.getSimpleName();
    private static final boolean TRACE = false;

    private static LatinIME sInstance;

    private final LifecycleRegistry mLifecycleRegistry = new LifecycleRegistry(this);
    private final SavedStateRegistryController mSavedStateRegistryController = SavedStateRegistryController.create(this);
    private final ViewModelStore mViewModelStore = new ViewModelStore();

    @NonNull
    @Override
    public Lifecycle getLifecycle() {
        return mLifecycleRegistry;
    }

    @NonNull
    @Override
    public SavedStateRegistry getSavedStateRegistry() {
        return mSavedStateRegistryController.getSavedStateRegistry();
    }

    @NonNull
    @Override
    public ViewModelStore getViewModelStore() {
        return mViewModelStore;
    }

    @Nullable
    public static LatinIME getInstance() {
        return sInstance;
    }

    private static final int EXTENDED_TOUCHABLE_REGION_HEIGHT = 100;
    private static final int PERIOD_FOR_AUDIO_AND_HAPTIC_FEEDBACK_IN_KEY_REPEAT = 2;
    private static final int PENDING_IMS_CALLBACK_DURATION_MILLIS = 800;
    static final long DELAY_WAIT_FOR_DICTIONARY_LOAD_MILLIS = TimeUnit.SECONDS.toMillis(2);
    static final long DELAY_DEALLOCATE_MEMORY_MILLIS = TimeUnit.SECONDS.toMillis(10);

    /**
     * The name of the scheme used by the Package Manager to warn of a new package
     * installation,
     * replacement or removal.
     */
    private static final String SCHEME_PACKAGE = "package";

    final Settings mSettings;
    public final KeyboardActionListener mKeyboardActionListener;
    private int mOriginalNavBarColor = 0;
    private int mOriginalNavBarFlags = 0;

    // UIHandler is needed when creating InputLogic
    public final UIHandler mHandler = new UIHandler(this);
    // The old NLNet research collector is retired. GestureConsumer remains the
    // local swipe recognizer and keeps the same production dictionary instance.
    private final DictionaryFacilitator mDictionaryFacilitator =
            DictionaryFacilitatorProvider.getDictionaryFacilitator(false);
    final InputLogic mInputLogic = new InputLogic(this, this, mDictionaryFacilitator);

    // TODO: Move these {@link View}s to {@link KeyboardSwitcher}.
    private View mInputView;
    private final InlineDictation mInlineDictation = new InlineDictation(this);
    private final OfflineBoardDictation mOfflineDictation = new OfflineBoardDictation(this);
    private InsetsOutlineProvider mInsetsUpdater;
    private SuggestionStripView mSuggestionStripView;
    private boolean mInlineProviderViewActive;
    private long mInlineRenderGeneration;
    // Only a synchronous first-frame placeholder, never an input/correction source.
    private boolean mStartupSuggestionSeedVisible;
    // A transient visual hold, not a candidate cache or a valid tap target.
    private Runnable mPendingEmptyPredictionClear;
    private final BackspaceSuggestionHold mBackspaceSuggestionHold = new BackspaceSuggestionHold();
    private final Runnable mSettleBackspaceSuggestions = this::settleBackspaceSuggestions;
    private final Runnable mExpireBackspaceFrame = this::expireBackspaceFrame;
    private SuggestedWords mPendingChatGptVoiceSuggestions;
    private final Runnable mFlushChatGptVoiceSuggestions = new Runnable() {
        @Override public void run() {
            final long remaining = ChatGptVoiceSuggestionStability.remainingHoldMs(
                    android.os.SystemClock.uptimeMillis());
            if (remaining > 0L) {
                mHandler.postDelayed(this, remaining);
                return;
            }
            final SuggestedWords pending = mPendingChatGptVoiceSuggestions;
            mPendingChatGptVoiceSuggestions = null;
            if (pending != null) setSuggestions(pending);
        }
    };
    private long mEditorFocusEpoch;
    private long mVaultSelectionEpoch;
    private long mVaultUidEditorEpoch = -1;
    private int mVaultCheckedUid = -1;
    private boolean mVaultUidVerified;
    public long getVaultSelectionEpoch() { return mVaultSelectionEpoch; }
    private long mInlineRequestEpoch = -1;

    private RichInputMethodManager mRichImm;
    final KeyboardSwitcher mKeyboardSwitcher;
    private final SubtypeState mSubtypeState = new SubtypeState((InputMethodSubtype subtype) -> {
        switchToSubtype(subtype);
        return Unit.INSTANCE;
    });
    private final StatsUtilsManager mStatsUtilsManager;
    // Working variable for {@link #startShowingInputView()} and
    // {@link #onEvaluateInputViewShown()}.
    private boolean mIsExecutingStartShowingInputView;
    private boolean mIsDestroyed = false;

    // Used for re-initialize keyboard layout after onConfigurationChange.
    @Nullable
    private Context mDisplayContext;

    // Object for reacting to adding/removing a dictionary pack.
    private final BroadcastReceiver mDictionaryPackInstallReceiver = new DictionaryPackInstallBroadcastReceiver(this);

    private final BroadcastReceiver mDictionaryDumpBroadcastReceiver = new DictionaryDumpBroadcastReceiver(this);

    FoldableUtils.FoldableObserver foldableObserver;

    final static class RestartAfterDeviceUnlockReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            final String action = intent.getAction();
            // Restart the keyboard if credential encrypted storage is unlocked. This
            // reloads the
            // dictionary and other data from credential-encrypted storage (with the
            // onCreate()
            // method).
            if (Intent.ACTION_USER_UNLOCKED.equals(action)) {
                final int myPid = Process.myPid();
                Log.i(TAG, "Killing my process: pid=" + myPid);
                Process.killProcess(myPid);
            } else {
                Log.e(TAG, "Unexpected intent " + intent);
            }
        }
    }

    final RestartAfterDeviceUnlockReceiver mRestartAfterDeviceUnlockReceiver = new RestartAfterDeviceUnlockReceiver();

    private AlertDialog mOptionsDialog;

    private final boolean mIsHardwareAcceleratedDrawingEnabled;

    private GestureConsumer mGestureConsumer = GestureConsumer.NULL_GESTURE_CONSUMER;

    private final ClipboardHistoryManager mClipboardHistoryManager = new ClipboardHistoryManager(this);
    private final TextToolsController mTextTools = new TextToolsController(this);
    public void requestContextualTextActions() { mTextTools.request(); }

    public void clearVerifiedEditAccessory() {
        if (mSuggestionStripView == null) return;
        mSuggestionStripView.clearEditorAccessoryIfLabel(R.string.board_context_undo);
        mSuggestionStripView.clearEditorAccessoryIfLabel(R.string.board_context_redo);
    }

    public void showVerifiedEditAccessory(final boolean redo) {
        if (mSuggestionStripView == null || mInlineProviderViewActive || !isInputViewShown()
                || !mayUseTransientCorrectionMemory(mSettings.getCurrent())) return;
        final long epoch = editorGeneration();
        final android.view.inputmethod.InputConnection ic = getCurrentInputConnection();
        mSuggestionStripView.showEditorAccessory(redo ? R.drawable.ic_redo : R.drawable.ic_undo,
                redo ? R.string.board_context_redo : R.string.board_context_undo, () -> {
                    if (epoch != editorGeneration() || ic != getCurrentInputConnection()
                            || !isInputViewShown() || mInlineProviderViewActive
                            || !mayUseTransientCorrectionMemory(mSettings.getCurrent())) return;
                    final InputTransaction tx = mInputLogic.contextualVerifiedEdit(redo,
                            mKeyboardSwitcher.getKeyboardShiftMode());
                    if (tx != null) updateStateAfterInputTransaction(tx);
                });
    }

    /** Voice failure occupies the same strip slot, never the footer or an extra button. */
    public void clearVoiceRetryAccessory() {
        if (mSuggestionStripView == null) return;
        mSuggestionStripView.clearEditorAccessoryIfLabel(R.string.board_context_voice_retry);
        mSuggestionStripView.clearEditorAccessoryIfLabel(R.string.board_context_voice_reinsert);
    }

    public void showVoiceRetryAccessory(final String recoverableText) {
        if (mSuggestionStripView == null || mInlineProviderViewActive || !isInputViewShown()
                || !mayUseTransientCorrectionMemory(mSettings.getCurrent())) return;
        final long epoch = editorGeneration();
        final android.view.inputmethod.InputConnection ic = getCurrentInputConnection();
        final int start = mInputLogic.mConnection.getExpectedSelectionStart();
        final int end = mInputLogic.mConnection.getExpectedSelectionEnd();
        if (start < 0 || start != end) return;
        // Keep only the repository ID in the callback, not a second transcript.
        long recoveredId = -1;
        if (recoverableText != null && !recoverableText.isEmpty()) {
            mClipboardHistoryManager.rememberFinalVoiceTranscript(recoverableText);
            final java.util.List<helium314.keyboard.latin.voice.RecoveredTranscript> items =
                    mClipboardHistoryManager.getRecoveredTranscripts();
            if (!items.isEmpty() && items.get(0).getText().equals(recoverableText))
                recoveredId = items.get(0).getId();
        }
        final long id = recoveredId;
        mSuggestionStripView.showEditorAccessory(R.drawable.ic_board_context_voice_retry,
                id >= 0 ? R.string.board_context_voice_reinsert : R.string.board_context_voice_retry, () -> {
                    if (epoch != editorGeneration() || ic != getCurrentInputConnection() ||
                            !isInputViewShown() || mInlineProviderViewActive ||
                            !mayUseTransientCorrectionMemory(mSettings.getCurrent()) ||
                            mInputLogic.mConnection.getExpectedSelectionStart() != start ||
                            mInputLogic.mConnection.getExpectedSelectionEnd() != end) return;
                    if (id >= 0) {
                        final helium314.keyboard.latin.voice.RecoveredTranscript item =
                                mClipboardHistoryManager.getRecoveredTranscript(id);
                        if (item != null) insertRecoveredVoiceText(item.getText());
                    } else {
                        mOfflineDictation.start(mInputView, false);
                    }
                });
    }

    private void updateSelectionToolsAccessory(final int start, final int end) {
        if (mSuggestionStripView == null) return;
        mSuggestionStripView.clearEditorAccessoryIfLabel(R.string.board_context_edit_selection);
        clearVoiceRetryAccessory();
        if (start < 0 || end <= start || end - start > 2048 || mInlineProviderViewActive
                || !isInputViewShown() || !mayUseTransientCorrectionMemory(mSettings.getCurrent())) return;
        final long epoch = editorGeneration();
        final android.view.inputmethod.InputConnection ic = getCurrentInputConnection();
        mSuggestionStripView.showEditorAccessory(R.drawable.ic_board_context_clean,
                R.string.board_context_edit_selection, () -> {
                    if (epoch == editorGeneration() && ic == getCurrentInputConnection()
                            && isInputViewShown() && !mInlineProviderViewActive
                            && mayUseTransientCorrectionMemory(mSettings.getCurrent())
                            && mInputLogic.mConnection.getExpectedSelectionStart() == start
                            && mInputLogic.mConnection.getExpectedSelectionEnd() == end) mTextTools.request();
                });
    }
    private final EditorSessionGeneration mEditorSessionGeneration = new EditorSessionGeneration();

    public static final class UIHandler extends LeakGuardHandlerWrapper<LatinIME> {
        private static final int MSG_UPDATE_SHIFT_STATE = 0;
        private static final int MSG_PENDING_IMS_CALLBACK = 1;
        private static final int MSG_UPDATE_SUGGESTION_STRIP = 2;
        private static final int MSG_SHOW_GESTURE_PREVIEW_AND_SET_SUGGESTIONS = 3;
        private static final int MSG_RESUME_SUGGESTIONS = 4;
        private static final int MSG_REOPEN_DICTIONARIES = 5;
        private static final int MSG_UPDATE_TAIL_BATCH_INPUT_COMPLETED = 6;
        private static final int MSG_RESET_CACHES = 7;
        private static final int MSG_WAIT_FOR_DICTIONARY_LOAD = 8;
        private static final int MSG_DEALLOCATE_MEMORY = 9;
        private static final int MSG_SWITCH_LANGUAGE_AUTOMATICALLY = 10;
        // Update this when adding new messages
        private static final int MSG_LAST = MSG_SWITCH_LANGUAGE_AUTOMATICALLY;

        private static final int ARG1_NOT_GESTURE_INPUT = 0;
        private static final int ARG1_DISMISS_GESTURE_FLOATING_PREVIEW_TEXT = 1;
        private static final int ARG1_SHOW_GESTURE_FLOATING_PREVIEW_TEXT = 2;
        private static final int ARG2_UNUSED = 0;
        private static final int ARG1_TRUE = 1;

        private int mDelayInMillisecondsToUpdateSuggestions;
        private int mDelayInMillisecondsToUpdateShiftState;

        public UIHandler(@NonNull final LatinIME ownerInstance) {
            super(ownerInstance);
        }

        public void onCreate() {
            final LatinIME latinIme = getOwnerInstance();
            if (latinIme == null) {
                return;
            }
            final Resources res = latinIme.getResources();
            mDelayInMillisecondsToUpdateSuggestions = res.getInteger(
                    R.integer.config_delay_in_milliseconds_to_update_suggestions);
            mDelayInMillisecondsToUpdateShiftState = res.getInteger(
                    R.integer.config_delay_in_milliseconds_to_update_shift_state);
        }

        @Override
        public void handleMessage(@NonNull final Message msg) {
            final LatinIME latinIme = getOwnerInstance();
            if (latinIme == null) {
                return;
            }
            switch (msg.what) {
                case MSG_UPDATE_SUGGESTION_STRIP:
                    cancelUpdateSuggestionStrip();
                    if (!(msg.obj instanceof Long)
                            || !latinIme.mEditorSessionGeneration.accepts((Long) msg.obj)) break;
                    latinIme.mInputLogic.performUpdateSuggestionStripAsync(
                            latinIme.mSettings.getCurrent(), msg.arg1 /* inputStyle */);
                    break;
                case MSG_UPDATE_SHIFT_STATE:
                    latinIme.mKeyboardSwitcher.requestUpdatingShiftState(latinIme.getCurrentAutoCapsState(),
                            latinIme.getCurrentRecapitalizeState());
                    break;
                case MSG_SHOW_GESTURE_PREVIEW_AND_SET_SUGGESTIONS:
                    if (msg.arg1 == ARG1_NOT_GESTURE_INPUT) {
                        final SuggestedWords suggestedWords = (SuggestedWords) msg.obj;
                        latinIme.setSuggestedWords(suggestedWords);
                    } else {
                        latinIme.showGesturePreviewAndSetSuggestions((SuggestedWords) msg.obj,
                                msg.arg1 == ARG1_DISMISS_GESTURE_FLOATING_PREVIEW_TEXT);
                    }
                    break;
                case MSG_RESUME_SUGGESTIONS:
                    if (!(msg.obj instanceof Long)
                            || !latinIme.mEditorSessionGeneration.accepts((Long) msg.obj)) break;
                    latinIme.mInputLogic.restartSuggestionsOnWordTouchedByCursor(
                            latinIme.mSettings.getCurrent(),
                            latinIme.mKeyboardSwitcher.getCurrentKeyboardScript());
                    break;
                case MSG_REOPEN_DICTIONARIES:
                    // We need to re-evaluate the currently composing word in case the script has
                    // changed.
                    postWaitForDictionaryLoad();
                    latinIme.resetDictionaryFacilitatorIfNecessary();
                    break;
                case MSG_UPDATE_TAIL_BATCH_INPUT_COMPLETED:
                    final SuggestedWords suggestedWords = (SuggestedWords) msg.obj;
                    latinIme.mInputLogic.onUpdateTailBatchInputCompleted(
                            latinIme.mSettings.getCurrent(),
                            suggestedWords, latinIme.mKeyboardSwitcher);
                    latinIme.onTailBatchInputResultShown(suggestedWords);
                    break;
                case MSG_RESET_CACHES:
                    final SettingsValues settingsValues = latinIme.mSettings.getCurrent();
                    if (latinIme.mInputLogic.retryResetCachesAndReturnSuccess(
                            msg.arg1 == ARG1_TRUE /* tryResumeSuggestions */,
                            msg.arg2 /* remainingTries */, this /* handler */)) {
                        // If we were able to reset the caches, then we can reload the keyboard.
                        // Otherwise, we'll do it when we can.
                        latinIme.mKeyboardSwitcher.reloadMainKeyboard();
                    }
                    break;
                case MSG_WAIT_FOR_DICTIONARY_LOAD:
                    if (msg.obj instanceof Long
                            && latinIme.mEditorSessionGeneration.accepts((Long) msg.obj)) {
                        // No editor content or package identity enters diagnostics.
                        Log.i(TAG, "Timeout waiting for dictionary load");
                    }
                    break;
                case MSG_DEALLOCATE_MEMORY:
                    latinIme.deallocateMemory();
                    break;
                case MSG_SWITCH_LANGUAGE_AUTOMATICALLY:
                    latinIme.switchToSubtype((InputMethodSubtype) msg.obj);
                    break;
            }
        }

        public void postUpdateSuggestionStrip(final int inputStyle) {
            final LatinIME ime = getOwnerInstance();
            if (ime == null) return;
            ime.mInputLogic.invalidateSuggestionRequests();
            if (ime.isBackspaceSuggestionHoldActive()) return;
            if (inputStyle == SuggestedWords.INPUT_STYLE_TYPING) {
                ime.mInputLogic.showImmediateTypedWordIfNeeded(ime.mSettings.getCurrent(),
                        ime.mSuggestionStripView != null && ime.mSuggestionStripView.hasHeldBackspaceFrame());
            }
            removeMessages(MSG_UPDATE_SUGGESTION_STRIP);
            // The frame already contains a synchronous prefix-filtered preview.
            // Request the actual dictionary candidates immediately for typing;
            // retain the normal coalescing delay for other update styles.
            sendMessageDelayed(obtainMessage(MSG_UPDATE_SUGGESTION_STRIP, inputStyle,
                    0 /* ignored */, ime.mEditorSessionGeneration.current()),
                    inputStyle == SuggestedWords.INPUT_STYLE_TYPING
                            ? 0 : mDelayInMillisecondsToUpdateSuggestions);
        }

        public void postReopenDictionaries() {
            sendMessage(obtainMessage(MSG_REOPEN_DICTIONARIES));
        }

        public void postResumeSuggestions(final boolean shouldDelay) {
            final LatinIME latinIme = getOwnerInstance();
            if (latinIme == null) {
                return;
            }
            if (!latinIme.mSettings.getCurrent().needsToLookupSuggestions()) {
                return;
            }
            removeMessages(MSG_RESUME_SUGGESTIONS);
            final int message = MSG_RESUME_SUGGESTIONS;
            if (shouldDelay) {
                sendMessageDelayed(obtainMessage(message, latinIme.mEditorSessionGeneration.current()),
                        mDelayInMillisecondsToUpdateSuggestions);
            } else {
                sendMessage(obtainMessage(message, latinIme.mEditorSessionGeneration.current()));
            }
        }

        public long editorGeneration() {
            final LatinIME ime = getOwnerInstance();
            return ime == null ? -1L : ime.mEditorSessionGeneration.current();
        }

        public void postResetCaches(final boolean tryResumeSuggestions, final int remainingTries) {
            removeMessages(MSG_RESET_CACHES);
            sendMessageDelayed(obtainMessage(MSG_RESET_CACHES, tryResumeSuggestions ? 1 : 0,
                    remainingTries, null), 50); // 50ms debounce delay
        }

        public void postWaitForDictionaryLoad() {
            final LatinIME ime = getOwnerInstance();
            if (ime == null) return;
            removeMessages(MSG_WAIT_FOR_DICTIONARY_LOAD);
            sendMessageDelayed(obtainMessage(MSG_WAIT_FOR_DICTIONARY_LOAD,
                    ime.mEditorSessionGeneration.current()), DELAY_WAIT_FOR_DICTIONARY_LOAD_MILLIS);
        }

        public void cancelWaitForDictionaryLoad() {
            removeMessages(MSG_WAIT_FOR_DICTIONARY_LOAD);
        }

        public boolean hasPendingWaitForDictionaryLoad() {
            return hasMessages(MSG_WAIT_FOR_DICTIONARY_LOAD);
        }

        public void cancelUpdateSuggestionStrip() {
            removeMessages(MSG_UPDATE_SUGGESTION_STRIP);
            final LatinIME ime = getOwnerInstance();
            if (ime != null && ime.mInputLogic != null) {
                ime.mInputLogic.invalidateSuggestionRequests();
            }
        }

        public void cancelResumeSuggestions() {
            removeMessages(MSG_RESUME_SUGGESTIONS);
        }

        public boolean hasPendingUpdateSuggestions() {
            return hasMessages(MSG_UPDATE_SUGGESTION_STRIP);
        }

        public boolean hasPendingResumeSuggestions() {
            return hasMessages(MSG_RESUME_SUGGESTIONS);
        }

        public boolean hasPendingReopenDictionaries() {
            return hasMessages(MSG_REOPEN_DICTIONARIES);
        }

        public void postUpdateShiftState() {
            removeMessages(MSG_UPDATE_SHIFT_STATE);
            sendMessageDelayed(obtainMessage(MSG_UPDATE_SHIFT_STATE),
                    mDelayInMillisecondsToUpdateShiftState);
        }

        public void postDeallocateMemory() {
            sendMessageDelayed(obtainMessage(MSG_DEALLOCATE_MEMORY),
                    DELAY_DEALLOCATE_MEMORY_MILLIS);
        }

        public void cancelDeallocateMemory() {
            removeMessages(MSG_DEALLOCATE_MEMORY);
        }

        public boolean hasPendingDeallocateMemory() {
            return hasMessages(MSG_DEALLOCATE_MEMORY);
        }

        public void removeAllMessages() {
            for (int i = 0; i <= MSG_LAST; ++i) {
                removeMessages(i);
            }
        }

        public void showGesturePreviewAndSetSuggestions(final SuggestedWords suggestedWords,
                final boolean dismissGestureFloatingPreviewText) {
            removeMessages(MSG_SHOW_GESTURE_PREVIEW_AND_SET_SUGGESTIONS);
            final int arg1 = dismissGestureFloatingPreviewText
                    ? ARG1_DISMISS_GESTURE_FLOATING_PREVIEW_TEXT
                    : ARG1_SHOW_GESTURE_FLOATING_PREVIEW_TEXT;
            obtainMessage(MSG_SHOW_GESTURE_PREVIEW_AND_SET_SUGGESTIONS, arg1,
                    ARG2_UNUSED, suggestedWords).sendToTarget();
        }

        public void setSuggestions(final SuggestedWords suggestedWords) {
            removeMessages(MSG_SHOW_GESTURE_PREVIEW_AND_SET_SUGGESTIONS);
            obtainMessage(MSG_SHOW_GESTURE_PREVIEW_AND_SET_SUGGESTIONS,
                    ARG1_NOT_GESTURE_INPUT, ARG2_UNUSED, suggestedWords).sendToTarget();
        }

        public void showTailBatchInputResult(final SuggestedWords suggestedWords) {
            obtainMessage(MSG_UPDATE_TAIL_BATCH_INPUT_COMPLETED, suggestedWords).sendToTarget();
        }

        public void postSwitchLanguage(final InputMethodSubtype subtype) {
            obtainMessage(MSG_SWITCH_LANGUAGE_AUTOMATICALLY, subtype).sendToTarget();
        }

        // Working variables for the following methods.
        private boolean mIsOrientationChanging;
        private boolean mPendingSuccessiveImsCallback;
        private boolean mHasPendingStartInput;
        private boolean mHasPendingFinishInputView;
        private boolean mHasPendingFinishInput;
        private EditorInfo mAppliedEditorInfo;

        public void startOrientationChanging() {
            removeMessages(MSG_PENDING_IMS_CALLBACK);
            resetPendingImsCallback();
            mIsOrientationChanging = true;
            final LatinIME latinIme = getOwnerInstance();
            if (latinIme == null) {
                return;
            }
            if (latinIme.isInputViewShown()) {
                latinIme.mKeyboardSwitcher.saveKeyboardState();
            }
        }

        private void resetPendingImsCallback() {
            mHasPendingFinishInputView = false;
            mHasPendingFinishInput = false;
            mHasPendingStartInput = false;
        }

        private void executePendingImsCallback(final LatinIME latinIme, final EditorInfo editorInfo,
                boolean restarting) {
            if (mHasPendingFinishInputView) {
                latinIme.onFinishInputViewInternal(mHasPendingFinishInput);
            }
            if (mHasPendingFinishInput) {
                latinIme.onFinishInputInternal();
            }
            if (mHasPendingStartInput) {
                latinIme.onStartInputInternal(editorInfo, restarting);
            }
            resetPendingImsCallback();
        }

        public void onStartInput(final EditorInfo editorInfo, final boolean restarting) {
            if (hasMessages(MSG_PENDING_IMS_CALLBACK)) {
                // Typically this is the second onStartInput after orientation changed.
                mHasPendingStartInput = true;
            } else {
                if (mIsOrientationChanging && restarting) {
                    // This is the first onStartInput after orientation changed.
                    mIsOrientationChanging = false;
                    mPendingSuccessiveImsCallback = true;
                }
                final LatinIME latinIme = getOwnerInstance();
                if (latinIme != null) {
                    executePendingImsCallback(latinIme, editorInfo, restarting);
                    latinIme.onStartInputInternal(editorInfo, restarting);
                }
            }
        }

        public void onStartInputView(final EditorInfo editorInfo, final boolean restarting) {
            if (hasMessages(MSG_PENDING_IMS_CALLBACK)
                    && KeyboardId.equivalentEditorInfoForKeyboard(editorInfo, mAppliedEditorInfo)) {
                // Typically this is the second onStartInputView after orientation changed.
                resetPendingImsCallback();
            } else {
                if (mPendingSuccessiveImsCallback) {
                    // This is the first onStartInputView after orientation changed.
                    mPendingSuccessiveImsCallback = false;
                    resetPendingImsCallback();
                    sendMessageDelayed(obtainMessage(MSG_PENDING_IMS_CALLBACK),
                            PENDING_IMS_CALLBACK_DURATION_MILLIS);
                }
                final LatinIME latinIme = getOwnerInstance();
                if (latinIme != null) {
                    executePendingImsCallback(latinIme, editorInfo, restarting);
                    latinIme.onStartInputViewInternal(editorInfo, restarting);
                    mAppliedEditorInfo = editorInfo;
                }
                cancelDeallocateMemory();
            }
        }

        public void onFinishInputView(final boolean finishingInput) {
            if (hasMessages(MSG_PENDING_IMS_CALLBACK)) {
                // Typically this is the first onFinishInputView after orientation changed.
                mHasPendingFinishInputView = true;
            } else {
                final LatinIME latinIme = getOwnerInstance();
                if (latinIme != null) {
                    latinIme.onFinishInputViewInternal(finishingInput);
                    mAppliedEditorInfo = null;
                }
                if (!hasPendingDeallocateMemory()) {
                    postDeallocateMemory();
                }
            }
        }

        public void onFinishInput() {
            if (hasMessages(MSG_PENDING_IMS_CALLBACK)) {
                // Typically this is the first onFinishInput after orientation changed.
                mHasPendingFinishInput = true;
            } else {
                final LatinIME latinIme = getOwnerInstance();
                if (latinIme != null) {
                    executePendingImsCallback(latinIme, null, false);
                    latinIme.onFinishInputInternal();
                }
            }
        }
    }

    // Loading the native library eagerly to avoid unexpected UnsatisfiedLinkError
    // at the initial
    // JNI call as much as possible.
    static {
        JniUtils.loadNativeLibrary();
    }

    public LatinIME() {
        super();
        mSettings = Settings.getInstance();
        mKeyboardSwitcher = KeyboardSwitcher.getInstance();
        mStatsUtilsManager = StatsUtilsManager.getInstance();
        mKeyboardActionListener = new KeyboardActionListenerImpl(this, mInputLogic);
        mIsHardwareAcceleratedDrawingEnabled = this.enableHardwareAcceleration();
        Log.i(TAG, "Hardware accelerated drawing: " + mIsHardwareAcceleratedDrawingEnabled);
    }

    private static final long FROSTED_LIVE_REDRAW_THROTTLE_MS = 32L;
    private static final long FROSTED_HARD_RESET_DEBOUNCE_MS = 120L;
    private final android.os.Handler mFrostedPrefsHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean mFrostedLiveRedrawScheduled;
    private boolean mFrostedLiveRedrawDirty;
    private long mLastFrostedLiveRedrawUptimeMs;
    private final Runnable mApplyLiveFrostedRedraw = new Runnable() {
        @Override
        public void run() {
            mFrostedLiveRedrawScheduled = false;
            mLastFrostedLiveRedrawUptimeMs = android.os.SystemClock.uptimeMillis();
            mKeyboardSwitcher.updateLiveFrostedGlassColors();
            if (mFrostedLiveRedrawDirty) {
                mFrostedLiveRedrawDirty = false;
                requestFrostedLivePreviewRefresh();
            }
        }
    };
    private final Runnable mApplyHardFrostedReset = new Runnable() {
        @Override
        public void run() {
            forceHardThemeReset();
        }
    };

    private final SharedPreferences.OnSharedPreferenceChangeListener mPrefsListener =
        new SharedPreferences.OnSharedPreferenceChangeListener() {
            @Override
            public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
                if (key == null) return;
                // Loophole Fix: Differentiate between live redraw and hard reset
                if (helium314.keyboard.latin.settings.Settings.PREF_FROSTED_GLASS_TRIGGER.equals(key)) {
                    Log.d(TAG, "Hard Reset trigger queued.");
                    requestFrostedHardThemeReset();
                } else if (key.startsWith("pref_frosted_")) {
                    Log.d(TAG, "Live Redraw trigger queued for: " + key);
                    requestFrostedLivePreviewRefresh();
                }
            }
        };

    public void requestFrostedLivePreviewRefresh() {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            mFrostedPrefsHandler.post(new Runnable() {
                @Override
                public void run() {
                    requestFrostedLivePreviewRefresh();
                }
            });
            return;
        }
        if (mFrostedLiveRedrawScheduled) {
            mFrostedLiveRedrawDirty = true;
            return;
        }
        final long now = android.os.SystemClock.uptimeMillis();
        final long elapsed = now - mLastFrostedLiveRedrawUptimeMs;
        final long delay = Math.max(0L, FROSTED_LIVE_REDRAW_THROTTLE_MS - elapsed);
        mFrostedLiveRedrawScheduled = true;
        mFrostedPrefsHandler.postDelayed(mApplyLiveFrostedRedraw, delay);
    }

    public void requestFrostedHardThemeReset() {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            mFrostedPrefsHandler.post(new Runnable() {
                @Override
                public void run() {
                    requestFrostedHardThemeReset();
                }
            });
            return;
        }
        mFrostedPrefsHandler.removeCallbacks(mApplyLiveFrostedRedraw);
        mFrostedPrefsHandler.removeCallbacks(mApplyHardFrostedReset);
        mFrostedLiveRedrawScheduled = false;
        mFrostedLiveRedrawDirty = false;
        mFrostedPrefsHandler.postDelayed(mApplyHardFrostedReset,
                FROSTED_HARD_RESET_DEBOUNCE_MS);
    }

    public void forceHardThemeReset() {
        // 1. Instantly hide the window to stop user interaction
        hideWindow();

        // 2. Run on Main UI Thread to prevent ConcurrentModificationExceptions
        new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                try {
                    // --- PHASE 1: TARGET THE ABSOLUTE BOTTOM WINDOW LAYERS ---
                    android.view.Window window = getWindow().getWindow();
                    if (window != null) {
                        // A. Force the absolute bottom Dialog Window to be 100% Transparent
                        window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));

                        // B. Strip the DecorView (System wrapper layer)
                        android.view.View decorView = window.getDecorView();
                        if (decorView != null) {
                            decorView.setBackground(null);
                        }

                        // C. Strip the Content View (IME root layout wrapper layer)
                        android.view.View contentView = window.findViewById(android.R.id.content);
                        if (contentView != null) {
                            contentView.setBackground(null);
                        }
                    }

                    // --- PHASE 2: SCORCHED EARTH STRIP & GUT (INPUT FRAME) ---
                    // Use internal mInputView for backward compatibility (replaces API 33+ getInputView())
                    if (mInputView != null) {
                        // Recursively crawl upwards and strip backgrounds from EVERY parent frame
                        android.view.View traverseView = mInputView;
                        while (traverseView != null) {
                            traverseView.setBackground(null);
                            if (traverseView.getParent() instanceof android.view.View) {
                                traverseView = (android.view.View) traverseView.getParent();
                            } else {
                                break;
                            }
                        }

                        // Precision removal of the old views from the direct parent container
                        android.view.ViewParent parent = mInputView.getParent();
                        if (parent instanceof android.view.ViewGroup) {
                            android.view.ViewGroup inputContainer = (android.view.ViewGroup) parent;
                            inputContainer.setBackground(null);
                            inputContainer.removeAllViews();
                        }
                    }

                    // --- PHASE 3: PURGE MEMORY AND MOUNT FRESH THEME ---
                    // Flush the old colors from the memory cache
                    helium314.keyboard.keyboard.KeyboardSwitcher.getInstance().forceUpdateKeyboardTheme(LatinIME.this);

                    // Mount the fresh, uncontaminated views
                    // HeliBoard includes suggestions inside onCreateInputView()
                    setInputView(onCreateInputView());
                    updateInputViewShown();

                    // Re-open the keyboard cleanly
                    showWindow(true);

                    // Safety net: force inset re-dispatch after the new view tree is attached,
                    // ensuring nav bar padding is applied on the very first visible frame.
                    if (mInputView != null) {
                        mInputView.post(() -> {
                            if (mInputView != null) {
                                mInputView.requestApplyInsets();
                            }
                        });
                    }

                } catch (Exception e) {
                    android.util.Log.e("LatinIME", "Error during hard theme reset", e);
                }
            }
        });
    }

    @Override
    public void onCreate() {
        sInstance = this;
        mSettings.startListener();
        EmojiPalettesView.AdaptiveEmojiEngine.warmUsageCache(this);
        BrSuggestionBrain.warmEmojiIndex(this);
        BrOfflineContext.INSTANCE.warm(this);
        KeyboardIconsSet.Companion.getInstance().loadIcons(this);
        mRichImm = RichInputMethodManager.getInstance();
        AudioAndHapticFeedbackManager.init(this);
        AccessibilityUtils.init(this);
        mStatsUtilsManager.onCreate(this, mDictionaryFacilitator);
        mDisplayContext = KtxKt.getDisplayContext(this);
        KeyboardSwitcher.init(this);
        super.onCreate();
        mSavedStateRegistryController.performRestore(null);
        mLifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE);
        mLifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START);

        loadSettings();
        if (BrContextLmExperiment.isEnabled(this)) {
            BrContextLmExperiment.setEnabled(this, true);
        }
        mClipboardHistoryManager.onCreate();
        mHandler.onCreate();
        if (FoldableUtils.INSTANCE.isFoldable())
            foldableObserver = new FoldableUtils.FoldableObserver(this);

        // Register to receive ringer mode change.
        final IntentFilter filter = new IntentFilter();
        filter.addAction(AudioManager.RINGER_MODE_CHANGED_ACTION);
        filter.addAction(android.app.NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED);
        registerReceiver(mRingerModeChangeReceiver, filter);
        // The keyboard may be created while DND is already active, before any
        // broadcast arrives. Seed the feedback policy from the current state.
        updateDoNotDisturbState(this);

        final IntentFilter powerSaveFilter = new IntentFilter();
        powerSaveFilter.addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
        if (BuildConfig.COMPATIBILITY_EDITION) powerSaveFilter.addAction(Intent.ACTION_BATTERY_CHANGED);
        ContextCompat.registerReceiver(this, mPowerSaveModeChangeReceiver, powerSaveFilter,
                ContextCompat.RECEIVER_NOT_EXPORTED);

        // Register to receive installation and removal of a dictionary pack.
        final IntentFilter packageFilter = new IntentFilter();
        packageFilter.addAction(Intent.ACTION_PACKAGE_ADDED);
        packageFilter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        packageFilter.addDataScheme(SCHEME_PACKAGE);
        registerReceiver(mDictionaryPackInstallReceiver, packageFilter);

        final IntentFilter newDictFilter = new IntentFilter();
        newDictFilter.addAction(DictionaryPackConstants.NEW_DICTIONARY_INTENT_ACTION);
        // RECEIVER_EXPORTED is necessary because apparently Android 15 (and others?)
        // don't recognize if the sender and receiver are the same app, see
        // https://github.com/HeliBorg/HeliBoard/pull/1756
        ContextCompat.registerReceiver(this, mDictionaryPackInstallReceiver, newDictFilter,
                ContextCompat.RECEIVER_EXPORTED);

        final IntentFilter dictDumpFilter = new IntentFilter();
        dictDumpFilter.addAction(DictionaryDumpBroadcastReceiver.DICTIONARY_DUMP_INTENT_ACTION);
        ContextCompat.registerReceiver(this, mDictionaryDumpBroadcastReceiver, dictDumpFilter,
                ContextCompat.RECEIVER_NOT_EXPORTED);

        final IntentFilter restartAfterUnlockFilter = new IntentFilter();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N)
            restartAfterUnlockFilter.addAction(Intent.ACTION_USER_UNLOCKED);
        registerReceiver(mRestartAfterDeviceUnlockReceiver, restartAfterUnlockFilter);

        StatsUtils.onCreate(mSettings.getCurrent(), mRichImm);

        // Register the preference change listener
        KtxKt.prefs(this).registerOnSharedPreferenceChangeListener(mPrefsListener);
    }

    public boolean commitKlipyContent(Uri contentUri, String description, String mimeType) {
        final EditorInfo editorInfo = getCurrentInputEditorInfo();
        final InputConnection inputConnection = getCurrentInputConnection();
        if (editorInfo == null || inputConnection == null || contentUri == null
                || !"content".equals(contentUri.getScheme())) {
            showContentPasteFailedToast();
            return false;
        }

        final String[] contentMimeTypes = getKlipyContentMimeTypes(mimeType);
        final String[] supportedMimeTypes = EditorInfoCompat.getContentMimeTypes(editorInfo);
        if (!isKlipyContentSupported(supportedMimeTypes, contentMimeTypes)) {
            Log.w(TAG, "Target does not advertise rich content support: package=" + editorInfo.packageName
                    + ", sentMimeTypes=" + Arrays.toString(contentMimeTypes)
                    + ", supportedMimeTypes=" + Arrays.toString(supportedMimeTypes)
                    + ", " + describeRichContentForLog(contentUri));
            showContentPasteFailedToast();
            return false;
        }

        boolean manuallyGranted = false;
        boolean committed = false;
        try {
            final InputContentInfoCompat inputContentInfo = new InputContentInfoCompat(
                    contentUri,
                    new ClipDescription(description, contentMimeTypes),
                    null
            );

            try {
                grantUriPermission(editorInfo.packageName, contentUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                manuallyGranted = true;
            } catch (Exception e) {
                Log.w(TAG, "Unable to grant rich content URI (" + e.getClass().getSimpleName() + ")");
            }

            committed = InputConnectionCompat.commitContent(inputConnection, editorInfo, inputContentInfo,
                    InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null);
            if (committed) return true;
            Log.w(TAG, "Target rejected rich content: package=" + editorInfo.packageName
                    + ", sentMimeTypes=" + Arrays.toString(contentMimeTypes)
                    + ", supportedMimeTypes=" + Arrays.toString(supportedMimeTypes)
                    + ", " + describeRichContentForLog(contentUri));
        } catch (Exception e) {
            Log.e(TAG, "Failed to commit rich content: package=" + editorInfo.packageName
                    + ", sentMimeTypes=" + Arrays.toString(contentMimeTypes)
                    + ", supportedMimeTypes=" + Arrays.toString(supportedMimeTypes)
                    + ", " + describeRichContentForLog(contentUri)
                    + ", failureClass=" + e.getClass().getSimpleName());
        } finally {
            // Keep a successful grant available to the target, but do not leave
            // a rejected image exposed to that editor.
            if (manuallyGranted && !committed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                try {
                    revokeUriPermission(editorInfo.packageName, contentUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (RuntimeException e) {
                    Log.w(TAG, "Failed to revoke rejected rich content URI (" + e.getClass().getSimpleName() + ")");
                }
            }
        }

        showContentPasteFailedToast();
        return false;
    }

    private String[] getKlipyContentMimeTypes(final String mimeType) {
        if ("image/webp.wasticker".equals(mimeType)) {
            return new String[]{"image/webp.wasticker", "image/webp"};
        }
        return new String[]{mimeType};
    }

    private boolean isKlipyContentSupported(final String[] supportedMimeTypes, final String[] contentMimeTypes) {
        if (supportedMimeTypes == null) return false;
        for (String contentMimeType : contentMimeTypes) {
            for (String supportedMimeType : supportedMimeTypes) {
                if (ClipDescription.compareMimeTypes(contentMimeType, supportedMimeType)) {
                    return true;
                }
            }
        }
        return false;
    }

    private String describeRichContentForLog(final Uri contentUri) {
        // URI paths, query parameters and provider exception messages may contain
        // clipboard data. Log only the scheme, never the raw URI.
        return "uriScheme=" + contentUri.getScheme();
    }

    private void showContentPasteFailedToast() {
        mKeyboardSwitcher.showToast(getString(R.string.toast_msg_content_paste_failed), true);
    }

    private void loadSettings() {
        final Locale locale = mRichImm.getCurrentSubtypeLocale();
        final EditorInfo editorInfo = getCurrentInputEditorInfo();
        final InputAttributes inputAttributes = new InputAttributes(
                editorInfo, isFullscreenMode(), getPackageName(),
                WhatsAppVaultPolicy.isPrivateEditor(KtxKt.prefs(this), editorInfo));
        mSettings.loadSettings(this, locale, inputAttributes);
        final SettingsValues currentSettingsValues = mSettings.getCurrent();
        if (!mayUseTransientCorrectionMemory(currentSettingsValues)
                || !currentSettingsValues.mUsePersonalizedDicts
                || !currentSettingsValues.mAutoCorrectEnabled)
            helium314.keyboard.latin.settings.AppProfileStore.clearTransientRejectionEvidence();
        AudioAndHapticFeedbackManager.getInstance().onSettingsChanged(currentSettingsValues);
        // This method is called on startup and language switch, before the new layout
        // has
        // been displayed. Opening dictionaries never affects responsivity as
        // dictionaries are
        // asynchronously loaded.
        if (!mHandler.hasPendingReopenDictionaries()) {
            resetDictionaryFacilitatorIfNecessary();
        }
        refreshPersonalizationDictionarySession(currentSettingsValues);
        mInputLogic.mSuggest.clearNextWordSuggestionsCache();
        mInputLogic.updateEmojiDictionary(locale);
        mStatsUtilsManager.onLoadSettings(this, currentSettingsValues);
    }

    private void refreshPersonalizationDictionarySession(
            final SettingsValues currentSettingsValues) {
        if (!currentSettingsValues.mUsePersonalizedDicts) {
            // Remove user history dictionaries.
            PersonalizationHelper.removeAllUserHistoryDictionaries(this);
            mDictionaryFacilitator.clearUserHistoryDictionary(this);
        }
    }

    // Note that this method is called from a non-UI thread.
    @Override
    public void onUpdateMainDictionaryAvailability(final boolean isMainDictionaryAvailable) {
        // Next-word predictions are cached by previous-word context. A result
        // computed before the main dictionary was ready must not survive the
        // transition and mask the newly available lexical candidates. This
        // callback may run off the UI thread; LruCache.evictAll is synchronized.
        mInputLogic.mSuggest.clearNextWordSuggestionsCache();
        final long generation = mHandler.editorGeneration();
        mHandler.post(() -> {
            if (!mEditorSessionGeneration.accepts(generation) || mIsDestroyed) return;
            final MainKeyboardView mainKeyboardView = mKeyboardSwitcher.getMainKeyboardView();
            if (mainKeyboardView != null) {
                mainKeyboardView.setMainDictionaryAvailability(isMainDictionaryAvailable);
            }
            if (mHandler.hasPendingWaitForDictionaryLoad()) {
                mHandler.cancelWaitForDictionaryLoad();
                mHandler.postResumeSuggestions(false /* shouldDelay */);
            }
            // An initial lookup can have returned only the typed prefix while
            // main dictionaries were cold. Re-evaluate the visible editor once
            // the dictionary becomes usable; never reuse a cached blank result.
            if (isMainDictionaryAvailable && mSettings.getCurrent().needsToLookupSuggestions()
                    && !mSettings.getCurrent().isApplicationSpecifiedCompletionsOn()
                    && onEvaluateInputViewShown()) {
                mHandler.postUpdateSuggestionStrip(SuggestedWords.INPUT_STYLE_TYPING);
            }
        });
    }

    void resetDictionaryFacilitatorIfNecessary() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            final UserManager userManager = getSystemService(UserManager.class);
            if (userManager == null || !userManager.isUserUnlocked()) {
                // Direct-Boot keyboard sessions can begin before CE is unlocked.
                // Avoid opening any personalized/user dictionary from CE storage.
                return;
            }
        }
        final Locale subtypeSwitcherLocale = mRichImm.getCurrentSubtypeLocale();
        final Locale subtypeLocale;
        if (subtypeSwitcherLocale == null) {
            // This happens in very rare corner cases - for example, immediately after a
            // switch
            // to LatinIME has been requested, about a frame later another switch happens.
            // In this
            // case, we are about to go down but we still don't know it, however the system
            // tells
            // us there is no current subtype.
            Log.e(TAG, "System is reporting no current subtype.");
            subtypeLocale = ConfigurationCompatKt.locale(getResources().getConfiguration());
        } else {
            subtypeLocale = subtypeSwitcherLocale;
        }
        final ArrayList<Locale> locales = new ArrayList<>();
        locales.add(subtypeLocale);
        locales.addAll(mSettings.getCurrent().mSecondaryLocales);
        if (mDictionaryFacilitator.usesSameSettings(
                locales,
                mSettings.getCurrent().mUseContactsDictionary,
                mSettings.getCurrent().mUseAppsDictionary,
                mSettings.getCurrent().mUsePersonalizedDicts)) {
            return;
        }
        resetDictionaryFacilitator(subtypeLocale);
    }

    /**
     * Reset the facilitator by loading dictionaries for the given locale and
     * the current settings values.
     *
     * @param locale the locale
     */
    // TODO: make sure the current settings always have the right locales, and read
    // from them.
    private void resetDictionaryFacilitator(@NonNull final Locale locale) {
        final SettingsValues settingsValues = mSettings.getCurrent();
        try {
            mDictionaryFacilitator.resetDictionaries(this, locale,
                    settingsValues.mUseContactsDictionary, settingsValues.mUseAppsDictionary,
                    settingsValues.mUsePersonalizedDicts, false, "", this);
        } catch (Throwable e) {
            // this should not happen, but in case it does we at least want to show a
            // keyboard
            Log.e(TAG, "Could not reset dictionary facilitator, please fix ASAP", e);
        }
        mInputLogic.mSuggest.setAutoCorrectionThreshold(settingsValues.mAutoCorrectionThreshold);
    }

    /**
     * Reset suggest by loading the main dictionary of the current locale.
     */
    /* package private */ void resetSuggestMainDict() {
        final SettingsValues settingsValues = mSettings.getCurrent();
        mInputLogic.mSuggest.clearNextWordSuggestionsCache();
        mDictionaryFacilitator.resetDictionaries(this, mDictionaryFacilitator.getMainLocale(),
                settingsValues.mUseContactsDictionary, settingsValues.mUseAppsDictionary,
                settingsValues.mUsePersonalizedDicts, true, "", this);
        mKeyboardSwitcher.setThemeNeedsReload(); // necessary for emoji search
        EmojiPalettesView.closeDictionaryFacilitator();
    }

    // used for debug
    public String getLocaleAndConfidenceInfo() {
        return mDictionaryFacilitator.localesAndConfidences();
    }

    @Override
    public void onDestroy() {
        stopCrossWindowBlurListener();
        cancelBackspacePresentation();
        mEditorSessionGeneration.invalidate();
        BrContextLmExperiment.clearContextCache();
        mInlineDictation.cancel();
        mOfflineDictation.cancel();
        mIsDestroyed = true;
        sInstance = null;
        mHandler.removeCallbacksAndMessages(null);
        mInputLogic.onDestroy();
        mClipboardHistoryManager.onDestroy();
        mDictionaryFacilitator.closeDictionaries();
        mSettings.onDestroy();
        if (foldableObserver != null)
            foldableObserver.unregister(this);
        unregisterReceiver(mRingerModeChangeReceiver);
        unregisterReceiver(mPowerSaveModeChangeReceiver);
        unregisterReceiver(mDictionaryPackInstallReceiver)…16377 tokens truncated…e host on show and tap. */
    public int cachedSmartSnippetBoundary() {
        if (smartPasteIsComposing()) return 0;
        final int start = mInputLogic.mConnection.getExpectedSelectionStart();
        final int end = mInputLogic.mConnection.getExpectedSelectionEnd();
        if (start < 0 || start != end) return 0;
        if (start == 0) return 1;
        return cachedSmartPasteSuffix().endsWith("\n") ? 2 : 0;
    }

    public boolean tryShowSmartSnippet() {
        if (mIsDestroyed || !hasSuggestionStripView() || mInlineProviderViewActive
                || isBackspaceSuggestionHoldActive() || !onEvaluateInputViewShown()
                || mSettings.getCurrent().isApplicationSpecifiedCompletionsOn()) return false;
        final View view = mClipboardHistoryManager.getSmartSnippetView(getCurrentInputEditorInfo(),mSuggestionStripView);
        if (view == null) return false;
        mSuggestionStripView.setExternalSuggestionView(view,false);
        return true;
    }

    /** Explicit compatible entity insertion. Provider priority is absolute. */
    public boolean insertSmartPasteEntity(final String text, final long epoch,
            final android.view.inputmethod.InputConnection connection) {
        if (text == null || text.isEmpty() || text.length() > 4096 || !isInputViewShown()
                || mInlineProviderViewActive || connection == null || connection != getCurrentInputConnection()
                || epoch != editorGeneration() || WhatsAppVaultPolicy.isPrivateEditor(KtxKt.prefs(this), getCurrentInputEditorInfo())
                || ClipboardPrivacyPolicy.isPrivateEditor(getCurrentInputEditorInfo(), mSettings.getCurrent().mIncognitoModeEnabled)
                || helium314.keyboard.compat.IsLockedCompatKt.isDeviceLocked(this)) return false;
        mInputLogic.preparePrivateCredential();
        if (connection != getCurrentInputConnection() || epoch != editorGeneration()
                || mInlineProviderViewActive) return false;
        try {
            return connection.commitText(text, 1);
        } catch (RuntimeException ignored) { return false; }
    }

    /** Only a deliberate tap in a recognized OTP field; never pass digits to the decoder. */
    public boolean insertCopiedVerificationCode(final String code, final long epoch,
            final android.view.inputmethod.InputConnection connection) {
        if (code == null || !code.matches("[0-9]{4,8}")
                || !helium314.keyboard.latin.brain.SmartPastePolicy.isOtpEditor(getCurrentInputEditorInfo())) return false;
        return insertSmartPasteEntity(code, epoch, connection);
    }

    /** Explicit extracted text insertion; never train the dictionaries or add history. */
    public boolean insertExtractedClipboardText(final String text, final long epoch,
            final android.view.inputmethod.InputConnection connection) {
        if (text == null || text.isEmpty() || text.length() > 512 || !isInputViewShown()
                || connection == null || connection != getCurrentInputConnection()
                || epoch != editorGeneration() || !mayUseTransientCorrectionMemory(mSettings.getCurrent())) return false;
        mInputLogic.preparePrivateCredential();
        if (connection != getCurrentInputConnection() || epoch != editorGeneration()
                || !mayUseTransientCorrectionMemory(mSettings.getCurrent())) return false;
        mInputLogic.mConnection.beginBatchEdit();
        try {
            mInputLogic.mConnection.commitText(text, 1);
        } finally {
            mInputLogic.mConnection.endBatchEdit();
        }
        setSuggestedWords(SuggestedWords.getEmptyInstance());
        return true;
    }

    /** Only a deliberate tap in Clipboard may place a temporary voice transcript. */
    public boolean insertRecoveredVoiceText(final String text) {
        if (text == null || text.isEmpty() || !isInputViewShown()
                || !mayUseTransientCorrectionMemory(mSettings.getCurrent())) return false;
        onPrivateVoiceTextInput(text);
        return true;
    }

    /** Additional learning/recall must never bypass the protected editor policy. */
    public boolean mayUseTransientCorrectionMemory(final SettingsValues values) {
        final EditorInfo editor = getCurrentInputEditorInfo();
        return values != null && editor != null && getCurrentInputConnection() != null
                && values.mInputAttributes.mIsGeneralTextInput
                && !values.mInputAttributes.mNoLearning && !values.mInputAttributes.mIsPasswordField
                && !values.mInputAttributes.mVaultPrivateEditor
                && !ClipboardPrivacyPolicy.isPrivateEditor(editor, values.mIncognitoModeEnabled)
                && !WhatsAppVaultPolicy.isPrivateEditor(KtxKt.prefs(this), editor)
                && !SecureAppsPolicy.isSecure(KtxKt.prefs(this), editor.packageName)
                && !helium314.keyboard.compat.IsLockedCompatKt.isDeviceLocked(this);
    }

    /** Manual incognito switch: forget any unfinished cross-mode swipe receipts. */
    void clearPendingPrivateLearning() {
        if (mSuggestionStripView != null) mSuggestionStripView.clearEditorAccessory();
        mClipboardHistoryManager.onClipboardPrivacyBoundary();
        mClipboardHistoryManager.clearRecoveredTranscripts();
        mTextTools.dismiss();
        mClipboardHistoryManager.dismissExtraction();
        mClipboardHistoryManager.clearDecryptedHistory();
        mKeyboardActionListener.onCancelDeletePointer();
        cancelBackspacePresentation();
        mEditorSessionGeneration.invalidate();
        BrContextLmExperiment.clearContextCache();
        mHandler.cancelUpdateSuggestionStrip();
        mHandler.cancelResumeSuggestions();
        mInputLogic.clearPendingPrivateLearning();
    }

    /** Ask for explicit, per-editor consent; never change the saved secure-app list. */
    public void requestSecureAppIncognitoOffConfirmation() {
        final SettingsValues current = Settings.getValues();
        if (current == null || current.mInputAttributes.mNoLearning
                || current.mInputAttributes.mIsPasswordField) return;
        final String packageName = current.mInputAttributes.mTargetApplicationPackageName;
        final SharedPreferences prefs = KtxKt.prefs(this);
        if (!SecureAppsPolicy.isSecure(prefs, packageName)
                || prefs.getBoolean(Settings.PREF_ALWAYS_INCOGNITO_MODE,
                        Defaults.PREF_ALWAYS_INCOGNITO_MODE)) return;
        AudioAndHapticFeedbackManager.getInstance().performSecureAppIncognitoWarning();
        final long generation = editorGeneration();
        if (!(mInputView instanceof InputView inputView)) return;
        // Emoji or a toolbar may be open on the second tap. Mount the normal
        // spacebar first; the consent pill must never float over Emoji cells.
        mKeyboardSwitcher.setAlphabetKeyboard();
        inputView.post(() -> {
            if (generation != editorGeneration() || !isInputViewShown()) return;
            final MainKeyboardView keyboard = mKeyboardSwitcher.getMainKeyboardView();
            inputView.showSlideConfirmation(keyboard, "slide to leave private mode",
                    0xFFE7B557, () -> completeSecureAppOptOut(packageName, generation));
        });
    }

    /** The clipboard's own scroll-end action owns the confirmation request. */
    public void requestClipboardClearConfirmation(final MainKeyboardView keyboard,
            final Runnable onConfirmed) {
        if (!(mInputView instanceof InputView inputView)) return;
        final ClipboardHistoryView panel = inputView.findViewById(R.id.clipboard_history_view);
        if (panel == null || !panel.isShown() || panel.isSearchMode()) return;
        final long generation = editorGeneration();
        inputView.showSlideConfirmation(keyboard, "slide to clear clips", 0xFFCD6975,
                () -> {
                    if (generation == editorGeneration() && isInputViewShown()
                            && panel.isShown() && !panel.isSearchMode()) onConfirmed.run();
                });
    }

    /** Route the older toolbar Clear shortcut through the same consent, too. */
    public void requestClipboardClearFromShortcut() {
        if (!(mInputView instanceof InputView inputView)) return;
        final ClipboardHistoryView panel = inputView.findViewById(R.id.clipboard_history_view);
        if (panel != null && panel.isShown() && !panel.isSearchMode()) {
            panel.requestClearWithSlide();
            return;
        }
        final List<Long> initial = unpinnedClipboardIds();
        if (initial.isEmpty()) return;
        final long generation = editorGeneration();
        mKeyboardSwitcher.setAlphabetKeyboard();
        inputView.post(() -> {
            if (generation != editorGeneration() || !isInputViewShown()) return;
            inputView.showSlideConfirmation(mKeyboardSwitcher.getMainKeyboardView(),
                    "slide to clear clips", 0xFFCD6975, () -> {
                        if (generation == editorGeneration() && isInputViewShown()
                                && initial.equals(unpinnedClipboardIds()))
                            mClipboardHistoryManager.clearHistory();
                    });
        });
    }

    /** IDs only, no private clipboard content copied to telemetry or a second cache. */
    private List<Long> unpinnedClipboardIds() {
        final ArrayList<Long> ids = new ArrayList<>();
        for (int i = 0; i < mClipboardHistoryManager.getHistorySize(); i++) {
            if (mClipboardHistoryManager.canRemove(i)) {
                final ClipboardHistoryEntry clip = mClipboardHistoryManager.getHistoryEntry(i);
                if (clip != null) ids.add(clip.getId());
            }
        }
        return ids;
    }

    private void completeSecureAppOptOut(final String packageName, final long generation) {
        if (generation != editorGeneration() || !isInputViewShown()) return;
        final SettingsValues current = Settings.getValues();
        final SharedPreferences prefs = KtxKt.prefs(this);
        if (current == null || current.mInputAttributes.mNoLearning
                || current.mInputAttributes.mIsPasswordField
                || !packageName.equals(current.mInputAttributes.mTargetApplicationPackageName)
                || !SecureAppsPolicy.isSecure(prefs, packageName)
                || prefs.getBoolean(Settings.PREF_ALWAYS_INCOGNITO_MODE,
                    Defaults.PREF_ALWAYS_INCOGNITO_MODE)) return;
        clearPendingPrivateLearning();
        SecureAppTemporaryOptOut.enableForEditor(packageName);
        loadSettings();
        if (mInputView instanceof InputView inputView) inputView.refreshBoardPrivacy();
        AudioAndHapticFeedbackManager.getInstance().performPrivacyModeConfirmation();
    }

    /** An explicit second toggle re-enters incognito without touching global preferences. */
    public void resumeSecureAppIncognito() {
        if (!SecureAppTemporaryOptOut.applies(
                Settings.getValues().mInputAttributes.mTargetApplicationPackageName)) return;
        clearPendingPrivateLearning();
        SecureAppTemporaryOptOut.clear();
        loadSettings();
        if (mInputView instanceof InputView inputView) inputView.refreshBoardPrivacy();
        AudioAndHapticFeedbackManager.getInstance().performPrivacyModeConfirmation();
    }

    public long editorGeneration() { return mEditorSessionGeneration.current(); }

    public void onStartBatchInput() {
        mClipboardHistoryManager.onSmartSnippetTyping();
        cancelBackspacePresentation();
        mInputLogic.onStartBatchInput(mSettings.getCurrent(), mKeyboardSwitcher, mHandler);
        mGestureConsumer.onGestureStarted(mRichImm.getCurrentSubtypeLocale(), mKeyboardSwitcher.getKeyboard());
    }

    public void onUpdateBatchInput(final InputPointers batchPointers) {
        mInputLogic.onUpdateBatchInput(batchPointers);
    }

    public void onEndBatchInput(final InputPointers batchPointers) {
        mInputLogic.onEndBatchInput(batchPointers);
        mGestureConsumer.onGestureCompleted(batchPointers);
    }

    public void onCancelBatchInput() {
        mInputLogic.onCancelBatchInput(mHandler);
        mGestureConsumer.onGestureCanceled();
    }

    public void getKlipySearchGestureSuggestion(final InputPointers batchPointers,
            final Keyboard keyboard, final Suggest.OnGetSuggestedWordsCallback callback) {
        mInputLogic.getGestureSuggestedWordsForExternalInput(batchPointers, keyboard, callback);
    }

    /**
     * To be called after the InputLogic has gotten a chance to act on the suggested
     * words by the
     * IME for the full gesture, possibly updating the TextView to reflect the first
     * suggestion.
     * <p>
     * This method must be run on the UI Thread.
     *
     * @param suggestedWords suggested words by the IME for the full gesture.
     */
    public void onTailBatchInputResultShown(final SuggestedWords suggestedWords) {
        mGestureConsumer.onImeSuggestionsProcessed(suggestedWords,
                mInputLogic.getComposingStart(), mInputLogic.getComposingLength(),
                mDictionaryFacilitator);
    }

    // This method must run on the UI Thread.
    private void showGesturePreviewAndSetSuggestions(@NonNull final SuggestedWords suggestedWords,
            final boolean dismissGestureFloatingPreviewText) {
        if (mIsDestroyed) {
            return;
        }
        // The existing empty batch callback marks swipe onset before any decoder
        // words arrive. Forward only this UI state; do not change gesture decoding.
        if (mSuggestionStripView != null && !mInlineProviderViewActive) {
            mSuggestionStripView.setGestureStripMotionActive(!dismissGestureFloatingPreviewText);
        }
        setSuggestions(suggestedWords);
        final MainKeyboardView mainKeyboardView = mKeyboardSwitcher.getMainKeyboardView();
        mainKeyboardView.showGestureFloatingPreviewText(suggestedWords,
                dismissGestureFloatingPreviewText /* dismissDelayed */);
    }

    public boolean hasSuggestionStripView() {
        return null != mSuggestionStripView;
    }

    /** Returns only the bounded ranked Emoji snapshot from this editor session. */
    public java.util.List<String> currentContextualEmojiCandidates(
            final EditorInfo editorInfo) {
        if (editorInfo == null || mSuggestionStripView == null) return java.util.Collections.emptyList();
        return mSuggestionStripView.contextualEmojiCandidates(editorInfo);
    }

    private void setSuggestedWords(final SuggestedWords suggestedWords) {
        if (mIsDestroyed || isBackspaceSuggestionHoldActive()) {
            return;
        }
        for (int i=0;i<suggestedWords.size();i++) {
            final SuggestedWordInfo info = suggestedWords.getInfo(i);
            if (info.isKindOf(SuggestedWordInfo.KIND_SESSION_RECALL)
                    && !mInputLogic.isCorrectionRecallCurrent(info)) return;
        }
        cancelPendingEmptyPredictionClear();
        final SettingsValues currentSettingsValues = mSettings.getCurrent();
        if (currentSettingsValues.mInputAttributes.mVaultPrivateEditor && !suggestedWords.isEmpty()) return;
        mInputLogic.setSuggestedWords(suggestedWords);
        // Dictation-independent credentials come from the Android provider. A
        // delayed dictionary refresh must not evict an active autofill chip.
        if (!AccessoryPriorityPolicy.canReplaceVisible(mInlineProviderViewActive,
                AccessoryPriorityPolicy.Incoming.WORDS)) return;
        // TODO: Modify this when we support suggestions with hard keyboard
        if (!hasSuggestionStripView()) {
            return;
        }
        if (!onEvaluateInputViewShown()) {
            return;
        }

        final boolean isEmptyApplicationSpecifiedCompletions = currentSettingsValues
                .isApplicationSpecifiedCompletionsOn()
                && suggestedWords.isEmpty();
        final boolean noSuggestionsFromDictionaries = suggestedWords.isEmpty()
                || suggestedWords.isPunctuationSuggestions()
                || isEmptyApplicationSpecifiedCompletions;

        if (currentSettingsValues.isSuggestionsEnabledPerUserSettings()
                || currentSettingsValues.isApplicationSpecifiedCompletionsOn()
                // We should clear the contextual strip if there is no suggestion from
                // dictionaries.
                || noSuggestionsFromDictionaries) {
            if (tryShowSmartSnippet()) return;
            if (mClipboardHistoryManager.hasActiveSmartPaste())
                mClipboardHistoryManager.updateSmartPasteIntent(cachedSmartPasteSuffix(), smartPasteIsComposing());
            updateBrContextActionAccessory();
            mSuggestionStripView.setSuggestions(suggestedWords,
                    mRichImm.getCurrentSubtype().isRtlSubtype());
            // Auto hide the toolbar if dictionary suggestions are available
            if (currentSettingsValues.mAutoHideToolbar && !noSuggestionsFromDictionaries) {
                mSuggestionStripView.setToolbarVisibility(false);
            }
        }
    }

    /** Bounded cached suffix evaluation; action writes are revalidated against the live host on tap. */
    private void updateBrContextActionAccessory() {
        if (mSuggestionStripView == null) return;
        if (mInlineProviderViewActive || mClipboardHistoryManager.hasActiveSmartPaste()
                || mSuggestionStripView.hasHigherPriorityEditorAccessory()) {
            mSuggestionStripView.clearContextualEditorAccessory();
            return;
        }
        final SettingsValues values = mSettings.getCurrent();
        if (values == null || !values.isSuggestionsEnabledPerUserSettings()) {
            mSuggestionStripView.clearContextualEditorAccessory();
            return;
        }
        final EditorInfo editor = getCurrentInputEditorInfo();
        final helium314.keyboard.latin.brain.BrContextPolicy.Snapshot context =
                values.mInputAttributes.mBrContext;
        if (editor == null || context.isSensitive() || values.mInputAttributes.mVaultPrivateEditor
                || ClipboardPrivacyPolicy.isPrivateEditor(editor, values.mIncognitoModeEnabled)
                || WhatsAppVaultPolicy.isPrivateEditor(KtxKt.prefs(this), editor)
                || SecureAppsPolicy.isSecure(KtxKt.prefs(this), editor.packageName)
                || helium314.keyboard.compat.IsLockedCompatKt.isDeviceLocked(this)) {
            mSuggestionStripView.clearContextualEditorAccessory();
            return;
        }
        final String suffix = cachedSmartPasteSuffix();
        if (suffix.isEmpty() || suffix.length() > 96) {
            mSuggestionStripView.clearContextualEditorAccessory();
            return;
        }
        final int start = mInputLogic.mConnection.getExpectedSelectionStart();
        final int end = mInputLogic.mConnection.getExpectedSelectionEnd();
        final android.view.inputmethod.InputConnection connection = getCurrentInputConnection();
        if (connection == null || start < 0 || start != end) {
            mSuggestionStripView.clearContextualEditorAccessory();
            return;
        }
        final String rawLine = suffix.substring(suffix.lastIndexOf('\n') + 1);
        final String line = rawLine.trim();
        final String token = line.substring(line.lastIndexOf(' ') + 1);
        String display = null;
        String insertion = null;
        final boolean proseContext = context.getField() == helium314.keyboard.latin.brain.BrContextPolicy.Field.GENERAL
                || context.getField() == helium314.keyboard.latin.brain.BrContextPolicy.Field.SEARCH;
        boolean cursorInsidePair = false;
        if (proseContext) {
            final helium314.keyboard.latin.brain.BrContextActions.Action calculation =
                    helium314.keyboard.latin.brain.BrContextActions.calculation(line);
            if (calculation != null) {
                display = calculation.getLabel();
                insertion = helium314.keyboard.latin.brain.BrContextActions.calculationInsertion(line);
            } else {
                final helium314.keyboard.latin.brain.BrContextActions.Action conversion =
                        helium314.keyboard.latin.brain.BrContextActions.unitConversion(line);
                if (conversion != null) {
                    display = conversion.getLabel();
                    insertion = " = " + conversion.getInsertion();
                }
            }
        }
        final boolean emailContext = context.getField() == helium314.keyboard.latin.brain.BrContextPolicy.Field.EMAIL;
        final boolean compactDomainContext = emailContext || values.mUrlDetectionEnabled &&
                (suffix.equals(token) || context.getField() == helium314.keyboard.latin.brain.BrContextPolicy.Field.CONFIRMED_URL);
        if (display == null && compactDomainContext && (context.getField() == helium314.keyboard.latin.brain.BrContextPolicy.Field.EMAIL
                || context.getField() == helium314.keyboard.latin.brain.BrContextPolicy.Field.CONFIRMED_URL
                || context.getField() == helium314.keyboard.latin.brain.BrContextPolicy.Field.AMBIGUOUS_URI)) {
            final java.util.List<helium314.keyboard.latin.brain.BrContextActions.Action> domains =
                    context.getField() == helium314.keyboard.latin.brain.BrContextPolicy.Field.EMAIL
                            ? helium314.keyboard.latin.brain.BrContextActions.emailDomainCompletions(token)
                            : helium314.keyboard.latin.brain.BrContextActions.domainCompletions(token);
            final helium314.keyboard.latin.brain.BrContextActions.Action domain =
                    domains.isEmpty() ? null : domains.get(0);
            if (domain != null) {
                display = domain.getLabel();
                insertion = domain.getInsertion();
            }
        }
        if (display == null && proseContext && context.getMultiline() && suffix.endsWith("\n")) {
            final String beforeNewline = suffix.substring(0, suffix.length() - 1);
            final String priorLine = beforeNewline.substring(beforeNewline.lastIndexOf('\n') + 1);
            final helium314.keyboard.latin.brain.BrContextActions.ListContinuation continuation =
                    helium314.keyboard.latin.brain.BrContextActions.listContinuation(
                            priorLine, false, false, false);
            if (continuation != null && !continuation.getRemoveEmptyItem()
                    && !continuation.getMarker().isEmpty()) {
                display = continuation.getMarker().trim();
                insertion = continuation.getMarker();
            }
        }
        if (display == null && proseContext && rawLine.equals(line)) {
            final helium314.keyboard.latin.brain.BrContextActions.Action date =
                    helium314.keyboard.latin.brain.BrContextActions.explicitDateCompletion(
                            line, java.time.LocalDate.now(), java.util.Locale.getDefault());
            if (date != null) {
                display = date.getLabel();
                insertion = date.getInsertion();
            }
        }
        if (display == null && proseContext && !token.isEmpty()) {
            final char opener = token.charAt(token.length() - 1);
            if (opener == '(' || opener == '[' || opener == '{' || opener == '"'
                    || opener == '“' || opener == '‘' || opener == '«') {
                final helium314.keyboard.latin.brain.BrContextActions.Action bracket =
                        helium314.keyboard.latin.brain.BrContextActions.bracketPair(
                                opener, null, false, false, false);
                if (bracket != null) {
                    display = bracket.getLabel();
                    insertion = bracket.getInsertion();
                    cursorInsidePair = true;
                }
            }
        }
        if (display == null || insertion == null) {
            mSuggestionStripView.clearContextualEditorAccessory();
            return;
        }
        final String actionText = insertion;
        final long epoch = editorGeneration();
        final int suffixHash = suffix.hashCode();
        final int suffixLength = suffix.length();
        final int contextIdentity = context.getLayoutIdentity();
        final boolean placeCursorInsidePair = cursorInsidePair;
        final boolean replaceDateRequest = display != null && rawLine.equals(line) && line.regionMatches(true, 0, "date:", 0, 5)
                && helium314.keyboard.latin.brain.BrContextActions.explicitDateCompletion(
                    line, java.time.LocalDate.now(), java.util.Locale.getDefault()) != null;
        final int dateRequestLength = line.length();
        final String actionKey = epoch + ":" + start + ":" + suffixLength + ":" + suffixHash + ":" + display;
        mSuggestionStripView.showContextualEditorAccessory(R.drawable.ic_board_context_clean, display, actionKey, () -> {
            if (epoch != editorGeneration() || connection != getCurrentInputConnection()
                    || !isInputViewShown() || mInlineProviderViewActive
                    || contextIdentity != mSettings.getCurrent().mInputAttributes.mBrContext.getLayoutIdentity()
                    || ClipboardPrivacyPolicy.isPrivateEditor(getCurrentInputEditorInfo(),
                            mSettings.getCurrent().mIncognitoModeEnabled)
                    || WhatsAppVaultPolicy.isPrivateEditor(KtxKt.prefs(this), getCurrentInputEditorInfo())
                    || SecureAppsPolicy.isSecure(KtxKt.prefs(this), getCurrentInputEditorInfo().packageName)
                    || mInputLogic.mConnection.getExpectedSelectionStart() != start
                    || mInputLogic.mConnection.getExpectedSelectionEnd() != end) return;
            final CharSequence live = connection.getTextBeforeCursor(suffixLength, 0);
            if (live == null || live.length() != suffixLength || !suffix.contentEquals(live)) return;
            // Contextual insertions append to finalized text; otherwise InputConnection.commitText
            // could replace the active composing word with only the offered suffix.
            mInputLogic.prepareForContextualAction();
            final CharSequence preparedSuffix = connection.getTextBeforeCursor(suffixLength, 0);
            final EditorInfo preparedEditor = getCurrentInputEditorInfo();
            final SettingsValues preparedValues = mSettings.getCurrent();
            if (preparedSuffix == null || !suffix.contentEquals(preparedSuffix)
                    || connection != getCurrentInputConnection() || epoch != editorGeneration()
                    || preparedEditor == null || preparedValues == null
                    || mInputLogic.mConnection.getExpectedSelectionStart() != start
                    || mInputLogic.mConnection.getExpectedSelectionEnd() != end
                    || helium314.keyboard.latin.brain.BrContextPolicy.classify(preparedEditor).getLayoutIdentity() != contextIdentity
                    || ClipboardPrivacyPolicy.isPrivateEditor(preparedEditor, preparedValues.mIncognitoModeEnabled)
                    || WhatsAppVaultPolicy.isPrivateEditor(KtxKt.prefs(this), preparedEditor)
                    || SecureAppsPolicy.isSecure(KtxKt.prefs(this), preparedEditor.packageName)) return;
            if (replaceDateRequest) {
                // Replace only the explicit date request; its live text and editor were just revalidated.
                final int selectionStart = start - dateRequestLength;
                if (selectionStart < 0 || !mInputLogic.mConnection.setSelection(selectionStart, start)) return;
                final EditorInfo preparedEditor = getCurrentInputEditorInfo();
                final SettingsValues preparedValues = mSettings.getCurrent();
                if (connection != getCurrentInputConnection() || epoch != editorGeneration()
                        || preparedEditor == null || preparedValues == null
                        || helium314.keyboard.latin.brain.BrContextPolicy.classify(preparedEditor).getLayoutIdentity() != contextIdentity
                        || mInputLogic.mConnection.getExpectedSelectionStart() != selectionStart
                        || mInputLogic.mConnection.getExpectedSelectionEnd() != start
                        || ClipboardPrivacyPolicy.isPrivateEditor(preparedEditor, preparedValues.mIncognitoModeEnabled)
                        || WhatsAppVaultPolicy.isPrivateEditor(KtxKt.prefs(this), preparedEditor)
                        || SecureAppsPolicy.isSecure(KtxKt.prefs(this), preparedEditor.packageName)) return;
            }
            if (placeCursorInsidePair) {
                final CharSequence next = connection.getTextAfterCursor(1, 0);
                if (next != null && next.length() > 0 && next.charAt(0) == actionText.charAt(0)) return;
            }
            // RichInputConnection keeps its composing and cursor cache coherent. One deliberate
            // write only; an uncertain host response is never retried.
            mInputLogic.commitContextualAction(actionText, placeCursorInsidePair ? 0 : 1);
            mHandler.postUpdateSuggestionStrip(SuggestedWords.INPUT_STYLE_TYPING);
        });
    }

    @Override
    public void setSuggestions(final SuggestedWords suggestedWords) {
        if (mIsDestroyed || isBackspaceSuggestionHoldActive()) {
            return;
        }
        for (int i=0; i<suggestedWords.size(); i++) {
            final SuggestedWordInfo info = suggestedWords.getInfo(i);
            if (info.isKindOf(SuggestedWordInfo.KIND_SESSION_RECALL)
                    && !mInputLogic.isCorrectionRecallCurrent(info)) {
                // A deferred or asynchronous result must never resurrect an expired receipt.
                return;
            }
        }
        if (ChatGptVoiceSuggestionStability.shouldHold(getCurrentInputEditorInfo(),
                android.os.SystemClock.uptimeMillis())) {
            // ChatGPT's voice dictation streams host edits through the text connection. Keep
            // the visible strip steady during the stream while retaining the newest real
            // candidate internally and revoking stale tap targets until the stream settles.
            mPendingChatGptVoiceSuggestions = suggestedWords;
            mInputLogic.setSuggestedWords(suggestedWords);
            ChatGptVoiceSuggestionStability.recordDeferredSuggestion();
            if (!mInlineProviderViewActive && mSuggestionStripView != null)
                mSuggestionStripView.holdUnselectablePredictions();
            mHandler.removeCallbacks(mFlushChatGptVoiceSuggestions);
            mHandler.postDelayed(mFlushChatGptVoiceSuggestions,
                    ChatGptVoiceSuggestionStability.remainingHoldMs(
                            android.os.SystemClock.uptimeMillis()));
            AccessibilityUtils.Companion.getInstance().setAutoCorrection(suggestedWords);
            return;
        }
        // A dictionary warming up may emit an empty prediction callback. Keep
        // the already-rendered first-frame row until a real update or typing;
        // never keep it over a completed word or a typing-state transition.
        if (mStartupSuggestionSeedVisible && mInputLogic.getComposingLength() == 0
                && suggestedWords.isEmpty()
                && (suggestedWords.mInputStyle == SuggestedWords.INPUT_STYLE_PREDICTION
                || suggestedWords.mInputStyle ==
                        SuggestedWords.INPUT_STYLE_BEGINNING_OF_SENTENCE_PREDICTION)) return;
        mStartupSuggestionSeedVisible = false;
        if (suggestedWords.isEmpty()) {
            // Repeated empty callbacks must not renew the original display-only deadline.
            if (mPendingEmptyPredictionClear != null) return;
            // The decoder has no contextual next word yet. Do not tear down
            // the three-slot row for a transient lookup gap after Space.
            // Old labels are DISPLAY ONLY: their tap tags are revoked now, and
            // they disappear after one bounded settle if no new result arrives.
            final SettingsValues values = mSettings.getCurrent();
            if (mInputLogic.getComposingLength() == 0
                    && (suggestedWords.mInputStyle == SuggestedWords.INPUT_STYLE_PREDICTION
                    || suggestedWords.mInputStyle ==
                            SuggestedWords.INPUT_STYLE_BEGINNING_OF_SENTENCE_PREDICTION)
                    && values.needsToLookupSuggestions()
                    && values.mInputAttributes.mIsGeneralTextInput
                    && !values.mIncognitoModeEnabled
                    && !values.isApplicationSpecifiedCompletionsOn()
                    && mSuggestionStripView != null
                    && mSuggestionStripView.holdUnselectablePredictions()) {
                cancelPendingEmptyPredictionClear();
                mInputLogic.setSuggestedWords(suggestedWords);
                final long generation = mEditorSessionGeneration.current();
                mPendingEmptyPredictionClear = () -> {
                    if (generation != mEditorSessionGeneration.current()) return;
                    mPendingEmptyPredictionClear = null;
                    setNeutralSuggestionStrip();
                };
                mHandler.postDelayed(mPendingEmptyPredictionClear, 164L);
                return;
            }
            // avoids showing clipboard suggestion when starting gesture typing
            // should be fine, as there will be another suggestion in a few ms
            // (but not a great style to avoid this visual glitch, maybe revert this commit
            // and replace with sth better)
            if (suggestedWords.mInputStyle != SuggestedWords.INPUT_STYLE_UPDATE_BATCH)
                setNeutralSuggestionStrip();
        } else {
            setSuggestedWords(suggestedWords);
        }
        // Cache the auto-correction in accessibility code so we can speak it if the
        // user
        // touches a key that will insert it.
        AccessibilityUtils.Companion.getInstance().setAutoCorrection(suggestedWords);
    }

    public boolean isBackspaceSuggestionHoldActive() {
        return mBackspaceSuggestionHold.isActive(mEditorSessionGeneration.current());
    }

    private void beginBackspaceSuggestionHold() {
        final SettingsValues values = mSettings.getCurrent();
        if (!values.needsToLookupSuggestions() || values.isApplicationSpecifiedCompletionsOn()
                || values.mInputAttributes.mVaultPrivateEditor || values.mInputAttributes.mIsPasswordField
                || values.mInputAttributes.mNoLearning
                || values.mIncognitoModeEnabled || mInlineProviderViewActive
                || !values.mInputAttributes.mIsGeneralTextInput || mSuggestionStripView == null
                || !isInputViewShown()) {
            cancelBackspacePresentation();
            return;
        }
        if (!isBackspaceSuggestionHoldActive()) {
            if (!mSuggestionStripView.holdBackspaceFrame()) return;
            cancelPendingEmptyPredictionClear();
        }
        // Every delete invalidates any old lookup, including the one in flight.
        mHandler.cancelUpdateSuggestionStrip();
        mHandler.cancelResumeSuggestions();
        mBackspaceSuggestionHold.noteDelete(mEditorSessionGeneration.current());
        mHandler.removeCallbacks(mSettleBackspaceSuggestions);
        mHandler.removeCallbacks(mExpireBackspaceFrame);
        mHandler.postDelayed(mSettleBackspaceSuggestions, BackspaceSuggestionHold.SETTLE_MS);
        mHandler.postDelayed(mExpireBackspaceFrame, BackspaceSuggestionHold.SETTLE_MS
                + BackspaceSuggestionHold.RECOVERY_GRACE_MS);
    }

    private void cancelBackspaceSuggestionHold() {
        mBackspaceSuggestionHold.clear();
        mHandler.removeCallbacks(mSettleBackspaceSuggestions);
    }

    private void cancelBackspacePresentation() {
        cancelBackspaceSuggestionHold();
        mBackspaceSuggestionHold.clearRecovery();
        mHandler.removeCallbacks(mExpireBackspaceFrame);
        cancelPendingEmptyPredictionClear();
        if (mSuggestionStripView != null) mSuggestionStripView.discardHeldBackspaceFrame();
    }

    private void expireBackspaceFrame() {
        final boolean recover = mSuggestionStripView != null
                && mBackspaceSuggestionHold.canRecover(mEditorSessionGeneration.current(),
                        mSuggestionStripView.hasHeldBackspaceFrame());
        mBackspaceSuggestionHold.clearRecovery();
        if (!recover || mIsDestroyed) return;
        // A fresh decoder callback or prefix preview has already revoked the held
        // marker. Otherwise a rejected/absent result cannot leave stale disabled words.
        if (mSuggestionStripView.discardHeldBackspaceFrame() && isInputViewShown()
                && mSuggestionStripView.isShown()) {
            cancelPendingEmptyPredictionClear();
            setNeutralSuggestionStrip();
        }
    }

    private void settleBackspaceSuggestions() {
        if (!isBackspaceSuggestionHoldActive()) return;
        cancelBackspaceSuggestionHold();
        if (!mIsDestroyed && isInputViewShown()) {
            // No intermediate deleted prefixes are published. Resume with exactly the
            // current composition, using the existing guarded asynchronous pipeline.
            mHandler.postUpdateSuggestionStrip(SuggestedWords.INPUT_STYLE_TYPING);
        }
    }

    private void cancelPendingEmptyPredictionClear() {
        if (mPendingEmptyPredictionClear == null) return;
        mHandler.removeCallbacks(mPendingEmptyPredictionClear);
        mPendingEmptyPredictionClear = null;
    }

    @Override
    public void showSuggestionStrip() {
        if (hasSuggestionStripView()) {
            mSuggestionStripView.setToolbarVisibility(false);
        }
    }

    // Called from {@link SuggestionStripView} through the {@link
    // SuggestionStripView#Listener}
    // interface
    @Override
    public void pickSuggestionManually(final SuggestedWordInfo suggestionInfo) {
        mClipboardHistoryManager.onSmartSnippetTyping();
        // A deliberate tap is observable; it is NOT proof that the prediction was correct.
        // Never count interactions in incognito, password or non-prose editor fields.
        if (helium314.keyboard.keyboard.emoji.EmojiContextEligibility.isEligible(
                getCurrentInputEditorInfo(), mSettings.getCurrent().mIncognitoModeEnabled)) {
            helium314.keyboard.latin.brain.BrainPerformanceMetrics.recordManualTap(
                    suggestionInfo.isEmoji());
        }
        if (suggestionInfo.isEmoji()) {
            final InputTransaction emojiTransaction = mInputLogic.onInsertEmojiSuggestion(
                    mSettings.getCurrent(), suggestionInfo.mWord,
                    mKeyboardSwitcher.getKeyboardShiftMode(), mHandler);
            updateStateAfterInputTransaction(emojiTransaction);
            if (helium314.keyboard.keyboard.emoji.EmojiContextEligibility.isEligible(
                    getCurrentInputEditorInfo(), mSettings.getCurrent().mIncognitoModeEnabled)) {
                final EmojiPalettesView emojiPalettesView = mKeyboardSwitcher.getEmojiPalettesView();
                if (emojiPalettesView != null) {
                    emojiPalettesView.addRecentEmoji(suggestionInfo.mWord);
                } else {
                    // The Emoji panel is lazy. A strip-only Emoji selection
                    // still teaches the SAME context model as an Emoji-page tap.
                    CharSequence preceding = null;
                    try {
                        final android.view.inputmethod.InputConnection connection =
                                getCurrentInputConnection();
                        if (connection != null) preceding = connection.getTextBeforeCursor(160, 0);
                    } catch (RuntimeException ignored) { // Never interrupt the insertion.
                    }
                    BrSuggestionBrain.learnEmoji(this, this, getCurrentInputEditorInfo(),
                            mSettings.getCurrent(), preceding, suggestionInfo.mWord);
                    EmojiPalettesView.AdaptiveEmojiEngine.recordEmojiUsage(this, suggestionInfo.mWord);
                }
            }
            return;
        }
        final InputTransaction completeInputTransaction = mInputLogic.onPickSuggestionManually(
                mSettings.getCurrent(), suggestionInfo,
                mKeyboardSwitcher.getKeyboardShiftMode(),
                mKeyboardSwitcher.getCurrentKeyboardScript(),
                mHandler);
        updateStateAfterInputTransaction(completeInputTransaction);
    }

    /**
     * Checks if a recent clipboard suggestion is available. If available, it is set
     * in suggestion strip.
     * returns whether a clipboard suggestion has been set.
     */
    public boolean tryShowClipboardSuggestion() {
        if (!hasSuggestionStripView() || helium314.keyboard.compat.IsLockedCompatKt.isDeviceLocked(this)) {
            mClipboardHistoryManager.releaseClipboardAccessory();
            return false;
        }
        if (WhatsAppVaultPolicy.isPrivateEditor(KtxKt.prefs(this), getCurrentInputEditorInfo())) {
            mClipboardHistoryManager.releaseClipboardAccessory();
            return false;
        }
        if (!AccessoryPriorityPolicy.canReplaceVisible(mInlineProviderViewActive,
                AccessoryPriorityPolicy.Incoming.CLIPBOARD)) {
            mClipboardHistoryManager.releaseClipboardAccessory();
            return false;
        }
        final View clipboardView = mClipboardHistoryManager.getClipboardSuggestionView(getCurrentInputEditorInfo(),
                mSuggestionStripView);
        if (clipboardView != null) {
            mSuggestionStripView.setExternalSuggestionView(clipboardView, false);
            return true;
        }
        return false;
    }

    // This will first try showing a clipboard suggestion. On success, the toolbar
    // will be hidden
    // if the "Auto hide toolbar" is enabled. Otherwise, an empty suggestion strip
    // (if prediction
    // is enabled) or punctuation suggestions (if it's disabled) will be set.
    // Then, the toolbar will be shown automatically if the relevant setting is
    // enabled
    // and there is a selection of text or it's the start of a line.
    @Override
    public void setNeutralSuggestionStrip() {
        if (mInlineProviderViewActive || isBackspaceSuggestionHoldActive()) return;
        final SettingsValues currentSettings = mSettings.getCurrent();
        if (tryShowClipboardSuggestion()) {
            // clipboard suggestion has been set
            if (hasSuggestionStripView() && currentSettings.mAutoHideToolbar)
                mSuggestionStripView.setToolbarVisibility(false);
            return;
        }
        final SuggestedWords neutralSuggestions = currentSettings.mSuggestPunctuation
                ? currentSettings.mPunctuationSuggestions
                : SuggestedWords.getEmptyInstance();
        setSuggestedWords(neutralSuggestions);
        if (hasSuggestionStripView() && currentSettings.mAutoShowToolbar) {
            final int codePointBeforeCursor = mInputLogic.mConnection.getCodePointBeforeCursor();
            if (mInputLogic.mConnection.hasSelection()
                    || codePointBeforeCursor == Constants.NOT_A_CODE
                    || codePointBeforeCursor == Constants.CODE_ENTER) {
                mSuggestionStripView.setToolbarVisibility(true);
            }
        }
    }

    @Override
    public void removeSuggestion(final String word) {
        mDictionaryFacilitator.removeWord(word);
        mInputLogic.mSuggest.clearNextWordSuggestionsCache();
    }

    @Override
    public void removeExternalSuggestions() {
        ++mInlineRenderGeneration;
        mInlineProviderViewActive = false;
        setNeutralSuggestionStrip();
        mHandler.postResumeSuggestions(false);
    }

    private void loadKeyboard() {
        // Since we are switching languages, the most urgent thing is to let the
        // keyboard graphics
        // update. LoadKeyboard does that, but we need to wait for buffer flip for it to
        // be on
        // the screen. Anything we do right now will delay this, so wait until the next
        // frame
        // before we do the rest, like reopening dictionaries and updating suggestions.
        // So we
        // post a message.
        mHandler.postReopenDictionaries();
        loadSettings();
        if (mKeyboardSwitcher.getMainKeyboardView() != null) {
            // Reload keyboard because the current language has been changed.
            mKeyboardSwitcher.reloadMainKeyboard();
        }
    }

    /**
     * After an input transaction has been executed, some state must be updated.
     * This includes
     * the shift state of the keyboard and suggestions. This method looks at the
     * finished
     * inputTransaction to find out what is necessary and updates the state
     * accordingly.
     *
     * @param inputTransaction The transaction that has been executed.
     */
    private void updateStateAfterInputTransaction(final InputTransaction inputTransaction) {
        Trace.beginSection("LatinIME#updateStateAfterInput");
        try {
            switch (inputTransaction.getRequiredShiftUpdate()) {
                case InputTransaction.SHIFT_UPDATE_LATER -> mHandler.postUpdateShiftState();
                case InputTransaction.SHIFT_UPDATE_NOW -> mKeyboardSwitcher
                        .requestUpdatingShiftState(getCurrentAutoCapsState(), getCurrentRecapitalizeState());
                default -> {
                } // SHIFT_NO_UPDATE
            }
            if (inputTransaction.requiresUpdateSuggestions()) {
                final int inputStyle;
                if (inputTransaction.getEvent().isSuggestionStripPress()) {
                    // Suggestion strip press: no input.
                    inputStyle = SuggestedWords.INPUT_STYLE_NONE;
                } else if (inputTransaction.getEvent().isGesture()) {
                    inputStyle = SuggestedWords.INPUT_STYLE_TAIL_BATCH;
                } else {
                    inputStyle = SuggestedWords.INPUT_STYLE_TYPING;
                }
                mHandler.postUpdateSuggestionStrip(inputStyle);
            }
            if (inputTransaction.didAffectContents()) {
                mSubtypeState.setCurrentSubtypeHasBeenUsed();
            }
        } finally {
            Trace.endSection();
        }
    }

    public void hapticAndAudioFeedback(final int code, final int repeatCount,
            final HapticEvent hapticEvent) {
        final MainKeyboardView keyboardView = mKeyboardSwitcher.getMainKeyboardView();
        if (keyboardView != null && keyboardView.isInDraggingFinger()) {
            // No need to feedback while finger is dragging.
            return;
        }
        if (repeatCount > 0) {
            // No need to feedback when repeat delete/cursor keys will have no effect.
            switch (code) {
                case KeyCode.DELETE, KeyCode.ARROW_LEFT, KeyCode.ARROW_UP, KeyCode.WORD_LEFT, KeyCode.PAGE_UP:
                    if (!mInputLogic.mConnection.canDeleteCharacters())
                        return;
                    break;
                case KeyCode.ARROW_RIGHT, KeyCode.ARROW_DOWN, KeyCode.WORD_RIGHT, KeyCode.PAGE_DOWN:
                    if (!mInputLogic.mConnection.hasTextAfterCursor())
                        return;
                    break;
            }
            // TODO: Use event time that the last feedback has been generated instead of
            // relying on
            // a repeat count to thin out feedback.
            if (repeatCount % PERIOD_FOR_AUDIO_AND_HAPTIC_FEEDBACK_IN_KEY_REPEAT == 0) {
                return;
            }
        }
        final AudioAndHapticFeedbackManager feedbackManager = AudioAndHapticFeedbackManager.getInstance();

        feedbackManager.performHapticFeedback(keyboardView, hapticEvent);
        feedbackManager.performAudioFeedback(code, hapticEvent);
    }

    // Hooks for hardware keyboard
    @Override
    public boolean onKeyDown(final int keyCode, final KeyEvent keyEvent) {
        if (keyCode == KeyEvent.KEYCODE_BACK && mClipboardHistoryManager.hasSmartSnippetScene()) return true;
        if (keyCode == KeyEvent.KEYCODE_BACK && mKeyboardSwitcher.isResizeModeActive()) {
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_BACK
                && (mKeyboardSwitcher.isShowingKlipyPalettes() || mKeyboardSwitcher.isShowingEmojiPalettes())) {
            return true;
        }
        if (mKeyboardActionListener.onKeyDown(keyCode, keyEvent))
            return true;
        return super.onKeyDown(keyCode, keyEvent);
    }

    @Override
    public boolean onKeyUp(final int keyCode, final KeyEvent keyEvent) {
        if (keyCode == KeyEvent.KEYCODE_BACK && mClipboardHistoryManager.handleSmartSnippetBack()) return true;
        if (keyCode == KeyEvent.KEYCODE_BACK && mKeyboardSwitcher.handleResizeOverlayBack()) {
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_BACK && mKeyboardSwitcher.isShowingEmojiPalettes()) {
            final EmojiPalettesView emojiView = mKeyboardSwitcher.getEmojiPalettesView();
            if (emojiView != null && emojiView.handleBackPress()) {
                return true;
            }
            mKeyboardSwitcher.setAlphabetKeyboard();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_BACK && mKeyboardSwitcher.isShowingKlipyPalettes()) {
            final KlipyPalettesView klipyView = mKeyboardSwitcher.getKlipyPalettesView();
            if (klipyView != null) {
                if (!klipyView.handleBackPress()) {
                    mKeyboardSwitcher.setAlphabetKeyboard();
                }
                return true;
            }
        }
        if (mKeyboardActionListener.onKeyUp(keyCode, keyEvent))
            return true;
        return super.onKeyUp(keyCode, keyEvent);
    }

    // onKeyDown and onKeyUp are the main events we are interested in. There are two
    // more events
    // related to handling of hardware key events that we may want to implement in
    // the future:
    // boolean onKeyLongPress(final int keyCode, final KeyEvent event);
    // boolean onKeyMultiple(final int keyCode, final int count, final KeyEvent
    // event);

    // receive ringer mode change.
    private final BroadcastReceiver mRingerModeChangeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(final Context context, final Intent intent) {
            final String action = intent.getAction();
            if (AudioManager.RINGER_MODE_CHANGED_ACTION.equals(action) ||
                    android.app.NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED.equals(action)) {
                updateDoNotDisturbState(context);
            }
        }
    };

    private static void updateDoNotDisturbState(final Context context) {
        final boolean dnd;
        try {
            dnd = android.provider.Settings.Global.getInt(
                    context.getContentResolver(), "zen_mode") != 0;
        } catch (android.provider.Settings.SettingNotFoundException e) {
            // Fail closed: if Android cannot tell us the current interruption
            // filter, suppress ordinary key haptics until the next state update.
            Log.w(TAG, "zen_mode setting not found, assuming DND is active");
            AudioAndHapticFeedbackManager.getInstance().onRingerModeChanged(true);
            return;
        }
        Log.i(TAG, "zen_mode active: " + dnd);
        AudioAndHapticFeedbackManager.getInstance().onRingerModeChanged(dnd);
    }

    private android.view.WindowManager mBlurCapabilityManager;
    private java.util.function.Consumer<Boolean> mBlurCapabilityListener;
    private Boolean mLastBlurCapability;
    private int mBlurListenerGeneration;
    private void startCrossWindowBlurListener() {
        if (!BuildConfig.COMPATIBILITY_EDITION || Build.VERSION.SDK_INT < 31 || mBlurCapabilityListener != null) return;
        try {
            mBlurCapabilityManager = getSystemService(android.view.WindowManager.class);
            if (mBlurCapabilityManager == null) return;
            mLastBlurCapability = mBlurCapabilityManager.isCrossWindowBlurEnabled();
            final int generation = ++mBlurListenerGeneration;
            mBlurCapabilityListener = enabled -> {
                if (generation != mBlurListenerGeneration || java.util.Objects.equals(mLastBlurCapability, enabled)) return;
                mLastBlurCapability = enabled;
                if (!mIsDestroyed && mInputView != null && isInputViewShown())
                    FrostedGlassHelper.configureFrostedGlass(this, mInputView, FrostedGlassHelper.isFrostedTheme(this));
            };
            mBlurCapabilityManager.addCrossWindowBlurEnabledListener(getMainExecutor(), mBlurCapabilityListener);
        } catch (RuntimeException ignored) { stopCrossWindowBlurListener(); }
    }
    private void stopCrossWindowBlurListener() {
        ++mBlurListenerGeneration;
        if (Build.VERSION.SDK_INT >= 31 && mBlurCapabilityManager != null && mBlurCapabilityListener != null) {
            try { mBlurCapabilityManager.removeCrossWindowBlurEnabledListener(mBlurCapabilityListener); }
            catch (RuntimeException ignored) { }
        }
        mBlurCapabilityListener = null;
        mBlurCapabilityManager = null;
        mLastBlurCapability = null;
    }

    private final BroadcastReceiver mPowerSaveModeChangeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(final Context context, final Intent intent) {
            if (Intent.ACTION_BATTERY_CHANGED.equals(intent.getAction())) {
                if (!BuildConfig.COMPATIBILITY_EDITION || !VisualPowerPolicy.updateBattery(intent)) return;
            } else if (!PowerManager.ACTION_POWER_SAVE_MODE_CHANGED.equals(intent.getAction())) {
                return;
            }
            if (mInputView == null || !isInputViewShown()) {
                return;
            }
            FrostedGlassHelper.configureFrostedGlass(
                    LatinIME.this,
                    mInputView,
                    FrostedGlassHelper.isFrostedTheme(LatinIME.this));
        }
    };

    public ClipboardHistoryManager getClipboardHistoryManager() {
        return mClipboardHistoryManager;
    }

    void launchSettings() {
        if (helium314.keyboard.compat.IsLockedCompatKt.isDeviceLocked(this)) return;
        mInputLogic.commitTyped(mSettings.getCurrent(), LastComposedWord.NOT_A_SEPARATOR);
        requestHideSelf(0);
        final MainKeyboardView mainKeyboardView = mKeyboardSwitcher.getMainKeyboardView();
        if (mainKeyboardView != null) {
            mainKeyboardView.closing();
        }
        final Intent intent = new Intent();
        intent.setClass(LatinIME.this, SettingsActivity2.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(intent);
    }

    private int mLastKeyboardHeight = 0;

    public void launchEmojiSearch() {
        mKeyboardSwitcher.openEmojiSearch();
    }

    public boolean isEmojiSearch() {
        final EmojiPalettesView emojiPalettesView = mKeyboardSwitcher.getEmojiPalettesView();
        return emojiPalettesView != null && emojiPalettesView.isSearchMode();
    }

    public void dumpDictionaryForDebug(final String dictName) {
        if (!mDictionaryFacilitator.isActive()) {
            resetDictionaryFacilitatorIfNecessary();
        }
        mDictionaryFacilitator.dumpDictionaryForDebug(dictName);
    }

    public void debugDumpStateAndCrashWithException(final String context) {
        final SettingsValues settingsValues = mSettings.getCurrent();
        String s = settingsValues.toString() + "\nAttributes : " + settingsValues.mInputAttributes +
                "\nContext : " + context;
        throw new RuntimeException(s);
    }

    @Override
    protected void dump(final FileDescriptor fd, final PrintWriter fout, final String[] args) {
        super.dump(fd, fout, args);

        final Printer p = new PrintWriterPrinter(fout);
        p.println("LatinIME state :");
        p.println("  VersionCode = " + BuildConfig.VERSION_CODE);
        p.println("  VersionName = " + BuildConfig.VERSION_NAME);
        final Keyboard keyboard = mKeyboardSwitcher.getKeyboard();
        final int keyboardMode = keyboard != null ? keyboard.mId.mMode : -1;
        p.println("  Keyboard mode = " + keyboardMode);
        final SettingsValues settingsValues = mSettings.getCurrent();
        p.println(settingsValues.dump());
        p.println(mDictionaryFacilitator.dump(this));
    }

    // slightly modified from Simple Keyboard:
    // https://github.com/rkkr/simple-keyboard/blob/master/app/src/main/java/rkr/simplekeyboard/inputmethod/latin/LatinIME.java
    @SuppressWarnings("deprecation")
    private void setNavigationBarColor() {
        final SettingsValues settingsValues = mSettings.getCurrent();
        if (!settingsValues.mCustomNavBarColor)
            return;
        final int color = settingsValues.mColors.get(ColorType.NAVIGATION_BAR);
        final Window window = getWindow().getWindow();
        if (window == null)
            return;
        mOriginalNavBarColor = window.getNavigationBarColor();
        window.setNavigationBarColor(color);

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O)
            return;
        final View view = window.getDecorView();
        mOriginalNavBarFlags = view.getSystemUiVisibility();
        if (ColorUtilKt.isBrightColor(color)) {
            view.setSystemUiVisibility(mOriginalNavBarFlags | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        } else {
            view.setSystemUiVisibility(mOriginalNavBarFlags & ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
    }

    @SuppressWarnings("deprecation")
    private void clearNavigationBarColor() {
        final SettingsValues settingsValues = mSettings.getCurrent();
        if (!settingsValues.mCustomNavBarColor)
            return;
        final Window window = getWindow().getWindow();
        if (window == null) {
            return;
        }
        window.setNavigationBarColor(mOriginalNavBarColor);

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O)
            return;
        final View view = window.getDecorView();
        view.setSystemUiVisibility(mOriginalNavBarFlags);
    }

    // On HUAWEI devices with Android 12: a white bar may appear in landscape mode
    // (issue #231)
    // We therefore need to make the color of the status bar transparent
    private void workaroundForHuaweiStatusBarIssue() {
        final Window window = getWindow().getWindow();
        if (window == null) {
            return;
        }
        if (Build.VERSION.SDK_INT == Build.VERSION_CODES.S && Build.MANUFACTURER.equals("HUAWEI")) {
            window.setStatusBarColor(Color.TRANSPARENT);
        }
    }

    @SuppressLint("SwitchIntDef")
    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        switch (level) {
            case TRIM_MEMORY_RUNNING_LOW, TRIM_MEMORY_RUNNING_CRITICAL, TRIM_MEMORY_COMPLETE -> {
                KeyboardLayoutSet.onSystemLocaleChanged(); // clears caches, nothing else
                mKeyboardSwitcher.trimMemory();
            }
            // deallocateMemory always called on hiding, and should not be called when
            // showing
        }
    }

}
