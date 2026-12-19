/*
 * Copyright (C) 2012 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package helium314.keyboard.latin;

import android.content.Context;
import android.media.AudioManager;
import android.os.Build;
import android.os.Vibrator;
import android.os.VibrationEffect;
import android.view.HapticFeedbackConstants;
import android.view.View;

import helium314.keyboard.event.HapticEvent;
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode;
import helium314.keyboard.latin.common.Constants;
import helium314.keyboard.latin.settings.SettingsValues;
import helium314.keyboard.latin.settings.Settings;

/**
 * This class gathers audio feedback and haptic feedback functions.
 * <p>
 * It offers a consistent and simple interface that allows LatinIME to forget about the
 * complexity of settings and the like.
 */
public final class AudioAndHapticFeedbackManager {
    public static final long PRIVACY_MIC_DENIAL_MILLIS = 112L;
    private AudioManager mAudioManager;
    private Vibrator mVibrator;
    private Context mContext;

    private SettingsValues mSettingsValues;
    private boolean mSoundOn;
    private boolean mDoNotDisturb;
    private boolean mSystemHapticsEnabled;
    private long mLastGestureTick;

    private static final AudioAndHapticFeedbackManager sInstance =
            new AudioAndHapticFeedbackManager();

    public static AudioAndHapticFeedbackManager getInstance() {
        return sInstance;
    }

    private AudioAndHapticFeedbackManager() {
        // Intentional empty constructor for singleton.
    }

    public static void init(final Context context) {
        if (sInstance.mAudioManager != null) {
            return;
        }
        sInstance.initInternal(context);
    }

    private void initInternal(final Context context) {
        mContext = context.getApplicationContext();
        mAudioManager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        mVibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
        refreshSystemHaptics();
        try {
            mContext.getContentResolver().registerContentObserver(
                    android.provider.Settings.System.getUriFor(android.provider.Settings.System.HAPTIC_FEEDBACK_ENABLED),
                    false, new android.database.ContentObserver(new android.os.Handler(mContext.getMainLooper())) {
                        @Override public void onChange(boolean selfChange) { refreshSystemHaptics(); }
                    });
        } catch (RuntimeException ignored) { mSystemHapticsEnabled = false; }
    }

    private void refreshSystemHaptics() {
        try {
            mSystemHapticsEnabled = android.provider.Settings.System.getInt(mContext.getContentResolver(),
                    android.provider.Settings.System.HAPTIC_FEEDBACK_ENABLED) != 0;
        } catch (Exception ignored) { mSystemHapticsEnabled = false; }
    }

    /** Loads current feedback and DND policy when Settings is opened without starting the IME. */
    public void refreshForSettings(final Context context) {
        if (mAudioManager == null || mVibrator == null) initInternal(context);
        else mContext = context.getApplicationContext();
        onSettingsChanged(Settings.getValues());
        try {
            mDoNotDisturb = android.provider.Settings.Global.getInt(
                mContext.getContentResolver(), "zen_mode") != 0;
        } catch (Exception exception) {
            // Unknown DND state must never cause ordinary key haptics to leak.
            mDoNotDisturb = true;
        }
        mSoundOn = reevaluateIfSoundIsOn();
    }

    public void performHapticAndAudioFeedback(
        final int code,
        final View viewToPerformHapticFeedbackOn,
        final HapticEvent hapticEvent
    ) {
        performHapticFeedback(viewToPerformHapticFeedbackOn, hapticEvent);
        performAudioFeedback(code, hapticEvent);
    }

    public boolean hasVibrator() {
        return mVibrator != null && mVibrator.hasVibrator();
    }

    public void vibrate(final long milliseconds) {
        // Direct single-pulse previews are ordinary haptics too; DND reserves
        // vibration for the explicit important-action patterns below.
        if (mSettingsValues == null || !mSettingsValues.mVibrateOn || mDoNotDisturb ||
            !mSystemHapticsEnabled || !hasVibrator() || milliseconds <= 0) {
            return;
        }
        mVibrator.vibrate(milliseconds);
    }

    /**
     * Three deliberately tiny privacy-mode confirmation ticks. A single
     * waveform preserves spacing without posting three delayed UI callbacks.
     * This is NOT key feedback: the emoji must not add a fourth click/sound.
     */
    public void performPrivacyModeConfirmation() {
        vibratePrivacyPattern(new long[] { 0, 10, 32, 10, 32, 10 },
            new int[] { 0, 82, 0, 90, 0, 98 });
    }

    /** A distinct two-tick warning before revealing the secure-app consent rail. */
    public void performSecureAppIncognitoWarning() {
        vibratePrivacyPattern(new long[] { 0, 25, 42, 16 },
            new int[] { 0, 125, 0, 100 });
    }

    /** One slightly longer, still restrained rejection pulse on a held shield. */
    public void performPrivacyMicDenial() {
        vibratePrivacyPattern(new long[] { 0, PRIVACY_MIC_DENIAL_MILLIS },
            new int[] { 0, 112 });
    }

    /** A short double pulse for a confirmed destructive action, never for a key tap. */
    public void performImportantActionConfirmation() {
        vibratePrivacyPattern(new long[] { 0, 14, 34, 22 },
            new int[] { 0, 82, 0, 102 });
    }

