// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.annotation.SuppressLint
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.SharedPreferences
import android.graphics.drawable.Drawable
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.SecureAppsPolicy
import helium314.keyboard.latin.settings.SecureAppTemporaryOptOut
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.voice.VoiceGesturePreferences
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.KeyboardTypeface
import helium314.keyboard.keyboard.PanelGlassOverlayView
import helium314.keyboard.keyboard.PanelMaterial
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin


class BoardFooterView(context: Context, attrs: AttributeSet?) : FrameLayout(context, attrs) {
    private val glass = PanelGlassOverlayView(context)
    private var snippetNavigationOwner: Any? = null
    private var snippetNavigation: View? = null
    private var snippetHiddenAccessibility = emptyList<Pair<View,Int>>()
    private var requestedMicVisible = false
    private var requestedGlassSource: View? = null
    private var requestedEmojiGlass = false
    private var privateGestureZone: PrivateFooterGestureView? = null
    private lateinit var ime: LatinIME
    private val emojiButton by lazy(LazyThreadSafetyMode.NONE) { findViewById<ImageButton>(R.id.board_footer_globe) }
    private val microphone by lazy(LazyThreadSafetyMode.NONE) { findViewById<ImageButton>(R.id.board_footer_mic) }
    private val passwordManagerButton by lazy(LazyThreadSafetyMode.NONE) { findViewById<ImageButton>(R.id.board_footer_password_manager) }
    private val micUnderlight by lazy(LazyThreadSafetyMode.NONE) { findViewById<FooterMicUnderlightView>(R.id.board_footer_mic_underlight) }
    private val discardGlyph by lazy(LazyThreadSafetyMode.NONE) { findViewById<FooterMicDiscardMorphView>(R.id.board_footer_discard) }
    private val voiceError by lazy(LazyThreadSafetyMode.NONE) { findViewById<TextView>(R.id.board_footer_voice_error) }
    private val contextAction by lazy(LazyThreadSafetyMode.NONE) { findViewById<TextView>(R.id.board_footer_context_action) }
    private var popup: PopupWindow? = null
    private val targets = ArrayList<View>()
    private var fadedKeys: View? = null
    private var dictationActive = false
    private var dictationProcessing = false
    private var dictationOffline = false
    private var offlineHoldActive = false
    private var holdCancelArmed = false
    private var returnToLetters = false
    private var dismissInsteadOfEmoji = false
    private var renderedPrimaryIconMode: Int? = null
    private var toolbarNavigationActive = false
    private var renderedVoiceInk: Int? = null
    private var renderedVoiceDark: Boolean? = null
    private var renderedVoiceHarmony:Boolean?=null
    private var rightFooterAccessibilityMode: Boolean? = null
    private var footerPrimaryActionId: Int? = null
    private var footerVoiceActionId: Int? = null
    private var cachedPasswordManagerIntent: android.content.Intent? = null
    private var passwordIntentCheckedAt = 0L
    private val privateEmojiIcon = FooterIncognitoEmojiDrawable(context)
    private var lastSyncedPrivacy: Boolean? = null
    private var micDenialAnimator: ValueAnimator? = null
    private var protectedMicTouch = false
    private var protectedMicHeld = false
    private var protectedMicCancelled = false
    private var protectedMicDownX = 0f
    private var protectedMicDownY = 0f
    private var trackpadVisualMode = false
    private var trackpadRequested = false
    private var confirmationRequested = false
    private val protectedMicHold = Runnable {
        if (protectedMicTouch && isMicProtected() && micActionAvailable()) {
            protectedMicHeld = true
            microphone.isPressed = false
            showProtectedMicDenial()
        }
    }
    private var micPulse: ValueAnimator? = null
    private var voiceEffectVisible=false
    private var voiceVisualMeter: VoiceVisualMeter? = null
    private var smoothedVoice=0f
    private var voiceFrameTime=0L
    private var voiceCountdown: VoiceCountdownPolicy.Warning? = null
    private var lastGlassVoiceLevel=0f
    private var lastGlassVoiceFrame=0L
    private var lastGlassVoiceProcessing=false
    private var opticalEmojiColor=0
    private var opticalEmojiAmount=0f
    private var lastOpticalInk=0
    fun setOpticalEmojiInk(color:Int,amount:Float) {
        opticalEmojiColor=color; opticalEmojiAmount=amount.coerceIn(0f,.12f)
        val values=Settings.getValues() ?: return
        val base=values.mColors.get(ColorType.KEY_ICON)
        val ink=if(values.mIncognitoModeEnabled) base else ColorUtils.blendARGB(base,color,opticalEmojiAmount)
        if(ink==lastOpticalInk)return
        lastOpticalInk=ink
        privateEmojiIcon.setThemeInk(ink)
        if((returnToLetters || dismissInsteadOfEmoji) && !values.mIncognitoModeEnabled)
            emojiButton.imageTintList=ColorStateList.valueOf(ink)
    }
    fun installVoiceMeter(meter: VoiceVisualMeter) { voiceVisualMeter=meter; smoothedVoice=0f; voiceFrameTime=0L }
    private fun presentVoiceLight(level:Float) {
        val lighting=(parent as? RoundedKeyboardFrameView)?.glassLighting ?: return
        val now=android.os.SystemClock.uptimeMillis()
        val transition=lastGlassVoiceProcessing!=dictationProcessing ||
            (lastGlassVoiceLevel==0f)!=(level==0f)
        // The mic itself follows every rendered frame. Glass bleed invalidates
        // the keyboard keys, so recording-only updates are capped at 25 Hz
        // and insignificant changes are skipped. Preserve the full processing
        // envelope and clear synchronously on a terminal event.
        if(dictationActive && dictationOffline && level>0f && !transition &&
            (now-lastGlassVoiceFrame<40L || abs(level-lastGlassVoiceLevel)<.035f))return
        lastGlassVoiceLevel=level
        lastGlassVoiceFrame=now
        lastGlassVoiceProcessing=dictationProcessing
        lighting.voiceFrame(level,dictationProcessing)
    }
    private fun rubyInk(dark:Boolean)=RubyVoicePalette.ink(dark,GlassLightingOptions.current(context).harmony,Settings.getValues().mColors.ogFrostKeyAccent)
    private var privateGestureDeadline = 0L
    private var footerRenderedHidden = false
    private var footerInk: Int? = null
    private var footerTint: ColorStateList? = null
    private var micDiscardAnimator: ValueAnimator? = null
    private var micDiscardRestartTouchArmed = false
    private var pulsingMicIcon: FooterMicPulseDrawable? = null
    private var idleMicBackground: Drawable? = null
    private var cancelDictationActionId: Int? = null
    private val clearVoiceError = Runnable { clearDictationError() }
    private val clearMicDiscardRunnable = Runnable { clearMicDiscardFeedback() }
    private val clearContextActionRunnable = Runnable { clearContextAction() }
    private var contextActionOwner: Any? = null
    private var contextActionCallback: (() -> Unit)? = null
    private var selected = -1
    private var tracking = false
    private var downX = 0f
    private var downY = 0f
    private var emojiDownTime = 0L
    private var emojiIncognitoHoldArmed = false
    private var emojiIncognitoHoldConsumed = false
    private val screenLocation = IntArray(2)
    private val openShortcuts = Runnable { if (tracking && isShown) showShortcutArc() }
    private val toggleIncognitoOnLongHold = Runnable {
        val heldFor = android.os.SystemClock.uptimeMillis() - emojiDownTime
        if (FooterEmojiHoldPolicy.shouldToggleIncognito(
                tracking, emojiIncognitoHoldArmed, heldFor)) {
            emojiIncognitoHoldConsumed = true
            tracking = false
            removeCallbacks(openShortcuts)
            dismissShortcutArc()
            emojiButton.isPressed = false
            toggleFooterIncognito()
        }
    }
    private val privacyListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == Settings.PREF_ALWAYS_INCOGNITO_MODE || key == Settings.PREF_SECURE_APPS) {
            post {
                if (ViewCompat.isAttachedToWindow(this)) {
                    syncEmojiPrivacy(animate = true)
                    refreshPrivateGestureAvailability()
                    requestLayout()
                }
            }
        } else if (key == PrivateGestureSession.PREF_ENABLED || key == VaultGestureStore.PREF_ENABLED || key == VaultGestureStore.PREF_FAILURES) {
            post { refreshPrivateGestureAvailability() }
        }
    }
    /** Instant single tap is the default; legacy double-tap switching is opt-in. */
    private var micDoubleTapSwitch = false
    private val micGestureListener = object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onSingleTapUp(e: MotionEvent): Boolean {
                if (FooterMicTapPolicy.dispatchSingleTap(micDoubleTapSwitch, confirmed = false) &&
                    micActionAvailable()) microphone.performClick()
                return true
            }

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (!FooterMicTapPolicy.dispatchSingleTap(micDoubleTapSwitch, confirmed = true) ||
                    !micActionAvailable()) return false
                microphone.performClick()
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean = true

            override fun onLongPress(e: MotionEvent) {
                if (!micActionAvailable() || dictationActive || dictationProcessing ||
                    !VoiceGesturePreferences.isHoldToTalkEnabled(context) || isMicProtected()) return
                offlineHoldActive = true
                microphone.isPressed = true
                feedback(microphone)
                ime.startBoardOfflineDictation(true)
            }

            override fun onDoubleTapEvent(e: MotionEvent): Boolean {
                // Wait for the second UP; a dragged/cancelled second touch must not switch IMEs.
                if (e.actionMasked == MotionEvent.ACTION_UP && micActionAvailable()) {
                    microphone.isPressed = false
                    feedback(microphone)
                    ime.switchBoardInputMethod()
                }
                return true
            }
        }
    private val micGestureDetector = GestureDetector(context, micGestureListener).apply {
        // GestureDetector automatically installs a double-tap listener for SimpleOnGestureListener.
        // Explicitly clear it so default single taps are dispatched on UP, not after a timeout.
        setOnDoubleTapListener(null)
    }

    private fun micActionAvailable(): Boolean = snippetNavigationOwner == null && this::ime.isInitialized &&
        microphone.visibility == VISIBLE && microphone.isShown &&
        ViewCompat.isAttachedToWindow(microphone)

    private fun isMicProtected(): Boolean = this::ime.isInitialized &&
        Settings.getValues().mIncognitoModeEnabled

    private fun isMicTouchExplorationEnabled(): Boolean =
        (context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager)
            ?.isTouchExplorationEnabled == true

    private fun cancelMicGesture() {
        offlineHoldActive = false
        removeCallbacks(protectedMicHold)
        protectedMicTouch = false
        protectedMicHeld = false
        protectedMicCancelled = false
        // GestureDetector owns a delayed single-tap confirmation. Cancel it on
        // keyboard exit so an old tap cannot start Dictate in the next editor.
        val event = MotionEvent.obtain(0L, android.os.SystemClock.uptimeMillis(),
            MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
        micGestureDetector.onTouchEvent(event)
        event.recycle()
        microphone.isPressed = false
    }

    private fun cancelEmojiGesture() {
        removeCallbacks(openShortcuts)
        removeCallbacks(toggleIncognitoOnLongHold)
        tracking = false
        emojiIncognitoHoldArmed = false
        emojiIncognitoHoldConsumed = false
        emojiButton.isPressed = false
    }

    private fun toggleFooterIncognito() {
        // Protected/password fields force private behavior regardless of the
        // user's preference; never imply that a hold disabled it there.
        val inputAttributes = Settings.getValues().mInputAttributes
        val secureApp = SecureAppsPolicy.isSecure(context.prefs(),
            inputAttributes.mTargetApplicationPackageName)
        val globallyPrivate = context.prefs().getBoolean(Settings.PREF_ALWAYS_INCOGNITO_MODE,
            Defaults.PREF_ALWAYS_INCOGNITO_MODE)
        if (inputAttributes.mNoLearning || inputAttributes.mIsPasswordField) {
            emojiButton.announceForAccessibility(resources.getString(R.string.board_incognito_forced))
            return
        }
        if (secureApp && SecureAppTemporaryOptOut.applies(inputAttributes.mTargetApplicationPackageName)) {
            ime.resumeSecureAppIncognito()
            return
        }
        if (secureApp && !globallyPrivate) {
            ime.requestSecureAppIncognitoOffConfirmation()
            return
        }
        if (secureApp) {
            emojiButton.announceForAccessibility(resources.getString(R.string.board_incognito_forced))
            return
        }
        val next = !context.prefs().getBoolean(Settings.PREF_ALWAYS_INCOGNITO_MODE,
            Defaults.PREF_ALWAYS_INCOGNITO_MODE)
        // Use the established Settings code path so all user-history, swipe,
        // Emoji and clipboard guards receive the updated effective mode.
        ime.clearPendingPrivateLearning()
        Settings.getInstance().toggleAlwaysIncognitoMode()
        if (next) ime.clipboardHistoryManager.clearRecoveredTranscripts()
        if (next) ime.cancelBoardDictation()
        // Three tiny ticks, never the ordinary fourth key-press tick or sound.
        AudioAndHapticFeedbackManager.getInstance().performPrivacyModeConfirmation()
        syncEmojiPrivacy(animate = true)
        emojiButton.announceForAccessibility(resources.getString(
            if (next) R.string.board_incognito_on else R.string.board_incognito_off))
    }

    fun refreshPrivacyState() = syncEmojiPrivacy(animate = true)

    fun vaultGestureEligible(): Boolean = snippetNavigationOwner == null && isShown && this::ime.isInitialized &&
        context.prefs().getBoolean(VaultGestureStore.PREF_ENABLED, false) &&
        !returnToLetters && !dictationActive && !dictationProcessing && !toolbarNavigationActive &&
        !trackpadRequested && !confirmationRequested && contextActionOwner == null &&
        !isMicTouchExplorationEnabled() && !KeyboardSwitcher.getInstance().isResizeModeActive() && ime.isVaultPasswordTarget()

    /** Only the invisible center of the physical footer can claim a new stroke. */
    fun canStartVaultGesture(rawX: Float, rawY: Float): Boolean {
        if (!isShown || width <= 0 || height <= 0) return false
        getLocationOnScreen(vaultFooterLocation)
        val x = rawX - vaultFooterLocation[0]
        val y = rawY - vaultFooterLocation[1]
        return VaultStrokeCapture.inStartRegion(x, y, width, height, VaultStrokeCapture.safeCenterWidth(width, resources.displayMetrics.density), height) && vaultGestureEligible()
    }

    private val vaultFooterLocation = IntArray(2)
    fun submitVaultGesture(trace: FloatArray) {
        if (vaultGestureEligible()) ime.insertVaultGesture(trace) { vaultGestureEligible() }
    }

    fun refreshPrivateGestureAvailability() {
        val zone = privateGestureZone ?: return
        if (snippetNavigationOwner != null || !this::ime.isInitialized || !isAttachedToWindow || !isShown || windowVisibility != VISIBLE) {
            clearPrivateGestureDeadline(zone)
            return
        }
        val values = Settings.getValues()
        if (values == null) {
            clearPrivateGestureDeadline(zone)
            return
        }
        val attrs = values.mInputAttributes
        val secure = SecureAppsPolicy.isSecure(context.prefs(), attrs.mTargetApplicationPackageName)
        val deadline = PrivateGestureSession.activeDeadlineMs()
        val enabled = context.prefs().getBoolean(PrivateGestureSession.PREF_ENABLED, false)
            && attrs.mIsGeneralTextInput && !attrs.mNoLearning && !attrs.mIsPasswordField
            && !values.mIncognitoModeEnabled && !secure
            && !dictationActive && !dictationProcessing && !toolbarNavigationActive
            && !isMicTouchExplorationEnabled()
            && deadline > 0
        if (!enabled) {
            clearPrivateGestureDeadline(zone)
            return
        }
        zone.setCaptureEnabled(true)
        if (FooterRenderWorkPolicy.needsDeadlinePost(privateGestureDeadline, deadline)) {
            zone.removeCallbacks(expirePrivateGestureZone)
            privateGestureDeadline = deadline
            zone.postDelayed(expirePrivateGestureZone,
                (deadline - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L))
        }
    }

    private fun clearPrivateGestureDeadline(zone: PrivateFooterGestureView) {
        zone.setCaptureEnabled(false)
        if (privateGestureDeadline != 0L) zone.removeCallbacks(expirePrivateGestureZone)
        privateGestureDeadline = 0L
    }

    private val expirePrivateGestureZone = Runnable {
        privateGestureDeadline = 0L
        refreshPrivateGestureAvailability()
    }

    private fun syncEmojiPrivacy(animate: Boolean) {
        val privateMode = Settings.getValues().mIncognitoModeEnabled
        if (lastSyncedPrivacy != null && lastSyncedPrivacy != privateMode) {
            // Flush delayed normal-mic double-tap callbacks before a privacy switch.
            cancelMicGesture()
            if (!privateMode) stopProtectedMicDenial()
        }
        lastSyncedPrivacy = privateMode
        val baseInk=Settings.getValues().mColors.get(ColorType.KEY_ICON)
        val ambientInk=if(privateMode)baseInk else ColorUtils.blendARGB(baseInk,opticalEmojiColor,opticalEmojiAmount)
        privateEmojiIcon.setThemeInk(ambientInk)
        lastOpticalInk=ambientInk
        if (returnToLetters) {
            // ABC replaces the actual smile drawable while browsing Emoji.
            // A danger-red tint leaves privacy unmistakable in this panel,
            // including with animations disabled or while Search is active.
            val tint = ColorStateList.valueOf(
                if (privateMode) FooterPrivacyPalette.DANGER_RED
                else ambientInk)
            if (emojiButton.imageTintList != tint) emojiButton.imageTintList = tint
        }
        // Incognito can change while Emoji is open, when the footer currently
        // displays ABC. The same drawable survives the panel return, so its
        // clock must run regardless of which footer icon is temporarily visible.
        privateEmojiIcon.setIncognito(privateMode, animated =
            FooterIncognitoMotion.shouldAnimatePrivacyChange(animate, isShown))
        if (dismissInsteadOfEmoji && !returnToLetters) {
            val description = resources.getString(R.string.board_dismiss_keyboard)
            if (emojiButton.contentDescription != description) emojiButton.contentDescription = description
            val tint = ColorStateList.valueOf(baseInk)
            if (emojiButton.imageTintList != tint) emojiButton.imageTintList = tint
        } else if (!returnToLetters) {
            val description = resources.getString(
                if (privateMode) R.string.board_emoji_private_desc else R.string.board_emoji_normal_desc)
            if (emojiButton.contentDescription != description) emojiButton.contentDescription = description
        }
        val stateDescription = resources.getString(
            if (privateMode) R.string.board_incognito_on else R.string.board_incognito_off)
        if (ViewCompat.getStateDescription(emojiButton) != stateDescription)
            ViewCompat.setStateDescription(emojiButton, stateDescription)
    }

    /**
     * Genuine iOS-profile trackpad mode: the entire 48dp hitboxes stay laid
     * out, while Emoji exits left and the mic/shield exits right together.
     * Reversing during entry continues from the current rendered translation.
     */
    fun setTrackpadMode(active: Boolean) {
        trackpadRequested = active
        refreshPrivateGestureAvailability()
        updateTrackpadAndConfirmationVisuals()
    }

    /** Privacy/destructive rail hides footer legends even outside the iOS theme. */
    fun setConfirmationMode(active: Boolean) {
        confirmationRequested = active
        refreshPrivateGestureAvailability()
        updateTrackpadAndConfirmationVisuals()
    }

    private fun updateTrackpadAndConfirmationVisuals() {
        val desired = confirmationRequested ||
            (trackpadRequested && KeyboardMotionSpec.isIos27(context))
        if (trackpadVisualMode == desired) return
        trackpadVisualMode = desired
        if (desired) {
            cancelEmojiGesture()
            dismissShortcutArc()
            clearMicDiscardFeedback()
        }
        emojiButton.isEnabled = !desired
        microphone.isEnabled = !desired
        passwordManagerButton.isEnabled = !desired
        val slide = dp(if (confirmationRequested) 64 else 18).toFloat()
        val smooth = KeyboardMotionSpec.easing(context)
        val duration = if (desired) KeyboardMotionSpec.TRACKPAD_FOOTER_EXIT_MS
            else KeyboardMotionSpec.TRACKPAD_FOOTER_RETURN_MS
        val controls = arrayOf(emojiButton, microphone, micUnderlight, passwordManagerButton)
        controls.forEachIndexed { index, view ->
            val target = if (!desired) 0f else if (index == 0) -slide else slide
            view.animate().cancel()
            if (!KeyboardMotionSpec.decorativeMotion(context) || !isShown) {
                view.translationX = target
                view.alpha = if (desired) 0f else 1f
            } else {
                val animation = view.animate().translationX(target)
                    .alpha(if (desired) 0f else 1f).setDuration(duration)
                if (smooth != null) animation.setInterpolator(smooth)
                animation.start()
            }
        }
    }

    private fun resetTrackpadVisuals() {
        trackpadVisualMode = false
        arrayOf(emojiButton, microphone, micUnderlight, passwordManagerButton).forEach { view ->
            view.animate().cancel()
            view.translationX = 0f
            view.alpha = 1f
        }
        emojiButton.isEnabled = true
        microphone.isEnabled = true
        passwordManagerButton.isEnabled = true
        // The effect layer is intentionally disabled/noninteractive in XML.
        micUnderlight.isEnabled = false
    }

    /** A silent, non-recording rejection: the emoji glances down and flashes red. */
    private fun showProtectedMicDenial() {
        AudioAndHapticFeedbackManager.getInstance().performPrivacyMicDenial()
        val previous = micDenialAnimator
        micDenialAnimator = null
        previous?.cancel()
        privateEmojiIcon.setDenialFraction(0f)
        emojiButton.scaleX = 1f
        emojiButton.scaleY = 1f
        if (!KeyboardMotionSpec.enabled() || returnToLetters || !emojiButton.isShown) return
        micDenialAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            // Exactly the duration of the rejection haptic waveform.
            duration = AudioAndHapticFeedbackManager.PRIVACY_MIC_DENIAL_MILLIS
            interpolator = LinearInterpolator()
            addUpdateListener {
                val pulse = sin(Math.PI * (it.animatedValue as Float)).toFloat().coerceAtLeast(0f)
                privateEmojiIcon.setDenialFraction(pulse)
                emojiButton.scaleX = 1f + .075f * pulse
                emojiButton.scaleY = 1f + .075f * pulse
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (micDenialAnimator === animation) {
                        micDenialAnimator = null
                        privateEmojiIcon.setDenialFraction(0f)
                        emojiButton.scaleX = 1f
                        emojiButton.scaleY = 1f
                    }
                }
            })
            start()
        }
    }

    private fun stopProtectedMicDenial() {
        val old = micDenialAnimator
        micDenialAnimator = null
        old?.cancel()
        privateEmojiIcon.setDenialFraction(0f)
        emojiButton.scaleX = 1f
        emojiButton.scaleY = 1f
    }
    private val shortcuts = listOf(
        Shortcut(R.string.clipboard, R.drawable.ic_brr_clipboard, FooterShortcutPolicy.Action.CLIPBOARD),
        Shortcut(R.string.board_toolbar, R.drawable.ic_board_toolbar, FooterShortcutPolicy.Action.TOOLBAR),
    )

    private data class Shortcut(val label: Int, val icon: Int, val action: FooterShortcutPolicy.Action)

    override fun onFinishInflate() {
        super.onFinishInflate()
        // Backdrop underlays the *existing* footer buttons; they never blur.
        addView(glass, 0, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        glass.visibility = GONE
        val privateZone = PrivateFooterGestureView(context)
        privateGestureZone = privateZone
        privateZone.onCircle = {
            if (this::ime.isInitialized && ime.insertArmedPrivateGestureSecret()) {
                AudioAndHapticFeedbackManager.getInstance().performImportantActionConfirmation()
                refreshPrivateGestureAvailability()
            }
        }
        addView(privateZone, 1, LayoutParams(dp(112), LayoutParams.MATCH_PARENT, Gravity.CENTER))
        // Emoji, ABC and the mic keep their original unframed touch surfaces.
        // Recording/processing illuminate only the exact mic silhouette below.
        idleMicBackground = microphone.background
        emojiButton.setImageDrawable(privateEmojiIcon)
        microphone.drawable?.let { original ->
            pulsingMicIcon = FooterMicPulseDrawable(original.mutate()).also {
                microphone.setImageDrawable(it)
            }
        }
        privateEmojiIcon.setFrameListener { pose -> pulsingMicIcon?.setPrivacyAccent(pose.shield) }
    }

    fun setPanelGlassSource(source: View?, emojiSource: Boolean = false) {
        requestedGlassSource = source
        requestedEmojiGlass = emojiSource
        if (snippetNavigationOwner != null) return
        applyPanelGlassSource(source,emojiSource)
    }
    private fun applyPanelGlassSource(source: View?, emojiSource: Boolean) {
        glass.visibility = if (source == null) GONE else VISIBLE
        if (source != null) {
            PanelMaterial.apply(context, Settings.getValues().mColors, null, glass, source)
        } else {
            glass.configure(null, PanelGlassOverlayView.Edge.BOTTOM, Color.TRANSPARENT)
        }
        // Both bounded glass surfaces sample the same pager with the same tone.
        glass.setEmojiContentTone(source != null && emojiSource && context.prefs().getBoolean(
            Settings.PREF_EMOJI_GLASS_TONE, Defaults.PREF_EMOJI_GLASS_TONE),
            KeyboardTheme.isDarkThemeActive(context))
    }

    /** Normal Emoji and Clipboard Browse may share the bounded lower underlay. */
    internal fun lowerGlassForSharedFrame(): PanelGlassOverlayView? =
        glass.takeIf { snippetNavigationOwner == null &&
            (requestedEmojiGlass || requestedGlassSource?.id == R.id.clipboard_list) &&
            requestedGlassSource != null && it.visibility == VISIBLE }

    /** The expanded workspace borrows the real footer without mutating its normal controls. */
    fun setSnippetNavigation(owner: Any, controls: View) {
        if (snippetNavigationOwner !== owner) {
            clearSnippetNavigation()
            snippetNavigationOwner = owner
            snippetHiddenAccessibility = (0 until childCount).map { getChildAt(it) }.map { it to it.importantForAccessibility }
            snippetHiddenAccessibility.forEach { (view,_) -> view.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS }
            cancelMicGesture(); cancelEmojiGesture(); dismissShortcutArc()
            microphone.visibility = INVISIBLE
            applyPanelGlassSource(null,false)
            refreshPrivateGestureAvailability(); reconcileMicPulse()
            (parent as? RoundedKeyboardFrameView)?.glassLighting?.requestGeometry()
        }
        snippetNavigation?.let { removeView(it) }
        snippetNavigation = controls
        controls.isClickable = true
        // The old controls are not drawn but remain in the hierarchy. Give the
        // active navigation layer exclusive front-most hit testing as well.
        controls.translationZ = (0 until childCount).maxOfOrNull { getChildAt(it).z }?.plus(1f) ?: 1f
        addView(controls,LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.MATCH_PARENT))
        controls.bringToFront(); invalidate()
    }
    fun clearSnippetNavigation(owner: Any? = null) {
        if (snippetNavigationOwner == null || (owner != null && owner !== snippetNavigationOwner)) return
        snippetNavigationOwner = null
        snippetNavigation?.let { removeView(it) }; snippetNavigation = null
        snippetHiddenAccessibility.forEach { (view,previous) -> view.importantForAccessibility = previous }
        snippetHiddenAccessibility = emptyList()
        microphone.visibility = if(requestedMicVisible) VISIBLE else INVISIBLE
        applyPanelGlassSource(requestedGlassSource,requestedEmojiGlass)
        refreshPrivateGestureAvailability(); reconcileMicPulse(); invalidate()
        (parent as? RoundedKeyboardFrameView)?.glassLighting?.requestGeometry()
    }
    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        if (snippetNavigationOwner != null && child !== snippetNavigation) return false
        return super.drawChild(canvas,child,drawingTime)
    }

    /** The source may move child views without changing its own scrollX/Y. */
    fun invalidatePanelGlass() {
        if (glass.visibility == VISIBLE) glass.invalidateSource()
    }

    @SuppressLint("ClickableViewAccessibility")
    fun bind(owner: LatinIME) {
        if (this::ime.isInitialized && ime === owner) return
        ime = owner
        refreshPrivateGestureAvailability()
        emojiButton.setOnClickListener {
            feedback(it)
            if (dismissInsteadOfEmoji && !returnToLetters) {
                ime.requestHideSelf(0)
            } else if (returnToLetters) {
                // Search uses the same alphabet View for PRIVATE query editing;
                // the footer ABC means leave the entire panel, not change its
                // internal keyboard layout. Collapse first to avoid a hard cut.
                if (!KeyboardSwitcher.getInstance().collapsePanelSearchForFooterAlphabet(
                        Runnable { send(KeyCode.ALPHA) })) {
                    send(KeyCode.ALPHA)
                }
            } else {
                send(KeyCode.EMOJI)
            }
        }
        // This footer control is not a virtual keyboard key; dispatch it directly to the
        // IME instead of sending -233 through key-coordinate/meta-state decoding.
        microphone.setOnClickListener {
            if (snippetNavigationOwner != null) return@setOnClickListener
            if (toolbarNavigationActive) {
                feedback(it)
                openToolbarSettings()
                return@setOnClickListener
            }
            // A direct/accessibility click during discard has the same immediate
            // restart semantics as a physical tap, without waiting for the morph.
            if (discardGlyph.visibility == VISIBLE) clearMicDiscardFeedback()
            feedback(it)
            ime.toggleBoardOfflineDictation()
        }
        // TalkBack's explicit long-click bypasses the raw touch detector.
        microphone.setOnLongClickListener {
            if (isMicProtected()) {
                showProtectedMicDenial()
                true
            } else false
        }
        passwordManagerButton.setOnClickListener {
            if (!Settings.getValues().mInputAttributes.mIsPasswordField) return@setOnClickListener
            cachedPasswordManagerIntent?.let { target ->
                if (PasswordManagerAction.open(context, target)) feedback(it)
            }
        }
        // Touch-exploration double-taps activate an accessibility click, not the
        // IME-switch gesture. The dedicated accessibility switch action stays below.
        microphone.setOnTouchListener { view, event ->
            if (toolbarNavigationActive) return@setOnTouchListener false
            if (isMicTouchExplorationEnabled()) return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> view.isPressed = true
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL,
                MotionEvent.ACTION_POINTER_DOWN -> view.isPressed = false
            }
            // Cancellation is a visual event, not an input lock. Interrupt its
            // animation on DOWN, then start a fresh recording on a valid UP.
            // A dragged-away or cancelled gesture must never start the mic.
            if (event.actionMasked == MotionEvent.ACTION_DOWN &&
                discardGlyph.visibility == VISIBLE) {
                clearMicDiscardFeedback()
                // A held protected mic must still deny even during a discard morph.
                micDiscardRestartTouchArmed = !isMicProtected()
            }
            if (micDiscardRestartTouchArmed) {
                when (event.actionMasked) {
                    MotionEvent.ACTION_UP -> {
                        micDiscardRestartTouchArmed = false
                        if (micActionAvailable() && event.x >= 0f && event.x < view.width &&
                            event.y >= 0f && event.y < view.height) view.performClick()
                    }
                    MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN ->
                        micDiscardRestartTouchArmed = false
                }
                return@setOnTouchListener true
            }
            // Private mic taps still use RAM-only offline transcription. No long
            // hold or double tap can launch recording or switch input methods.
            // The protected path must run BEFORE the active/processing fast-tap
            // branch, otherwise a long hold during recording would stop it.
            if (protectedMicTouch ||
                (event.actionMasked == MotionEvent.ACTION_DOWN && isMicProtected())) {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        protectedMicTouch = true
                        protectedMicHeld = false
                        protectedMicCancelled = false
                        protectedMicDownX = event.x
                        protectedMicDownY = event.y
                        postDelayed(protectedMicHold,
                            ViewConfiguration.getLongPressTimeout().toLong())
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
                        if (abs(event.x - protectedMicDownX) > slop ||
                            abs(event.y - protectedMicDownY) > slop) {
                            protectedMicCancelled = true
                            removeCallbacks(protectedMicHold)
                            view.isPressed = false
                        }
                    }
                    MotionEvent.ACTION_UP -> {
                        removeCallbacks(protectedMicHold)
                        if (!protectedMicHeld && !protectedMicCancelled && micActionAvailable() &&
                            event.x >= 0f && event.x < view.width &&
                            event.y >= 0f && event.y < view.height) view.performClick()
                        protectedMicTouch = false
                        protectedMicHeld = false
                        protectedMicCancelled = false
                    }
                    MotionEvent.ACTION_POINTER_DOWN -> {
                        removeCallbacks(protectedMicHold)
                        protectedMicCancelled = true
                        view.isPressed = false
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        removeCallbacks(protectedMicHold)
                        protectedMicTouch = false
                        protectedMicHeld = false
                        protectedMicCancelled = false
                        view.isPressed = false
                    }
                }
                return@setOnTouchListener true
            }
            // A held mic ends on release; a single tap toggles the SAME private engine.
            // Neither gesture may bind to brrSpeak or accidentally switch keyboards.
            if (offlineHoldActive) {
                when (event.actionMasked) {
                    MotionEvent.ACTION_MOVE -> updateHoldCancelTarget(event)
                    MotionEvent.ACTION_UP -> {
                        offlineHoldActive = false
                        val cancel = holdCancelArmed
                        resetHoldCancelTarget()
                        if (cancel) ime.cancelBoardOfflineDictation()
                        else ime.stopBoardOfflineDictation()
                    }
                    MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                        offlineHoldActive = false
                        resetHoldCancelTarget()
                        // Android gesture interruption is not explicit consent to discard speech.
                        ime.stopBoardOfflineDictation()
                    }
                }
                return@setOnTouchListener true
            }
            // Starting, recording and decoding are immediate Stop targets; discard is separate.
            if (FooterMicTapPolicy.isImmediate(dictationActive || cancelDictationActionId != null, dictationProcessing)) {
                if (event.actionMasked == MotionEvent.ACTION_UP && micActionAvailable()) {
                    view.performClick()
                }
                return@setOnTouchListener true
            }
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                val legacy = VoiceGesturePreferences.isMicDoubleTapSwitchEnabled(context)
                if (legacy != micDoubleTapSwitch) {
                    cancelMicGesture()
                    micDoubleTapSwitch = legacy
                    micGestureDetector.setOnDoubleTapListener(if (legacy) micGestureListener else null)
                    view.isPressed = true
                }
            }
            micGestureDetector.onTouchEvent(event)
            true
        }
        syncRightFooterAccessibilityActions()
        ViewCompat.addAccessibilityAction(emojiButton, resources.getString(R.string.board_system_keyboard_picker)) { _, _ ->
            ime.showInputPickerDialog()
            true
        }
        ViewCompat.addAccessibilityAction(emojiButton, resources.getString(R.string.board_toggle_incognito)) { _, _ ->
            toggleFooterIncognito()
            true
        }
        // Expose shortcuts and privacy control directly for touch exploration.
        shortcuts.forEach { shortcut ->
            ViewCompat.addAccessibilityAction(emojiButton, resources.getString(shortcut.label)) { _, _ ->
                performShortcut(shortcut.action)
                true
            }
        }
        emojiButton.setOnTouchListener { view, event ->
            if (isMicTouchExplorationEnabled()) return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    cancelEmojiGesture()
                    tracking = true
                    emojiDownTime = android.os.SystemClock.uptimeMillis()
                    emojiIncognitoHoldArmed = true
                    downX = event.rawX
                    downY = event.rawY
                    view.isPressed = true
                    postDelayed(openShortcuts, ViewConfiguration.getLongPressTimeout().toLong())
                    postDelayed(toggleIncognitoOnLongHold,
                        FooterEmojiHoldPolicy.INCOGNITO_HOLD_MS)
                }
                MotionEvent.ACTION_MOVE -> {
                    val stillOnEmojiKey = event.x >= 0f && event.x < view.width &&
                        event.y >= 0f && event.y < view.height
                    if (!stillOnEmojiKey) {
                        emojiIncognitoHoldArmed = false
                        removeCallbacks(toggleIncognitoOnLongHold)
                    }
                    if (popup != null) updateSelection(event.rawX, event.rawY)
                    else if (abs(event.rawX - downX) > ViewConfiguration.get(context).scaledTouchSlop ||
                        abs(event.rawY - downY) > ViewConfiguration.get(context).scaledTouchSlop) {
                        tracking = false
                        emojiIncognitoHoldArmed = false
                        removeCallbacks(openShortcuts)
                        removeCallbacks(toggleIncognitoOnLongHold)
                        view.isPressed = false
                    }
                }
                MotionEvent.ACTION_UP -> {
                    val heldFor = android.os.SystemClock.uptimeMillis() - emojiDownTime
                    val toggleOnRelease = !emojiIncognitoHoldConsumed &&
                        FooterEmojiHoldPolicy.shouldToggleIncognito(
                            tracking, emojiIncognitoHoldArmed, heldFor)
                    if (emojiIncognitoHoldConsumed || toggleOnRelease) {
                        cancelEmojiGesture()
                        dismissShortcutArc()
                        if (toggleOnRelease) toggleFooterIncognito()
                        return@setOnTouchListener true
                    }
                    val hadPopup = popup != null
                    if (hadPopup) updateSelection(event.rawX, event.rawY)
                    val actionToPerform = shortcuts.getOrNull(selected)?.action
                    val tap = tracking && !hadPopup &&
                        event.x >= 0f && event.x < view.width &&
                        event.y >= 0f && event.y < view.height
                    dismissShortcutArc()
                    cancelEmojiGesture()
                    if (actionToPerform != null) {
                        performShortcut(actionToPerform)
                    } else if (tap && view.isShown && ViewCompat.isAttachedToWindow(view)) {
                        view.performClick()
                    }
                }
                MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                    cancelEmojiGesture()
                    dismissShortcutArc()
                }
            }
            true
        }
    }

    private fun updateHoldCancelTarget(event: MotionEvent) {
        val status = voiceError
        val location = IntArray(2)
        status.getLocationOnScreen(location)
        val over = status.visibility == VISIBLE &&
            event.rawX >= location[0] && event.rawX <= location[0] + status.width &&
            event.rawY >= location[1] && event.rawY <= location[1] + status.height
        if (over == holdCancelArmed) return
        holdCancelArmed = over
        if (over) {
            status.text = "🗑  ${resources.getString(R.string.board_voice_cancel)}"
            status.scaleX = 1.08f
            status.scaleY = 1.08f
            status.setTextColor(Color.WHITE)
            val micLocation = IntArray(2)
            microphone.getLocationOnScreen(micLocation)
            val dx = location[0] + status.width / 2f - (micLocation[0] + microphone.width / 2f)
            val dy = location[1] + status.height / 2f - (micLocation[1] + microphone.height / 2f)
            microphone.animate().translationX(dx).translationY(dy)
                .scaleX(.18f).scaleY(.18f).alpha(.18f).setDuration(160L).start()
            // This is a deliberate, destructive discard confirmation. Route it
            // through the keyboard policy so the user's important-haptics-in-DND
            // setting applies consistently on devices that suppress view haptics.
            AudioAndHapticFeedbackManager.getInstance().performImportantActionConfirmation()
        } else resetHoldCancelTarget()
    }

    private fun resetHoldCancelTarget() {
        holdCancelArmed = false
        voiceError.scaleX = 1f
        voiceError.scaleY = 1f
        if (voiceError.visibility == VISIBLE && dictationActive) {
            renderVoiceCountdown()
        }
        microphone.animate().cancel()
        microphone.translationX = 0f
        microphone.translationY = 0f
        microphone.scaleX = 1f
        microphone.scaleY = 1f
        microphone.alpha = 1f
        microphone.imageAlpha = 255
    }

    fun render(show: Boolean, showMicrophone: Boolean, returnToAbc: Boolean,
        toolbarActive: Boolean = false, dismissInsteadOfEmoji: Boolean = false) {
        val wasReturningToLetters = returnToLetters
        val wasDismissInsteadOfEmoji = this.dismissInsteadOfEmoji
        val wasToolbarActive = toolbarNavigationActive
        visibility = if (show) VISIBLE else GONE
        returnToLetters = returnToAbc
        this.dismissInsteadOfEmoji = dismissInsteadOfEmoji
        toolbarNavigationActive = toolbarActive
        refreshPrivateGestureAvailability()
        // onMeasure may run many times while the IME is resizing. Never
        // replace the same drawable or restart its animation on each pass.
        val primaryIconMode = when {
            returnToAbc -> 1
            dismissInsteadOfEmoji -> 2
            else -> 0
        }
        if (renderedPrimaryIconMode != primaryIconMode || emojiButton.drawable == null) {
            // ImageView owns exactly one drawable. Clear the previous artwork
            // before installing the canonical ABC or returning to the smile.
            emojiButton.setImageDrawable(null)
            when (primaryIconMode) {
                1 -> emojiButton.setImageResource(R.drawable.ic_board_abc)
                2 -> emojiButton.setImageResource(R.drawable.ic_chevron_down)
                else -> emojiButton.setImageDrawable(privateEmojiIcon)
            }
            renderedPrimaryIconMode = primaryIconMode
        }
        if (returnToAbc) {
            val description = resources.getString(R.string.board_return_to_letters)
            if (emojiButton.contentDescription != description) emojiButton.contentDescription = description
        } else if (dismissInsteadOfEmoji) {
            val description = resources.getString(R.string.board_dismiss_keyboard)
            if (emojiButton.contentDescription != description) emojiButton.contentDescription = description
        } else if (wasReturningToLetters || wasDismissInsteadOfEmoji) {
            // Hidden state still gets its proper native role before the privacy sync.
            emojiButton.contentDescription = resources.getString(R.string.board_language_and_shortcuts)
        }
        if (!show) {
            renderedVoiceInk = null
            renderedVoiceDark = null
            if (!footerRenderedHidden) reset()
            footerRenderedHidden = true
            return
        }
        footerRenderedHidden = false
        val ink = Settings.getValues().mColors.get(ColorType.KEY_ICON)
        if (footerInk != ink || footerTint == null) {
            footerInk = ink
            footerTint = ColorStateList.valueOf(ink)
        }
        val tint = requireNotNull(footerTint)
        val dark = KeyboardTheme.isDarkThemeActive(context)
        val harmony=GlassLightingOptions.current(context).harmony
        val refreshVoice = wasToolbarActive != toolbarActive ||
            renderedVoiceInk != ink || renderedVoiceDark != dark || renderedVoiceHarmony!=harmony
        renderedVoiceHarmony=harmony
        renderedVoiceInk = ink
        renderedVoiceDark = dark
        // ABC's final privacy-aware tint is set once, not normal -> gold on
        // every measure. The smile drawable supplies its own theme ink.
        if (!returnToAbc && !dismissInsteadOfEmoji && emojiButton.imageTintList != null)
            emojiButton.imageTintList = null
        syncEmojiPrivacy(animate = false)
        if (voiceError.currentTextColor != ink) voiceError.setTextColor(ink)
        if (toolbarActive) {
            if (!wasToolbarActive || microphone.drawable == null)
                microphone.setImageResource(R.drawable.sym_keyboard_settings_rounded)
            if (refreshVoice) {
                if(micPulse!=null || voiceEffectVisible) stopMicPulse()
                micUnderlight.setPhase(FooterMicUnderlightView.Phase.IDLE, dark)
                microphone.imageTintList = tint
                microphone.contentDescription = resources.getString(R.string.board_footer_open_settings)
            }
        } else {
            pulsingMicIcon?.let { if (microphone.drawable !== it) microphone.setImageDrawable(it) }
            if (refreshVoice) {
                if (dictationProcessing) showDictationProcessing(offline = dictationOffline)
                else showDictationActive(dictationActive, offline = dictationOffline)
            }
        }
        syncRightFooterAccessibilityActions()
        val compactClipboard = rootView.findViewById<helium314.keyboard.keyboard.clipboard.ClipboardHistoryView>(
            R.id.clipboard_history_view)?.isCompactClipboardBrowse() == true
        // Layout 2 is a browser; retain Stop/Cancel while real dictation is active.
        requestedMicVisible = show && (toolbarActive || (showMicrophone &&
            (!compactClipboard || dictationActive || dictationProcessing)))
        microphone.visibility = if (requestedMicVisible && snippetNavigationOwner == null) VISIBLE else INVISIBLE
        reconcileMicPulse()
        // Do not add a password icon on ordinary text, email, incognito, etc.
        // Password fields naturally hide the mic, so reuse precisely that slot.
        val passwordField = Settings.getValues().mInputAttributes.mIsPasswordField
        if (passwordField && !showMicrophone) {
            val now = android.os.SystemClock.uptimeMillis()
            if (passwordIntentCheckedAt == 0L || now - passwordIntentCheckedAt > 5_000L) {
                cachedPasswordManagerIntent = PasswordManagerAction.launchIntent(context)
                passwordIntentCheckedAt = now
            }
        }
        passwordManagerButton.visibility = if (passwordField && !showMicrophone &&
            cachedPasswordManagerIntent != null) VISIBLE else GONE
        if (passwordManagerButton.imageTintList != tint) passwordManagerButton.imageTintList = tint
    }

    fun showDictationActive(active: Boolean, offline: Boolean = false) {
        // A layout/theme re-render must not erase the live voice status.
        if (active) {
            clearMicDiscardFeedback()
            if (!dictationActive) clearDictationError()
        }
        dictationActive = active
        dictationProcessing = false
        dictationOffline = active && offline
        val dark = KeyboardTheme.isDarkThemeActive(context)
        if(!toolbarNavigationActive) {
            microphone.imageTintList = ColorStateList.valueOf(
                if (active) rubyInk(dark) else Settings.getValues().mColors.get(ColorType.KEY_ICON),
            )
            microphone.contentDescription = resources.getString(
                if (active) R.string.board_dictation_stop else R.string.board_inline_dictation,
            )
            microphone.background = idleMicBackground
        }
        if (!active) { voiceVisualMeter=null; smoothedVoice=0f; voiceFrameTime=0L; voiceCountdown=null }
        reconcileMicPulse()
        refreshPrivateGestureAvailability()
    }

    fun showDictationProcessing(processing: Boolean = true, offline: Boolean = dictationOffline) {
        if (processing) {
            val newlyProcessing=!dictationProcessing
            dictationActive=false
            dictationProcessing=true
            dictationOffline=offline
            if(newlyProcessing) {
                clearMicDiscardFeedback()
                clearDictationError()
                voiceVisualMeter=null
                smoothedVoice=0f
                voiceFrameTime=0L
                voiceCountdown=null
                if(offline) showVoiceStatusLabel(R.string.board_dictation_processing)
            }
            if(!toolbarNavigationActive) {
                microphone.background=idleMicBackground
                microphone.imageTintList=ColorStateList.valueOf(
                    FooterIndicatorPolicy.processingTint(KeyboardTheme.isDarkThemeActive(context)))
                microphone.contentDescription=resources.getString(R.string.board_dictation_processing)
            }
            // Direct recording -> cyan transition; no intervening idle frame.
            reconcileMicPulse()
        } else if(dictationProcessing) {
            showDictationActive(false)
            // The processing label is owned by this state. Recovery decoding can
            // finish outside OfflineBoardDictation's ordinary completion path.
            clearDictationError()
        }
        else reconcileMicPulse()
        refreshPrivateGestureAvailability()
    }

    /** Called only after an explicit user Cancel of an active private voice session. */
    fun showDictationDiscarded(wasProcessing: Boolean = false) {
        clearMicDiscardFeedback()
        if (!isShown || microphone.visibility != VISIBLE) return
        clearDictationError()
        val glyph = discardGlyph
        val dark = KeyboardTheme.isDarkThemeActive(context)
        glyph.setStartingMicTint(if (wasProcessing) FooterIndicatorPolicy.processingTint(dark)
            else rubyInk(dark))
        glyph.setIdleTint(Settings.getValues().mColors.get(ColorType.KEY_ICON))
        glyph.setProgress(0f)
        glyph.visibility = VISIBLE
        microphone.imageAlpha = 0
        if (!KeyboardMotionSpec.enabled()) {
            glyph.setProgress(.75f)
            postDelayed(clearMicDiscardRunnable, 220L)
            return
        }
        micDiscardAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = FooterMicMorphPolicy.DURATION_MS
            interpolator = LinearInterpolator()
            addUpdateListener { frame ->
                val p = frame.animatedValue as Float
                glyph.setProgress(p)
                // The morph's white mic and real idle mic crossfade in one place.
                microphone.imageAlpha = (FooterMicMorphPolicy.idleRevealFraction(p) * 255f).roundToInt()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (micDiscardAnimator === animation) clearMicDiscardFeedback()
                }
            })
            start()
        }
    }

    private fun clearMicDiscardFeedback() {
        removeCallbacks(clearMicDiscardRunnable)
        val running = micDiscardAnimator
        micDiscardAnimator = null
        running?.cancel()
        discardGlyph.visibility = GONE
        discardGlyph.setProgress(0f)
        microphone.imageAlpha = 255
    }

    fun setDictationCancelAvailable(available: Boolean, offline: Boolean = dictationOffline) {
        val mic = microphone
        if (available && cancelDictationActionId == null) {
            cancelDictationActionId = ViewCompat.addAccessibilityAction(
                mic, resources.getString(R.string.board_cancel_dictation)
            ) { _, _ ->
                if (offline) ime.cancelBoardOfflineDictation() else ime.cancelBoardDictation()
                true
            }
        } else if (!available) {
            cancelDictationActionId?.let { ViewCompat.removeAccessibilityAction(mic, it) }
            cancelDictationActionId = null
        }
    }

    fun showDictationError(message: Int) {
        removeCallbacks(clearVoiceError)
        configureVoiceStatusAction(false)
        showVoiceStatusLabel(message)
        postDelayed(clearVoiceError, 4_000L)
    }

    /** Stable footer status; changing state never changes the keyboard's measured height. */
    fun showDictationStatus(message: Int) {
        if (dictationProcessing) {
            clearDictationError()
            return
        }
        removeCallbacks(clearVoiceError)
        val blueRecording = message == R.string.board_voice_offline_listening
        val visibleMessage = if (blueRecording) R.string.board_voice_cancel else message
        configureVoiceStatusAction(visibleMessage == R.string.board_voice_cancel,
            offline = blueRecording || dictationOffline)
        showVoiceStatusLabel(visibleMessage)
        if (blueRecording && voiceCountdown != null) renderVoiceCountdown()
    }

    /** Retain Cancel's existing click and drag-discard target. Only its text
     * changes, at most once per countdown second; no per-second fade/rebuild. */
    internal fun setVoiceCountdown(warning: VoiceCountdownPolicy.Warning?) {
        if (voiceCountdown == warning) return
        voiceCountdown = warning
        if (dictationActive && dictationOffline && !holdCancelArmed &&
            voiceError.visibility == VISIBLE) renderVoiceCountdown()
    }

    private fun renderVoiceCountdown() {
        if (holdCancelArmed) return
        val dark=KeyboardTheme.isDarkThemeActive(context)
        val ink=Settings.getValues().mColors.get(ColorType.KEY_ICON)
        voiceError.setTextColor(ink)
        val warning=voiceCountdown
        if (warning == null) {
            voiceError.setText(R.string.board_voice_cancel)
            voiceError.contentDescription=resources.getString(R.string.board_cancel_dictation)
            return
        }
        val time=String.format(java.util.Locale.ROOT,"%d:%02d",warning.seconds/60,warning.seconds%60)
        val cancel=resources.getString(R.string.board_voice_cancel)
        val label=android.text.SpannableString("$time\n$cancel")
        val tint=when {
            warning.seconds<=3 -> if(dark) 0xFFFF6464.toInt() else 0xFFB51E29.toInt()
            warning.seconds<=10 -> if(dark) 0xFFD39D58.toInt() else 0xFF8B551B.toInt()
            else -> ink
        }
        label.setSpan(android.text.style.ForegroundColorSpan(tint),0,time.length,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        label.setSpan(android.text.style.TypefaceSpan("monospace"),0,time.length,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        voiceError.animate().cancel()
        voiceError.alpha=1f
        voiceError.text=label
        voiceError.contentDescription=resources.getString(
            if(warning.silence) R.string.board_voice_silence_countdown_accessibility
            else R.string.board_voice_limit_countdown_accessibility,time)
    }

    fun clearDictationError() {
        voiceCountdown=null
        removeCallbacks(clearVoiceError)
        configureVoiceStatusAction(false)
        voiceError.animate().cancel()
        voiceError.alpha = 1f
        voiceError.visibility = GONE
    }

    private fun showVoiceStatusLabel(message: Int) {
        val label = resources.getText(message)
        val changed = voiceError.visibility != VISIBLE || voiceError.text != label
        voiceError.text = label
        voiceError.visibility = VISIBLE
        if (!changed) return
        voiceError.animate().cancel()
        val settle = KeyboardMotionSpec.accessorySettle(context)
        if (settle != null && KeyboardMotionSpec.decorativeMotion(context)) {
            voiceError.alpha = .75f
            voiceError.animate().alpha(1f).setInterpolator(settle).setDuration(140L).start()
        } else voiceError.alpha = 1f
    }

    /** The center Cancel label stops and discards recording; a second MIC tap still stops/sends. */
    private fun configureVoiceStatusAction(cancel: Boolean, offline: Boolean = false) {
        val status = voiceError
        if (cancel && this::ime.isInitialized) {
            status.setOnClickListener { view ->
                // Offline Cancel has its own session-owned, DND-aware confirmation.
                // Do not add an ordinary key-tick on top of that haptic.
                if (!offline) feedback(view)
                if (offline) ime.cancelBoardOfflineDictation() else ime.cancelBoardDictation()
            }
            status.contentDescription = resources.getString(R.string.board_cancel_dictation)
            status.isClickable = true
            status.isFocusable = true
        } else {
            status.setOnClickListener(null)
            status.contentDescription = null
            status.isClickable = false
            status.isFocusable = false
        }
    }

    /** The footer's center is normally empty: one scoped, short-lived action only. */
    fun showContextAction(owner: Any, message: Int, action: Int,
        durationMs: Long = 6_000L, callback: () -> Unit) {
        clearContextAction()
        if (!isShown) return
        contextActionOwner = owner
        refreshPrivateGestureAvailability()
        contextActionCallback = callback
        val colors = Settings.getValues().mColors
        val dark = KeyboardTheme.isDarkThemeActive(context)
        val chip = contextAction
        val label = resources.getString(message) + "  ·  " + resources.getString(action)
        chip.text = label
        chip.contentDescription = label
        chip.setTextColor(colors.get(ColorType.KEY_ICON))
        KeyboardTypeface.applyToTextView(chip)
        chip.background = rounded(
            ColorUtils.setAlphaComponent(if (dark) 0xFF41434A.toInt() else 0xFFE4E5E9.toInt(), 228),
            dp(18).toFloat(),
            ColorUtils.setAlphaComponent(colors.get(ColorType.KEY_ICON), 32))
        chip.setOnClickListener { view ->
            feedback(view)
            val onSelected = contextActionCallback
            clearContextAction(owner)
            onSelected?.invoke()
        }
        voiceError.visibility = GONE
        chip.visibility = VISIBLE
        chip.animate().cancel()
        val settle = KeyboardMotionSpec.accessorySettle(context)
        if (if (settle == null) KeyboardMotionSpec.enabled() else KeyboardMotionSpec.decorativeMotion(context)) {
            chip.alpha = if (settle == null) 0f else .72f
            chip.scaleX = 0.95f
            chip.scaleY = 0.95f
            val animation = chip.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(if (settle == null) KeyboardMotionSpec.FOOTER_ACTION_MS else 150L)
            if (settle != null) animation.setInterpolator(settle)
            animation.start()
        } else {
            chip.alpha = 1f
            chip.scaleX = 1f
            chip.scaleY = 1f
        }
        postDelayed(clearContextActionRunnable, FooterContextActionPolicy.durationMs(durationMs))
    }

    /** Only the original operation can revoke its action after mode changes. */
    fun clearContextAction(owner: Any? = null) {
        if (!FooterContextActionPolicy.mayClear(owner, contextActionOwner)) return
        removeCallbacks(clearContextActionRunnable)
        contextActionOwner = null
        contextActionCallback = null
        val chip = contextAction
        chip.setOnClickListener(null)
        chip.animate().cancel()
        chip.visibility = GONE
        refreshPrivateGestureAvailability()
    }

    private fun canPresentMicEffects(): Boolean = snippetNavigationOwner == null && FooterRenderWorkPolicy.canPulse(
        isAttachedToWindow && isShown && windowVisibility == VISIBLE,
        microphone.isShown, toolbarNavigationActive, dictationActive, dictationProcessing, true)

    private fun canPresentMicPulse(): Boolean =
        canPresentMicEffects() && KeyboardMotionSpec.decorativeMotion(context)

    private fun reconcileMicPulse() {
        val dark=KeyboardTheme.isDarkThemeActive(context)
        if(!canPresentMicEffects()) {
            micUnderlight.setPhase(FooterMicUnderlightView.Phase.IDLE,dark)
            if(micPulse!=null || voiceEffectVisible) stopMicPulse()
            return
        }
        val phaseChanged=micUnderlight.setPhase(
            if(dictationProcessing) FooterMicUnderlightView.Phase.PROCESSING
            else FooterMicUnderlightView.Phase.RECORDING,dark)
        if(canPresentMicPulse()) {
            if(phaseChanged || micPulse==null || !voiceEffectVisible)
                applyVoiceFrame(if(dictationActive && dictationOffline)
                    VoiceCountdownPolicy.recordingGlow(smoothedVoice)
                    else FooterIndicatorPolicy.frameLevel(0f,smoothedVoice,dictationProcessing),true)
            startMicPulse()
        } else {
            if(micPulse!=null) stopMicPulse()
            applyVoiceFrame(FooterIndicatorPolicy.STATIC_ACTIVE_LEVEL,false)
        }
    }

    private fun applyVoiceFrame(phase: Float, animateGlyph: Boolean) {
        voiceEffectVisible=phase>0f
        presentVoiceLight(phase)
        micUnderlight.setPulse(phase)
        pulsingMicIcon?.setPulse(if(animateGlyph)phase else 0f)
        val alpha=if(animateGlyph)(230f+25f*phase).roundToInt() else 255
        if(microphone.imageAlpha!=alpha) microphone.imageAlpha=alpha
    }

    private fun startMicPulse() {
        if (micPulse != null || !canPresentMicPulse()) return
        micPulse = ValueAnimator.ofFloat(0f, 1f, 0f).apply {
            duration = KeyboardMotionSpec.VOICE_PULSE_CYCLE_MS
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { animation ->
                if (!canPresentMicPulse()) {
                    // Reduced motion keeps the current state as a steady light.
                    reconcileMicPulse()
                    return@addUpdateListener
                }
                val breath=animation.animatedValue as Float
                val amplitude=if(dictationProcessing)0f else voiceVisualMeter?.value(android.os.SystemClock.uptimeMillis())?:0f
                val now=android.os.SystemClock.uptimeMillis()
                val elapsed=if(voiceFrameTime==0L)16L else (now-voiceFrameTime).coerceIn(1L,100L)
                voiceFrameTime=now
                val reactive=dictationActive && dictationOffline
                val tau=if(reactive) { if(amplitude>smoothedVoice)38f else 140f }
                    else { if(amplitude>smoothedVoice)85f else 240f }
                smoothedVoice += (amplitude-smoothedVoice)*(1f-kotlin.math.exp(-elapsed.toFloat()/tau))
                applyVoiceFrame(if(reactive) VoiceCountdownPolicy.recordingGlow(smoothedVoice)
                    else FooterIndicatorPolicy.frameLevel(breath,smoothedVoice,dictationProcessing),true)
            }
            start()
        }
    }

    private fun stopMicPulse() {
        val running=micPulse
        micPulse=null
        running?.cancel()
        voiceEffectVisible=false
        micUnderlight.setPulse(0f)
        presentVoiceLight(0f)
        pulsingMicIcon?.setPulse(0f)
        if (this::ime.isInitialized) {
            microphone.scaleX = 1f
            microphone.scaleY = 1f
            microphone.imageAlpha = 255
        }
    }

    fun reset() {
        clearSnippetNavigation()
        resetTrackpadVisuals()
        micDiscardRestartTouchArmed = false
        clearMicDiscardFeedback()
        clearDictationError()
        clearContextAction()
        showDictationActive(false)
        showDictationProcessing(false)
        setDictationCancelAvailable(false)
        cancelMicGesture()
        stopProtectedMicDenial()
        cancelEmojiGesture()
        dismissShortcutArc()
    }

    private fun dismissShortcutArc() {
        tracking = false
        emojiButton.isPressed = false
        removeCallbacks(openShortcuts)
        popup?.dismiss()
        popup = null
        fadedKeys?.let { keys ->
            keys.animate().cancel()
            if (keys.isShown && keys.isAttachedToWindow && keys.windowVisibility == VISIBLE)
                keys.animate().alpha(1f).setDuration(130).start()
            else keys.alpha = 1f
        }
        fadedKeys = null
        targets.clear()
        selected = -1
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (!this::ime.isInitialized) return
        if (isVisible) {
            reconcileMicPulse()
            refreshPrivateGestureAvailability()
        } else {
            cancelMicGesture()
            cancelEmojiGesture()
            dismissShortcutArc()
            micUnderlight.setPhase(FooterMicUnderlightView.Phase.IDLE,KeyboardTheme.isDarkThemeActive(context))
            if (micPulse != null || voiceEffectVisible) stopMicPulse()
            privateEmojiIcon.stopAnimation()
            privateGestureZone?.let { clearPrivateGestureDeadline(it) }
        }
    }

    override fun onDetachedFromWindow() {
        context.prefs().unregisterOnSharedPreferenceChangeListener(privacyListener)
        reset()
        privateEmojiIcon.stopAnimation()
        privateGestureZone?.let { clearPrivateGestureDeadline(it) }
        super.onDetachedFromWindow()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        context.prefs().registerOnSharedPreferenceChangeListener(privacyListener)
        if (this::ime.isInitialized) syncEmojiPrivacy(animate = false)
        refreshPrivateGestureAvailability()
    }

    private fun feedback(view: android.view.View, event: HapticEvent = HapticEvent.KEY_PRESS) {
        AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(
            KeyCode.NOT_SPECIFIED, view, event,
        )
    }

    private fun send(code: Int) = ime.onCodeInput(code, -1, -1, false)

    private fun performShortcut(action: FooterShortcutPolicy.Action) {
        val switcher = helium314.keyboard.keyboard.KeyboardSwitcher.getInstance()
        if (!FooterShortcutPolicy.isAllowed(action, Settings.getValues().mClipboardHistoryEnabled)) {
            // Never let a menu item named Clipboard unexpectedly paste text when
            // history is disabled; explicit clipboard paste keys still work.
            return
        }
        when (action) {
            FooterShortcutPolicy.Action.CLIPBOARD -> switcher.setClipboardKeyboard()
            // The normal expandable Toolbar button routes through a toggle
            // which intentionally rejects Emoji/Clipboard origins. The footer
            // shortcut is an explicit navigation command from any panel.
            FooterShortcutPolicy.Action.TOOLBAR -> switcher.setAccessPointKeyboard()
        }
    }

    private fun syncRightFooterAccessibilityActions() {
        if (rightFooterAccessibilityMode == toolbarNavigationActive) return
        rightFooterAccessibilityMode = toolbarNavigationActive
        footerPrimaryActionId?.let { ViewCompat.removeAccessibilityAction(microphone, it) }
        footerVoiceActionId?.let { ViewCompat.removeAccessibilityAction(microphone, it) }
        footerPrimaryActionId = null
        footerVoiceActionId = null
        if (toolbarNavigationActive) {
            footerPrimaryActionId = ViewCompat.addAccessibilityAction(microphone,
                resources.getString(R.string.board_footer_open_settings)) { _, _ ->
                openToolbarSettings()
                true
            }
        } else {
            footerPrimaryActionId = ViewCompat.addAccessibilityAction(microphone,
                resources.getString(R.string.board_system_keyboard_picker)) { _, _ ->
                if (isMicProtected()) showProtectedMicDenial()
                else ime.switchBoardInputMethod()
                true
            }
            footerVoiceActionId = ViewCompat.addAccessibilityAction(microphone,
                resources.getString(R.string.board_voice_offline_accessibility)) { _, _ ->
                ime.toggleBoardOfflineDictation()
                true
            }
        }
    }

    private fun openToolbarSettings() {
        send(KeyCode.SETTINGS)
        KeyboardSwitcher.getInstance().setAlphabetKeyboard()
    }

    private fun showShortcutArc() {
        if (windowToken == null || popup != null) return
        val colors = Settings.getValues().mColors
        val iconColor = colors.get(ColorType.KEY_ICON)
        val dark = KeyboardTheme.isDarkThemeActive(context)
        val materialColor = if (dark) 0xFF292B31.toInt() else 0xFFF5F5F8.toInt()
        val panel = FrameLayout(context).apply {
            background = rounded(
                ColorUtils.setAlphaComponent(materialColor, 248),
                dp(29).toFloat(),
                ColorUtils.setAlphaComponent(iconColor, if (dark) 46 else 30))
            clipToOutline = true
        }
        val selectedFill = ColorUtils.blendARGB(materialColor,
            colors.get(ColorType.ACTION_KEY_BACKGROUND), if (dark) 0.28f else 0.17f)
        // A floating three-action island: no nested slabs or opaque tinted
        // blocks. A generous whole-cell target, circular symbol, quiet label,
        // and subtle selection feedback match the rest of the keyboard.
        val rtl = ViewCompat.getLayoutDirection(this) == ViewCompat.LAYOUT_DIRECTION_RTL
        shortcuts.forEachIndexed { index, shortcut ->
            val button = LinearLayout(context).apply {
                contentDescription = resources.getString(shortcut.label)
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = android.graphics.drawable.StateListDrawable().apply {
                    addState(intArrayOf(android.R.attr.state_selected),
                        rounded(selectedFill, dp(21).toFloat()))
                    addState(intArrayOf(), rounded(Color.TRANSPARENT, dp(21).toFloat()))
                }
                addView(FrameLayout(context).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(ColorUtils.setAlphaComponent(
                            colors.get(ColorType.KEY_BACKGROUND), if (dark) 212 else 232))
                        setStroke(dp(1), ColorUtils.setAlphaComponent(iconColor, 24))
                    }
                    addView(ImageView(context).apply {
                        setImageResource(shortcut.icon)
                        imageTintList = ColorStateList.valueOf(iconColor)
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        setPadding(dp(2), dp(2), dp(2), dp(2))
                    }, FrameLayout.LayoutParams(dp(29), dp(29), Gravity.CENTER))
                }, LinearLayout.LayoutParams(dp(48), dp(48)))
                addView(TextView(context).apply {
                    text = resources.getString(shortcut.label)
                    setTextColor(iconColor)
                    textSize = 12f
                    gravity = Gravity.CENTER
                    KeyboardTypeface.applyToTextView(this)
                    maxLines = 1
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(24)))
            }
            targets.add(button)
            val (x, y) = FooterShortcutPolicy.targetOffset(index, rtl)
            panel.addView(button, LayoutParams(dp(88), dp(94)).apply {
                leftMargin = dp(x)
                topMargin = dp(y)
            })
        }
        val popupWidth = dp(296)
        val popupHeight = dp(112)
        emojiButton.getLocationInWindow(screenLocation)
        val anchorX = screenLocation[0]
        rootView.getLocationInWindow(screenLocation)
        val rootX = screenLocation[0]
        val rootWidth = rootView.width
        val left = FooterShortcutPolicy.clampedPopupLeft(anchorX + emojiButton.width / 2,
            rootX, rootWidth, popupWidth, dp(4))
        popup = PopupWindow(panel, popupWidth, popupHeight, false).apply {
            isTouchable = false
            isOutsideTouchable = false
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            elevation = dp(18).toFloat()
            showAsDropDown(
                emojiButton,
                left - anchorX,
                -emojiButton.height - popupHeight - dp(10),
                Gravity.LEFT,
            )
        }
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.O ||
            ValueAnimator.areAnimatorsEnabled()) {
            panel.alpha = 0f
            panel.translationY = dp(7).toFloat()
            panel.animate().alpha(1f).translationY(0f)
                .setDuration(150).setInterpolator(AccelerateDecelerateInterpolator()).start()
        }
        // A reversible trackpad-style focus cue. Hide only the keycaps, not
        // the keyboard's wallpaper glass or the active input field.
        fadedKeys = KeyboardSwitcher.getInstance().mainKeyboardView?.takeIf { it.isShown }
        fadedKeys?.animate()?.cancel()
        fadedKeys?.animate()?.alpha(0f)?.setDuration(110)?.start()
    }

    private fun updateSelection(x: Float, y: Float) {
        val previous = selected
        selected = targets.indexOfFirst { target ->
            target.getLocationOnScreen(screenLocation)
            target.isLaidOut && x >= screenLocation[0] && x < screenLocation[0] + target.width &&
                y >= screenLocation[1] && y < screenLocation[1] + target.height
        }
        targets.forEachIndexed { index, target ->
            val active = index == selected
            if (target.isSelected != active) {
                target.isSelected = active
                target.animate().cancel()
                if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.O ||
                    ValueAnimator.areAnimatorsEnabled()) {
                    target.animate().scaleX(if (active) 1.045f else 1f)
                        .scaleY(if (active) 1.045f else 1f).setDuration(100).start()
                }
            }
        }
        if (selected >= 0 && previous != selected) feedback(emojiButton)
    }

    private fun rounded(color: Int, radius: Float, stroke: Int = Color.TRANSPARENT) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radius
        setColor(color)
        if (Color.alpha(stroke) > 0) setStroke(dp(1), stroke)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
}
