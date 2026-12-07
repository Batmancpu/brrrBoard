/*
 * Copyright (C) 2013 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package helium314.keyboard.keyboard.internal;

import helium314.keyboard.accessibility.AccessibilityUtils;

public final class GestureEnabler {
    /** True if we should handle gesture events. */
    private volatile boolean mShouldHandleGesture;
    private volatile boolean mMainDictionaryAvailable;
    private volatile boolean mGestureHandlingEnabledByInputField;
    private volatile boolean mGestureHandlingEnabledByUser;
    private volatile boolean mTouchExplorationEnabled;
    // Presentation state is diagnostic only; a collapsed suggestion strip must
    // never disable gesture decoding or commit delivery.
    private volatile String mSuggestionHeaderVisibility = "unknown";

    private void updateGestureHandlingMode() {
        mTouchExplorationEnabled = AccessibilityUtils.Companion.getInstance()
                .isTouchExplorationEnabled();
        mShouldHandleGesture = isGestureAllowed(mMainDictionaryAvailable,
                mGestureHandlingEnabledByInputField, mGestureHandlingEnabledByUser,
                mTouchExplorationEnabled);
    }

    // Note that this method is called from a non-UI thread.
    public void setMainDictionaryAvailability(final boolean mainDictionaryAvailable) {
        mMainDictionaryAvailable = mainDictionaryAvailable;
        updateGestureHandlingMode();
    }

    public void setGestureHandlingEnabledByUser(final boolean gestureHandlingEnabledByUser) {
        mGestureHandlingEnabledByUser = gestureHandlingEnabledByUser;
        updateGestureHandlingMode();
    }

    public void setPasswordMode(final boolean passwordMode) {
        mGestureHandlingEnabledByInputField = !passwordMode;
        updateGestureHandlingMode();
    }

    public static boolean isGestureAllowed(final boolean mainDictionaryAvailable,
            final boolean fieldAllowsGesture, final boolean userEnabled,
            final boolean touchExplorationEnabled) {
        return mainDictionaryAvailable && fieldAllowsGesture && userEnabled
                && !touchExplorationEnabled;
    }

    /** Keeps the independent suggestion-header state observable without gating swipes. */
    public void setSuggestionHeaderVisible(final boolean visible) {
        mSuggestionHeaderVisibility = visible ? "true" : "false";
    }

    public boolean shouldHandleGesture() {
        return mShouldHandleGesture;
    }

    /** Content-free gate state for the user-triggered swipe diagnostics report. */
    public String diagnosticState() {
        return "main_dictionary_available=" + mMainDictionaryAvailable
                + " user_enabled=" + mGestureHandlingEnabledByUser
                + " field_allows_gesture=" + mGestureHandlingEnabledByInputField
                + " touch_exploration=" + mTouchExplorationEnabled
                + " suggestion_header_visible=" + mSuggestionHeaderVisibility
                + " effective=" + mShouldHandleGesture;
    }
}