    /** Repeating warning pulse used only while a destructive reset slider is held. */
    public void startImportantActionHapticLoop() {
        if (mSettingsValues == null || !mSettingsValues.mVibrateOn ||
                (mDoNotDisturb && !mSettingsValues.mImportantHapticsInDndMode) ||
                mVibrator == null || !mVibrator.hasVibrator()) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            mVibrator.vibrate(VibrationEffect.createWaveform(
                new long[] { 0, 18, 70 }, new int[] { 0, 64, 0 }, 0));
        } else {
            mVibrator.vibrate(new long[] { 0, 18, 70 }, 0);
        }
    }

    public void stopImportantActionHapticLoop() {
        if (mVibrator != null) mVibrator.cancel();
    }

    private void vibratePrivacyPattern(final long[] durations, final int[] amplitudes) {
        // Do not bypass the keyboard's privacy/haptic preferences or DND policy.
        if (mSettingsValues == null || !mSettingsValues.mVibrateOn ||
            (mDoNotDisturb && !mSettingsValues.mImportantHapticsInDndMode) ||
            mVibrator == null || !mVibrator.hasVibrator()) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            mVibrator.vibrate(VibrationEffect.createWaveform(durations, amplitudes, -1));
        } else {
            mVibrator.vibrate(durations, -1);
        }
    }

    private boolean reevaluateIfSoundIsOn() {
        if (mSettingsValues == null || !mSettingsValues.mSoundOn || mAudioManager == null || mDoNotDisturb) {
            return false;
        }
        return mAudioManager.getRingerMode() == AudioManager.RINGER_MODE_NORMAL;
    }

    public void performAudioFeedback(final int code, final HapticEvent hapticEvent) {
        // if mAudioManager is null, we can't play a sound anyway, so return
        if (mAudioManager == null) {
            return;
        }
        if (!mSoundOn) {
            return;
        }
        if (hapticEvent != HapticEvent.KEY_PRESS) {
            return;
        }
        final int sound = switch (code) {
            case KeyCode.DELETE -> AudioManager.FX_KEYPRESS_DELETE;
            case Constants.CODE_ENTER -> AudioManager.FX_KEYPRESS_RETURN;
            case Constants.CODE_SPACE -> AudioManager.FX_KEYPRESS_SPACEBAR;
            default -> AudioManager.FX_KEYPRESS_STANDARD;
        };
        mAudioManager.playSoundEffect(sound, mSettingsValues.mKeypressSoundVolume);
    }

    public void performKeyHapticFeedback(final View view, final int code, final HapticEvent event) {
        if (event != HapticEvent.KEY_PRESS || view == null || !KeyboardMotionSpec.isIos27(view.getContext())) {
            performHapticFeedback(view, event);
            return;
        }
        final HapticEvent feedback = switch (code) {
            case KeyCode.SHIFT, KeyCode.SYMBOL_ALPHA, KeyCode.ALPHA, KeyCode.NUMPAD -> HapticEvent.MODIFIER_PRESS;
            case Constants.CODE_SPACE -> HapticEvent.SPACE_PRESS;
            case Constants.CODE_ENTER, KeyCode.ACTION_NEXT, KeyCode.ACTION_PREVIOUS ->
                    android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R
                            ? HapticEvent.ACTION_PRESS : HapticEvent.MODIFIER_PRESS;
            default -> event;
        };
        performHapticFeedback(view, feedback);
    }

    public void performHapticFeedback(final View viewToPerformHapticFeedbackOn, final HapticEvent hapticEvent) {
        final boolean trace = helium314.keyboard.latin.brain.BoardPerfTrace.begin(
                helium314.keyboard.latin.brain.BoardPerfTrace.HAPTIC);
        try {
            performHapticFeedbackInternal(viewToPerformHapticFeedbackOn, hapticEvent);
        } finally {
            helium314.keyboard.latin.brain.BoardPerfTrace.end(trace);
        }
    }

    private void performHapticFeedbackInternal(final View viewToPerformHapticFeedbackOn, final HapticEvent hapticEvent) {
        // DND permits only the explicit privacy/destructive confirmations
        // routed through vibratePrivacyPattern. Key presses, repeats and
        // gesture ticks stay silent even when that option is enabled.
        if (mSettingsValues == null || !mSettingsValues.mVibrateOn || mDoNotDisturb) {
            return;
        }
        if (!mSystemHapticsEnabled || !hasVibrator()) return;
        if (hapticEvent == HapticEvent.GESTURE_MOVE) {
            final long now = android.os.SystemClock.uptimeMillis();
            if (now - mLastGestureTick < 45) return;
            mLastGestureTick = now;
        }
        if (hapticEvent == HapticEvent.NO_HAPTICS) {
            // Avoid surprises with the handling of HapticFeedbackConstants.NO_HAPTICS
            return;
        }
        if (hapticEvent.allowCustomDuration && mSettingsValues.mKeypressVibrationDuration >= 0) {
            vibrate(mSettingsValues.mKeypressVibrationDuration);
            return;
        }
        // Go ahead with the system default
        if (viewToPerformHapticFeedbackOn != null) {
            viewToPerformHapticFeedbackOn.performHapticFeedback(hapticEvent.feedbackConstant);
        }
    }

    public void onSettingsChanged(final SettingsValues settingsValues) {
        mSettingsValues = settingsValues;
        mSoundOn = reevaluateIfSoundIsOn();
    }

    public void onRingerModeChanged(boolean doNotDisturb) {
        mDoNotDisturb = doNotDisturb;
        mSoundOn = reevaluateIfSoundIsOn();
    }
}
