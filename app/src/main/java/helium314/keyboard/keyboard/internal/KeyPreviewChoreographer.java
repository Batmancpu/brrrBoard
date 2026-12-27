/*
 * Copyright (C) 2014 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package helium314.keyboard.keyboard.internal;

import android.content.Context;
import android.graphics.Color;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;

import helium314.keyboard.keyboard.Key;
import helium314.keyboard.keyboard.KeyboardTheme;
import helium314.keyboard.latin.KeyboardMotionSpec;
import helium314.keyboard.latin.R;
import helium314.keyboard.latin.common.ColorType;
import helium314.keyboard.latin.common.Colors;
import helium314.keyboard.latin.common.CoordinateUtils;
import helium314.keyboard.latin.settings.Settings;
import helium314.keyboard.latin.utils.ViewLayoutUtils;

import java.util.ArrayDeque;
import java.util.HashMap;

/**
 * This class controls pop up key previews. This class decides:
 * - what kind of key previews should be shown.
 * - where key previews should be placed.
 * - how key previews should be shown and dismissed.
 */
public final class KeyPreviewChoreographer {
    private static final float CIRCULAR_PREVIEW_BACKGROUND_LIGHT_BLEND = 0.86f;
    private static final float CIRCULAR_PREVIEW_BACKGROUND_DARK_BLEND = 0.18f;

    // Free {@link KeyPreviewView} pool that can be used for key preview.
    private final ArrayDeque<KeyPreviewView> mFreeKeyPreviewViews = new ArrayDeque<>();
    // A fading preview cannot be pooled until its exit animation has ended.
    private final ArrayDeque<KeyPreviewView> mFadingKeyPreviewViews = new ArrayDeque<>();
    // Map from {@link Key} to {@link KeyPreviewView} that is currently being displayed as key
    // preview.
    private final HashMap<Key,KeyPreviewView> mShowingKeyPreviewViews = new HashMap<>();

    private final KeyPreviewDrawParams mParams;
    private boolean mReusingPresentedPreview;
    private final PreviewCadence mCadence = new PreviewCadence();
    private final HashMap<KeyPreviewView, Long> mFadeTokens = new HashMap<>();
    private long mNextFadeToken;
    private boolean mRapid;

    public KeyPreviewChoreographer(final KeyPreviewDrawParams params) {
        mParams = params;
    }

    public KeyPreviewView getKeyPreviewView(final Key key, final ViewGroup placerView) {
        mReusingPresentedPreview = false;
        mRapid = mCadence.onPress(android.os.SystemClock.uptimeMillis());
        KeyPreviewView keyPreviewView = mShowingKeyPreviewViews.remove(key);
        if (keyPreviewView != null) {
            mReusingPresentedPreview = true;
            return keyPreviewView;
        }
        if (KeyboardMotionSpec.isIos27(placerView.getContext())) {
            for (final KeyPreviewView fading : mFadingKeyPreviewViews) {
                if (fading.getTag() == key) { keyPreviewView = fading; break; }
            }
            if (keyPreviewView != null) {
                mFadingKeyPreviewViews.remove(keyPreviewView);
                mFadeTokens.remove(keyPreviewView);
                keyPreviewView.animate().withEndAction(null).cancel();
                mReusingPresentedPreview = true;
                return keyPreviewView;
            }
            while (mFadingKeyPreviewViews.size() > (mRapid ? 0 : 1)) {
                final KeyPreviewView oldest = mFadingKeyPreviewViews.peek();
                oldest.animate().withEndAction(null).cancel();
                finishDismissing(oldest);
            }
        }
        keyPreviewView = mFreeKeyPreviewViews.poll();
        if (keyPreviewView != null) {
            return keyPreviewView;
        }
        final Context context = placerView.getContext();
        keyPreviewView = new KeyPreviewView(context, null /* attrs */);
        placerView.addView(keyPreviewView, ViewLayoutUtils.newLayoutParam(placerView, 0, 0));
        return keyPreviewView;
    }

    public boolean isShowingKeyPreview(final Key key) {
        return mShowingKeyPreviewViews.containsKey(key);
    }

    public void clear() {
        for (final KeyPreviewView keyPreviewView : mShowingKeyPreviewViews.values()) {
            keyPreviewView.animate().withEndAction(null).cancel();
            removeFromParent(keyPreviewView);
        }
        for (final KeyPreviewView keyPreviewView : mFadingKeyPreviewViews) {
            keyPreviewView.animate().withEndAction(null).cancel();
            removeFromParent(keyPreviewView);
        }
        for (final KeyPreviewView keyPreviewView : mFreeKeyPreviewViews) {
            keyPreviewView.animate().withEndAction(null).cancel();
            removeFromParent(keyPreviewView);
        }
        mCadence.clear();
        mRapid = false;
        mFadeTokens.clear();
        mShowingKeyPreviewViews.clear();
        mFadingKeyPreviewViews.clear();
        mFreeKeyPreviewViews.clear();
    }

