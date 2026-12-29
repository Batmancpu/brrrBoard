/*
 * Copyright (C) 2011 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package helium314.keyboard.keyboard;

import android.animation.AnimatorInflater;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Paint.Align;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.SystemClock;
import android.os.Trace;
import android.util.AttributeSet;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.PopupWindow;
import android.widget.RelativeLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import helium314.keyboard.accessibility.AccessibilityUtils;
import helium314.keyboard.accessibility.MainKeyboardAccessibilityDelegate;
import helium314.keyboard.compat.ConfigurationCompatKt;
import helium314.keyboard.keyboard.internal.DrawingPreviewPlacerView;
import helium314.keyboard.keyboard.internal.DrawingProxy;
import helium314.keyboard.keyboard.internal.GestureFloatingTextDrawingPreview;
import helium314.keyboard.keyboard.internal.GestureTrailsDrawingPreview;
import helium314.keyboard.keyboard.internal.KeyDrawParams;
import helium314.keyboard.keyboard.internal.KeyPreviewChoreographer;
import helium314.keyboard.keyboard.internal.KeyPreviewDrawParams;
import helium314.keyboard.keyboard.internal.KeyPreviewView;
import helium314.keyboard.keyboard.internal.PopupKeySpec;
import helium314.keyboard.keyboard.internal.NonDistinctMultitouchHelper;
import helium314.keyboard.keyboard.internal.SlidingKeyInputDrawingPreview;
import helium314.keyboard.keyboard.internal.TimerHandler;
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode;
import helium314.keyboard.latin.R;
import helium314.keyboard.latin.KeyboardMotionSpec;
import helium314.keyboard.latin.RichInputMethodSubtype;
import helium314.keyboard.latin.SuggestedWords;
import helium314.keyboard.latin.common.ColorType;
import helium314.keyboard.latin.common.Colors;
import helium314.keyboard.latin.common.Constants;
import helium314.keyboard.latin.common.CoordinateUtils;
import helium314.keyboard.latin.define.DebugFlags;
import helium314.keyboard.latin.settings.DebugSettings;
import helium314.keyboard.latin.settings.Defaults;
import helium314.keyboard.latin.settings.Settings;
import helium314.keyboard.latin.settings.SettingsValues;
import helium314.keyboard.latin.utils.KtxKt;
import helium314.keyboard.latin.utils.LanguageOnSpacebarUtils;
import helium314.keyboard.latin.utils.Log;
import helium314.keyboard.latin.utils.TypefaceUtils;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.List;
import java.util.Locale;
import java.util.WeakHashMap;

/** A view that is responsible for detecting key presses and touch movements. */
public final class MainKeyboardView extends KeyboardView implements DrawingProxy,
        PopupKeysPanel.Controller {
    private static final String TAG = MainKeyboardView.class.getSimpleName();

    /** Listener for {@link KeyboardActionListener}. */
    private KeyboardActionListener mKeyboardActionListener;
    private KeyboardActionListener mSnippetInputListener;

    /* Space key and its icon and background. */
    private Key mSpaceKey;
    // Stuff to draw language name on spacebar.
    private final int mLanguageOnSpacebarFinalAlpha;
    private final ObjectAnimator mLanguageOnSpacebarFadeoutAnimator;
    private int mLanguageOnSpacebarFormatType;
    private boolean mHasMultipleEnabledIMEsOrSubtypes;
    private int mLanguageOnSpacebarAnimAlpha = Constants.Color.ALPHA_OPAQUE;
    private final float mLanguageOnSpacebarTextRatio;
    private float mLanguageOnSpacebarTextSize;
    private final int mLanguageOnSpacebarTextColor;
    private final float mLanguageOnSpacebarTextShadowRadius;
    private final int mLanguageOnSpacebarTextShadowColor;
    private static final float LANGUAGE_ON_SPACEBAR_TEXT_SHADOW_RADIUS_DISABLED = -1.0f;
    // The minimum x-scale to fit the language name on spacebar.
    private static final float MINIMUM_XSCALE_OF_LANGUAGE_NAME = 0.8f;

    // Stuff to draw altCodeWhileTyping keys.
    private final ObjectAnimator mAltCodeKeyWhileTypingFadeoutAnimator;
    private final ObjectAnimator mAltCodeKeyWhileTypingFadeinAnimator;

    // Drawing preview placer view
    private final DrawingPreviewPlacerView mDrawingPreviewPlacerView;
    private final int[] mOriginCoords = CoordinateUtils.newInstance();
    private final GestureFloatingTextDrawingPreview mGestureFloatingTextDrawingPreview;
    private final GestureTrailsDrawingPreview mGestureTrailsDrawingPreview;
    private final SlidingKeyInputDrawingPreview mSlidingKeyInputDrawingPreview;

    // Key preview
    private final KeyPreviewDrawParams mKeyPreviewDrawParams;
    private final KeyPreviewChoreographer mKeyPreviewChoreographer;

    /** Draw-only press motion; key geometry and touch hitboxes never move. */
    private static final class KeyPressMotion {
        final float from;
        final float to;
        final long started;
        final long duration;

        KeyPressMotion(final float from, final float to, final long started, final long duration) {
            this.from = from;
            this.to = to;
            this.started = started;
            this.duration = Math.max(1L, duration);
        }

        float value(final long now) {
            final float progress = Math.max(0f, Math.min(1f, (now - started) / (float)duration));
            final float eased = KeyboardMotionSpec.springProgress(progress);
            return from + (to - from) * eased;
        }

        boolean finished(final long now) { return now - started >= duration; }
    }

    private final IdentityHashMap<Key, KeyPressMotion> mKeyPressMotions = new IdentityHashMap<>();
    private final java.util.Set<Key> mSettledPressedKeys =
            java.util.Collections.newSetFromMap(new IdentityHashMap<>());
    private boolean mTrackpadVisualMode;
    private float mTrackpadLabelAlpha = 1f;
    private KeyPressMotion mTrackpadLabelMotion;
    private KeyPressMotion mCaseLabelMotion;
    private float mCaseLabelScale = 1f;
    private boolean mSettleLayerLabels;
    private boolean mConfirmationVisualMode;
    private float mConfirmationLabelAlpha = 1f;
    private ValueAnimator mConfirmationLabelAnimator;

    /** A confirmation temporarily removes key legends without changing key geometry. */
    public void setConfirmationVisualMode(final boolean active) {
        if (mConfirmationVisualMode == active) return;
        mConfirmationVisualMode = active;
        if (mConfirmationLabelAnimator != null) mConfirmationLabelAnimator.cancel();
        final float goal = active ? 0f : 1f;
        if (!KeyboardMotionSpec.enabled() || !isShown()) {
            mConfirmationLabelAlpha = goal;
            invalidateAllKeys();
            return;
        }
        mConfirmationLabelAnimator = ValueAnimator.ofFloat(mConfirmationLabelAlpha, goal);
        mConfirmationLabelAnimator.setDuration(active ? 165L : 185L);
        mConfirmationLabelAnimator.setInterpolator(new android.view.animation.DecelerateInterpolator());
        mConfirmationLabelAnimator.addUpdateListener(frame -> {
            mConfirmationLabelAlpha = (float) frame.getAnimatedValue();
            invalidateAllKeys();
        });
        mConfirmationLabelAnimator.start();
    }

    /** Actual rendered key bounds, including the one-handed keyboard offset. */
    public boolean getKeyBoundsOnScreen(final int code, @NonNull final android.graphics.Rect out) {
        final Keyboard keyboard = getKeyboard();
        final Key key = keyboard == null ? null : keyboard.getKey(code);
        if (key == null || getWidth() <= 0 || !isShown()) return false;
        final int[] location = new int[2];
        getLocationOnScreen(location);
        final int x = location[0] + getPaddingLeft() + key.getDrawX();
        final int y = location[1] + getPaddingTop() + key.getY();
        out.set(x, y, x + key.getDrawWidth(), y + key.getHeight());
        return !out.isEmpty();
    }

    /** Exact rendered spacebar slot in screen coordinates, including one-handed offsets. */
    public boolean getSpacebarBoundsOnScreen(@NonNull final android.graphics.Rect out) {
        if (mSpaceKey == null || getWidth() <= 0 || !isShown()) return false;
        final int[] location = new int[2];
        getLocationOnScreen(location);
        // KeyboardView.onDrawKey translates by both native key position AND
        // padding. Omitting padding produces a shifted rail in one-handed mode.
        out.set(location[0] + getPaddingLeft() + mSpaceKey.getDrawX(),
                location[1] + getPaddingTop() + mSpaceKey.getY(),
                location[0] + getPaddingLeft() + mSpaceKey.getDrawX() + mSpaceKey.getDrawWidth(),
                location[1] + getPaddingTop() + mSpaceKey.getY() + mSpaceKey.getHeight());
        return out.width() > 0 && out.height() > 0;
    }

    /** Match the iPhone's temporarily unlabelled trackpad without moving hitboxes. */
    public void setTrackpadVisualMode(final boolean active) {
        final boolean next = active && KeyboardMotionSpec.isIos27(getContext());
        if (mTrackpadVisualMode == next) return;
        mTrackpadVisualMode = next;
        clearKeyPressMotions();
        final long now = SystemClock.uptimeMillis();
        final float goal = next ? 0f : 1f;
        final float from = mTrackpadLabelMotion == null ? mTrackpadLabelAlpha : mTrackpadLabelMotion.value(now);
        if (KeyboardMotionSpec.decorativeMotion(getContext()) && isShown()) {
            mTrackpadLabelMotion = new KeyPressMotion(from,goal,now,
                    next ? KeyboardMotionSpec.TRACKPAD_FOOTER_EXIT_MS : KeyboardMotionSpec.TRACKPAD_FOOTER_RETURN_MS);
        } else {
            mTrackpadLabelMotion = null;
            mTrackpadLabelAlpha = goal;
        }
        invalidateAllKeys();
    }

    private void clearKeyPressMotions() {
        mKeyPressMotions.clear();
        mSettledPressedKeys.clear();
    }

    private void startKeyPressMotion(final Key key, final boolean pressed) {
        final boolean settled = mSettledPressedKeys.remove(key);
        if (!KeyboardMotionSpec.decorativeMotion(getContext()) || !KeyboardMotionSpec.isIos27(getContext())) {
            mKeyPressMotions.remove(key);
            return;
        }
        final long now = SystemClock.uptimeMillis();
        final KeyPressMotion current = mKeyPressMotions.get(key);
        final float from = current == null ? (settled ? 1f : 0f) : current.value(now);
        if (!pressed && from == 0f) return;
        mKeyPressMotions.put(key, new KeyPressMotion(from, pressed ? 1f : 0f, now,
                pressed ? KeyboardMotionSpec.keyDownMillis(getContext())
                        : KeyboardMotionSpec.keyUpMillis(getContext())));
        invalidateKey(key);
        postInvalidateOnAnimation();
    }

    private long mKeyDrawFrameTime;

    private float keyPressScale(final Key key) {
        if (isRenderingMorphArtwork()) return 1f;
        final KeyPressMotion motion = mKeyPressMotions.get(key);
        final float amount = motion == null ? (mSettledPressedKeys.contains(key) ? 1f : 0f)
                : motion.value(mKeyDrawFrameTime != 0L ? mKeyDrawFrameTime : SystemClock.uptimeMillis());
        if (amount == 0f) return 1f;
        final float depth = switch (key.getCode()) {
            case Constants.CODE_SPACE -> .012f;
            case KeyCode.SHIFT, KeyCode.SYMBOL_ALPHA, KeyCode.ALPHA, KeyCode.NUMPAD -> .028f;
            case Constants.CODE_ENTER, KeyCode.ACTION_NEXT, KeyCode.ACTION_PREVIOUS -> .024f;
            default -> .018f;
        };
        return 1f - depth * amount;
    }

    @Override
    protected void onDraw(@NonNull final Canvas canvas) {
        final long now = SystemClock.uptimeMillis();
        if ((!mKeyPressMotions.isEmpty() || !mSettledPressedKeys.isEmpty()
                || mTrackpadLabelMotion != null || mCaseLabelMotion != null)
                && !KeyboardMotionSpec.motionFrameAllowed(getContext())) {
            clearKeyPressMotions();
            mTrackpadLabelMotion = null;
            mCaseLabelMotion = null;
            mTrackpadLabelAlpha = mTrackpadVisualMode ? 0f : 1f;
            mCaseLabelScale = 1f;
            markAllKeysDirty();
        }
        if (mTrackpadLabelMotion != null) {
            mTrackpadLabelAlpha = mTrackpadLabelMotion.value(now);
            if (mTrackpadLabelMotion.finished(now)) mTrackpadLabelMotion = null;
            markAllKeysDirty();
        }
        if (mCaseLabelMotion != null) {
            mCaseLabelScale = mCaseLabelMotion.value(now);
            if (mCaseLabelMotion.finished(now)) mCaseLabelMotion = null;
            markAllKeysDirty();
        }
        if (!mKeyPressMotions.isEmpty()) {
            final Iterator<Map.Entry<Key, KeyPressMotion>> iterator = mKeyPressMotions.entrySet().iterator();
            while (iterator.hasNext()) {
                final Map.Entry<Key, KeyPressMotion> entry = iterator.next();
                markKeyDirty(entry.getKey());
                if (entry.getValue().finished(now)) {
                    if (entry.getValue().to == 1f) mSettledPressedKeys.add(entry.getKey());
                    iterator.remove();
                }
            }
        }
        mKeyDrawFrameTime = now;
        try { super.onDraw(canvas); }
        finally { mKeyDrawFrameTime = 0L; }
        if (!mKeyPressMotions.isEmpty() || mTrackpadLabelMotion != null || mCaseLabelMotion != null)
            postInvalidateOnAnimation();
    }

    @Override
    protected void onDrawKeyBackground(@NonNull final Key key, @NonNull final Canvas canvas,
            @NonNull final android.graphics.drawable.Drawable background) {
        final float scale = keyPressScale(key);
        canvas.save();
        canvas.scale(scale, scale, key.getDrawWidth() * .5f, key.getHeight() * .5f);
        super.onDrawKeyBackground(key, canvas, background);
        canvas.restore();
    }

    // More keys keyboard
    private final Paint mBackgroundDimAlphaPaint = new Paint(); // todo: not used at all
    private final View mPopupKeysKeyboardContainer;
    private final View mPopupKeysKeyboardForActionContainer;
    private final WeakHashMap<Key, Keyboard> mPopupKeysKeyboardCache = new WeakHashMap<>();
    private final boolean mConfigShowPopupKeysKeyboardAtTouchedPoint;
    // More keys panel (used by both popup keys keyboard and more suggestions view)
    // TODO: Consider extending to support multiple popup keys panels
    private PopupKeysPanel mPopupKeysPanel;

    // Gesture floating preview text
    private final int mGestureFloatingPreviewTextLingerTimeout;

    private final KeyDetector mKeyDetector;
    private final NonDistinctMultitouchHelper mNonDistinctMultitouchHelper;

    private final TimerHandler mTimerHandler;
    private final int mLanguageOnSpacebarHorizontalMargin;

    private MainKeyboardAccessibilityDelegate mAccessibilityDelegate;

    private PopupWindow mPopupWindow;

    public MainKeyboardView(final Context context, final AttributeSet attrs) {
        this(context, attrs, R.attr.mainKeyboardViewStyle);
    }

    public MainKeyboardView(final Context context, final AttributeSet attrs, final int defStyle) {
        super(context, attrs, defStyle);

        final DrawingPreviewPlacerView drawingPreviewPlacerView =
                new DrawingPreviewPlacerView(new ContextThemeWrapper(context, R.style.platformActivityTheme), attrs);

        final TypedArray mainKeyboardViewAttr = context.obtainStyledAttributes(
                attrs, R.styleable.MainKeyboardView, defStyle, R.style.MainKeyboardView);
        final int ignoreAltCodeKeyTimeout = mainKeyboardViewAttr.getInt(
                R.styleable.MainKeyboardView_ignoreAltCodeKeyTimeout, 0);
        final int gestureRecognitionUpdateTime = mainKeyboardViewAttr.getInt(
                R.styleable.MainKeyboardView_gestureRecognitionUpdateTime, 0);
        mTimerHandler = new TimerHandler(this, ignoreAltCodeKeyTimeout, gestureRecognitionUpdateTime);

        final float keyHysteresisDistance = mainKeyboardViewAttr.getDimension(
                R.styleable.MainKeyboardView_keyHysteresisDistance, 0.0f);
        final float keyHysteresisDistanceForSlidingModifier = mainKeyboardViewAttr.getDimension(
                R.styleable.MainKeyboardView_keyHysteresisDistanceForSlidingModifier, 0.0f);
        mKeyDetector = new KeyDetector(keyHysteresisDistance, keyHysteresisDistanceForSlidingModifier);

        PointerTracker.init(mainKeyboardViewAttr, mTimerHandler, this /* DrawingProxy */);

        final SharedPreferences prefs = KtxKt.prefs(context);
        final boolean forceNonDistinctMultitouch = prefs.getBoolean(
                DebugSettings.PREF_FORCE_NON_DISTINCT_MULTITOUCH, Defaults.PREF_FORCE_NON_DISTINCT_MULTITOUCH);
        final boolean hasDistinctMultitouch = context.getPackageManager()
                .hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN_MULTITOUCH_DISTINCT)
                && !forceNonDistinctMultitouch;
        mNonDistinctMultitouchHelper = hasDistinctMultitouch ? null : new NonDistinctMultitouchHelper();

        final int backgroundDimAlpha = mainKeyboardViewAttr.getInt(
                R.styleable.MainKeyboardView_backgroundDimAlpha, 0);
        mBackgroundDimAlphaPaint.setColor(Color.BLACK);
        mBackgroundDimAlphaPaint.setAlpha(backgroundDimAlpha);
        mLanguageOnSpacebarTextRatio = mainKeyboardViewAttr.getFraction(
                R.styleable.MainKeyboardView_languageOnSpacebarTextRatio, 1, 1, 1.0f)
                * Settings.getValues().mFontSizeMultiplier;
        final Colors colors = Settings.getValues().mColors;
        mLanguageOnSpacebarTextColor = colors.get(ColorType.SPACE_BAR_TEXT);
        mLanguageOnSpacebarTextShadowRadius = mainKeyboardViewAttr.getFloat(
                R.styleable.MainKeyboardView_languageOnSpacebarTextShadowRadius,
                LANGUAGE_ON_SPACEBAR_TEXT_SHADOW_RADIUS_DISABLED);
        mLanguageOnSpacebarTextShadowColor = mainKeyboardViewAttr.getColor(
                R.styleable.MainKeyboardView_languageOnSpacebarTextShadowColor, 0);
        mLanguageOnSpacebarFinalAlpha = Color.alpha(mLanguageOnSpacebarTextColor);
        final int languageOnSpacebarFadeoutAnimatorResId = mainKeyboardViewAttr.getResourceId(
                R.styleable.MainKeyboardView_languageOnSpacebarFadeoutAnimator, 0);
        final int altCodeKeyWhileTypingFadeoutAnimatorResId = mainKeyboardViewAttr.getResourceId(
                R.styleable.MainKeyboardView_altCodeKeyWhileTypingFadeoutAnimator, 0);
        final int altCodeKeyWhileTypingFadeinAnimatorResId = mainKeyboardViewAttr.getResourceId(
                R.styleable.MainKeyboardView_altCodeKeyWhileTypingFadeinAnimator, 0);

        mKeyPreviewDrawParams = new KeyPreviewDrawParams(mainKeyboardViewAttr);
        mKeyPreviewChoreographer = new KeyPreviewChoreographer(mKeyPreviewDrawParams);

        final int popupKeysKeyboardLayoutId = mainKeyboardViewAttr.getResourceId(
                R.styleable.MainKeyboardView_popupKeysKeyboardLayout, 0);
        final int popupKeysKeyboardForActionLayoutId = mainKeyboardViewAttr.getResourceId(
                R.styleable.MainKeyboardView_popupKeysKeyboardForActionLayout,
                popupKeysKeyboardLayoutId);
        mConfigShowPopupKeysKeyboardAtTouchedPoint = mainKeyboardViewAttr.getBoolean(
                R.styleable.MainKeyboardView_showPopupKeysKeyboardAtTouchedPoint, false);

        final int gestureTrailFadeoutDuration = Settings.getValues().mGestureTrailFadeoutDuration;
        mGestureFloatingPreviewTextLingerTimeout = gestureTrailFadeoutDuration / 4;

        mGestureFloatingTextDrawingPreview = new GestureFloatingTextDrawingPreview(mainKeyboardViewAttr);
        mGestureFloatingTextDrawingPreview.setDrawingView(drawingPreviewPlacerView);

        mGestureTrailsDrawingPreview = new GestureTrailsDrawingPreview(mainKeyboardViewAttr, context);
        mGestureTrailsDrawingPreview.setDrawingView(drawingPreviewPlacerView);

        mSlidingKeyInputDrawingPreview = new SlidingKeyInputDrawingPreview(mainKeyboardViewAttr);
        mSlidingKeyInputDrawingPreview.setDrawingView(drawingPreviewPlacerView);
        mainKeyboardViewAttr.recycle();

        mDrawingPreviewPlacerView = drawingPreviewPlacerView;

        final LayoutInflater inflater = LayoutInflater.from(getContext());
        mPopupKeysKeyboardContainer = inflater.inflate(popupKeysKeyboardLayoutId, null);
        mPopupKeysKeyboardForActionContainer = inflater.inflate(popupKeysKeyboardForActionLayoutId, null);
        mLanguageOnSpacebarFadeoutAnimator = loadObjectAnimator(languageOnSpacebarFadeoutAnimatorResId, this);
        if (mLanguageOnSpacebarFadeoutAnimator != null)
            mLanguageOnSpacebarFadeoutAnimator.setIntValues(255, mLanguageOnSpacebarFinalAlpha);
        mAltCodeKeyWhileTypingFadeoutAnimator = loadObjectAnimator(altCodeKeyWhileTypingFadeoutAnimatorResId, this);
        mAltCodeKeyWhileTypingFadeinAnimator = loadObjectAnimator(altCodeKeyWhileTypingFadeinAnimatorResId, this);

        mKeyboardActionListener = KeyboardActionListener.EMPTY_LISTENER;

        mLanguageOnSpacebarHorizontalMargin = (int) getResources().getDimension(
                R.dimen.config_language_on_spacebar_horizontal_margin);
    }

    @Override
    public void setHardwareAcceleratedDrawingEnabled(final boolean enabled) {
        super.setHardwareAcceleratedDrawingEnabled(enabled);
        mDrawingPreviewPlacerView.setHardwareAcceleratedDrawingEnabled(enabled);
    }

    private ObjectAnimator loadObjectAnimator(final int resId, final Object target) {
        if (resId == 0) {
            // TODO: Stop returning null.
            return null;
        }
        final ObjectAnimator animator = (ObjectAnimator)AnimatorInflater.loadAnimator(
                getContext(), resId);
        if (animator != null) {
            animator.setTarget(target);
        }
        return animator;
    }

    private static void cancelAndStartAnimators(final ObjectAnimator animatorToCancel,
            final ObjectAnimator animatorToStart) {
        if (animatorToCancel == null || animatorToStart == null) {
            // TODO: Stop using null as a no-operation animator.
            return;
        }
        float startFraction = 0.0f;
        if (animatorToCancel.isStarted()) {
            animatorToCancel.cancel();
            startFraction = 1.0f - animatorToCancel.getAnimatedFraction();
        }
        final long startTime = (long)(animatorToStart.getDuration() * startFraction);
        animatorToStart.start();
        animatorToStart.setCurrentPlayTime(startTime);
    }

    // Implements {@link DrawingProxy#startWhileTypingAnimation(int)}.
    /**
     * Called when a while-typing-animation should be started.
     * @param fadeInOrOut {@link DrawingProxy#FADE_IN} starts while-typing-fade-in animation.
     * {@link DrawingProxy#FADE_OUT} starts while-typing-fade-out animation.
     */
    @Override
    public void startWhileTypingAnimation(final int fadeInOrOut) {
        switch (fadeInOrOut) {
            case DrawingProxy.FADE_IN -> cancelAndStartAnimators(
                    mAltCodeKeyWhileTypingFadeoutAnimator, mAltCodeKeyWhileTypingFadeinAnimator);
            case DrawingProxy.FADE_OUT -> cancelAndStartAnimators(
                    mAltCodeKeyWhileTypingFadeinAnimator, mAltCodeKeyWhileTypingFadeoutAnimator);
        }
    }

    public void setLanguageOnSpacebarAnimAlpha(final int alpha) {
        mLanguageOnSpacebarAnimAlpha = alpha;
        invalidateKey(mSpaceKey);
    }

    public void setKeyboardActionListener(final KeyboardActionListener listener) {
        if (mSnippetInputListener != null && listener != mSnippetInputListener) return;
        mKeyboardActionListener = listener;
        PointerTracker.setKeyboardActionListener(listener);
    }

    /** Temporary, exclusive listener for the in-IME configuration field. */
    public boolean beginSnippetInput(final KeyboardActionListener listener) {
        if (listener == null || mSnippetInputListener != null) return false;
        PointerTracker.switchTo(this);
        mSnippetInputListener = listener;
        setKeyboardActionListener(listener);
        cancelAllOngoingEvents();
        return true;
    }

    public void endSnippetInput(final KeyboardActionListener listener,
            final KeyboardActionListener restored) {
        if (mSnippetInputListener != listener) return;
        activateInputTarget();
        cancelAllOngoingEvents();
        mSnippetInputListener = null;
        setKeyboardActionListener(restored);
    }

    public boolean hasSnippetInput() { return mSnippetInputListener != null; }

    /** Detached, replaced input roots must not change the current global pointer target. */
    public void abandonSnippetInput(final KeyboardActionListener listener) {
        if (mSnippetInputListener != listener) return;
        mSnippetInputListener = null;
        mKeyboardActionListener = KeyboardActionListener.EMPTY_LISTENER;
    }

    public void activateInputTarget() {
        PointerTracker.switchTo(this);
        PointerTracker.setKeyboardActionListener(mKeyboardActionListener);
    }

    // TODO: We should reconsider which coordinate system should be used to represent keyboard event.
    public int getKeyX(final int x) {
        return Constants.isValidCoordinate(x) ? mKeyDetector.getTouchX(x) : x;
    }

    // TODO: We should reconsider which coordinate system should be used to represent keyboard event.
    public int getKeyY(final int y) {
        return Constants.isValidCoordinate(y) ? mKeyDetector.getTouchY(y) : y;
    }

    /**
     * Attaches a keyboard to this view. The keyboard can be switched at any time and the
     * view will re-layout itself to accommodate the keyboard.
     * @see Keyboard
     * @see #getKeyboard()
     * @param keyboard the keyboard to display in this view
     */
    @Override
    public void setKeyboard(@NonNull final Keyboard keyboard) {
        final Keyboard previous = getKeyboard();
        final int previousLayer = previous == null ? -1 : typingLayer(previous.mId);
        final int nextLayer = typingLayer(keyboard.mId);
        final boolean layerChanged = previousLayer >= 0 && nextLayer >= 0 && previousLayer != nextLayer;
        setKeyboardInternal(keyboard, true /* requestLayout */);
        if (layerChanged && !mTrackpadVisualMode && !mConfirmationVisualMode && isShown()
                && KeyboardMotionSpec.isIos27(getContext()) && KeyboardMotionSpec.decorativeMotion(getContext())) {
            mSettleLayerLabels = true;
            mCaseLabelScale = .95f;
            mCaseLabelMotion = new KeyPressMotion(mCaseLabelScale, 1f, SystemClock.uptimeMillis(),
                    KeyboardMotionSpec.LAYER_SETTLE_MS);
            invalidateAllKeys();
        }
    }

    private static int typingLayer(final KeyboardId id) {
        if (id.isAlphabetKeyboard()) return 0;
        if (id.mElementId == KeyboardId.ELEMENT_SYMBOLS ||
                id.mElementId == KeyboardId.ELEMENT_SYMBOLS_SHIFTED) return 1;
        if (id.mElementId == KeyboardId.ELEMENT_NUMPAD) return 2;
        return -1;
    }

    public void setKeyboardForCaseSwitch(@NonNull final Keyboard keyboard) {
        final Keyboard old = getKeyboard();
        final boolean changed = old != null && old.mId.mElementId != keyboard.mId.mElementId;
        setKeyboardInternal(keyboard, false /* requestLayout */);
        if (changed && !mTrackpadVisualMode && !mConfirmationVisualMode &&
                KeyboardMotionSpec.isIos27(getContext()) && KeyboardMotionSpec.decorativeMotion(getContext()) && isShown()) {
            final long now = SystemClock.uptimeMillis();
            final float from = mCaseLabelMotion == null ? .94f : mCaseLabelMotion.value(now);
            mSettleLayerLabels = false;
            mCaseLabelMotion = new KeyPressMotion(from,1f,now,KeyboardMotionSpec.CASE_SETTLE_MS);
            mCaseLabelScale = from;
            invalidateAllKeys();
        }
    }

    private void setKeyboardInternal(@NonNull final Keyboard keyboard, final boolean requestLayout) {
        if (mEditGestureOwned) cancelEditGesture();
        clearKeyPressMotions();
        // Cursor moves trigger keyboard/case rebuilds. Preserve the unlabelled
        // trackpad surface until the actual spacebar gesture ends, not until the
        // next selection-driven redraw or suggestion update.
        final boolean trackpad = TouchpadHandler.isTouchpadModeRequested()
                && KeyboardMotionSpec.isIos27(getContext());
        if (trackpad != mTrackpadVisualMode) {
            mTrackpadVisualMode = trackpad;
            mTrackpadLabelMotion = null;
            mTrackpadLabelAlpha = trackpad ? 0f : 1f;
        }
        if (requestLayout) {
            mSettleLayerLabels = false;
            mCaseLabelMotion = null;
            mCaseLabelScale = 1f;
        }
        Trace.beginSection(requestLayout
                ? "MainKeyboardView#setKeyboard" : "MainKeyboardView#setKeyboardForCase");
        try {
            // Remove any pending messages, except dismissing preview and key repeat.
            mTimerHandler.cancelLongPressTimers();
            if (requestLayout) {
                super.setKeyboard(keyboard);
            } else {
                super.setKeyboardWithoutRequestLayout(keyboard);
            }
            mKeyDetector.setKeyboard(
                    keyboard, -getPaddingLeft(), -getPaddingTop() + getVerticalCorrection());
            PointerTracker.setKeyDetector(mKeyDetector);
            AdaptiveTouchGeometry.registerDetector(keyboard,mKeyDetector.getTouchX(0),mKeyDetector.getTouchY(0));
            mPopupKeysKeyboardCache.clear();

            mSpaceKey = keyboard.getKey(Constants.CODE_SPACE);
            final int keyHeight = keyboard.mMostCommonKeyHeight - keyboard.mVerticalGap;
            mLanguageOnSpacebarTextSize = keyHeight * mLanguageOnSpacebarTextRatio;

            if (AccessibilityUtils.Companion.getInstance().isAccessibilityEnabled()) {
                if (mAccessibilityDelegate == null) {
                    mAccessibilityDelegate = new MainKeyboardAccessibilityDelegate(this, mKeyDetector);
                }
                mAccessibilityDelegate.setKeyboard(keyboard);
            } else {
                mAccessibilityDelegate = null;
            }
            locatePreviewPlacerView();
        } finally {
            Trace.endSection();
        }
    }

    /**
     * Enables or disables the key preview popup. This is a popup that shows a magnified
     * version of the depressed key. By default the preview is enabled.
     * @param previewEnabled whether or not to enable the key feedback preview
     */
    public void setKeyPreviewPopupEnabled(final boolean previewEnabled) {
        mKeyPreviewDrawParams.setPopupEnabled(previewEnabled);
    }

    private void locatePreviewPlacerView() {
        getLocationInWindow(mOriginCoords);
        mDrawingPreviewPlacerView.setKeyboardViewGeometry(mOriginCoords, getWidth(), getHeight());
        ensurePreviewPlacerViewInstalled();
    }

    private void ensurePreviewPlacerViewInstalled() {
        final View rootView = getRootView();
        if (rootView == null) {
            return;
        }
        final ViewGroup windowContentView = rootView.findViewById(android.R.id.content);
        if (windowContentView == null) {
            return;
        }
        installPreviewPlacerView(windowContentView);
    }

    private void installPreviewPlacerView(@NonNull final ViewGroup windowContentView) {
        windowContentView.setClipChildren(false);
        windowContentView.setClipToPadding(false);
        final ViewGroup parent = (ViewGroup) mDrawingPreviewPlacerView.getParent();
        if (parent != windowContentView) {
            if (parent != null) {
                parent.removeView(mDrawingPreviewPlacerView);
            }
            windowContentView.addView(mDrawingPreviewPlacerView,
                    newPreviewPlacerLayoutParams(windowContentView));
        } else {
            ensurePreviewPlacerLayoutParams(windowContentView);
        }
        mDrawingPreviewPlacerView.setClipChildren(false);
        mDrawingPreviewPlacerView.setClipToPadding(false);
        mDrawingPreviewPlacerView.bringToFront();
    }

    private static ViewGroup.LayoutParams newPreviewPlacerLayoutParams(
            @NonNull final ViewGroup parent) {
        final int matchParent = ViewGroup.LayoutParams.MATCH_PARENT;
        if (parent instanceof FrameLayout) {
            return new FrameLayout.LayoutParams(matchParent, matchParent);
        }
        if (parent instanceof RelativeLayout) {
            return new RelativeLayout.LayoutParams(matchParent, matchParent);
        }
        return new ViewGroup.LayoutParams(matchParent, matchParent);
    }

    private void ensurePreviewPlacerLayoutParams(@NonNull final ViewGroup parent) {
        final ViewGroup.LayoutParams params = mDrawingPreviewPlacerView.getLayoutParams();
        final int matchParent = ViewGroup.LayoutParams.MATCH_PARENT;
        if (params == null || params.width != matchParent || params.height != matchParent) {
            mDrawingPreviewPlacerView.setLayoutParams(newPreviewPlacerLayoutParams(parent));
        }
    }

    private void installPreviewPlacerView() {
        final View rootView = getRootView();
        if (rootView == null) {
            Log.w(TAG, "Cannot find root view");
            return;
        }
        final ViewGroup windowContentView = rootView.findViewById(android.R.id.content);
        // Note: It'd be very weird if we get null by android.R.id.content.
        if (windowContentView == null) {
            Log.w(TAG, "Cannot find android.R.id.content view to add DrawingPreviewPlacerView");
            return;
        }
        installPreviewPlacerView(windowContentView);
    }

    // Implements {@link DrawingProxy#onKeyPressed(Key,boolean)}.
    @Override
    public void onKeyPressed(@NonNull final Key key, final boolean withPreview) {
        onKeyPressed(key, withPreview, false);
    }

    @Override
    public void onKeyPressed(@NonNull final Key key, final boolean withPreview, final boolean forcePreview) {
        key.onPressed();
        notifyGlassKeyPress(key,true);
        startKeyPressMotion(key, true);
        invalidateKey(key);

        final Keyboard keyboard = getKeyboard();
        if (keyboard == null) {
            return;
        }
        mKeyPreviewDrawParams.setVisibleOffset(-keyboard.mVerticalGap);
        if (withPreview && key.hasPreview() && (forcePreview || mKeyPreviewDrawParams.isPopupEnabled())) {
            showKeyPreview(key);
        }
    }

    private void showKeyPreview(@NonNull final Key key) {
        Trace.beginSection("MainKeyboardView#showKeyPreview");
        try {
            if (mDrawingPreviewPlacerView.getParent() == null) {
                ensurePreviewPlacerViewInstalled();
            }
            getLocationInWindow(mOriginCoords);
            mKeyPreviewChoreographer.placeAndShowKeyPreview(key, getKeyboard().mIconsSet, getKeyDrawParams(),
                    getPreviewPopupBoundsWidth(), mOriginCoords, mDrawingPreviewPlacerView, this);
        } finally {
            Trace.endSection();
        }
    }

    private int getPreviewPopupBoundsWidth() {
        final View rootView = getRootView();
        final View contentView = rootView == null ? null : rootView.findViewById(android.R.id.content);
        if (contentView != null && contentView.getWidth() > 0) {
            return contentView.getWidth();
        }
        final View wrapperView = KeyboardSwitcher.getInstance().getWrapperView();
        if (wrapperView != null && wrapperView.getWidth() > 0) {
            return wrapperView.getWidth();
        }
        return getWidth();
    }

    private void dismissKeyPreviewWithoutDelay(@NonNull final Key key) {
        mKeyPreviewChoreographer.dismissKeyPreview(key);
        invalidateKey(key);
    }

    // Implements {@link DrawingProxy#onKeyReleased(Key,boolean)}.
    @Override
    public void onKeyReleased(@NonNull final Key key, final boolean withAnimation) {
        key.onReleased();
        notifyGlassKeyPress(key,false);
        startKeyPressMotion(key, false);
        invalidateKey(key);
        if (key.hasPreview()) {
            if (withAnimation) {
                dismissKeyPreview(key);
            } else {
                dismissKeyPreviewWithoutDelay(key);
            }
        }
    }

    private void dismissKeyPreview(@NonNull final Key key) {
        if (isHardwareAccelerated()) {
            mKeyPreviewChoreographer.dismissKeyPreview(key);
        }
    }

    public void setSlidingKeyInputPreviewEnabled(final boolean enabled) {
        mSlidingKeyInputDrawingPreview.setPreviewEnabled(enabled);
    }

    @Override
    public void showSlidingKeyInputPreview(@Nullable final PointerTracker tracker) {
        if (tracker != null && !tracker.isFunctionalModifierSlide()) {
            locatePreviewPlacerView();
            mSlidingKeyInputDrawingPreview.setPreviewPosition(tracker);
        } else {
            mSlidingKeyInputDrawingPreview.dismissSlidingKeyInputPreview();
        }
    }

    private void setGesturePreviewMode(final boolean isGestureTrailEnabled,
            final boolean isGestureFloatingPreviewTextEnabled) {
        mGestureFloatingTextDrawingPreview.setPreviewEnabled(isGestureFloatingPreviewTextEnabled);
        mGestureTrailsDrawingPreview.setPreviewEnabled(isGestureTrailEnabled);
    }

    public void showGestureFloatingPreviewText(@NonNull final SuggestedWords suggestedWords,
            final boolean dismissDelayed) {
        locatePreviewPlacerView();
        mGestureFloatingTextDrawingPreview.setSuggestedWords(suggestedWords);
        if (dismissDelayed) {
            mTimerHandler.postDismissGestureFloatingPreviewText(
                    mGestureFloatingPreviewTextLingerTimeout);
        }
    }

    // Implements {@link DrawingProxy#dismissGestureFloatingPreviewTextWithoutDelay()}.
    @Override
    public void dismissGestureFloatingPreviewTextWithoutDelay() {
        mGestureFloatingTextDrawingPreview.dismissGestureFloatingPreviewText();
    }

    @Override
    public void showGestureTrail(@NonNull final PointerTracker tracker,
            final boolean showsFloatingPreviewText) {
        locatePreviewPlacerView();
        if (showsFloatingPreviewText) {
            mGestureFloatingTextDrawingPreview.setPreviewPosition(tracker);
        }
        mGestureTrailsDrawingPreview.setPreviewPosition(tracker);
    }

    // Note that this method is called from a non-UI thread.
    @SuppressWarnings("static-method")
    public void setMainDictionaryAvailability(final boolean mainDictionaryAvailable) {
        PointerTracker.setMainDictionaryAvailability(mainDictionaryAvailable);
    }

    /** Report header state separately; swipe eligibility intentionally ignores presentation. */
    public void setSuggestionHeaderVisible(final boolean visible) {
        PointerTracker.setSuggestionHeaderVisible(visible);
    }

    public void setGestureHandlingEnabledByUser(final boolean isGestureHandlingEnabledByUser,
            final boolean isGestureTrailEnabled,
            final boolean isGestureFloatingPreviewTextEnabled) {
        PointerTracker.setGestureHandlingEnabledByUser(isGestureHandlingEnabledByUser);
        setGesturePreviewMode(isGestureHandlingEnabledByUser && isGestureTrailEnabled,
                isGestureHandlingEnabledByUser && isGestureFloatingPreviewTextEnabled);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        installPreviewPlacerView();
        locatePreviewPlacerView();
    }

    @Override
    protected void onSizeChanged(final int w, final int h, final int oldw, final int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if ((w != oldw || h != oldh) && w > 0 && h > 0) {
            locatePreviewPlacerView();
        }
    }

    @Override
    public void onVisibilityAggregated(final boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        if (!isVisible) {
            clearKeyPressMotions();
            mCaseLabelMotion = null;
            mCaseLabelScale = 1f;
            mTrackpadLabelMotion = null;
            mTrackpadLabelAlpha = mTrackpadVisualMode ? 0f : 1f;
            if (mConfirmationLabelAnimator != null) {
                mConfirmationLabelAnimator.cancel();
                mConfirmationLabelAnimator = null;
            }
            mConfirmationLabelAlpha = mConfirmationVisualMode ? 0f : 1f;
            markAllKeysDirty();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        clearKeyPressMotions();
        if (mConfirmationLabelAnimator != null) {
            mConfirmationLabelAnimator.cancel();
            mConfirmationLabelAnimator = null;
        }
        mTimerHandler.cancelAllMessages();
        mCaseLabelMotion = null;
        mCaseLabelScale = 1f;
        mTrackpadLabelMotion = null;
        mTrackpadLabelAlpha = mTrackpadVisualMode ? 0f : 1f;
        resetEditGesture();
        super.onDetachedFromWindow();
        final ViewGroup parent = (ViewGroup) mDrawingPreviewPlacerView.getParent();
        if (parent != null) {
            parent.removeView(mDrawingPreviewPlacerView);
        }
        mDrawingPreviewPlacerView.removeAllViews();
        mKeyPreviewChoreographer.clear();
    }

    // Implements {@link DrawingProxy@showPopupKeysKeyboard(Key,PointerTracker)}.
    @Override
    @Nullable
    public PopupKeysPanel showPopupKeysKeyboard(@NonNull final Key key,
                                                @NonNull final PointerTracker tracker) {
        final PopupKeySpec[] popupKeys = key.getPopupKeys();
        if (popupKeys == null) {
            return null;
        }
        Keyboard popupKeysKeyboard = mPopupKeysKeyboardCache.get(key);
        if (popupKeysKeyboard == null) {
            // {@link KeyPreviewDrawParams#mPreviewVisibleWidth} should have been set at
            // {@link KeyPreviewChoreographer#placeKeyPreview(Key,TextView,KeyboardIconsSet,KeyDrawParams,int,int[]},
            // though there may be some chances that the value is zero. <code>width == 0</code>
            // will cause zero-division error at
            // {@link PopupKeysKeyboardParams#setParameters(int,int,int,int,int,int,boolean,int)}.
            final boolean isSinglePopupKeyWithPreview = mKeyPreviewDrawParams.isPopupEnabled()
                    && key.hasPreview() && popupKeys.length == 1
                    && mKeyPreviewDrawParams.getVisibleWidth() > 0;
            final PopupKeysKeyboard.Builder builder = new PopupKeysKeyboard.Builder(
                    getContext(), key, getKeyboard(), isSinglePopupKeyWithPreview,
                    mKeyPreviewDrawParams.getVisibleWidth(),
                    mKeyPreviewDrawParams.getVisibleHeight(), newLabelPaint(key));
            popupKeysKeyboard = builder.build();
            mPopupKeysKeyboardCache.put(key, popupKeysKeyboard);
        }

        final View container = key.hasActionKeyPopups() ? mPopupKeysKeyboardForActionContainer
                : mPopupKeysKeyboardContainer;
        final PopupKeysKeyboardView popupKeysKeyboardView =
                container.findViewById(R.id.popup_keys_keyboard_view);
        popupKeysKeyboardView.setKeyboard(popupKeysKeyboard);
        container.measure(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);

        final int[] lastCoords = CoordinateUtils.newInstance();
        tracker.getLastCoordinates(lastCoords);
        final boolean keyPreviewEnabled = mKeyPreviewDrawParams.isPopupEnabled() && key.hasPreview();
        // The popup keys keyboard is usually horizontally aligned with the center of the parent key.
        // If showPopupKeysKeyboardAtTouchedPoint is true and the key preview is disabled, the more
        // keys keyboard is placed at the touch point of the parent key.
        final int pointX = (mConfigShowPopupKeysKeyboardAtTouchedPoint && !keyPreviewEnabled)
                ? CoordinateUtils.x(lastCoords)
                : key.getX() + key.getWidth() / 2;
        // The popup keys keyboard is usually vertically aligned with the top edge of the parent key
        // (plus vertical gap). If the key preview is enabled, the popup keys keyboard is vertically
        // aligned with the bottom edge of the visible part of the key preview.
        // {@code mPreviewVisibleOffset} has been set appropriately in
        // {@link KeyboardView#showKeyPreview(PointerTracker)}.
        final int pointY = key.getY() + mKeyPreviewDrawParams.getVisibleOffset();
        popupKeysKeyboardView.showPopupKeysPanel(this, this, pointX, pointY, mKeyboardActionListener);
        return popupKeysKeyboardView;
    }

    public boolean isInDraggingFinger() {
        if (isShowingPopupKeysPanel()) {
            return true;
        }
        return PointerTracker.isAnyInDraggingFinger();
    }

    @Override
    public void onShowPopupKeysPanel(final PopupKeysPanel panel) {
        locatePreviewPlacerView();
        // Dismiss another {@link PopupKeysPanel} that may be being showed.
        onDismissPopupKeysPanel();
        // Dismiss all key previews that may be being showed.
        PointerTracker.setReleasedKeyGraphicsToAllKeys();
        // Dismiss sliding key input preview that may be being showed.
        mSlidingKeyInputDrawingPreview.dismissSlidingKeyInputPreview();
        showFloatingPopup(panel);
        mPopupKeysPanel = panel;
        applyPopupKeysPanelBackdrop();
    }

    private void applyPopupKeysPanelBackdrop() {
        clearPopupKeysPanelBackdrop();
        if (isPopupKeysPanelBlurAvailable()) {
            setRenderEffect(RenderEffect.createBlurEffect(
                    8f * getResources().getDisplayMetrics().density,
                    8f * getResources().getDisplayMetrics().density,
                    Shader.TileMode.CLAMP
            ));
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                setForeground(new ColorDrawable(ColorUtils.setAlphaComponent(Color.BLACK, 42)));
            }
        }
    }

    private boolean isPopupKeysPanelBlurAvailable() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && isHardwareAccelerated();
    }

    private void clearPopupKeysPanelBackdrop() {
        if (isPopupKeysPanelBlurAvailable()) {
            setRenderEffect(null);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            setForeground(null);
        }
    }

    private void showFloatingPopup(final PopupKeysPanel panel) {
        final View container = panel.getContainerView();
        final int popupX = Math.round(container.getX());
        final int popupY = Math.round(container.getY());
        if (container.getParent() instanceof ViewGroup) {
            ((ViewGroup) container.getParent()).removeView(container);
        }
        container.setX(0f);
        container.setY(0f);

        if (mPopupWindow != null) {
            mPopupWindow.dismiss();
        }
        final PopupWindow window = new PopupWindow(
                container,
                container.getMeasuredWidth(),
                container.getMeasuredHeight(),
                false
        );
        window.setTouchable(true);
        window.setOutsideTouchable(false);
        window.setClippingEnabled(false);
        window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));

        mPopupWindow = window;
        window.setOnDismissListener(() -> {
            if (mPopupWindow == window) {
                mPopupWindow = null;
            }
        });
        window.showAtLocation(getRootView(), Gravity.NO_GRAVITY, popupX, popupY);
        KeyboardMotionSpec.revealLongPressPopup(container);
    }

    public boolean isShowingPopupKeysPanel() {
        return mPopupKeysPanel != null && mPopupKeysPanel.isShowingInParent();
    }

    @Override
    public void onCancelPopupKeysPanel() {
        PointerTracker.dismissAllPopupKeysPanels();
    }

    @Override
    public void onDismissPopupKeysPanel() {
        if (isShowingPopupKeysPanel()) {
            if (mPopupWindow != null) {
                mPopupWindow.dismiss();
                mPopupWindow = null;
            }
            mPopupKeysPanel.removeFromParent();
            mPopupKeysPanel = null;
            clearPopupKeysPanelBackdrop();
        }
    }

    public void startDoubleTapShiftKeyTimer() {
        mTimerHandler.startDoubleTapShiftKeyTimer();
    }

    public void cancelDoubleTapShiftKeyTimer() {
        mTimerHandler.cancelDoubleTapShiftKeyTimer();
    }

    public boolean isInDoubleTapShiftKeyTimeout() {
        return mTimerHandler.isInDoubleTapShiftKeyTimeout();
    }

    // Optional dedicated modifier owns only streams beginning on its own key.
    // Ordinary letters, Shift, 123, space/trackpad, delete and the footer never enter this path.
    private boolean mEditGestureOwned;
    private boolean mEditGestureCanceled;
    private int mEditGesturePointer;
    private float mEditGestureX, mEditGestureY, mEditGestureTravel;
    private long mEditGestureDown, mEditGestureEpoch;
    private Key mEditGestureKey;
    private Keyboard mEditGestureKeyboard;
    private KeyboardActionListener mEditGestureListener;
    private EditingGestureConfig mEditGestureConfig;

    private void releaseEditGestureKey() {
        if (mEditGestureKey != null) {
            mEditGestureKey.onReleased();
            invalidateKey(mEditGestureKey);
        }
        mEditGestureKey = null;
    }

    private void cancelEditGesture() {
        mEditGestureCanceled = true;
        releaseEditGestureKey();
    }

    private void resetEditGesture() {
        releaseEditGestureKey();
        mEditGestureOwned = false;
        mEditGestureCanceled = false;
        mEditGestureKeyboard = null;
        mEditGestureListener = null;
        mEditGestureConfig = null;
    }

    private boolean handleEditGesture(final MotionEvent e) {
        final int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            resetEditGesture();
            final Keyboard keyboard = getKeyboard();
            if (keyboard == null || !keyboard.mId.mEditingGestureKeyEnabled
                    || !keyboard.mId.isAlphabetKeyboard() || isShowingPopupKeysPanel()
                    || PointerTracker.getActivePointerTrackerCount() != 0
                    || TouchpadHandler.isTouchpadModeRequested()
                    || AccessibilityUtils.Companion.getInstance().isTouchExplorationEnabled()) return false;
            final Key key = mKeyDetector.detectHitKey((int)e.getX(),(int)e.getY());
            if (key == null || key.getCode() != KeyCode.TEXT_TOOLS) return false;
            final SettingsValues settings = Settings.getValues();
            if (settings == null || !settings.mEditingGestureConfig.getEnabled()) return false;
            final long epoch = mKeyboardActionListener.editingGestureSession();
            mEditGestureOwned = true;
            if (epoch < 0) { mEditGestureCanceled = true; return true; }
            mEditGestureEpoch = epoch;
            mEditGesturePointer = e.getPointerId(0);
            mEditGestureX = e.getX(); mEditGestureY = e.getY(); mEditGestureTravel = 0f;
            mEditGestureDown = e.getEventTime();
            mEditGestureKeyboard = keyboard;
            mEditGestureListener = mKeyboardActionListener;
            mEditGestureConfig = settings.mEditingGestureConfig;
            mEditGestureKey = key;
            key.onPressed(); invalidateKey(key);
            return true;
        }
        if (!mEditGestureOwned) return false;
        if (action == MotionEvent.ACTION_CANCEL) { resetEditGesture(); return true; }
        if (action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_POINTER_UP
                || e.getPointerCount() != 1 || e.getPointerId(0) != mEditGesturePointer
                || getKeyboard() != mEditGestureKeyboard || mKeyboardActionListener != mEditGestureListener
                || !isShown()) cancelEditGesture();
        if (!mEditGestureCanceled) {
            final float dx = e.getX() - mEditGestureX, dy = e.getY() - mEditGestureY;
            mEditGestureTravel = Math.max(mEditGestureTravel,(float)Math.hypot(dx,dy));
            if (action == MotionEvent.ACTION_UP) {
                final Key target = mKeyDetector.detectHitKey((int)e.getX(),(int)e.getY());
                final int code = mEditGestureConfig.resolve(dx,dy,mEditGestureTravel,
                        mEditGestureKey.getWidth(),mEditGestureKey.getHeight(),e.getEventTime()-mEditGestureDown,
                        target == null ? KeyCode.NOT_SPECIFIED : target.getCode());
                final long epoch = mEditGestureEpoch;
                final KeyboardActionListener listener = mEditGestureListener;
                resetEditGesture(); // release ownership before dispatch can switch editor/panel
                if (code != KeyCode.NOT_SPECIFIED) listener.dispatchEditingGesture(epoch,code);
                return true;
            }
        }
        if (action == MotionEvent.ACTION_UP) resetEditGesture();
        return true;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(final MotionEvent event) {
        if (mSnippetInputListener != null) activateInputTarget();
        if (event.getActionMasked()==MotionEvent.ACTION_DOWN) cancelLayerPresentation();
        if (handleEditGesture(event)) return true;
        if (getKeyboard() == null) {
            return false;
        }
        if (mNonDistinctMultitouchHelper != null) {
            if (event.getPointerCount() > 1 && mTimerHandler.isInKeyRepeat()) {
                // Key repeating timer will be canceled if 2 or popup keys are in action.
                mTimerHandler.cancelKeyRepeatTimers();
            }
            // Non distinct multitouch screen support
            mNonDistinctMultitouchHelper.processMotionEvent(event, mKeyDetector);
            return true;
        }
        return processMotionEvent(event);
    }

    public boolean processMotionEvent(final MotionEvent event) {
        final int index = event.getActionIndex();
        final int id = event.getPointerId(index);
        final PointerTracker tracker = PointerTracker.getPointerTracker(id);
        // When a popup keys panel is showing, we should ignore other fingers' single touch events
        // other than the finger that is showing the popup keys panel.
        if (isShowingPopupKeysPanel() && !tracker.isShowingPopupKeysPanel()
                && PointerTracker.getActivePointerTrackerCount() == 1) {
            return true;
        }
        tracker.processMotionEvent(event, mKeyDetector);
        return true;
    }

    public void cancelAllOngoingEvents() {
        resetEditGesture();
        mTimerHandler.cancelAllMessages();
        PointerTracker.setReleasedKeyGraphicsToAllKeys();
        mGestureFloatingTextDrawingPreview.dismissGestureFloatingPreviewText();
        mSlidingKeyInputDrawingPreview.dismissSlidingKeyInputPreview();
        PointerTracker.dismissAllPopupKeysPanels();
        PointerTracker.cancelAllPointerTrackers();
    }

    public void closing() {
        cancelAllOngoingEvents();
        mPopupKeysKeyboardCache.clear();
    }

    public void onHideWindow() {
        mCaseLabelMotion = null;
        mCaseLabelScale = 1f;
        mTrackpadLabelMotion = null;
        mTrackpadLabelAlpha = mTrackpadVisualMode ? 0f : 1f;
        cancelLayerPresentation();
        resetEditGesture();
        onDismissPopupKeysPanel();
        final MainKeyboardAccessibilityDelegate accessibilityDelegate = mAccessibilityDelegate;
        if (accessibilityDelegate != null
                && AccessibilityUtils.Companion.getInstance().isAccessibilityEnabled()) {
            accessibilityDelegate.onHideWindow();
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean onHoverEvent(final MotionEvent event) {
        final MainKeyboardAccessibilityDelegate accessibilityDelegate = mAccessibilityDelegate;
        if (accessibilityDelegate != null
                && AccessibilityUtils.Companion.getInstance().isTouchExplorationEnabled()) {
            return accessibilityDelegate.onHoverEvent(event);
        }
        return super.onHoverEvent(event);
    }

    public void updateShortcutKey(final boolean available) {
        final Keyboard keyboard = getKeyboard();
        if (keyboard == null) {
            return;
        }
        final Key shortcutKey = keyboard.getKey(KeyCode.VOICE_INPUT);
        if (shortcutKey == null) {
            return;
        }
        shortcutKey.setEnabled(available);
        invalidateKey(shortcutKey);
    }

    public void updateLockState(final int keyCode, final boolean locked) {
        final Keyboard keyboard = getKeyboard();
        if (keyboard == null) {
            return;
        }
        final Key lockKey = keyboard.getKey(keyCode);
        if (lockKey == null) {
            return;
        }
        lockKey.setLocked(locked);
        invalidateKey(lockKey);
    }

    // the whole language on spacebar thing could probably be simplified quite a bit
    public void startDisplayLanguageOnSpacebar(final boolean subtypeChanged,
            final int languageOnSpacebarFormatType,
            final boolean hasMultipleEnabledIMEsOrSubtypes) {
        if (subtypeChanged) {
            KeyPreviewView.clearTextCache();
        }
        mLanguageOnSpacebarFormatType = languageOnSpacebarFormatType;
        mHasMultipleEnabledIMEsOrSubtypes = hasMultipleEnabledIMEsOrSubtypes;
        final ObjectAnimator animator = mLanguageOnSpacebarFadeoutAnimator;
        if (animator == null) {
            mLanguageOnSpacebarFormatType = LanguageOnSpacebarUtils.FORMAT_TYPE_NONE;
        } else {
            if (subtypeChanged
                    && languageOnSpacebarFormatType != LanguageOnSpacebarUtils.FORMAT_TYPE_NONE) {
                setLanguageOnSpacebarAnimAlpha(Constants.Color.ALPHA_OPAQUE);
                if (animator.isStarted()) {
                    animator.cancel();
                }
                animator.start();
            } else {
                if (!animator.isStarted()) {
                    mLanguageOnSpacebarAnimAlpha = mLanguageOnSpacebarFinalAlpha;
                }
            }
        }
        invalidateKey(mSpaceKey);
    }

    @Override
    protected void onDrawKeyTopVisuals(@NonNull final Key key, @NonNull final Canvas canvas,
            @NonNull final Paint paint, @NonNull final KeyDrawParams params) {
        // Preserve the original spacebar language, popup hints and alt-code drawing.
        // Trackpad mode hides all labels, while key pressure scales drawing only.
        final float labelAlpha = mTrackpadLabelAlpha * mConfirmationLabelAlpha;
        if (labelAlpha <= .01f) return;
        final String label = key.getLabel();
        final boolean caseKey = key.isShift() || (label != null && label.length() == 1 && Character.isLetter(label.charAt(0)));
        final float scale = keyPressScale(key) * ((caseKey || mSettleLayerLabels) && !isRenderingMorphArtwork() ? mCaseLabelScale : 1f);
        final int save = labelAlpha >= .999f ? canvas.save()
                : canvas.saveLayerAlpha(0f, 0f, key.getDrawWidth(), key.getHeight(),
                    Math.round(255 * labelAlpha));
        canvas.scale(scale, scale, key.getDrawWidth() * .5f, key.getHeight() * .5f);
        if (key.altCodeWhileTyping() && key.isEnabled()) {
            params.mAnimAlpha = Constants.Color.ALPHA_OPAQUE;
        }
        super.onDrawKeyTopVisuals(key, canvas, paint, params);
        final int code = key.getCode();
        if (code == Constants.CODE_SPACE) {
            // If input language are explicitly selected.
            if (!getKeyboard().mId.isNumberLayout()) {
                drawLanguageOnSpacebar(key, canvas, paint);
            }
            // Whether space key needs to show the "..." popup hint for special purposes
            if (getKeyboard().mId.isNumberLayout() && key.isLongPressEnabled() && mHasMultipleEnabledIMEsOrSubtypes) {
                drawKeyPopupHint(key, canvas, paint, params);
            }
        } else if (code == KeyCode.LANGUAGE_SWITCH) {
            drawKeyPopupHint(key, canvas, paint, params);
        }
        canvas.restoreToCount(save);
    }

    private boolean fitsTextIntoWidth(final int width, final String text, final Paint paint) {
        final int maxTextWidth = width - mLanguageOnSpacebarHorizontalMargin * 2;
        paint.setTextScaleX(1.0f);
        final float textWidth = TypefaceUtils.getStringWidth(text, paint);
        if (textWidth < width) {
            return true;
        }

        final float scaleX = maxTextWidth / textWidth;
        if (scaleX < MINIMUM_XSCALE_OF_LANGUAGE_NAME) {
            return false;
        }

        paint.setTextScaleX(scaleX);
        return TypefaceUtils.getStringWidth(text, paint) < maxTextWidth;
    }

    // Layout language name on spacebar.
    private String layoutLanguageOnSpacebar(final Paint paint,
            final RichInputMethodSubtype subtype, final int width) {
        // Choose appropriate language name to fit into the width.

        final List<Locale> secondaryLocales = Settings.getValues().mSecondaryLocales;
        // avoid showing same language twice
        final List<Locale> secondaryLocalesToUse = withoutDuplicateLanguages(secondaryLocales, subtype.getLocale().getLanguage());
        if (!secondaryLocalesToUse.isEmpty()) {
            StringBuilder sb = new StringBuilder(subtype.getMiddleDisplayName());
            final Locale displayLocale = ConfigurationCompatKt.locale(getResources().getConfiguration());
            for (Locale locale : secondaryLocales) {
                sb.append(" - ");
                sb.append(locale.getDisplayLanguage(displayLocale));
            }
            final String full = sb.toString();
            if (fitsTextIntoWidth(width, full, paint)) {
                return full;
            }
            sb.setLength(0);
            sb.append(subtype.getLocale().getLanguage().toUpperCase(displayLocale));
            for (Locale locale : secondaryLocales) {
                sb.append(" - ");
                sb.append(locale.getLanguage().toUpperCase(displayLocale));
            }
            final String middle = sb.toString();
            if (fitsTextIntoWidth(width, middle, paint)) {
                return middle;
            }
        }

        if (mLanguageOnSpacebarFormatType == LanguageOnSpacebarUtils.FORMAT_TYPE_FULL_LOCALE) {
            final String fullText = subtype.getFullDisplayName();
            if (fitsTextIntoWidth(width, fullText, paint)) {
                return fullText;
            }
        }

        final String middleText = subtype.getMiddleDisplayName();
        if (fitsTextIntoWidth(width, middleText, paint)) {
            return middleText;
        }

        return "";
    }

    private List<Locale> withoutDuplicateLanguages(List<Locale> locales, String mainLanguage) {
        ArrayList<String> languages = new ArrayList<String>() {{ add(mainLanguage); }};
        ArrayList<Locale> newLocales = new ArrayList<>();
        for (Locale locale : locales) {
            boolean keep = true;
            for (String language : languages) {
                if (locale.getLanguage().equals(language))
                    keep = false;
            }
            if (!keep)
                continue;
            languages.add(locale.getLanguage());
            newLocales.add(locale);
        }
        return newLocales;
    }

    private void drawLanguageOnSpacebar(final Key key, final Canvas canvas, final Paint paint) {
        final Keyboard keyboard = getKeyboard();
        if (keyboard == null) {
            return;
        }
        final int width = key.getWidth();
        final int height = key.getHeight();
        final String caption = Settings.getValues().mSpaceBarText;
        if (caption.isEmpty()) return;
        paint.setTextAlign(Align.RIGHT);
        paint.setTextSize(height * 0.22f);
        paint.setTypeface(KeyboardTypeface.resolve(caption, Typeface.DEFAULT));
        paint.clearShadowLayer();
        paint.setColor(mLanguageOnSpacebarTextColor);
        paint.setAlpha(Math.round(Color.alpha(mLanguageOnSpacebarTextColor) * 0.58f));
        paint.setTextScaleX(1f);
        final float inset = Math.min(height * 0.12f, width * 0.15f);
        if (paint.measureText(caption) > width - inset * 2f)
            paint.setTextScaleX((width - inset * 2f) / paint.measureText(caption));
        canvas.drawText(caption, width - inset, height - inset - paint.descent(), paint);
        paint.setTextScaleX(1f);
    }

    @Override
    public void deallocateMemory() {
        super.deallocateMemory();
        mDrawingPreviewPlacerView.deallocateMemory();
    }
}
