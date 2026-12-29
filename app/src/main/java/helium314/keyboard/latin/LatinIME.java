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
import android.graphics.drawable.GradientDrawable;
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
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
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
import helium314.keyboard.latin.brain.BrContextPolicy;
import helium314.keyboard.latin.brain.PersonalFieldPolicy;
import helium314.keyboard.latin.brain.PersonalLearningVault;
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
import helium314.keyboard.latin.settings.AppProfileStore;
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
import helium314.keyboard.latin.utils.SwipeDiagnostics;
import helium314.keyboard.latin.utils.PredictionDiagnostics;
import helium314.keyboard.latin.utils.PerformanceDay;
import helium314.keyboard.latin.voice.AdaptiveVoiceRetention;
import helium314.keyboard.latin.utils.SwipeTestSession;
import helium314.keyboard.keyboard.PointerTracker;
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
    private final ChatGptVoiceSuggestionStability mSuggestionOrigin = new ChatGptVoiceSuggestionStability();
    private final Runnable mSettleExternalHostEdit = this::settleExternalHostEdit;
    private long mVisiblePredictionRefreshGeneration = -1L;
    private final Runnable mRefreshVisiblePredictions = this::refreshVisiblePredictions;
    private long mEditorFocusEpoch;
    private java.util.List<PersonalLearningVault.Entry> mPersonalEntries = java.util.Collections.emptyList();
    private boolean mPersonalFieldEdited;
    private long mPersonalSubmissionEditor = -1;
    private Intent mProtonPassIntent;
    private long mProtonPassEditor = -1;
    private long mVaultSelectionEpoch;
    private long mVaultUidEditorEpoch = -1;
    private int mVaultCheckedUid = -1;
    private boolean mVaultUidVerified;
    public long getVaultSelectionEpoch() { return mVaultSelectionEpoch; }
    // Android owns the request session (which may span multiple focused fields).
    // Only a delivered response is bound to our editor epoch and render generation.
    private List<InlineSuggestion> mPendingInlineSuggestions;
    private long mPendingInlineEpoch = -1;
    private long mInlineEditorViewReadyEpoch = -1;
    private String mLastPredictionReason = "";

    private void notePredictionReason(final String reason) {
        PredictionDiagnostics.prediction(reason, mDictionaryFacilitator.hasAtLeastOneInitializedMainDictionary(),
                suppressWordSuggestions(), mInlineProviderViewActive);
        if (!reason.equals(mLastPredictionReason)) {
            mLastPredictionReason = reason;
            Log.d(TAG, "prediction_state=" + reason);
        }
    }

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
    private AlertDialog mAudioRecoveryDialog;
    private helium314.keyboard.latin.snippets.SnippetInputDock mVoiceRecoveryEditDock;

    private final boolean mIsHardwareAcceleratedDrawingEnabled;

    private GestureConsumer mGestureConsumer = GestureConsumer.NULL_GESTURE_CONSUMER;

    private final ClipboardHistoryManager mClipboardHistoryManager = new ClipboardHistoryManager(this);
    private final TextToolsController mTextTools = new TextToolsController(this);
    public void requestContextualTextActions() { mTextTools.request(); }
    public boolean canRequestDraftFix() {
        return mInputLogic != null && mSettings.getCurrent() != null
                && !mOfflineDictation.isForegroundActive() && !mSuggestionOrigin.isBoardActive()
                && mInputLogic.canRequestDraftFix();
    }
    public boolean canShowDraftFix() {
        return canRequestDraftFix() && mInputLogic.canShowDraftFix() && !mInlineProviderViewActive
                && !mClipboardHistoryManager.hasActiveSmartPaste() && !suppressWordSuggestions();
    }
    public void requestDraftFix() { if (canShowDraftFix()) mTextTools.requestFix(); }

    private static final class ContextualRepaste {
        final long epoch,deadline,voiceId;
        final InputConnection connection;
        final char[] clipboardText;
        boolean suppressed;
        int renderedStart=-1;
        ContextualRepaste(long epoch,long deadline,long voiceId,InputConnection connection,String text) {
            this.epoch=epoch;this.deadline=deadline;this.voiceId=voiceId;this.connection=connection;
            clipboardText=text==null?null:text.toCharArray();
        }
        void erase() { if(clipboardText!=null) java.util.Arrays.fill(clipboardText,'\0'); }
    }
    private ContextualRepaste mContextualRepaste;
    private final Runnable mContextualRepasteExpiry=this::clearContextualRepaste;
    public void clearContextualRepaste() {
        final ContextualRepaste old=mContextualRepaste;
        mContextualRepaste=null;
        if(old!=null) old.erase();
        mHandler.removeCallbacks(mContextualRepasteExpiry);
        if(mSuggestionStripView!=null) mSuggestionStripView.clearEditorAccessoryIfLabel(R.string.board_context_repaste);
    }
    public void invalidateClipboardRepaste() {
        if(mContextualRepaste!=null && mContextualRepaste.voiceId<0) clearContextualRepaste();
    }
    private boolean repasteCurrent(ContextualRepaste receipt) {
        return receipt!=null && receipt==mContextualRepaste
                && android.os.SystemClock.elapsedRealtime()<receipt.deadline
                && receipt.epoch==editorGeneration() && receipt.connection==getCurrentInputConnection()
                && mayUseContextualEditing();
    }
    private void installRepaste(ContextualRepaste receipt) {
        clearContextualRepaste();
        mContextualRepaste=receipt;
        mHandler.postDelayed(mContextualRepasteExpiry,
                Math.max(0,receipt.deadline-android.os.SystemClock.elapsedRealtime()));
    }
    private void rememberClipboardRepaste(String text,long epoch,InputConnection connection) {
        if(text==null || text.isEmpty() || text.length()>8192 || !mayUseContextualEditing()
                || epoch!=editorGeneration() || connection!=getCurrentInputConnection()) return;
        installRepaste(new ContextualRepaste(epoch,android.os.SystemClock.elapsedRealtime()+60_000L,-1,connection,text));
    }
    private void rememberVoiceRepaste(String text,long epoch,InputConnection connection) {
        if(!mayUseContextualEditing() || epoch!=editorGeneration() || connection!=getCurrentInputConnection()) return;
        final java.util.List<helium314.keyboard.latin.voice.RecoveredTranscript> items=mClipboardHistoryManager.getRecoveredTranscripts();
        if(items.isEmpty() || !items.get(0).getText().equals(text)) return;
        final helium314.keyboard.latin.voice.RecoveredTranscript item=items.get(0);
        installRepaste(new ContextualRepaste(epoch,item.getTimestamp()+60_000L,item.getId(),connection,null));
    }
    private boolean refreshContextualRepaste() {
        final ContextualRepaste receipt=mContextualRepaste;
        if(receipt==null || mSuggestionStripView==null) return false;
        if(!repasteCurrent(receipt)) { clearContextualRepaste();return false; }
        if(!isInputViewShown() || mInlineProviderViewActive || mSuggestionStripView.hasHigherPriorityEditorAccessory()
                || mClipboardHistoryManager.hasActiveSmartPaste()) return false;
        if(receipt.suppressed && cachedSmartSnippetBoundary()==0) return false;
        final int start=mInputLogic.mConnection.getExpectedSelectionStart();
        if(start<0 || start!=mInputLogic.mConnection.getExpectedSelectionEnd() || smartPasteIsComposing()) {
            mSuggestionStripView.clearEditorAccessoryIfLabel(R.string.board_context_repaste);
            return false;
        }
        if(receipt.renderedStart==start && mSuggestionStripView.isTimedEditorAccessoryCurrent(
                R.string.board_context_repaste,receipt.deadline)) return true;
        receipt.renderedStart=start;
        return mSuggestionStripView.showTimedEditorAccessory(R.drawable.ic_board_context_repaste,
                R.string.board_context_repaste,receipt.deadline,() -> {
                    if(!repasteCurrent(receipt) || !isInputViewShown() || mInlineProviderViewActive
                            || start!=mInputLogic.mConnection.getExpectedSelectionStart()
                            || start!=mInputLogic.mConnection.getExpectedSelectionEnd() || smartPasteIsComposing()) return;
                    if(receipt.voiceId>=0) {
                        final helium314.keyboard.latin.voice.RecoveredTranscript item=mClipboardHistoryManager.getRecoveredTranscript(receipt.voiceId);
                        if(item==null) { clearContextualRepaste();return; }
                        commitClipboardTextInternal(item.getText(),receipt.epoch,receipt.connection,true,false);
                    } else {
                        commitClipboardTextInternal(new String(receipt.clipboardText),receipt.epoch,receipt.connection,true,false);
                    }
                    if(repasteCurrent(receipt)) { receipt.suppressed=true; receipt.renderedStart=-1; }
                },this::clearContextualRepaste);
    }

    public void clearVerifiedEditAccessory() {
        if (mSuggestionStripView == null) return;
        mSuggestionStripView.clearEditorAccessoryIfLabel(R.string.board_context_undo);
        mSuggestionStripView.clearEditorAccessoryIfLabel(R.string.board_context_redo);
        mSuggestionStripView.clearEditorAccessoryIfLabel(R.string.board_context_undo_cut);
        mSuggestionStripView.clearEditorAccessoryIfLabel(R.string.board_context_undo_delete);
        mSuggestionStripView.clearEditorAccessoryIfLabel(R.string.board_context_undo_paste);
        mSuggestionStripView.clearEditorAccessoryIfLabel(R.string.board_context_undo_dictation);
        mSuggestionStripView.clearEditorAccessoryIfLabel(R.string.board_context_undo_correction);
        mSuggestionStripView.clearEditorAccessoryIfLabel(R.string.board_context_undo_replacement);
        if(mContextualRepaste!=null) mHandler.post(this::refreshContextualRepaste);
    }

    public boolean showVerifiedEditAccessory(final boolean redo, final InputLogic.ContextEditKind kind, final long deadline, final long receiptId) {
        if (mSuggestionStripView == null || mInlineProviderViewActive || !isInputViewShown()
                || !mayUseContextualEditing()) return false;
        final long epoch = editorGeneration();
        final android.view.inputmethod.InputConnection ic = getCurrentInputConnection();
        int icon = R.drawable.ic_undo, label = R.string.board_context_undo;
        if (redo) { icon=R.drawable.ic_board_context_redo_sparkles;label=R.string.board_context_redo; }
        else switch(kind) {
            case CUT: icon=R.drawable.ic_board_context_undo_cut;label=R.string.board_context_undo_cut;break;
            case DELETION: icon=R.drawable.ic_board_context_undo_delete;label=R.string.board_context_undo_delete;break;
            case PASTE: icon=R.drawable.ic_board_context_undo_paste;label=R.string.board_context_undo_paste;break;
            case DICTATION: icon=R.drawable.ic_board_context_undo_dictation;label=R.string.board_context_undo_dictation;break;
            case CORRECTION: icon=R.drawable.ic_board_context_undo_correction;label=R.string.board_context_undo_correction;break;
            case REPLACEMENT: icon=R.drawable.ic_board_context_undo_correction;label=R.string.board_context_undo_replacement;break;
            default: break;
        }
        return mSuggestionStripView.showVerifiedEditorAccessory(icon,label,deadline,receiptId, () -> {
                    if (epoch != editorGeneration() || ic != getCurrentInputConnection()
                            || !isInputViewShown() || mInlineProviderViewActive
                            || android.os.SystemClock.elapsedRealtime()>=deadline
                            || !mayUseContextualEditing()) return;
                    final InputTransaction tx = mInputLogic.contextualVerifiedEdit(redo,
                            mKeyboardSwitcher.getKeyboardShiftMode(),receiptId);
                    if (tx != null) updateStateAfterInputTransaction(tx);
                }, !redo && kind==InputLogic.ContextEditKind.PASTE && mInputLogic.hasRecentPasteCleanup()
                    ? mInputLogic::openRecentPasteCleanup : null);
    }

    /** Voice failure occupies the same strip slot, never the footer or an extra button. */
    public void clearVoiceRetryAccessory() {
        if (mSuggestionStripView == null) return;
        mSuggestionStripView.clearEditorAccessoryIfLabel(R.string.board_context_voice_retry);
        mSuggestionStripView.clearEditorAccessoryIfLabel(R.string.board_context_voice_reinsert);
    }

    public void showVoiceRetryAccessory(final String recoverableText) {
        // Keep only the repository ID in the callback, not a second transcript.
        long recoveredId = -1;
        if (recoverableText != null && !recoverableText.isEmpty()
                && mSuggestionStripView != null && !mInlineProviderViewActive && isInputViewShown()
                && mayUseTransientCorrectionMemory(mSettings.getCurrent())) {
            mClipboardHistoryManager.rememberFinalVoiceTranscript(recoverableText);
            final java.util.List<helium314.keyboard.latin.voice.RecoveredTranscript> items =
                    mClipboardHistoryManager.getRecoveredTranscripts();
            if (!items.isEmpty() && items.get(0).getText().equals(recoverableText))
                recoveredId = items.get(0).getId();
        }
        showVoiceRetryAccessoryForId(recoveredId);
    }

    /** Saved PCM is checked on real lifecycle boundaries, never on each keystroke. */
    public void showRecoveredVoiceAccessory() {
        mOfflineDictation.scanRecovery();
        mOfflineDictation.refreshRecoveryAccessory();
    }

    public boolean isVoiceRecoveryDeviceLocked() {
        return helium314.keyboard.compat.IsLockedCompatKt.isDeviceLocked(this);
    }

    public boolean mayRecoverVoiceAudio() {
        final EditorInfo editor = getCurrentInputEditorInfo();
        final SettingsValues values = mSettings.getCurrent();
        return !mIsDestroyed && isInputViewShown() && mayUseTransientCorrectionMemory(values)
                && editor != null && !BrContextPolicy.classify(editor).isSensitive()
                && !helium314.keyboard.latin.brain.SmartPastePolicy.isOtpEditor(editor)
                && !isCredentialShortcutEditor(editor)
                && !AppProfileStore.get(this, editor.packageName).getPrivateMode();
    }

    /** Restricted-mode transcripts may exist only in RAM in the live editor epoch.
     * Protected credential/vault/OTP contexts never permit recovery. */
    public boolean mayStartVoiceDictation() {
        final EditorInfo editor = getCurrentInputEditorInfo();
        final SettingsValues values = mSettings.getCurrent();
        final android.os.PowerManager power = getSystemService(android.os.PowerManager.class);
        if (mIsDestroyed || !isInputViewShown() || editor == null || values == null
                || getCurrentInputConnection() == null || power == null || !power.isInteractive()
                || isVoiceRecoveryDeviceLocked() || values.mInputAttributes.mIsPasswordField
                || values.mInputAttributes.mVaultPrivateEditor
                || WhatsAppVaultPolicy.isPrivateEditor(KtxKt.prefs(this), editor)
                || BrContextPolicy.classify(editor).isSensitive()
                || helium314.keyboard.latin.brain.SmartPastePolicy.isOtpEditor(editor)
                || isCredentialShortcutEditor(editor)) return false;
        return editor.inputType != 0;
    }

    public boolean mayRecoverVoiceText() {
        final SettingsValues values = mSettings.getCurrent();
        return mayStartVoiceDictation() && values != null && values.mInputAttributes.mIsGeneralTextInput;
    }

    public boolean mayShowVoiceAudioRecovery() {
        return mayRecoverVoiceAudio() && mayShowVoiceRecovery();
    }

    public boolean mayShowVoiceRecovery() {
        final MainKeyboardView keyboard = mKeyboardSwitcher.getMainKeyboardView();
        return mayRecoverVoiceText() && !mInlineProviderViewActive && mPendingInlineSuggestions == null
                && mSuggestionStripView != null && keyboard != null && keyboard.isShown()
                && !mKeyboardSwitcher.isShowingEmojiPalettes() && !mKeyboardSwitcher.isShowingClipboardHistory()
                && !mKeyboardSwitcher.isShowingAiWritingTools() && !mKeyboardSwitcher.isShowingAccessPointMenu()
                && !mKeyboardSwitcher.isShowingKlipyPalettes() && !mKeyboardSwitcher.isResizeOverlayVisible()
                && !mSuggestionStripView.isShowingMoreSuggestionPanel();
    }

    public long voiceRecoverySelectionGeneration() { return mVaultSelectionEpoch; }

    public BoardFooterView voiceRecoveryFooter() {
        return mInputView == null ? null : mInputView.findViewById(R.id.board_footer);
    }

    /** Reuse the footer's privacy guards when invoked from a keyboard popup key. */
    public void toggleIncognitoFromActionKey() {
        final BoardFooterView footer = voiceRecoveryFooter();
        if (footer != null) footer.toggleIncognitoFromActionKey();
    }

    public boolean showAudioRecoveryAccessory(final String key, final boolean processing,
            final long deadline, final Runnable action, final Runnable discard) {
        return (key.startsWith("text:") ? mayShowVoiceRecovery() : mayShowVoiceAudioRecovery())
                && mSuggestionStripView.showAudioRecoveryAccessory(
                key, processing, deadline, action, discard);
    }

    public void clearAudioRecoveryAccessory() {
        if (mSuggestionStripView != null) mSuggestionStripView.clearAudioRecoveryAccessory();
    }

    public void refreshAudioRecoveryAccessory() {
        mOfflineDictation.refreshRecoveryAccessory();
    }
    public boolean hasSavedVoiceAudio() { return mOfflineDictation.hasSavedAudio(); }
    public void scanSavedVoiceAudio() { mOfflineDictation.scanRecovery(); }
    public void notifySavedVoiceAudioChanged() { mClipboardHistoryManager.notifySavedVoiceAudioChanged(); }
    public void discardSavedVoiceAudio() { mOfflineDictation.discardSavedAudio(); }
    public boolean hasVoiceRecoveryChoices() { return !mOfflineDictation.recoveryChoices().isEmpty(); }
    public void openVoiceRecoveryChoices(final boolean discard) {
        if (!mayRecoverVoiceText() || (!mKeyboardSwitcher.isShowingClipboardHistory() && !mayShowVoiceRecovery())) return;
        final var choices = discard ? mOfflineDictation.recoveryChoices() : mOfflineDictation.recoveryOptions();
        if (choices.isEmpty()) return;
        final long epoch = editorGeneration();
        final InputConnection ic = getCurrentInputConnection();
        final int start = mInputLogic.mConnection.getExpectedSelectionStart();
        if (ic == null || start < 0 || start != mInputLogic.mConnection.getExpectedSelectionEnd()) return;
        final String suffix;
        try {
            final CharSequence s = ic.getTextBeforeCursor(32, 0);
            if (s == null) return;
            suffix = s.toString();
        } catch (RuntimeException e) { return; }
        if (mKeyboardSwitcher.isShowingClipboardHistory()) mKeyboardSwitcher.setAlphabetKeyboard();
        mHandler.post(() -> {
            if (!validVoiceRecoveryPickerDestination(ic, epoch, start, suffix) || mInputView == null
                    || mInputView.getWindowToken() == null || isShowingOptionDialog()) {
                android.widget.Toast.makeText(this, R.string.board_voice_destination_changed, android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            final CharSequence[] labels = new CharSequence[choices.size()];
            for (int i = 0; i < labels.length; i++) labels[i] = choices.get(i).getLabel();
            final AlertDialog dialog = new AlertDialog.Builder(this)
                    .setTitle(discard ? R.string.board_voice_discard_choice : R.string.board_voice_recovery_choices)
                    .setItems(labels, (d, which) -> {
                        d.dismiss();
                        mOptionsDialog = null;
                        if (!validVoiceRecoveryPickerDestination(ic, epoch, start, suffix)) {
                            android.widget.Toast.makeText(this, R.string.board_voice_destination_changed, android.widget.Toast.LENGTH_SHORT).show();
                            return;
                        }
                        final String key = choices.get(which).getKey();
                        if (discard) mOfflineDictation.discardChoice(key);
                        else mOfflineDictation.recoverChoice(key);
                    }).setNegativeButton(android.R.string.cancel, null).create();
            final android.view.Window window = dialog.getWindow();
            if (window == null) return;
            final WindowManager.LayoutParams lp = window.getAttributes();
            lp.token = mInputView.getWindowToken();
            lp.type = WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG;
            window.setAttributes(lp);
            window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM | WindowManager.LayoutParams.FLAG_SECURE);
            dialog.setOnDismissListener(d -> { if (mOptionsDialog == dialog) mOptionsDialog = null; });
            try { mOptionsDialog = dialog; dialog.show(); }
            catch (RuntimeException unavailable) { mOptionsDialog = null; }
        });
    }
    private boolean validVoiceRecoveryPickerDestination(final InputConnection ic, final long epoch,
            final int start, final String suffix) {
        if (ic != getCurrentInputConnection() || epoch != editorGeneration() || !mayShowVoiceRecovery()
                || mInputLogic.mConnection.getExpectedSelectionStart() != start
                || mInputLogic.mConnection.getExpectedSelectionEnd() != start) return false;
        try {
            final CharSequence actual = ic.getTextBeforeCursor(32, 0);
            return actual != null && suffix.contentEquals(actual);
        } catch (RuntimeException e) { return false; }
    }
    public void recoverSavedVoiceAudioFromClipboard() {
        if (!mayRecoverVoiceAudio() || !mKeyboardSwitcher.isShowingClipboardHistory()) return;
        final long epoch=editorGeneration(), selection=voiceRecoverySelectionGeneration();
        final InputConnection ic=getCurrentInputConnection();
        mKeyboardSwitcher.setAlphabetKeyboard();
        mHandler.post(() -> {
            if(epoch==editorGeneration() && selection==voiceRecoverySelectionGeneration()
                    && ic==getCurrentInputConnection() && mayShowVoiceAudioRecovery())
                mOfflineDictation.recoverSavedAudio();
        });
    }

    /** Explicit recovery preview, with an isolated local edit mode. No host edit
     * or clipboard operation occurs until the accepted callback revalidates it. */
    public boolean confirmAudioRecoveryInsert(final Runnable accepted, final Runnable rejected) {
        return confirmAudioRecoveryInsert(null, accepted, rejected);
    }

    public boolean confirmAudioRecoveryInsert(final String preview, final Runnable accepted, final Runnable rejected) {
        return confirmAudioRecoveryInsertEditable(preview, preview, ignored -> accepted.run(), rejected);
    }

    public boolean confirmAudioRecoveryInsertEditable(final String preview, final String fullTranscript,
            final java.util.function.Consumer<String> accepted, final Runnable rejected) {
        if (!mayShowVoiceRecovery() || mInputView == null || mInputView.getWindowToken() == null
                || isShowingOptionDialog()) return false;
        final boolean[] confirmed = {false};
        final int density = Math.max(1, (int) getResources().getDisplayMetrics().density);
        final int surface = mSettings.getCurrent().mColors.get(ColorType.MAIN_BACKGROUND);
        final int textColor = mSettings.getCurrent().mColors.get(ColorType.FUNCTIONAL_KEY_TEXT);
        final int accent = mSettings.getCurrent().mColors.get(ColorType.SUGGESTION_AUTO_CORRECT);
        final LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(22 * density, 20 * density, 22 * density, 12 * density);
        final GradientDrawable panelBackground = new GradientDrawable();
        panelBackground.setColor(surface);
        panelBackground.setCornerRadius(24 * density);
        panelBackground.setStroke(Math.max(1, density), 0x557F8FA8);
        panel.setBackground(panelBackground);
        final TextView title = new TextView(this);
        title.setText(R.string.board_voice_recovery_confirm_title);
        title.setTextColor(textColor);
        title.setTextSize(20);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        panel.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        final TextView message = new TextView(this);
        message.setText(R.string.board_voice_recovery_confirm_message);
        message.setTextColor(textColor);
        message.setAlpha(0.82f);
        message.setTextSize(15);
        LinearLayout.LayoutParams messageParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        messageParams.topMargin = 10 * density;
        panel.addView(message, messageParams);
        final String[] selectedPreview = {preview};
        final android.widget.EditText[] localField = {null};
        final long previewEpoch = editorGeneration();
        final InputConnection previewConnection = getCurrentInputConnection();
        final long previewSelection = voiceRecoverySelectionGeneration();
        final java.util.function.BooleanSupplier editAllowed = () -> mayShowVoiceRecovery()
                && previewEpoch == editorGeneration() && previewConnection == getCurrentInputConnection()
                && previewSelection == voiceRecoverySelectionGeneration()
                && mAudioRecoveryDialog != null && mAudioRecoveryDialog.isShowing();
        if (preview != null && !preview.isEmpty()) {
            final android.widget.ScrollView scroll = new android.widget.ScrollView(this);
            final TextView transcript = new TextView(this);
            transcript.setTextColor(textColor);
            transcript.setTextSize(15);
            transcript.setText(preview);
            transcript.setTextIsSelectable(false);
            scroll.addView(transcript);
            final LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 152 * density);
            previewParams.topMargin = 12 * density;
            panel.addView(scroll, previewParams);
            final LinearLayout editActions = new LinearLayout(this);
            editActions.setOrientation(LinearLayout.HORIZONTAL);
            final TextView edit = recoveryAction(R.string.board_voice_recovery_edit, accent, density);
            editActions.addView(edit, new LinearLayout.LayoutParams(0, 44 * density, 1f));
            final TextView full = recoveryAction(R.string.board_voice_recovery_full, textColor, density);
            if (fullTranscript != null && !fullTranscript.equals(preview)) {
                message.setText(R.string.board_voice_recovery_missing_preview);
                editActions.addView(full, new LinearLayout.LayoutParams(0, 44 * density, 1f));
                full.setOnClickListener(v -> {
                    if (!editAllowed.getAsBoolean()) return;
                    final boolean useFull = !fullTranscript.equals(selectedPreview[0]);
                    selectedPreview[0] = useFull ? fullTranscript : preview;
                    transcript.setText(selectedPreview[0]);
                    if (localField[0] != null) {
                        localField[0].setText(selectedPreview[0]);
                        localField[0].setSelection(localField[0].length());
                    }
                    message.setText(useFull ? R.string.board_voice_recovery_full_warning
                            : R.string.board_voice_recovery_missing_preview);
                    full.setText(useFull ? R.string.board_voice_recovery_missing : R.string.board_voice_recovery_full);
                });
            }
            panel.addView(editActions, new LinearLayout.LayoutParams(-1, -2));
            edit.setOnClickListener(v -> {
                if (!editAllowed.getAsBoolean() || localField[0] != null || mVoiceRecoveryEditDock != null) return;
                // The borrowed native keyboard has an exclusive local listener.
                // Never allow Android's context menu or drag to export this draft.
                final android.widget.EditText field = new android.widget.EditText(this) {
                    @Override public boolean onTextContextMenuItem(int id) {
                        return id == android.R.id.selectAll && super.onTextContextMenuItem(id);
                    }
                    @Override public boolean onDragEvent(android.view.DragEvent event) { return false; }
                };
                field.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                        | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                        | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
                field.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
                field.setShowSoftInputOnFocus(false);
                field.setSaveEnabled(false);
                field.setFreezesText(false);
                if (android.os.Build.VERSION.SDK_INT >= 26)
                    field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
                field.setFilters(new android.text.InputFilter[] {new android.text.InputFilter.LengthFilter(262144)});
                field.setTextColor(textColor);
                field.setTextSize(15);
                field.setGravity(Gravity.TOP | Gravity.START);
                final android.view.ActionMode.Callback selectionOnly = new android.view.ActionMode.Callback() {
                    @Override public boolean onCreateActionMode(android.view.ActionMode mode, android.view.Menu menu) { return true; }
                    @Override public boolean onPrepareActionMode(android.view.ActionMode mode, android.view.Menu menu) {
                        for (int i = menu.size() - 1; i >= 0; i--)
                            if (menu.getItem(i).getItemId() != android.R.id.selectAll) menu.removeItem(menu.getItem(i).getItemId());
                        return true;
                    }
                    @Override public boolean onActionItemClicked(android.view.ActionMode mode, android.view.MenuItem item) {
                        if (item.getItemId() == android.R.id.selectAll) field.selectAll();
                        return true;
                    }
                    @Override public void onDestroyActionMode(android.view.ActionMode mode) {}
                };
                field.setCustomSelectionActionModeCallback(selectionOnly);
                if (android.os.Build.VERSION.SDK_INT >= 23) field.setCustomInsertionActionModeCallback(selectionOnly);
                field.setText(selectedPreview[0]);
                field.setSelection(field.length());
                final int index = panel.indexOfChild(scroll);
                panel.removeView(scroll);
                panel.addView(field, index, new LinearLayout.LayoutParams(-1, 100 * density));
                final var dock = new helium314.keyboard.latin.snippets.SnippetInputDock(this, this, field,
                        () -> editAllowed.getAsBoolean(), () -> kotlin.Unit.INSTANCE, true);
                panel.addView(dock, panel.indexOfChild(editActions) + 1, new LinearLayout.LayoutParams(-1, -2));
                mVoiceRecoveryEditDock = dock;
                localField[0] = field;
                dock.post(() -> {
                    if (mVoiceRecoveryEditDock != dock) return;
                    if (!editAllowed.getAsBoolean() || !dock.open()) {
                        closeVoiceRecoveryEditDock();
                        localField[0] = null;
                        panel.removeView(dock);
                        panel.removeView(field);
                        panel.addView(scroll, index, previewParams);
                        android.widget.Toast.makeText(this, R.string.board_voice_recovery_edit_unavailable,
                                android.widget.Toast.LENGTH_SHORT).show();
                    } else {
                        edit.setVisibility(View.GONE);
                        full.setVisibility(View.GONE);
                    }
                });
            });
        }
        final LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 52 * density);
        actionParams.topMargin = 12 * density;
        panel.addView(actions, actionParams);
        final TextView cancel = recoveryAction(android.R.string.cancel, textColor, density);
        actions.addView(cancel, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        final TextView insert = recoveryAction(R.string.board_voice_audio_recovery_insert, accent, density);
        actions.addView(insert, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        final AlertDialog dialog = new AlertDialog.Builder(this).setView(panel).create();
        cancel.setOnClickListener(v -> dialog.dismiss());
        insert.setOnClickListener(v -> {
            final String choice = localField[0] == null ? selectedPreview[0] : localField[0].getText().toString();
            if (preview != null && (choice == null || choice.trim().isEmpty() || choice.length() > 262144)) return;
            confirmed[0] = true;
            closeVoiceRecoveryEditDock();
            if (localField[0] != null) localField[0].setText("");
            dialog.dismiss();
            accepted.accept(choice);
        });
        // Require an explicit button or Back action; a stray outside tap must
        // not dismiss the only visible recovery confirmation.
        dialog.setCanceledOnTouchOutside(false);
        final android.view.Window window = dialog.getWindow();
        if (window == null) return false;
        window.setBackgroundDrawableResource(android.R.color.transparent);
        final WindowManager.LayoutParams lp = window.getAttributes();
        lp.token = mInputView.getWindowToken();
        lp.type = WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG;
        window.setAttributes(lp);
        window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM | WindowManager.LayoutParams.FLAG_SECURE);
        dialog.setOnDismissListener(d -> {
            if (mOptionsDialog == dialog) mOptionsDialog = null;
            if (mAudioRecoveryDialog == dialog) {
                closeVoiceRecoveryEditDock();
                mAudioRecoveryDialog = null;
            }
            if (localField[0] != null) localField[0].setText("");
            if (!confirmed[0]) rejected.run();
        });
        try {
            mOptionsDialog = dialog;
            mAudioRecoveryDialog = dialog;
            dialog.show();
            final int maxWidth = Math.max(240 * density,
                    Math.min(mInputView.getWidth() - 24 * density,
                            (int) (getResources().getDisplayMetrics().widthPixels * 0.90f)));
            window.setLayout(maxWidth, WindowManager.LayoutParams.WRAP_CONTENT);
            return true;
        } catch (RuntimeException unavailable) {
            mOptionsDialog = null;
            mAudioRecoveryDialog = null;
            return false;
        }
    }

    private TextView recoveryAction(final int label, final int color, final int density) {
        final TextView action = new TextView(this);
        action.setText(label);
        action.setTextColor(color);
        action.setTextSize(14);
        action.setGravity(Gravity.CENTER);
        action.setPadding(14 * density, 0, 14 * density, 0);
        action.setFocusable(true);
        action.setClickable(true);
        return action;
    }

    private void closeVoiceRecoveryEditDock() {
        final var dock = mVoiceRecoveryEditDock;
        mVoiceRecoveryEditDock = null;
        if (dock != null) dock.close();
    }

    public void dismissAudioRecoveryConfirmation() {
        closeVoiceRecoveryEditDock();
        final AlertDialog dialog = mAudioRecoveryDialog;
        mAudioRecoveryDialog = null;
        if (dialog != null) dialog.dismiss();
    }

    public void invalidateAudioRecoveryForPrivacy() {
        mInputLogic.clearNativeSelectionReceipt();
        mInputLogic.cancelContextDeleteBurst();
        clearContextualRepaste();
        mInputLogic.clearVerifiedEdits();
        mOfflineDictation.invalidatePrivateRecovery();
    }

    private void showVoiceRetryAccessoryForId(final long id) {
        if (mSuggestionStripView == null || mInlineProviderViewActive || !isInputViewShown()
                || !mayUseTransientCorrectionMemory(mSettings.getCurrent())) return;
        final long epoch = editorGeneration();
        final android.view.inputmethod.InputConnection ic = getCurrentInputConnection();
        final int start = mInputLogic.mConnection.getExpectedSelectionStart();
        final int end = mInputLogic.mConnection.getExpectedSelectionEnd();
        if (start < 0 || start != end) return;
        final helium314.keyboard.latin.voice.RecoveredTranscript recovered =
                id >= 0 ? mClipboardHistoryManager.getRecoveredTranscript(id) : null;
        if (id >= 0 && recovered == null) return;
        final long deadline = recovered == null ? android.os.SystemClock.elapsedRealtime()+10_000L
                : recovered.getTimestamp()+60_000L;
        mSuggestionStripView.showTimedEditorAccessory(
                id >= 0 ? R.drawable.ic_board_context_repaste : R.drawable.ic_board_context_voice_retry,
                id >= 0 ? R.string.board_context_voice_reinsert : R.string.board_context_voice_retry, deadline, () -> {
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
                || !isInputViewShown()) return;
        if (showContextualSelectAll()) return;
        if (mayOfferContextualSelectAll() && ContextualSelectAllPolicy.probeLength(start, end) > 0) return;
        if (!mayUseTransientCorrectionMemory(mSettings.getCurrent())) return;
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
                    if (!latinIme.suppressWordSuggestions())
                        latinIme.mInputLogic.performUpdateSuggestionStripAsync(
                                latinIme.mSettings.getCurrent(), msg.arg1 /* inputStyle */);
                    else PredictionDiagnostics.delivery(PredictionDiagnostics.Delivery.SUPPRESSED);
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
                    if (!latinIme.suppressWordSuggestions())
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
                    if (!(msg.obj instanceof Long)
                            || !latinIme.mEditorSessionGeneration.accepts((Long) msg.obj)) break;
                    // A delayed startup retry must not reset a newly composed word.
                    if (latinIme.mInputLogic.getComposingLength() > 0) {
                        latinIme.requestVisiblePredictionRefresh();
                        break;
                    }
                    final SettingsValues settingsValues = latinIme.mSettings.getCurrent();
                    if (latinIme.mInputLogic.retryResetCachesAndReturnSuccess(
                            msg.arg1 == ARG1_TRUE /* tryResumeSuggestions */,
                            msg.arg2 /* remainingTries */, this /* handler */)) {
                        // If we were able to reset the caches, then we can reload the keyboard.
                        // Otherwise, we'll do it when we can.
                        latinIme.mKeyboardSwitcher.reloadMainKeyboard();
                        latinIme.requestVisiblePredictionRefresh();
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
            scheduleSuggestionStrip(inputStyle, true);
        }

        /** A bounded replacement must not renew its own retry allowance. */
        public void postRecoveredSuggestionStrip(final int inputStyle) {
            scheduleSuggestionStrip(inputStyle, false);
        }

        private void scheduleSuggestionStrip(final int inputStyle, final boolean newDemand) {
            final LatinIME ime = getOwnerInstance();
            if (ime == null) return;
            if (newDemand) ime.mInputLogic.noteOrdinaryPredictionDemand();
            ime.mInputLogic.invalidateSuggestionRequests();
            if (ime.suppressWordSuggestions()) {
                removeMessages(MSG_UPDATE_SUGGESTION_STRIP);
                PredictionDiagnostics.delivery(PredictionDiagnostics.Delivery.SUPPRESSED);
                return;
            }
            if (ime.isBackspaceSuggestionHoldActive()) return;
            if (inputStyle == SuggestedWords.INPUT_STYLE_TYPING) {
                ime.mInputLogic.showImmediateTypedWordIfNeeded(ime.mSettings.getCurrent(),
                        ime.mSuggestionStripView != null && (ime.mSuggestionStripView.hasHeldBackspaceFrame()
                                || (!ime.mSuggestionStripView.hasExclusivePredictionAccessory()
                                    && !ime.mSuggestionStripView.hasBoundPredictionWords())));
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
            if (!latinIme.mSettings.getCurrent().needsToLookupSuggestions()
                    || latinIme.suppressWordSuggestions()) return;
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
                    remainingTries, editorGeneration()), 50); // 50ms debounce delay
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

        public void deliverGestureBatch(final SuggestedWords words, final boolean tail,
                final long generation, final java.util.function.BooleanSupplier accept) {
            post(() -> {
                final LatinIME ime = getOwnerInstance();
                if (ime == null || ime.mIsDestroyed || !ime.mEditorSessionGeneration.accepts(generation)
                        || !accept.getAsBoolean()) return;
                ime.showGesturePreviewAndSetSuggestions(words, tail);
                if (tail) {
                    ime.mInputLogic.onUpdateTailBatchInputCompleted(ime.mSettings.getCurrent(),
                            words, ime.mKeyboardSwitcher);
                    ime.onTailBatchInputResultShown(words);
                }
            });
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
    private boolean mFrostedWindowVisible;
    private boolean mFrostedRefreshDeferred;
    private boolean mFrostedHardResetScheduled;
    private boolean mFrostedLiveRedrawScheduled;
    private boolean mFrostedLiveRedrawDirty;
    private long mLastFrostedLiveRedrawUptimeMs;
    private final Runnable mApplyLiveFrostedRedraw = new Runnable() {
        @Override
        public void run() {
            mFrostedLiveRedrawScheduled = false;
            if (!canRefreshFrostedWindow()) { deferFrostedRefresh(); return; }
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
            mFrostedHardResetScheduled = false;
            if (canRefreshFrostedWindow()) forceHardThemeReset();
            else deferFrostedRefresh();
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

    private boolean canRefreshFrostedWindow() {
        return !mIsDestroyed && mFrostedWindowVisible && isInputViewShown();
    }

    private void deferFrostedRefresh() {
        if (mIsDestroyed) return;
        mFrostedRefreshDeferred = true;
        mKeyboardSwitcher.forceUpdateKeyboardTheme(this);
    }

    private void cancelFrostedRefresh() {
        if (mFrostedLiveRedrawScheduled || mFrostedLiveRedrawDirty
                || mFrostedHardResetScheduled) {
            deferFrostedRefresh();
        }
        mFrostedPrefsHandler.removeCallbacksAndMessages(null);
        mFrostedLiveRedrawScheduled = false;
        mFrostedLiveRedrawDirty = false;
        mFrostedHardResetScheduled = false;
    }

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
        if (mIsDestroyed) return;
        if (!canRefreshFrostedWindow()) { deferFrostedRefresh(); return; }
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
        if (mIsDestroyed) return;
        if (!canRefreshFrostedWindow()) { deferFrostedRefresh(); return; }
        mFrostedPrefsHandler.removeCallbacks(mApplyLiveFrostedRedraw);
        mFrostedPrefsHandler.removeCallbacks(mApplyHardFrostedReset);
        mFrostedLiveRedrawScheduled = false;
        mFrostedLiveRedrawDirty = false;
        mFrostedHardResetScheduled = true;
        mFrostedPrefsHandler.postDelayed(mApplyHardFrostedReset,
                FROSTED_HARD_RESET_DEBOUNCE_MS);
    }

    public void forceHardThemeReset() {
        if (!canRefreshFrostedWindow()) { deferFrostedRefresh(); return; }
        // 1. Instantly hide the window to stop user interaction
        hideWindow();

        // 2. Run on Main UI Thread to prevent ConcurrentModificationExceptions
        new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                if (mIsDestroyed) return;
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
        PerformanceDay.start(this);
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
        AdaptiveVoiceRetention.start(this);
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
        ContextCompat.registerReceiver(this, mVoiceScreenOffReceiver,
                new IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED);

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
            ClipboardIssueDiagnostics.record(ClipboardIssueDiagnostics.Reason.IMAGE_DESTINATION_UNSUPPORTED);
            showContentPasteFailedToast();
            return false;
        }

        if (!helium314.keyboard.latin.database.ClipboardImageVault.reserveRecipient(this,contentUri,editorInfo.packageName)) {
            ClipboardIssueDiagnostics.record(ClipboardIssueDiagnostics.Reason.IMAGE_PAYLOAD_MISSING);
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
                ClipboardIssueDiagnostics.record(ClipboardIssueDiagnostics.Reason.IMAGE_URI_GRANT_FAILED);
            }

            committed = InputConnectionCompat.commitContent(inputConnection, editorInfo, inputContentInfo,
                    InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null);
            if (committed) return true;
            ClipboardIssueDiagnostics.record(ClipboardIssueDiagnostics.Reason.PASTE_FAILED);
        } catch (Exception e) {
            ClipboardIssueDiagnostics.record(ClipboardIssueDiagnostics.Reason.PASTE_FAILED);
        } finally {
            // Keep a successful grant available to the target, but do not leave
            // a rejected image exposed to that editor.
            if (!committed && !helium314.keyboard.latin.database.ClipboardImageVault.cancelRecipient(this,contentUri,editorInfo.packageName)
                    && manuallyGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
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
                || !currentSettingsValues.mUsePersonalizedDicts)
            AdaptiveVoiceRetention.privacyBoundary();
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
            if (mIsDestroyed) return;
            // Dictionary readiness belongs to the current facilitator, not the
            // editor which initiated the load. Re-read current state even if
            // focus changed before this callback ran. Only editor UI work is gated.
            final boolean currentDictionaryReady = mDictionaryFacilitator.hasAtLeastOneInitializedMainDictionary();
            PointerTracker.setMainDictionaryAvailability(currentDictionaryReady);
            if (!mEditorSessionGeneration.accepts(generation)) {
                // Dictionary readiness belongs to the live facilitator, not
                // the editor that initiated asynchronous initialization.
                if (currentDictionaryReady) requestVisiblePredictionRefresh();
                return;
            }
            if (mHandler.hasPendingWaitForDictionaryLoad()) {
                mHandler.cancelWaitForDictionaryLoad();
                mHandler.postResumeSuggestions(false /* shouldDelay */);
            }
            // An initial lookup can have returned only the typed prefix while
            // main dictionaries were cold. Re-evaluate the visible editor once
            // the dictionary becomes usable; never reuse a cached blank result.
            if (currentDictionaryReady && mSettings.getCurrent().needsToLookupSuggestions()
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
            if (mDictionaryFacilitator instanceof DictionaryFacilitatorImpl facilitator) {
                facilitator.retryMissingMainDictionaries(this, this, false);
            }
            return;
        }
        resetDictionaryFacilitator(subtypeLocale);
    }

    /** User-requested non-destructive swipe repair; use the current locale and existing dictionaries. */
    public void requestSwipeDictionaryRepair() {
        mHandler.post(() -> {
            if (mIsDestroyed) return;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                final UserManager userManager = getSystemService(UserManager.class);
                if (userManager == null || !userManager.isUserUnlocked()) return;
            }
            resetDictionaryFacilitatorIfNecessary();
            if (mDictionaryFacilitator instanceof DictionaryFacilitatorImpl facilitator) {
                facilitator.retryMissingMainDictionaries(this, this, true);
            }
            onUpdateMainDictionaryAvailability(mDictionaryFacilitator.hasAtLeastOneInitializedMainDictionary());
        });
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
            SwipeDiagnostics.recordDictionaryState(this, "reset_failed", e);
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
        cancelTypingAccessoryRefresh();
        PerformanceDay.stop();
        mFrostedWindowVisible = false;
        mIsDestroyed = true;
        cancelFrostedRefresh();
        stopCrossWindowBlurListener();
        FrostedGlassHelper.onHiddenWindow(this, mInputView);
        cancelBackspacePresentation();
        mKeyboardActionListener.onGestureEditorBoundary();
        mEditorSessionGeneration.invalidate();
        resetSuggestionOrigin();
        BrContextLmExperiment.clearContextCache();
        mInlineDictation.cancel();
        mOfflineDictation.onServiceDestroyed();
        AdaptiveVoiceRetention.stop();
        SwipeTestSession.leaveTestEditor();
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
        unregisterReceiver(mDictionaryPackInstallReceiver);
        unregisterReceiver(mDictionaryDumpBroadcastReceiver);
        unregisterReceiver(mRestartAfterDeviceUnlockReceiver);
        unregisterReceiver(mVoiceScreenOffReceiver);
        mStatsUtilsManager.onDestroy(this /* context */);
        KtxKt.prefs(this).unregisterOnSharedPreferenceChangeListener(mPrefsListener);
        mFrostedPrefsHandler.removeCallbacksAndMessages(null);
        mFrostedLiveRedrawScheduled = false;
        mFrostedLiveRedrawDirty = false;
        // Proposed safe-check handling for SDK 37 view extraction bugs
        try {
            if (getWindow() != null && getWindow().getWindow() != null) {
                final android.view.View decorView = getWindow().getWindow().getDecorView();
                if (decorView == null || decorView.getParent() == null) {
                    // If the decorator view is already unparented or orphaned, 
                    // manually bypass standard dialog layout cascading triggers if possible
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Pre-empted window lifecycle crash during cleanup", e);
        }

        // Wrap super execution to catch unhandled framework lifecycle exceptions on Android 17
        mLifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY);
        mViewModelStore.clear();
        try {
            super.onDestroy();
        } catch (NullPointerException npe) {
            Log.e(TAG, "Swallowed framework NullPointerException during onDestroy view dismissal", npe);
        } catch (Throwable t) {
            Log.e(TAG, "Swallowed framework error during onDestroy view dismissal", t);
        }
        helium314.keyboard.keyboard.KeyboardTheme.setThemeOverride(null);
        deallocateMemory();
    }

    private boolean isImeSuppressedByHardwareKeyboard() {
        final KeyboardSwitcher switcher = KeyboardSwitcher.getInstance();
        return !onEvaluateInputViewShown() && switcher.isImeSuppressedByHardwareKeyboard(
                mSettings.getCurrent(), switcher.getKeyboardSwitchState());
    }

    @Override
    public void onConfigurationChanged(final Configuration conf) {
        SettingsValues settingsValues = mSettings.getCurrent();
        Log.i(TAG, "onConfigurationChanged");
        // Loophole fix: if we are in live preview mode, ignore system configuration changes to avoid flickers or theme fighting
        if (helium314.keyboard.keyboard.KeyboardTheme.getThemeOverride() != null) return;
        SubtypeSettings.INSTANCE.reloadSystemLocales(this);
        if (settingsValues.mDisplayOrientation != conf.orientation) {
            mHandler.startOrientationChanging();
            mInputLogic.onOrientationChange(mSettings.getCurrent());
        }
        if (settingsValues.mHasHardwareKeyboard != Settings.readHasHardwareKeyboard(conf)) {
            // If the state of having a hardware keyboard changed, then we want to reload
            // the
            // settings to adjust for that.
            // TODO: we should probably do this unconditionally here, rather than only when
            // we
            // have a change in hardware keyboard configuration.
            loadSettings();
            if (isImeSuppressedByHardwareKeyboard()) {
                // We call cleanupInternalStateForFinishInput() because it's the right thing to
                // do;
                // however, it seems at the moment the framework is passing us a seemingly valid
                // but actually non-functional InputConnection object. So if this bug ever gets
                // fixed we'll be able to remove the composition, but until it is this code is
                // actually not doing much.
                cleanupInternalStateForFinishInput();
            }
        }
        // KeyboardSwitcher will check by itself if theme update is necessary
        mKeyboardSwitcher.updateKeyboardTheme(KtxKt.getDisplayContext(this));
        super.onConfigurationChanged(conf);
    }

    @Override
    public void onInitializeInterface() {
        mDisplayContext = KtxKt.getDisplayContext(this);
        Log.d(TAG, "onInitializeInterface");
        mKeyboardSwitcher.updateKeyboardTheme(mDisplayContext);
    }

    @Override
    public View onCreateInputView() {
        StatsUtils.onCreateInputView();
        return mKeyboardSwitcher.onCreateInputView(KtxKt.getDisplayContext(this), mIsHardwareAcceleratedDrawingEnabled);
    }

    @Override
    public void setInputView(final View view) {
        mInlineDictation.cancel();
        mOfflineDictation.onEditorLost();
        ViewTreeLifecycleOwner.set(view, this);
        ViewTreeSavedStateRegistryOwner.set(view, this);
        ViewTreeViewModelStoreOwner.set(view, this);
        try {
            if (getWindow() != null && getWindow().getWindow() != null) {
                final View decorView = getWindow().getWindow().getDecorView();
                if (decorView != null) {
                    ViewTreeLifecycleOwner.set(decorView, this);
                    ViewTreeSavedStateRegistryOwner.set(decorView, this);
                    ViewTreeViewModelStoreOwner.set(decorView, this);
                    final int parentPanelId = getResources().getIdentifier("parentPanel", "id", "android");
                    if (parentPanelId != 0) {
                        final View parentPanel = decorView.findViewById(parentPanelId);
                        if (parentPanel != null) {
                            ViewTreeLifecycleOwner.set(parentPanel, this);
                            ViewTreeSavedStateRegistryOwner.set(parentPanel, this);
                            ViewTreeViewModelStoreOwner.set(parentPanel, this);
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Failed to set view tree owners on decorView or parentPanel", e);
        }
        if (mInputView != null && mInputView != view)
            PredictionDiagnostics.boundary(PredictionDiagnostics.Boundary.VIEW_REPLACED);
        super.setInputView(view);
        mInputView = view;
        if (view instanceof InputView) ((InputView) view).bindBoardControls(this);
        mInsetsUpdater = ViewOutlineProviderUtilsKt.setInsetsOutlineProvider(view);
        FrostedGlassHelper.configureFrostedGlass(this, view, FrostedGlassHelper.isFrostedTheme(this));
        updateSuggestionStripView(view);
        // Ensure navigation bar insets are dispatched immediately to the new view tree,
        // preventing the first-frame race condition where the keyboard draws behind the nav bar.
        view.requestApplyInsets();
    }

    public void updateSuggestionStripView(View view) {
        mSuggestionStripView = helium314.keyboard.compat.IsLockedCompatKt.isDeviceLocked(this) ? null
                : view.findViewById(R.id.suggestion_strip_view);
        if (hasSuggestionStripView()) {
            mSuggestionStripView.setRtl(mRichImm.getCurrentSubtype().isRtlSubtype());
            mSuggestionStripView.setListener(this, view);
        }
    }

    @Override
    public void setCandidatesView(final View view) {
        // To ensure that CandidatesView will never be set.
    }

    @Override
    public void onStartInput(final EditorInfo editorInfo, final boolean restarting) {
        cancelTypingAccessoryRefresh();
        AdaptiveVoiceRetention.editorChanged(editorInfo == null ? null : editorInfo.packageName);
        mInputLogic.clearNativeSelectionReceipt();
        clearContextualRepaste();
        BrContextLmExperiment.clearContextCache();
        helium314.keyboard.latin.brain.BrainPerformanceMetrics
                .cancelPendingKeyToSuggestionPreDraw();
        mEditorFocusEpoch++;
        clearPersonalFieldState();
        mVaultSelectionEpoch++;
        // Clear transient words at the actual editor boundary, even when
        // settings are reused by a restart or delayed orientation handling.
        mClipboardHistoryManager.hideSmartSnippet();
        mTextTools.dismiss();
        mClipboardHistoryManager.dismissExtraction();
        mClipboardHistoryManager.clearDecryptedHistory();
        mKeyboardActionListener.onCancelDeletePointer();
        mInputLogic.clearVerifiedEdits();
        mInputLogic.clearCorrectionRecall();
        mInputLogic.clearTransientCorrectionMemory();
        mInputLogic.mSuggest.clearNextWordSuggestionsCache();
        clearNativeInlineState();
        mInlineEditorViewReadyEpoch = -1;
        mLastPredictionReason = "";
        PredictionDiagnostics.newEditor(restarting);
        if (editorInfo != null && (BrContextPolicy.classify(editorInfo).isSensitive()
                || ClipboardPrivacyPolicy.isPrivateEditor(editorInfo, mSettings.getCurrent().mIncognitoModeEnabled)
                || SecureAppsPolicy.isSecure(KtxKt.prefs(this), editorInfo.packageName)
                || helium314.keyboard.compat.IsLockedCompatKt.isDeviceLocked(this))) {
            helium314.keyboard.latin.utils.PredictionTrace.clear();
            helium314.keyboard.latin.utils.TypingCapture.clear();
            helium314.keyboard.latin.utils.ReportSnapshots.INSTANCE.clear();
        }
        mInlineDictation.cancel();
        // Entering a protected editor is a privacy boundary, not a recoverable
        // destination change. Do not keep an old audio decode running there.
        if (WhatsAppVaultPolicy.isPrivateEditor(KtxKt.prefs(this), editorInfo)
                || helium314.keyboard.latin.settings.AppProfileStore.get(this, editorInfo == null ? null : editorInfo.packageName).getPrivateMode()
                || ClipboardPrivacyPolicy.isPrivateEditor(editorInfo,
                mSettings.getCurrent().mIncognitoModeEnabled)
                || SecureAppsPolicy.isSecure(KtxKt.prefs(this),
                        editorInfo == null ? null : editorInfo.packageName)
                || (editorInfo != null && BrContextPolicy.classify(editorInfo).isSensitive())
                || helium314.keyboard.compat.IsLockedCompatKt.isDeviceLocked(this)) {
            PredictionDiagnostics.privateBoundary();
            helium314.keyboard.latin.utils.PredictionTrace.clear();
            helium314.keyboard.latin.utils.TypingCapture.clear();
            helium314.keyboard.latin.utils.ReportSnapshots.INSTANCE.clear();
            if (editorInfo != null) {
                mClipboardHistoryManager.clearRecoveredTranscripts();
                mOfflineDictation.invalidatePrivateRecovery();
                AdaptiveVoiceRetention.privacyBoundary();
            } else mOfflineDictation.onActualEditorBoundary();
        } else mOfflineDictation.onActualEditorBoundary();
        mHandler.onStartInput(editorInfo, restarting);
    }

    @Override
    public void onStartInputView(final EditorInfo editorInfo, final boolean restarting) {
        mVaultSelectionEpoch++;
        if (mInputView instanceof InputView) {
            final InputView iv = (InputView) mInputView;
            iv.resetBoardGesture();
            iv.post(iv::refreshVaultPracticeOverlay);
        }
        mHandler.onStartInputView(editorInfo, restarting);
        mStatsUtilsManager.onStartInputView();
        FrostedGlassHelper.configureFrostedGlass(this, mInputView, FrostedGlassHelper.isFrostedTheme(this));
    }

    @Override
    public void onFinishInputView(final boolean finishingInput) {
        PredictionDiagnostics.boundary(PredictionDiagnostics.Boundary.HIDE);
        cancelTypingAccessoryRefresh();
        clearContextualRepaste();
        mInputLogic.clearNativeSelectionReceipt();
        mInputLogic.cancelContextDeleteBurst();
        cancelFrostedRefresh();
        mHandler.cancelUpdateSuggestionStrip();
        mHandler.cancelResumeSuggestions();
        mKeyboardSwitcher.cancelPanelTransition();
        BrContextLmExperiment.clearContextCache();
        mTextTools.dismiss();
        mClipboardHistoryManager.dismissExtraction();
        mClipboardHistoryManager.clearDecryptedHistory();
        mKeyboardActionListener.onCancelDeletePointer();
        mInputLogic.clearVerifiedEdits();
        mInputLogic.clearCorrectionRecall();
        mInputLogic.clearTransientCorrectionMemory();
        mVaultSelectionEpoch++;
        clearNativeInlineState();
        if (finishingInput) mInlineEditorViewReadyEpoch = -1;
        mLastPredictionReason = "";
        mInlineDictation.cancel();
        if (finishingInput) mOfflineDictation.onActualEditorBoundary();
        else mOfflineDictation.onEditorLost();
        if (mInputView instanceof InputView) ((InputView) mInputView).resetBoardGesture();
        StatsUtils.onFinishInputView();
        mHandler.onFinishInputView(finishingInput);
        mStatsUtilsManager.onFinishInputView();
        mGestureConsumer = GestureConsumer.NULL_GESTURE_CONSUMER;
    }

    @Override
    public void onFinishInput() {
        PredictionDiagnostics.boundary(PredictionDiagnostics.Boundary.FINISH);
        cancelTypingAccessoryRefresh();
        mClipboardHistoryManager.hideSmartSnippet();
        BrContextLmExperiment.clearContextCache();
        mTextTools.dismiss();
        mClipboardHistoryManager.dismissExtraction();
        mClipboardHistoryManager.clearDecryptedHistory();
        mKeyboardActionListener.onCancelDeletePointer();
        mInputLogic.clearVerifiedEdits();
        mInputLogic.clearCorrectionRecall();
        mInputLogic.clearTransientCorrectionMemory();
        mEditorFocusEpoch++;
        clearPersonalFieldState();
        mVaultSelectionEpoch++;
        mInputLogic.mSuggest.clearNextWordSuggestionsCache();
        clearNativeInlineState();
        mInlineEditorViewReadyEpoch = -1;
        mLastPredictionReason = "";
        mInlineDictation.cancel();
        mOfflineDictation.onActualEditorBoundary();
        mHandler.onFinishInput();
    }

    @Override
    public void onCurrentInputMethodSubtypeChanged(final InputMethodSubtype subtype) {
        // Android owns only the single service entry. Language selection is internal;
        // stale platform callbacks from pre-upgrade subtypes must not change it.
    }

    private void applyInternalSubtype(final InputMethodSubtype subtype) {
        // Note that the calling sequence of onCreate() and
        // onCurrentInputMethodSubtypeChanged()
        // is not guaranteed. It may even be called at the same time on a different
        // thread.
        if (subtype.hashCode() == 0x7000000f) {
            // For some reason sometimes the system wants to set the dummy subtype, which
            // messes with the currently enabled subtype.
            // Now that the dummy subtype has a fixed id, we can easily avoid enabling it.
            return;
        }
        InputMethodSubtype oldSubtype = mRichImm.getCurrentSubtype().getRawSubtype();
        if (subtype.equals(oldSubtype)) {
            // onStartInput may be called more than once, resulting in duplicate subtype
            // switches
            return;
        }

        mSubtypeState.onSubtypeChanged(oldSubtype, subtype);
        StatsUtils.onSubtypeChanged(oldSubtype, subtype);
        mRichImm.onSubtypeChanged(subtype);
        mInputLogic.onSubtypeChanged(SubtypeLocaleUtils.getCombiningRulesExtraValue(subtype),
                mSettings.getCurrent());
        loadKeyboard();
        if (hasSuggestionStripView()) {
            mSuggestionStripView.setRtl(mRichImm.getCurrentSubtype().isRtlSubtype());
        }
        mSettings.saveSubtypeForApp(mRichImm.getCurrentSubtype(), getCurrentInputEditorInfo().packageName);
    }

    /**
     * Switch the internal language without registering it as an Android IME subtype.
     */
    public void switchToSubtype(final InputMethodSubtype subtype) {
        if (subtype.hashCode() == 0x7000000f) {
            return;
        }
        applyInternalSubtype(subtype);
    }

    private void onStartInputInternal(final EditorInfo editorInfo, final boolean restarting) {
        SecureAppTemporaryOptOut.clear();
        cancelBackspacePresentation();
        mKeyboardActionListener.onGestureEditorBoundary();
        mEditorSessionGeneration.invalidate();
        resetSuggestionOrigin();
        BrContextLmExperiment.clearContextCache();
        mHandler.cancelUpdateSuggestionStrip();
        mHandler.cancelResumeSuggestions();
        super.onStartInput(editorInfo, restarting);
        // A booted IME may have been created before user unlock; retry the
        // encrypted Emoji-profile load on the first real post-unlock editor.
        BrSuggestionBrain.warmEmojiIndex(this);

        final RichInputMethodSubtype subtypeForApp = editorInfo == null
                ? null
                : mSettings.getSubtypeForApp(editorInfo.packageName);
        final List<Locale> hintLocales = EditorInfoCompatUtils.getHintLocales(editorInfo);
        final InputMethodSubtype subtypeForLocales = mSubtypeState.getSubtypeForLocales(mRichImm, hintLocales,
                subtypeForApp);
        if (subtypeForLocales != null) {
            // found a better subtype using hint locales and saved-per-app subtype, that we
            // should switch to.
            mHandler.postSwitchLanguage(subtypeForLocales);
        }
    }

    void onStartInputViewInternal(final EditorInfo editorInfo, final boolean restarting) {
        SwipeTestSession.setTestEditor(this, editorInfo);
        // A same-package EditorInfo restart can skip the ordinary inputTypeChanged
        // branch. Revoke RAM-only consent here too, even when the system never
        // sends onStartInputInternal between two visible editor sessions.
        SecureAppTemporaryOptOut.clear();
        mStartupSuggestionSeedVisible = false;
        resetSuggestionOrigin();
        cancelBackspacePresentation();
        cancelPendingEmptyPredictionClear();
        mKeyboardSwitcher.cancelPanelTransition();
        super.onStartInputView(editorInfo, restarting);

        // Never switch an editor into the retired gesture-trace research mode.
        mDictionaryFacilitator.onStartInput();
        // Switch to the null consumer to handle cases leading to early exit below, for
        // which we
        // also wouldn't be consuming gesture data.
        mGestureConsumer = GestureConsumer.NULL_GESTURE_CONSUMER;
        mRichImm.refreshSubtypeCaches();
        final KeyboardSwitcher switcher = mKeyboardSwitcher;
        // A new EditorInfo/restart is a new Emoji navigation session. Do not
        // clear Recents; ABC<->Emoji taps inside this session still retain rows.
        switcher.beginEmojiEditorSession();

        // If we are starting input in a different text field from before, we'll have to
        // reload
        // settings, so currentSettingsValues can't be final.
        SettingsValues currentSettingsValues = mSettings.getCurrent();
        final boolean secureEditor = SecureAppsPolicy.isSecure(KtxKt.prefs(this),
                editorInfo == null ? null : editorInfo.packageName);
        if (secureEditor && !currentSettingsValues.mIncognitoModeEnabled)
            mInputLogic.clearPendingPrivateLearning();
        boolean inputTypeChanged = !currentSettingsValues.mInputAttributes.isSameInputType(editorInfo, isFullscreenMode())
                // Two apps can focus identical editor types during an IME
                // restart. Secure-app membership must be recomputed for each
                // target package, not inherited from the previous editor.
                || !java.util.Objects.equals(
                        currentSettingsValues.mInputAttributes.mTargetApplicationPackageName,
                        editorInfo == null ? null : editorInfo.packageName);
        if (inputTypeChanged) mInputLogic.clearPendingPrivateLearning();
        boolean isDifferentTextField = !restarting || inputTypeChanged || secureEditor
                || currentSettingsValues.mInputAttributes.mVaultPrivateEditor
                    != WhatsAppVaultPolicy.isPrivateEditor(KtxKt.prefs(this), editorInfo);

        // we want to reload the settings before calling updateKeyboardTheme, because
        // updateKeyboardTheme reads SettingsValues.mToolbarMode
        final boolean appProfileChanged = currentSettingsValues.mAppProfileRevision
                != helium314.keyboard.latin.settings.AppProfileStore.revision();
        if (appProfileChanged)
            PredictionDiagnostics.boundary(PredictionDiagnostics.Boundary.PROFILE_CHANGE);
        if (isDifferentTextField || appProfileChanged
                || !currentSettingsValues.hasSameOrientation(getResources().getConfiguration())) {
            loadSettings();
            if (hasSuggestionStripView())
                mSuggestionStripView.updateVoiceKey();
        }

        switcher.updateKeyboardTheme(mDisplayContext);
        mFrostedRefreshDeferred = false;
        // The input frame can outlive a focused editor. Reapply the freshly loaded
        // theme surface so a recycled background never keeps a stale color filter.
        if (mInputView instanceof InputView inputView) {
            inputView.refreshBoardFrameBackground();
        }
        MainKeyboardView mainKeyboardView = switcher.getMainKeyboardView();
        currentSettingsValues = mSettings.getCurrent(); // settingsValues may have been reloaded
        if (!mayUseTransientCorrectionMemory(currentSettingsValues)
                || !currentSettingsValues.mUsePersonalizedDicts
                || !currentSettingsValues.mAutoCorrectEnabled)
            helium314.keyboard.latin.settings.AppProfileStore.clearTransientRejectionEvidence();
        if (mInputView instanceof InputView inputView) inputView.refreshBoardPrivacy();

        if (editorInfo == null) {
            Log.e(TAG, "Null EditorInfo in onStartInputView()");
            if (DebugFlags.DEBUG_ENABLED) {
                throw new NullPointerException("Null EditorInfo in onStartInputView()");
            }
            return;
        }
        // Load the target app's secure/incognito settings BEFORE reading any
        // system clipboard data. The previous editor's privacy state is stale.
        mClipboardHistoryManager.updatePrimaryClip();
        Log.i(TAG, (restarting ? "Res" : "S") + "tarting input. Cursor position = " + editorInfo.initialSelStart + ","
                + editorInfo.initialSelEnd);
        if (DebugFlags.DEBUG_ENABLED) {
            EditorInfoCompatUtils.INSTANCE.debugLog(editorInfo, TAG);
        }

        // In landscape mode, this method gets called without the input view being
        // created.
        if (mainKeyboardView == null) {
            return;
        }

        // Update to a gesture consumer with the current editor and IME state.
        mGestureConsumer = GestureConsumer.newInstance(editorInfo,
                mInputLogic.getPrivateCommandPerformer(),
                mRichImm.getCurrentSubtypeLocale(),
                switcher.getKeyboard());

        // Forward this event to the accessibility utilities, if enabled.
        final AccessibilityUtils accessUtils = AccessibilityUtils.Companion.getInstance();
        if (accessUtils.isTouchExplorationEnabled()) {
            accessUtils.onStartInputViewInternal(mainKeyboardView, editorInfo, restarting);
        }

        StatsUtils.onStartInputView(editorInfo.inputType,
                Settings.getValues().mDisplayOrientation,
                !isDifferentTextField);

        // The EditorInfo might have a flag that affects fullscreen mode.
        // Note: This call should be done by InputMethodService?
        updateFullscreenMode();

        // ALERT: settings have not been reloaded and there is a chance they may be
        // stale.
        // In the practice, if it is, we should have gotten onConfigurationChanged so it
        // should
        // be fine, but this is horribly confusing and must be fixed AS SOON AS
        // POSSIBLE.

        // In some cases the input connection has not been reset yet and we can't access
        // it. In
        // this case we will need to call loadKeyboard() later, when it's accessible, so
        // that we
        // can go into the correct mode, so we need to do some housekeeping here.
        final boolean needToCallLoadKeyboardLater;
        final Suggest suggest = mInputLogic.mSuggest;
        if (!isImeSuppressedByHardwareKeyboard()) {
            // The app calling setText() has the effect of clearing the composing
            // span, so we should reset our state unconditionally, even if restarting is
            // true.
            // We also tell the input logic about the combining rules for the current
            // subtype, so
            // it can adjust its combiners if needed.
            mInputLogic.startInput(mRichImm.getCombiningRulesExtraValueOfCurrentSubtype(), currentSettingsValues);

            resetDictionaryFacilitatorIfNecessary();

            // TODO[IL]: Can the following be moved to InputLogic#startInput?
            if (!mInputLogic.mConnection.resetCachesUponCursorMoveAndReturnSuccess(
                    editorInfo.initialSelStart, editorInfo.initialSelEnd,
                    false /* shouldFinishComposition */)) {
                // Sometimes, while rotating, for some reason the framework tells the app we are
                // not
                // connected to it and that means we can't refresh the cache. In this case,
                // schedule
                // a refresh later.
                // We try resetting the caches up to 5 times before giving up.
                mHandler.postResetCaches(isDifferentTextField, 5 /* remainingTries */);
                // mLastSelection{Start,End} are reset later in this method, no need to do it
                // here
                needToCallLoadKeyboardLater = true;
            } else {
                // When rotating, and when input is starting again in a field from where the
                // focus
                // didn't move (the keyboard having been closed with the back key),
                // initialSelStart and initialSelEnd sometimes are lying. Make a best effort to
                // work around this bug.
                mInputLogic.mConnection.tryFixIncorrectCursorPosition();
                if (mInputLogic.mConnection.isCursorTouchingWord(currentSettingsValues.mSpacingAndPunctuations, true)) {
                    mHandler.postResumeSuggestions(true /* shouldDelay */);
                }
                needToCallLoadKeyboardLater = false;
            }
        } else {
            // If we have a hardware keyboard we don't need to call loadKeyboard later
            // anyway.
            needToCallLoadKeyboardLater = false;
        }

        if (isDifferentTextField) {
            mainKeyboardView.closing();
            suggest.setAutoCorrectionThreshold(currentSettingsValues.mAutoCorrectionThreshold);
            switcher.reloadMainKeyboard();
            if (needToCallLoadKeyboardLater) {
                // If we need to call loadKeyboard again later, we need to save its state now.
                // The
                // later call will be done in #retryResetCaches.
                switcher.saveKeyboardState();
            }
        } else if (restarting) {
            // TODO: Come up with a more comprehensive way to reset the keyboard layout when
            // a keyboard layout set doesn't get reloaded in this method.
            switcher.resetKeyboardStateToAlphabet(getCurrentAutoCapsState(), getCurrentRecapitalizeState());
            // In apps like Talk, we come here when the text is sent and the field gets
            // emptied and
            // we need to re-evaluate the shift state, but not the whole layout which would
            // be
            // disruptive.
            // Space state must be updated before calling updateShiftState
            switcher.requestUpdatingShiftState(getCurrentAutoCapsState(), getCurrentRecapitalizeState());
        }
        mClipboardHistoryManager.beginSmartSnippetEditor(editorInfo, restarting);
        if (mInlineProviderViewActive) clearNativeInlineState();
        if (hasSuggestionStripView()) mSuggestionStripView.onNewEditorSession();
        mKeyboardSwitcher.restoreSuggestionStripForTyping();
        final InputAttributes attributes = currentSettingsValues.mInputAttributes;
        final boolean privateDiagnostics = attributes.mNoLearning || attributes.mIsPasswordField
                || attributes.mVaultPrivateEditor || currentSettingsValues.mIncognitoModeEnabled
                || ClipboardPrivacyPolicy.isPrivateEditor(editorInfo, currentSettingsValues.mIncognitoModeEnabled)
                || WhatsAppVaultPolicy.isPrivateEditor(KtxKt.prefs(this), editorInfo)
                || helium314.keyboard.latin.settings.AppProfileStore.get(this, editorInfo.packageName).getPrivateMode()
                || SecureAppsPolicy.isSecure(KtxKt.prefs(this), editorInfo.packageName)
                || BrContextPolicy.classify(editorInfo).isSensitive()
                || helium314.keyboard.compat.IsLockedCompatKt.isDeviceLocked(this);
        if (privateDiagnostics) {
            PredictionDiagnostics.privateBoundary();
            helium314.keyboard.latin.utils.ReportSnapshots.INSTANCE.clear();
        }
        helium314.keyboard.latin.utils.PredictionTrace.begin(
                mHandler.editorGeneration(), attributes.mBrContext.getReservesOrdinaryStrip(),
                attributes.mBrContext.getField().ordinal(), attributes.mShouldShowSuggestions,
                currentSettingsValues.isAlwaysShowSuggestionsOverrideActive(),
                privateDiagnostics, restarting);
        helium314.keyboard.latin.utils.TypingCapture.editor(
                attributes.mBrContext.getReservesOrdinaryStrip(),
                getPackageName().equals(attributes.mTargetApplicationPackageName),
                privateDiagnostics);
        PredictionDiagnostics.editor(attributes.mBrContext.getField(), attributes.mBrContext.getInputClass(),
                attributes.mBrContext.getVariation(), attributes.mBrContext.getFlags(), attributes.mNoLearning,
                attributes.mShouldShowSuggestions, attributes.mMayOverrideShowingSuggestions,
                currentSettingsValues.isAlwaysShowSuggestionsOverrideActive(),
                currentSettingsValues.isDictionaryPredictionEnabled(), currentSettingsValues.isSuggestionsEnabledPerUserSettings(),
                currentSettingsValues.shouldReserveOrdinarySuggestionStrip());
        notePredictionReason(currentSettingsValues.mPredictionEligibilityReason);
        if (mayUseTransientCorrectionMemory(currentSettingsValues)) {
            final CharSequence after = mInputLogic.mConnection.getTextAfterCursor(1, 0);
            mSuggestionOrigin.anchor(mInputLogic.mConnection.getExpectedSelectionStart(),
                    mInputLogic.mConnection.getExpectedSelectionEnd(), after != null && after.length() == 0);
        }
        // Set neutral suggestions and show the toolbar if the "Auto show toolbar"
        // setting is enabled.
        if (!mHandler.hasPendingResumeSuggestions()) {
            mHandler.cancelUpdateSuggestionStrip();
            // Publish an initial row synchronously, BEFORE the keyboard's first
            // draw. A posted dictionary callback cannot populate the entry frame.
            // Clipboard/inline autofill, privacy and application completions win.
            final boolean shouldSeed = helium314.keyboard.latin.suggestions.StartupSuggestionPolicy
                    .eligible(mRichImm.getCurrentSubtypeLocale(),
                            currentSettingsValues.mInputAttributes.mBrContext.getReservesOrdinaryStrip(),
                            currentSettingsValues.needsToLookupSuggestions(),
                            currentSettingsValues.mBigramPredictionEnabled,
                            currentSettingsValues.isSuggestionsEnabledPerUserSettings(),
                            secureEditor || currentSettingsValues.mIncognitoModeEnabled,
                            currentSettingsValues.isApplicationSpecifiedCompletionsOn(),
                            mInlineProviderViewActive, isImeSuppressedByHardwareKeyboard(),
                            needToCallLoadKeyboardLater,
                            editorInfo.initialSelStart, editorInfo.initialSelEnd);
            if (shouldSeed && hasSuggestionStripView() && onEvaluateInputViewShown()
                    && !tryShowClipboardSuggestion()) {
                mStartupSuggestionSeedVisible = true;
                setSuggestedWords(helium314.keyboard.latin.suggestions.StartupSuggestionPolicy
                        .initialEnglishWords());
            } else {
                setNeutralSuggestionStrip();
                if (hasSuggestionStripView() && currentSettingsValues.mAutoShowToolbar
                        && !tryShowClipboardSuggestion()) {
                    mSuggestionStripView.setToolbarVisibility(true);
                }
            }
            // Warm the very first context candidates while the keyboard is
            // already visible, instead of waiting for a second character.
            if (currentSettingsValues.needsToLookupSuggestions()
                    && currentSettingsValues.mBigramPredictionEnabled
                    && !currentSettingsValues.isApplicationSpecifiedCompletionsOn()
                    && !needToCallLoadKeyboardLater
                    && !isImeSuppressedByHardwareKeyboard()) {
                mHandler.postUpdateSuggestionStrip(SuggestedWords.INPUT_STYLE_PREDICTION);
            }
        }

        final long focusedEditor = mEditorFocusEpoch;
        mHandler.post(() -> {
            if (focusedEditor == mEditorFocusEpoch && isInputViewShown()) loadPersonalFieldSuggestions();
        });
        mainKeyboardView.setMainDictionaryAvailability(mDictionaryFacilitator.hasAtLeastOneInitializedMainDictionary());
        mInlineEditorViewReadyEpoch = mEditorFocusEpoch;
        if (SwipeTestSession.isKeyboardRecording())
            SwipeTestSession.keyboardEvent("editor_dictionary_gate", "ready=" + mDictionaryFacilitator.hasAtLeastOneInitializedMainDictionary());
        mainKeyboardView.setKeyPreviewPopupEnabled(currentSettingsValues.mKeyPreviewPopupOn);
        mainKeyboardView.setSlidingKeyInputPreviewEnabled(currentSettingsValues.mSlidingKeyInputPreviewEnabled);
        mainKeyboardView.setGestureHandlingEnabledByUser(
                currentSettingsValues.mGestureInputEnabled,
                currentSettingsValues.mGestureTrailEnabled,
                currentSettingsValues.mGestureFloatingPreviewTextEnabled);
        // The IME can be dismissed after a successful transcription commit. The
        // one-minute RAM-only recovery item remains bound to this editor and is
        // offered again as soon as its keyboard is shown.
        showRecoveredVoiceAccessory();
        scheduleContextualSelectAllProbe();
        scheduleNativeInlineRender();
        requestVisiblePredictionRefresh();

        if (TRACE)
            Debug.startMethodTracing("/data/trace/latinime");
    }

    @Override
    public void onWindowShown() {
        super.onWindowShown();
        if (foldableObserver != null) foldableObserver.resumeSensor(this);
        PerformanceDay.visibility(true);
        mFrostedWindowVisible = true;
        if (mFrostedRefreshDeferred) {
            mFrostedRefreshDeferred = false;
            mKeyboardSwitcher.updateKeyboardTheme(KtxKt.getDisplayContext(this));
        }
        showRecoveredVoiceAccessory();
        scheduleContextualSelectAllProbe();
        mClipboardHistoryManager.resumeSmartSnippetEditor(getCurrentInputEditorInfo());
        FrostedGlassHelper.onVisibleWindow(this);
        startCrossWindowBlurListener();
        mLifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME);
        scheduleNativeInlineRender();
        requestVisiblePredictionRefresh();
        if (isInputViewShown()) {
            setNavigationBarColor();
            workaroundForHuaweiStatusBarIssue();
            FrostedGlassHelper.configureFrostedGlass(this, mInputView, FrostedGlassHelper.isFrostedTheme(this));
        }
    }

    @Override
    public void onWindowHidden() {
        cancelTypingAccessoryRefresh();
        if (foldableObserver != null) foldableObserver.pauseSensor(this);
        PerformanceDay.visibility(false);
        mFrostedWindowVisible = false;
        cancelFrostedRefresh();
        mHandler.cancelUpdateSuggestionStrip();
        mHandler.cancelResumeSuggestions();
        mHandler.cancelWaitForDictionaryLoad();
        mHandler.cancelDeallocateMemory();
        cancelPendingEmptyPredictionClear();
        clearNativeInlineState();
        mClipboardHistoryManager.onWindowHidden();
        stopCrossWindowBlurListener();
        mTextTools.dismiss();
        mClipboardHistoryManager.dismissExtraction();
        mClipboardHistoryManager.clearDecryptedHistory();
        mKeyboardActionListener.onGestureEditorBoundary();
        mInputLogic.clearVerifiedEdits();
        mInputLogic.clearCorrectionRecall();
        mInputLogic.clearTransientCorrectionMemory();
        SecureAppTemporaryOptOut.clear();
        if (mInputView instanceof InputView) ((InputView) mInputView).resetBoardGesture();
        cancelBackspacePresentation();
        mEditorSessionGeneration.invalidate();
        resetSuggestionOrigin();
        BrContextLmExperiment.clearContextCache();
        mKeyboardSwitcher.cancelPanelTransition();
        // Hiding the IME also ends the visible typing session, including OEMs
        // that reopen without a fresh onStartInputView callback.
        mKeyboardSwitcher.beginEmojiEditorSession();
        mInlineDictation.cancel();
        mOfflineDictation.onEditorLost();
        super.onWindowHidden();
        mLifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE);
        Log.i(TAG, "onWindowHidden");

        mKeyboardSwitcher.clearCachedPersistentEmojis();

        // Completely disable background blur composition, layout attributes and clear SemBlurInfo/window flags to save GPU context
        FrostedGlassHelper.onHiddenWindow(this, mInputView);

        final MainKeyboardView mainKeyboardView = mKeyboardSwitcher.getMainKeyboardView();
        if (mainKeyboardView != null) {
            mainKeyboardView.closing();
        }
        clearNavigationBarColor();

        // Release keyboard buffers and stop active panels without forcing a process-wide GC.
        deallocateMemory();

        // Reset to the main alphabet keyboard so that reopening always shows the ABC view
        // instead of whatever panel (emoji, clipboard, AI tools, klipy) was active.
        mKeyboardSwitcher.setAlphabetKeyboard();
        mKeyboardSwitcher.cancelPanelTransition();
    }

    void onFinishInputInternal() {
        SecureAppTemporaryOptOut.clear();
        cancelBackspacePresentation();
        mKeyboardActionListener.onGestureEditorBoundary();
        mEditorSessionGeneration.invalidate();
        resetSuggestionOrigin();
        BrContextLmExperiment.clearContextCache();
        mKeyboardSwitcher.cancelPanelTransition();
        super.onFinishInput();
        Log.i(TAG, "onFinishInput");

        mDictionaryFacilitator.onFinishInput();
        final MainKeyboardView mainKeyboardView = mKeyboardSwitcher.getMainKeyboardView();
        if (mainKeyboardView != null) {
            mainKeyboardView.closing();
        }
    }

    void onFinishInputViewInternal(final boolean finishingInput) {
        SwipeTestSession.leaveTestEditor();
        mKeyboardSwitcher.cancelPanelTransition();
        super.onFinishInputView(finishingInput);
        Log.i(TAG, "onFinishInputView");
        cleanupInternalStateForFinishInput();
    }

    private void cleanupInternalStateForFinishInput() {
        clearPersonalFieldState();
        if (mSuggestionStripView != null) mSuggestionStripView.clearEditorAccessory();
        mClipboardHistoryManager.releaseClipboardAccessory();
        SecureAppTemporaryOptOut.clear();
        cancelBackspacePresentation();
        mKeyboardActionListener.onGestureEditorBoundary();
        mEditorSessionGeneration.invalidate();
        resetSuggestionOrigin();
        BrContextLmExperiment.clearContextCache();
        // Remove pending messages related to update suggestions
        mHandler.cancelUpdateSuggestionStrip();
        // Should do the following in onFinishInputInternal but until JB MR2 it's not
        // called :(
        mInputLogic.finishInput();
        mKeyboardActionListener.resetMetaState();
    }

    protected void deallocateMemory() {
        mKeyboardSwitcher.deallocateMemory();
    }

    @Override
    public void onUpdateSelection(final int oldSelStart, final int oldSelEnd,
            final int newSelStart, final int newSelEnd,
            final int composingSpanStart, final int composingSpanEnd) {
        if (oldSelStart != newSelStart || oldSelEnd != newSelEnd) mVaultSelectionEpoch++;
        mTextTools.selectionChanged(newSelStart, newSelEnd);
        mOfflineDictation.observeSelection(newSelStart, newSelEnd, composingSpanStart, composingSpanEnd);
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd,
                composingSpanStart, composingSpanEnd);
        final SettingsValues selectionSettings = mSettings.getCurrent();
        boolean hostTextUpdate = false;
        if (isInputViewShown()) {
            final boolean expected = mInputLogic.mConnection.isBelatedExpectedUpdate(
                    oldSelStart, newSelStart, oldSelEnd, newSelEnd, composingSpanStart, composingSpanEnd);
            if (expected) {
                mSuggestionOrigin.noteExpectedSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd);
            } else if (mayObserveExternalSpeech(selectionSettings)
                    && !selectionSettings.isApplicationSpecifiedCompletionsOn()) {
                // Only a bounded end-caret observation; no host text is retained.
                final CharSequence after = newSelStart == newSelEnd && newSelEnd >= 0
                        ? mInputLogic.mConnection.getTextAfterCursor(1, 0) : null;
                final boolean wasSuppressed = suppressWordSuggestions();
                final var origin = mSuggestionOrigin.noteUnexpectedSelection(oldSelStart, oldSelEnd,
                        newSelStart, newSelEnd, after != null && after.length() == 0,
                        composingSpanStart >= 0 && composingSpanEnd >= composingSpanStart,
                        newSelStart >= 0 && newSelStart == newSelEnd
                                && newSelStart == mInputLogic.mConnection.getExpectedSelectionStart()
                                && newSelEnd == mInputLogic.mConnection.getExpectedSelectionEnd(),
                        android.os.SystemClock.uptimeMillis());
                hostTextUpdate = origin == ChatGptVoiceSuggestionStability.Origin.HOST_EDIT
                        || origin == ChatGptVoiceSuggestionStability.Origin.EXTERNAL_DICTATION;
                if (hostTextUpdate) {
                    mInputLogic.onExternalTextUpdate(newSelStart, newSelEnd);
                    if (!wasSuppressed) discardPredictionStateForDictation();
                    mHandler.removeCallbacks(mSettleExternalHostEdit);
                    mHandler.postDelayed(mSettleExternalHostEdit, mSuggestionOrigin.recoveryDelayMillis());
                } else if (origin == ChatGptVoiceSuggestionStability.Origin.CURSOR) {
                    mHandler.removeCallbacks(mSettleExternalHostEdit);
                    if (wasSuppressed) requestVisiblePredictionRefresh();
                }
            } else if (!mSuggestionOrigin.isBoardActive()) {
                mSuggestionOrigin.noteLocal(ChatGptVoiceSuggestionStability.Origin.CURSOR,
                        android.os.SystemClock.uptimeMillis());
            }
        }
        if (DebugFlags.DEBUG_ENABLED) {
            Log.i(TAG, "onUpdateSelection: oss=" + oldSelStart + ", ose=" + oldSelEnd
                    + ", nss=" + newSelStart + ", nse=" + newSelEnd
                    + ", cs=" + composingSpanStart + ", ce=" + composingSpanEnd);
        }

        // This call happens whether our view is displayed or not, but if it's not then
        final SettingsValues settingsValues = mSettings.getCurrent();
        final boolean userSelectionChanged = isInputViewShown()
                && (hostTextUpdate || mInputLogic.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd,
                        composingSpanStart, composingSpanEnd, settingsValues));
        if (oldSelStart != newSelStart || oldSelEnd != newSelEnd) {
            mClipboardHistoryManager.onSmartSnippetSelectionChanged(newSelStart,newSelEnd);
            updateSelectionToolsAccessory(newSelStart, newSelEnd);
            scheduleContextualSelectAllProbe();
            if (mSuggestionStripView != null) {
                // Ordinary expected collapsed-caret updates are presentation only.
                // Never delay explicit selections, host edits, credential/personal
                // accessories or a live recovery/provider-owned strip.
                if (!userSelectionChanged && !hostTextUpdate && newSelStart == newSelEnd
                        && newSelStart >= 0 && isInputViewShown()
                        && mPersonalEntries.isEmpty() && !mInlineProviderViewActive
                        && !mOfflineDictation.isForegroundActive() && !mSuggestionOrigin.isBoardActive()
                        && !mSuggestionStripView.hasHigherPriorityEditorAccessory()
                        && settingsValues != null && settingsValues.mInputAttributes.mIsGeneralTextInput
                        && !settingsValues.mInputAttributes.mNoLearning
                        && !settingsValues.mIncognitoModeEnabled) scheduleTypingAccessoryRefresh();
                else updateBrContextActionAccessory();
            }
            if(newSelStart!=newSelEnd) mInputLogic.observeContextSelection(newSelStart,newSelEnd);
            else if(userSelectionChanged) mInputLogic.observeNativeSelectionDeletion(oldSelStart,oldSelEnd,newSelStart,newSelEnd);
            else mInputLogic.clearNativeSelectionReceipt();
        }
        if (userSelectionChanged) {
            mKeyboardActionListener.onCancelDeletePointer();
            cancelBackspacePresentation();
            BrContextLmExperiment.clearContextCache();
            // we don't want to update a manually set shift state if selection changed
            // towards one side
            // because this may end the manual shift, which is unwanted in case of shift +
            // arrow keys for changing selection
            // todo: this is not fully implemented yet, and maybe should be behind a setting
            if (mKeyboardSwitcher.getKeyboard() != null
                    && mKeyboardSwitcher.getKeyboard().mId.isAlphabetShiftedManually()
                    && ((oldSelEnd == newSelEnd && oldSelStart != newSelStart)
                            || (oldSelEnd != newSelEnd && oldSelStart == newSelStart)))
                return;
            mKeyboardSwitcher.requestUpdatingShiftState(getCurrentAutoCapsState(), getCurrentRecapitalizeState());
        }
    }

    /**
     * This is called when the user has clicked on the extracted text view,
     * when running in fullscreen mode. The default implementation hides
     * the suggestions view when this happens, but only if the extracted text
     * editor has a vertical scroll bar because its text doesn't fit.
     * Here we override the behavior due to the possibility that a re-correction
     * could
     * cause the suggestions strip to disappear and re-appear.
     */
    @Override
    public void onExtractedTextClicked() {
        if (mSettings.getCurrent().needsToLookupSuggestions()) {
            return;
        }

        super.onExtractedTextClicked();
    }

    /**
     * This is called when the user has performed a cursor movement in the
     * extracted text view, when it is running in fullscreen mode. The default
     * implementation hides the suggestions view when a vertical movement
     * happens, but only if the extracted text editor has a vertical scroll bar
     * because its text doesn't fit.
     * Here we override the behavior due to the possibility that a re-correction
     * could
     * cause the suggestions strip to disappear and re-appear.
     */
    @Override
    public void onExtractedCursorMovement(final int dx, final int dy) {
        if (mSettings.getCurrent().needsToLookupSuggestions()) {
            return;
        }

        super.onExtractedCursorMovement(dx, dy);
    }

    @Override
    public void onViewClicked(final boolean focusChanged) {
        exitEmojiSearchModeFromAppClick();
        super.onViewClicked(focusChanged);
    }

    private boolean exitEmojiSearchModeFromAppClick() {
        final EmojiPalettesView emojiPalettesView = mKeyboardSwitcher.getEmojiPalettesView();
        if (emojiPalettesView == null || !emojiPalettesView.isSearchMode()) {
            return false;
        }
        emojiPalettesView.exitSearchMode(false);
        return true;
    }

    @Override
    public void hideWindow() {
        mInlineDictation.cancel();
        mOfflineDictation.onEditorLost();
        Log.i(TAG, "hideWindow");
        if (hasSuggestionStripView() && mSettings.getCurrent().mToolbarMode == ToolbarMode.EXPANDABLE)
            mSuggestionStripView.setToolbarVisibility(false);
        mKeyboardSwitcher.onHideWindow();

        if (TRACE)
            Debug.stopMethodTracing();
        if (isShowingOptionDialog()) {
            mOptionsDialog.dismiss();
            mOptionsDialog = null;
        }
        super.hideWindow();
    }

    @Override
    public void requestHideSelf(int flags) {
        mInlineDictation.cancel();
        mOfflineDictation.onEditorLost();
        super.requestHideSelf(flags);
        Log.i(TAG, "requestHideSelf: " + flags);
    }

    void cancelBoardDictation() {
        mInlineDictation.cancel();
        mOfflineDictation.cancel();
    }

    void startBoardOfflineDictation(boolean holdToTalk) {
        mInlineDictation.cancel();
        mOfflineDictation.start(mInputView, holdToTalk);
    }

    void stopBoardOfflineDictation() {
        mOfflineDictation.stop();
    }

    void cancelBoardOfflineDictation() {
        mOfflineDictation.cancelFromUser();
    }

    void toggleBoardOfflineDictation() {
        mInlineDictation.cancel();
        mOfflineDictation.toggle(mInputView);
    }

    void toggleBoardDictation() {
        // All mic/VOICE_INPUT entry points are private and offline. Preserve the
        // old method name for compatibility; never invoke the brrSpeak transport.
        toggleBoardOfflineDictation();
    }

    @Override
    public void onSwipeDownOnToolbar() {
        requestHideSelf(0);
    }

    @Override
    public void onDisplayCompletions(final CompletionInfo[] applicationSpecifiedCompletions) {
        if (WhatsAppVaultPolicy.isPrivateEditor(KtxKt.prefs(this), getCurrentInputEditorInfo())) return;
        if (DebugFlags.DEBUG_ENABLED) {
            Log.i(TAG, "Received completions:");
            if (applicationSpecifiedCompletions != null) {
                for (int i = 0; i < applicationSpecifiedCompletions.length; i++) {
                    Log.i(TAG, "  #" + i + ": " + applicationSpecifiedCompletions[i]);
                }
            }
        }
        if (!mSettings.getCurrent().isApplicationSpecifiedCompletionsOn()) {
            return;
        }
        // If we have an update request in flight, we need to cancel it so it does not
        // override
        // these completions.
        mHandler.cancelUpdateSuggestionStrip();
        if (applicationSpecifiedCompletions == null) {
            setNeutralSuggestionStrip();
            return;
        }

        final ArrayList<SuggestedWords.SuggestedWordInfo> applicationSuggestedWords = SuggestedWords
                .getFromApplicationSpecifiedCompletions(
                        applicationSpecifiedCompletions);
        final SuggestedWords suggestedWords = new SuggestedWords(applicationSuggestedWords,
                null /* rawSuggestions */,
                null /* typedWord */,
                false /* typedWordValid */,
                false /* willAutoCorrect */,
                false /* isObsoleteSuggestions */,
                SuggestedWords.INPUT_STYLE_APPLICATION_SPECIFIED /* inputStyle */,
                SuggestedWords.NOT_A_SEQUENCE_NUMBER);
        // When in fullscreen mode, show completions generated by the application
        // forcibly
        setSuggestedWords(suggestedWords);
    }

    @Override
    public void onComputeInsets(final InputMethodService.Insets outInsets) {
        super.onComputeInsets(outInsets);
        if (mInputView == null) return;

        View visibleKeyboardView = mKeyboardSwitcher.getWrapperView();
        if (visibleKeyboardView == null || visibleKeyboardView.getVisibility() != View.VISIBLE) {
            if (mKeyboardSwitcher.getEmojiPalettesView() != null && mKeyboardSwitcher.getEmojiPalettesView().getVisibility() == View.VISIBLE) {
                visibleKeyboardView = mKeyboardSwitcher.getEmojiPalettesView();
            } else if (mKeyboardSwitcher.getClipboardHistoryView() != null && mKeyboardSwitcher.getClipboardHistoryView().getVisibility() == View.VISIBLE) {
                visibleKeyboardView = mKeyboardSwitcher.getClipboardHistoryView();
            } else if (mKeyboardSwitcher.getAccessPointMenuView() != null && mKeyboardSwitcher.getAccessPointMenuView().getVisibility() == View.VISIBLE) {
                visibleKeyboardView = mKeyboardSwitcher.getAccessPointMenuView();
            }
        }

        final int inputHeight = mInputView.getHeight();
        final int stripHeight = mKeyboardSwitcher.isShowingStripContainer() ? mKeyboardSwitcher.getStripContainer().getHeight() : 0;
        final int persistentEmojiRowHeight = mKeyboardSwitcher.isShowingPersistentEmojiRow() ? mKeyboardSwitcher.getPersistentEmojiRowHeight() : 0;
        final View footer = mInputView.findViewById(R.id.board_footer);
        final int footerHeight = footer != null && footer.isShown() ? footer.getHeight() : 0;
        final View keyboardFrame = mInputView.findViewById(R.id.main_keyboard_frame);
        // RoundedKeyboardFrameView puts the system navigation-bar inset into its
        // bottom padding. That padding is part of the IME window, so subtract it
        // when deriving the residual top inset; otherwise host apps under-resize
        // by the navigation inset and their last content row sits behind brrBoard.
        final int navigationInset = keyboardFrame == null ? 0 : keyboardFrame.getPaddingBottom();

        int keyboardHeight = 0;
        if (visibleKeyboardView != null && visibleKeyboardView.getHeight() > 0) {
            keyboardHeight = visibleKeyboardView.getHeight();
        } else if (mLastKeyboardHeight > 0) {
            // Fallback to last known height to prevent the gap from closing during transitions
            keyboardHeight = mLastKeyboardHeight - stripHeight - persistentEmojiRowHeight - footerHeight;
            if (keyboardHeight < 0) keyboardHeight = 0;
        }

        if (keyboardHeight == 0 && visibleKeyboardView == null) return;

        int visibleTopY = inputHeight - keyboardHeight - stripHeight - persistentEmojiRowHeight
                - footerHeight - navigationInset;
        if (visibleTopY < 0) visibleTopY = 0;

        outInsets.contentTopInsets = visibleTopY;
        outInsets.visibleTopInsets = visibleTopY;

        if (visibleKeyboardView != null && visibleKeyboardView.isShown()) {
            outInsets.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_CONTENT;
        }

        if (mInsetsUpdater != null) mInsetsUpdater.setInsets(outInsets);

        if (keyboardHeight > 0) {
            mLastKeyboardHeight = keyboardHeight + stripHeight + persistentEmojiRowHeight + footerHeight;
        }
    }

    public void startShowingInputView(final boolean needsToLoadKeyboard) {
        mIsExecutingStartShowingInputView = true;
        // This {@link #showWindow(boolean)} will eventually call back
        // {@link #onEvaluateInputViewShown()}.
        showWindow(true /* showInput */);
        mIsExecutingStartShowingInputView = false;
        if (needsToLoadKeyboard) {
            loadKeyboard();
        }
    }

    public void stopShowingInputView() {
        showWindow(false /* showInput */);
    }

    @Override
    public boolean onShowInputRequested(final int flags, final boolean configChange) {
        if (isImeSuppressedByHardwareKeyboard()) {
            return true;
        }
        return super.onShowInputRequested(flags, configChange);
    }

    @Override
    public boolean onEvaluateInputViewShown() {
        if (mIsExecutingStartShowingInputView) {
            return true;
        }
        return super.onEvaluateInputViewShown();
    }

    @Override
    public boolean onEvaluateFullscreenMode() {
        return false;
    }

    @Override
    public void updateFullscreenMode() {
        super.updateFullscreenMode();
        FrostedGlassHelper.configureFrostedGlass(this, mInputView, FrostedGlassHelper.isFrostedTheme(this));
    }

    @Override
    @RequiresApi(api = Build.VERSION_CODES.R)
    public InlineSuggestionsRequest onCreateInlineSuggestionsRequest(@NonNull Bundle uiExtras) {
        PredictionDiagnostics.inline(PredictionDiagnostics.InlineEvent.REQUEST, 0);
        // Framework calls the request supplier before onStartInput on some paths.
        // The framework's current EditorInfo is authoritative, not the last loaded SettingsValues.
        if (!canShowNativeInlineAutofill()) {
            PredictionDiagnostics.inline(PredictionDiagnostics.InlineEvent.REQUEST_BLOCKED, 0);
            return null;
        }
        try {
            final InlineSuggestionsRequest request = InlineAutofillUtils.createInlineSuggestionRequest(
                    mDisplayContext != null ? mDisplayContext : this);
            PredictionDiagnostics.inline(PredictionDiagnostics.InlineEvent.REQUEST_CREATED, 0);
            return request;
        } catch (RuntimeException unavailable) {
            PredictionDiagnostics.inline(PredictionDiagnostics.InlineEvent.REQUEST_FAILED, 0);
            return null;
        }
    }

    private boolean canShowNativeInlineAutofill() {
        final EditorInfo editor = getCurrentInputEditorInfo();
        return editor != null && !mIsDestroyed
                && !WhatsAppVaultPolicy.isPrivateEditor(KtxKt.prefs(this), editor)
                && !helium314.keyboard.compat.IsLockedCompatKt.isDeviceLocked(this);
    }

    private void clearNativeInlineState() {
        ++mInlineRenderGeneration;
        mPendingInlineSuggestions = null;
        mPendingInlineEpoch = -1;
        final boolean hadProvider = mInlineProviderViewActive;
        mInlineProviderViewActive = false;
        if (hadProvider && mSuggestionStripView != null)
            mSuggestionStripView.setExternalSuggestionView(null, false);
        if (hadProvider) {
            PredictionDiagnostics.inline(PredictionDiagnostics.InlineEvent.CLOSED, 0);
            requestVisiblePredictionRefresh();
        }
    }

    @Override
    @RequiresApi(api = Build.VERSION_CODES.R)
    public boolean onInlineSuggestionsResponse(InlineSuggestionsResponse response) {
        if (!canShowNativeInlineAutofill()) {
            clearNativeInlineState();
            PredictionDiagnostics.inline(PredictionDiagnostics.InlineEvent.RESPONSE_BLOCKED, 0);
            return false;
        }
        final List<InlineSuggestion> suggestions = response.getInlineSuggestions();
        if (suggestions.isEmpty()) {
            final boolean hadProvider = mInlineProviderViewActive;
            clearNativeInlineState();
            PredictionDiagnostics.inline(PredictionDiagnostics.InlineEvent.RESPONSE_EMPTY, 0);
            if (hadProvider && isInputViewShown()) removeExternalSuggestions();
            return false;
        }
        // Android already validates the current provider session/field. A request may
        // precede onStartInput and may be reused for another field in the same component.
        // Bind only this delivered response to our current editor and invalidate all older renders.
        clearNativeInlineState();
        mPendingInlineSuggestions = suggestions;
        mPendingInlineEpoch = mEditorFocusEpoch;
        PredictionDiagnostics.inline(PredictionDiagnostics.InlineEvent.RESPONSE_ACCEPTED, suggestions.size());
        scheduleNativeInlineRender();
        return true;
    }

    /** Called by the response, real view startup, window show and ordinary panel restoration.
     * No polling delay or dependence on prediction content. */
    public void scheduleNativeInlineRender() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && mPendingInlineSuggestions != null)
            mHandler.post(this::renderPendingNativeInlineSuggestions);
    }

    @RequiresApi(api = Build.VERSION_CODES.R)
    private void renderPendingNativeInlineSuggestions() {
        final List<InlineSuggestion> suggestions = mPendingInlineSuggestions;
        if (suggestions == null) return;
        final long epoch = mPendingInlineEpoch;
        final long generation = mInlineRenderGeneration;
        if (!canShowNativeInlineAutofill() || epoch != mEditorFocusEpoch) {
            clearNativeInlineState();
            PredictionDiagnostics.inline(PredictionDiagnostics.InlineEvent.RESPONSE_BLOCKED, 0);
            return;
        }
        if (mInlineEditorViewReadyEpoch != epoch || !isInputViewShown() || mSuggestionStripView == null) {
            PredictionDiagnostics.inline(PredictionDiagnostics.InlineEvent.WAIT_VIEW, suggestions.size());
            return;
        }
        if (!mKeyboardSwitcher.restoreSuggestionStripForAccessory()) {
            PredictionDiagnostics.inline(PredictionDiagnostics.InlineEvent.WAIT_PANEL, suggestions.size());
            return;
        }
        mPendingInlineSuggestions = null;
        mPendingInlineEpoch = -1;
        mHandler.cancelResumeSuggestions();
        mInlineProviderViewActive = true;
        notePredictionReason("NATIVE_AUTOFILL");
        mClipboardHistoryManager.releaseClipboardAccessory();
        final java.util.function.BooleanSupplier stillCurrent = () ->
                canShowNativeInlineAutofill()
                && AccessoryPriorityPolicy.renderBelongsToVisibleEditor(mInlineProviderViewActive,
                        epoch, mEditorFocusEpoch, generation, mInlineRenderGeneration, isInputViewShown());
        try {
            final View inlineSuggestionView = InlineAutofillUtils.createView(suggestions,
                    mDisplayContext != null ? mDisplayContext : this, stillCurrent,
                    () -> { if (stillCurrent.getAsBoolean()) removeExternalSuggestions(); });
            mSuggestionStripView.setExternalSuggestionView(inlineSuggestionView, true);
        } catch (RuntimeException unavailable) {
            PredictionDiagnostics.inline(PredictionDiagnostics.InlineEvent.INFLATE_FAILED, suggestions.size());
            if (stillCurrent.getAsBoolean()) removeExternalSuggestions();
        }
    }

    public int getCurrentAutoCapsState() {
        return mInputLogic.getCurrentAutoCapsState(mSettings.getCurrent());
    }

    @Nullable
    public RecapitalizeMode getCurrentRecapitalizeState() {
        return mInputLogic.getCurrentRecapitalizeState();
    }

    /**
     * @param codePoints code points to get coordinates for.
     * @return x,y coordinates for this keyboard, as a flattened array.
     */
    public int[] getCoordinatesForCurrentKeyboard(final int[] codePoints) {
        final Keyboard keyboard = mKeyboardSwitcher.getKeyboard();
        if (null == keyboard) {
            return CoordinateUtils.newCoordinateArray(codePoints.length,
                    Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE);
        }
        return keyboard.getCoordinates(codePoints);
    }

    public void displaySettingsDialog() {
        launchSettings();
    }

    public boolean showInputPickerDialog() {
        if (isShowingOptionDialog())
            return false;
        if (mRichImm.hasMultipleEnabledIMEsOrSubtypes(true)) {
            mOptionsDialog = InputMethodPickerKt.createInputMethodPickerDialog(this, mRichImm,
                    mKeyboardSwitcher.getMainKeyboardView().getWindowToken());
            mOptionsDialog.show();
            return true;
        }
        return false;
    }

    private boolean isShowingOptionDialog() {
        return mOptionsDialog != null && mOptionsDialog.isShowing();
    }

    // called when language switch key is pressed (either the keyboard key, or
    // long-press comma)
    public void switchBoardInputMethod() {
        mInlineDictation.cancel();
        mOfflineDictation.cancel();
        if (!ImeCompat.INSTANCE.switchInputMethod(this)) showInputPickerDialog();
    }

    /** Explicit microphone shortcut: only the enabled Dictate voice IME, never a picker. */
    public void switchBoardToDictate() {
        if (mSettings.getCurrent().mIncognitoModeEnabled) return;
        try {
            final android.view.inputmethod.InputMethodManager imm = mRichImm.getInputMethodManager();
            for (android.view.inputmethod.InputMethodInfo info : imm.getEnabledInputMethodList()) {
                if (!DictateImeTarget.matches(info.getPackageName(), info.getServiceName())) continue;
                for (InputMethodSubtype subtype : imm.getEnabledInputMethodSubtypeList(info, true)) {
                    if (!DictateImeTarget.isVoiceMode(subtype.getMode())) continue;
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        switchInputMethod(info.getId(), subtype);
                    } else {
                        final android.os.IBinder token = getWindow().getWindow().getAttributes().token;
                        if (token == null) break;
                        imm.setInputMethodAndSubtype(token, info.getId(), subtype);
                    }
                    return;
                }
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Direct Dictate voice IME switch unavailable");
        }
        android.widget.Toast.makeText(this, R.string.board_dictate_unavailable,
                android.widget.Toast.LENGTH_SHORT).show();
    }

    public void cycleBoardLanguage() {
        if (mRichImm.hasMultipleEnabledSubtypesInThisIme(true)) {
            final InputMethodSubtype next = mRichImm.getNextSubtypeInThisIme(true);
            if (next != null) switchToSubtype(next);
        } else {
            showInputPickerDialog();
        }
    }

    public void switchToNextSubtype() {
        final boolean switchSubtype = mSettings.getCurrent().mLanguageSwitchKeyToOtherSubtypes;
        final boolean switchIme = mSettings.getCurrent().mLanguageSwitchKeyToOtherImes;

        // switch IME if wanted and possible
        if (switchIme && !switchSubtype && ImeCompat.INSTANCE.switchInputMethod(this))
            return;
        final boolean hasMoreThanOneSubtype = mRichImm.hasMultipleEnabledSubtypesInThisIme(true);
        // switch subtype if wanted, do nothing if no other subtype is available
        if (switchSubtype && !switchIme) {
            if (hasMoreThanOneSubtype)
                // switch to previous subtype if current one was used, otherwise cycle through
                // list
                mSubtypeState.switchSubtype(mRichImm);
            return;
        }
        // language key set to switch both, or language key is not shown on keyboard ->
        // switch both
        if (hasMoreThanOneSubtype && mSubtypeState.getCurrentSubtypeHasBeenUsed()) {
            mSubtypeState.switchSubtype(mRichImm);
            return;
        }
        if (ImeCompat.INSTANCE.shouldSwitchToOtherInputMethods(this)) {
            final InputMethodSubtype nextSubtype = mRichImm.getNextSubtypeInThisIme(false);
            if (nextSubtype != null) {
                switchToSubtype(nextSubtype);
                return;
            } else if (ImeCompat.INSTANCE.switchInputMethod(this)) {
                return;
            }
        }
        mSubtypeState.switchSubtype(mRichImm);
    }

    // Implementation of {@link SuggestionStripView.Listener}.
    @Override
    public void onCodeInput(final int codePoint, final int x, final int y, final boolean isKeyRepeat) {
        mKeyboardActionListener.onCodeInput(codePoint, x, y, isKeyRepeat);
    }

    // This method is public for testability of LatinIME, but also in the future it
    // should
    // completely replace #onCodeInput.
    public void onEvent(@NonNull final Event event) {
        // Configuration never sends text or actions to the host, even if a
        // stale host listener is called by an obsolete pointer callback.
        if (mVoiceRecoveryEditDock != null || mClipboardHistoryManager.hasSmartSnippetScene()) return;
        if (LockedKeyboardActionPolicy.isRestricted(event.getKeyCode())
                && helium314.keyboard.compat.IsLockedCompatKt.isDeviceLocked(this)) return;
        // Keep only the time value: never retain the entered character, editor,
        // package, or language. Private/protected fields are excluded.
        final boolean measureKeyLatency = !event.isFunctionalKeyEvent()
                && !event.isKeyRepeat() && !event.isDead()
                && Character.isLetter(event.getCodePoint())
                && !ClipboardPrivacyPolicy.isPrivateEditor(getCurrentInputEditorInfo(),
                        mSettings.getCurrent().mIncognitoModeEnabled)
                && !SecureAppsPolicy.isSecure(KtxKt.prefs(this),
                        getCurrentInputEditorInfo() == null ? null
                                : getCurrentInputEditorInfo().packageName);
        final long keyDispatchStarted = measureKeyLatency
                ? helium314.keyboard.latin.brain.BrainPerformanceMetrics.begin() : 0L;
        if (measureKeyLatency) {
            helium314.keyboard.latin.brain.BrainPerformanceMetrics
                    .beginKeyToSuggestionPreDraw();
        }
        if (event.getKeyCode() == KeyCode.ALPHA) {
            final KeyboardSwitcher switcher = KeyboardSwitcher.getInstance();
            // A normal keyboard switch deliberately preserves an active inline
            // Emoji Search panel. Explicit ABC must first leave Search and
            // reparent the typing view, then dismiss the Emoji panel.
            final EmojiPalettesView emojiPanel = switcher.getEmojiPalettesView();
            if (emojiPanel != null && emojiPanel.isSearchMode()) {
                emojiPanel.exitSearchMode(false, false);
            }
            if (switcher.isShowingEmojiPalettes() || switcher.isShowingKlipyPalettes()
                    || switcher.isShowingClipboardHistory() || switcher.isShowingAiWritingTools()) {
                switcher.setAlphabetKeyboard();
                return;
            }
        }
        if (KeyCode.VOICE_INPUT == event.getKeyCode()) {
            toggleBoardDictation();
            return;
        }
        if (event.getKeyCode() == KeyCode.AI_TOOLS || event.getKeyCode() == -214
                || event.getKeyCode() == KeyCode.GIFS || event.getKeyCode() == KeyCode.STICKERS) {
            return;
        }
        if (event.getKeyCode() == KeyCode.DELETE && mOfflineDictation.isForegroundActive())
            mOfflineDictation.cancel();
        final boolean manualMutation = !event.isFunctionalKeyEvent() || event.getKeyCode() == KeyCode.DELETE
                || event.getCodePoint() == Constants.CODE_ENTER;
        // Host composing ownership and snippet dismissal stay before the edit.
        // Ordinary letter keys defer only strip presentation until after host dispatch.
        final boolean deferTypingPresentation = manualMutation && !event.isFunctionalKeyEvent()
                && !event.isDead() && Character.isLetter(event.getCodePoint());
        if (manualMutation) {
            noteLocalSuggestionInput(ChatGptVoiceSuggestionStability.Origin.MANUAL, deferTypingPresentation);
            mClipboardHistoryManager.onSmartSnippetTyping();
        } else if (event.getKeyCode() == KeyCode.WORD_LEFT || event.getKeyCode() == KeyCode.WORD_RIGHT
                || event.getKeyCode() == KeyCode.MOVE_START_OF_PAGE || event.getKeyCode() == KeyCode.MOVE_END_OF_PAGE) {
            noteLocalSuggestionInput(ChatGptVoiceSuggestionStability.Origin.CURSOR);
        }
        final boolean hadBackspaceHold = isBackspaceSuggestionHoldActive();
        if (event.getKeyCode() == KeyCode.DELETE) {
            beginBackspaceSuggestionHold();
        } else {
            cancelBackspaceSuggestionHold();
        }
        final long transactionStarted = measureKeyLatency
                ? helium314.keyboard.latin.brain.BrainPerformanceMetrics.begin() : 0L;
        final boolean settleEmojiSequence = beforeEmojiSequenceText(event.getCodePoint(), event.getKeyCode(), event.isFunctionalKeyEvent());
        final boolean traceDispatch = helium314.keyboard.latin.brain.BoardPerfTrace.begin(
                helium314.keyboard.latin.brain.BoardPerfTrace.KEY_DISPATCH);
        final InputTransaction completeInputTransaction;
        try {
            completeInputTransaction = mInputLogic.onCodeInput(mSettings.getCurrent(), event,
                    mKeyboardSwitcher.getKeyboardShiftMode(),
                    mKeyboardSwitcher.getCurrentKeyboardScript(), mHandler);
        } finally {
            helium314.keyboard.latin.brain.BoardPerfTrace.end(traceDispatch);
        }
        if (settleEmojiSequence) afterEmojiSequenceText(event.getCodePoint());
        if (transactionStarted > 0) {
            helium314.keyboard.latin.brain.BrainPerformanceMetrics.end(
                    helium314.keyboard.latin.brain.BrainPerformanceMetrics.Stage.KEY_TO_INPUT_TRANSACTION,
                    transactionStarted);
        }
        if (keyDispatchStarted > 0 && mSettings.getCurrent().mUsePersonalizedDicts
                && !mSettings.getCurrent().mInputAttributes.mNoLearning
                && !mSettings.getCurrent().mInputAttributes.mVaultPrivateEditor
                && !mSettings.getCurrent().mInputAttributes.mBrContext.isSensitive())
            PerformanceDay.keyTransaction(System.nanoTime() - keyDispatchStarted);
        if (deferTypingPresentation && mSuggestionStripView != null)
            mSuggestionStripView.noteEmojiOpportunityContinued();
        if (deferTypingPresentation) restoreTypingPredictionFrame();
        updateStateAfterInputTransaction(completeInputTransaction);
        if (event.getCodePoint() >= Constants.CODE_SPACE && !event.isFunctionalKeyEvent() &&
                isPersonalFieldType(mSettings.getCurrent()) && personalFieldKind() != null) mPersonalFieldEdited = true;
        if (!mPersonalEntries.isEmpty() && event.getKeyCode() != KeyCode.DELETE) {
            updateBrContextActionAccessory();
        }
        if (hadBackspaceHold && event.getKeyCode() != KeyCode.DELETE
                && !completeInputTransaction.requiresUpdateSuggestions()) {
            mHandler.postUpdateSuggestionStrip(SuggestedWords.INPUT_STYLE_TYPING);
        }
        mKeyboardSwitcher.onEvent(event, getCurrentAutoCapsState(), getCurrentRecapitalizeState());
    }

    public void onTextInput(final String rawText) {
        onTextInputWithOrigin(rawText, ChatGptVoiceSuggestionStability.Origin.MANUAL);
    }

    public void onClipboardTextInput(final String rawText) {
        onTextInputWithOrigin(rawText, ChatGptVoiceSuggestionStability.Origin.CLIPBOARD);
    }

    private void onTextInputWithOrigin(final String rawText, final ChatGptVoiceSuggestionStability.Origin origin) {
        if (rawText == null || mVoiceRecoveryEditDock != null || mClipboardHistoryManager.hasSmartSnippetScene()) return;
        noteLocalSuggestionInput(origin);
        mClipboardHistoryManager.onSmartSnippetTyping();
        cancelBackspaceSuggestionHold();
        // TODO: have the keyboard pass the correct key code when we need it.
        final Event event = Event.createSoftwareTextEvent(rawText, KeyCode.MULTIPLE_CODE_POINTS, null);
        final InputTransaction completeInputTransaction = mInputLogic.onTextInput(mSettings.getCurrent(), event,
                mKeyboardSwitcher.getKeyboardShiftMode(), mHandler);
        updateStateAfterInputTransaction(completeInputTransaction);
        mInputLogic.restartSuggestionsOnWordTouchedByCursor(mSettings.getCurrent(),
                mKeyboardSwitcher.getCurrentKeyboardScript());
        mKeyboardSwitcher.onEvent(event, getCurrentAutoCapsState(), getCurrentRecapitalizeState());
        if (isPersonalFieldType(mSettings.getCurrent()) && personalFieldKind() != null) {
            mPersonalFieldEdited = true;
        }
        if (!mPersonalEntries.isEmpty()) updateBrContextActionAccessory();
    }

    /** A host receipt is conservative: true commit dispatch and actual host suffix readback.
     * An unavailable or stale receipt is ambiguous, never permission to delete saved audio. */
    boolean commitFinalVoiceWithReceipt(final String text, final boolean replaceVoiceDraft,
            final InputConnection connection, final long epoch, final int start) {
        return commitFinalVoiceWithReceipt(text,replaceVoiceDraft,connection,epoch,start,
                replaceVoiceDraft ? null : mInputLogic.captureContextEdit());
    }
    boolean commitFinalVoiceWithReceipt(final String text, final boolean replaceVoiceDraft,
            final InputConnection connection, final long epoch, final int start,
            final InputLogic.ContextEditCapture capture) {
        if (connection == null || connection != getCurrentInputConnection()
                || epoch != editorGeneration() || !isInputViewShown()) return false;
        if (replaceVoiceDraft) return false; // Live drafts require the dedicated owned-range path.
        mInputLogic.mConnection.resetVoiceCommitReceipt();
        onFinalizedVoiceTextInput(text, false);
        final boolean verified=voiceCommitVerified(text, connection, epoch, start);
        if (verified) {
            final String inserted=mInputLogic.mConnection.getExpectedSelectionStart()==start+text.length()+1 ? " "+text : text;
            try { mInputLogic.finishContextEdit(capture,inserted,InputLogic.ContextEditKind.DICTATION); }
            catch (RuntimeException ignored) { }
            try { rememberVoiceRepaste(text,epoch,connection); }
            catch (RuntimeException ignored) { }
        }
        return verified;
    }

    boolean commitExistingVoiceDraftWithReceipt(final String text, final String previous,
            final InputConnection connection, final long epoch, final int anchor,
            final boolean observedOwnedComposition, final InputLogic.ContextEditCapture capture) {
        if (connection == null || connection != getCurrentInputConnection()
                || epoch != editorGeneration() || !isInputViewShown()) return false;
        mClipboardHistoryManager.rememberFinalVoiceTranscript(text);
        final var outcome = mInputLogic.mConnection.finalizeVoiceDraft(connection, anchor, previous,
                text, observedOwnedComposition);
        if (!helium314.keyboard.latin.voice.VoiceDraftFinalizer.immediatelyVerified(outcome)
                || connection != getCurrentInputConnection() || epoch != editorGeneration()) return false;
        mSuggestionOrigin.noteBoardText();
        discardPredictionStateForDictation();
        // Optional contextual assistance cannot change the delivery outcome.
        try { mInputLogic.finishContextEdit(capture, text, InputLogic.ContextEditKind.DICTATION); }
        catch (RuntimeException ignored) { }
        try { rememberVoiceRepaste(text, epoch, connection); }
        catch (RuntimeException ignored) { }
        return true;
    }

    public boolean commitAudioRecoveryText(final String text, final InputConnection connection,
            final long epoch, final int start) {
        if (!mayShowVoiceRecovery() || connection == null || connection != getCurrentInputConnection()
                || epoch != editorGeneration() || start < 0
                || mInputLogic.mConnection.getExpectedSelectionStart() != start
                || mInputLogic.mConnection.getExpectedSelectionEnd() != start) return false;
        mInputLogic.mConnection.resetVoiceCommitReceipt();
        mSuggestionOrigin.noteBoardText();
        discardPredictionStateForDictation();
        onPrivateVoiceTextInput(text, false);
        return voiceCommitVerified(text, connection, epoch, start);
    }

    public boolean verifyRecoveredVoiceDelivery(final String text, final InputConnection connection,
            final long epoch, final int start) {
        return mayShowVoiceRecovery() && voiceCommitVerified(text, connection, epoch, start);
    }

    private boolean voiceCommitVerified(final String text, final InputConnection connection, final long epoch, final int start) {
        if (text.length() > 16384 || !mInputLogic.mConnection.wasLastVoiceCommitAccepted()
                || connection != getCurrentInputConnection() || epoch != editorGeneration()
                || !isInputViewShown()) return false;
        try {
            final int expected = mInputLogic.mConnection.getExpectedSelectionStart();
            if (start < 0 || expected < start + text.length() || expected > start + text.length() + 1
                    || mInputLogic.mConnection.getExpectedSelectionEnd() != expected) return false;
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                final android.view.inputmethod.SurroundingText surrounding = connection.getSurroundingText(text.length(), 0, 0);
                if (surrounding != null && surrounding.getOffset() >= 0) {
                    if (surrounding.getSelectionStart() != surrounding.getSelectionEnd()
                            || surrounding.getOffset() + surrounding.getSelectionStart() != expected) return false;
                }
            }
            final String inserted=expected==start+text.length()+1 ? " "+text : text;
            final CharSequence actual = connection.getTextBeforeCursor(inserted.length(), 0);
            return actual != null && inserted.contentEquals(actual);
        } catch (RuntimeException unavailable) { return false; }
    }

    /** Actual final dictation only; never called by credential or recovery paste paths. */
    void onFinalizedVoiceTextInput(final String text, final boolean replaceVoiceDraft) {
        // Capture before dispatch: a host editor can disappear during commitText.
        mClipboardHistoryManager.rememberFinalVoiceTranscript(text);
        mSuggestionOrigin.noteBoardText();
        discardPredictionStateForDictation();
        onPrivateVoiceTextInput(text, replaceVoiceDraft);
    }

    /** Inserts a dictated phrase with native suggestion refresh but without transcript learning. */
    void onPrivateVoiceTextInput(final String text) {
        onPrivateVoiceTextInput(text, false);
    }

    void onPrivateVoiceTextInput(final String text, final boolean replaceVoiceDraft) {
        cancelBackspaceSuggestionHold();
        final Event event = Event.createSoftwareTextEvent(text, KeyCode.MULTIPLE_CODE_POINTS, null);
        final InputTransaction transaction = mInputLogic.onPrivateVoiceTextInput(
                mSettings.getCurrent(), event, mKeyboardSwitcher.getKeyboardShiftMode(), mHandler,
                replaceVoiceDraft);
        updateStateAfterInputTransaction(transaction);
        mInputLogic.restartSuggestionsOnWordTouchedByCursor(mSettings.getCurrent(),
                mKeyboardSwitcher.getCurrentKeyboardScript());
        mKeyboardSwitcher.onEvent(event, getCurrentAutoCapsState(), getCurrentRecapitalizeState());
    }

    /**
     * Consume the one-use, short-lived vault authorization only in an ordinary prose field.
     * This path uses the normal editor transaction but never feeds the secret to personalization.
     */
    public boolean insertArmedPrivateGestureSecret() {
        if (!isInputViewShown() || getCurrentInputConnection() == null) return false;
        final SettingsValues current = mSettings.getCurrent();
        if (current == null) return false;
        final var attributes = current.mInputAttributes;
        final String targetPackage = attributes.mTargetApplicationPackageName;
        if (!attributes.mIsGeneralTextInput || attributes.mNoLearning || attributes.mIsPasswordField
                || current.mIncognitoModeEnabled
                || AccessibilityUtils.Companion.getInstance().isTouchExplorationEnabled()
                || SecureAppsPolicy.isSecure(KtxKt.prefs(this), targetPackage)
                || !KtxKt.prefs(this).getBoolean(PrivateGestureSession.PREF_ENABLED, false)) {
            return false;
        }
        final String privateText = PrivateGestureSession.consume();
        if (privateText == null || privateText.isEmpty()) return false;
        onPrivateVoiceTextInput(privateText);
        return true;
    }

    /** True only while Vault Setup is active on our own masked practice field. */
    public boolean isVaultPracticeTarget() {
        if (!VaultPracticeSession.isActive()) return false;
        final EditorInfo editor = getCurrentInputEditorInfo();
        return editor != null
                && getPackageName().equals(editor.packageName)
                && VaultGestureStore.isMaskedPassword(editor.inputType);
    }

    /** Credential insertion deliberately bypasses voice, gesture decoding and suggestion events. */
    public boolean isVaultPasswordTarget() {
        final EditorInfo editor = getCurrentInputEditorInfo();
        // Android validates EditorInfo.packageName against the focused IME client.
        // Recheck the actual binding UID as defense in depth, never an app label or prefix.
        final android.view.inputmethod.InputBinding binding = getCurrentInputBinding();
        if (!WhatsAppVaultPolicy.eligible(KtxKt.prefs(this), editor) || binding == null
                || AccessibilityUtils.Companion.getInstance().isTouchExplorationEnabled()) return false;
        final int uid = binding.getUid();
        if (mVaultUidEditorEpoch != mEditorFocusEpoch || mVaultCheckedUid != uid) {
            mVaultUidEditorEpoch = mEditorFocusEpoch;
            mVaultCheckedUid = uid;
            mVaultUidVerified = false;
            final String[] packages = getPackageManager().getPackagesForUid(uid);
            if (packages != null) for (String pkg : packages)
                if (WhatsAppVaultPolicy.PACKAGE.equals(pkg)) { mVaultUidVerified = true; break; }
        }
        return mVaultUidVerified;
    }

    public void insertVaultGesture(final float[] trace, final java.util.function.BooleanSupplier stillEligible) {
        if (!isInputViewShown() || !isVaultPasswordTarget() ||
                !KtxKt.prefs(this).getBoolean(VaultGestureStore.PREF_ENABLED, false)) return;
        final android.view.inputmethod.InputConnection connection = getCurrentInputConnection();
        if (connection == null) return;
        final long editor = mEditorFocusEpoch;
        final long selection = mVaultSelectionEpoch;
        VaultGestureStore.matchAsync(this, trace, secret -> {
            if (secret == null) {
                if (editor == mEditorFocusEpoch && selection == mVaultSelectionEpoch && isInputViewShown() && isVaultPasswordTarget()) {
                    AudioAndHapticFeedbackManager.getInstance().performSecureAppIncognitoWarning();
                    // Private gesture failure is haptic only: no public vault-identifying toast.
                }
                return;
            }
            try {
                if (mIsDestroyed || editor != mEditorFocusEpoch || selection != mVaultSelectionEpoch
                        || !isInputViewShown() || !isVaultPasswordTarget() || !stillEligible.getAsBoolean()
                        || connection != getCurrentInputConnection()
                        || !VaultGestureStore.isDeviceUnlocked(this)
                        || !KtxKt.prefs(this).getBoolean(VaultGestureStore.PREF_ENABLED, false)) return;
                // Store only metadata guard, never the code. Guard survives restart/refocus,
                // including the case where an ordinary WhatsApp editor has no stable ID.
                if (!WhatsAppVaultPolicy.protectBeforeInsert(KtxKt.prefs(this), getCurrentInputEditorInfo())) return;
                clearPendingPrivateLearning();
                resetSuggestionOrigin();
                mInlineDictation.cancel();
                mOfflineDictation.cancel();
                clearNativeInlineState();
                mInputLogic.preparePrivateCredential();
                loadSettings();
                if (!mSettings.getCurrent().mInputAttributes.mVaultPrivateEditor) return;
                final MainKeyboardView mainKeyboard = mKeyboardSwitcher.getMainKeyboardView();
                if (mainKeyboard != null) mainKeyboard.setGestureHandlingEnabledByUser(false, false, false);
                if (mInputView instanceof InputView inputView) inputView.refreshBoardPrivacy();
                if (hasSuggestionStripView()) mSuggestionStripView.onNewEditorSession();
                setSuggestedWords(SuggestedWords.getEmptyInstance());
                // Recheck ownership after preparation; no Enter, Send, clipboard or paste path.
                if (editor != mEditorFocusEpoch || selection != mVaultSelectionEpoch
                        || connection != getCurrentInputConnection() || !isVaultPasswordTarget()) return;
                if (connection.commitText(new String(secret), 1))
                    AudioAndHapticFeedbackManager.getInstance().performImportantActionConfirmation();
            } finally {
                java.util.Arrays.fill(secret, (char) 0);
            }
        });
    }

    /** Clipboard ranking may inspect only the already-maintained editor cache, never IPC. */
    public String cachedSmartPasteSuffix() {
        return ClipboardPrivacyPolicy.isPrivateEditor(getCurrentInputEditorInfo(),
                mSettings.getCurrent().mIncognitoModeEnabled) ? "" : mInputLogic.mConnection.cachedSmartPasteSuffix();
    }
    public boolean smartPasteIsComposing() { return mInputLogic.getComposingLength() > 0; }

    /** Cache-only prefilter: actual snippet candidates are verified at the host on show and tap. */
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
                || mSettings.getCurrent().isApplicationSpecifiedCompletionsOn()
                || mSuggestionStripView.blocksSmartSnippet()) return false;
        final View view = mClipboardHistoryManager.getSmartSnippetView(getCurrentInputEditorInfo(),mSuggestionStripView);
        if (view == null) return false;
        mSuggestionStripView.setExternalSuggestionView(view,false);
        return true;
    }

    /** Ordinary clipboard commits bypass the word-learning path. */
    private boolean clipboardDestinationCurrent(final long epoch, final InputConnection connection) {
        return isInputViewShown() && !mInlineProviderViewActive && connection != null
                && connection == getCurrentInputConnection() && epoch == editorGeneration()
                && !mSettings.getCurrent().mInputAttributes.mNoLearning
                && !mSettings.getCurrent().mInputAttributes.mVaultPrivateEditor
                && !WhatsAppVaultPolicy.isPrivateEditor(KtxKt.prefs(this), getCurrentInputEditorInfo())
                && !ClipboardPrivacyPolicy.isPrivateEditor(getCurrentInputEditorInfo(), mSettings.getCurrent().mIncognitoModeEnabled)
                && !helium314.keyboard.compat.IsLockedCompatKt.isDeviceLocked(this);
    }

    public ClipboardPasteTransaction.Outcome commitClipboardText(final String text, final long epoch,
            final InputConnection connection) {
        return commitClipboardTextInternal(text,epoch,connection,true,true);
    }
    public ClipboardPasteTransaction.Outcome commitSensitiveClipboardText(final String text, final long epoch,
            final InputConnection connection) {
        clearContextualRepaste();
        return commitClipboardTextInternal(text,epoch,connection,false,false);
    }
    private ClipboardPasteTransaction.Outcome commitClipboardTextInternal(final String text, final long epoch,
            final InputConnection connection, final boolean allowReceipt, final boolean newRepaste) {
        if (text == null || !ClipboardTextCapacity.accepts(text) || !clipboardDestinationCurrent(epoch,connection))
            return ClipboardPasteTransaction.Outcome.REJECTED;
        noteLocalSuggestionInput(ChatGptVoiceSuggestionStability.Origin.CLIPBOARD);
        cancelBackspaceSuggestionHold();
        mInputLogic.preparePrivateCredential();
        if (!clipboardDestinationCurrent(epoch,connection)) return ClipboardPasteTransaction.Outcome.REJECTED;
        if (!allowReceipt) mInputLogic.clearVerifiedEdits();
        final InputLogic.ContextEditCapture editCapture = allowReceipt && text.length() <= 8192 ? mInputLogic.captureContextEdit() : null;
        final ClipboardPasteTransaction.Receipt[] lastReceipt = {null};
        final ClipboardPasteTransaction.Outcome result = ClipboardPasteTransaction.execute(text,
            new ClipboardPasteTransaction.Host() {
                @Override public boolean current() { return clipboardDestinationCurrent(epoch,connection); }
                @Override public boolean beginBatch() { return connection.beginBatchEdit(); }
                @Override public void endBatch() { connection.endBatchEdit(); }
                @Override public boolean commit(String piece) { return connection.commitText(piece,1); }
                @Override public ClipboardPasteTransaction.Receipt receipt(int before) {
                    if (!current() || android.os.Build.VERSION.SDK_INT < 31) return null;
                    final android.view.inputmethod.SurroundingText s = connection.getSurroundingText(before,0,0);
                    if (s == null || !current() || s.getOffset() < 0) return null;
                    final int start = Math.min(s.getSelectionStart(),s.getSelectionEnd());
                    final int end = Math.max(s.getSelectionStart(),s.getSelectionEnd());
                    if (start < 0 || end > s.getText().length() ||
                            (long)s.getOffset() + end > Integer.MAX_VALUE) return null;
                    final ClipboardPasteTransaction.Receipt receipt = new ClipboardPasteTransaction.Receipt(s.getOffset()+start,s.getOffset()+end,
                            s.getText().subSequence(Math.max(0,start-before),start).toString());
                    if (before > 0) lastReceipt[0] = receipt;
                    return receipt;
                }
            });
        switch (result) {
            case CONFIRMED:
                ClipboardIssueDiagnostics.record(ClipboardIssueDiagnostics.Reason.PASTE_CONFIRMED); break;
            case RECEIPT_VERIFIED:
                ClipboardIssueDiagnostics.record(ClipboardIssueDiagnostics.Reason.PASTE_RECEIPT_VERIFIED); break;
            case ACCEPTED_UNVERIFIED:
                ClipboardIssueDiagnostics.record(ClipboardIssueDiagnostics.Reason.PASTE_COMMIT_ACCEPTED); break;
            case PARTIAL:
                ClipboardIssueDiagnostics.record(ClipboardIssueDiagnostics.Reason.PASTE_PARTIAL); break;
            case AMBIGUOUS:
                ClipboardIssueDiagnostics.record(ClipboardIssueDiagnostics.Reason.PASTE_DELIVERY_AMBIGUOUS); break;
            default:
                ClipboardIssueDiagnostics.record(ClipboardIssueDiagnostics.Reason.PASTE_FAILED); break;
        }
        if (result.getMayHaveDispatched() && clipboardDestinationCurrent(epoch,connection)) {
            final ClipboardPasteTransaction.Receipt receipt = lastReceipt[0];
            mInputLogic.mConnection.refreshAfterExternalClipboardEdit(receipt == null ? -1 : receipt.getStart(),
                    receipt == null ? -1 : receipt.getEnd());
            if (result.getVerified() && allowReceipt) {
                final boolean editVerified=mInputLogic.finishContextEdit(editCapture,text,InputLogic.ContextEditKind.PASTE);
                if (editVerified && newRepaste) rememberClipboardRepaste(text,epoch,connection);
            }
            mHandler.postResumeSuggestions(false);
        }
        return result;
    }

    /** Compatibility path for existing bounded contextual actions and OTP. */
    public boolean insertSmartPasteEntity(final String text, final long epoch,
            final InputConnection connection) {
        final ClipboardPasteTransaction.Outcome outcome = commitClipboardText(text,epoch,connection);
        return outcome.getVerified() || outcome == ClipboardPasteTransaction.Outcome.ACCEPTED_UNVERIFIED;
    }

    /** Only a deliberate tap in a recognized OTP field; never pass digits to the decoder. */
    public boolean insertCopiedVerificationCode(final String code, final long epoch,
            final android.view.inputmethod.InputConnection connection) {
        if (code == null || !code.matches("[0-9]{4,8}")
                || !helium314.keyboard.latin.brain.SmartPastePolicy.isOtpEditor(getCurrentInputEditorInfo())) return false;
        final ClipboardPasteTransaction.Outcome result=commitSensitiveClipboardText(code,epoch,connection);
        return result.getVerified() || result == ClipboardPasteTransaction.Outcome.ACCEPTED_UNVERIFIED;
    }

    /** Explicit extracted text insertion; never train the dictionaries or add history. */
    public boolean insertExtractedClipboardText(final String text, final long epoch,
            final android.view.inputmethod.InputConnection connection) {
        if (text == null || text.isEmpty() || text.length() > 512 || !isInputViewShown()
                || connection == null || connection != getCurrentInputConnection()
                || epoch != editorGeneration() || !mayUseTransientCorrectionMemory(mSettings.getCurrent())) return false;
        noteLocalSuggestionInput(ChatGptVoiceSuggestionStability.Origin.CLIPBOARD);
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
        final InputConnection connection = getCurrentInputConnection();
        final long epoch = editorGeneration();
        final int start = mInputLogic.mConnection.getExpectedSelectionStart();
        final int end = mInputLogic.mConnection.getExpectedSelectionEnd();
        if (connection == null || start < 0 || end < 0) return false;
        // Live dictation can already have left a verified prefix in editors that
        // reject composing updates. Never append the whole recovery transcript on
        // top of that prefix. Only trim an exact transcript-prefix/editor-suffix
        // match; ambiguous or short coincidences retain the full explicit recovery.
        final int contextLength = Math.min(16_384, text.length());
        final CharSequence before = start == end ? runCatchingTextBefore(connection, contextLength) : null;
        final String payload = helium314.keyboard.latin.voice.VoiceRecoveryTextPolicy.missingTail(text,
                before == null ? null : before.toString());
        if (payload.isEmpty()) return true; // Transcript is already present at the cursor.
        mInputLogic.mConnection.resetVoiceCommitReceipt();
        noteLocalSuggestionInput(ChatGptVoiceSuggestionStability.Origin.CLIPBOARD);
        onPrivateVoiceTextInput(payload);
        // Explicit recovery is not successful merely because dispatch returned.
        // Never retry an uncertain insertion, and leave the recovery item available.
        return voiceCommitVerified(payload, connection, epoch, Math.min(start, end));
    }

    private static CharSequence runCatchingTextBefore(final InputConnection connection, final int length) {
        try { return connection.getTextBeforeCursor(length, 0); }
        catch (RuntimeException unavailable) { return null; }
    }

    /** Editing receipts exclude additional contextual credential/structured destinations. */
    public boolean mayUseContextualEditing() {
        final EditorInfo editor=getCurrentInputEditorInfo();
        return editor!=null && mayUseTransientCorrectionMemory(mSettings.getCurrent())
                && !BrContextPolicy.classify(editor).isSensitive()
                && !helium314.keyboard.latin.brain.SmartPastePolicy.isOtpEditor(editor)
                && !isCredentialShortcutEditor(editor)
                && !AppProfileStore.get(this,editor.packageName).getPrivateMode();
    }

    /** Progressive edit recovery is unavailable while another surface owns editor mutations. */
    public boolean mayUseProgressiveDelete() {
        return isInputViewShown() && mayUseContextualEditing() && !mInlineProviderViewActive
                && mPendingInlineSuggestions == null && !mOfflineDictation.isForegroundActive()
                && !mSuggestionOrigin.isBoardActive();
    }

    /** End-caret metadata can be observed without enabling personalized learning. */
    private boolean mayObserveExternalSpeech(final SettingsValues values) {
        final EditorInfo editor = getCurrentInputEditorInfo();
        return values != null && editor != null && getCurrentInputConnection() != null
                && values.mInputAttributes.mIsGeneralTextInput && !values.mIncognitoModeEnabled
                && !values.mInputAttributes.mIsPasswordField && !values.mInputAttributes.mVaultPrivateEditor
                && !values.mInputAttributes.mBrContext.isSensitive()
                && !ClipboardPrivacyPolicy.isPrivateEditor(editor, false)
                && !WhatsAppVaultPolicy.isPrivateEditor(KtxKt.prefs(this), editor)
                && !SecureAppsPolicy.isSecure(KtxKt.prefs(this), editor.packageName)
                && !helium314.keyboard.compat.IsLockedCompatKt.isDeviceLocked(this);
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
        cancelTypingAccessoryRefresh();
        AdaptiveVoiceRetention.privacyBoundary();
        mInputLogic.clearNativeSelectionReceipt();
        mInputLogic.cancelContextDeleteBurst();
        clearContextualRepaste();
        mOfflineDictation.invalidatePrivateRecovery();
        if (mSuggestionStripView != null) mSuggestionStripView.clearEditorAccessory();
        mClipboardHistoryManager.onClipboardPrivacyBoundary();
        mClipboardHistoryManager.clearRecoveredTranscripts();
        mTextTools.dismiss();
        mClipboardHistoryManager.dismissExtraction();
        mClipboardHistoryManager.clearDecryptedHistory();
        mKeyboardActionListener.onGestureEditorBoundary();
        cancelBackspacePresentation();
        mEditorSessionGeneration.invalidate();
        resetSuggestionOrigin();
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

    /** RAM-only voice recovery is valid only in the editor that produced it. */
    public long voiceRecoveryEditorEpoch() { return mEditorFocusEpoch; }

    public void onStartBatchInput() {
        noteLocalSuggestionInput(ChatGptVoiceSuggestionStability.Origin.SWIPE);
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
        if (mSuggestionStripView != null) mSuggestionStripView.finishTypingPredictionFrame();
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

    private void setSuggestedWords(final SuggestedWords incomingWords) {
        final SuggestedWords suggestedWords = mInputLogic.applyCorrectionRejection(
                incomingWords, mSettings.getCurrent());
        if (suppressWordSuggestions() && !suggestedWords.isEmpty()
                && !suggestedWords.isPunctuationSuggestions()
                && suggestedWords.mInputStyle != SuggestedWords.INPUT_STYLE_APPLICATION_SPECIFIED) return;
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
                AccessoryPriorityPolicy.Incoming.WORDS)) {
            PredictionDiagnostics.delivery(PredictionDiagnostics.Delivery.OWNER_BLOCKED);
            return;
        }
        // TODO: Modify this when we support suggestions with hard keyboard
        if (!hasSuggestionStripView()) {
            return;
        }
        if (!onEvaluateInputViewShown()) {
            PredictionDiagnostics.delivery(PredictionDiagnostics.Delivery.WINDOW_NOT_READY);
            notePredictionReason("RENDER_NOT_VISIBLE");
            return;
        }
        if (currentSettingsValues.shouldReserveOrdinarySuggestionStrip()
                || currentSettingsValues.isSuggestionsEnabledPerUserSettings()) {
            mKeyboardSwitcher.restoreSuggestionStripForTyping();
        }
        if (currentSettingsValues.isSuggestionsEnabledPerUserSettings()) {
            notePredictionReason(!mDictionaryFacilitator.hasAtLeastOneInitializedMainDictionary()
                    ? "DICTIONARY_UNAVAILABLE" : suggestedWords.isEmpty() ? "PREDICTION_PENDING_OR_EMPTY" : "WORDS");
        } else {
            notePredictionReason(currentSettingsValues.mPredictionEligibilityReason);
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
            if (!mOfflineDictation.refreshRecoveryAccessory() && tryShowSmartSnippet()) {
                PredictionDiagnostics.delivery(PredictionDiagnostics.Delivery.OWNER_BLOCKED);
                return;
            }
            if (mClipboardHistoryManager.hasActiveSmartPaste())
                mClipboardHistoryManager.updateSmartPasteIntent(cachedSmartPasteSuffix(), smartPasteIsComposing());
            updateBrContextActionAccessory();
            final SuggestionStripView.BindingDisposition disposition = mSuggestionStripView.setSuggestions(
                    suggestedWords, mRichImm.getCurrentSubtype().isRtlSubtype());
            if (!noSuggestionsFromDictionaries) PredictionDiagnostics.delivery(
                    disposition == SuggestionStripView.BindingDisposition.BOUND
                            ? PredictionDiagnostics.Delivery.WORDS_BOUND
                            : PredictionDiagnostics.Delivery.OWNER_BLOCKED);
            // Auto hide the toolbar if dictionary suggestions are available
            if (currentSettingsValues.mAutoHideToolbar && !noSuggestionsFromDictionaries) {
                mSuggestionStripView.setToolbarVisibility(false);
            }
        }
    }

    private void clearPersonalFieldState() {
        mPersonalEntries = java.util.Collections.emptyList();
        mPersonalFieldEdited = false;
        mProtonPassIntent = null;
        mProtonPassEditor = -1;
        if (mSuggestionStripView != null) mSuggestionStripView.clearContextualEditorAccessory();
    }

    private boolean privateFieldAccessoriesBlocked(final EditorInfo editor) {
        final SettingsValues values = mSettings.getCurrent();
        return editor == null || values == null || getPackageName().equals(editor.packageName)
                || values.mIncognitoModeEnabled
                || values.mInputAttributes.mVaultPrivateEditor
                || WhatsAppVaultPolicy.isPrivateEditor(KtxKt.prefs(this), editor)
                || SecureAppsPolicy.isSecure(KtxKt.prefs(this), editor.packageName)
                || helium314.keyboard.compat.IsLockedCompatKt.isDeviceLocked(this);
    }

    private static boolean isPersonalFieldType(final SettingsValues values) {
        final BrContextPolicy.Field field = values.mInputAttributes.mBrContext.getField();
        return field == BrContextPolicy.Field.EMAIL || field == BrContextPolicy.Field.PERSON_NAME
                || field == BrContextPolicy.Field.PIN;
    }

    private PersonalFieldPolicy.Kind personalFieldKind() {
        final EditorInfo editor = getCurrentInputEditorInfo();
        final PersonalFieldPolicy.Kind kind = PersonalFieldPolicy.kind(editor);
        if (kind == null || privateFieldAccessoriesBlocked(editor)) return null;
        final SettingsValues values = mSettings.getCurrent();
        return values.mUsePersonalizedDicts && !ClipboardPrivacyPolicy.isPrivateEditor(editor, false)
                ? kind : null;
    }

    private void loadPersonalFieldSuggestions() {
        final long epoch = mEditorFocusEpoch;
        final long generation = editorGeneration();
        final EditorInfo editor = getCurrentInputEditorInfo();
        if (editor == null) return;
        if (isCredentialShortcutEditor(editor)) {
            mProtonPassIntent = PasswordManagerAction.launchIntent(this);
            mProtonPassEditor = epoch;
        }
        updateBrContextActionAccessory();
        final PersonalFieldPolicy.Kind kind = personalFieldKind();
        if (kind == null) return;
        final PersonalLearningVault vault = PersonalLearningVault.get(this);
        vault.enqueue(() -> {
            final java.util.List<PersonalLearningVault.Entry> entries;
            try {
                final String scope = kind == PersonalFieldPolicy.Kind.PIN ? editor.packageName : "";
                entries = new java.util.ArrayList<>();
                for (PersonalLearningVault.Entry entry : vault.entries()) {
                    if (entry.getKind() == kind && entry.getScope().equals(scope)) entries.add(entry);
                }
            } catch (Exception unavailable) {
                return;
            }
            mHandler.post(() -> {
                if (epoch != mEditorFocusEpoch || generation != editorGeneration() ||
                        !isInputViewShown() || mIsDestroyed || personalFieldKind() != kind) return;
                mPersonalEntries = entries;
                updateBrContextActionAccessory();
            });
        });
    }

    /** Called for a keyboard editor action. The caller records only if Android accepts the action. */
    public Runnable capturePersonalFieldSubmission() {
        if (!mPersonalFieldEdited || mPersonalSubmissionEditor == mEditorFocusEpoch ||
                !isInputViewShown()) return null;
        final PersonalFieldPolicy.Kind kind = personalFieldKind();
        if (kind == null) return null;
        final int cursor = mInputLogic.mConnection.getExpectedSelectionStart();
        if (cursor < 1 || cursor > PersonalFieldPolicy.MAX_LENGTH ||
                cursor != mInputLogic.mConnection.getExpectedSelectionEnd()) return null;
        final InputConnection connection = getCurrentInputConnection();
        final EditorInfo editor = getCurrentInputEditorInfo();
        final long epoch = mEditorFocusEpoch;
        final String value = readWholePersonalPrefix(connection, cursor);
        if (value == null || !PersonalFieldPolicy.INSTANCE.valid(kind, value) ||
                epoch != mEditorFocusEpoch || connection != getCurrentInputConnection() ||
                personalFieldKind() != kind) return null;
        final String scope = kind == PersonalFieldPolicy.Kind.PIN ? editor.packageName : "";
        if (scope == null) return null;
        return () -> {
            mPersonalFieldEdited = false;
            mPersonalSubmissionEditor = epoch;
            final PersonalLearningVault vault = PersonalLearningVault.get(this);
            final long revision = vault.revision();
            vault.enqueue(() -> {
                try {
                    vault.record(kind, scope, value, revision);
                } catch (Exception unavailable) {
                    // Unavailable storage cannot spill learning into another store.
                }
            });
        };
    }

    private static String readWholePersonalPrefix(final InputConnection connection, final int cursor) {
        if (connection == null) return null;
        try {
            final CharSequence before = connection.getTextBeforeCursor(cursor + 1, 0);
            final CharSequence after = connection.getTextAfterCursor(1, 0);
            return before != null && before.length() == cursor && after != null && after.length() == 0
                    ? before.toString() : null;
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    private boolean isCredentialShortcutEditor(final EditorInfo editor) {
        if (editor == null) return false;
        final BrContextPolicy.Field field = BrContextPolicy.classify(editor).getField();
        if (field != BrContextPolicy.Field.PASSWORD) {
            return CredentialShortcutPolicy.eligible(editor) && !privateFieldAccessoriesBlocked(editor);
        }
        // Password fields set automatic incognito for typing. An explicit
        // launcher action has no access to editor text.
        final SharedPreferences prefs = KtxKt.prefs(this);
        return !getPackageName().equals(editor.packageName)
                && !WhatsAppVaultPolicy.isPrivateEditor(prefs, editor)
                && !SecureAppsPolicy.isSecure(prefs, editor.packageName)
                && !AppProfileStore.get(this, editor.packageName).privateMode(
                        prefs.getBoolean(Settings.PREF_ALWAYS_INCOGNITO_MODE, Defaults.PREF_ALWAYS_INCOGNITO_MODE))
                && !helium314.keyboard.compat.IsLockedCompatKt.isDeviceLocked(this);
    }

    /** Footer launcher uses the same credential policy as the provider accessory. */
    public boolean canOfferProtonPass() {
        return isInputViewShown() && !mOfflineDictation.isForegroundActive()
                && isCredentialShortcutEditor(getCurrentInputEditorInfo());
    }

    public boolean openProtonPassFromFooter() {
        if (!canOfferProtonPass()) return false;
        final Intent target = PasswordManagerAction.launchIntent(this);
        return target != null && PasswordManagerAction.open(this, target);
    }

    private boolean showPersonalOrProtonAccessory(final EditorInfo editor) {
        final long epoch = mEditorFocusEpoch;
        final long generation = editorGeneration();
        final Intent proton = mProtonPassEditor == epoch && isCredentialShortcutEditor(editor)
                ? mProtonPassIntent : null;
        final Runnable openProton = proton == null ? null : () -> {
            if (epoch == mEditorFocusEpoch && generation == editorGeneration() &&
                    !mInlineProviderViewActive && isInputViewShown() &&
                    isCredentialShortcutEditor(getCurrentInputEditorInfo())) {
                PasswordManagerAction.open(this, proton);
            }
        };
        if (!mPersonalEntries.isEmpty() && personalFieldKind() != null) {
            final int start = mInputLogic.mConnection.getExpectedSelectionStart();
            final String prefix = start == 0 ? "" : cachedSmartPasteSuffix();
            if (start >= 0 && prefix.length() == start && start == mInputLogic.mConnection.getExpectedSelectionEnd()) {
                final InputConnection connection = getCurrentInputConnection();
                for (int index = 0; index < mPersonalEntries.size(); index++) {
                    final PersonalLearningVault.Entry entry = mPersonalEntries.get(index);
                    final boolean isPin = entry.getKind() == PersonalFieldPolicy.Kind.PIN;
                    final String value = entry.getValue();
                    if (!matchesPersonalPrefix(entry, prefix)) continue;
                    final String label = isPin ? getString(R.string.personal_vault_use_pin) : value;
                    mSuggestionStripView.showContextualEditorAccessory(
                            openProton == null ? R.drawable.ic_board_context_clean : R.drawable.ic_board_password_key,
                            label, "personal:" + epoch + ":" + generation + ":" + index,
                            () -> insertPersonalEntry(entry, connection, epoch, generation), true, openProton);
                    return true;
                }
            }
        }
        if (openProton == null) return false;
        mSuggestionStripView.showContextualEditorAccessory(R.drawable.ic_board_password_key,
                getString(R.string.proton_pass_chip_label), "proton:" + epoch, openProton, true);
        return true;
    }

    private static boolean matchesPersonalPrefix(final PersonalLearningVault.Entry entry, final String prefix) {
        return entry.getKind() == PersonalFieldPolicy.Kind.PIN ? prefix.isEmpty()
                : prefix.length() < entry.getValue().length()
                  && entry.getValue().regionMatches(true, 0, prefix, 0, prefix.length());
    }

    private boolean personalEntryIsCurrent(final PersonalLearningVault.Entry entry,
            final InputConnection connection, final long epoch, final long generation) {
        return epoch == mEditorFocusEpoch && generation == editorGeneration()
                && connection != null && connection == getCurrentInputConnection()
                && !mInlineProviderViewActive && isInputViewShown() && personalFieldKind() == entry.getKind()
                && mPersonalEntries.contains(entry);
    }

    private void insertPersonalEntry(final PersonalLearningVault.Entry entry,
            final InputConnection connection, final long epoch, final long generation) {
        if (!personalEntryIsCurrent(entry, connection, epoch, generation)) return;
        final RichInputConnection richConnection = mInputLogic.mConnection;
        final int start = richConnection.getExpectedSelectionStart();
        if (start < 0 || start > PersonalFieldPolicy.MAX_LENGTH ||
                start != richConnection.getExpectedSelectionEnd()) return;
        final String prefix = readWholePersonalPrefix(connection, start);
        if (prefix == null || !matchesPersonalPrefix(entry, prefix)) return;
        mInputLogic.prepareForContextualAction();
        if (!personalEntryIsCurrent(entry, connection, epoch, generation) ||
                start != richConnection.getExpectedSelectionStart() ||
                start != richConnection.getExpectedSelectionEnd() ||
                !prefix.equals(readWholePersonalPrefix(connection, start))) return;
        if (start > 0 && !richConnection.setSelection(0, start)) return;
        if (!personalEntryIsCurrent(entry, connection, epoch, generation)) return;
        mPersonalFieldEdited = false;
        mInputLogic.commitContextualAction(entry.getValue(), 1);
    }

    /** A native, non-destructive action. Eligibility uses absolute offsets or
     * a bounded idle observation; no editor contents are retained. */
    private long mSelectAllProbeEpoch = -1;
    private int mSelectAllProbeStart = -1, mSelectAllProbeEnd = -1, mSelectAllAfter = -1;
    private boolean mSelectAllMultiline;
    private final Runnable mSelectAllProbe = this::probeContextualSelectAll;

    private boolean mayOfferContextualSelectAll() {
        final EditorInfo editor = getCurrentInputEditorInfo();
        final SettingsValues values = mSettings.getCurrent();
        if (editor == null || values == null || !isInputViewShown() || mIsDestroyed
                || getCurrentInputConnection() == null || mInlineProviderViewActive
                || mPendingInlineSuggestions != null || mOfflineDictation.isForegroundActive()
                || values.mInputAttributes.mIsPasswordField || values.mInputAttributes.mVaultPrivateEditor
                || WhatsAppVaultPolicy.isPrivateEditor(KtxKt.prefs(this), editor)
                || isCredentialShortcutEditor(editor)
                || helium314.keyboard.latin.brain.SmartPastePolicy.isOtpEditor(editor)
                || helium314.keyboard.compat.IsLockedCompatKt.isDeviceLocked(this)) return false;
        final BrContextPolicy.Snapshot context = BrContextPolicy.classify(editor);
        return !context.isSensitive() && (context.getField() == BrContextPolicy.Field.GENERAL
                || context.getField() == BrContextPolicy.Field.SEARCH);
    }

    private void scheduleContextualSelectAllProbe() {
        mHandler.removeCallbacks(mSelectAllProbe);
        if (!mayOfferContextualSelectAll() || !mayUseContextualEditing()) return;
        final int start = mInputLogic.mConnection.getExpectedSelectionStart();
        final int end = mInputLogic.mConnection.getExpectedSelectionEnd();
        if (ContextualSelectAllPolicy.probeLength(start, end) > 0)
            mHandler.postDelayed(mSelectAllProbe, 250L);
    }

    private void probeContextualSelectAll() {
        if (!mayOfferContextualSelectAll() || !mayUseContextualEditing()) return;
        final InputConnection connection = getCurrentInputConnection();
        final long epoch = editorGeneration();
        final int start = mInputLogic.mConnection.getExpectedSelectionStart();
        final int end = mInputLogic.mConnection.getExpectedSelectionEnd();
        final int limit = ContextualSelectAllPolicy.probeLength(start, end);
        if (limit <= 0) return;
        int after = -1;
        boolean multiline = false;
        try {
            final CharSequence result = connection.getTextAfterCursor(limit, 0);
            if (result != null && result.length() <= limit) {
                after = result.length();
            }
        } catch (RuntimeException unavailable) { /* No text logging or guessed range. */ }
        if (epoch != editorGeneration() || connection != getCurrentInputConnection()
                || !mayOfferContextualSelectAll() || !mayUseContextualEditing()
                || start != mInputLogic.mConnection.getExpectedSelectionStart()
                || end != mInputLogic.mConnection.getExpectedSelectionEnd()) return;
        mSelectAllProbeEpoch = epoch;
        mSelectAllProbeStart = start;
        mSelectAllProbeEnd = end;
        mSelectAllAfter = after;
        mSelectAllMultiline = multiline;
        updateBrContextActionAccessory();
    }

    private boolean contextualSelectAllEligible() {
        if (!mayOfferContextualSelectAll()) return false;
        final int start = mInputLogic.mConnection.getExpectedSelectionStart();
        final int end = mInputLogic.mConnection.getExpectedSelectionEnd();
        final int after = mayUseContextualEditing() && mSelectAllProbeEpoch == editorGeneration()
                && mSelectAllProbeStart == start && mSelectAllProbeEnd == end ? mSelectAllAfter : -1;
        return ContextualSelectAllPolicy.shouldOffer(start, end, after,
                after >= 0 && mSelectAllMultiline);
    }

    private boolean showContextualSelectAll() {
        if (!contextualSelectAllEligible()) return false;
        final InputConnection connection = getCurrentInputConnection();
        final long epoch = editorGeneration();
        mSuggestionStripView.showSelectAllAccessory("select-all:" + epoch, () -> {
            if (epoch != editorGeneration() || connection != getCurrentInputConnection()) return;
            try {
                if (connection.performContextMenuAction(android.R.id.selectAll)) {
                    mSuggestionStripView.showCopyAllAccessory("copy-all:" + epoch, () -> {
                        if (epoch != editorGeneration() || connection != getCurrentInputConnection()) return;
                        try {
                            if (connection.performContextMenuAction(android.R.id.copy)) {
                                mClipboardHistoryManager.suppressRecentPasteForEditor(epoch);
                            }
                        } catch (RuntimeException ignored) {}
                    });
                } else {
                    android.widget.Toast.makeText(this, R.string.board_context_select_all_unavailable,
                            android.widget.Toast.LENGTH_SHORT).show();
                }
            } catch (RuntimeException unavailable) {
                android.widget.Toast.makeText(this, R.string.board_context_select_all_unavailable,
                        android.widget.Toast.LENGTH_SHORT).show();
            }
        });
        return true;
    }

    /** Bounded cached suffix evaluation; action writes are revalidated against the live host on tap. */
    private long mTypingAccessoryEpoch = -1;
    private long mTypingAccessoryFocus = -1;
    private InputConnection mTypingAccessoryConnection;
    private final Runnable mTypingAccessoryRefresh = () -> {
        final boolean valid = !mIsDestroyed && isInputViewShown()
                && mTypingAccessoryEpoch == editorGeneration()
                && mTypingAccessoryFocus == mEditorFocusEpoch
                && mTypingAccessoryConnection != null
                && mTypingAccessoryConnection == getCurrentInputConnection();
        cancelTypingAccessoryRefresh();
        if (valid) updateBrContextActionAccessory();
    };

    private void scheduleTypingAccessoryRefresh() {
        mHandler.removeCallbacks(mTypingAccessoryRefresh);
        mTypingAccessoryEpoch = editorGeneration();
        mTypingAccessoryFocus = mEditorFocusEpoch;
        mTypingAccessoryConnection = getCurrentInputConnection();
        mHandler.postDelayed(mTypingAccessoryRefresh, 60L);
    }

    private void cancelTypingAccessoryRefresh() {
        mHandler.removeCallbacks(mTypingAccessoryRefresh);
        mTypingAccessoryEpoch = -1;
        mTypingAccessoryFocus = -1;
        mTypingAccessoryConnection = null;
    }

    private void updateBrContextActionAccessory() {
        // A fresh prediction or explicit action supersedes the coalesced refresh.
        cancelTypingAccessoryRefresh();
        if (mSuggestionStripView == null) return;
        if (mInlineProviderViewActive) {
            mSuggestionStripView.clearAudioRecoveryAccessory();
            mSuggestionStripView.clearContextualEditorAccessory();
            return;
        }
        if (showPersonalOrProtonAccessory(getCurrentInputEditorInfo())) return;
        if (mInputLogic.refreshVerifiedEditAccessory()) return;
        if (refreshContextualRepaste()) return;
        if (mOfflineDictation.refreshRecoveryAccessory()) return;
        if (mClipboardHistoryManager.hasActiveSmartPaste() || mSuggestionStripView.hasHigherPriorityEditorAccessory()) {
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
            // No-learning and explicit incognito may use a selection action
            // based only on offsets, never a surrounding-text probe.
            if (!showContextualSelectAll()) mSuggestionStripView.clearContextualEditorAccessory();
            return;
        }
        final String suffix = cachedSmartPasteSuffix();
        if (suffix.isEmpty() || suffix.length() > 96) {
            if (!showContextualSelectAll()) mSuggestionStripView.clearContextualEditorAccessory();
            return;
        }
        final int start = mInputLogic.mConnection.getExpectedSelectionStart();
        final int end = mInputLogic.mConnection.getExpectedSelectionEnd();
        final android.view.inputmethod.InputConnection connection = getCurrentInputConnection();
        if (connection == null || start < 0 || start != end) {
            if (!showContextualSelectAll()) mSuggestionStripView.clearContextualEditorAccessory();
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
            if (!showContextualSelectAll()) mSuggestionStripView.clearContextualEditorAccessory();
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
            if (!isInputViewShown() || preparedSuffix == null || !suffix.contentEquals(preparedSuffix)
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
                final EditorInfo dateEditor = getCurrentInputEditorInfo();
                final SettingsValues dateValues = mSettings.getCurrent();
                if (!isInputViewShown() || connection != getCurrentInputConnection() || epoch != editorGeneration()
                        || dateEditor == null || dateValues == null
                        || helium314.keyboard.latin.brain.BrContextPolicy.classify(dateEditor).getLayoutIdentity() != contextIdentity
                        || mInputLogic.mConnection.getExpectedSelectionStart() != selectionStart
                        || mInputLogic.mConnection.getExpectedSelectionEnd() != start
                        || ClipboardPrivacyPolicy.isPrivateEditor(dateEditor, dateValues.mIncognitoModeEnabled)
                        || WhatsAppVaultPolicy.isPrivateEditor(KtxKt.prefs(this), dateEditor)
                        || SecureAppsPolicy.isSecure(KtxKt.prefs(this), dateEditor.packageName)) return;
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
        if (suppressWordSuggestions()
                && suggestedWords.mInputStyle != SuggestedWords.INPUT_STYLE_APPLICATION_SPECIFIED) {
            ChatGptVoiceSuggestionStability.recordDeferredSuggestion();
            notePredictionReason("DICTATION_SUPPRESSION");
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

    public boolean suppressWordSuggestions() {
        return mSuggestionOrigin.shouldSuppress(android.os.SystemClock.uptimeMillis());
    }

    /** Shared event-driven recovery gate; preserve explicit panels, user and
     * privacy policy, native provider/OTP ownership, swipe and dictation. */
    public boolean canRefreshVisiblePredictions() {
        if (mIsDestroyed || !mFrostedWindowVisible || !isInputViewShown()
                || mSuggestionStripView == null || mInlineProviderViewActive
                || mVoiceRecoveryEditDock != null || mClipboardHistoryManager.hasSmartSnippetScene()
                || mSuggestionStripView.hasExclusivePredictionAccessory()
                || suppressWordSuggestions() || isBackspaceSuggestionHoldActive()
                || mInputLogic.isSwipePredictionActive() || getCurrentInputConnection() == null) return false;
        final SettingsValues values = mSettings.getCurrent();
        final EditorInfo editor = getCurrentInputEditorInfo();
        return values != null && editor != null && values.mInputAttributes.isSameInputType(editor, isFullscreenMode())
                && values.isSuggestionsEnabledPerUserSettings() && values.needsToLookupSuggestions()
                && !values.isApplicationSpecifiedCompletionsOn()
                && !helium314.keyboard.compat.IsLockedCompatKt.isDeviceLocked(this)
                && !mKeyboardSwitcher.isShowingEmojiPalettes() && !mKeyboardSwitcher.isShowingKlipyPalettes()
                && !mKeyboardSwitcher.isShowingClipboardHistory() && !mKeyboardSwitcher.isShowingAiWritingTools()
                && !mKeyboardSwitcher.isShowingAccessPointMenu();
    }

    /** Lifecycle/owner transitions only. No draw-loop or polling callback. */
    public void requestVisiblePredictionRefresh() {
        if (mIsDestroyed || !mFrostedWindowVisible) return;
        final long generation = mEditorSessionGeneration.current();
        if (mVisiblePredictionRefreshGeneration == generation) return;
        mHandler.removeCallbacks(mRefreshVisiblePredictions);
        mVisiblePredictionRefreshGeneration = generation;
        mHandler.post(mRefreshVisiblePredictions);
    }

    private void refreshVisiblePredictions() {
        final long generation = mVisiblePredictionRefreshGeneration;
        mVisiblePredictionRefreshGeneration = -1L;
        if (!mEditorSessionGeneration.accepts(generation) || !canRefreshVisiblePredictions()
                || mHandler.hasPendingUpdateSuggestions() || mHandler.hasPendingResumeSuggestions()
                || mInputLogic.hasCurrentOrdinaryPredictionRequest()
                || !mKeyboardSwitcher.restoreSuggestionStripForTyping()) return;
        PredictionDiagnostics.delivery(PredictionDiagnostics.Delivery.RECOVERY_REQUESTED);
        mHandler.postRecoveredSuggestionStrip(SuggestedWords.INPUT_STYLE_TYPING);
    }

    private void settleExternalHostEdit() {
        if (mSuggestionOrigin.settleHostEdit(android.os.SystemClock.uptimeMillis())
                && !mIsDestroyed && isInputViewShown()) {
            final SettingsValues values = mSettings.getCurrent();
            final int style = (mInputLogic.getComposingLength() > 0
                    || (values != null && mInputLogic.mConnection.isCursorTouchingWord(
                            values.mSpacingAndPunctuations, false)))
                    ? SuggestedWords.INPUT_STYLE_TYPING
                    : SuggestedWords.INPUT_STYLE_PREDICTION;
            mHandler.postUpdateSuggestionStrip(style);
        }
    }

    private void resetSuggestionOrigin() {
        mInputLogic.clearNativeSelectionReceipt();
        mInputLogic.cancelContextDeleteBurst();
        clearContextualRepaste();
        mSuggestionOrigin.resetEditor();
        mHandler.removeCallbacks(mSettleExternalHostEdit);
        mHandler.removeCallbacks(mRefreshVisiblePredictions);
        mVisiblePredictionRefreshGeneration = -1L;
        mInputLogic.invalidateSuggestionRequests();
        if (mSuggestionStripView != null) mSuggestionStripView.finishTypingPredictionFrame();
    }

    private void noteLocalSuggestionInput(final ChatGptVoiceSuggestionStability.Origin origin) {
        noteLocalSuggestionInput(origin, false);
    }

    private void noteLocalSuggestionInput(final ChatGptVoiceSuggestionStability.Origin origin,
            final boolean deferTypingPresentation) {
        final boolean wasSuppressed = suppressWordSuggestions();
        // A local mutation must not replace a host-owned composing transcript.
        if (mSuggestionOrigin.hasHostComposition()
                && origin != ChatGptVoiceSuggestionStability.Origin.CURSOR)
            mInputLogic.mConnection.finishComposingText();
        mSuggestionOrigin.noteLocal(origin, android.os.SystemClock.uptimeMillis());
        mHandler.removeCallbacks(mSettleExternalHostEdit);
        if (wasSuppressed) {
            mHandler.cancelUpdateSuggestionStrip();
            mHandler.cancelResumeSuggestions();
            mInputLogic.discardSuggestionCandidates();
        }
        if (origin == ChatGptVoiceSuggestionStability.Origin.MANUAL
                || origin == ChatGptVoiceSuggestionStability.Origin.SWIPE) {
            if(mContextualRepaste!=null) {
                mContextualRepaste.suppressed=true;
                if(mSuggestionStripView!=null)
                    mSuggestionStripView.clearEditorAccessoryIfLabel(R.string.board_context_repaste);
            }
            if (!deferTypingPresentation) restoreTypingPredictionFrame();
        }
    }

    private void restoreTypingPredictionFrame() {
        final SettingsValues values = mSettings.getCurrent();
        if (values != null && values.isSuggestionsEnabledPerUserSettings()
                && !values.isApplicationSpecifiedCompletionsOn()
                && !values.mInputAttributes.mIsPasswordField
                && !values.mInputAttributes.mVaultPrivateEditor
                && mKeyboardSwitcher.restoreSuggestionStripForTyping()
                && !mInlineProviderViewActive && mSuggestionStripView != null)
            mSuggestionStripView.beginTypingPredictionFrame();
    }

    private void discardPredictionStateForDictation() {
        cancelBackspacePresentation();
        cancelPendingEmptyPredictionClear();
        mHandler.cancelUpdateSuggestionStrip();
        mHandler.cancelResumeSuggestions();
        mInputLogic.discardSuggestionCandidates();
        mStartupSuggestionSeedVisible = false;
        AccessibilityUtils.Companion.getInstance().setAutoCorrection(SuggestedWords.getEmptyInstance());
        if (!mInlineProviderViewActive && mSuggestionStripView != null && isInputViewShown()
                && !mSettings.getCurrent().isApplicationSpecifiedCompletionsOn())
            mSuggestionStripView.clearWordSuggestionsForDictation();
    }

    void onBoardDictationLifecycle(final boolean active) {
        if (active) {
            mSuggestionOrigin.beginBoardDictation();
            mHandler.removeCallbacks(mSettleExternalHostEdit);
            discardPredictionStateForDictation();
        } else if (mSuggestionOrigin.endBoardDictation() && !mIsDestroyed && isInputViewShown()) {
            // A final speech commit immediately cancels this fresh query.
            mHandler.postUpdateSuggestionStrip(SuggestedWords.INPUT_STYLE_PREDICTION);
        }
    }

    /** Reopen the normal prediction path after a settled, complete board delivery. */
    void onVerifiedBoardDictation(final InputConnection connection, final long epoch) {
        if (connection == null || connection != getCurrentInputConnection() || epoch != editorGeneration()
                || !canRefreshVisiblePredictions()
                || !BrSuggestionBrain.isEligible(this, getCurrentInputEditorInfo(), mSettings.getCurrent())) return;
        mHandler.cancelUpdateSuggestionStrip();
        mHandler.cancelResumeSuggestions();
        mInputLogic.resumePredictionsAfterVerifiedDictation();
        mHandler.postUpdateSuggestionStrip(SuggestedWords.INPUT_STYLE_PREDICTION);
    }

    void onBoardDictationDraft() {
        if (mSuggestionOrigin.origin() != ChatGptVoiceSuggestionStability.Origin.BOARD_DICTATION) {
            mSuggestionOrigin.noteBoardText();
            discardPredictionStateForDictation();
        }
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
    // Transient receipt for a single strip sequence. Never contains draft text.
    private int mSequenceIntent, mSequenceFirst, mSequenceNext, mSequenceLength;
    private String mSequenceLast;
    private android.view.inputmethod.InputConnection mSequenceConnection;
    private long mSequenceEpoch;

    private void clearEmojiSequence() {
        mSequenceIntent = 0;
        mSequenceLast = null;
        mSequenceConnection = null;
        mSequenceLength = 0;
    }

    private boolean sameEmojiSequence() {
        return mSequenceIntent != 0 && mSequenceConnection == getCurrentInputConnection()
                && mSequenceEpoch == editorGeneration() && hasVerifiedEmojiContinuation(true);
    }

    public boolean prefersStopEmojiContinuation() {
        return mSequenceIntent != 0 && helium314.keyboard.keyboard.emoji.BrrSmartEmojiEngine
                .prefersStop(this, getCurrentInputEditorInfo(), mSequenceIntent, mSequenceFirst);
    }

    public String preferredEmojiSequenceNext() {
        return mSequenceIntent == 0 ? null : helium314.keyboard.keyboard.emoji.BrrSmartEmojiEngine
                .preferredSequenceNext(this, getCurrentInputEditorInfo(), mSequenceIntent, mSequenceFirst);
    }

    private void recordEmojiSequencePick(final int intent, final String emoji,
            final boolean continuing) {
        final int choice = helium314.keyboard.keyboard.emoji.BrrSmartEmojiEngine
                .sequenceChoice(continuing ? mSequenceIntent : intent, emoji);
        if (continuing && choice >= 0) {
            mSequenceLength = Math.min(3, mSequenceLength + 1);
            if (choice != mSequenceFirst) mSequenceNext = choice;
            mSequenceLast = emoji;
        } else {
            clearEmojiSequence();
            if (intent <= 0 || choice < 0) return;
            mSequenceIntent = intent;
            mSequenceFirst = mSequenceNext = choice;
            mSequenceLength = 1;
            mSequenceLast = emoji;
            mSequenceConnection = getCurrentInputConnection();
            mSequenceEpoch = editorGeneration();
        }
    }

    private boolean beforeEmojiSequenceText(final int codePoint, final int keyCode, final boolean functional) {
        if (mSequenceIntent == 0) return false;
        if (functional) {
            if (keyCode == KeyCode.DELETE) clearEmojiSequence();
            return false;
        }
        if (!Character.isLetter(codePoint) || !sameEmojiSequence()) {
            clearEmojiSequence();
            return false;
        }
        return true;
    }

    private void afterEmojiSequenceText(final int codePoint) {
        try {
            final android.view.inputmethod.InputConnection connection = getCurrentInputConnection();
            final String tail = mSequenceLast + new String(Character.toChars(codePoint));
            final CharSequence actual = connection == null ? null
                    : connection.getTextBeforeCursor(tail.length(), 0);
            if (connection == mSequenceConnection && editorGeneration() == mSequenceEpoch
                    && android.text.TextUtils.equals(tail, actual)) {
                helium314.keyboard.keyboard.emoji.BrrSmartEmojiEngine.noteSequence(this,
                        getCurrentInputEditorInfo(), mSequenceIntent, mSequenceFirst,
                        mSequenceNext, mSequenceLength);
            }
        } catch (RuntimeException ignored) { /* uncertain host receives no credit */ }
        clearEmojiSequence();
    }

    public boolean hasVerifiedEmojiContinuation(final boolean verifyHost) {
        return mInputLogic != null && mInputLogic.hasEmojiContinuation(verifyHost);
    }

    @Override
    public void pickSuggestionManually(final SuggestedWordInfo suggestionInfo) {
        noteLocalSuggestionInput(ChatGptVoiceSuggestionStability.Origin.MANUAL);
        mClipboardHistoryManager.onSmartSnippetTyping();
        // A deliberate tap is observable; it is NOT proof that the prediction was correct.
        // Never count interactions in incognito, password or non-prose editor fields.
        if (helium314.keyboard.keyboard.emoji.EmojiContextEligibility.isEligible(
                getCurrentInputEditorInfo(), mSettings.getCurrent().mIncognitoModeEnabled)) {
            helium314.keyboard.latin.brain.BrainPerformanceMetrics.recordManualTap(
                    suggestionInfo.isEmoji());
        }
        if (suggestionInfo.isEmoji()) {
            final boolean sequenceContinues = sameEmojiSequence();
            if (!sequenceContinues) clearEmojiSequence();
            CharSequence emojiContextBefore = null;
            try {
                final android.view.inputmethod.InputConnection connection = getCurrentInputConnection();
                if (connection != null && BrSuggestionBrain.isEligible(this,
                        getCurrentInputEditorInfo(), mSettings.getCurrent()))
                    emojiContextBefore = connection.getTextBeforeCursor(160, 0);
            } catch (RuntimeException ignored) { /* no learning without context */ }
            final InputTransaction emojiTransaction = mInputLogic.onInsertEmojiSuggestion(
                    mSettings.getCurrent(), suggestionInfo.mWord,
                    mKeyboardSwitcher.getKeyboardShiftMode(), mHandler);
            updateStateAfterInputTransaction(emojiTransaction);
            if (hasVerifiedEmojiContinuation(true)) {
                final int intent = sequenceContinues ? mSequenceIntent
                        : helium314.keyboard.keyboard.emoji.BrrSmartEmojiEngine.sequenceIntent(emojiContextBefore);
                recordEmojiSequencePick(intent, suggestionInfo.mWord, sequenceContinues);
            } else clearEmojiSequence();
            if (hasVerifiedEmojiContinuation(true) &&
                    helium314.keyboard.keyboard.emoji.EmojiContextEligibility.isEligible(
                    getCurrentInputEditorInfo(), mSettings.getCurrent().mIncognitoModeEnabled)) {
                final EmojiPalettesView emojiPalettesView = mKeyboardSwitcher.getEmojiPalettesView();
                if (emojiPalettesView != null) {
                    emojiPalettesView.addRecentEmoji(suggestionInfo.mWord);
                } else {
                    // The Emoji panel is lazy. A strip-only Emoji selection
                    // still teaches the SAME context model as an Emoji-page tap.
                    BrSuggestionBrain.learnEmoji(this, this, getCurrentInputEditorInfo(),
                            mSettings.getCurrent(), emojiContextBefore, suggestionInfo.mWord);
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
            if (!mKeyboardSwitcher.restoreSuggestionStripForAccessory()) {
                mClipboardHistoryManager.releaseClipboardAccessory();
                return false;
            }
            mSuggestionStripView.setExternalSuggestionView(clipboardView, false);
            notePredictionReason("CONTEXTUAL_ACCESSORY");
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
        clearNativeInlineState();
        setNeutralSuggestionStrip();
        mOfflineDictation.refreshRecoveryAccessory();
        if (mSettings.getCurrent().shouldReserveOrdinarySuggestionStrip()
                || mSettings.getCurrent().isSuggestionsEnabledPerUserSettings())
            mKeyboardSwitcher.restoreSuggestionStripForTyping();
        if (mSettings.getCurrent().isSuggestionsEnabledPerUserSettings())
            mHandler.postUpdateSuggestionStrip(SuggestedWords.INPUT_STYLE_TYPING);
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

        feedbackManager.performKeyHapticFeedback(keyboardView, code, hapticEvent);
        feedbackManager.performAudioFeedback(code, hapticEvent);
    }

    // Hooks for hardware keyboard
    private final android.util.SparseBooleanArray mSnippetHardwareKeys = new android.util.SparseBooleanArray();
    @Override
    public boolean onKeyDown(final int keyCode, final KeyEvent keyEvent) {
        if (mVoiceRecoveryEditDock != null) {
            if (keyCode == KeyEvent.KEYCODE_BACK) return true;
            if (keyEvent.isSystem()) return super.onKeyDown(keyCode, keyEvent);
            mSnippetHardwareKeys.put(keyCode, true);
            mVoiceRecoveryEditDock.hardwareKey(keyEvent);
            return true;
        }
        if (mClipboardHistoryManager.hasSmartSnippetScene()) {
            if (keyCode == KeyEvent.KEYCODE_BACK) return true;
            if (keyEvent.isSystem()) return super.onKeyDown(keyCode,keyEvent);
            mSnippetHardwareKeys.put(keyCode,true);
            mClipboardHistoryManager.onSmartSnippetHardwareKey(keyEvent);
            return true;
        }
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
        if (mSnippetHardwareKeys.get(keyCode)) {
            mSnippetHardwareKeys.delete(keyCode);
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_BACK && mVoiceRecoveryEditDock != null) {
            dismissAudioRecoveryConfirmation();
            return true;
        }
        if (mVoiceRecoveryEditDock != null && !keyEvent.isSystem()) return true;
        if (keyCode == KeyEvent.KEYCODE_BACK && mClipboardHistoryManager.handleSmartSnippetBack()) return true;
        if (mClipboardHistoryManager.hasSmartSnippetScene() && !keyEvent.isSystem()) return true;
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
    private final BroadcastReceiver mVoiceScreenOffReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                mOfflineDictation.onScreenOff();
                AdaptiveVoiceRetention.screenOff();
                PerformanceDay.visibility(false);
                PredictionDiagnostics.privateBoundary();
                helium314.keyboard.latin.utils.PredictionTrace.clear();
                helium314.keyboard.latin.utils.TypingCapture.clear();
                helium314.keyboard.latin.utils.ReportSnapshots.INSTANCE.clear();
                cancelTypingAccessoryRefresh();
            }
        }
    };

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
        if (Build.VERSION.SDK_INT < 31 || mBlurCapabilityListener != null) return;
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
        if (level == TRIM_MEMORY_RUNNING_LOW || level == TRIM_MEMORY_RUNNING_CRITICAL
                || level >= TRIM_MEMORY_BACKGROUND) AdaptiveVoiceRetention.memoryPressure();
        if (level >= TRIM_MEMORY_UI_HIDDEN && !isInputViewShown()) {
            deallocateMemory();
            mClipboardHistoryManager.clearDecryptedHistory();
        }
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