    public void dismissKeyPreview(final Key key) {
        if (key == null) {
            return;
        }
        final KeyPreviewView keyPreviewView = mShowingKeyPreviewViews.get(key);
        if (keyPreviewView == null) {
            return;
        }
        // Dismiss preview
        mShowingKeyPreviewViews.remove(key);
        keyPreviewView.animate().withEndAction(null).cancel();
        final Context context = keyPreviewView.getContext();
        if (KeyboardMotionSpec.isIos27(context) && KeyboardMotionSpec.enabled()
                && KeyboardMotionSpec.decorativeMotion(context) && keyPreviewView.isAttachedToWindow()) {
            while (mFadingKeyPreviewViews.size() >= (mRapid ? 1 : 2)) {
                final KeyPreviewView oldest = mFadingKeyPreviewViews.peek();
                oldest.animate().withEndAction(null).cancel();
                finishDismissing(oldest);
            }
            mFadingKeyPreviewViews.add(keyPreviewView);
            final long token = ++mNextFadeToken;
            mFadeTokens.put(keyPreviewView, token);
            keyPreviewView.animate().alpha(0f).scaleX(.96f).scaleY(.96f)
                    .setDuration(KeyboardMotionSpec.keyPreviewExitMillis(context))
                    .setInterpolator(KeyboardMotionSpec.easing(context))
                    .withEndAction(() -> {
                        if (Long.valueOf(token).equals(mFadeTokens.get(keyPreviewView))) finishDismissing(keyPreviewView);
                    }).start();
        } else {
            finishDismissing(keyPreviewView);
        }
    }

    private void finishDismissing(final KeyPreviewView view) {
        mFadingKeyPreviewViews.remove(view);
        mFadeTokens.remove(view);
        view.setTag(null);
        view.setVisibility(View.INVISIBLE);
        view.clearGlassLens();
        view.setAlpha(1f);
        view.setScaleX(1f);
        view.setScaleY(1f);
        view.setTranslationY(0f);
        if (view.getParent() != null && !mFreeKeyPreviewViews.contains(view)) {
            if (mFreeKeyPreviewViews.size() < 8) mFreeKeyPreviewViews.add(view);
            else removeFromParent(view);
        }
    }

    public void placeAndShowKeyPreview(final Key key, final KeyboardIconsSet iconsSet,
            final KeyDrawParams drawParams, final int fullKeyboardViewWidth, final int[] keyboardOrigin,
            final ViewGroup placerView, final View sourceView) {
        final KeyPreviewView keyPreviewView = getKeyPreviewView(key, placerView);
        placeKeyPreview(key, keyPreviewView, iconsSet, drawParams, placerView, fullKeyboardViewWidth, keyboardOrigin, sourceView);
        showKeyPreview(key, keyPreviewView);
    }

