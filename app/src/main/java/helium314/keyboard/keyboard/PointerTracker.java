/*
 * Copyright (C) 2010 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package helium314.keyboard.keyboard;

import static java.lang.Math.abs;

import android.content.res.Resources;
import android.content.res.TypedArray;
import android.os.SystemClock;
import android.os.Trace;
import android.view.MotionEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import helium314.keyboard.latin.utils.SwipeTestSession;
import helium314.keyboard.event.HapticEvent;
import helium314.keyboard.keyboard.internal.BatchInputArbiter;
import helium314.keyboard.keyboard.internal.BatchInputArbiter.BatchInputArbiterListener;
import helium314.keyboard.keyboard.internal.BogusMoveEventDetector;
import helium314.keyboard.keyboard.internal.DrawingProxy;
import helium314.keyboard.keyboard.internal.GestureEnabler;
import helium314.keyboard.keyboard.internal.GestureStrokeDrawingParams;
import helium314.keyboard.keyboard.internal.GestureStrokeDrawingPoints;
import helium314.keyboard.keyboard.internal.GestureStrokeRecognitionParams;
import helium314.keyboard.keyboard.internal.PointerTrackerQueue;
import helium314.keyboard.keyboard.internal.TimerProxy;
import helium314.keyboard.keyboard.internal.TypingTimeRecorder;
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode;
import helium314.keyboard.latin.R;
import helium314.keyboard.latin.common.Constants;
import helium314.keyboard.latin.common.CoordinateUtils;
import helium314.keyboard.latin.common.InputPointers;
import helium314.keyboard.latin.define.DebugFlags;
import helium314.keyboard.latin.settings.Settings;
import helium314.keyboard.latin.settings.SettingsValues;
import helium314.keyboard.latin.utils.KtxKt;
import helium314.keyboard.latin.utils.Log;


import java.util.ArrayList;
import java.util.Locale;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicLong;

public final class PointerTracker implements PointerTrackerQueue.Element,
        BatchInputArbiterListener {
    private static final String TAG = PointerTracker.class.getSimpleName();
    private static final boolean DEBUG_EVENT = false;
    private static final boolean DEBUG_MOVE_EVENT = false;
    private static final boolean DEBUG_LISTENER = false;
    private static final boolean DEBUG_MODE = DebugFlags.DEBUG_ENABLED || DEBUG_EVENT;

    static final class PointerTrackerParams {
        public final boolean mKeySelectionByDraggingFinger;
        public final int mTouchNoiseThresholdTime;
        public final int mTouchNoiseThresholdDistance;
        public final int mSuppressKeyPreviewAfterBatchInputDuration;
        public final int mKeyRepeatStartTimeout;
        public final int mKeyRepeatInterval;

        public PointerTrackerParams(final TypedArray mainKeyboardViewAttr) {
            mKeySelectionByDraggingFinger = mainKeyboardViewAttr.getBoolean(
                    R.styleable.MainKeyboardView_keySelectionByDraggingFinger, false);
            mTouchNoiseThresholdTime = mainKeyboardViewAttr.getInt(
                    R.styleable.MainKeyboardView_touchNoiseThresholdTime, 0);
            mTouchNoiseThresholdDistance = mainKeyboardViewAttr.getDimensionPixelSize(
                    R.styleable.MainKeyboardView_touchNoiseThresholdDistance, 0);
            mSuppressKeyPreviewAfterBatchInputDuration = mainKeyboardViewAttr.getInt(
                    R.styleable.MainKeyboardView_suppressKeyPreviewAfterBatchInputDuration, 0);
            mKeyRepeatStartTimeout = mainKeyboardViewAttr.getInt(
                    R.styleable.MainKeyboardView_keyRepeatStartTimeout, 0);
            mKeyRepeatInterval = mainKeyboardViewAttr.getInt(
                    R.styleable.MainKeyboardView_keyRepeatInterval, 0);
        }
    }

    // map to store static objects that should be unique for each DrawingProxy (i.e. MainKeyboardView as of now)
    // this is a workaround, so we can have a MainKeyboardView in emoji and clipboard views too
    // but it will not allow two simultaneously displayed MainKeyboardViews
    private static final WeakHashMap<DrawingProxy, Object[]> sProxyMap = new WeakHashMap<>(4);

    // called when creating a new InputView
    // not sure why this is necessary... maybe misunderstanding regarding WeakHashMap?
    public static void clearOldViewData() {
        sProxyMap.clear();
    }

    public static void switchTo(DrawingProxy drawingProxy) {
        sDrawingProxy = drawingProxy;
        final Object[] thatArray = sProxyMap.get(drawingProxy); // if it's null, the view we're switching to should not exist
        sParams = (PointerTrackerParams) thatArray[0];
        sGestureStrokeRecognitionParams = (GestureStrokeRecognitionParams) thatArray[1];
        sGestureStrokeDrawingParams = (GestureStrokeDrawingParams) thatArray[2];
        sTypingTimeRecorder = (TypingTimeRecorder) thatArray[3];
        sTimerProxy = (TimerProxy) thatArray[4];
        //noinspection unchecked
        sTrackers = (ArrayList<PointerTracker>) thatArray[5];
    }

    private static final GestureEnabler sGestureEnabler = new GestureEnabler();
    // Aggregate counters only; never retain paths, coordinates, key codes,
    // words, editor text or any other typed content for diagnostics.
    private static final AtomicLong sGesturePointerDowns = new AtomicLong();
    private static final AtomicLong sGestureGateBlockedDowns = new AtomicLong();
    private static final AtomicLong sGestureTrackingArmed = new AtomicLong();
    private static final AtomicLong sGestureTrackingMoves = new AtomicLong();
    private static final AtomicLong sGestureInvalidAreaCancels = new AtomicLong();
    private static final AtomicLong sGestureStarts = new AtomicLong();
    private static final AtomicLong sGestureTrailDispatches = new AtomicLong();
    private static final AtomicLong sGestureBatchEnds = new AtomicLong();
    private static final AtomicLong sGestureBatchCancels = new AtomicLong();

    /** Safe runtime gate/counter snapshot for an explicit diagnostic copy. */
    public static String getGestureRuntimeDiagnostics() {
        return "gesture_gate{" + sGestureEnabler.diagnosticState() + "}"
                + " pointer_downs=" + sGesturePointerDowns.get()
                + " gate_blocked_downs=" + sGestureGateBlockedDowns.get()
                + " tracking_armed=" + sGestureTrackingArmed.get()
                + " tracking_moves=" + sGestureTrackingMoves.get()
                + " invalid_area_cancels=" + sGestureInvalidAreaCancels.get()
                + " gestures_started=" + sGestureStarts.get()
                + " trail_dispatches=" + sGestureTrailDispatches.get()
                + " batch_ends=" + sGestureBatchEnds.get()
                + " batch_cancels=" + sGestureBatchCancels.get();
    }

    // Parameters for pointer handling.
    private static PointerTrackerParams sParams;
    private static final int sPointerStep = KtxKt.dpToPx(10, Resources.getSystem());
    private static GestureStrokeRecognitionParams sGestureStrokeRecognitionParams;
    private static GestureStrokeDrawingParams sGestureStrokeDrawingParams;

    private static ArrayList<PointerTracker> sTrackers = new ArrayList<>();
    private static final PointerTrackerQueue sPointerTrackerQueue = new PointerTrackerQueue();

    public final int mPointerId;

    private static DrawingProxy sDrawingProxy;
    private static TimerProxy sTimerProxy;
    private static KeyboardActionListener sListener = KeyboardActionListener.EMPTY_LISTENER;

    // The {@link KeyDetector} is set whenever the down event is processed. Also this is updated
    // when new {@link Keyboard} is set by {@link #setKeyDetector(KeyDetector)}.
    private KeyDetector mKeyDetector = new KeyDetector();
    private Keyboard mKeyboard;
    private final BogusMoveEventDetector mBogusMoveEventDetector = new BogusMoveEventDetector();

    private boolean mIsDetectingGesture = false; // per PointerTracker.
    private int mSwipeTestMoves;
    private int mSwipeTestTrails;
    private static boolean sInGesture = false;
    private static TypingTimeRecorder sTypingTimeRecorder;

    // The position and time at which first down event occurred.
    private long mDownTime;
    @NonNull
    private final int[] mDownCoordinates = CoordinateUtils.newInstance();
    private long mUpTime;

    // The current key where this pointer is.
    private Key mCurrentKey = null;
    // The position where the current key was recognized for the first time.
    private int mKeyX;
    private int mKeyY;

    // Last pointer position.
    private int mLastX;
    private int mLastY;
    private int mStartX;
    private int mDeleteLastX;
    private int mDeleteRemainder;
    private int mStartY;
    private long mStartTime;
    private boolean mInHorizontalSwipe = false;
    private boolean mInVerticalSwipe = false;

    // true if keyboard layout has been changed.
    private boolean mKeyboardLayoutHasBeenChanged;
    private int keyboardChangeOccupiedHeightDifference;

    // true if this pointer is no longer triggering any action because it has been canceled.
    private boolean mIsTrackingForActionDisabled;

    // the popup keys panel currently being shown. equals null if no panel is active.
    private PopupKeysPanel mPopupKeysPanel;

    // true if this pointer is in the dragging finger mode.
    boolean mIsInDraggingFinger;
    // true if this pointer is sliding from a modifier key and in the sliding key input mode,
    // so that further modifier keys should be ignored.
    boolean mIsInSlidingKeyInput;
    // Immutable functional origin survives synchronous layout replacement on key-down.
    private FunctionalModifierGesture mModifierGesture;
    private KeyboardActionListener mModifierOwner;
    private Key mModifierOriginKey;
    private int mRawTouchX, mRawTouchY;
    private KeyboardActionListener mAdaptivePopupOwner;
    // if not a NOT_A_CODE, the key of this code is repeating
    private int mCurrentRepeatingKeyCode = Constants.NOT_A_CODE;

    // true if dragging finger is allowed.
    private boolean mIsAllowedDraggingFinger;
    // true if a keyswipe gesture is enabled and warranted.
    private boolean mKeySwipeAllowed = false;
    private int mSwipeOriginCode = Constants.NOT_A_CODE;
    private static boolean sInKeySwipe = false;

    // Touchpad mode for cursor control
    private final TouchpadHandler mTouchpadHandler = new TouchpadHandler();

    private final BatchInputArbiter mBatchInputArbiter;
    private final GestureStrokeDrawingPoints mGestureStrokeDrawingPoints;

    // TODO: Add PointerTrackerFactory singleton and move some class static methods into it.
    public static void init(final TypedArray mainKeyboardViewAttr, final TimerProxy timerProxy,
            final DrawingProxy drawingProxy) {
        sParams = new PointerTrackerParams(mainKeyboardViewAttr);
        sGestureStrokeRecognitionParams = new GestureStrokeRecognitionParams(mainKeyboardViewAttr);
        sGestureStrokeDrawingParams = new GestureStrokeDrawingParams(mainKeyboardViewAttr);
        sTypingTimeRecorder = new TypingTimeRecorder(
                sGestureStrokeRecognitionParams.mStaticTimeThresholdAfterFastTyping,
                sParams.mSuppressKeyPreviewAfterBatchInputDuration);

        final Resources res = mainKeyboardViewAttr.getResources();
        BogusMoveEventDetector.init(res);

        sTimerProxy = timerProxy;
        sDrawingProxy = drawingProxy;
        sTrackers = new ArrayList<>();

        sProxyMap.put(drawingProxy, new Object[] {
                sParams,
                sGestureStrokeRecognitionParams,
                sGestureStrokeDrawingParams,
                sTypingTimeRecorder,
                sTimerProxy,
                sTrackers
        });
    }

    // Note that this method is called from a non-UI thread.
    public static void setMainDictionaryAvailability(final boolean mainDictionaryAvailable) {
        sGestureEnabler.setMainDictionaryAvailability(mainDictionaryAvailable);
    }

    public static void setGestureHandlingEnabledByUser(final boolean gestureHandlingEnabledByUser) {
        sGestureEnabler.setGestureHandlingEnabledByUser(gestureHandlingEnabledByUser);
    }

    public static void setSuggestionHeaderVisible(final boolean visible) {
        sGestureEnabler.setSuggestionHeaderVisible(visible);
    }

    public static PointerTracker getPointerTracker(final int id) {
        final ArrayList<PointerTracker> trackers = sTrackers;

        // Create pointer trackers until we can get 'id+1'-th tracker, if needed.
        for (int i = trackers.size(); i <= id; i++) {
            final PointerTracker tracker = new PointerTracker(i);
            trackers.add(tracker);
        }

        return trackers.get(id);
    }

    public static boolean isAnyInDraggingFinger() {
        return sPointerTrackerQueue.isAnyInDraggingFinger();
    }

    public static void cancelAllPointerTrackers() {
        sPointerTrackerQueue.cancelAllPointerTrackers();
    }

    public static void setKeyboardActionListener(final KeyboardActionListener listener) {
        sListener = listener;
    }

    public static boolean isKeyboardActionListener(final KeyboardActionListener listener) {
        return sListener == listener;
    }

    public static String getKeyboardActionListenerNameForDebug() {
        return sListener == null ? "null" : sListener.getClass().getSimpleName();
    }

    public static void setKeyDetector(final KeyDetector keyDetector) {
        final Keyboard keyboard = keyDetector.getKeyboard();
        if (keyboard == null) {
            return;
        }
        final int trackersSize = sTrackers.size();
        for (int i = 0; i < trackersSize; ++i) {
            final PointerTracker tracker = sTrackers.get(i);
            tracker.setKeyDetectorInner(keyDetector);
        }
        sGestureEnabler.setPasswordMode(keyboard.mId.passwordInput());
    }

    public static void setReleasedKeyGraphicsToAllKeys() {
        final int trackersSize = sTrackers.size();
        for (int i = 0; i < trackersSize; ++i) {
            final PointerTracker tracker = sTrackers.get(i);
            tracker.setReleasedKeyGraphics(tracker.getKey(), true);
        }
    }

    public static void dismissAllPopupKeysPanels() {
        final int trackersSize = sTrackers.size();
        for (int i = 0; i < trackersSize; ++i) {
            final PointerTracker tracker = sTrackers.get(i);
            tracker.cancelPopupSelection();
        }
    }

    private PointerTracker(final int id) {
        mPointerId = id;
        mBatchInputArbiter = new BatchInputArbiter(id, sGestureStrokeRecognitionParams);
        mGestureStrokeDrawingPoints = new GestureStrokeDrawingPoints(sGestureStrokeDrawingParams);
    }

    // Returns true if keyboard has been changed by this callback.
    private boolean callListenerOnPressAndCheckKeyboardLayoutChange(@NonNull final Key key, final int repeatCount) {
        // While gesture input is going on, this method should be a no-operation. But when gesture
        // input has been canceled, <code>sInGesture</code> and <code>mIsDetectingGesture</code>
        // are set to false. To keep this method is a no-operation,
        // <code>mIsTrackingForActionDisabled</code> should also be taken account of.
        if (sInGesture || mIsDetectingGesture || mIsTrackingForActionDisabled) {
            return false;
        }
        final boolean ignoreModifierKey = mIsInDraggingFinger && key.isModifier();
        if (DEBUG_LISTENER) {
            Log.d(TAG, String.format(Locale.US, "[%d] onPress    : %s%s%s%s", mPointerId,
                Constants.printableCode(key.getCode()),
                ignoreModifierKey ? " ignoreModifier" : "",
                key.isEnabled() ? "" : " disabled",
                repeatCount > 0 ? " repeatCount=" + repeatCount : "")
            );
        }
        if (ignoreModifierKey) {
            return false;
        }
        if (key.isEnabled()) {
            final HapticEvent hapticEvent = repeatCount == 0 ? HapticEvent.KEY_PRESS : HapticEvent.KEY_REPEAT;
            sListener.onPressKey(key.getCode(), repeatCount, getActivePointerTrackerCount() == 1, hapticEvent);
            final boolean keyboardLayoutHasBeenChanged = mKeyboardLayoutHasBeenChanged;
            mKeyboardLayoutHasBeenChanged = false;
            sTimerProxy.startTypingStateTimer(key);
            return keyboardLayoutHasBeenChanged;
        }
        return false;
    }

    // Note that we need primaryCode argument because the keyboard may in shifted state and the
    // primaryCode is different from {@link Key#mKeyCode}.
    private void callListenerOnCodeInput(final Key key, final int primaryCode, final int x,
            final int y, final long eventTime, final boolean isKeyRepeat, final boolean physicalTap) {
        final boolean ignoreModifierKey = mIsInDraggingFinger && key.isModifier()
                && key.getCode() != KeyCode.NUMPAD; // we allow for the numpad to be toggled from sliding input
        final boolean altersCode = key.altCodeWhileTyping() && sTimerProxy.isTypingState() && !isClearlyInsideKey(key, x, y);
        final int code = altersCode ? key.getAltCode() : primaryCode;
        if (DEBUG_LISTENER) {
            final String output = code == KeyCode.MULTIPLE_CODE_POINTS
                    ? key.getOutputText() : Constants.printableCode(code);
            Log.d(TAG, String.format(Locale.US, "[%d] onCodeInput: %4d %4d %s%s%s%s", mPointerId, x, y,
                    output, ignoreModifierKey ? " ignoreModifier" : "",
                    altersCode ? " altersCode" : "", key.isEnabled() ? "" : " disabled"));
        }
        if (ignoreModifierKey) {
            return;
        }
        // Even if the key is disabled, it should respond if it is in the altCodeWhileTyping state.
        if (key.isEnabled() || altersCode) {
            sTypingTimeRecorder.onCodeInput(code, eventTime);
            final String outputText = code == KeyCode.MULTIPLE_CODE_POINTS ? key.getOutputText() : null;
            if (code == KeyCode.MULTIPLE_CODE_POINTS) {
                sListener.onTextInput(outputText);
            } else if (code != KeyCode.NOT_SPECIFIED) {
                if (mKeyboard.hasProximityCharsCorrection(code)) {
                    if (physicalTap && !altersCode && AdaptiveTouchGeometry.index(code) >= 0
                            && mKeyboard.mId.isAlphabetKeyboard()) {
                        sListener.onTapCodeInput(mKeyboard, code, x, y);
                    } else sListener.onCodeInput(code, x, y, isKeyRepeat);
                } else {
                    sListener.onCodeInput(code, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, isKeyRepeat);
                }
            }
        }
    }

    // Note that we need primaryCode argument because the keyboard may be in shifted state and the
    // primaryCode is different from {@link Key#mKeyCode}.
    private void callListenerOnRelease(final Key key, final int primaryCode, final boolean withSliding) {
        // See the comment at {@link #callListenerOnPressAndCheckKeyboardLayoutChange(Key}}.
        if (sInGesture || mIsDetectingGesture || mIsTrackingForActionDisabled) {
            return;
        }
        final boolean ignoreModifierKey = mIsInDraggingFinger && key.isModifier();
        if (DEBUG_LISTENER) {
            Log.d(TAG, String.format(Locale.US, "[%d] onRelease  : %s%s%s%s", mPointerId,
                    Constants.printableCode(primaryCode),
                    withSliding ? " sliding" : "", ignoreModifierKey ? " ignoreModifier" : "",
                    key.isEnabled() ?  "": " disabled"));
        }
        if (ignoreModifierKey) {
            return;
        }
        if (key.isEnabled()) {
            sListener.onReleaseKey(primaryCode, withSliding);
        }
    }

    private void callListenerOnFinishSlidingInput() {
        if (DEBUG_LISTENER) {
            Log.d(TAG, String.format(Locale.US, "[%d] onFinishSlidingInput", mPointerId));
        }
        sListener.onFinishSlidingInput();
    }

    private void callListenerOnCancelInput() {
        if (DEBUG_LISTENER) {
            Log.d(TAG, String.format(Locale.US, "[%d] onCancelInput", mPointerId));
        }
        sListener.onCancelInput();
    }

    private void setKeyDetectorInner(final KeyDetector keyDetector) {
        final Keyboard keyboard = keyDetector.getKeyboard();
        if (keyboard == null) {
            return;
        }
        if (keyDetector == mKeyDetector && keyboard == mKeyboard) {
            return;
        }
        if (mKeyboard != null) {
            // changing keyboards may change height
            // since y is measured from top of view, this change needs to be considered in some places
            keyboardChangeOccupiedHeightDifference = keyboard.mOccupiedHeight - mKeyboard.mOccupiedHeight;
        }
        mKeyDetector = keyDetector;
        mKeyboard = keyboard;
        // Mark that keyboard layout has been changed.
        mKeyboardLayoutHasBeenChanged = true;
        final int keyWidth = mKeyboard.mMostCommonKeyWidth;
        final int keyHeight = mKeyboard.mMostCommonKeyHeight;
        mBatchInputArbiter.setKeyboardGeometry(keyWidth, mKeyboard.mOccupiedHeight);
        // Keep {@link #mCurrentKey} that comes from previous keyboard. The key preview of
        // {@link #mCurrentKey} will be dismissed by {@setReleasedKeyGraphics(Key)} via
        // {@link onMoveEventInternal(int,int,long)} or {@link #onUpEventInternal(int,int,long)}.
        mBogusMoveEventDetector.setKeyboardGeometry(keyWidth, keyHeight);
    }

    @Override
    public boolean isInDraggingFinger() {
        return mIsInDraggingFinger;
    }

    public boolean isFunctionalModifierSlide() { return mModifierGesture != null; }
    public Key getLongPressKey() { return mModifierGesture != null && !mModifierGesture.isDragging() ? mModifierOriginKey : mCurrentKey; }

    @Nullable
    public Key getKey() {
        return mCurrentKey;
    }

    @Override
    public boolean isModifier() {
        return mModifierGesture != null ? !mModifierGesture.isDragging() : mCurrentKey != null && mCurrentKey.isModifier();
    }

    public Key getKeyOn(final int x, final int y) {
        return mKeyDetector.detectHitKey(x, y);
    }

    private void setReleasedKeyGraphics(@Nullable final Key key, final boolean withAnimation) {
        if (key == null) {
            return;
        }

        sDrawingProxy.onKeyReleased(key, withAnimation);

        if (key.isShift()) {
            for (final Key shiftKey : mKeyboard.mShiftKeys) {
                if (shiftKey != key) {
                    sDrawingProxy.onKeyReleased(shiftKey, false);
                }
            }
        }

        if (key.altCodeWhileTyping()) {
            final int altCode = key.getAltCode();
            final Key altKey = mKeyboard.getKey(altCode);
            if (altKey != null) {
                sDrawingProxy.onKeyReleased(altKey, false);
            }
            for (final Key k : mKeyboard.mAltCodeKeysWhileTyping) {
                if (k != key && k.getAltCode() == altCode) {
                    sDrawingProxy.onKeyReleased(k, false);
                }
            }
        }
    }

    private static boolean needsToSuppressKeyPreviewPopup(final long eventTime) {
        if (!sGestureEnabler.shouldHandleGesture()) return false;
        return sTypingTimeRecorder.needsToSuppressKeyPreviewPopup(eventTime);
    }

    private void setPressedKeyGraphics(@Nullable final Key key, final long eventTime) {
        if (key == null) {
            return;
        }

        // Even if the key is disabled, it should respond if it is in the altCodeWhileTyping state.
        final boolean altersCode = key.altCodeWhileTyping() && sTimerProxy.isTypingState();
        final boolean needsToUpdateGraphics = key.isEnabled() || altersCode;
        if (!needsToUpdateGraphics) {
            return;
        }

        final boolean noKeyPreview = sInGesture || needsToSuppressKeyPreviewPopup(eventTime);
        final boolean forcePreview = mModifierGesture != null && mModifierGesture.isDragging()
                && key.isEnabled() && FunctionalModifierGesture.isTextTarget(key.getCode());
        sDrawingProxy.onKeyPressed(key, !noKeyPreview || forcePreview, forcePreview);

        if (key.isShift()) {
            for (final Key shiftKey : mKeyboard.mShiftKeys) {
                if (shiftKey != key) {
                    sDrawingProxy.onKeyPressed(shiftKey, false);
                }
            }
        }

        if (altersCode) {
            final int altCode = key.getAltCode();
            final Key altKey = mKeyboard.getKey(altCode);
            if (altKey != null) {
                sDrawingProxy.onKeyPressed(altKey, false);
            }
            for (final Key k : mKeyboard.mAltCodeKeysWhileTyping) {
                if (k != key && k.getAltCode() == altCode) {
                    sDrawingProxy.onKeyPressed(k, false);
                }
            }
        }
    }

    public GestureStrokeDrawingPoints getGestureStrokeDrawingPoints() {
        return mGestureStrokeDrawingPoints;
    }

    public void getLastCoordinates(@NonNull final int[] outCoords) {
        CoordinateUtils.set(outCoords, mLastX, mLastY);
    }

    public long getDownTime() {
        return mDownTime;
    }

    public void getDownCoordinates(@NonNull final int[] outCoords) {
        CoordinateUtils.copy(outCoords, mDownCoordinates);
    }

    private Key onDownKey(final int x, final int y, final long eventTime) {
        mDownTime = eventTime;
        CoordinateUtils.set(mDownCoordinates, x, y);
        mBogusMoveEventDetector.onDownKey();
        return onMoveToNewKey(onMoveKeyInternal(x, y), x, y);
    }

    private static int getDistance(final int x1, final int y1, final int x2, final int y2) {
        return (int)Math.hypot(x1 - x2, y1 - y2);
    }

    private Key onMoveKeyInternal(final int x, final int y) {
        mBogusMoveEventDetector.onMoveKey(getDistance(x, y, mLastX, mLastY));
        mLastX = x;
        mLastY = y;
        return mKeyDetector.detectHitKey(x, y);
    }

    private Key onMoveKey(final int x, final int y) {
        return onMoveKeyInternal(x, y);
    }

    private Key onMoveToNewKey(final Key newKey, final int x, final int y) {
        mCurrentKey = newKey;
        mKeyX = x;
        mKeyY = y;
        return newKey;
    }

    /* package */ static int getActivePointerTrackerCount() {
        return sPointerTrackerQueue.size();
    }

    private boolean isOldestTrackerInQueue() {
        return sPointerTrackerQueue.getOldestElement() == this;
    }

    // Implements {@link BatchInputArbiterListener}.
    @Override
    public void onStartBatchInput() {
        if (DEBUG_LISTENER) {
            Log.d(TAG, String.format(Locale.US, "[%d] onStartBatchInput", mPointerId));
        }
        sListener.onStartBatchInput();
        dismissAllPopupKeysPanels();
        sTimerProxy.cancelLongPressTimersOf(this);
    }

    private void showGestureTrail() {
        if (mIsTrackingForActionDisabled) {
            return;
        }
        // A gesture floating preview text will be shown at the oldest pointer/finger on the screen.
        if (sDrawingProxy != null) {
            sGestureTrailDispatches.incrementAndGet();
            if (SwipeTestSession.isKeyboardRecording()) mSwipeTestTrails++;
            sDrawingProxy.showGestureTrail(this, isOldestTrackerInQueue());
        }
    }

    public void updateBatchInputByTimer(final long syntheticMoveEventTime) {
        mBatchInputArbiter.updateBatchInputByTimer(syntheticMoveEventTime, this);
    }

    // Implements {@link BatchInputArbiterListener}.
    @Override
    public void onUpdateBatchInput(final InputPointers aggregatedPointers, final long eventTime) {
        if (DEBUG_LISTENER) {
            Log.d(TAG, String.format(Locale.US, "[%d] onUpdateBatchInput: batchPoints=%d", mPointerId,
                    aggregatedPointers.getPointerSize()));
        }
        sListener.onUpdateBatchInput(aggregatedPointers);
    }

    // Implements {@link BatchInputArbiterListener}.
    @Override
    public void onStartUpdateBatchInputTimer() {
        sTimerProxy.startUpdateBatchInputTimer(this);
    }

    // Implements {@link BatchInputArbiterListener}.
    @Override
    public void onEndBatchInput(final InputPointers aggregatedPointers, final long eventTime) {
        sGestureBatchEnds.incrementAndGet();
        SwipeTestSession.keyboardEvent("batch_ended", "");
        sTypingTimeRecorder.onEndBatchInput(eventTime);
        sTimerProxy.cancelAllUpdateBatchInputTimers();
        if (mIsTrackingForActionDisabled) {
            return;
        }
        if (DEBUG_LISTENER) {
            Log.d(TAG, String.format(Locale.US, "[%d] onEndBatchInput   : batchPoints=%d",
                    mPointerId, aggregatedPointers.getPointerSize()));
        }
        sListener.onEndBatchInput(aggregatedPointers);
    }

    private void cancelBatchInput() {
        cancelAllPointerTrackers();
        mIsDetectingGesture = false;
        if (!sInGesture) {
            return;
        }
        sGestureBatchCancels.incrementAndGet();
        SwipeTestSession.keyboardEvent("batch_cancelled", "");
        sInGesture = false;
        if (DEBUG_LISTENER) {
            Log.d(TAG, String.format(Locale.US, "[%d] onCancelBatchInput", mPointerId));
        }
        sListener.onCancelBatchInput();
    }

    public void processMotionEvent(final MotionEvent me, final KeyDetector keyDetector) {
        final int action = me.getActionMasked();
        final long eventTime = me.getEventTime();
        if (action == MotionEvent.ACTION_MOVE) {
            // When this pointer is the only active pointer and is showing a popup keys panel,
            // we should ignore other pointers' motion event.
            final boolean shouldIgnoreOtherPointers =
                    isShowingPopupKeysPanel() && getActivePointerTrackerCount() == 1;
            final int pointerCount = me.getPointerCount();
            for (int index = 0; index < pointerCount; index++) {
                final int id = me.getPointerId(index);
                if (TouchpadHandler.shouldIgnorePointerMotion(id)) continue;
                if (shouldIgnoreOtherPointers && id != mPointerId) {
                    continue;
                }
                final int x = (int)me.getX(index);
                final int y = (int)me.getY(index);
                final PointerTracker tracker = getPointerTracker(id);
                tracker.captureRawTouch(me, index);
                tracker.onMoveEvent(x, y, eventTime, me);
            }
            return;
        }
        final int index = me.getActionIndex();
        final int x = (int)me.getX(index);
        final int y = (int)me.getY(index);
        captureRawTouch(me, index);
        switch (action) {
            case MotionEvent.ACTION_DOWN -> onDownEvent(x, y, eventTime, keyDetector);
            case MotionEvent.ACTION_POINTER_DOWN -> {
                if (!TouchpadHandler.onSecondaryPointerDown(me.getPointerId(index))) {
                    for (int i=0;i<me.getPointerCount();i++) if (i!=index) {
                        final PointerTracker other=getPointerTracker(me.getPointerId(i));
                        if (other.mModifierGesture != null && !other.mModifierGesture.isDragging()) {
                            other.mModifierGesture.markChord();
                            sTimerProxy.cancelLongPressTimersOf(other);
                        }
                    }
                    onDownEvent(x, y, eventTime, keyDetector);
                }
            }
            case MotionEvent.ACTION_UP -> onUpEvent(x, y, eventTime);
            case MotionEvent.ACTION_POINTER_UP -> {
                if (!TouchpadHandler.onSecondaryPointerUp(me.getPointerId(index)))
                    onUpEvent(x, y, eventTime);
            }
            case MotionEvent.ACTION_CANCEL -> onCancelEvent(x, y, eventTime);
        }
    }

    // Raw window coordinates are independent of an IME relayout during this touch.
    private void captureRawTouch(MotionEvent event, int index) {
        mRawTouchX = (int)(event.getRawX() - event.getX() + event.getX(index));
        mRawTouchY = (int)(event.getRawY() - event.getY() + event.getY(index));
    }

    private void onDownEvent(final int x, final int y, final long eventTime,
            final KeyDetector keyDetector) {
        setKeyDetectorInner(keyDetector);
        if (DEBUG_EVENT) {
            printTouchEvent("onDownEvent:", x, y, eventTime);
        }
        // Naive up-to-down noise filter.
        final long deltaT = eventTime - mUpTime;
        if (deltaT >= 0 && deltaT < sParams.mTouchNoiseThresholdTime) {
            final int distance = getDistance(x, y, mLastX, mLastY);
            if (distance < sParams.mTouchNoiseThresholdDistance
                    && eventTime == mUpTime) {
                if (DEBUG_MODE)
                    Log.w(TAG, String.format(Locale.US, "[%d] onDownEvent:"
                            + " ignore potential noise: time=%d distance=%d",
                            mPointerId, deltaT, distance));
                cancelTrackingForAction();
                return;
            }
        }

        final Key key = getKeyOn(x, y);
        sGesturePointerDowns.incrementAndGet();
        mSwipeTestMoves = 0;
        mSwipeTestTrails = 0;
        if (SwipeTestSession.isKeyboardRecording()) SwipeTestSession.keyboardEvent("pointer_down", sGestureEnabler.diagnosticState());
        mBogusMoveEventDetector.onActualDownEvent(x, y);
        if (key != null && key.isModifier()) {
            if (sInGesture) {
                // Make sure not to interrupt an active gesture
                return;
            } else {
                // Before processing a down event of modifier key, all pointers
                // already being tracked should be released.
                sPointerTrackerQueue.releaseAllPointers(eventTime);
            }
        }
        sPointerTrackerQueue.add(this);
        onDownEventInternal(x, y, eventTime);
        if (!sGestureEnabler.shouldHandleGesture()) {
            sGestureGateBlockedDowns.incrementAndGet();
            if (SwipeTestSession.isKeyboardRecording()) SwipeTestSession.keyboardEvent("gate_blocked", sGestureEnabler.diagnosticState());
            return;
        }
        // A gesture should start only from a non-modifier key. Note that the gesture detection is
        // disabled when the key is repeating.
        mIsDetectingGesture = (mKeyboard != null) && mKeyboard.mId.isAlphabetKeyboard()
                && key != null && !key.isModifier() && !FunctionalModifierGesture.isOrigin(key.getCode())
                && !mKeySwipeAllowed && !sInKeySwipe;
        if (mIsDetectingGesture) {
            sGestureTrackingArmed.incrementAndGet();
            SwipeTestSession.keyboardEvent("tracking_armed", "");
            mBatchInputArbiter.addDownEventPoint(x, y, eventTime,
                    sTypingTimeRecorder.getLastLetterTypingTime(), getActivePointerTrackerCount());
            mGestureStrokeDrawingPoints.onDownEvent(
                    x, y, mBatchInputArbiter.getElapsedTimeSinceFirstDown(eventTime));
        } else if (SwipeTestSession.isKeyboardRecording()) {
            SwipeTestSession.keyboardEvent("tracking_not_armed", "alphabet=" + (mKeyboard != null && mKeyboard.mId.isAlphabetKeyboard())
                    + " valid_key=" + (key != null) + " key_swipe=" + (mKeySwipeAllowed || sInKeySwipe));
        }
    }

    /* package */ boolean isShowingPopupKeysPanel() {
        return (mPopupKeysPanel != null);
    }

    private void dismissPopupKeysPanel() {
        final PopupKeysPanel panel = mPopupKeysPanel;
        mAdaptivePopupOwner = null;
        mPopupKeysPanel = null; // consume before reentrant controller callbacks
        if (panel != null) panel.dismissPopupKeysPanel();
    }

    private void cancelPopupSelection() {
        if (!isShowingPopupKeysPanel()) return;
        mIsTrackingForActionDisabled = true;
        mIsDetectingGesture = false;
        sTimerProxy.cancelKeyTimersOf(this);
        setReleasedKeyGraphics(mCurrentKey, true);
        mCurrentKey = null;
        final boolean sliding = mIsInSlidingKeyInput;
        resetKeySelectionByDraggingFinger();
        dismissPopupKeysPanel();
        if (mModifierGesture != null) finishModifier(FunctionalModifierGesture.Outcome.RESTORE_SOURCE);
        else if (sliding) callListenerOnFinishSlidingInput();
    }

    private void onDownEventInternal(final int x, final int y, final long eventTime) {
        Trace.beginSection("PointerTracker#onDown");
        try {
            Key key = onDownKey(x, y, eventTime);
            // Key selection by dragging finger is allowed when 1) key selection by dragging finger is
            // enabled by configuration, 2) this pointer starts dragging from modifier key, or 3) this
            // pointer's KeyDetector always allows key selection by dragging finger, such as
            // {@link PopupKeysKeyboard}.
            // Like the other mode keys, 123 may be held and slid to a symbol.
            // KeyboardState handles the momentary return to letters when sliding ends.
            mIsAllowedDraggingFinger = sParams.mKeySelectionByDraggingFinger
                    || (key != null && key.isModifier())
                    || mKeyDetector.alwaysAllowsKeySelectionByDraggingFinger();
            if (key != null && isSwiper(key.getCode()) && !sInGesture) {
                mSwipeOriginCode = key.getCode();
                mKeySwipeAllowed = true;
                sInKeySwipe = true;
            }
            mKeyboardLayoutHasBeenChanged = false;
            mIsTrackingForActionDisabled = false;
            mAdaptivePopupOwner = null;
            resetKeySelectionByDraggingFinger();
            if (mModifierGesture != null) finishModifier(FunctionalModifierGesture.Outcome.DISCARD);
            if (key != null && key.isEnabled() && FunctionalModifierGesture.isOrigin(key.getCode())) {
                final long token = sListener.beginModifierGesture(key.getCode());
                if (token >= 0) {
                    mModifierOwner = sListener;
                    mModifierOriginKey = key;
                    mModifierGesture = new FunctionalModifierGesture(key.getCode(), token,
                            mKeyboard != null && mKeyboard.mId.isAlphabetKeyboard(),
                            Math.max(1, Math.min(sPointerStep, key.getWidth() / 4)), mRawTouchX, mRawTouchY);
                    mIsAllowedDraggingFinger = true;
                }
            }
            if (key != null) {
                // This onPress call may have changed keyboard layout. Those cases are detected at
                // {@link #setKeyboard}. In those cases, we should update key according to the new
                // keyboard layout.
                // Also height difference between keyboards needs to be considered.
                if (callListenerOnPressAndCheckKeyboardLayoutChange(key, 0)) {
                    final int yOffset = keyboardChangeOccupiedHeightDifference;
                    keyboardChangeOccupiedHeightDifference = 0;
                    CoordinateUtils.set(mDownCoordinates, x, y + yOffset);
                    key = onDownKey(x, y + yOffset, eventTime);
                    // Physical movement is measured in raw coordinates, not this rebased geometry.
                }

                if (mModifierGesture == null) startRepeatKey(key);
                startLongPressTimer(mModifierGesture != null ? mModifierOriginKey : key);
                setPressedKeyGraphics(key, eventTime);
                mStartX = x;
                mDeleteLastX = x;
                mDeleteRemainder = 0;
                mStartY = y;
                mStartTime = SystemClock.elapsedRealtime();
            }
        } finally {
            Trace.endSection();
        }
    }

    private void startKeySelectionByDraggingFinger(final Key key) {
        if (!mIsInDraggingFinger) {
            // the meta lock keys stay enabled after sliding input, but should not
            // (even without sliding input they actually behave the same... this is just about the graphics)
            final int code = key.getCode();
            mIsInSlidingKeyInput = key.isModifier() && code != KeyCode.CTRL_LOCK && code != KeyCode.ALT_LOCK && code != KeyCode.FN_LOCK && code != KeyCode.META_LOCK;
        }
        mIsInDraggingFinger = true;
    }

    private void resetKeySelectionByDraggingFinger() {
        mIsInDraggingFinger = false;
        mIsInSlidingKeyInput = false;
        sDrawingProxy.showSlidingKeyInputPreview(null);
    }

    private boolean isSwiper(final int code) {
        final SettingsValues sv = Settings.getValues();
        return switch (code) {
            case Constants.CODE_SPACE -> sv.mSpaceSwipeHorizontal != KeyboardActionListener.SwipeAction.NONE
                    || sv.mSpaceSwipeVertical != KeyboardActionListener.SwipeAction.NONE;
            case KeyCode.DELETE -> sv.mDeleteSwipeEnabled;
            default -> false;
        };
    }

    private void onGestureMoveEvent(final int x, final int y, final long eventTime,
            final boolean isMajorEvent, final Key key) {
        if (!mIsDetectingGesture || sInKeySwipe) {
            return;
        }
        sGestureTrackingMoves.incrementAndGet();
        if (SwipeTestSession.isKeyboardRecording()) mSwipeTestMoves++;
        final boolean onValidArea = mBatchInputArbiter.addMoveEventPoint(
                x, y, eventTime, isMajorEvent, this);
        // If the move event goes out from valid batch input area, cancel batch input.
        if (!onValidArea) {
            sGestureInvalidAreaCancels.incrementAndGet();
            SwipeTestSession.keyboardEvent("invalid_area_cancel", "");
            cancelBatchInput();
            return;
        }
        mGestureStrokeDrawingPoints.onMoveEvent(
                x, y, mBatchInputArbiter.getElapsedTimeSinceFirstDown(eventTime));
        // If the PopupKeysPanel is showing then do not attempt to enter gesture mode. However,
        // the gestured touch points are still being recorded in case the panel is dismissed.
        if (isShowingPopupKeysPanel()) {
            return;
        }
        if (!sInGesture && key != null && Character.isLetter(key.getCode())
                && mBatchInputArbiter.mayStartBatchInput(this)) {
            sListener.resetMetaState(); // avoid metaState getting stuck, doesn't work with gesture typing anyway
            sInGesture = true;
            sGestureStarts.incrementAndGet();
            SwipeTestSession.keyboardEvent("gesture_started", "");
        }
        if (sInGesture) {
            if (key != null) {
                mBatchInputArbiter.updateBatchInput(eventTime, this);
            }
            showGestureTrail();
        }
    }

    private void onMoveEvent(final int x, final int y, final long eventTime, final MotionEvent me) {
        if (DEBUG_MOVE_EVENT) {
            printTouchEvent("onMoveEvent:", x, y, eventTime);
        }
        if (mIsTrackingForActionDisabled) {
            return;
        }

        // Android may coalesce an outward delete drag and its return into one MOVE.
        // Consume the historical path so release cannot turn that drag into a tap.
        if (mKeySwipeAllowed && mSwipeOriginCode == KeyCode.DELETE && mCurrentKey != null
                && mCurrentKey.getCode() == KeyCode.DELETE && me != null) {
            final int pointerIndex = me.findPointerIndex(mPointerId);
            if (pointerIndex >= 0) {
                for (int h = 0; h < me.getHistorySize(); h++) {
                    onKeySwipe(KeyCode.DELETE, (int) me.getHistoricalX(pointerIndex, h),
                            (int) me.getHistoricalY(pointerIndex, h), me.getHistoricalEventTime(h));
                }
            }
        }

        if (mModifierGesture == null && mIsDetectingGesture && sGestureEnabler.shouldHandleGesture() && me != null) {
            // Add historical points to gesture path.
            final int pointerIndex = me.findPointerIndex(mPointerId);
            final int historicalSize = me.getHistorySize();
            for (int h = 0; h < historicalSize; h++) {
                final int historicalX = (int)me.getHistoricalX(pointerIndex, h);
                final int historicalY = (int)me.getHistoricalY(pointerIndex, h);
                final long historicalTime = me.getHistoricalEventTime(h);
                onGestureMoveEvent(historicalX, historicalY, historicalTime, false, null);
            }
        }

        if (isShowingPopupKeysPanel()) {
            final int translatedX = mPopupKeysPanel.translateX(x);
            final int translatedY = mPopupKeysPanel.translateY(y);
            final KeyboardActionListener popupOwner = mAdaptivePopupOwner;
            mPopupKeysPanel.onMoveEvent(translatedX, translatedY, mPointerId, eventTime);
            if (!isShowingPopupKeysPanel() && popupOwner != null && popupOwner == sListener)
                popupOwner.onAdaptivePopupOutcome(false);
            onMoveKey(x, y);
            if (mModifierGesture == null && mIsInSlidingKeyInput)
                sDrawingProxy.showSlidingKeyInputPreview(this);
            return;
        }
        if (mModifierGesture != null) {
            moveModifier(x, y, eventTime);
            return;
        }
        onMoveEventInternal(x, y, eventTime);
    }

    private void processDraggingFingerInToNewKey(final Key newKey, final int x, final int y, final long eventTime) {
        // This onPress call may have changed keyboard layout. Those cases are detected
        // at {@link #setKeyboard}. In those cases, we should update key according
        // to the new keyboard layout.
        Key key = newKey;
        if (callListenerOnPressAndCheckKeyboardLayoutChange(key, 0)) {
            key = onMoveKey(x, y);
        }
        onMoveToNewKey(key, x, y);
        if (mIsTrackingForActionDisabled) {
            return;
        }
        startLongPressTimer(key);
        setPressedKeyGraphics(key, eventTime);
    }

    private void processProximateBogusDownMoveUpEventHack(final Key key, final int x, final int y,
            final long eventTime, final Key oldKey, final int lastX, final int lastY) {
        if (DEBUG_MODE) {
            final float keyDiagonal = (float)Math.hypot(
                    mKeyboard.mMostCommonKeyWidth, mKeyboard.mMostCommonKeyHeight);
            final float radiusRatio =
                    mBogusMoveEventDetector.getDistanceFromDownEvent(x, y)
                    / keyDiagonal;
            Log.w(TAG, String.format(Locale.US, "[%d] onMoveEvent:"
                    + " bogus down-move-up event (raidus=%.2f key diagonal) is "
                    + " translated to up[%d,%d,%s]/down[%d,%d,%s] events",
                    mPointerId, radiusRatio,
                    lastX, lastY, Constants.printableCode(oldKey.getCode()),
                    x, y, Constants.printableCode(key.getCode())));
        }
        onUpEventInternal(x, y, eventTime, false, false);
        onDownEventInternal(x, y, eventTime);
    }

    private void processDraggingFingerOutFromOldKey(final Key oldKey) {
        setReleasedKeyGraphics(oldKey, true);
        callListenerOnRelease(oldKey, oldKey.getCode(), true);
        startKeySelectionByDraggingFinger(oldKey);
        sTimerProxy.cancelKeyTimersOf(this);
    }

    private void dragFingerFromOldKeyToNewKey(final Key key, final int x, final int y,
            final long eventTime, final Key oldKey, final int lastX, final int lastY) {
        // The pointer has been slid in to the new key from the previous key, we must call
        // onRelease() first to notify that the previous key has been released, then call
        // onPress() to notify that the new key is being pressed.
        processDraggingFingerOutFromOldKey(oldKey);
        startRepeatKey(key);
        if (mIsAllowedDraggingFinger) {
            processDraggingFingerInToNewKey(key, x, y, eventTime);
        }
        // HACK: On some devices, quick successive proximate touches may be reported as a bogus
        // down-move-up event by touch panel firmware. This hack detects such cases and breaks
        // these events into separate up and down events.
        else if (sTypingTimeRecorder.isInFastTyping(eventTime)
                && mBogusMoveEventDetector.isCloseToActualDownEvent(x, y)) {
            processProximateBogusDownMoveUpEventHack(key, x, y, eventTime, oldKey, lastX, lastY);
        }
        // HACK: If there are currently multiple touches, register the key even if the finger
        // slides off the key. This defends against noise from some touch panels when there are
        // close multiple touches.
        // Caveat: When in chording input mode with a modifier key, we don't use this hack.
        else if (getActivePointerTrackerCount() > 1
                && !sPointerTrackerQueue.hasModifierKeyOlderThan(this)) {
            if (DEBUG_MODE) {
                Log.w(TAG, String.format(Locale.US, "[%d] onMoveEvent:"
                        + " detected sliding finger while multi touching", mPointerId));
            }
            onUpEvent(x, y, eventTime);
            cancelTrackingForAction();
            setReleasedKeyGraphics(oldKey, true);
        } else {
            if (!mIsDetectingGesture) {
                cancelTrackingForAction();
            }
            setReleasedKeyGraphics(oldKey, true);
        }
    }

    private void dragFingerOutFromOldKey(final Key oldKey, final int x, final int y) {
        // The pointer has been slid out from the previous key, we must call onRelease() to
        // notify that the previous key has been released.
        processDraggingFingerOutFromOldKey(oldKey);
        if (mIsAllowedDraggingFinger) {
            onMoveToNewKey(null, x, y);
        } else {
            if (!mIsDetectingGesture) {
                cancelTrackingForAction();
            }
        }
    }

    private boolean oneShotSwipe(KeyboardActionListener.SwipeAction swipeSetting) {
        return switch (swipeSetting) {
            case NONE, TOGGLE_NUMPAD, HIDE_KEYBOARD -> true;
            default -> false;
        };
    }

    private void onKeySwipe(final int code, final int x, final int y, final long eventTime) {
        final SettingsValues sv = Settings.getValues();
        final int fastTypingTimeout = 2 * sv.mKeyLongpressTimeout / 3;
        // we don't want keyswipes to start immediately if the user is fast-typing,
        // see https://github.com/openboard-team/openboard/issues/411
        // Delete already has a distance threshold; do not delay an intentional swipe.
        if (code != KeyCode.DELETE && SystemClock.elapsedRealtime() < mStartTime + fastTypingTimeout && sTypingTimeRecorder.isInFastTyping(eventTime))
            return;
        if (code == Constants.CODE_SPACE) {
            int dX = x - mStartX;
            int dY = y - mStartY;

            // Touchpad mode
            mTouchpadHandler.enableTouchpadMove(x, y, sListener, mPointerId);
            if (mTouchpadHandler.isTouchpadModeActive()) return;

            // Vertical movement
            int stepsY = dY / sPointerStep;
            if (stepsY != 0 && abs(dX) < abs(dY) && !mInHorizontalSwipe) {
                if (!mInVerticalSwipe) {
                    sTimerProxy.cancelKeyTimersOf(this);
                    mInVerticalSwipe = true;
                } else if (oneShotSwipe(sv.mSpaceSwipeVertical)) return;
                if (sListener.onVerticalSpaceSwipe(stepsY)) {
                    mStartY += stepsY * sPointerStep;
                }
                return;
            }

            // Horizontal movement
            int stepsX = dX / sPointerStep;
            if (stepsX != 0 && !mInVerticalSwipe) {
                if (!mInHorizontalSwipe) {
                    sTimerProxy.cancelKeyTimersOf(this);
                    mInHorizontalSwipe = true;
                } else if (oneShotSwipe(sv.mSpaceSwipeHorizontal)) return;
                if (sListener.onHorizontalSpaceSwipe(stepsX)) {
                    mStartX += stepsX * sPointerStep;
                }
            }
        } else if (code == KeyCode.DELETE) {
            // Delete slider
            // Discard excess whole steps after a large jump. Otherwise the first
            // move back toward Delete can delete another word instead of restoring.
            final int delta = x - mDeleteLastX;
            mDeleteLastX = x;
            if (delta == 0) return;
            if ((delta < 0) != (mDeleteRemainder < 0)) mDeleteRemainder = 0;
            final int distance = mDeleteRemainder + delta;
            mDeleteRemainder = distance % sPointerStep;
            int steps = distance / sPointerStep;
            if (steps != 0) {
                if (!mInHorizontalSwipe) {
                    sTimerProxy.cancelKeyTimersOf(this);
                    mInHorizontalSwipe = true;
                }
                // Retain only unprocessed distance, not a queue of editor operations.
                final int bounded = Math.max(-2, Math.min(2, steps));
                sListener.onMoveDeletePointer(bounded);
            }
        }
    }

    private void onMoveEventInternal(final int x, final int y, final long eventTime) {
        final Key oldKey = mCurrentKey;

        // todo (later): move key swipe stuff to KeyboardActionListener (and finally extend it)
        if (mKeySwipeAllowed) {
            // A synchronous layout replacement can remove the original Space/Delete key.
            // Never dereference a missing key or dispatch this drag to the replacement.
            if (oldKey == null || oldKey.getCode() != mSwipeOriginCode) {
                mKeySwipeAllowed = sInKeySwipe = false;
                mInHorizontalSwipe = mInVerticalSwipe = false;
                sListener.onCancelDeletePointer();
                mTouchpadHandler.disableTouchpadMode();
                sListener.onEndSpaceSwipe();
                cancelTrackingForAction();
                return;
            }
            onKeySwipe(oldKey.getCode(), x, y, eventTime);
            return;
        }

        final Key newKey = onMoveKey(x, y);
        final int lastX = mLastX;
        final int lastY = mLastY;

        if (sGestureEnabler.shouldHandleGesture()) {
            // Register move event on gesture tracker.
            onGestureMoveEvent(x, y, eventTime, true, newKey);
            if (sInGesture) {
                mCurrentKey = null;
                setReleasedKeyGraphics(oldKey, true);
                return;
            }
        }

        if (newKey != null) {
            if (oldKey != null && isMajorEnoughMoveToBeOnNewKey(x, y, eventTime, newKey)) {
                dragFingerFromOldKeyToNewKey(newKey, x, y, eventTime, oldKey, lastX, lastY);
            } else if (oldKey == null) {
                // The pointer has been slid in to the new key, but the finger was not on any keys.
                // In this case, we must call onPress() to notify that the new key is being pressed.
                processDraggingFingerInToNewKey(newKey, x, y, eventTime);
            }
        } else { // newKey == null
            if (oldKey != null && isMajorEnoughMoveToBeOnNewKey(x, y, eventTime, newKey)) {
                dragFingerOutFromOldKey(oldKey, x, y);
            }
        }
        if (mIsInSlidingKeyInput) sDrawingProxy.showSlidingKeyInputPreview(this);
    }

    private boolean modifierOwnerCurrent() {
        return mModifierGesture != null && mModifierOwner == sListener
                && sListener.isModifierGestureCurrent(mModifierGesture.token);
    }

    private void finishModifier(final FunctionalModifierGesture.Outcome outcome) {
        final FunctionalModifierGesture gesture = mModifierGesture;
        final KeyboardActionListener owner = mModifierOwner;
        mModifierGesture = null;
        mModifierOwner = null;
        mModifierOriginKey = null;
        if (gesture != null && owner != null) owner.finishModifierGesture(gesture.token,
                owner == sListener ? outcome : FunctionalModifierGesture.Outcome.DISCARD);
    }

    /** Functional drags use live geometry, not the word-gesture arbiter or cached UP target. */
    private void moveModifier(final int x, final int y, final long eventTime) {
        final FunctionalModifierGesture gesture = mModifierGesture;
        if (!modifierOwnerCurrent()) {
            cancelTrackingForAction();
            return;
        }
        gesture.updateTravel(mRawTouchX, mRawTouchY);
        Key hit = onMoveKey(x, y);
        int hitY = y;
        if (!gesture.isDragging()) {
            if (gesture.isChorded() || getActivePointerTrackerCount() > 1) return;
            if (!gesture.hasTravelled() || (hit == mCurrentKey &&
                    (hit == null || hit.getCode() != Constants.CODE_SPACE))) return;
            sTimerProxy.cancelKeyTimersOf(this);
            setReleasedKeyGraphics(mCurrentKey, true);
            mCurrentKey = null;
            mKeyboardLayoutHasBeenChanged = false;
            if (!sListener.startModifierDrag(gesture.token, gesture.origin)) {
                cancelTrackingForAction();
                return;
            }
            gesture.startDrag();
            mIsInDraggingFinger = true;
            mIsInSlidingKeyInput = true;
            if (mKeyboardLayoutHasBeenChanged) {
                hitY += keyboardChangeOccupiedHeightDifference;
                keyboardChangeOccupiedHeightDifference = 0;
                mKeyboardLayoutHasBeenChanged = false;
            }
            hit = onMoveKey(x, hitY);
        }
        if (hit == mCurrentKey) return;
        sTimerProxy.cancelKeyTimersOf(this);
        setReleasedKeyGraphics(mCurrentKey, true);
        onMoveToNewKey(hit, x, hitY);
        if (hit != null) {
            // Space and other functional controls are visual targets only. No synthetic press,
            // cursor/picker activation, repeat, prediction or text event is delivered for them.
            if (hit.isEnabled() && FunctionalModifierGesture.isTextTarget(hit.getCode())) {
                sListener.onPressKey(hit.getCode(), 0, true, HapticEvent.GESTURE_MOVE);
                startLongPressTimer(hit);
            }
            setPressedKeyGraphics(hit, eventTime);
        }
    }

    private boolean finishFunctionalPointer(final int x, final int y, final long eventTime,
            final boolean realUp, final boolean physicalUp) {
        final FunctionalModifierGesture gesture = mModifierGesture;
        if (gesture == null) return false;
        // A normal non-drag chord retains the established queue/phantom-up semantics.
        if (!realUp && !gesture.isDragging() && !mIsTrackingForActionDisabled
                && getActivePointerTrackerCount() > 1) {
            final Key origin = mModifierOriginKey;
            finishModifier(FunctionalModifierGesture.Outcome.DISCARD);
            sTimerProxy.cancelKeyTimersOf(this);
            setReleasedKeyGraphics(mCurrentKey, true);
            mCurrentKey = null;
            if (origin != null) callListenerOnRelease(origin, origin.getCode(), false);
            return true;
        }
        if (realUp && !mIsTrackingForActionDisabled && modifierOwnerCurrent()
                && !isShowingPopupKeysPanel()) moveModifier(x, y, eventTime);
        if (mModifierGesture != gesture) return true;
        final boolean current = modifierOwnerCurrent() && !mIsTrackingForActionDisabled;
        if (realUp && current && !gesture.isDragging() && !gesture.shouldOpenNumpad()
                && !isShowingPopupKeysPanel()) {
            // A mode press can replace the layout under this pointer. The key now at
            // the same coordinates is not the key that was pressed.
            final Key origin = mModifierOriginKey;
            finishModifier(FunctionalModifierGesture.Outcome.DISCARD);
            if (origin != null) {
                sTimerProxy.cancelKeyTimersOf(this);
                setReleasedKeyGraphics(mCurrentKey, true);
                mCurrentKey = null;
                callListenerOnCodeInput(origin, origin.getCode(), x, y, eventTime, false, false);
                callListenerOnRelease(origin, origin.getCode(), false);
            }
            return true;
        }
        sTimerProxy.cancelKeyTimersOf(this);
        final Key previous = mCurrentKey;
        mCurrentKey = null;
        setReleasedKeyGraphics(previous, true);
        mCurrentRepeatingKeyCode = Constants.NOT_A_CODE;
        mIsDetectingGesture = false;
        resetKeySelectionByDraggingFinger();
        if (isShowingPopupKeysPanel()) {
            final PopupKeysPanel panel = mPopupKeysPanel;
            final int px = panel.translateX(x), py = panel.translateY(y);
            final boolean commit = realUp && current && panel.hasReleaseTarget(px, py, mPointerId);
            mPopupKeysPanel = null;
            if (commit) panel.onUpEvent(px, py, mPointerId, eventTime);
            panel.dismissPopupKeysPanel();
            finishModifier(commit ? FunctionalModifierGesture.Outcome.COMMIT : FunctionalModifierGesture.Outcome.RESTORE_SOURCE);
            return true;
        }
        if (realUp && current && gesture.shouldOpenNumpad()) {
            finishModifier(FunctionalModifierGesture.Outcome.KEEP_DESTINATION);
            sListener.toggleNumpad(false, true);
            return true;
        }
        final Key hit = realUp && current ? previous : null;
        final FunctionalModifierGesture.Outcome outcome = gesture.releaseOutcome(realUp,
                current, hit != null && hit.isEnabled(), hit == null ? Constants.NOT_A_CODE : hit.getCode());
        if (outcome == FunctionalModifierGesture.Outcome.COMMIT && gesture.isDragging()) {
            // A functional drag chooses the visible enabled target, never its typing-state alt code.
            if (hit.getCode() == KeyCode.MULTIPLE_CODE_POINTS) sListener.onTextInput(hit.getOutputText());
            else sListener.onCodeInput(hit.getCode(), mKeyX, mKeyY, false);
            callListenerOnRelease(hit, hit.getCode(), false);
        }
        finishModifier(outcome == FunctionalModifierGesture.Outcome.COMMIT && !gesture.isDragging()
                ? FunctionalModifierGesture.Outcome.RESTORE_SOURCE : outcome);
        return true;
    }

    private void onUpEvent(final int x, final int y, final long eventTime) {
        if (SwipeTestSession.isKeyboardRecording()) SwipeTestSession.keyboardEvent("pointer_up",
                "moves=" + mSwipeTestMoves + " trails=" + mSwipeTestTrails + " detecting=" + mIsDetectingGesture + " gesture=" + sInGesture);
        if (DEBUG_EVENT) {
            printTouchEvent("onUpEvent  :", x, y, eventTime);
        }

        sTimerProxy.cancelUpdateBatchInputTimer(this);
        if (!sInGesture) {
            if (isModifier()) {
                // Before processing an up event of modifier key, all pointers already being
                // tracked should be released.
                sPointerTrackerQueue.releaseAllPointersExcept(this, eventTime);
            } else {
                sPointerTrackerQueue.releaseAllPointersOlderThan(this, eventTime);
            }
        }
        onUpEventInternal(x, y, eventTime, getActivePointerTrackerCount() == 1, true);
        sPointerTrackerQueue.remove(this);
        mUpTime = eventTime;
    }

    // Let this pointer tracker know that one of newer-than-this pointer trackers got an up event.
    // This pointer tracker needs to keep the key top graphics "pressed", but needs to get a
    // "virtual" up event.
    @Override
    public void onPhantomUpEvent(final long eventTime) {
        if (DEBUG_EVENT) {
            printTouchEvent("onPhntEvent:", mLastX, mLastY, eventTime);
        }
        onUpEventInternal(mLastX, mLastY, eventTime, false, false);
        cancelTrackingForAction();
    }

    private void onUpEventInternal(final int x, final int y, final long eventTime, final boolean physicalUp,
            final boolean realUp) {
        if (finishFunctionalPointer(x, y, eventTime, realUp, physicalUp)) return;
        sTimerProxy.cancelKeyTimersOf(this);
        final boolean isInDraggingFinger = mIsInDraggingFinger;
        final boolean isInSlidingKeyInput = mIsInSlidingKeyInput;
        resetKeySelectionByDraggingFinger();
        mIsDetectingGesture = false;
        final Key currentKey = mCurrentKey;
        mCurrentKey = null;
        final int currentRepeatingKeyCode = mCurrentRepeatingKeyCode;
        mCurrentRepeatingKeyCode = Constants.NOT_A_CODE;
        // Release the last pressed key.
        setReleasedKeyGraphics(currentKey, true);

        if (mInHorizontalSwipe && currentKey != null && currentKey.getCode() == KeyCode.DELETE) {
            if (realUp && !mIsTrackingForActionDisabled) sListener.onUpWithDeletePointerActive();
            else sListener.onCancelDeletePointer();
            // A delete swipe consumes the release even if its preview was canceled.
            mInHorizontalSwipe = false;
            mInVerticalSwipe = false;
            mKeySwipeAllowed = false;
            sInKeySwipe = false;
            sListener.onEndSpaceSwipe();
            return;
        }

        if (isShowingPopupKeysPanel()) {
            if (realUp && !mIsTrackingForActionDisabled) {
                final int translatedX = mPopupKeysPanel.translateX(x);
                final int translatedY = mPopupKeysPanel.translateY(y);
                if (mAdaptivePopupOwner == sListener)
                    sListener.onAdaptivePopupOutcome(mPopupKeysPanel.hasReleaseTarget(translatedX, translatedY, mPointerId));
                mPopupKeysPanel.onUpEvent(translatedX, translatedY, mPointerId, eventTime);
            }
            mAdaptivePopupOwner = null;
            dismissPopupKeysPanel();
            if (isInSlidingKeyInput)
                callListenerOnFinishSlidingInput();
            return;
        }

        if (mKeySwipeAllowed) {
            mKeySwipeAllowed = false;
            sInKeySwipe = false;

            // Touchpad mode
            mTouchpadHandler.disableTouchpadMode();

            if (mInHorizontalSwipe || mInVerticalSwipe) {
                mInHorizontalSwipe = false;
                mInVerticalSwipe = false;
                sListener.onEndSpaceSwipe();
                return;
            }
        }

        if (sInGesture) {
            if (currentKey != null) {
                callListenerOnRelease(currentKey, currentKey.getCode(), true);
            }
            if (mBatchInputArbiter.mayEndBatchInput(
                    eventTime, getActivePointerTrackerCount(), this)) {
                sInGesture = false;
            }
            showGestureTrail();
            return;
        }

        if (mIsTrackingForActionDisabled) {
            return;
        }
        if (currentKey != null && currentKey.isRepeatable()
                && (currentKey.getCode() == currentRepeatingKeyCode) && !isInDraggingFinger) {
            return;
        }
        detectAndSendKey(currentKey, mKeyX, mKeyY, eventTime, physicalUp && !isInDraggingFinger && !isInSlidingKeyInput);
        if (isInSlidingKeyInput) {
            callListenerOnFinishSlidingInput();
        }
    }

    @Override
    public void cancelTrackingForAction() {
        if (isShowingPopupKeysPanel()) cancelPopupSelection();
        mIsTrackingForActionDisabled = true;
        if (mModifierGesture != null) {
            sTimerProxy.cancelKeyTimersOf(this);
            resetKeySelectionByDraggingFinger();
            finishModifier(FunctionalModifierGesture.Outcome.RESTORE_SOURCE);
        }
    }

    public boolean isInOperation() {
        return !mIsTrackingForActionDisabled;
    }

    public void onLongPressed() {
        sTimerProxy.cancelLongPressTimersOf(this);
        if (isShowingPopupKeysPanel()) {
            return;
        }
        if (mIsTrackingForActionDisabled) return;
        final FunctionalModifierGesture gesture = mModifierGesture;
        if (gesture != null && !gesture.isDragging() && FunctionalModifierGesture.isModeKey(gesture.origin)) {
            // A stationary alphabet 123 hold arms the enlarged numpad. Motion, including
            // motion after the timeout, permanently disarms it for this physical touch.
            if (modifierOwnerCurrent() && gesture.armNumpad()) sListener.onLongPressKey(gesture.origin);
            return;
        }
        final Key key = gesture != null && !gesture.isDragging() ? mModifierOriginKey : getKey();
        if (key == null) {
            return;
        }
        sListener.onLongPressKey(key.getCode());
        final int code = key.getCode();
        if (code == KeyCode.SYMBOL_ALPHA) {
            // Press normally opens Symbols immediately. A held 123 should
            // instead open the actual large numpad, with a clean return to
            // alphabet on exit. Stop tracking the original Symbols key so
            // its eventual finger-up cannot switch the keyboard back.
            cancelKeyTracking();
            sListener.onReleaseKey(code, false);
            sListener.toggleNumpad(false, true);
            return;
        }
        if (key.getCode() == Constants.CODE_SPACE && mKeySwipeAllowed
                && Settings.getValues().mSpaceSwipeVertical == KeyboardActionListener.SwipeAction.TOUCHPAD_MODE) {
            setReleasedKeyGraphics(key, false);
            mInVerticalSwipe = true;
            mTouchpadHandler.activateFromSpaceHold(mLastX, mLastY, sListener, mPointerId);
            return;
        }
        if (key.hasNoPanelAutoPopupKey()) {
            cancelKeyTracking();
            final int popupKeyCode = key.getPopupKeys()[0].mCode;
            sListener.onPressKey(popupKeyCode, 0, true, HapticEvent.NO_HAPTICS);
            sListener.onCodeInput(popupKeyCode, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false);
            sListener.onReleaseKey(popupKeyCode, false);
            return;
        }
        if (code == KeyCode.LANGUAGE_SWITCH
                || (code == Constants.CODE_SPACE && key.getPopupKeys() == null && Settings.getValues().mSpaceForLangChange)
        ) {
            // Long pressing the space key invokes IME switcher dialog.
            if (sListener.onCustomRequest(Constants.CUSTOM_CODE_SHOW_INPUT_METHOD_PICKER)) {
                cancelKeyTracking();
                sListener.onReleaseKey(code, false);
                return;
            }
        }
        setReleasedKeyGraphics(key, false);
        final PopupKeysPanel popupKeysPanel = sDrawingProxy.showPopupKeysKeyboard(key, this);
        if (popupKeysPanel == null) {
            return;
        }
        final int translatedX = popupKeysPanel.translateX(mLastX);
        final int translatedY = popupKeysPanel.translateY(mLastY);
        popupKeysPanel.onDownEvent(translatedX, translatedY, mPointerId, SystemClock.uptimeMillis());
        mPopupKeysPanel = popupKeysPanel;
        if (mModifierGesture == null && !mIsInDraggingFinger && getActivePointerTrackerCount() == 1
                && mKeyboard.mId.isAlphabetKeyboard() && Character.isLetter(code) && Settings.getValues().mAdaptiveLongpress)
            mAdaptivePopupOwner = sListener;
        if (mKeySwipeAllowed) {
            mKeySwipeAllowed = false;
            sInKeySwipe = false;
        }
    }

    private void cancelKeyTracking() {
        // Immediate single-alternative shortcuts are already terminal actions, not cancelable panels.
        if (mModifierGesture != null) finishModifier(FunctionalModifierGesture.Outcome.DISCARD);
        resetKeySelectionByDraggingFinger();
        cancelTrackingForAction();
        setReleasedKeyGraphics(mCurrentKey, true);
        sPointerTrackerQueue.remove(this);
    }

    private void onCancelEvent(final int x, final int y, final long eventTime) {
        SwipeTestSession.keyboardEvent("pointer_cancel", "");
        if (DEBUG_EVENT) {
            printTouchEvent("onCancelEvt:", x, y, eventTime);
        }

        cancelBatchInput();
        cancelAllPointerTrackers();
        sPointerTrackerQueue.releaseAllPointers(eventTime);
        onCancelEventInternal();
    }

    private void onCancelEventInternal() {
        if (mInHorizontalSwipe && mCurrentKey != null && mCurrentKey.getCode() == KeyCode.DELETE) {
            sListener.onCancelDeletePointer();
            mInHorizontalSwipe = false;
            mKeySwipeAllowed = false;
            sInKeySwipe = false;
        }
        if (mTouchpadHandler.isTouchpadModeActive()) {
            mTouchpadHandler.disableTouchpadMode();
            mInVerticalSwipe = false;
            mInHorizontalSwipe = false;
            mKeySwipeAllowed = false;
            sInKeySwipe = false;
            sListener.onEndSpaceSwipe();
        }
        sTimerProxy.cancelKeyTimersOf(this);
        setReleasedKeyGraphics(mCurrentKey, true);
        resetKeySelectionByDraggingFinger();
        dismissPopupKeysPanel();
    }

    private boolean isMajorEnoughMoveToBeOnNewKey(final int x, final int y, final long eventTime,
            final Key newKey) {
        final Key curKey = mCurrentKey;
        if (newKey == curKey) {
            return false;
        }
        if (curKey == null /* && newKey != null */) {
            return true;
        }
        // Here curKey points to the different key from newKey.
        final int keyHysteresisDistanceSquared = mKeyDetector.getKeyHysteresisDistanceSquared(mIsInSlidingKeyInput);
        final int distanceFromKeyEdgeSquared = curKey.squaredDistanceToEdge(x, y);
        if (distanceFromKeyEdgeSquared >= keyHysteresisDistanceSquared) {
            if (DEBUG_MODE) {
                final float distanceToEdgeRatio = (float)Math.sqrt(distanceFromKeyEdgeSquared) / mKeyboard.mMostCommonKeyWidth;
                Log.d(TAG, String.format(Locale.US, "[%d] isMajorEnoughMoveToBeOnNewKey:"
                        +" %.2f key width from key edge", mPointerId, distanceToEdgeRatio));
            }
            return true;
        }
        if (!mIsAllowedDraggingFinger && sTypingTimeRecorder.isInFastTyping(eventTime)
                && mBogusMoveEventDetector.hasTraveledLongDistance(x, y)) {
            if (DEBUG_MODE) {
                final float keyDiagonal = (float)Math.hypot(mKeyboard.mMostCommonKeyWidth, mKeyboard.mMostCommonKeyHeight);
                final float lengthFromDownRatio = mBogusMoveEventDetector.getAccumulatedDistanceFromDownKey() / keyDiagonal;
                Log.d(TAG, String.format(Locale.US, "[%d] isMajorEnoughMoveToBeOnNewKey:"
                        + " %.2f key diagonal from virtual down point", mPointerId, lengthFromDownRatio));
            }
            return true;
        }
        return false;
    }

    private void startLongPressTimer(final Key key) {
        // Note that we need to cancel all active long press shift key timers if any whenever we
        // start a new long press timer for both non-shift and shift keys.
        sTimerProxy.cancelLongPressShiftKeyTimer();
        if (sInGesture) return;
        if (key == null) return;
        if (!key.isLongPressEnabled()) return;
        // Caveat: Please note that isLongPressEnabled() can be true even if the current key
        // doesn't have its popup keys. (e.g. spacebar, globe key) If we are in the dragging finger
        // mode, we will disable long press timer of such key.
        // We always need to start the long press timer if the key has its popup keys regardless of
        // whether or not we are in the dragging finger mode.
        if (mIsInDraggingFinger && key.getPopupKeys() == null) return;
        if (mModifierGesture != null && mModifierGesture.isDragging()
                && !FunctionalModifierGesture.isTextTarget(key.getCode())) return;

        int delay = getLongPressTimeout(key.getCode());
        if (mModifierGesture == null && !mIsInDraggingFinger && getActivePointerTrackerCount() == 1
                && mKeyboard.mId.isAlphabetKeyboard() && Character.isLetter(key.getCode())
                && key.getPopupKeys() != null && Settings.getValues().mAdaptiveLongpress)
            delay = sListener.adaptivePopupTimeout(delay);
        if (delay <= 0) return;
        sTimerProxy.startLongPressTimerOf(this, delay);
    }

    private int getLongPressTimeout(final int code) {
        final int longpressTimeout = Settings.getValues().mKeyLongpressTimeout;
        if (code == KeyCode.SHIFT || code == KeyCode.SYMBOL_ALPHA) {
            // We use slightly longer timeout for shift-lock and the numpad long-press.
            return longpressTimeout * 3 / 2;
        } else if (mIsInSlidingKeyInput) {
            // We use longer timeout for sliding finger input started from a modifier key.
            return longpressTimeout * 3;
        }
        return longpressTimeout;
    }

    private boolean isClearlyInsideKey(final Key key, final int x, final int y) {
        // less than 15% of width from edge
        return x > key.getX() + key.getWidth() * 0.15 && x < key.getX() + key.getWidth() * 0.85
                && y > key.getY() + key.getHeight() * 0.15 && y < key.getY() + key.getHeight() * 0.85;
    }

    private void detectAndSendKey(final Key key, final int x, final int y, final long eventTime, final boolean physicalTap) {
        if (key == null) {
            callListenerOnCancelInput();
            return;
        }

        final int code = key.getCode();
        callListenerOnCodeInput(key, code, x, y, eventTime, false, physicalTap);
        callListenerOnRelease(key, code, false);
    }

    private void startRepeatKey(final Key key) {
        if (sInGesture) return;
        if (key == null) return;
        if (!key.isRepeatable()) return;
        // Don't start key repeat when we are in the dragging finger mode.
        if (mIsInDraggingFinger) return;
        final int startRepeatCount = 1;
        startKeyRepeatTimer(startRepeatCount);
    }

    public void onKeyRepeat(final int code, final int repeatCount) {
        final Key key = getKey();
        if (key == null || key.getCode() != code) {
            mCurrentRepeatingKeyCode = Constants.NOT_A_CODE;
            return;
        }
        mCurrentRepeatingKeyCode = code;
        if (mKeySwipeAllowed) {
            mKeySwipeAllowed = false;
            sInKeySwipe = false;
        }
        mIsDetectingGesture = false;
        final int nextRepeatCount = repeatCount + 1;
        startKeyRepeatTimer(nextRepeatCount);
        callListenerOnPressAndCheckKeyboardLayoutChange(key, repeatCount);
        callListenerOnCodeInput(key, code, mKeyX, mKeyY, SystemClock.uptimeMillis(), true, false);
    }

    private void startKeyRepeatTimer(final int repeatCount) {
        final int delay = (repeatCount == 1) ? sParams.mKeyRepeatStartTimeout : sParams.mKeyRepeatInterval;
        sTimerProxy.startKeyRepeatTimerOf(this, repeatCount, delay);
    }

    private void printTouchEvent(final String title, final int x, final int y,
            final long eventTime) {
        final Key key = mKeyDetector.detectHitKey(x, y);
        final String code = (key == null ? "none" : Constants.printableCode(key.getCode()));
        Log.d(TAG, String.format(Locale.US, "[%d]%s%s %4d %4d %5d %s", mPointerId,
                (mIsTrackingForActionDisabled ? "-" : " "), title, x, y, eventTime, code));
    }
}
