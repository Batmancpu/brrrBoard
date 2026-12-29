/*
 * Copyright (C) 2011 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package helium314.keyboard.latin;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewConfiguration;
import android.view.VelocityTracker;
import android.widget.FrameLayout;

import androidx.core.view.ViewKt;
import androidx.core.view.ViewCompat;

import helium314.keyboard.accessibility.AccessibilityUtils;
import helium314.keyboard.keyboard.KeyboardSwitcher;
import helium314.keyboard.keyboard.MainKeyboardView;
import helium314.keyboard.latin.common.ColorType;
import helium314.keyboard.latin.settings.Settings;
import helium314.keyboard.latin.suggestions.MoreSuggestionsView;
import helium314.keyboard.latin.suggestions.SuggestionStripView;
import kotlin.Unit;


public final class InputView extends FrameLayout {
    private final Rect mInputViewRect = new Rect();
    private MainKeyboardView mMainKeyboardView;
    private KeyboardTopPaddingForwarder mKeyboardTopPaddingForwarder;
    private MoreSuggestionsViewCanceler mMoreSuggestionsViewCanceler;
    private MotionEventForwarder<?, ?> mActiveForwarder;
    private View mBoardFrame;
    private SuggestionStripView mSuggestionStrip;
    private BoardFooterView mFooter;
    private View mMeasuredEmojiPanel;
    private View mMeasuredClipboardPanel;
    private View mMeasuredToolbarPanel;
    private View mMeasuredEmojiPager;
    private View mMeasuredToolbarScroll;
    private VaultStrokeCapture mVaultStroke;
    private long mVaultStrokeEpoch;
    private VaultPracticeOverlayView mVaultPracticeOverlay;
    private SlideConfirmationOverlay mSlideConfirmation;
    private MainKeyboardView mConfirmationKeyboard;
    private int mBoardAccessibilityBeforeConfirmation = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO;
    private LatinIME mOwner;
    private final int[] mStripLocation = new int[2];
    private boolean mMayDragToolbar;
    private boolean mDraggingToolbar;
    private boolean mDraggingExpandedToolbar;
    private float mToolbarDownX;
    private float mToolbarDownY;
    private VelocityTracker mToolbarVelocity;

    public InputView(final Context context, final AttributeSet attrs) {
        super(context, attrs, 0);
        setClipChildren(false);
        setClipToPadding(false);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        final SuggestionStripView suggestionStripView =
                findViewById(R.id.suggestion_strip_view);
        mMainKeyboardView = findViewById(R.id.keyboard_view);
        mBoardFrame = findViewById(R.id.main_keyboard_frame);
        mSuggestionStrip = suggestionStripView;
        mFooter = findViewById(R.id.board_footer);
        mVaultStroke = new VaultStrokeCapture(getResources().getDisplayMetrics().density, mFooter::submitVaultGesture);
        mVaultStroke.setOnRejected(() -> {
            if (mFooter.vaultGestureEligible() && !mFooter.vaultPracticeEligible()) {
                AudioAndHapticFeedbackManager.getInstance().performSecureAppIncognitoWarning();
            }
            return kotlin.Unit.INSTANCE;
        });
        mVaultStroke.setOnRejectedReason(reason -> {
            if (mFooter.vaultPracticeEligible()) {
                VaultPracticeSession.deliverReject(reason);
            }
            return kotlin.Unit.INSTANCE;
        });
        mKeyboardTopPaddingForwarder = new KeyboardTopPaddingForwarder(
                mMainKeyboardView, suggestionStripView);
        mMoreSuggestionsViewCanceler = new MoreSuggestionsViewCanceler(
                mMainKeyboardView, suggestionStripView);
        mSlideConfirmation = new SlideConfirmationOverlay(getContext());
        mSlideConfirmation.setVisibility(GONE);
        addView(mSlideConfirmation, new FrameLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        ViewKt.doOnNextLayout(this, this::onNextLayout);
    }

    public void bindBoardControls(final LatinIME owner) {
        mOwner = owner;
        mFooter.bind(owner);
    }

    /** The footer remains the same physical layout while its controls slide away. */
    public void setFooterTrackpadMode(final boolean active) {
        if (mFooter != null) mFooter.setTrackpadMode(active);
    }

    public void refreshVaultPracticeOverlay() {
        final boolean practiceActive = mOwner != null && mFooter != null && mFooter.vaultPracticeEligible();
        if (!practiceActive) {
            if (mVaultPracticeOverlay != null) {
                mVaultPracticeOverlay.clearTrail();
                mVaultPracticeOverlay.setVisibility(GONE);
            }
            return;
        }
        if (mVaultPracticeOverlay == null) {
            mVaultPracticeOverlay = new VaultPracticeOverlayView(getContext());
            addView(mVaultPracticeOverlay, new FrameLayout.LayoutParams(
                    LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        }
        mVaultPracticeOverlay.setVisibility(VISIBLE);
        mVaultPracticeOverlay.bringToFront();
        mVaultPracticeOverlay.updateFooterBounds(mFooter);
    }

    public void resetBoardGesture() {
        if (mVaultStroke != null) mVaultStroke.invalidateStroke();
        if (mVaultPracticeOverlay != null) {
            mVaultPracticeOverlay.clearTrail();
            if (mFooter == null || !mFooter.vaultPracticeEligible()) {
                mVaultPracticeOverlay.setVisibility(GONE);
            }
        }
        cancelSlideConfirmation();
        mMayDragToolbar = false;
        mDraggingToolbar = false;
        mDraggingExpandedToolbar = false;
        releaseToolbarVelocity();
        mFooter.reset();
    }

    /** Drawn above the IME but aligned to the exact native spacebar bounds. */
    public void showSlideConfirmation(final MainKeyboardView source, final String label,
            final int accent, final Runnable onConfirmed) {
        if (source == null || mOwner == null || mSlideConfirmation == null) return;
        final Rect screen = new Rect();
        if (!source.getSpacebarBoundsOnScreen(screen)) return;
        cancelSlideConfirmation();
        final int[] rootLocation = new int[2];
        getLocationOnScreen(rootLocation);
        screen.offset(-rootLocation[0], -rootLocation[1]);
        mConfirmationKeyboard = source;
        source.setConfirmationVisualMode(true);
        if (mFooter != null) mFooter.setConfirmationMode(true);
        if (mBoardFrame != null) {
            mBoardAccessibilityBeforeConfirmation = mBoardFrame.getImportantForAccessibility();
            mBoardFrame.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }
        mSlideConfirmation.present(screen, label, accent,
                () -> { cancelSlideConfirmation(); onConfirmed.run(); return Unit.INSTANCE; },
                () -> { cancelSlideConfirmation(); return Unit.INSTANCE; });
    }

    public void cancelSlideConfirmation() {
        if (mSlideConfirmation != null) mSlideConfirmation.closeNow();
        if (mConfirmationKeyboard != null) {
            mConfirmationKeyboard.setConfirmationVisualMode(false);
            mConfirmationKeyboard = null;
        }
        if (mFooter != null) mFooter.setConfirmationMode(false);
        if (mBoardFrame != null && mBoardFrame.getImportantForAccessibility()
                == View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS)
            mBoardFrame.setImportantForAccessibility(mBoardAccessibilityBeforeConfirmation);
    }

    public void refreshBoardPrivacy() {
        if (mFooter != null) mFooter.refreshPrivacyState();
        if (mFooter != null) mFooter.refreshPrivateGestureAvailability();
    }

    @Override
    public boolean dispatchTouchEvent(final MotionEvent event) {
        final int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) KeyboardSwitcher.getInstance().cancelPanelWarmup();
        // The initial DOWN is the only opportunity to claim a private stroke.
        // Once claimed, no event (including an invalid/cancelled tail) reaches keys.
        if (mVaultStroke != null && mFooter != null) {
            final boolean practice = mFooter.vaultPracticeEligible();
            if (practice && action == MotionEvent.ACTION_DOWN) {
                refreshVaultPracticeOverlay();
            }
            final boolean starts = action == MotionEvent.ACTION_DOWN
                    && mFooter.canStartVaultGesture(event.getRawX(), event.getRawY());
            if (starts || mVaultStroke.isOwning()) {
                if (starts) {
                    mFooter.syncVaultTolerance(mVaultStroke);
                    if (mOwner != null) mVaultStrokeEpoch = mOwner.getVaultSelectionEpoch();
                }
                final boolean eligible = mOwner != null && mFooter.vaultGestureEligible()
                        && (practice || mVaultStrokeEpoch == mOwner.getVaultSelectionEpoch());
                if (mVaultStroke.route(event, getWidth(), getHeight(), starts, eligible)) {
                    if (starts && eligible) performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                    if (practice && mVaultPracticeOverlay != null) {
                        mVaultPracticeOverlay.onPracticeTouch(event);
                    }
                    return true;
                }
            }
        }
        if (action == MotionEvent.ACTION_DOWN) {
            releaseToolbarVelocity();
            mDraggingToolbar = false;
            mDraggingExpandedToolbar = false;
            mToolbarDownX = event.getRawX();
            mToolbarDownY = event.getRawY();
            final View expandedToolbar = findViewById(R.id.access_point_menu_view);
            mDraggingExpandedToolbar = expandedToolbar != null && expandedToolbar.isShown();
            // The inner suggestion view is measured to zero when its unused
            // prediction strip collapses. The visible outer container retains
            // its compact top-clearance touch area and owns this gesture.
            final View swipeArea = mDraggingExpandedToolbar ? expandedToolbar
                    : findViewById(R.id.strip_container);
            final View toolbarScroll = mDraggingExpandedToolbar
                    ? findViewById(R.id.access_point_scroll) : null;
            mMayDragToolbar = mOwner != null && swipeArea != null && swipeArea.isShown()
                    && Settings.getValues().mToolbarSwipeDownToHide
                    && !AccessibilityUtils.Companion.getInstance().isTouchExplorationEnabled()
                    && !KeyboardSwitcher.getInstance().isResizeModeActive()
                    // A vertical dismiss pull is eligible only when there is no
                    // toolbar content above. The compact Toolbar rail scrolls
                    // horizontally, so vertical pulls remain available.
                    && (toolbarScroll == null || !toolbarScroll.canScrollVertically(-1));
            if (mMayDragToolbar) {
                swipeArea.getLocationOnScreen(mStripLocation);
                final float x = mToolbarDownX - mStripLocation[0];
                final float y = mToolbarDownY - mStripLocation[1];
                mMayDragToolbar = AccessoryHeaderGeometry.INSTANCE.containsPoint(
                        x, y, swipeArea.getWidth(), swipeArea.getHeight());
                if (mMayDragToolbar) {
                    mToolbarVelocity = VelocityTracker.obtain();
                    mToolbarVelocity.addMovement(event);
                }
            }
        } else if (action == MotionEvent.ACTION_MOVE && mMayDragToolbar) {
            if (mToolbarVelocity != null) mToolbarVelocity.addMovement(event);
            final float dx = Math.abs(event.getRawX() - mToolbarDownX);
            final float dy = event.getRawY() - mToolbarDownY;
            final int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
            if (!mDraggingToolbar && dy > slop && dy > dx * 0.85f) {
                mDraggingToolbar = true;
                mOwner.cancelBoardDictation();
                final MotionEvent cancel = MotionEvent.obtain(event);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);
                cancel.recycle();
            } else if (!mDraggingToolbar && (dy < -slop ||
                    (dx > slop * 2 && dx > Math.max(0f, dy) * 1.5f))) {
                mMayDragToolbar = false;
                releaseToolbarVelocity();
            }
            if (mDraggingToolbar) {
                // Let Android/ColorOS own the IME hide transition. Translating the
                // surface here causes a second movement and a blur flash on release.
                return true;
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
                || action == MotionEvent.ACTION_POINTER_DOWN) {
            mMayDragToolbar = false;
            if (mDraggingToolbar) {
                mDraggingToolbar = false;
                final float distance = Math.max(0f, event.getRawY() - mToolbarDownY);
                float velocity = 0f;
                if (mToolbarVelocity != null) {
                    mToolbarVelocity.addMovement(event);
                    mToolbarVelocity.computeCurrentVelocity(1000);
                    velocity = mToolbarVelocity.getYVelocity();
                }
                // A deliberate slow pull still travels halfway. A quick downward
                // flick can dismiss sooner without the abrupt reset seen on device.
                final float flingVelocity = 850f * getResources().getDisplayMetrics().density;
                final float heightThreshold = mDraggingExpandedToolbar
                        ? Math.min(mBoardFrame.getHeight() * 0.5f,
                                96f * getResources().getDisplayMetrics().density)
                        : mBoardFrame.getHeight() * 0.5f;
                final boolean dismiss = action == MotionEvent.ACTION_UP &&
                        (distance >= heightThreshold ||
                        (distance >= ViewConfiguration.get(getContext()).getScaledTouchSlop() * 2
                                && velocity > flingVelocity));
                releaseToolbarVelocity();
                if (dismiss) mOwner.onSwipeDownOnToolbar();
                return true;
            }
            releaseToolbarVelocity();
        }
        return super.dispatchTouchEvent(event);
    }

    private void releaseToolbarVelocity() {
        if (mToolbarVelocity != null) {
            mToolbarVelocity.recycle();
            mToolbarVelocity = null;
        }
    }

    public void setKeyboardTopPadding(final int keyboardTopPadding) {
        mKeyboardTopPaddingForwarder.setKeyboardTopPadding(keyboardTopPadding);
    }

    @Override
    protected void dispatchDraw(final android.graphics.Canvas canvas) {
        // Sample actual traversal, not an artificial Choreographer animation.
        helium314.keyboard.latin.utils.TransitionDiagnostics.frame(this);
        super.dispatchDraw(canvas);
    }

    @Override
    protected void onMeasure(final int widthMeasureSpec, final int heightMeasureSpec) {
        helium314.keyboard.latin.utils.TransitionDiagnostics.measure();
        if (mFooter != null && mMainKeyboardView != null) {
            final helium314.keyboard.keyboard.Keyboard keyboard = mMainKeyboardView.getKeyboard();
            final boolean typingFooter = keyboard != null && (keyboard.mId.isAlphaOrSymbolKeyboard()
                    || keyboard.mId.isNumberLayout())
                    && mMainKeyboardView.getVisibility() == VISIBLE;
            // Emoji and Clipboard used to lose the footer entirely. That made their
            // visible keyboard surface shorter than the alphabetic keyboard.
            // Lazy resolution also supports panel children inflated after the root.
            if (mMeasuredEmojiPanel == null) mMeasuredEmojiPanel = findViewById(R.id.emoji_palettes_view);
            if (mMeasuredClipboardPanel == null) mMeasuredClipboardPanel = findViewById(R.id.clipboard_history_view);
            if (mMeasuredToolbarPanel == null) mMeasuredToolbarPanel = findViewById(R.id.access_point_menu_view);
            final View emoji = mMeasuredEmojiPanel;
            final View clipboard = mMeasuredClipboardPanel;
            final View toolbarPanel = mMeasuredToolbarPanel;
            final boolean emojiPanel = emoji != null && emoji.getVisibility() == VISIBLE;
            // Search hides the emoji pager but leaves the EmojiPalettesView
            // visible while hosting its alphabet keyboard. Never manually
            // record that GONE pager into the ABC/mic footer's live blur.
            final boolean emojiBrowse = emojiPanel
                    && !((helium314.keyboard.keyboard.emoji.EmojiPalettesView) emoji).isSearchMode();
            final boolean clipboardPanel = clipboard != null && clipboard.getVisibility() == VISIBLE;
            final boolean toolbarActive = toolbarPanel != null && toolbarPanel.getVisibility() == VISIBLE;
            final boolean panelFooter = emojiPanel
                    || clipboardPanel
                    // The access-point toolbar replaces the key rows but must keep
                    // the same bottom footer and IME window height as typing mode.
                    || toolbarActive;
            final boolean showFooter = typingFooter || panelFooter;
            // Route the live panel source to the bounded footer. The frame
            // shares adjacent action/footer glass only when geometry is valid.
            final View clipboardSource = clipboardPanel
                    ? ((helium314.keyboard.keyboard.clipboard.ClipboardHistoryView) clipboard).glassBrowseSource()
                    : null;
            if (emojiBrowse && mMeasuredEmojiPager == null)
                mMeasuredEmojiPager = findViewById(R.id.emoji_pager);
            if (toolbarActive && mMeasuredToolbarScroll == null)
                mMeasuredToolbarScroll = findViewById(R.id.access_point_scroll);
            mFooter.setPanelGlassSource(emojiBrowse ? mMeasuredEmojiPager
                    : clipboardSource != null ? clipboardSource
                    : toolbarActive ? mMeasuredToolbarScroll : null, emojiBrowse);
            // All three internal panels expose the same direct ABC return route.
            mFooter.render(showFooter, showFooter && Settings.getValues().mShowsVoiceInputKey,
                    FooterPanelPolicy.returnToAbc(emojiPanel, clipboardPanel, toolbarActive),
                    toolbarActive, FooterKeyContextPolicy.shouldShowDismissKey(
                            Settings.getValues().mInputAttributes.mInputType));
        }
        final View resizeOverlay = findViewById(R.id.keyboard_resize_overlay);
        final int overlayVisibility = resizeOverlay == null ? View.GONE : resizeOverlay.getVisibility();
        if (resizeOverlay != null && overlayVisibility != View.GONE) {
            resizeOverlay.setVisibility(View.GONE);
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        if (resizeOverlay == null || overlayVisibility == View.GONE) {
            return;
        }
        resizeOverlay.setVisibility(overlayVisibility);
        final ViewGroup.LayoutParams params = resizeOverlay.getLayoutParams();
        final int overlayHeight = params != null && params.height > 0
                ? params.height
                : getMeasuredHeight();
        final int overlayWidthSpec = MeasureSpec.makeMeasureSpec(
                Math.max(0, getMeasuredWidth() - getPaddingLeft() - getPaddingRight()),
                MeasureSpec.EXACTLY);
        final int overlayHeightSpec = MeasureSpec.makeMeasureSpec(
                Math.max(1, overlayHeight),
                MeasureSpec.EXACTLY);
        resizeOverlay.measure(overlayWidthSpec, overlayHeightSpec);
    }

    @Override
    protected boolean dispatchHoverEvent(final MotionEvent event) {
        if (AccessibilityUtils.Companion.getInstance().isTouchExplorationEnabled()
                && mMainKeyboardView.isShowingPopupKeysPanel()) {
            // With accessibility mode on, discard hover events while a popup keys keyboard is shown.
            // The {@link PopupKeysKeyboard} receives hover events directly from the platform.
            return true;
        }
        return super.dispatchHoverEvent(event);
    }

    @Override
    public boolean onInterceptTouchEvent(final MotionEvent me) {
        if (KeyboardSwitcher.getInstance().isResizeModeActive()) {
            return false;
        }
        final Rect rect = mInputViewRect;
        getGlobalVisibleRect(rect);
        final int index = me.getActionIndex();
        final int x = (int)me.getX(index) + rect.left;
        final int y = (int)me.getY(index) + rect.top;

        // The touch events that hit the top padding of keyboard should be forwarded to
        // {@link SuggestionStripView}.
        if (mKeyboardTopPaddingForwarder.onInterceptTouchEvent(x, y, me)) {
            mActiveForwarder = mKeyboardTopPaddingForwarder;
            return true;
        }

        // To cancel {@link MoreSuggestionsView}, we should intercept a touch event to
        // {@link MainKeyboardView} and dismiss the {@link MoreSuggestionsView}.
        if (mMoreSuggestionsViewCanceler.onInterceptTouchEvent(x, y, me)) {
            mActiveForwarder = mMoreSuggestionsViewCanceler;
            return true;
        }

        mActiveForwarder = null;
        return false;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(final MotionEvent me) {
        if (mActiveForwarder == null) {
            return super.onTouchEvent(me);
        }

        final Rect rect = mInputViewRect;
        getGlobalVisibleRect(rect);
        final int index = me.getActionIndex();
        final int x = (int)me.getX(index) + rect.left;
        final int y = (int)me.getY(index) + rect.top;
        return mActiveForwarder.onTouchEvent(x, y, me);
    }

    private Unit onNextLayout(View v) {
        refreshBoardFrameBackground();

        // Work around inset application being unreliable
        requestApplyInsets();
        return null;
    }

    public void refreshBoardFrameBackground() {
        if (mBoardFrame == null || Settings.getValues() == null) return;
        Settings.getValues().mColors.setBackground(mBoardFrame, ColorType.MAIN_BACKGROUND);
        mBoardFrame.invalidate();
    }

    /**
     * This class forwards series of {@link MotionEvent}s from <code>SenderView</code> to
     * <code>ReceiverView</code>.
     *
     * @param <SenderView> a {@link View} that may send a {@link MotionEvent} to <ReceiverView>.
     * @param <ReceiverView> a {@link View} that receives forwarded {@link MotionEvent} from
     *     <SenderView>.
     */
    private static abstract class
            MotionEventForwarder<SenderView extends View, ReceiverView extends View> {
        protected final SenderView mSenderView;
        protected final ReceiverView mReceiverView;

        protected final Rect mEventSendingRect = new Rect();
        protected final Rect mEventReceivingRect = new Rect();

        public MotionEventForwarder(final SenderView senderView, final ReceiverView receiverView) {
            mSenderView = senderView;
            mReceiverView = receiverView;
        }

        // Return true if a touch event of global coordinate x, y needs to be forwarded.
        protected abstract boolean needsToForward(final int x, final int y);

        // Translate global x-coordinate to <code>ReceiverView</code> local coordinate.
        protected int translateX(final int x) {
            return x - mEventReceivingRect.left;
        }

        // Translate global y-coordinate to <code>ReceiverView</code> local coordinate.
        protected int translateY(final int y) {
            return y - mEventReceivingRect.top;
        }

        /**
         * Callback when a {@link MotionEvent} is forwarded.
         * @param me the motion event to be forwarded.
         */
        protected void onForwardingEvent(final MotionEvent me) {}

        // Returns true if a {@link MotionEvent} is needed to be forwarded to
        // <code>ReceiverView</code>. Otherwise returns false.
        public boolean onInterceptTouchEvent(final int x, final int y, final MotionEvent me) {
            // Forwards a {link MotionEvent} only if both <code>SenderView</code> and
            // <code>ReceiverView</code> are visible.
            if (mSenderView.getVisibility() != View.VISIBLE ||
                    mReceiverView.getVisibility() != View.VISIBLE || mReceiverView.getHeight() <= 0) {
                return false;
            }
            mSenderView.getGlobalVisibleRect(mEventSendingRect);
            if (!mEventSendingRect.contains(x, y)) {
                return false;
            }

            if (me.getActionMasked() == MotionEvent.ACTION_DOWN) {
                // If the down event happens in the forwarding area, successive
                // {@link MotionEvent}s should be forwarded to <code>ReceiverView</code>.
                return needsToForward(x, y);
            }

            return false;
        }

        // Returns true if a {@link MotionEvent} is forwarded to <code>ReceiverView</code>.
        // Otherwise returns false.
        public boolean onTouchEvent(final int x, final int y, final MotionEvent me) {
            mReceiverView.getGlobalVisibleRect(mEventReceivingRect);
            // Translate global coordinates to <code>ReceiverView</code> local coordinates.
            me.setLocation(translateX(x), translateY(y));
            mReceiverView.dispatchTouchEvent(me);
            onForwardingEvent(me);
            return true;
        }
    }

    /**
     * This class forwards {@link MotionEvent}s happened in the top padding of
     * {@link MainKeyboardView} to {@link SuggestionStripView}.
     */
    private static class KeyboardTopPaddingForwarder
            extends MotionEventForwarder<MainKeyboardView, SuggestionStripView> {
        private int mKeyboardTopPadding;

        public KeyboardTopPaddingForwarder(final MainKeyboardView mainKeyboardView,
                final SuggestionStripView suggestionStripView) {
            super(mainKeyboardView, suggestionStripView);
        }

        public void setKeyboardTopPadding(final int keyboardTopPadding) {
            mKeyboardTopPadding = keyboardTopPadding;
        }

        private boolean isInKeyboardTopPadding(final int y) {
            return y < mEventSendingRect.top + mKeyboardTopPadding;
        }

        @Override
        protected boolean needsToForward(final int x, final int y) {
            // Forwarding an event only when {@link MainKeyboardView} is visible.
            // Because the visibility of {@link MainKeyboardView} is controlled by its parent
            // view in {@link KeyboardSwitcher#setMainKeyboardFrame()}, we should check the
            // visibility of the parent view.
            final View mainKeyboardFrame = (View)mSenderView.getParent();
            return mainKeyboardFrame.getVisibility() == View.VISIBLE && isInKeyboardTopPadding(y);
        }

        @Override
        protected int translateY(final int y) {
            final int translatedY = super.translateY(y);
            if (isInKeyboardTopPadding(y)) {
                // The forwarded event should have coordinates that are inside of the target.
                return Math.min(translatedY, mEventReceivingRect.height() - 1);
            }
            return translatedY;
        }
    }

    /**
     * This class forwards {@link MotionEvent}s happened in the {@link MainKeyboardView} to
     * {@link SuggestionStripView} when the {@link MoreSuggestionsView} is showing.
     * {@link SuggestionStripView} dismisses {@link MoreSuggestionsView} when it receives any event
     * outside of it.
     */
    private static class MoreSuggestionsViewCanceler
            extends MotionEventForwarder<MainKeyboardView, SuggestionStripView> {
        public MoreSuggestionsViewCanceler(final MainKeyboardView mainKeyboardView,
                final SuggestionStripView suggestionStripView) {
            super(mainKeyboardView, suggestionStripView);
        }

        @Override
        protected boolean needsToForward(final int x, final int y) {
            return mReceiverView.isShowingMoreSuggestionPanel() && mEventSendingRect.contains(x, y);
        }

        @Override
        protected void onForwardingEvent(final MotionEvent me) {
            if (me.getActionMasked() == MotionEvent.ACTION_DOWN) {
                mReceiverView.dismissMoreSuggestionsPanel();
            }
        }
    }
}