    private void placeKeyPreview(final Key key, final KeyPreviewView keyPreviewView,
            final KeyboardIconsSet iconsSet, final KeyDrawParams drawParams,
            final ViewGroup placerView, final int fullKeyboardViewWidth,
            final int[] originCoords, final View sourceView) {
        final Colors colors = Settings.getValues().mColors;
        keyPreviewView.setPreviewBackgroundResource(getPreviewBackgroundResId(colors, keyPreviewView.getContext()));
        keyPreviewView.setPreviewVisual(key, iconsSet, drawParams);
        keyPreviewView.measure(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mParams.setGeometry(keyPreviewView);
        final int keyDrawWidth = key.getDrawWidth();
        final float density = keyPreviewView.getResources().getDisplayMetrics().density;
        final float previewScale = KeyPreviewView.PREVIEW_SCALE;
        final int previewWidth = Math.min(Math.round(72f * previewScale * density),
                Math.max(keyPreviewView.getMeasuredWidth(),
                        Math.round(keyDrawWidth * 1.38f * previewScale)));
        final int previewHeight = keyPreviewView.getMeasuredHeight();

        // Key coordinates are window-relative, while this view is laid out inside
        // android.R.id.content. Convert into the overlay's local coordinate space
        // before clamping; mixing these origins clips previews near the top edge.
        final int[] placerOrigin = CoordinateUtils.newInstance();
        placerView.getLocationInWindow(placerOrigin);
        final int keyboardOffsetX = CoordinateUtils.x(originCoords) - CoordinateUtils.x(placerOrigin);
        final int keyboardOffsetY = CoordinateUtils.y(originCoords) - CoordinateUtils.y(placerOrigin);
        final int availableWidth = placerView.getWidth() > 0
                ? placerView.getWidth() : Math.max(0, fullKeyboardViewWidth);
        final int availableHeight = placerView.getHeight() > 0
                ? placerView.getHeight() : placerView.getMeasuredHeight();

        final int requestedX = key.getDrawX() + keyboardOffsetX
                - (previewWidth - keyDrawWidth) / 2;
        final int maxX = Math.max(0, availableWidth - previewWidth);
        final int previewX = Math.max(0, Math.min(requestedX, maxX));
        final int keyPreviewPosition = requestedX < 0
                ? KeyPreviewView.POSITION_LEFT
                : requestedX > maxX ? KeyPreviewView.POSITION_RIGHT : KeyPreviewView.POSITION_MIDDLE;
        final boolean hasPopupKeys = (key.getPopupKeys() != null);
        keyPreviewView.setPreviewBackground(hasPopupKeys, keyPreviewPosition);
        keyPreviewView.setCircularPreviewBackgroundColor(colors.get(ColorType.KEY_PREVIEW_BACKGROUND));

        final int keyTop = key.getY() + keyboardOffsetY;
        final int gap = Math.round(6f * density);
        final int requestedTop = keyTop - previewHeight - gap;
        final int previewY = KeyPreviewPlacementPolicy.resolveVerticalTop(
                requestedTop, keyTop, key.getHeight(), previewHeight, availableHeight, gap);

        ViewLayoutUtils.placeViewAt(keyPreviewView, previewX, previewY, previewWidth, previewHeight);
        keyPreviewView.setPivotX(previewWidth / 2.0f);
        keyPreviewView.setPivotY(previewHeight);
        keyPreviewView.prepareGlassLens(null, previewX, previewY, previewWidth, previewHeight, keyboardOffsetX, keyboardOffsetY);
    }

    private int getPreviewBackgroundResId(final Colors colors, final Context context) {
        return R.drawable.keyboard_key_feedback_ios_motion;
    }

    private static boolean isCircularPreviewStyle(final Colors colors) {
        return false;
    }

    void showKeyPreview(final Key key, final KeyPreviewView keyPreviewView) {
        keyPreviewView.animate().cancel();
        keyPreviewView.setTag(key);
        keyPreviewView.setVisibility(View.VISIBLE);
        mShowingKeyPreviewViews.put(key, keyPreviewView);
        final Context context = keyPreviewView.getContext();
        if (KeyboardMotionSpec.isIos27(context) && KeyboardMotionSpec.enabled()
                && KeyboardMotionSpec.decorativeMotion(context) && keyPreviewView.isAttachedToWindow()) {
            if (!mReusingPresentedPreview) {
                keyPreviewView.setAlpha(.86f);
                keyPreviewView.setScaleX(.97f);
                keyPreviewView.setScaleY(.95f);
                keyPreviewView.setTranslationY(context.getResources().getDisplayMetrics().density);
            }
            keyPreviewView.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                    .setDuration(KeyboardMotionSpec.keyPreviewEnterMillis(context))
                    .setInterpolator(KeyboardMotionSpec.easing(context)).start();
        } else {
            keyPreviewView.setAlpha(1f);
            keyPreviewView.setScaleX(1f);
            keyPreviewView.setScaleY(1f);
            keyPreviewView.setTranslationY(0f);
        }
    }

    private static void removeFromParent(final View view) {
        if (view == null) {
            return;
        }
        final ViewParent parent = view.getParent();
        if (parent instanceof ViewGroup) {
            ((ViewGroup) parent).removeView(view);
        }
    }

    private static int getCircularPreviewBackgroundColor(final int themeColor) {
        final int opaqueThemeColor = Color.rgb(
                Color.red(themeColor), Color.green(themeColor), Color.blue(themeColor));
        if (isLightColor(opaqueThemeColor)) {
            return blendColors(opaqueThemeColor, Color.WHITE,
                    CIRCULAR_PREVIEW_BACKGROUND_LIGHT_BLEND);
        }
        return blendColors(opaqueThemeColor, Color.BLACK, CIRCULAR_PREVIEW_BACKGROUND_DARK_BLEND);
    }

    private static int blendColors(final int fromColor, final int toColor, final float amount) {
        final float inverse = 1.0f - amount;
        return Color.rgb(
                Math.round(Color.red(fromColor) * inverse + Color.red(toColor) * amount),
                Math.round(Color.green(fromColor) * inverse + Color.green(toColor) * amount),
                Math.round(Color.blue(fromColor) * inverse + Color.blue(toColor) * amount));
    }

    private static boolean isLightColor(final int color) {
        final int red = Color.red(color);
        final int green = Color.green(color);
        final int blue = Color.blue(color);
        final double brightness = red * red * 0.241 + green * green * 0.691 + blue * blue * 0.068;
        return brightness >= 180.0 * 180.0;
    }
}
