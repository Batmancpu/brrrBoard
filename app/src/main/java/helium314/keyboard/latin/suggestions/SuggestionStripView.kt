/*
 * Copyright (C) 2011 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */
package helium314.keyboard.latin.suggestions

import android.annotation.SuppressLint
import android.os.SystemClock
import android.view.inputmethod.EditorInfo
import android.view.accessibility.AccessibilityManager
import helium314.keyboard.keyboard.emoji.EmojiStripPolicy
import helium314.keyboard.latin.Suggest
import helium314.keyboard.latin.brain.BrSuggestionBrain
import android.content.ClipData
import android.content.Context
import android.content.SharedPreferences
import android.content.SharedPreferences.OnSharedPreferenceChangeListener
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.PorterDuff
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.GestureDetector.SimpleOnGestureListener
import android.view.DragEvent
import android.view.View.DragShadowBuilder
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.View.OnLongClickListener
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.TextView
import androidx.core.view.doOnNextLayout
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible
import androidx.core.graphics.ColorUtils
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.emoji.EmojiPalettesView
import helium314.keyboard.keyboard.emoji.EmojiContextEligibility
import helium314.keyboard.keyboard.emoji.EmojiContextScorer
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.keyboard.KeyboardTypeface
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.AudioAndHapticFeedbackManager
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.R
import helium314.keyboard.latin.KeyboardMotionSpec
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.SuggestedWords
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.brain.BrainPerformanceMetrics
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Colors
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.KeyBackgroundUtils
import helium314.keyboard.latin.define.DebugFlags
import helium314.keyboard.latin.settings.DebugSettings
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.PredictionDiagnostics
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.ResourceUtils
import helium314.keyboard.latin.utils.MAX_PINNED_TOOLBAR_KEYS
import helium314.keyboard.latin.utils.TOOLBAR_DRAG_CLIP_LABEL
import helium314.keyboard.latin.utils.ToolbarDragSource
import helium314.keyboard.latin.utils.ToolbarDragState
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.ToolbarMode
import helium314.keyboard.latin.utils.createToolbarKey
import helium314.keyboard.latin.utils.dpToPx
import helium314.keyboard.latin.utils.getCodeForToolbarKey
import helium314.keyboard.latin.utils.getCodeForToolbarKeyLongClick
import helium314.keyboard.latin.utils.getPinnedToolbarKeys
import helium314.keyboard.latin.utils.getPersistentToolbarKey
import helium314.keyboard.latin.utils.isAvailableInToolbarUi
import helium314.keyboard.latin.utils.getStringResourceOrName
import helium314.keyboard.latin.utils.getToolbarKeyFromDragData
import helium314.keyboard.latin.utils.pinToolbarKeyAt
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.removeFirst
import helium314.keyboard.latin.utils.setToolbarButtonsActivatedStateOnPrefChange
import helium314.keyboard.latin.utils.startDragAndDropCompat
import helium314.keyboard.latin.utils.updateToolbarButtonActivatedState
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.min
import androidx.core.view.isGone
import androidx.compose.ui.platform.ComposeView
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.background
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.compose.ui.Alignment
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import java.util.Locale
import androidx.core.view.ViewCompat

@SuppressLint("InflateParams")
class SuggestionStripView(context: Context, attrs: AttributeSet?, defStyle: Int) :
    RelativeLayout(context, attrs, defStyle), View.OnClickListener, OnLongClickListener, OnSharedPreferenceChangeListener {

    /** Construct a [SuggestionStripView] for showing suggestions to be picked by the user. */
    constructor(context: Context, attrs: AttributeSet?) : this(context, attrs, R.attr.suggestionStripViewStyle)

    interface Listener {
        fun pickSuggestionManually(word: SuggestedWordInfo?)
        fun onCodeInput(primaryCode: Int, x: Int, y: Int, isKeyRepeat: Boolean)
        fun removeSuggestion(word: String?)
        fun removeExternalSuggestions()
        fun onSwipeDownOnToolbar()
    }

    private val moreSuggestionsContainer: View
    private val wordViews = ArrayList<TextView>()
    private var contextEmojiRegion: LinearLayout? = null
    private var continuationEmojiPicks: List<SuggestedWordInfo> = emptyList()
    private val contextEmojiCells = ArrayList<TextView>(3)
    private val contextEmojiDividers = ArrayList<View>(2)
    private var boundEmojiSnapshot: SuggestedWords? = null
    private var nativeMoreStart = 0
    private var emojiBindingEpoch = 0L
    private var opportunityEditor: EditorInfo? = null
    private var opportunityChoices = emptyList<String>()
    private var opportunitySince = 0L
    private var opportunityContinued = false
    private val refreshEmojiWidth = Runnable { refreshContextEmojiRegion(false) }
    private val wordDeleteActions = HashMap<TextView, Int>()
    private fun clearWordDeleteActions() {
        wordDeleteActions.forEach { (word, action) -> ViewCompat.removeAccessibilityAction(word, action) }
        wordDeleteActions.clear()
    }
    private val debugInfoViews = ArrayList<TextView>()
    private val dividerViews = ArrayList<View>()
    private val wordMorph by lazy { QuickTypeMotion(this, dividerViews.subList(1, 3)) }
    private var hasTypedInCurrentSession = false
    private var wordMotionHasEditorFrame = false
    private var heldBackspaceFrame = false
    private var typingPredictionInFlight = false
    private val expireTypingPredictionFrame = Runnable { finishTypingPredictionFrame() }

    /** Bounded presentation reservation, not an extra candidate or tap target. */
    fun beginTypingPredictionFrame() {
        // Manual input releases only the ordinary prominent clipboard card.
        // Smart snippets, verification codes and provider views retain ownership.
        val accessory = clipboardAccessory
        if (accessory != null && !accessory.retired && !accessory.isSmartSnippet &&
            !accessory.isVerificationCode && isExternalSuggestionVisible &&
            editorAccessory?.hasLiveChrome != true) {
            hasTypedInCurrentSession = true
            moveClipboardToCompact()
        }
        if (typingPredictionInFlight || shouldShowSuggestionContent() || isExternalSuggestionVisible ||
            clipboardAccessory?.hasLiveChrome == true || editorAccessory?.hasLiveChrome == true) return
        typingPredictionInFlight = true
        updateSuggestionContainersVisibility(true)
        postDelayed(expireTypingPredictionFrame, 320L)
    }
    fun finishTypingPredictionFrame() {
        if (!typingPredictionInFlight) return
        typingPredictionInFlight = false
        removeCallbacks(expireTypingPredictionFrame)
        updateSuggestionContainersVisibility(!toolbarContainer.isVisible)
    }
    fun clearWordSuggestionsForDictation() {
        finishTypingPredictionFrame()
        if (Settings.getValues().isApplicationSpecifiedCompletionsOn() ||
            (isExternalSuggestionVisible && clipboardAccessory == null)) return
        setSuggestions(SuggestedWords.getEmptyInstance(), direction != 1)
    }

    /** A keyboard-open prediction is present as part of the keyboard, not revealed by motion. */
    fun onNewEditorSession() {
        bindingGeneration++
        finishTypingPredictionFrame()
        discardHeldBackspaceFrame()
        clearEditorAccessory()
        clearClipboardAccessory()
        hasTypedInCurrentSession = false
        wordMotionHasEditorFrame = false
        layoutHelper.setLiveGesturePresentation(false)
        wordMorph.cancel(wordViews)
        // A provider's old remote view must not remain on the next field,
        // even before the first new prediction or provider callback arrives.
        isExternalSuggestionVisible = false
        suggestedWords = SuggestedWords.getEmptyInstance()
        clear()
        updateSuggestionContainersVisibility(true)
    }

    init {
        val inflater = LayoutInflater.from(context)
        inflater.inflate(R.layout.suggestions_strip, this)
        moreSuggestionsContainer = inflater.inflate(R.layout.more_suggestions, null)
        ViewCompat.addAccessibilityAction(this, resources.getString(R.string.board_show_more_suggestions)) { _, _ ->
            showMoreSuggestions()
        }

        val colors = Settings.getValues().mColors
        colors.setBackground(this, ColorType.STRIP_BACKGROUND)
        repeat(SuggestedWords.MAX_SUGGESTIONS) {
            val word = TextView(context, null, R.attr.suggestionWordStyle)
            word.contentDescription = resources.getString(R.string.spoken_empty_suggestion)
            word.setOnClickListener(this)
            word.setOnLongClickListener(this)
            KeyboardTypeface.applyToTextView(word)
            // Android's default font leading moves glyphs below the pill's optical center.
            word.includeFontPadding = false
            word.gravity = android.view.Gravity.CENTER
            colors.setBackground(word, ColorType.STRIP_BACKGROUND)
            wordViews.add(word)
            val divider = inflater.inflate(R.layout.suggestion_divider, null) as ImageView
            // Restore the original iOS-style internal prediction boundaries.
            // Confidence-mode visibility is still owned by the layout helper.
            val separator = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(if (KeyboardTheme.isDarkThemeActive(context))
                    0x6AFFFFFF else 0x56000000)
                setSize(1.dpToPx(resources), 20.dpToPx(resources))
            }
            divider.setImageDrawable(separator)
            dividerViews.add(divider)
            val info = TextView(context, null, R.attr.suggestionWordStyle)
            info.setTextColor(colors.get(ColorType.KEY_TEXT))
            info.setTextSize(TypedValue.COMPLEX_UNIT_DIP, DEBUG_INFO_TEXT_SIZE_IN_DIP)
            KeyboardTypeface.applyToTextView(info)
            debugInfoViews.add(info)
        }

        DEBUG_SUGGESTIONS = context.prefs().getBoolean(DebugSettings.PREF_SHOW_SUGGESTION_INFOS, Defaults.PREF_SHOW_SUGGESTION_INFOS)
    }

    // toolbar views, drawables and setup
    private val toolbar: ViewGroup = findViewById(R.id.toolbar)
    private val toolbarContainer: View = findViewById(R.id.toolbar_container)
    private val suggestionsMiddleContainer: ViewGroup = findViewById(R.id.suggestions_middle_container)
    private val pinnedKeys: ComposeView = findViewById(R.id.pinned_keys_container)
    private val suggestionsStrip: ViewGroup = findViewById(R.id.suggestions_strip)
    private val persistentToolbarKey: ImageButton = findViewById(R.id.persistent_toolbar_key)

    private var composeLifecycleOwner: ComposeLifecycleOwner? = null
    private val slotsState = mutableStateOf<List<Any>>(emptyList())
    private val colorsState = mutableStateOf<Colors?>(null)
    private val activatedStateVersion = mutableStateOf(0)
    private val draggingKeyInComposeState = mutableStateOf<ToolbarKey?>(null)

    private data class PinnedSlotBounds(val tag: Any, val left: Float, val right: Float)
    private val pinnedSlotBounds = HashMap<Int, PinnedSlotBounds>()
    private val accessPointTriggerBtn: ImageButton = findViewById(R.id.access_point_trigger_btn)
    private enum class AccessAction { HIDDEN, FIX, MENU, BACK }
    private data class AccessBinding(val action: AccessAction, val epoch: Long, val deadline: Long)
    private var accessBinding = AccessBinding(AccessAction.HIDDEN, -1L, 0L)
    private val expireDraftFix = Runnable {
        if (accessBinding.action == AccessAction.FIX) {
            accessBinding = AccessBinding(AccessAction.HIDDEN, -1L, 0L)
            accessPointTriggerBtn.visibility = GONE
        }
    }
    private val toolbarExpandKey: ImageButton? = null
    private val incognitoIcon = KeyboardIconsSet.instance.getNewDrawable(ToolbarKey.INCOGNITO.name, context)
    private val toolbarArrowIcon = KeyboardIconsSet.instance.getNewDrawable(KeyboardIconsSet.NAME_TOOLBAR_KEY, context)
    private val enabledToolKeyBackground = GradientDrawable()
    private var direction = 1 // 1 if LTR, -1 if RTL
    private val suggestionsChipScroll: View = findViewById(R.id.suggestions_chip_scroll)
    private val suggestionsChipStrip: ViewGroup = findViewById(R.id.suggestions_chip_strip)

    private val toolbarKeyLayoutParams = LinearLayout.LayoutParams(
        resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_edge_key_width),
        LinearLayout.LayoutParams.MATCH_PARENT
    )

    private var suggestedWords = SuggestedWords.getEmptyInstance()
    private var isExternalSuggestionVisible = false // Required to disable the more suggestions if other suggestions are visible
    private var clipboardAccessory: ClipboardAccessoryView? = null
    private var editorAccessory: ClipboardAccessoryView? = null
    private var editorAccessoryLabel = 0
    private var editorAccessoryExpiry: Runnable? = null
    private var editorAccessoryDeadline = 0L
    private var contextualAccessoryKey: String? = null
    private var audioRecoveryKey: String? = null
    private var audioRecoveryProcessing = false
    private var verifiedEditAccessory = false
    private var verifiedEditReceiptId = 0L

    private fun setAccessoryMargin(target: View, inset: Int) {
        val params = target.layoutParams as FrameLayout.LayoutParams
        // Only the live right-edge action needs space. No phantom left paste slot.
        val start = 0
        if (params.marginStart == start && params.marginEnd == inset) return
        params.marginStart = start
        params.marginEnd = inset
        target.layoutParams = params
    }

    private fun setPredictionAccessoryMargins(inset: Int) {
        val changed = (suggestionsStrip.layoutParams as FrameLayout.LayoutParams).marginEnd != inset
        setAccessoryMargin(suggestionsStrip, inset)
        setAccessoryMargin(suggestionsChipScroll, inset)
        if (changed && boundEmojiSnapshot != null) {
            removeCallbacks(refreshEmojiWidth)
            post(refreshEmojiWidth)
        }
    }

    /** Full-row chrome is exclusive; a compact side accessory is not. */
    fun hasExclusivePredictionAccessory(): Boolean = isExternalSuggestionVisible ||
        (editorAccessory?.let { it.hasLiveChrome && !it.compact && it.isVisible } == true)

    /** The model's last prefix may still exist after an exclusive view detached
     * all of the word children. Do not treat that prefix as already rendered. */
    fun hasBoundPredictionWords(): Boolean = !isExternalSuggestionVisible &&
        ((suggestionsStrip.isVisible && wordViews.any { it.parent === suggestionsStrip && it.tag is Int }) ||
            (suggestionsChipScroll.isVisible && suggestionsChipStrip.childCount > 0))

    private fun clearClipboardAccessory() {
        val accessory = clipboardAccessory ?: return
        val wasExclusive = accessory.parent === suggestionsStrip && isExternalSuggestionVisible
        clipboardAccessory = null
        accessory.onAccessoryChanged = null
        if (accessory.parent === suggestionsStrip) isExternalSuggestionVisible = false
        (accessory.parent as? ViewGroup)?.removeView(accessory)
        accessory.retire()
        setPredictionAccessoryMargins(0)
        if (wasExclusive) getLatinIME()?.requestVisiblePredictionRefresh()
    }

    private fun moveClipboardToCompact() {
        val accessory = clipboardAccessory ?: return
        if (accessory.retired) {
            clearClipboardAccessory()
            return
        }
        if (accessory.parent !== suggestionsMiddleContainer) {
            val oldChromeCenter = accessory.chromePresentedCenter()
            (accessory.parent as? ViewGroup)?.removeView(accessory)
            accessory.setCompactMode(true)
            suggestionsMiddleContainer.addView(accessory, FrameLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            accessory.revealCompactedFrom(oldChromeCenter)
        }
        isExternalSuggestionVisible = false
    }

    /** Reuse the same compact slot, with no clipboard payload or second action. */
    fun showEditorAccessory(iconId: Int, labelId: Int, callback: Runnable) {
        if (audioRecoveryProcessing || verifiedEditAccessory) return
        showEditorAccessoryInternal(iconId, labelId, callback, null, false, null,
            android.os.SystemClock.elapsedRealtime() + 10_000L, false)
    }

    @JvmOverloads
    fun showTimedEditorAccessory(iconId: Int, labelId: Int, deadline: Long, callback: Runnable,
                                 dismiss: Runnable? = null): Boolean {
        if (audioRecoveryProcessing || verifiedEditAccessory) return false
        return showEditorAccessoryInternal(iconId,labelId,callback,null,false,dismiss,deadline,false)
    }

    fun showVerifiedEditorAccessory(iconId: Int, labelId: Int, deadline: Long, receiptId: Long, callback: Runnable,
                                   cleanup: Runnable?): Boolean {
        if (audioRecoveryProcessing || clipboardAccessory?.isVerificationCode == true) return false
        if (verifiedEditAccessory && verifiedEditReceiptId==receiptId && editorAccessoryLabel==labelId && editorAccessoryDeadline==deadline &&
            editorAccessory?.isShown==true && AccessoryPriorityPolicy.actionIsFresh(android.os.SystemClock.elapsedRealtime(),deadline)) return true
        if (clipboardAccessory?.hasLiveChrome == true && clipboardAccessory?.compact == false)
            moveClipboardToCompact()
        val shown = showEditorAccessoryInternal(iconId,labelId,callback,null,false,cleanup,deadline,true)
        if (verifiedEditAccessory) verifiedEditReceiptId=receiptId
        return shown
    }
    fun isTimedEditorAccessoryCurrent(labelId: Int, deadline: Long): Boolean =
        !verifiedEditAccessory && audioRecoveryKey==null && editorAccessoryLabel==labelId &&
            editorAccessoryDeadline==deadline && editorAccessory?.isShown==true &&
            AccessoryPriorityPolicy.actionIsFresh(android.os.SystemClock.elapsedRealtime(),deadline)

    fun showAudioRecoveryAccessory(key: String, processing: Boolean, deadline: Long,
                                   callback: Runnable, discard: Runnable): Boolean {
        if (!AccessoryPriorityPolicy.actionIsFresh(android.os.SystemClock.elapsedRealtime(),deadline)) return false
        if (!processing && (verifiedEditAccessory || clipboardAccessory?.hasLiveChrome == true ||
            editorAccessoryLabel == R.string.board_context_repaste ||
            editorAccessoryLabel == R.string.board_context_edit_selection)) return false
        if (audioRecoveryKey == key && audioRecoveryProcessing == processing &&
            editorAccessoryDeadline == deadline && editorAccessory?.isShown == true) return true
        val mode = Settings.getValues().mToolbarMode
        if (!isShown || toolbarContainer.isVisible || isAccessPointMenuShowing() || isPinnedToolbarDragActive ||
            (mode != ToolbarMode.EXPANDABLE && mode != ToolbarMode.SUGGESTION_STRIP) ||
            !ClipboardAccessoryPolicy.compactFits(suggestionsMiddleContainer.width, resources.displayMetrics.density) ||
            clipboardAccessory?.isVerificationCode == true || isShowingMoreSuggestionPanel ||
            contextualAccessoryKey?.let { it.startsWith("personal:") || it.startsWith("proton:") } == true) return false
        return showEditorAccessoryInternal(if (key.startsWith("resume:")) R.drawable.ic_board_context_resume_audio
            else R.drawable.ic_board_context_recover_audio,
            if (processing) R.string.board_voice_recovery_processing
            else if (key.startsWith("resume:")) R.string.board_voice_resume_audio
            else if (key.startsWith("text:")) R.string.board_voice_recovery_title
            else R.string.board_voice_recover_audio,
            callback, key, processing, discard,deadline,false)
    }

    fun clearAudioRecoveryAccessory() {
        if (audioRecoveryKey != null) clearEditorAccessory()
    }

    private fun showEditorAccessoryInternal(iconId: Int, labelId: Int, callback: Runnable,
                                            recoveryKey: String?, processing: Boolean,
                                            discard: Runnable?, deadline: Long, verified: Boolean): Boolean {
        val mode = Settings.getValues().mToolbarMode
        if (!AccessoryPriorityPolicy.actionIsFresh(android.os.SystemClock.elapsedRealtime(),deadline) ||
            !isShown || isExternalSuggestionVisible ||
            (clipboardAccessory?.hasLiveChrome == true && (!verified || clipboardAccessory?.isVerificationCode == true)) ||
            (mode != ToolbarMode.EXPANDABLE && mode != ToolbarMode.SUGGESTION_STRIP) ||
            toolbarContainer.isVisible || isAccessPointMenuShowing() || isPinnedToolbarDragActive ||
            !ClipboardAccessoryPolicy.compactFits(suggestionsMiddleContainer.width, resources.displayMetrics.density)) return false
        clearEditorAccessory()
        val binding = helium314.keyboard.latin.databinding.ClipboardSuggestionBinding.inflate(
            LayoutInflater.from(context), suggestionsMiddleContainer, false)
        val accessory = binding.root
        val colors = Settings.getValues().mColors
        accessory.layoutDirection = layoutDirection
        accessory.configure(colors, "", false)
        val icon = androidx.core.content.ContextCompat.getDrawable(context, iconId)?.mutate() ?: return false
        val size = 22.dpToPx(resources)
        icon.setBounds(0, 0, size, size)
        if (processing) icon.setTint(helium314.keyboard.latin.FooterIndicatorPolicy.processingTint(KeyboardTheme.isDarkThemeActive(context)))
        else colors.setColor(icon, ColorType.SUGGESTION_AUTO_CORRECT)
        binding.clipboardSuggestionChrome.apply {
            setCompoundDrawablesRelative(icon, null, null, null)
            contentDescription = resources.getString(labelId)
            isVisible = true
            setOnClickListener {
                if (editorAccessory !== accessory || !accessory.isShown || !accessory.hasLiveChrome) return@setOnClickListener
                val fresh = AccessoryPriorityPolicy.actionIsFresh(android.os.SystemClock.elapsedRealtime(), editorAccessoryDeadline)
                val owner = AccessoryPriorityPolicy.compactOwner(
                    !toolbarContainer.isVisible && !isAccessPointMenuShowing() && !isPinnedToolbarDragActive,
                    ClipboardAccessoryPolicy.compactFits(suggestionsMiddleContainer.width, resources.displayMetrics.density),
                    isExternalSuggestionVisible, clipboardAccessory?.hasLiveChrome == true, true,
                    verified && clipboardAccessory?.isVerificationCode != true)
                if (!fresh || owner != AccessoryPriorityPolicy.CompactOwner.EDITOR || processing) return@setOnClickListener
                if (recoveryKey == null) clearEditorAccessory()
                callback.run()
            }
            if (discard != null) {
                setOnLongClickListener {
                    if (editorAccessory === accessory && accessory.isShown && accessory.hasLiveChrome &&
                        AccessoryPriorityPolicy.actionIsFresh(android.os.SystemClock.elapsedRealtime(),editorAccessoryDeadline)) {
                        discard.run()
                        true
                    } else false
                }
                androidx.core.view.ViewCompat.replaceAccessibilityAction(this,
                    androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_LONG_CLICK,
                    resources.getString(if (recoveryKey != null) R.string.board_voice_recovery_choices
                        else if (verified) R.string.board_context_cleanup_paste
                        else R.string.board_context_dismiss_repaste)) { _, _ ->
                    if (editorAccessory === accessory && accessory.isShown && accessory.hasLiveChrome &&
                        AccessoryPriorityPolicy.actionIsFresh(android.os.SystemClock.elapsedRealtime(),editorAccessoryDeadline)) {
                        discard.run(); true
                    } else false
                }
            }
        }
        accessory.setCompactMode(true)
        editorAccessory = accessory
        editorAccessoryLabel = labelId
        audioRecoveryKey = recoveryKey
        audioRecoveryProcessing = processing
        verifiedEditAccessory = verified
        editorAccessoryDeadline = deadline
        suggestionsMiddleContainer.addView(accessory, FrameLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        updateSuggestionContainersVisibility(true)
        if (accessory.isVisible) accessory.reveal()
        val expiry = Runnable { if (editorAccessory === accessory) clearEditorAccessory() }
        editorAccessoryExpiry = expiry
        postDelayed(expiry, (deadline-android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L))
        return accessory.isVisible
    }

    /** Explicit, short-lived BR Context action in the existing suggestion accessory slot. */
    @JvmOverloads
    fun showContextualEditorAccessory(iconId: Int, displayText: String, actionKey: String,
                                      callback: Runnable, showLabel: Boolean = false,
                                      secondaryAction: Runnable? = null, lifecycleOwned: Boolean = false) {
        if ((audioRecoveryKey != null || verifiedEditAccessory) && !actionKey.startsWith("personal:") && !actionKey.startsWith("proton:")) return
        if (displayText.isBlank() || displayText.length > (if (showLabel) 96 else 48) ||
            actionKey.length > 96) {
            clearEditorAccessory()
            return
        }
        if (contextualAccessoryKey == actionKey && editorAccessory?.isShown == true) return
        clearEditorAccessory()
        val mode = Settings.getValues().mToolbarMode
        if (!isShown || isExternalSuggestionVisible || clipboardAccessory?.hasLiveChrome == true ||
            (mode != ToolbarMode.EXPANDABLE && mode != ToolbarMode.SUGGESTION_STRIP) ||
            toolbarContainer.isVisible || isAccessPointMenuShowing() || isPinnedToolbarDragActive ||
            !ClipboardAccessoryPolicy.compactFits(suggestionsMiddleContainer.width, resources.displayMetrics.density)) return
        val binding = helium314.keyboard.latin.databinding.ClipboardSuggestionBinding.inflate(
            LayoutInflater.from(context), suggestionsMiddleContainer, false)
        val accessory = binding.root
        val colors = Settings.getValues().mColors
        accessory.layoutDirection = layoutDirection
        accessory.configure(colors, displayText, false)
        val icon = androidx.core.content.ContextCompat.getDrawable(context, iconId)?.mutate() ?: return
        val size = 22.dpToPx(resources)
        icon.setBounds(0, 0, size, size)
        colors.setColor(icon, ColorType.SUGGESTION_AUTO_CORRECT)
        fun runCurrent(action: Runnable) {
            if (editorAccessory !== accessory || !accessory.isShown || !accessory.hasLiveChrome) return
            val fresh = AccessoryPriorityPolicy.actionIsFresh(android.os.SystemClock.elapsedRealtime(), editorAccessoryDeadline)
            val owner = AccessoryPriorityPolicy.compactOwner(
                !toolbarContainer.isVisible && !isAccessPointMenuShowing() && !isPinnedToolbarDragActive,
                ClipboardAccessoryPolicy.compactFits(suggestionsMiddleContainer.width, resources.displayMetrics.density),
                isExternalSuggestionVisible, clipboardAccessory?.hasLiveChrome == true, true)
            clearEditorAccessory()
            if (fresh && owner == AccessoryPriorityPolicy.CompactOwner.EDITOR) action.run()
        }
        binding.clipboardSuggestionChrome.apply {
            setCompoundDrawablesRelative(icon, null, null, null)
            contentDescription = if (secondaryAction == null) displayText else resources.getString(R.string.open_proton_pass)
            isVisible = ContextualAccessoryActionPolicy.showTrailingAction(
                showPrimaryLabel = showLabel,
                hasDistinctSecondaryAction = secondaryAction != null)
            importantForAccessibility = if (showLabel && secondaryAction == null)
                View.IMPORTANT_FOR_ACCESSIBILITY_NO else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
            if (isVisible) setOnClickListener { runCurrent(secondaryAction ?: callback) }
            else setOnClickListener(null)
        }
        accessory.setCompactMode(!showLabel)
        if (showLabel) binding.clipboardSuggestionPaste.apply {
            contentDescription = displayText
            setOnClickListener { runCurrent(callback) }
        }
        editorAccessory = accessory
        editorAccessoryLabel = 0
        contextualAccessoryKey = actionKey
        editorAccessoryDeadline = if (lifecycleOwned) Long.MAX_VALUE else android.os.SystemClock.elapsedRealtime() + 10_000L
        suggestionsMiddleContainer.addView(accessory, FrameLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        updateSuggestionContainersVisibility(true)
        if (accessory.isVisible) accessory.reveal()
        if (!lifecycleOwned) {
            val expiry = Runnable { if (editorAccessory === accessory) clearEditorAccessory() }
            editorAccessoryExpiry = expiry
            postDelayed(expiry, 10_000L)
        }
    }

    fun showSelectAllAccessory(key: String, callback: Runnable) {
        showContextualEditorAccessory(R.drawable.ic_select_all, resources.getString(R.string.select_all),
            key, callback, lifecycleOwned = true)
    }

    fun showCopyAllAccessory(key: String, callback: Runnable) {
        showContextualEditorAccessory(R.drawable.sym_keyboard_copy_rounded, resources.getString(android.R.string.copy),
            key, callback, lifecycleOwned = true)
    }

    fun clearEditorAccessoryIfLabel(labelId: Int) {
        if (editorAccessoryLabel == labelId) clearEditorAccessory()
    }

    fun clearContextualEditorAccessory() {
        if (contextualAccessoryKey != null) clearEditorAccessory()
    }

    /** Never replace an active provider-protected, verification, or verified edit action. */
    fun blocksSmartSnippet(): Boolean = clipboardAccessory?.let { !it.retired && it.isVerificationCode } == true ||
        verifiedEditAccessory || audioRecoveryProcessing || hasHigherPriorityEditorAccessory()

    fun hasHigherPriorityEditorAccessory(): Boolean =
        editorAccessory != null && contextualAccessoryKey == null &&
            editorAccessoryLabel != R.string.board_context_repaste &&
            (audioRecoveryKey == null || audioRecoveryProcessing)

    fun clearEditorAccessory() {
        val accessory = editorAccessory ?: return
        val wasExclusive = !accessory.compact && accessory.isVisible
        editorAccessory = null
        editorAccessoryLabel = 0
        editorAccessoryDeadline = 0L
        contextualAccessoryKey = null
        audioRecoveryKey = null
        audioRecoveryProcessing = false
        verifiedEditAccessory = false
        verifiedEditReceiptId = 0L
        editorAccessoryExpiry?.let { removeCallbacks(it) }
        editorAccessoryExpiry = null
        suggestionsMiddleContainer.removeView(accessory)
        accessory.retire()
        updateSuggestionContainersVisibility(!toolbarContainer.isVisible)
        if (wasExclusive) getLatinIME()?.requestVisiblePredictionRefresh()
    }

    private fun updateCompactAccessory(show: Boolean) {
        val clip = clipboardAccessory
        val edit = editorAccessory
        val fits = ClipboardAccessoryPolicy.compactFits(suggestionsMiddleContainer.width,
            resources.displayMetrics.density)
        val owner = AccessoryPriorityPolicy.compactOwner(show, fits, isExternalSuggestionVisible,
            clip?.compact == true && clip.hasLiveChrome,
            edit?.hasLiveChrome == true &&
                AccessoryPriorityPolicy.actionIsFresh(android.os.SystemClock.elapsedRealtime(), editorAccessoryDeadline),
            verifiedEditAccessory && clip?.isVerificationCode != true)
        val clipVisible = owner == AccessoryPriorityPolicy.CompactOwner.CLIPBOARD
        if (clip?.compact == true) clip.isVisible = clipVisible
        val editVisible = owner == AccessoryPriorityPolicy.CompactOwner.EDITOR
        edit?.isVisible = editVisible
        if (editVisible) edit?.reveal()
        setPredictionAccessoryMargins(if (clipVisible) clip?.sideWidth ?: 0
            else if (editVisible) edit?.sideWidth ?: 0 else 0)
    }
    private var isPinnedToolbarDragActive = false
    private var isAccessPointMenuOpen = false
    private var pinnedDropPreviewKey: ToolbarKey? = null
    private var pinnedDropPreviewSource: ToolbarDragSource? = null
    private var pinnedDropPreviewRequestedIndex = -1
    private var pinnedDropPreviewIndex = -1
    private val dragTargetScreenLocation = IntArray(2)
    private val pinnedScreenLocation = IntArray(2)
    private val pinnedSlotViewScratch = ArrayList<View>(MAX_PINNED_TOOLBAR_KEYS)
    private var lastPinnedKeysWidth = 0

    init {
        val colors = Settings.getValues().mColors

        // expand key
        toolbarExpandKey?.let {
            val toolbarHeight = min(it.layoutParams.height, resources.getDimension(R.dimen.config_suggestions_strip_height).toInt())
            it.layoutParams.height = toolbarHeight
            it.layoutParams.width = toolbarHeight // we want it square
            colors.setBackground(it, ColorType.STRIP_BACKGROUND) // necessary because background is re-used for defaultToolbarBackground
            colors.setColor(it, ColorType.TOOL_BAR_EXPAND_KEY)
            colors.setColor(it.background, ColorType.TOOL_BAR_EXPAND_KEY_BACKGROUND)
            it.isVisible = false
        }

        // background indicator for pinned keys
        val color = colors.get(ColorType.TOOL_BAR_KEY_ENABLED_BACKGROUND) or -0x1000000 // ignore alpha (in Java this is more readable 0xFF000000)
        enabledToolKeyBackground.colors = intArrayOf(color, Color.TRANSPARENT)
        enabledToolKeyBackground.gradientType = GradientDrawable.RADIAL_GRADIENT
        enabledToolKeyBackground.gradientRadius = resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_height) / 2.1f

        // toolbar keys setup
        findViewById<ImageButton>(R.id.access_point_trigger_btn)?.let {
            setupKey(it, colors)
            applyAlphabetIconTint(it, colors)
            applyBoardToolbarBackground(it, colors)
        }
        suggestionsMiddleContainer.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft)
                updateSuggestionContainersVisibility(!toolbarContainer.isVisible)
        }
        suggestionsStrip.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft && boundEmojiSnapshot != null) {
                removeCallbacks(refreshEmojiWidth)
                post(refreshEmojiWidth)
            }
        }
        val pinnedDropListener = View.OnDragListener { target, event -> onPinnedToolbarDrag(target, event) }
        suggestionsMiddleContainer.setOnDragListener(pinnedDropListener)
        suggestionsStrip.setOnDragListener(pinnedDropListener)
        suggestionsChipScroll.setOnDragListener(pinnedDropListener)
        pinnedKeys.setOnDragListener(pinnedDropListener)

        setupComposePinnedKeys()
        updateKeys()
    }

    @OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
    private fun setupComposePinnedKeys() {
        val owner = ComposeLifecycleOwner()
        owner.start()
        composeLifecycleOwner = owner
        pinnedKeys.setViewTreeLifecycleOwner(owner)
        pinnedKeys.setViewTreeSavedStateRegistryOwner(owner)
        pinnedKeys.setViewTreeViewModelStoreOwner(owner)
        pinnedKeys.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnLifecycleDestroyed(owner))
        pinnedKeys.setContent {
            val slots by slotsState
            val draggingKey by draggingKeyInComposeState
            val keyboardColors = colorsState.value ?: Settings.getValues().mColors
            val isNight = ResourceUtils.isNight(context.resources)
            val version by activatedStateVersion

            val primaryVal = ComposeColor(keyboardColors.get(ColorType.SPECIAL_KEY_BACKGROUND))
            val onPrimaryVal = ComposeColor(keyboardColors.get(if (isNight) ColorType.ACTION_KEY_ICON else ColorType.KEY_TEXT))
            val surfaceVal = ComposeColor(keyboardColors.get(ColorType.KEY_BACKGROUND))
            val onSurfaceVal = ComposeColor(keyboardColors.get(ColorType.KEY_TEXT))

            val themeStyle = keyboardColors.themeStyle
            val isSquareStyle = themeStyle == KeyboardTheme.STYLE_MATERIAL || themeStyle == KeyboardTheme.STYLE_HOLO

            val baseShape = when (themeStyle) {
                KeyboardTheme.STYLE_HOLO -> RoundedCornerShape(0.dp)
                KeyboardTheme.STYLE_MATERIAL -> RoundedCornerShape(8.dp)
                else -> RoundedCornerShape(percent = 50)
            }

            val colorScheme = if (isNight) {
                androidx.compose.material3.darkColorScheme(
                    primary = primaryVal,
                    onPrimary = onPrimaryVal,
                    surface = surfaceVal,
                    onSurface = onSurfaceVal,
                    secondaryContainer = surfaceVal,
                    onSecondaryContainer = onSurfaceVal,
                    surfaceVariant = surfaceVal,
                    onSurfaceVariant = onSurfaceVal,
                    outline = ComposeColor.Transparent,
                    outlineVariant = ComposeColor.Transparent
                )
            } else {
                androidx.compose.material3.lightColorScheme(
                    primary = primaryVal,
                    onPrimary = onPrimaryVal,
                    surface = surfaceVal,
                    onSurface = onSurfaceVal,
                    secondaryContainer = surfaceVal,
                    onSecondaryContainer = onSurfaceVal,
                    surfaceVariant = surfaceVal,
                    onSurfaceVariant = onSurfaceVal,
                    outline = ComposeColor.Transparent,
                    outlineVariant = ComposeColor.Transparent
                )
            }

            val customFontFamily = KeyboardTypeface.customFontFamily()

            MaterialTheme(colorScheme = colorScheme) {
                CompositionLocalProvider(
                    LocalTextStyle provides LocalTextStyle.current.copy(
                        fontFamily = customFontFamily,
                        fontSize = 14.sp
                    )
                ) {
                    val density = LocalDensity.current
                    BoxWithConstraints(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        if (constraints.maxWidth > 0) {
                            val availableWidthPx = constraints.maxWidth
                            val widthDp = remember(slots.size, availableWidthPx) {
                                with(density) { pinnedButtonWidth(slots.size, availableWidthPx).toDp() }
                            }
                            val totalGaps = if (slots.size > 1) slots.size - 1 else 0
                            val minNeededWidth = (8.dp * totalGaps) + 8.dp

                            if (maxWidth >= minNeededWidth) {
                                ButtonGroup(
                                    overflowIndicator = {},
                                    expandedRatio = 0.25f,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp)
                                        .layout { measurable, constraints ->
                                            val relaxedConstraints = constraints.copy(minWidth = 0, minHeight = 0)
                                            val placeable = measurable.measure(relaxedConstraints)
                                            layout(placeable.width, placeable.height) {
                                                placeable.placeRelative(0, 0)
                                            }
                                        },
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                slots.forEachIndexed { index, slot ->
                                    if (slot == ToolbarKey.VOICE) {
                                        return@forEachIndexed
                                    }
                                    if (slot === PinnedDropPlaceholder) {
                                        customItem(
                                            buttonGroupContent = {
                                                Box(
                                                    modifier = Modifier
                                                        .size(width = widthDp, height = 34.dp)
                                                        .background(
                                                            color = surfaceVal.copy(alpha = 0.45f),
                                                            shape = baseShape
                                                        )
                                                        .onGloballyPositioned { coordinates ->
                                                            val bounds = coordinates.boundsInRoot()
                                                            pinnedSlotBounds[index] = PinnedSlotBounds(slot, bounds.left, bounds.right)
                                                        }
                                                )
                                            },
                                            menuContent = {}
                                        )
                                    } else if (slot is ToolbarKey) {
                                        val isSelected = isToolbarKeyActivated(slot)
                                        val isDragging = draggingKey == slot
                                        val resId = KeyboardIconsSet.instance.iconIds[slot.name.lowercase(Locale.US)]
                                        val containerColor = if (isSelected) primaryVal else surfaceVal
                                        val contentColor = if (isSelected) onPrimaryVal else onSurfaceVal

                                        customItem(
                                            buttonGroupContent = {
                                                val interactionSource = remember { MutableInteractionSource() }
                                                val isPressed by interactionSource.collectIsPressedAsState()

                                                val buttonShape = if (isPressed) {
                                                    when (themeStyle) {
                                                        KeyboardTheme.STYLE_HOLO, KeyboardTheme.STYLE_MATERIAL -> RoundedCornerShape(4.dp)
                                                        else -> RoundedCornerShape(8.dp)
                                                    }
                                                } else {
                                                    baseShape
                                                }

                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier
                                                        .size(width = widthDp, height = 34.dp)
                                                        .background(color = containerColor, shape = buttonShape)
                                                        .onGloballyPositioned { coordinates ->
                                                            val bounds = coordinates.boundsInRoot()
                                                            pinnedSlotBounds[index] = PinnedSlotBounds(slot, bounds.left, bounds.right)
                                                        }
                                                        .animateWidth(interactionSource)
                                                        .graphicsLayer {
                                                            alpha = if (isDragging) 0f else 1f
                                                        }
                                                        .combinedClickable(
                                                            interactionSource = interactionSource,
                                                            indication = LocalIndication.current,
                                                            onClick = {
                                                                AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(
                                                                    KeyCode.NOT_SPECIFIED,
                                                                    this@SuggestionStripView,
                                                                    HapticEvent.KEY_PRESS
                                                                )
                                                                val code = getCodeForToolbarKey(slot)
                                                                if (code != KeyCode.UNSPECIFIED) {
                                                                    listener.onCodeInput(code, Constants.SUGGESTION_STRIP_COORDINATE, Constants.SUGGESTION_STRIP_COORDINATE, false)
                                                                }
                                                            },
                                                            onLongClick = {
                                                                AudioAndHapticFeedbackManager.getInstance().performHapticFeedback(
                                                                    this@SuggestionStripView,
                                                                    HapticEvent.KEY_LONG_PRESS
                                                                )
                                                                startPinnedToolbarDragFromCompose(slot)
                                                            }
                                                        )
                                                ) {
                                                    if (resId != null) {
                                                        Icon(
                                                            painter = painterResource(resId),
                                                            contentDescription = slot.name,
                                                            tint = contentColor,
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                    }
                                                }
                                            },
                                            menuContent = {}
                                        )
                                    }
                                }
                            }
                        }
                        }
                    }
                }
            }
        }
    }

    private fun isToolbarKeyActivated(key: ToolbarKey): Boolean {
        val prefs = context.prefs()
        return when (key) {
            ToolbarKey.INCOGNITO -> prefs.getBoolean(Settings.PREF_ALWAYS_INCOGNITO_MODE, Defaults.PREF_ALWAYS_INCOGNITO_MODE)
            ToolbarKey.ONE_HANDED -> Settings.getValues().mOneHandedModeEnabled
            ToolbarKey.SPLIT -> Settings.getValues().mIsSplitKeyboardEnabled
            ToolbarKey.AUTOCORRECT -> Settings.getValues().mAutoCorrectionEnabledPerUserSettings
            else -> true
        }
    }

    private fun startPinnedToolbarDragFromCompose(key: ToolbarKey) {
        draggingKeyInComposeState.value = key
        isPinnedToolbarDragActive = true
        val clipData = ClipData.newPlainText(TOOLBAR_DRAG_CLIP_LABEL, key.name)
        val shadowBuilder = ButtonDragShadowBuilder(context, key)
        pinnedKeys.startDragAndDropCompat(
            clipData,
            shadowBuilder,
            ToolbarDragState(key, ToolbarDragSource.PINNED_ROW, pinnedKeys)
        )
    }

    private lateinit var listener: Listener
    private var startIndexOfMoreSuggestions = 0
    private val layoutHelper = SuggestionStripLayoutHelper(context, attrs, defStyle, wordViews, dividerViews, debugInfoViews)
    private val moreSuggestionsView = moreSuggestionsContainer.findViewById<MoreSuggestionsView>(R.id.more_suggestions_view).apply {
        val slidingListener = object : SimpleOnGestureListener() {
            override fun onScroll(down: MotionEvent?, me: MotionEvent, deltaX: Float, deltaY: Float): Boolean {
                if (down == null) return false
                val dy = me.y - down.y
                return if (!isExternalSuggestionVisible && toolbarContainer.visibility != VISIBLE && deltaY > 0 && dy < (-10).dpToPx(resources)) showMoreSuggestions()
                else false
            }
        }
        gestureDetector = GestureDetector(context, slidingListener)
    }

    // public stuff

    val isShowingMoreSuggestionPanel get() = moreSuggestionsView.isShowingInParent

    /** A connection back to the input method. */
    fun setListener(newListener: Listener, inputView: View) {
        listener = newListener
        moreSuggestionsView.listener = newListener
        moreSuggestionsView.mainKeyboardView = inputView.findViewById(R.id.keyboard_view)
    }

    fun setRtl(isRtlLanguage: Boolean) {
        val newLayoutDirection: Int
        if (!Settings.getValues().mVarToolbarDirection)
            newLayoutDirection = LAYOUT_DIRECTION_LOCALE
        else {
            newLayoutDirection = if (isRtlLanguage) LAYOUT_DIRECTION_RTL else LAYOUT_DIRECTION_LTR
            direction = if (isRtlLanguage) -1 else 1
            toolbarExpandKey?.scaleX = (if (toolbarContainer.visibility != VISIBLE) 1f else -1f) * direction
        }
        layoutDirection = newLayoutDirection
        suggestionsStrip.layoutDirection = newLayoutDirection
        suggestionsChipStrip.layoutDirection = newLayoutDirection
        pinnedKeys.layoutDirection = newLayoutDirection
        clipboardAccessory?.layoutDirection = newLayoutDirection
        editorAccessory?.layoutDirection = newLayoutDirection
    }

    fun setToolbarVisibility(toolbarVisible: Boolean) {
        toolbarContainer.isVisible = false
        val isMenuOpen = isAccessPointMenuShowing()
        setAccessPointIcon(isMenuOpen = isMenuOpen)
        updateSuggestionContainersVisibility(true)

        if (DEBUG_SUGGESTIONS) {
            for (view in debugInfoViews) {
                view.visibility = if (suggestionsStrip.isVisible) VISIBLE else GONE
            }
        }

        toolbarExpandKey?.scaleX = direction.toFloat()
    }

    fun showPinnedToolbarKeys() {
        toolbarContainer.isVisible = false
        populatePinnedKeys()
        setAccessPointMenuOpen(true)
    }

    fun setAccessPointMenuOpen(isOpen: Boolean) {
        setAccessPointIcon(isMenuOpen = isOpen)
    }

    private fun hasSessionRecall(words: SuggestedWords): Boolean =
        (0 until words.size()).any { words.getInfo(it).isKindOf(SuggestedWordInfo.KIND_SESSION_RECALL) }

    private fun hasAttachedPredictionSlots(): Boolean =
        !isExternalSuggestionVisible && suggestionsStrip.isVisible &&
            !shouldUseChipSuggestions() && suggestionsStrip.childCount == 5 &&
            (0..2).all { index ->
                val child = suggestionsStrip.getChildAt(index * 2)
                child === wordViews[index] || (index == emojiSlot() && child === contextEmojiRegion)
            }

    // The group occupies the physical right region, including on RTL layouts.
    private fun emojiSlot(): Int =
        if (suggestionsStrip.layoutDirection == View.LAYOUT_DIRECTION_RTL) 0 else 2

    private fun hasAttachedMotionSlots(): Boolean = hasAttachedPredictionSlots() &&
        (0..2).all { suggestionsStrip.getChildAt(it * 2) === wordViews[it] }

    private fun liveEmojiEditor(snapshot: SuggestedWords): EditorInfo? {
        val ime = LatinIME.getInstance() ?: return null
        val editor = ime.currentInputEditorInfo ?: return null
        if (!Settings.getValues().mSuggestEmojis || !snapshot.mEmojiStripEvaluated || snapshot.mEmojiSuggestionEditor !== editor ||
            snapshot.mIsObsoleteSuggestions || !BrSuggestionBrain.isEligible(ime, editor, Settings.getValues()))
            return null
        return editor
    }

    private fun resetEmojiOpportunity() {
        opportunityEditor = null
        opportunityChoices = emptyList()
        opportunitySince = 0L
        opportunityContinued = false
    }

    private fun declineEmojiOpportunity() {
        val snapshot = boundEmojiSnapshot
        val editor = opportunityEditor
        val ime = LatinIME.getInstance()
        if (snapshot != null && editor != null && ime != null &&
            liveEmojiEditor(snapshot) === editor && isShown && suggestionsStrip.isVisible &&
            !ime.isVoiceRecoveryDeviceLocked() && SystemClock.elapsedRealtime() - opportunitySince >= 650L) {
            BrSuggestionBrain.noteEmojiOpportunityDeclined(context, ime, editor, Settings.getValues())
            PredictionDiagnostics.emojiOpportunity(false)
        }
        resetEmojiOpportunity()
    }

    /** Only a real ordinary letter edit can turn a visible opportunity into a pass. */
    fun noteEmojiOpportunityContinued() {
        continuationEmojiPicks = emptyList()
        if (opportunityEditor != null && isShown && suggestionsStrip.isVisible)
            opportunityContinued = true
    }

    private fun revokeEmojiTargets(clearText: Boolean = false) {
        emojiBindingEpoch++
        contextEmojiCells.forEach {
            it.cancelPendingInputEvents()
            it.isEnabled = false
            it.tag = null
            if (clearText) {
                it.text = ""
                it.contentDescription = null
            }
        }
        resetEmojiOpportunity()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun obtainEmojiRegion(): LinearLayout {
        contextEmojiRegion?.let { return it }
        val group = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isBaselineAligned = false
            clipChildren = true
        }
        repeat(3) { index ->
            if (index > 0) {
                val divider = View(context).apply {
                    setBackgroundColor(if (KeyboardTheme.isDarkThemeActive(context))
                        0x6AFFFFFF else 0x56000000)
                }
                group.addView(divider, LinearLayout.LayoutParams(1.dpToPx(resources),
                    20.dpToPx(resources)))
                contextEmojiDividers.add(divider)
            }
            val cell = TextView(context, null, R.attr.suggestionWordStyle).apply {
                gravity = Gravity.CENTER
                includeFontPadding = false
                setSingleLine(true)
                setPadding(0, 0, 0, 0)
                minimumWidth = 0
                minWidth = 0
                isEnabled = false
                Settings.getValues().mColors.setBackground(this, ColorType.STRIP_BACKGROUND)
            }
            var downEpoch = -1L
            cell.setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { downEpoch = emojiBindingEpoch; false }
                    MotionEvent.ACTION_UP -> downEpoch != emojiBindingEpoch
                    MotionEvent.ACTION_CANCEL -> { downEpoch = -1L; false }
                    else -> false
                }
            }
            cell.setOnClickListener {
                val snapshot = boundEmojiSnapshot ?: return@setOnClickListener
                val info = cell.tag as? SuggestedWordInfo ?: return@setOnClickListener
                val ime = LatinIME.getInstance() ?: return@setOnClickListener
                val continuing = continuationEmojiPicks.isNotEmpty() && ime.hasVerifiedEmojiContinuation(false)
                if (!cell.isEnabled || !cell.isShown || snapshot !== suggestedWords ||
                    (!continuing && liveEmojiEditor(snapshot) == null) ||
                    (continuing && !ime.hasVerifiedEmojiContinuation(true)) ||
                    !Settings.getValues().mSuggestEmojis || ime.isVoiceRecoveryDeviceLocked() ||
                    heldBackspaceFrame || hasExclusivePredictionAccessory() ||
                    layoutHelper.isLiveGesturePresentation()) return@setOnClickListener
                val visiblePicks = contextEmojiCells.mapNotNull { it.tag as? SuggestedWordInfo }
                PredictionDiagnostics.emojiOpportunity(true)
                revokeEmojiTargets()
                AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(
                    KeyCode.NOT_SPECIFIED, this, HapticEvent.KEY_PRESS)
                listener.pickSuggestionManually(info)
                if (ime.hasVerifiedEmojiContinuation(false)) {
                    continuationEmojiPicks = visiblePicks
                    refreshContextEmojiRegion(false)
                    val stop = ime.prefersStopEmojiContinuation()
                    val preferred = ime.preferredEmojiSequenceNext()
                    if (stop || preferred != null) {
                        val accessibility = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
                        val delay = if (android.os.Build.VERSION.SDK_INT >= 29)
                            accessibility?.getRecommendedTimeoutMillis(650, AccessibilityManager.FLAG_CONTENT_CONTROLS) ?: 650
                            else 650
                        val finish = object : Runnable {
                            override fun run() {
                                if (continuationEmojiPicks !== visiblePicks || !isShown ||
                                    !ime.hasVerifiedEmojiContinuation(false)) return
                                if (contextEmojiCells.any { it.isPressed || it.isAccessibilityFocused }) {
                                    postDelayed(this, 650)
                                    return
                                }
                                if (stop) {
                                    continuationEmojiPicks = emptyList()
                                    refreshContextEmojiRegion(false)
                                } else if (preferred != null && visiblePicks.none { it.mWord == preferred }) {
                                    // Replace only an unused cell. Keep the selected target fixed.
                                    val index = visiblePicks.indexOfLast { it.mWord != info.mWord }
                                    if (index >= 0 && wordViews[emojiSlot()].paint.hasGlyph(preferred)) {
                                        val updated = visiblePicks.toMutableList()
                                        updated[index] = Suggest.useDefaultEmojiSkinTone(SuggestedWordInfo(
                                            preferred, "", 0, SuggestedWordInfo.KIND_PREDICTION,
                                            Dictionary.DICTIONARY_HARDCODED, SuggestedWordInfo.NOT_AN_INDEX,
                                            SuggestedWordInfo.NOT_A_CONFIDENCE))
                                        continuationEmojiPicks = updated
                                        refreshContextEmojiRegion(false)
                                    }
                                }
                            }
                        }
                        postDelayed(finish, delay.toLong())
                    }
                } else continuationEmojiPicks = emptyList()
            }
            group.addView(cell, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
            contextEmojiCells.add(cell)
        }
        contextEmojiRegion = group
        return group
    }

    private fun refreshContextEmojiRegion(newSnapshot: Boolean) {
        val snapshot = boundEmojiSnapshot ?: return
        if (snapshot !== suggestedWords || !hasAttachedPredictionSlots()) return
        val mounted = contextEmojiRegion?.parent === suggestionsStrip
        val ime = LatinIME.getInstance()
        val continuing = continuationEmojiPicks.isNotEmpty() && ime != null &&
            ime.hasVerifiedEmojiContinuation(false) && Settings.getValues().mSuggestEmojis &&
            BrSuggestionBrain.isEligible(ime, ime.currentInputEditorInfo, Settings.getValues())
        if (!continuing) continuationEmojiPicks = emptyList()
        if (!mounted && snapshot.mStripEmojiCandidates.isEmpty() && !continuing) return
        val editor = if (continuing) ime?.currentInputEditorInfo else liveEmojiEditor(snapshot)
        val slot = emojiSlot()
        val target = wordViews[slot]
        val targetIndex = target.tag as? Int
        val targetInfo = targetIndex?.takeIf { it in 0 until snapshot.size() }?.let { snapshot.getInfo(it) }
        // Keep literal, correction, recall, shortcuts and application actions accessible.
        // Only a plain prediction can yield its region to contextual emoji.
        val protectedTarget = targetInfo?.let {
            !it.isKindOf(SuggestedWordInfo.KIND_PREDICTION) || it.isEmoji()
        } == true
        val hasTextWord = (0..2).filter { it != slot }.any { i ->
            val index = wordViews[i].tag as? Int
            index != null && index in 0 until snapshot.size() && !snapshot.getInfo(index).isEmoji()
        }
        val width = layoutHelper.emojiRegionWidth(suggestionsStrip, slot)
        val touch = (context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager)
            ?.isTouchExplorationEnabled == true
        val limit = if (editor != null && !protectedTarget && hasTextWord && !DEBUG_SUGGESTIONS &&
            !heldBackspaceFrame && !hasExclusivePredictionAccessory() && !layoutHelper.isLiveGesturePresentation())
            EmojiStripPolicy.visibleCount(snapshot.mStripEmojiCandidates.size, width,
                resources.displayMetrics.density, resources.configuration.fontScale, touch)
        else 0
        val picks = if (continuing && editor != null && !protectedTarget && !DEBUG_SUGGESTIONS &&
            !heldBackspaceFrame && !hasExclusivePredictionAccessory() && !layoutHelper.isLiveGesturePresentation()) {
            val count = EmojiStripPolicy.visibleCount(continuationEmojiPicks.size, width,
                resources.displayMetrics.density, resources.configuration.fontScale, touch)
            continuationEmojiPicks.take(count).filter { target.paint.hasGlyph(it.mWord) }
        } else snapshot.mStripEmojiCandidates.asSequence().take(limit).map { emoji ->
            Suggest.useDefaultEmojiSkinTone(SuggestedWordInfo(emoji, "", 0,
                SuggestedWordInfo.KIND_PREDICTION, Dictionary.DICTIONARY_HARDCODED,
                SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE))
        }.filter { it.isEmoji() && target.paint.hasGlyph(it.mWord) }.distinctBy { it.mWord }.toList()
        val choices = picks.map { it.mWord }
        if (newSnapshot && opportunityEditor === editor && opportunityContinued &&
            choices != opportunityChoices && snapshot.mStripEmojiCandidates.none { it in opportunityChoices }) {
            declineEmojiOpportunity()
        }
        val retainOpportunity = opportunityEditor === editor && choices == opportunityChoices &&
            choices.isNotEmpty()
        if (!retainOpportunity) resetEmojiOpportunity()
        emojiBindingEpoch++
        if (picks.isEmpty()) {
            revokeEmojiTargets(true)
            if (mounted) {
                val group = contextEmojiRegion!!
                val params = group.layoutParams
                suggestionsStrip.removeView(group)
                suggestionsStrip.addView(target, slot * 2, params)
                startIndexOfMoreSuggestions = nativeMoreStart
                layoutHelper.setContextEmojiMoreAvailable(nativeMoreStart < snapshot.size())
            }
        } else {
            val group = obtainEmojiRegion()
            if (!mounted) {
                val params = target.layoutParams
                suggestionsStrip.removeView(target)
                suggestionsStrip.addView(group, slot * 2, params)
            }
            contextEmojiCells.forEachIndexed { i, cell ->
                val info = picks.getOrNull(i)
                cell.cancelPendingInputEvents()
                cell.isVisible = info != null
                cell.isEnabled = info != null
                cell.text = info?.mWord.orEmpty()
                cell.contentDescription = info?.mWord
                cell.tag = info
            }
            contextEmojiDividers.forEachIndexed { i, divider -> divider.isVisible = i < picks.size - 1 }
            startIndexOfMoreSuggestions = targetIndex?.let { min(nativeMoreStart, it) } ?: nativeMoreStart
            layoutHelper.setContextEmojiMoreAvailable(startIndexOfMoreSuggestions < snapshot.size())
            if (!retainOpportunity && isShown) {
                opportunityEditor = editor
                opportunityChoices = choices
                opportunitySince = SystemClock.elapsedRealtime()
            }
        }
        PredictionDiagnostics.emojiStrip(picks.size, width,
            (suggestionsStrip.layoutParams as FrameLayout.LayoutParams).marginStart)
    }

    /**
     * Live swipe chrome is a presentation state, not a decoder confidence signal.
     * The empty gesture-start callback deliberately retains native predictions.
     */
    fun setGestureStripMotionActive(active: Boolean) {
        val next = active && KeyboardMotionSpec.isIos27(context)
        if (layoutHelper.isLiveGesturePresentation() == next) return
        val attached = wordMotionHasEditorFrame && hasAttachedMotionSlots() &&
            !suggestedWords.isEmpty && !suggestedWords.isPunctuationSuggestions &&
            !hasSessionRecall(suggestedWords)
        val before = if (attached) wordMorph.capture(wordViews,
            layoutHelper.isCenterChromeActive(suggestedWords, wordViews[1].tag as? Int)) else null
        layoutHelper.setLiveGesturePresentation(next)
        if (next && contextEmojiRegion?.parent === suggestionsStrip) {
            revokeEmojiTargets()
            refreshContextEmojiRegion(false)
        }
        if (!attached) return
        val target = layoutHelper.isCenterChromeActive(suggestedWords, wordViews[1].tag as? Int)
        layoutHelper.applyCenterChrome(context, suggestionsStrip, target)
        if (before != null) wordMorph.morph(before, wordViews, target,
            layoutHelper.getConfidencePillFillColor(),
            layoutHelper.getConfidencePillVerticalInset().toFloat(), false)
    }

    enum class BindingDisposition { BOUND, DEFERRED, REJECTED, CLEARED }
    private var bindingGeneration = 0L

    fun setSuggestions(suggestions: SuggestedWords, isRtlLanguage: Boolean): BindingDisposition {
        val generation = ++bindingGeneration
        // Only a real typed prefix can compact a prominent ordinary clipboard
        // card. Startup and asynchronous next-word results retain ownership.
        val realTyping = suggestions.mInputStyle == SuggestedWords.INPUT_STYLE_TYPING &&
            !suggestions.mTypedWordInfo?.mWord.isNullOrEmpty()
        if (realTyping && clipboardAccessory?.isSmartSnippet != true &&
            clipboardAccessory?.isVerificationCode != true && !isExternalSuggestionVisible) {
            hasTypedInCurrentSession = true
            if (clipboardAccessory?.compact == false) moveClipboardToCompact()
        }
        if (!suggestions.isEmpty || suggestions.mInputStyle != SuggestedWords.INPUT_STYLE_UPDATE_BATCH) {
            typingPredictionInFlight = false
            removeCallbacks(expireTypingPredictionFrame)
        }
        // An asynchronous startup or next-word response is not a typing action.
        // Do not collapse a fresh full capsule before the user can see it.
        val accessory = clipboardAccessory
        if (accessory != null && !accessory.retired && !accessory.compact &&
            (accessory.isSmartSnippet || accessory.isVerificationCode || accessory.prefersProminent &&
                ClipboardAccessoryPolicy.keepFullForIdle(hasTypedInCurrentSession, suggestions.mInputStyle))) return BindingDisposition.DEFERRED
        heldBackspaceFrame = false
        if (suggestions.mInputStyle == SuggestedWords.INPUT_STYLE_UPDATE_BATCH ||
            suggestions.mInputStyle == SuggestedWords.INPUT_STYLE_TAIL_BATCH)
            hasTypedInCurrentSession = true
        // Expiring recall text must never survive in an outgoing overlay or
        // delayed visual hold, even when native tap targets have been revoked.
        val recallBoundary = hasSessionRecall(suggestedWords) || hasSessionRecall(suggestions)
        val previousWords = if (recallBoundary || !wordMotionHasEditorFrame || !hasAttachedMotionSlots()) {
            wordMorph.cancel(wordViews)
            null
        } else wordMorph.capture(wordViews,
            layoutHelper.isCenterChromeActive(
                suggestedWords, wordViews.getOrNull(1)?.tag as? Int))
        val previousDirection = direction
        if (suggestions.mInputStyle == SuggestedWords.INPUT_STYLE_TYPING &&
            !suggestions.mTypedWordInfo?.mWord.isNullOrEmpty()) {
            hasTypedInCurrentSession = true
        }
        val hasMultipleEmojiCandidates = suggestions.size() > 1
            && (0 until suggestions.size()).count { suggestions.getInfo(it).isEmoji() } > 1
        val service = LatinIME.getInstance()
        val eligibleEditor = EmojiContextEligibility.isEligible(
            service?.currentInputEditorInfo, Settings.getValues().mIncognitoModeEnabled)
        val stripUpdateStarted = if (eligibleEditor) BrainPerformanceMetrics.begin() else 0L
        val suggestionsForStrip = if (suggestions.mEmojiStripEvaluated) {
            suggestions.forContextEmojiStrip()
        } else if (
            eligibleEditor
                && !suggestions.isEmpty
                && !suggestions.isPunctuationSuggestions
                && hasMultipleEmojiCandidates
        ) {
            // No Binder surrounding-text query on this keystroke-hot path.
            // The deterministic scorer only prioritizes already emitted Emoji;
            // all ordinary text candidates retain their visible slots.
            val contextual = if (suggestions.mEmojiSuggestionEditor === service?.currentInputEditorInfo)
                suggestions.mRankedEmojiCandidates else emptyList()
            val adaptive = EmojiPalettesView.AdaptiveEmojiEngine.getFastRowEmojis(context, 48)
            val rankedEmojis = (contextual + adaptive).distinct()
            layoutHelper.prioritizeEmojiSideSuggestions(suggestions, rankedEmojis)
        } else {
            suggestions
        }
        val wasAttachedStrip = hasAttachedPredictionSlots()
        val wasAttachedChips = !isExternalSuggestionVisible && suggestionsChipScroll.isVisible &&
            shouldUseChipSuggestions() && suggestionsChipStrip.childCount > 0
        val previousLayoutDirection = suggestionsStrip.layoutDirection
        // Preserve the bound accessory through transient empty decoder results;
        // the normal word-row clear must not detach its action receipt.
        moveClipboardToCompact()
        isExternalSuggestionVisible = false
        setRtl(isRtlLanguage)
        suggestedWords = suggestionsForStrip
        updateSuggestionContainersVisibility(true)
        val reusedIndex = if (wasAttachedStrip && suggestionsStrip.isVisible &&
            previousLayoutDirection == suggestionsStrip.layoutDirection &&
            !shouldUseChipSuggestions(suggestedWords)) {
            layoutHelper.updateAttachedWordSlots(context, suggestedWords, suggestionsStrip, contextEmojiRegion)
        } else if (wasAttachedChips && suggestionsChipScroll.isVisible &&
            previousLayoutDirection == suggestionsStrip.layoutDirection &&
            shouldUseChipSuggestions(suggestedWords)) {
            layoutHelper.updateAttachedChips(context, suggestedWords, suggestionsChipStrip)
        } else -1
        if (reusedIndex >= 0) {
            startIndexOfMoreSuggestions = reusedIndex
            dismissMoreSuggestionsPanel()
            clearWordDeleteActions()
            wordViews.forEach { it.setOnTouchListener(null) }
        } else {
            clear()
            updateSuggestionContainersVisibility(true)
            startIndexOfMoreSuggestions =
                if (!shouldShowSuggestionContent(suggestedWords)) {
                    suggestedWords.size()
                } else if (shouldUseChipSuggestions(suggestedWords)) {
                    suggestionsChipScroll.scrollTo(0, 0)
                    layoutHelper.layoutChipsAndReturnStartIndexOfMoreSuggestions(
                        context, suggestedWords, suggestionsChipStrip
                    )
                } else {
                    layoutHelper.layoutAndReturnStartIndexOfMoreSuggestions(
                        context, suggestedWords, suggestionsStrip, this
                    )
                }
        }
        nativeMoreStart = startIndexOfMoreSuggestions
        boundEmojiSnapshot = suggestedWords
        refreshContextEmojiRegion(true)
        updateKeys()
        val chips = shouldUseChipSuggestions(suggestedWords)
        if (previousWords != null && wasAttachedStrip && hasAttachedMotionSlots() && reusedIndex >= 0 && !chips &&
            hasTypedInCurrentSession && previousDirection == direction &&
            (suggestionsStrip.isVisible || suggestionsChipScroll.isVisible) &&
            !suggestedWords.isPunctuationSuggestions && !isExternalSuggestionVisible) {
            val confident = layoutHelper.isCenterChromeActive(
                suggestedWords, wordViews.getOrNull(1)?.tag as? Int)
            wordMorph.morph(previousWords, wordViews, confident,
                layoutHelper.getConfidencePillFillColor(),
                layoutHelper.getConfidencePillVerticalInset().toFloat(), chips)
        }
        else wordMorph.cancel(wordViews)
        wordMotionHasEditorFrame = !recallBoundary && !suggestedWords.isEmpty &&
            !suggestedWords.isPunctuationSuggestions && hasAttachedMotionSlots()
        if (shouldShowSuggestionContent(suggestedWords) &&
            (suggestionsStrip.isVisible || suggestionsChipScroll.isVisible)) {
            doOnPreDraw {
                if (generation != bindingGeneration || !isAttachedToWindow) return@doOnPreDraw
                val visible = android.graphics.Rect()
                val row = if (suggestionsChipScroll.isVisible) suggestionsChipScroll else suggestionsStrip
                var ancestor: View? = row
                var opaque = true
                while (ancestor != null) {
                    if (ancestor.alpha <= 0f || ancestor.visibility != View.VISIBLE) opaque = false
                    ancestor = ancestor.parent as? View
                }
                val usable = opaque && row.isShown && row.width > 0 && row.height > 0 &&
                    row.getGlobalVisibleRect(visible) && !visible.isEmpty
                helium314.keyboard.latin.utils.PredictionTrace.stage(
                    if (usable) helium314.keyboard.latin.utils.PredictionTrace.Stage.PRE_DRAW_READY
                    else helium314.keyboard.latin.utils.PredictionTrace.Stage.PRE_DRAW_HIDDEN)
                if (usable) {
                    val typed = suggestedWords.mTypedWordInfo?.mWord
                    val alternative = wordViews.any { slot ->
                        val index = slot.tag as? Int
                        val bounds = android.graphics.Rect()
                        index != null && index in 0 until suggestedWords.size() &&
                            slot.isEnabled && slot.isShown && slot.alpha > 0f &&
                            slot.getGlobalVisibleRect(bounds) && !bounds.isEmpty &&
                            suggestedWords.getInfo(index).mWord != typed
                    }
                    if (alternative) {
                        helium314.keyboard.latin.utils.PredictionTrace.stage(
                            helium314.keyboard.latin.utils.PredictionTrace.Stage.PRE_DRAW_ALTERNATIVE)
                        BrainPerformanceMetrics.recordKeyToSuggestionPreDraw()
                    }
                }
            }
        }
        if (stripUpdateStarted > 0) {
            BrainPerformanceMetrics.end(BrainPerformanceMetrics.Stage.STRIP_UPDATE,
                stripUpdateStarted)
        }
        val disposition = if (suggestions.isEmpty) BindingDisposition.CLEARED else BindingDisposition.BOUND
        helium314.keyboard.latin.utils.PredictionTrace.stage(
            if (suggestions.isEmpty) helium314.keyboard.latin.utils.PredictionTrace.Stage.CLEARED
            else helium314.keyboard.latin.utils.PredictionTrace.Stage.BOUND)
        return disposition
    }

    /** Contextual Emoji order from the exact current native suggestion/editor snapshot. */
    fun contextualEmojiCandidates(editorInfo: android.view.inputmethod.EditorInfo): List<String> {
        val snapshot = suggestedWords
        return if (snapshot.mEmojiSuggestionEditor === editorInfo)
            snapshot.mRankedEmojiCandidates else emptyList()
    }

    /**
     * A context lookup can briefly have no next-word result at a word boundary.
     * Keep the previous visual frame for one transition budget, but revoke ALL
     * stale click targets immediately. Real results always rebind them.
     */
    /** Standard word slots only: leave the last readable row visible, but make it inert. */
    fun holdBackspaceFrame(): Boolean {
        if (!hasAttachedPredictionSlots() || !suggestionsStrip.isVisible ||
            shouldUseChipSuggestions() || suggestedWords.isPunctuationSuggestions) return false
        if (heldBackspaceFrame) return true
        heldBackspaceFrame = holdUnselectablePredictions()
        return heldBackspaceFrame
    }

    fun hasHeldBackspaceFrame(): Boolean = heldBackspaceFrame && !isExternalSuggestionVisible

    /** Only discard the inert deletion row, never a provider or newly rebound words. */
    fun discardHeldBackspaceFrame(): Boolean {
        if (!hasHeldBackspaceFrame()) return false
        heldBackspaceFrame = false
        suggestedWords = SuggestedWords.getEmptyInstance()
        clear()
        for (word in wordViews) {
            word.text = null
            word.tag = null
            word.isEnabled = false
        }
        return true
    }

    fun holdUnselectablePredictions(): Boolean {
        if (isExternalSuggestionVisible || isShowingMoreSuggestionPanel ||
            suggestedWords.isEmpty || hasSessionRecall(suggestedWords) ||
            (!suggestionsStrip.isVisible && !suggestionsChipScroll.isVisible)) return false
        val attached = KeyboardMotionSpec.isIos27(context) &&
            wordMotionHasEditorFrame && hasAttachedMotionSlots()
        val before = if (attached) wordMorph.capture(wordViews,
            layoutHelper.isCenterChromeActive(suggestedWords, wordViews[1].tag as? Int)) else null
        wordMorph.cancel(wordViews)
        layoutHelper.setLiveGesturePresentation(false)
        revokeEmojiTargets(true)
        boundEmojiSnapshot = null
        for (word in wordViews) {
            word.tag = null
            word.isEnabled = false
        }
        if (attached) {
            // The old words are display-only during a native prediction gap; no stale
            // correction highlight or glyph overlay may carry through that boundary.
            layoutHelper.applyCenterChrome(context, suggestionsStrip, false)
            if (before != null) wordMorph.morph(before.copy(slots = emptyList()), wordViews, false,
                layoutHelper.getConfidencePillFillColor(),
                layoutHelper.getConfidencePillVerticalInset().toFloat(), false)
        }
        return true
    }

    fun setExternalSuggestionView(view: View?, addCloseButton: Boolean) {
        val recoveryOwnsOptional = audioRecoveryKey != null && view is ClipboardAccessoryView &&
            !view.isVerificationCode && !addCloseButton
        if (view != null && !recoveryOwnsOptional) clearEditorAccessory()
        if (view is ClipboardAccessoryView && !view.retired && !addCloseButton) {
            val same = clipboardAccessory === view
            if (same && view.parent === suggestionsStrip && !view.compact) {
                updateSuggestionContainersVisibility(true)
                return
            }
            if (!same) {
                clearClipboardAccessory()
                clipboardAccessory = view
                view.onAccessoryChanged = {
                    if (clipboardAccessory === view) {
                        if (view.retired) clearClipboardAccessory()
                        updateSuggestionContainersVisibility(!toolbarContainer.isVisible)
                    }
                }
            }
            // A neutral fallback following the existing 164ms display-only hold
            // must not retain disabled words indefinitely. Re-expand the same
            // bound view when there are no live word targets; never renew timers.
            val liveWords = wordViews.any { it.isEnabled && it.tag is Int }
            if (recoveryOwnsOptional || (!view.isSmartSnippet && !view.isVerificationCode && ClipboardAccessoryPolicy.preferCompact(hasTypedInCurrentSession,
                    shouldShowSuggestionContent(), liveWords, isExternalSuggestionVisible))) {
                moveClipboardToCompact()
                updateSuggestionContainersVisibility(true)
                return
            }
            (view.parent as? ViewGroup)?.removeView(view)
            view.setCompactMode(false)
            view.isVisible = true
            setPredictionAccessoryMargins(0)
            wordMorph.cancel(wordViews)
            clear()
            isExternalSuggestionVisible = true
            suggestionsStrip.addView(view, LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            updateSuggestionContainersVisibility(true)
            view.reveal()
            if (Settings.getValues().mAutoHideToolbar) setToolbarVisibility(false)
            return
        }
        // Provider-owned external content is exclusive.
        clearClipboardAccessory()
        wordMorph.cancel(wordViews)
        clear()
        if (view == null) {
            isExternalSuggestionVisible = false
            updateSuggestionContainersVisibility(true)
            return
        }
        isExternalSuggestionVisible = true
        updateSuggestionContainersVisibility(true)

        if (addCloseButton) {
            val wrapper = LinearLayout(context).apply {
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
            }
            wrapper.addView(view, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            suggestionsStrip.addView(wrapper)

            val closeButton = createToolbarKey(context, ToolbarKey.CLOSE_HISTORY)
            closeButton.layoutParams = toolbarKeyLayoutParams
            setupKey(closeButton, Settings.getValues().mColors)
            closeButton.setOnClickListener {
                listener.removeExternalSuggestions()
            }
            suggestionsStrip.addView(closeButton)
        } else {
            suggestionsStrip.doOnNextLayout {
                val maxPillWidth = suggestionsStrip.width
                if (maxPillWidth > 0 && view.width > maxPillWidth) {
                    view.layoutParams = LinearLayout.LayoutParams(maxPillWidth, LayoutParams.MATCH_PARENT)
                }
            }
            suggestionsStrip.addView(view)
        }

        if (Settings.getValues().mAutoHideToolbar) setToolbarVisibility(false)
    }

    fun setMoreSuggestionsHeight(remainingHeight: Int) {
        layoutHelper.setMoreSuggestionsHeight(remainingHeight)
    }

    fun dismissMoreSuggestionsPanel() {
        moreSuggestionsView.dismissPopupKeysPanel()
    }

    // overrides: necessarily public, but not used from outside

    private var toolbarKeysDirty = false
    private val refreshToolbarKeys = Runnable {
        if (isAttachedToWindow && isShown && windowVisibility == VISIBLE) {
            toolbarKeysDirty = false
            updateKeys()
        }
    }

    override fun onSharedPreferenceChanged(prefs: SharedPreferences, key: String?) {
        activatedStateVersion.value++
        setToolbarButtonsActivatedStateOnPrefChange(toolbar, key)
        if (key == Settings.PREF_ALWAYS_INCOGNITO_MODE
            || key == Settings.PREF_PINNED_TOOLBAR_KEYS
            || key == Settings.PREF_PERSISTENT_TOOLBAR_KEY) {
            toolbarKeysDirty = true
            removeCallbacks(refreshToolbarKeys)
            if (isAttachedToWindow && isShown && windowVisibility == VISIBLE)
                postDelayed(refreshToolbarKeys, 10)
        }
    }

    override fun onVisibilityChanged(view: View, visibility: Int) {
        super.onVisibilityChanged(view, visibility)
        // workaround for a bug with inline suggestions views that just keep showing up otherwise, https://github.com/HeliBorg/HeliBoard/pull/386
        if (view === this)
            updateSuggestionContainersVisibility(visibility == VISIBLE && !toolbarContainer.isVisible)
    }

    private fun getLatinIME(): helium314.keyboard.latin.LatinIME? {
        var ctx = context
        while (ctx is android.content.ContextWrapper) {
            if (ctx is helium314.keyboard.latin.LatinIME) return ctx
            ctx = ctx.baseContext
        }
        return ctx as? helium314.keyboard.latin.LatinIME
    }

    override fun onAttachedToWindow() {
        val latinIME = getLatinIME()
        if (latinIME != null) {
            val root = rootView
            if (root != null) {
                root.setViewTreeLifecycleOwner(latinIME)
                root.setViewTreeSavedStateRegistryOwner(latinIME)
                root.setViewTreeViewModelStoreOwner(latinIME)
            }
            setViewTreeLifecycleOwner(latinIME)
            setViewTreeSavedStateRegistryOwner(latinIME)
            setViewTreeViewModelStoreOwner(latinIME)
        }
        super.onAttachedToWindow()
        context.prefs().registerOnSharedPreferenceChangeListener(this)
        toolbarKeysDirty = true
        if (composeLifecycleOwner == null) {
            setupComposePinnedKeys()
        } else {
            composeLifecycleOwner?.start()
        }
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (!isVisible) {
            revokeEmojiTargets(true)
            boundEmojiSnapshot = null
            removeCallbacks(refreshEmojiWidth)
            removeCallbacks(refreshToolbarKeys)
            finishTypingPredictionFrame()
            wordMorph.cancel(wordViews)
        } else if (toolbarKeysDirty) {
            removeCallbacks(refreshToolbarKeys)
            post(refreshToolbarKeys)
        }
    }

    override fun onDetachedFromWindow() {
        context.prefs().unregisterOnSharedPreferenceChangeListener(this)
        revokeEmojiTargets(true)
        boundEmojiSnapshot = null
        removeCallbacks(refreshEmojiWidth)
        removeCallbacks(refreshToolbarKeys)
        finishTypingPredictionFrame()
        discardHeldBackspaceFrame()
        clearEditorAccessory()
        clearClipboardAccessory()
        wordMotionHasEditorFrame = false
        layoutHelper.setLiveGesturePresentation(false)
        wordMorph.cancel(wordViews)
        super.onDetachedFromWindow()
        isAccessPointMenuOpen = false
        composeLifecycleOwner?.stop()
        dismissMoreSuggestionsPanel()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        post {
            if (isAttachedToWindow) {
                recordPredictionGeometry()
                if (::listener.isInitialized)
                    (listener as? helium314.keyboard.latin.LatinIME)?.refreshAudioRecoveryAccessory()
            }
        }
        // Called by the framework when the size is known. Show the important notice if applicable.
        // This may be overridden by showing suggestions later, if applicable.
        pinnedKeys.post {
            val width = pinnedKeys.width
            if (width > 0 && width != lastPinnedKeysWidth && !isPinnedToolbarDragActive) {
                lastPinnedKeysWidth = width
                populatePinnedKeys()
                updateSuggestionContainersVisibility(!toolbarContainer.isVisible)
            }
        }
    }

    override fun dispatchPopulateAccessibilityEvent(event: AccessibilityEvent): Boolean {
        // Don't populate accessibility event with suggested words and voice key.
        return true
    }

    override fun onInterceptTouchEvent(motionEvent: MotionEvent): Boolean {
        // Provider and clipboard accessories own their own touch targets.
        if (isExternalSuggestionVisible) return false
        return moreSuggestionsView.shouldInterceptTouchEvent(motionEvent)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(motionEvent: MotionEvent): Boolean {
        moreSuggestionsView.touchEvent(motionEvent)
        return true
    }

    override fun onClick(view: View) {
        AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, this, HapticEvent.KEY_PRESS)
        if (view.id == R.id.access_point_trigger_btn && accessBinding.action == AccessAction.FIX) {
            val ime = LatinIME.getInstance()
            if (view.isVisible && ime != null && accessBinding.epoch == ime.editorGeneration() &&
                android.os.SystemClock.elapsedRealtime() < accessBinding.deadline && ime.canShowDraftFix()) {
                ime.requestDraftFix()
            }
            return
        }
        if (view.id == R.id.access_point_trigger_btn) {
            KeyboardSwitcher.getInstance().onToggleKeyboard(KeyboardSwitcher.KeyboardSwitchState.ACCESS_POINT)
            // Toolbar owns ABC in the persistent footer; no redundant Back arrow.
            val isMenuOpen = KeyboardSwitcher.getInstance().isShowingAccessPointMenu
            setAccessPointIcon(isMenuOpen = isMenuOpen)
            return
        }
        val tag = view.tag
        if (tag is ToolbarKey) {
            val code = getCodeForToolbarKey(tag)
            if (code != KeyCode.UNSPECIFIED) {
                Log.d(TAG, "click toolbar key $tag")
                listener.onCodeInput(code, Constants.SUGGESTION_STRIP_COORDINATE, Constants.SUGGESTION_STRIP_COORDINATE, false)
                return
            }
        }

        // tag for word views is set in SuggestionStripLayoutHelper (setupWordViewsTextAndColor, layoutPunctuationSuggestions)
        if (tag is Int) {
            if (tag >= suggestedWords.size()) {
                return
            }
            val wordInfo = suggestedWords.getInfo(tag)
            if (!wordInfo.isEmoji()) declineEmojiOpportunity() else resetEmojiOpportunity()
            listener.pickSuggestionManually(wordInfo)
        }
    }

    override fun onLongClick(view: View): Boolean {
        AudioAndHapticFeedbackManager.getInstance().performHapticFeedback(this, HapticEvent.KEY_LONG_PRESS)
        if (view.tag is ToolbarKey) {
            onLongClickToolbarKey(view)
            return true
        }
        return if (view is TextView && wordViews.contains(view)) {
            onLongClickSuggestion(view)
        } else {
            showMoreSuggestions()
        }
    }

    // actually private stuff

    private fun onLongClickToolbarKey(view: View) {
        val tag = view.tag as? ToolbarKey ?: return
        if (view.parent === pinnedKeys) {
            startPinnedToolbarDrag(view, tag)
            return
        }
        val longClickCode = getCodeForToolbarKeyLongClick(tag)
        if (longClickCode != KeyCode.UNSPECIFIED) {
            listener.onCodeInput(longClickCode, Constants.SUGGESTION_STRIP_COORDINATE, Constants.SUGGESTION_STRIP_COORDINATE, false)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun onLongClickSuggestion(wordView: TextView): Boolean {
        if (isExternalSuggestionVisible || !wordView.isEnabled) return false
        val index = wordView.tag as? Int ?: return false
        if (index !in 0 until suggestedWords.size()) return false
        val info = suggestedWords.getInfo(index)
        if (info.isKindOf(SuggestedWordInfo.KIND_SESSION_RECALL)) return true
        val removable = info.mSourceDict != Dictionary.DICTIONARY_USER_TYPED &&
            info.mSourceDict != Dictionary.DICTIONARY_HARDCODED
        var hasDelete = false
        if (removable) {
            val icon = KeyboardIconsSet.instance.getNewDrawable(KeyboardIconsSet.NAME_BIN, context)
            if (icon != null) {
                Settings.getValues().mColors.setColor(icon, ColorType.REMOVE_SUGGESTION_ICON)
                wordView.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, null, null, null)
                wordView.ellipsize = TextUtils.TruncateAt.END
                hasDelete = true
                fun current() = wordView.isEnabled && wordView.tag == index &&
                    index < suggestedWords.size() && suggestedWords.getInfo(index) === info &&
                    !isExternalSuggestionVisible
                fun hit(event: MotionEvent): Boolean {
                    val touchWidth = maxOf(icon.intrinsicWidth + wordView.paddingStart, 40.dpToPx(resources))
                        .coerceAtMost(wordView.width)
                    val x = if (wordView.layoutDirection == View.LAYOUT_DIRECTION_RTL)
                        wordView.width - event.x else event.x
                    return x >= 0 && x < touchWidth && event.y >= 0 && event.y < wordView.height
                }
                var armed = false
                wordView.setOnTouchListener { _, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> { armed = current() && hit(event); armed }
                        MotionEvent.ACTION_MOVE -> {
                            val captured = armed
                            if (!hit(event)) armed = false
                            captured
                        }
                        MotionEvent.ACTION_UP -> {
                            val captured = armed
                            armed = false
                            if (captured && current() && hit(event)) {
                                wordView.cancelLongPress()
                                wordView.isPressed = false
                                removeSuggestion(wordView)
                            }
                            captured
                        }
                        MotionEvent.ACTION_CANCEL -> { val captured = armed; armed = false; captured }
                        else -> armed
                    }
                }
                wordDeleteActions.remove(wordView)?.let { ViewCompat.removeAccessibilityAction(wordView,it) }
                wordDeleteActions[wordView] = ViewCompat.addAccessibilityAction(wordView, "Remove suggestion") { _, _ ->
                    if (current()) { removeSuggestion(wordView); true } else false
                }
            }
        }
        val opened = showMoreSuggestions()
        if (DebugFlags.DEBUG_ENABLED && !opened) showSourceDict(wordView)
        // A successful long press must never fall through to a word insertion.
        return hasDelete || opened
    }

    private fun showMoreSuggestions(): Boolean {
        if (isExternalSuggestionVisible || !isShown) return false
        if (suggestedWords.size() <= startIndexOfMoreSuggestions) {
            return false
        }
        if (!moreSuggestionsView.show(
                suggestedWords, startIndexOfMoreSuggestions, moreSuggestionsContainer, layoutHelper, this
        ))
            return false
        for (i in 0..<startIndexOfMoreSuggestions) {
            wordViews[i].isPressed = false
        }
        return true
    }

    private fun showSourceDict(wordView: TextView) {
        val word = wordView.text.toString()
        val index = wordView.tag as? Int ?: return
        if (index >= suggestedWords.size()) return
        val info = suggestedWords.getInfo(index)
        if (info.word != word) return

        val text = info.mSourceDict.mDictType + ":" + info.mSourceDict.mLocale
        if (isShowingMoreSuggestionPanel) {
            moreSuggestionsView.dismissPopupKeysPanel()
        }
        KeyboardSwitcher.getInstance().showToast(text, true)
    }

    private fun removeSuggestion(wordView: TextView) {
        val index = wordView.tag as? Int ?: return
        if (index !in 0 until suggestedWords.size() || !wordView.isEnabled || isExternalSuggestionVisible) return
        val word = suggestedWords.getInfo(index).word
        listener.removeSuggestion(word)
        moreSuggestionsView.dismissPopupKeysPanel()
        // show suggestions, but without the removed word
        val suggestedWordInfos = ArrayList<SuggestedWordInfo>()
        for (i in 0..<suggestedWords.size()) {
            val info = suggestedWords.getInfo(i)
            if (info.word != word) suggestedWordInfos.add(info)
        }
        suggestedWords.mRawSuggestions?.removeFirst { it.word == word }

        val newSuggestedWords = SuggestedWords(
            suggestedWordInfos, suggestedWords.mRawSuggestions, suggestedWords.typedWordInfo, suggestedWords.mTypedWordValid,
            suggestedWords.mWillAutoCorrect, suggestedWords.mIsObsoleteSuggestions, suggestedWords.mInputStyle, suggestedWords.mSequenceNumber
        )
        setSuggestions(newSuggestedWords, direction != 1)
        updateSuggestionContainersVisibility(true)

        // Show the toolbar if no suggestions are left and the "Auto show toolbar" setting is enabled
        if (this.suggestedWords.isEmpty && Settings.getValues().mAutoShowToolbar) {
            setToolbarVisibility(true)
        }
    }

    private fun clear() {
        revokeEmojiTargets(true)
        boundEmojiSnapshot = null
        removeCallbacks(refreshEmojiWidth)
        heldBackspaceFrame = false
        wordMotionHasEditorFrame = false
        wordMorph.cancel(wordViews)
        suggestionsStrip.removeAllViews()
        suggestionsChipStrip.removeAllViews()
        if (DEBUG_SUGGESTIONS) removeAllDebugInfoViews()
        if (!toolbarContainer.isVisible)
            updateSuggestionContainersVisibility(true)
        dismissMoreSuggestionsPanel()
        clearWordDeleteActions()
        for (word in wordViews) {
            word.setOnTouchListener(null)
        }
    }

    private fun removeAllDebugInfoViews() {
        for (debugInfoView in debugInfoViews) {
            val parent = debugInfoView.parent
            if (parent is ViewGroup) {
                parent.removeView(debugInfoView)
            }
        }
    }

    fun updateVoiceKey() {
        toolbar.findViewWithTag<View>(ToolbarKey.VOICE)?.isVisible = false
        activatedStateVersion.value++
        if (persistentToolbarKey.tag == ToolbarKey.VOICE) {
            persistentToolbarKey.visibility = GONE
        }
    }

    private fun isAccessPointMenuShowing(): Boolean {
        return runCatching { KeyboardSwitcher.getInstance().isShowingAccessPointMenu }.getOrDefault(false)
    }

    private fun updateKeys() {
        val settingsValues = Settings.getValues()
        toolbarContainer.isVisible = false
        toolbarExpandKey?.isVisible = false
        toolbarExpandKey?.setOnClickListener(null)
        updatePersistentToolbarKey()
        populatePinnedKeys()
        updateVoiceKey()
        val isMenuOpen = isAccessPointMenuShowing()
        setAccessPointIcon(isMenuOpen = isMenuOpen)
        updateSuggestionContainersVisibility(!toolbarContainer.isVisible)
    }

    private fun shouldUseChipSuggestions(words: SuggestedWords = suggestedWords): Boolean {
        return Settings.getValues().mUseFiveWordSuggestionChips && shouldShowSuggestionContent(words)
    }

    private fun shouldShowSuggestionContent(words: SuggestedWords = suggestedWords): Boolean {
        return !words.isEmpty && !words.isPunctuationSuggestions &&
            (words.getWordCountToShow() > 0 || SuggestionStripLayoutHelper.shouldShowTypedFallback(words))
    }

    private fun shouldPreferPinnedKeysOverPredictions(words: SuggestedWords = suggestedWords): Boolean {
        // In a prediction-enabled editor, real beginning-of-sentence candidates
        // take priority. Explicit toolbar-only modes are still respected below.
        return false
    }

    private var lastCompactHeader: Boolean? = null

    /** A disabled prediction row is not a reservation for an empty toolbar.
     * Genuine provider/clipboard content and explicitly selected toolbar-only mode win. */
    fun shouldCollapseUnusedStrip(): Boolean {
        val settings = Settings.getValues() ?: return false
        return AccessoryPriorityPolicy.collapseUnusedHeader(
            settings.shouldReserveOrdinarySuggestionStrip() || settings.isSuggestionsEnabledPerUserSettings(),
            settings.isApplicationSpecifiedCompletionsOn(),
            isExternalSuggestionVisible || clipboardAccessory?.hasLiveChrome == true || editorAccessory?.hasLiveChrome == true,
            settings.mToolbarMode == ToolbarMode.TOOLBAR_KEYS ||
                toolbarContainer.isVisible || isPinnedToolbarDragActive || isAccessPointMenuShowing())
    }

    private fun updateSuggestionContainersVisibility(showSuggestions: Boolean) {
        accessPointTriggerBtn.visibility = GONE
        accessBinding = AccessBinding(AccessAction.HIDDEN, -1L, 0L)
        removeCallbacks(expireDraftFix)
        val compactHeader = shouldCollapseUnusedStrip()
        if (lastCompactHeader != compactHeader) {
            lastCompactHeader = compactHeader
            requestLayout()
        }
        if (isPinnedToolbarDragActive) {
            revokeEmojiTargets(true)
            updateCompactAccessory(false)
            suggestionsStrip.isVisible = false
            suggestionsChipScroll.isVisible = false
            pinnedKeys.isVisible = true
            return
        }
        val hasPinnedKeys = slotsState.value.isNotEmpty()
        if (isAccessPointMenuShowing()) {
            revokeEmojiTargets(true)
            updateCompactAccessory(false)
            suggestionsStrip.isVisible = false
            suggestionsChipScroll.isVisible = false
            pinnedKeys.isVisible = hasPinnedKeys
            return
        }
        val toolbarMode = Settings.getValues().mToolbarMode
        val allowPinnedKeys = toolbarMode == ToolbarMode.EXPANDABLE || toolbarMode == ToolbarMode.TOOLBAR_KEYS
        val providerOwned = isExternalSuggestionVisible && clipboardAccessory == null
        val allowSuggestions = providerOwned || clipboardAccessory?.hasLiveChrome == true ||
            editorAccessory?.hasLiveChrome == true || toolbarMode == ToolbarMode.EXPANDABLE || toolbarMode == ToolbarMode.SUGGESTION_STRIP
        val preferPinnedKeys = editorAccessory?.hasLiveChrome != true && showSuggestions &&
                allowPinnedKeys &&
                hasPinnedKeys &&
                !isExternalSuggestionVisible &&
                shouldPreferPinnedKeysOverPredictions()
        val settings = Settings.getValues()
        val reserveOrdinary = settings.shouldReserveOrdinarySuggestionStrip()
        val reserveTyping = typingPredictionInFlight && settings.isSuggestionsEnabledPerUserSettings() &&
                clipboardAccessory?.hasLiveChrome != true && editorAccessory?.hasLiveChrome != true
        val wordsVisible = settings.isSuggestionsEnabledPerUserSettings() || settings.isApplicationSpecifiedCompletionsOn()
        val showSuggestionContent = AccessoryPriorityPolicy.showContentRow(providerOwned, showSuggestions,
            allowSuggestions, preferPinnedKeys,
            isExternalSuggestionVisible || (wordsVisible && shouldShowSuggestionContent()) ||
                editorAccessory?.hasLiveChrome == true || reserveTyping, reserveOrdinary)
        val showChips = showSuggestionContent && wordsVisible && !isExternalSuggestionVisible && shouldUseChipSuggestions()
        suggestionsStrip.isVisible = showSuggestionContent && !showChips
        suggestionsChipScroll.isVisible = showChips
        updateCompactAccessory(showSuggestionContent && !isExternalSuggestionVisible &&
            (shouldShowSuggestionContent() || editorAccessory?.hasLiveChrome == true))
        if (editorAccessory?.let { !it.compact && it.isVisible } == true) {
            suggestionsStrip.isVisible = false
            suggestionsChipScroll.isVisible = false
        }
        pinnedKeys.isVisible = showSuggestions && allowPinnedKeys && !showSuggestionContent && hasPinnedKeys
        if (!suggestionsStrip.isVisible) revokeEmojiTargets(true)
        updateDraftFixButton(compactHeader)
        recordPredictionGeometry()
    }

    /** Use the free trailing action position only when no word or accessory owns it. */
    private fun updateDraftFixButton(compactHeader: Boolean) {
        val ime = LatinIME.getInstance() ?: return
        if (compactHeader || layoutDirection == View.LAYOUT_DIRECTION_RTL ||
            !Settings.getValues().mShowDraftFix || !ime.canShowDraftFix() || shouldShowSuggestionContent() ||
            isExternalSuggestionVisible || clipboardAccessory?.hasLiveChrome == true ||
            editorAccessory?.hasLiveChrome == true || toolbarContainer.isVisible ||
            isPinnedToolbarDragActive || isAccessPointMenuShowing()) return
        val drawable = androidx.core.content.ContextCompat.getDrawable(context, R.drawable.ic_board_draft_fix)
            ?.mutate() ?: return
        accessPointTriggerBtn.setImageDrawable(drawable)
        accessBinding = AccessBinding(AccessAction.FIX, ime.editorGeneration(),
            android.os.SystemClock.elapsedRealtime() + 30_000L)
        postDelayed(expireDraftFix, 30_000L)
        accessPointTriggerBtn.contentDescription = context.getString(R.string.brr_draft_fix_title)
        applyAlphabetIconTint(accessPointTriggerBtn, Settings.getValues().mColors)
        applySuggestionStripButtonIconSizing(accessPointTriggerBtn)
        accessPointTriggerBtn.visibility = VISIBLE
    }

    private fun recordPredictionGeometry() {
        val owner = when {
            isExternalSuggestionVisible && clipboardAccessory == null -> PredictionDiagnostics.Owner.NATIVE_PROVIDER
            clipboardAccessory?.hasLiveChrome == true -> PredictionDiagnostics.Owner.CLIPBOARD
            editorAccessory?.hasLiveChrome == true -> PredictionDiagnostics.Owner.EDITOR
            pinnedKeys.isVisible -> PredictionDiagnostics.Owner.TOOLBAR
            shouldShowSuggestionContent() && Settings.getValues().isSuggestionsEnabledPerUserSettings() -> PredictionDiagnostics.Owner.WORDS
            else -> PredictionDiagnostics.Owner.EMPTY
        }
        PredictionDiagnostics.geometry(width, height, (parent as? View)?.height ?: 0,
            suggestionsStrip.width, suggestionsStrip.height, owner, shouldCollapseUnusedStrip())
    }

    private fun populatePinnedKeys(
        previewSlots: List<Any>? = null,
    ) {
        val persistentKey = getPersistentToolbarKey(context.prefs())
        val slots = previewSlots ?: getPinnedToolbarKeys(context.prefs(), persistentKey)
        slotsState.value = slots.filter { it !is ToolbarKey || it.isAvailableInToolbarUi() }
    }

    private fun updatePersistentToolbarKey() {
        val settingsValues = Settings.getValues()
        val colors = settingsValues.mColors
        val key = getPersistentToolbarKey(context.prefs())
        persistentToolbarKey.tag = key
        persistentToolbarKey.contentDescription = key.name.lowercase().getStringResourceOrName("", context)
        persistentToolbarKey.setImageDrawable(KeyboardIconsSet.instance.getNewDrawable(key.name, context))
        setupKey(persistentToolbarKey, colors)
        applyAlphabetIconTint(persistentToolbarKey, colors)
        applySpecialKeyCircleBackground(persistentToolbarKey, colors)
        updateToolbarButtonActivatedState(persistentToolbarKey)
        persistentToolbarKey.visibility = if (key == ToolbarKey.VOICE) GONE else VISIBLE
    }

    fun updateThemeColors(colors: Colors) {
        colors.setBackground(this, ColorType.STRIP_BACKGROUND)
        findViewById<ImageButton>(R.id.access_point_trigger_btn)?.let {
            applyAlphabetIconTint(it, colors)
            applyBoardToolbarBackground(it, colors)
        }
        updatePersistentToolbarKey()
        colorsState.value = colors
        invalidate()
    }

    private fun onPinnedToolbarDrag(target: View, event: DragEvent): Boolean {
        val key = getToolbarKeyFromDragData(event.localState, event.clipData) ?: return false
        val dragState = event.localState as? ToolbarDragState
        val dragSource = dragState?.source ?: ToolbarDragSource.ACCESS_POINT_MENU
        if (!canDropToolbarKeyInPinnedRow(key)) return false

        return when (event.action) {
            DragEvent.ACTION_DRAG_STARTED -> {
                true
            }
            DragEvent.ACTION_DRAG_ENTERED, DragEvent.ACTION_DRAG_LOCATION -> {
                val index = pinnedDropIndexFromEvent(target, event, dragSource)
                if (index == null) {
                    clearPinnedDropPreview()
                } else {
                    showPinnedDropPreview(key, index, dragSource)
                }
                true
            }
            DragEvent.ACTION_DROP -> {
                if (pinnedDropPreviewIndex >= 0) {
                    val pinned = pinToolbarKeyAt(context.prefs(), key, pinnedDropPreviewIndex)
                    populatePinnedKeys(pinned)
                    KeyboardSwitcher.getInstance().accessPointMenuView?.populateMenu()
                    AudioAndHapticFeedbackManager.getInstance().performHapticFeedback(this, HapticEvent.KEY_PRESS)
                }
                true
            }
            DragEvent.ACTION_DRAG_ENDED -> {
                dragState?.sourceView?.visibility = VISIBLE
                clearPinnedDropPreview()
                true
            }
            else -> true
        }
    }

    private fun canDropToolbarKeyInPinnedRow(key: ToolbarKey): Boolean {
        val toolbarMode = Settings.getValues().mToolbarMode
        val pinnedRowEnabled = toolbarMode == ToolbarMode.EXPANDABLE || toolbarMode == ToolbarMode.TOOLBAR_KEYS
        return pinnedRowEnabled && key != ToolbarKey.CLOSE_HISTORY && key != getPersistentToolbarKey(context.prefs())
    }

    private fun getSortedSlotBounds(): List<PinnedSlotBounds> {
        return pinnedSlotBounds.values.sortedBy { it.left }
    }

    private fun pinnedDropIndexFromEvent(target: View, event: DragEvent, source: ToolbarDragSource): Int? {
        val slots = getSortedSlotBounds()
        if (slots.isEmpty()) return if (source == ToolbarDragSource.ACCESS_POINT_MENU) 0 else null

        target.getLocationOnScreen(dragTargetScreenLocation)
        pinnedKeys.getLocationOnScreen(pinnedScreenLocation)
        val xInPinned = event.x + dragTargetScreenLocation[0] - pinnedScreenLocation[0]

        for (i in slots.indices) {
            val child = slots[i]
            if (xInPinned >= child.left && xInPinned <= child.right) {
                return visualIndexToPinnedIndex(i, slots.size)
            }
        }

        val physicalIndex = when {
            xInPinned < slots.first().left -> 0
            xInPinned > slots.last().right -> {
                if (slots.size >= MAX_PINNED_TOOLBAR_KEYS && source == ToolbarDragSource.ACCESS_POINT_MENU) return null
                slots.size
            }
            else -> {
                val gapIndex = slots.indexOfFirst { xInPinned < it.left }
                if (gapIndex >= 0) gapIndex else slots.size
            }
        }
        return visualIndexToPinnedIndex(physicalIndex, slots.size)
    }

    private fun showPinnedDropPreview(key: ToolbarKey, requestedIndex: Int, source: ToolbarDragSource) {
        if (pinnedDropPreviewKey == key
            && pinnedDropPreviewSource == source
            && pinnedDropPreviewRequestedIndex == requestedIndex
            && slotsState.value.isNotEmpty()
        ) {
            return
        }
        val current = getPinnedToolbarKeys(context.prefs(), getPersistentToolbarKey(context.prefs())).toMutableList()
        val previewSlots = if (source == ToolbarDragSource.PINNED_ROW) {
            current.remove(key)
            current.toMutableList<Any>().apply {
                add(requestedIndex.coerceIn(0, size), PinnedDropPlaceholder)
            }.take(MAX_PINNED_TOOLBAR_KEYS)
        } else {
            current.remove(key)
            val slots = current.toMutableList<Any>()
            slots.add(requestedIndex.coerceIn(0, slots.size), PinnedDropPlaceholder)
            slots.take(MAX_PINNED_TOOLBAR_KEYS)
        }
        val previewIndex = previewSlots.indexOf(PinnedDropPlaceholder).coerceAtLeast(0)
        if (pinnedDropPreviewKey == key && pinnedDropPreviewIndex == previewIndex && slotsState.value.isNotEmpty()) {
            return
        }
        isPinnedToolbarDragActive = true
        pinnedDropPreviewKey = key
        pinnedDropPreviewSource = source
        pinnedDropPreviewRequestedIndex = requestedIndex
        pinnedDropPreviewIndex = previewIndex
        populatePinnedKeys(previewSlots)
        updateSuggestionContainersVisibility(true)
    }

    private fun pinnedSlotLayoutParams(width: Int): LinearLayout.LayoutParams {
        val stripHeight = resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_height)
        val circleVisualSize = 40.dpToPx(resources) - 2 * 3.dpToPx(resources) // matches circle buttons: 40dp - 3dp inset each side = 34dp
        return LinearLayout.LayoutParams(width, circleVisualSize).apply {
            val verticalMargin = (stripHeight - circleVisualSize) / 2
            topMargin = verticalMargin
            bottomMargin = verticalMargin
        }
    }

    private fun pinnedButtonWidth(slotCount: Int, availableWidthOverride: Int = 0): Int {
        val circleVisualSize = 40.dpToPx(resources) - 2 * 3.dpToPx(resources) // 34dp to match circle buttons
        val desiredWidth = (circleVisualSize * 1.58f).toInt()
        val availableWidth = availableWidthOverride.takeIf { it > 0 } ?: pinnedKeys.width.takeIf { it > 0 } ?: suggestionsMiddleContainer.width
        if (availableWidth <= 0) return desiredWidth
        val visibleSlotCount = slotCount.coerceIn(1, MAX_PINNED_TOOLBAR_KEYS)
        // Horizontal padding (4dp on each side) = 8dp. Spacing between visibleSlotCount items = (visibleSlotCount - 1) * 8dp.
        // Total spacing + padding = visibleSlotCount * 8dp!
        val spacingAndPadding = 8.dpToPx(resources) * visibleSlotCount
        val maxWidthForSlots = ((availableWidth - spacingAndPadding) / visibleSlotCount).coerceAtLeast(1)
        val minimumWidth = 32.dpToPx(resources).coerceAtMost(maxWidthForSlots)
        return desiredWidth.coerceAtMost(maxWidthForSlots).coerceAtLeast(minimumWidth)
    }

    private fun pinnedSpacerLayoutParams() =
        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)

    private fun createPinnedDropPlaceholder(colors: Colors): View {
        return View(context).apply {
            tag = PinnedDropPlaceholder
            background = createToolbarPillBackground(colors)
            alpha = 0.45f
        }
    }

    private fun pinnedSlotViews(): List<View> {
        pinnedSlotViewScratch.clear()
        for (i in 0 until pinnedKeys.childCount) {
            val child = pinnedKeys.getChildAt(i)
            if (child.tag is ToolbarKey || child.tag === PinnedDropPlaceholder) pinnedSlotViewScratch.add(child)
        }
        return pinnedSlotViewScratch
    }

    private fun visualIndexToPinnedIndex(physicalIndex: Int, slotCount: Int): Int {
        return if (pinnedKeys.layoutDirection == LAYOUT_DIRECTION_RTL) {
            (slotCount - physicalIndex).coerceIn(0, slotCount)
        } else {
            physicalIndex.coerceIn(0, slotCount)
        }
    }

    private fun clearPinnedDropPreview() {
        draggingKeyInComposeState.value = null
        if (!isPinnedToolbarDragActive && pinnedDropPreviewKey == null) {
            updateKeys()
            return
        }
        isPinnedToolbarDragActive = false
        pinnedDropPreviewKey = null
        pinnedDropPreviewSource = null
        pinnedDropPreviewRequestedIndex = -1
        pinnedDropPreviewIndex = -1
        updateKeys()
    }

    private fun startPinnedToolbarDrag(view: View, key: ToolbarKey) {
        val clipData = ClipData.newPlainText(TOOLBAR_DRAG_CLIP_LABEL, key.name)
        view.visibility = INVISIBLE
        view.startDragAndDropCompat(clipData, DragShadowBuilder(view), ToolbarDragState(key, ToolbarDragSource.PINNED_ROW, view))
    }

    private fun applyToolbarPillBackground(view: ImageButton, colors: Colors) {
        applySuggestionStripButtonIconSizing(view)
        view.background = createToolbarPillBackground(colors)
    }

    private fun applySpecialKeyCircleBackground(view: ImageButton, colors: Colors) {
        applySuggestionStripButtonIconSizing(view)
        view.background = createSpecialKeyCircleBackground(colors)
    }

    private fun applyBoardToolbarBackground(view: ImageButton, colors: Colors) {
        // iOS-like A mark is part of the slim strip, not a glowing action key.
        applySuggestionStripButtonIconSizing(view)
        val mask = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 9.dpToPx(resources).toFloat()
            setColor(Color.WHITE)
        }
        view.background = RippleDrawable(
            ColorStateList.valueOf(ColorUtils.setAlphaComponent(colors.get(ColorType.KEY_TEXT), 45)),
            null,
            mask,
        )
    }

    private fun applyAlphabetIconTint(view: ImageButton, colors: Colors) {
        view.clearColorFilter()
        view.imageTintMode = PorterDuff.Mode.SRC_IN
        view.imageTintList = ColorStateList.valueOf(colors.get(ColorType.KEY_TEXT))
    }

    private fun applySuggestionStripButtonIconSizing(view: ImageButton) {
        view.setMinimumWidth(0)
        view.setMinimumHeight(0)
        view.setPadding(0, 0, 0, 0)
        view.scaleType = android.widget.ImageView.ScaleType.CENTER
        val drawable = view.drawable ?: return
        if (drawable is FixedSizeDrawable) return
        val tint = view.imageTintList
        view.setImageDrawable(FixedSizeDrawable(drawable.mutate(), (if (view.id == R.id.access_point_trigger_btn) 16 else 20).dpToPx(resources)))
        view.imageTintList = tint
    }

    private fun createToolbarPillBackground(colors: Colors): Drawable {
        val circleVisualSize = 40.dpToPx(resources) - 2 * 3.dpToPx(resources) // 34dp to match circle buttons
        val horizontalInset = 2.dpToPx(resources)
        val verticalInset = 0 // height is now controlled by layout params, no extra inset needed
        val cornerRadius = when (colors.themeStyle) {
            KeyboardTheme.STYLE_HOLO -> 0f
            KeyboardTheme.STYLE_MATERIAL -> 8.dpToPx(resources).toFloat()
            KeyboardTheme.STYLE_ROUNDED, KeyboardTheme.STYLE_CIRCLE -> circleVisualSize / 2f
            else -> 8.dpToPx(resources).toFloat()
        }
        val background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(KeyBackgroundUtils.fillColorFor(colors, ColorType.KEY_BACKGROUND))
            setCornerRadius(cornerRadius)
        }
        return InsetDrawable(background, horizontalInset, verticalInset, horizontalInset, verticalInset)
    }

    private fun createSpecialKeyCircleBackground(colors: Colors): Drawable {
        val circle = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.WHITE)
            colors.setColor(this, ColorType.SPECIAL_KEY_BACKGROUND)
        }
        val horizontalInset = 3.dpToPx(resources)
        val verticalInset = 3.dpToPx(resources)
        return InsetDrawable(circle, horizontalInset, verticalInset, horizontalInset, verticalInset)
    }

    private fun setupKey(view: ImageButton, colors: Colors) {
        view.setOnClickListener(this)
        view.setOnLongClickListener(this)
        colors.setColor(view, ColorType.TOOL_BAR_KEY)
        colors.setBackground(view, ColorType.STRIP_BACKGROUND)
    }

    private fun setAccessPointIcon(isMenuOpen: Boolean) {
        val changed = isAccessPointMenuOpen != isMenuOpen
        isAccessPointMenuOpen = isMenuOpen
        val colors = Settings.getValues().mColors
        // Keep the existing functional pinned tools but remove the redundant
        // top-right arrow; footer ABC is the sole direct return action.
        // Toolbar access remains in the footer long-press shortcuts.
        // Do not displace predictions with an extra top-right icon.
        accessPointTriggerBtn.visibility = GONE
        accessBinding = AccessBinding(AccessAction.HIDDEN, -1L, 0L)
        removeCallbacks(expireDraftFix)
        val drawable = androidx.core.content.ContextCompat.getDrawable(
            context, R.drawable.ic_board_toolbar)?.mutate() ?: return
        accessPointTriggerBtn.setImageDrawable(drawable)
        applyAlphabetIconTint(accessPointTriggerBtn, colors)
        applySuggestionStripButtonIconSizing(accessPointTriggerBtn)
        updateSuggestionContainersVisibility(true)
        if (changed) {
            pinnedKeys.animate().cancel()
            val settle = KeyboardMotionSpec.accessorySettle(context)
            if (isMenuOpen && pinnedKeys.isShown && settle != null && KeyboardMotionSpec.decorativeMotion(context)) {
                pinnedKeys.alpha = .76f
                pinnedKeys.animate().alpha(1f).setInterpolator(settle).setDuration(140L).start()
            } else pinnedKeys.alpha = 1f
        }
    }

    companion object {
        @JvmField
        var DEBUG_SUGGESTIONS = false
        private const val DEBUG_INFO_TEXT_SIZE_IN_DIP = 6.5f
        private val TAG = SuggestionStripView::class.java.simpleName
        private val PinnedDropPlaceholder = Any()
    }

    private class FixedSizeDrawable(
        private val wrapped: Drawable,
        private val size: Int
    ) : Drawable() {
        override fun draw(canvas: Canvas) {
            val currentBounds = bounds
            val left = currentBounds.left + (currentBounds.width() - size) / 2
            val top = currentBounds.top + (currentBounds.height() - size) / 2
            wrapped.setBounds(left, top, left + size, top + size)
            wrapped.draw(canvas)
        }

        override fun setAlpha(alpha: Int) {
            wrapped.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            wrapped.colorFilter = colorFilter
        }

        override fun setTint(tintColor: Int) {
            wrapped.setTint(tintColor)
        }

        override fun setTintList(tint: ColorStateList?) {
            wrapped.setTintList(tint)
        }

        override fun setTintMode(tintMode: PorterDuff.Mode?) {
            wrapped.setTintMode(tintMode)
        }

        override fun isStateful(): Boolean = wrapped.isStateful

        override fun onStateChange(state: IntArray): Boolean = wrapped.setState(state)

        override fun getIntrinsicWidth(): Int = size

        override fun getIntrinsicHeight(): Int = size

        override fun mutate(): Drawable {
            wrapped.mutate()
            return this
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = wrapped.opacity
    }

    private class ButtonDragShadowBuilder(
        context: Context,
        val key: ToolbarKey
    ) : View.DragShadowBuilder() {
        private val icon = KeyboardIconsSet.instance.getNewDrawable(key.name, context)
        private val size = 34.dpToPx(context.resources)

        init {
            val colors = Settings.getValues().mColors
            icon?.mutate()?.setTint(colors.get(ColorType.KEY_TEXT))
        }

        override fun onProvideShadowMetrics(outShadowSize: android.graphics.Point, outShadowTouchPoint: android.graphics.Point) {
            outShadowSize.set(size, size)
            outShadowTouchPoint.set(size / 2, size / 2)
        }

        override fun onDrawShadow(canvas: android.graphics.Canvas) {
            icon?.let {
                it.setBounds(0, 0, size, size)
                it.draw(canvas)
            }
        }
    }

    private class ComposeLifecycleOwner : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
        private val lifecycleRegistry = LifecycleRegistry(this)
        private val savedStateRegistryController = SavedStateRegistryController.create(this)
        private val store = ViewModelStore()

        init {
            savedStateRegistryController.performRestore(null)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        }

        fun start() {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }

        fun stop() {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        }

        fun destroy() {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
            store.clear()
        }

        override val lifecycle: Lifecycle
            get() = lifecycleRegistry

        override val savedStateRegistry: SavedStateRegistry
            get() = savedStateRegistryController.savedStateRegistry

        override val viewModelStore: ViewModelStore
            get() = store
    }
}
