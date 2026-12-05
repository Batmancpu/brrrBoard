// SPDX-License-Identifier: GPL-3.0-only

package helium314.keyboard.keyboard.clipboard

import android.annotation.SuppressLint
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.text.Editable
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.ViewGroup
import android.widget.EditText
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.KeyboardMotionSpec
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Outline
import android.os.Build
import android.os.Parcelable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.keyboard.KeyboardActionListener
import helium314.keyboard.keyboard.KeyboardId
import helium314.keyboard.keyboard.KeyboardLayoutSet
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.keyboard.KeyboardTypeface
import helium314.keyboard.keyboard.MainKeyboardView
import helium314.keyboard.keyboard.emoji.EmojiPanelHeightMotion
import helium314.keyboard.keyboard.PanelMaterial
import helium314.keyboard.keyboard.PointerTracker
import helium314.keyboard.keyboard.internal.KeyDrawParams
import helium314.keyboard.keyboard.internal.KeyVisualAttributes
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.AudioAndHapticFeedbackManager
import helium314.keyboard.latin.ClipboardHistoryEntry
import helium314.keyboard.latin.ClipboardHistoryManager
import helium314.keyboard.latin.BoardFooterView
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.Suggest
import helium314.keyboard.latin.SuggestedWords
import helium314.keyboard.latin.KeyboardWrapperView
import helium314.keyboard.latin.FrostedGlassHelper
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.Colors
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ResourceUtils
import helium314.keyboard.latin.utils.ToolbarMode
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.dpToPx
import helium314.keyboard.latin.utils.isDarkColor
import helium314.keyboard.latin.utils.prefs

@SuppressLint("CustomViewStyleable")
class ClipboardHistoryView @JvmOverloads constructor(
        context: Context,
        attrs: AttributeSet?,
        defStyle: Int = R.attr.clipboardHistoryViewStyle
) : LinearLayout(context, attrs, defStyle), View.OnClickListener,
    ClipboardDao.Listener, OnKeyEventListener,
    ClipboardHistoryRecyclerView.OnClipDismissListener,
    SharedPreferences.OnSharedPreferenceChangeListener {

    private val clipboardLayoutParams = ClipboardLayoutParams(context)
    private val pinIconId: Int
    private val keyBackgroundId: Int

    private lateinit var clipboardRecyclerView: ClipboardHistoryRecyclerView
    private lateinit var recoveredSection: RecoveredTranscriptSectionView
    private lateinit var headerScrim: View
    private lateinit var placeholderView: TextView
    private lateinit var clearButton: ImageButton
    private lateinit var titleView: TextView
    private lateinit var clipboardAdapter: ClipboardAdapter
    private var undoBar: View? = null
    private var undoText: TextView? = null
    private var undoButton: TextView? = null
    private var lastDismissedEntry: ClipboardHistoryEntry? = null
    private var lastDismissedPosition: Int = -1
    private val footerUndoOwner = Any()
    private val hideUndoBarRunnable = Runnable { hideUndoBar() }
    private var searchMode = false
    private var snippetWorkspaceExpanded = false
    private var passwordPasteOnlyPanel = false
    private var compactLayout = false
    private var recoveryExpanded = false
    private lateinit var compactRecoveryButton: TextView
    private lateinit var compactRecoveryScroll: android.widget.ScrollView
    private lateinit var compactRecoveryBody: LinearLayout

    fun isCompactClipboardBrowse(): Boolean = compactLayout && !searchMode &&
        !passwordPasteOnlyPanel && !snippetWorkspaceExpanded && isShown

    private fun browseColumns(): Int = if (compactLayout) 1 else
        resources.getInteger(R.integer.config_clipboard_keyboard_col_count)

    /** Share the established expanded Emoji/Search endpoint; never resize per page. */
    fun setSnippetWorkspaceExpanded(expanded: Boolean) {
        if (snippetWorkspaceExpanded == expanded) return
        snippetWorkspaceExpanded = expanded
        cancelHeightMotion()
        requestLayout()
    }
    private lateinit var searchHeader: View
    private lateinit var searchInput: EditText
    private lateinit var searchKeyboardHost: FrameLayout
    private lateinit var searchClearButton: ImageButton
    private lateinit var searchChromaticInput: ChromaticSearchEditText
    private var searchClearRevealed = false
    private var searchGestureGeneration = 0L
    private var clipboardRowKeyboard: MainKeyboardView? = null
    private var searchShifted = false
    private var normalListState: Parcelable? = null
    private var searchKeyboardClearance = 0
    private var heightMotion: ValueAnimator? = null
    private var animatedBodyHeight = -1
    private var pendingFromHeight = -1
    private var heightChangePending = false
    private var heightGeneration = 0L
    fun isSearchMode(): Boolean = searchMode

    /** Only the live ordinary Browse list is an eligible lower-glass source. */
    fun glassBrowseSource(): View? =
        if (helium314.keyboard.latin.FooterGlassSourcePolicy.shouldSampleClipboard(
                visibility == View.VISIBLE, searchMode) && !snippetWorkspaceExpanded &&
            !passwordPasteOnlyPanel && ::clipboardRecyclerView.isInitialized)
            clipboardRecyclerView.takeIf { it.visibility == View.VISIBLE } else null

    /** Select the actual drawn keyboard, not the hidden primary keyboard. */
    internal fun glassKeyboardSurface(): MainKeyboardView? {
        if (!isAttachedToWindow || !isShown || snippetWorkspaceExpanded || passwordPasteOnlyPanel) return null
        val surface = if (searchMode) {
            if (!::searchKeyboardHost.isInitialized || !searchKeyboardHost.isShown) null
            else KeyboardSwitcher.getInstance().mainKeyboardView?.takeIf { it.parent === searchKeyboardHost }
        } else clipboardRowKeyboard
        return surface?.takeIf { it.isAttachedToWindow && it.isShown && it.keyboard != null }
    }


    /** Restore the clipboard's own listener after the normal keyboard loan ends. */
    internal fun restoreSnippetPointerTarget() {
        clipboardRowKeyboard?.takeIf { isShown && it.isAttachedToWindow }?.activateInputTarget()
    }

    lateinit var keyboardActionListener: KeyboardActionListener
    private lateinit var clipboardHistoryManager: ClipboardHistoryManager

    init {
        val clipboardViewAttr = context.obtainStyledAttributes(attrs,
                R.styleable.ClipboardHistoryView, defStyle, R.style.ClipboardHistoryView)
        pinIconId = clipboardViewAttr.getResourceId(R.styleable.ClipboardHistoryView_iconPinnedClip, 0)
        clipboardViewAttr.recycle()
        @SuppressLint("UseKtx") // suggestion does not work
        val keyboardViewAttr = context.obtainStyledAttributes(attrs, R.styleable.KeyboardView, defStyle, R.style.KeyboardView)
        keyBackgroundId = keyboardViewAttr.getResourceId(R.styleable.KeyboardView_keyBackground, 0)
        keyboardViewAttr.recycle()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val settings = Settings.getValues()
        val abcHeight = ResourceUtils.getKeyboardHeight(resources, settings)
        val persistentEmojiEnabled = context.prefs().getBoolean(Settings.PREF_PERSISTENT_EMOJI_ROW, helium314.keyboard.latin.settings.Defaults.PREF_PERSISTENT_EMOJI_ROW)
        val emojiRowHeight = if (persistentEmojiEnabled) (41 * resources.displayMetrics.density).toInt() else 0
        // This panel replaces the suggestion strip, while the shared footer now
        // stays visible. Count only the strip that the normal layout would have.
        val toolbarHeight = if (settings.mToolbarMode == ToolbarMode.HIDDEN) 0
            else resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_height)
        val strip = rootView.findViewById<View>(R.id.strip_container)
        // Clipboard owns its fixed title, so no second alphabet strip belongs
        // above it (the same contract used by Emoji Browse).
        if (strip?.visibility == View.VISIBLE) strip.visibility = View.GONE
        val availableHeight = when (MeasureSpec.getMode(heightMeasureSpec)) {
            MeasureSpec.EXACTLY, MeasureSpec.AT_MOST -> MeasureSpec.getSize(heightMeasureSpec)
            else -> Int.MAX_VALUE
        }
        val normalHeight = helium314.keyboard.latin.SharedPanelGeometry.panelBodyHeight(
            abcHeight, emojiRowHeight, toolbarHeight,
            strip != null && strip.visibility == View.VISIBLE, availableHeight,
        )
        // Search should occupy the same native typing viewport + 160dp as
        // Expanded Emoji, even if the real alphabet is a few pixels taller
        // than ResourceUtils' nominal estimate on this device.
        val matchedEmojiHeight = helium314.keyboard.latin.SharedPanelGeometry.retainExistingPanelViewport(
            normalHeight, (parent as? KeyboardWrapperView)
                ?.getLastTypingPanelViewportHeightForWidth(MeasureSpec.getSize(widthMeasureSpec)) ?: 0,
            availableHeight, resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_height))
        val targetHeight = if (searchMode || snippetWorkspaceExpanded)
            helium314.keyboard.latin.SharedPanelGeometry.emojiExpandedBodyHeight(
                matchedEmojiHeight, 160.dpToPx(resources), availableHeight)
            else normalHeight
        if (heightChangePending) {
            heightChangePending = false
            val from = pendingFromHeight
            pendingFromHeight = -1
            if (EmojiPanelHeightMotion.canAnimate(from, targetHeight, availableHeight,
                    isShown, heightMotionEnabled())) {
                // The old ValueAnimator remeasured the alphabet, RecyclerView,
                // glass RenderNode and entire IME tree 16 times per transition.
                // Keep one measured viewport for the duration and animate only
                // the visible clip/translation on the compositor path.
                animatedBodyHeight = if (from > targetHeight) from else -1
                val generation = heightGeneration
                post { launchHeightMotion(from, targetHeight, generation) }
            } else {
                animatedBodyHeight = -1
                clipBounds = null
            }
        }
        val finalHeight = if (animatedBodyHeight > 0)
            EmojiPanelHeightMotion.bound(animatedBodyHeight, availableHeight) else targetHeight
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(finalHeight, MeasureSpec.EXACTLY))
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), finalHeight)
        if (heightMotion != null && clipBounds != null) {
            clipBounds = Rect(0, clipBounds!!.top, measuredWidth, finalHeight)
        }
    }

    // Never animate an IME-internal layout height against ColorOS window/insets.
    // Endpoint geometry and the Android system keyboard show/hide remain intact.
    private fun heightMotionEnabled(): Boolean = false

    private fun prepareHeightMotion() {
        cancelHeightMotion()
    }

    private fun launchHeightMotion(from: Int, target: Int, generation: Long) {
        if (generation != heightGeneration || !isShown || !heightMotionEnabled()) {
            if (generation == heightGeneration) cancelHeightMotion()
            return
        }
        val distance = kotlin.math.abs(target - from)
        val growing = target > from
        val renderHeight = maxOf(from, target)
        val startClip = if (growing) distance else 0
        clipBounds = Rect(0, startClip, width, renderHeight)
        if (growing) {
            searchHeader.translationY = distance.toFloat()
            clipboardRecyclerView.translationY = distance.toFloat()
        }
        heightMotion = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = KeyboardMotionSpec.emojiHeightMillis(context)
            interpolator = android.animation.TimeInterpolator(EmojiPanelHeightMotion::springProgress)
            addUpdateListener { motion ->
                if (generation == heightGeneration) {
                    val fraction = motion.animatedValue as Float
                    val top = if (growing) (distance * (1f - fraction)).toInt()
                        else (distance * fraction).toInt()
                    clipBounds = Rect(0, top.coerceIn(0, distance), width, renderHeight)
                    if (growing) {
                        val shift = distance * (1f - fraction)
                        searchHeader.translationY = shift
                        clipboardRecyclerView.translationY = shift
                    }
                }
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (generation != heightGeneration) return
                    heightMotion = null
                    clipBounds = null
                    searchHeader.translationY = 0f
                    clipboardRecyclerView.translationY = 0f
                    animatedBodyHeight = -1
                    // Only collapsing needs a single final native viewport
                    // measurement. Growing measured the target immediately.
                    if (!growing) requestLayout()
                }
            })
            start()
        }
    }

    private fun cancelHeightMotion() {
        heightGeneration++
        pendingFromHeight = -1
        heightChangePending = false
        animatedBodyHeight = -1
        clipBounds = null
        if (this::searchHeader.isInitialized) searchHeader.translationY = 0f
        if (this::clipboardRecyclerView.isInitialized) clipboardRecyclerView.translationY = 0f
        heightMotion?.cancel()
        heightMotion = null
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        context.prefs().registerOnSharedPreferenceChangeListener(this)
    }

    override fun onDetachedFromWindow() {
        context.prefs().unregisterOnSharedPreferenceChangeListener(this)
        setSnippetWorkspaceExpanded(false)
        if (::clipboardHistoryManager.isInitialized) clipboardHistoryManager.dismissExtraction()
        if (::recoveredSection.isInitialized) recoveredSection.bind(emptyList(), {}, {})
        clearCompactRecovery()
        cancelHeightMotion()
        super.onDetachedFromWindow()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun initialize() { // needs to be delayed for access to ClipboardStrip, which is not a child of this view
        if (this::clipboardAdapter.isInitialized) return
        clipboardAdapter = ClipboardAdapter(clipboardLayoutParams, this).apply {
            onClearRequested = { requestClearWithSlide() }
            itemBackgroundId = keyBackgroundId
            pinnedIconResId = pinIconId
        }
        // The header is a sibling of the RecyclerView. Never resolve it through
        // the RecyclerView's implicit `apply` receiver: that returns null and
        // crashes the entire IME when setAdapter() reports the empty state.
        headerScrim = findViewById(R.id.clipboard_header_scrim)
        placeholderView = findViewById(R.id.clipboard_empty_view)
        clipboardRecyclerView = findViewById<ClipboardHistoryRecyclerView>(R.id.clipboard_list).apply {
            val colCount = browseColumns()
            layoutManager = StaggeredGridLayoutManager(colCount, StaggeredGridLayoutManager.VERTICAL)
            @Suppress("deprecation") // "no cache" should be fine according to warning in https://developer.android.com/reference/android/view/ViewGroup#setPersistentDrawingCache(int)
            persistentDrawingCache = PERSISTENT_NO_CACHE
            clipboardLayoutParams.setListProperties(this)
            addItemDecoration(ClipboardBrowseSectionDecoration())
            placeholderView = this@ClipboardHistoryView.placeholderView
            clipDismissListener = this@ClipboardHistoryView
            onEmptyStateChanged = { isEmpty ->
                headerScrim.visibility =
                    if (isEmpty) View.INVISIBLE else View.VISIBLE
            }
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                    invalidatePanelGlass()
                }
            })
        }
        recoveredSection = findViewById(R.id.clipboard_recovered_transcripts)
        compactRecoveryButton = findViewById(R.id.clipboard_compact_recovery_button)
        compactRecoveryScroll = findViewById(R.id.clipboard_compact_recovery_scroll)
        compactRecoveryBody = findViewById(R.id.clipboard_compact_recovery_body)
        compactRecoveryButton.setOnClickListener {
            recoveryExpanded = !recoveryExpanded
            refreshRecoveredTranscriptSection()
            if (recoveryExpanded) compactRecoveryScroll.scrollTo(0, 0)
        }
        PanelMaterial.extendIntoFooterUnless(clipboardRecyclerView.parent as View,
            clipboardRecyclerView) { searchMode }
        clearButton = findViewById(R.id.clipboard_clear_button)
        titleView = findViewById(R.id.clipboard_title)
        undoBar = findViewById(R.id.clipboard_undo_bar)
        undoText = findViewById(R.id.clipboard_undo_text)
        undoButton = findViewById(R.id.clipboard_undo_button)
        setupSearchControls()

        findViewById<MainKeyboardView>(R.id.bottom_row_keyboard).addOnLayoutChangeListener {
                _, left, top, right, bottom, _, _, _, _ ->
            updateBottomLayerGeometry(bottom - top)
        }
    }

    private fun invalidatePanelGlass() {
        (headerScrim as? helium314.keyboard.keyboard.PanelGlassOverlayView)?.invalidateSource()
        findViewById<helium314.keyboard.keyboard.PanelGlassOverlayView>(R.id.clipboard_bottom_glass)
            ?.invalidateSource()
        rootView.findViewById<BoardFooterView>(R.id.board_footer)?.invalidatePanelGlass()
    }

    private fun updateBottomLayerGeometry(rowHeight: Int) {
        if (rowHeight <= 0) return
        val extra = resources.getDimensionPixelSize(R.dimen.panel_content_bottom_extra)
        val reserved = rowHeight + extra +
            resources.getDimensionPixelSize(R.dimen.config_board_footer_height)
        val topInset = resources.getDimensionPixelSize(R.dimen.panel_content_top_inset) +
            if (::recoveredSection.isInitialized && recoveredSection.visibility == View.VISIBLE && !searchMode)
                recoveredSection.layoutParams.height else 0
        if (clipboardRecyclerView.paddingTop != topInset || clipboardRecyclerView.paddingBottom != reserved) {
            clipboardRecyclerView.setPadding(
                clipboardRecyclerView.paddingLeft, topInset,
                clipboardRecyclerView.paddingRight, reserved,
            )
        }
        if (::compactRecoveryScroll.isInitialized) {
            val params = compactRecoveryScroll.layoutParams as FrameLayout.LayoutParams
            if (params.bottomMargin != rowHeight + extra) {
                params.bottomMargin = rowHeight + extra
                compactRecoveryScroll.layoutParams = params
            }
        }
        val glass = findViewById<View>(R.id.clipboard_bottom_glass)
        (glass.layoutParams as FrameLayout.LayoutParams).let { params ->
            // Keep the action overlay bounded. The rounded frame joins it
            // with the actual measured footer, never by child translation.
            val desiredHeight = rowHeight + extra
            if (params.height != desiredHeight) {
                params.height = desiredHeight
                glass.layoutParams = params
            }
            glass.translationY = 0f
        }
        undoBar?.let { bar ->
            (bar.layoutParams as FrameLayout.LayoutParams).let { params ->
                val margin = rowHeight + 8.dpToPx(resources)
                if (params.bottomMargin != margin) {
                    params.bottomMargin = margin
                    bar.layoutParams = params
                }
            }
        }
    }

    private fun setupGlassLayers(colors: Colors) {
        PanelMaterial.apply(context, colors, headerScrim,
            findViewById(R.id.clipboard_bottom_glass), clipboardRecyclerView)
    }

    private fun setupUndoBar(colors: Colors) {
        val bar = undoBar ?: run { postDelayed(hideUndoBarRunnable,6_000L); return }
        val text = undoText
        val button = undoButton

        val isDark = KeyboardTheme.isDarkThemeActive(context)
        val pillRadius = 24.dpToPx(resources).toFloat()

        // Clip strictly to pill shape outline
        bar.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, view.height / 2f)
            }
        }
        bar.clipToOutline = true

        // Consume touches inside the pill bounds so clicks never fall through to clipboard items beneath
        bar.setOnClickListener { /* Consume click */ }

        // Solid pill-shaped toast background without outline stroke
        val toastBgColor = if (isDark) {
            val funcBg = colors.get(ColorType.FUNCTIONAL_KEY_BACKGROUND)
            if (isDarkColor(funcBg)) ColorUtils.blendARGB(funcBg, Color.WHITE, 0.12f) else 0xFF2C2D30.toInt()
        } else {
            val funcBg = colors.get(ColorType.FUNCTIONAL_KEY_BACKGROUND)
            if (!isDarkColor(funcBg)) ColorUtils.blendARGB(funcBg, Color.BLACK, 0.08f) else 0xFFE9EAEC.toInt()
        }
        val bgDrawable = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = pillRadius
            setColor(toastBgColor)
        }
        bar.background = bgDrawable

        // Text styling: pure white in dark mode, pure black in light mode
        text?.setTextColor(if (isDark) Color.WHITE else Color.BLACK)

        // Solid accent pill button matching keyboard special keys
        val accentColor = colors.get(ColorType.SPECIAL_KEY_BACKGROUND)
        val buttonPill = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 1000f
            setColor(accentColor)
        }
        val rippleColor = ColorStateList.valueOf(
            ColorUtils.setAlphaComponent(if (isDark) Color.WHITE else Color.BLACK, 0x40)
        )
        val mask = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 1000f
            setColor(Color.BLACK)
        }
        button?.background = RippleDrawable(rippleColor, buttonPill, mask)

        // Pure white text in dark mode, pure black in light mode
        button?.setTextColor(if (isDark) Color.WHITE else Color.BLACK)

        if (text != null) KeyboardTypeface.applyToTextView(text)
        if (button != null) KeyboardTypeface.applyToTextView(button)
    }

    private fun setupHeader(colors: Colors) {
        setupGlassLayers(colors)
        setupHeaderButton(clearButton, colors)

        val passwordPasteOnly = clipboardHistoryManager.isPasswordPasteOnly()
        passwordPasteOnlyPanel = passwordPasteOnly
        val headerAction = if (passwordPasteOnly) ToolbarKey.PASTE else ToolbarKey.CLEAR_CLIPBOARD
        clearButton.setImageDrawable(
            KeyboardIconsSet.instance.getNewDrawable(headerAction.name, context))
        clearButton.contentDescription = context.getString(
            if (passwordPasteOnly) R.string.clipboard_password_paste_action
            else R.string.clear_clipboard)

        KeyboardTypeface.applyToTextView(
            titleView,
            titleView.text,
            android.graphics.Typeface.defaultFromStyle(android.graphics.Typeface.BOLD)
        )
        titleView.setTextColor(colors.get(ColorType.KEY_TEXT))
        val viewOnly = clipboardHistoryManager.isHistoryReadOnly()
        titleView.text = when {
            passwordPasteOnly -> context.getString(R.string.clipboard_password_paste_title)
            viewOnly -> "Clipboard · View only"
            else -> "Clipboard"
        }
        titleView.contentDescription = if (passwordPasteOnly)
            context.getString(R.string.clipboard_password_paste_title)
        else if (viewOnly)
            "Clipboard history is view only in Incognito. Selecting an item will not paste it."
        else "Clipboard. Long press for Smart snippets."
        clearButton.visibility = if (passwordPasteOnly) View.VISIBLE else View.GONE
        titleView.setOnClickListener(null)
        titleView.setOnLongClickListener {
            if (searchMode || recoveryExpanded || !::clipboardHistoryManager.isInitialized ||
                clipboardHistoryManager.isHistoryReadOnly() || passwordPasteOnly) false else {
                clipboardHistoryManager.manageSmartSnippets(); true
            }
        }
        titleView.isClickable = false
        titleView.isLongClickable = !viewOnly && !passwordPasteOnly
        androidx.core.view.ViewCompat.addAccessibilityAction(titleView,"Manage Smart snippets") { _,_ ->
            if (searchMode || recoveryExpanded || !::clipboardHistoryManager.isInitialized ||
                clipboardHistoryManager.isHistoryReadOnly() || passwordPasteOnly) false else {
                clipboardHistoryManager.manageSmartSnippets(); true
            }
        }
        
        clearButton.setOnClickListener(this)
    }

    private fun setupHeaderButton(button: ImageButton, colors: Colors) {
        // Clipboard utilities use neutral modifier colors, never the action-key accent.
        button.imageTintList = ColorStateList.valueOf(colors.get(ColorType.FUNCTIONAL_KEY_TEXT))
        button.background = createHeaderButtonBackground(colors)
        button.scaleType = ImageView.ScaleType.CENTER
        button.setPadding(0, 0, 0, 0)
    }

    private fun createHeaderButtonBackground(colors: Colors): RippleDrawable {
        val buttonShape = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 13.dpToPx(resources).toFloat()
            colors.setColor(this, ColorType.FUNCTIONAL_KEY_BACKGROUND)
        }
        val rippleColor = ColorStateList.valueOf(
            ColorUtils.setAlphaComponent(colors.get(ColorType.FUNCTIONAL_KEY_TEXT), 0x33)
        )
        val inset = 2.dpToPx(resources)
        val content = InsetDrawable(buttonShape, inset, inset, inset, inset)
        
        val maskShape = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 13.dpToPx(resources).toFloat()
            setColor(Color.BLACK)
        }
        val mask = InsetDrawable(maskShape, inset, inset, inset, inset)

        return RippleDrawable(
            rippleColor,
            content,
            mask
        )
    }

    /** Exactly the same semantic text/icon colors and round controls as Emoji Search. */
    private fun applySearchTheme(colors: Colors) {
        val textColor = colors.get(ColorType.TOOL_BAR_KEY)
        searchInput.setTextColor(textColor)
        searchChromaticInput.refreshInkTheme()
        searchInput.setHintTextColor(ColorUtils.setAlphaComponent(textColor, 0x80))
        val iconTint = ColorStateList.valueOf(colors.get(ColorType.FUNCTIONAL_KEY_TEXT))
        findViewById<ImageButton>(R.id.clipboard_search_back)?.apply {
            imageTintList = iconTint
            background = searchControlBackground(colors)
            scaleType = ImageView.ScaleType.CENTER
            setPadding(0, 0, 0, 0)
        }
        // A second opaque circle would look detached from the search capsule.
        // The clear glyph morphs out of the capsule itself as a light ripple.
        searchClearButton.imageTintList = iconTint
        searchClearButton.background = RippleDrawable(ColorStateList.valueOf(
            ColorUtils.setAlphaComponent(colors.get(ColorType.FUNCTIONAL_KEY_TEXT), 0x35)),
            null, null)
        // Query matches color the actual glyphs, never a rectangle behind text.
    }

    private fun searchControlBackground(colors: Colors): RippleDrawable {
        val circle = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            colors.setColor(this, ColorType.SPECIAL_KEY_BACKGROUND)
        }
        val inset = 3.dpToPx(resources)
        val content = InsetDrawable(circle, inset, inset, inset, inset)
        val mask = InsetDrawable(GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.BLACK)
        }, inset, inset, inset, inset)
        return RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(
            colors.get(ColorType.FUNCTIONAL_KEY_TEXT), 0x33)), content, mask)
    }

    private fun setupClipKey(params: KeyDrawParams) {
        clipboardAdapter.apply {
            itemBackgroundId = keyBackgroundId
            itemTypeFace = params.mTypeface
            itemTextColor = params.mTextColor
            itemTextSize = params.mLabelSize.toFloat()
        }
    }



    private fun setupBottomRowKeyboard(editorInfo: EditorInfo, listener: KeyboardActionListener) {
        val keyboardView = findViewById<MainKeyboardView>(R.id.bottom_row_keyboard)
        keyboardView.setKeyboardActionListener(object : KeyboardActionListener by listener {
            override fun onCodeInput(primaryCode: Int, x: Int, y: Int, isKeyRepeat: Boolean) {
                if (primaryCode == KeyCode.EMOJI_SEARCH) openSearch()
                else listener.onCodeInput(primaryCode, x, y, isKeyRepeat)
            }
        })
        clipboardRowKeyboard = keyboardView
        PointerTracker.switchTo(keyboardView)
        val kls = KeyboardLayoutSet.Builder.buildEmojiClipBottomRow(context, editorInfo)
        val keyboard = kls.getKeyboard(KeyboardId.ELEMENT_CLIPBOARD_BOTTOM_ROW)
        keyboardView.setKeyboard(keyboard)
    }

    fun setHardwareAcceleratedDrawingEnabled(enabled: Boolean) {
        if (!enabled) return
        // TODO: Should use LAYER_TYPE_SOFTWARE when hardware acceleration is off?
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    fun startClipboardHistory(
            historyManager: ClipboardHistoryManager,
            keyVisualAttr: KeyVisualAttributes?,
            editorInfo: EditorInfo,
            keyboardActionListener: KeyboardActionListener
    ) {
        cancelHeightMotion()
        this.keyboardActionListener = keyboardActionListener
        clipboardHistoryManager = historyManager
        initialize()
        historyManager.setVoiceRecoveryChangeListener(::refreshRecoveredTranscriptSection)
        getLatinIme()?.scanSavedVoiceAudio()
        val settings = Settings.getInstance()
        setupHeader(settings.current.mColors)
        setupUndoBar(settings.current.mColors)
        val passwordPasteOnly = historyManager.isPasswordPasteOnly()
        historyManager.prepareClipboardHistory()
        historyManager.setHistoryChangeListener(if (passwordPasteOnly) null else this)
        clipboardAdapter.clipboardHistoryManager = if (passwordPasteOnly) null else historyManager
        if (searchMode) closeSearch(animate = false)
        clearCompactRecovery()
        compactLayout = !passwordPasteOnly && runCatching {
            context.prefs().getString(Settings.PREF_CLIPBOARD_LAYOUT, "1") == "2"
        }.getOrDefault(false)
        clipboardAdapter.compactBrowse = compactLayout
        val browseManager = clipboardRecyclerView.layoutManager as? StaggeredGridLayoutManager
        if (browseManager?.spanCount != browseColumns()) {
            clipboardRecyclerView.layoutManager = StaggeredGridLayoutManager(browseColumns(), StaggeredGridLayoutManager.VERTICAL)
        }
        clipboardAdapter.setSearchQuery("")

        val params = KeyDrawParams()
        params.updateParams(clipboardLayoutParams.bottomRowKeyboardHeight, keyVisualAttr)
        KeyboardTypeface.customTypeface()?.let { params.mTypeface = it }
        setupClipKey(params)
        setupBottomRowKeyboard(editorInfo, keyboardActionListener)

        placeholderView.apply {
            KeyboardTypeface.applyToTextView(this)
            setTextColor(settings.current.mColors.get(ColorType.KEY_TEXT))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setText(if (passwordPasteOnly) R.string.clipboard_password_paste_explanation else R.string.clipboard_empty_state)
            if (passwordPasteOnly) visibility = View.VISIBLE
        }
        clipboardRecyclerView.visibility = if (passwordPasteOnly) View.GONE else View.VISIBLE
        placeholderView.visibility = if (passwordPasteOnly) View.VISIBLE else View.INVISIBLE
        clipboardRecyclerView.contentSuppressed = false
        refreshRecoveredTranscriptSection()
        findViewById<View>(R.id.clipboard_search_header).visibility = View.GONE
        findViewById<View>(R.id.clipboard_search_keyboard_host).visibility = View.GONE
        findViewById<View>(R.id.bottom_row_keyboard).visibility =
            if (passwordPasteOnly) View.GONE else View.VISIBLE
        findViewById<View>(R.id.clipboard_bottom_glass).visibility =
            if (passwordPasteOnly) View.GONE else View.VISIBLE
        clipboardRecyclerView.apply {
            adapter = clipboardAdapter
            val keyboardWidth = ResourceUtils.getKeyboardWidth(context, settings.current)
            val recyclerParams = layoutParams as FrameLayout.LayoutParams
            recyclerParams.width = keyboardWidth
            recyclerParams.gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = recyclerParams

            // set side padding
            val keyboardAttr = context.obtainStyledAttributes(
                null, R.styleable.Keyboard, R.attr.keyboardStyle, R.style.Keyboard)
            val leftPadding = (keyboardAttr.getFraction(R.styleable.Keyboard_keyboardLeftPadding,
                keyboardWidth, keyboardWidth, 0f)
                    * settings.current.mSidePaddingScale).toInt()
            val rightPadding =  (keyboardAttr.getFraction(R.styleable.Keyboard_keyboardRightPadding,
                keyboardWidth, keyboardWidth, 0f)
                    * settings.current.mSidePaddingScale).toInt()
            keyboardAttr.recycle()
            setPadding(leftPadding, paddingTop, rightPadding, paddingBottom)
        }
        updateBottomLayerGeometry(findViewById<View>(R.id.bottom_row_keyboard).height)


    }

    fun stopClipboardHistory() {
        setSnippetWorkspaceExpanded(false)
        if (::clipboardHistoryManager.isInitialized) {
            if (::clipboardRecyclerView.isInitialized && clipboardRecyclerView.adapter != null)
                clipboardHistoryManager.dismissExtraction()
            clipboardHistoryManager.setVoiceRecoveryChangeListener(null)
        }
        cancelHeightMotion()
        if (searchMode) closeSearch(animate = false)
        hideUndoBar()
        removeCallbacks(hideUndoBarRunnable)
        undoBar?.removeCallbacks(hideUndoBarRunnable)
        lastDismissedEntry = null
        lastDismissedPosition = -1
        if (::recoveredSection.isInitialized) recoveredSection.bind(emptyList(), {}, {})
        clearCompactRecovery()
        if (::clipboardRecyclerView.isInitialized) {
            clipboardRecyclerView.hasExternalContent = false
            clipboardRecyclerView.clipToPadding = false
        }
        if (!this::clipboardAdapter.isInitialized) return
        // Do not retain transient Clipboard pixels in the offscreen GPU list.
        PanelMaterial.apply(context, Settings.getValues().mColors, headerScrim,
            findViewById(R.id.clipboard_bottom_glass), null)
        val wasOpen = clipboardRecyclerView.adapter != null
        clipboardRecyclerView.adapter = null
        if (wasOpen) clipboardHistoryManager.onSmartSnippetClipboardClosed()
        clipboardHistoryManager.setHistoryChangeListener(null)
        clipboardAdapter.clipboardHistoryManager = null
    }

    fun deleteFromItemMenu(id: Long): Boolean {
        if (!::clipboardHistoryManager.isInitialized || !clipboardHistoryManager.mayConfigureSmartSnippets()) return false
        val (position,removed) = clipboardHistoryManager.removeUnpinnedEntryById(id) ?: return false
        if (clipboardAdapter.isFiltered) clipboardAdapter.refreshSearchResults() else clipboardAdapter.notifyDataSetChanged()
        onClipDismissed(removed,position)
        return true
    }

    override fun onClipDismissed(entry: ClipboardHistoryEntry, originalPosition: Int) {
        showUndoBar(entry, originalPosition)
    }

    private fun showUndoBar(entry: ClipboardHistoryEntry, position: Int) {
        lastDismissedEntry?.let(clipboardHistoryManager::finalizeRemovedEntry)
        lastDismissedEntry = entry
        lastDismissedPosition = position

        removeCallbacks(hideUndoBarRunnable)
        val footer = rootView.findViewById<BoardFooterView>(R.id.board_footer)
        if (footer != null && footer.isShown) {
            // The old panel overlay floated above the card grid and sometimes
            // occluded its live glass. The owner requested the temporary Undo
            // action in the vacant fixed footer, between ABC and mic.
            undoBar?.animate()?.cancel()
            undoBar?.visibility = View.GONE
            footer.showContextAction(footerUndoOwner,
                R.string.board_footer_action_removed, R.string.undo) {
                restoreLastDismissedEntry()
            }
            postDelayed(hideUndoBarRunnable, 6_000L)
            return
        }

        val bar = undoBar ?: return
        val text = undoText
        val button = undoButton

        removeCallbacks(hideUndoBarRunnable)
        bar.removeCallbacks(hideUndoBarRunnable)
        bar.animate().cancel()

        text?.text = context.getString(R.string.clipboard_clip_deleted)
        button?.setOnClickListener {
            AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, it, HapticEvent.KEY_PRESS)
            restoreLastDismissedEntry()
        }

        if (bar.visibility != View.VISIBLE) bar.alpha = 0f
        bar.visibility = View.VISIBLE
        bar.animate().alpha(1f).setDuration(180).start()
        bar.postDelayed(hideUndoBarRunnable, 10000)
    }

    private fun restoreLastDismissedEntry() {
        val clip = lastDismissedEntry
        if (clip != null) {
            val restoredPos = clipboardHistoryManager.restoreEntry(clip, lastDismissedPosition)
            if (restoredPos >= 0) {
                clipboardAdapter.notifyItemInserted(restoredPos)
                clipboardRecyclerView.smoothScrollToPosition(restoredPos)
            }
        }
        hideUndoBar()
    }

    private fun hideUndoBar() {
        removeCallbacks(hideUndoBarRunnable)
        rootView.findViewById<BoardFooterView>(R.id.board_footer)
            ?.clearContextAction(footerUndoOwner)
        // The modern footer path intentionally never inflates/displays the
        // legacy floating bar. Expiry must still discard the clipboard entry
        // reference even if that optional view was never created.
        if (::clipboardHistoryManager.isInitialized) lastDismissedEntry?.let(clipboardHistoryManager::finalizeRemovedEntry)
        lastDismissedEntry = null
        lastDismissedPosition = -1
        val bar = undoBar ?: return
        bar.removeCallbacks(hideUndoBarRunnable)
        bar.animate().cancel()
        if (bar.visibility == View.VISIBLE) {
            bar.animate().alpha(0f).setDuration(180).withEndAction {
                bar.visibility = View.GONE
            }.start()
        }
    }


    private fun setupSearchControls() {
        searchHeader = findViewById(R.id.clipboard_search_header)
        searchInput = findViewById(R.id.clipboard_search_text)
        searchKeyboardHost = findViewById(R.id.clipboard_search_keyboard_host)
        searchClearButton = findViewById(R.id.clipboard_search_clear)
        searchChromaticInput = searchInput as ChromaticSearchEditText
        searchKeyboardHost.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
            if (searchMode) updateSearchKeyboardClearance(bottom - top)
        }
        searchInput.setShowSoftInputOnFocus(false)
        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val query = s?.toString().orEmpty()
                morphSearchClear(query.isNotEmpty())
                if (::clipboardAdapter.isInitialized && ::clipboardRecyclerView.isInitialized) {
                    clipboardAdapter.setSearchQuery(query)
                    clipboardRecyclerView.scrollToPosition(0)
                    showSearchMatch(query.isNotBlank())
                    // Results are already current; never restart a full-list animation per keystroke.
                }
            }
        })
        findViewById<ImageButton>(R.id.clipboard_search_back).setOnClickListener { closeSearch() }
        searchClearButton.setOnClickListener {
            searchInput.setText("")
        }
    }

    /** The X comes from the same pill, with only compositor properties moving. */
    private fun morphSearchClear(show: Boolean) {
        if (show == searchClearRevealed) return
        val wasVisible = searchClearButton.visibility == View.VISIBLE
        searchClearRevealed = show
        searchClearButton.animate().cancel()
        searchClearButton.isEnabled = show
        val offset = 8.dpToPx(resources).toFloat()
        if (!KeyboardMotionSpec.enabled() || !isShown) {
            searchClearButton.alpha = if (show) 1f else 0f
            searchClearButton.scaleX = if (show) 1f else 0.55f
            searchClearButton.scaleY = searchClearButton.scaleX
            searchClearButton.translationX = if (show) 0f else offset
            searchClearButton.visibility = if (show) View.VISIBLE else View.INVISIBLE
            return
        }
        if (show) {
            if (!wasVisible) {
                searchClearButton.alpha = 0f
                searchClearButton.scaleX = 0.55f
                searchClearButton.scaleY = 0.55f
                searchClearButton.translationX = offset
            }
            searchClearButton.visibility = View.VISIBLE
            searchClearButton.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .translationX(0f).setDuration(170).start()
        } else {
            searchClearButton.animate().alpha(0f).scaleX(0.55f).scaleY(0.55f)
                .translationX(offset).setDuration(140)
                .withEndAction {
                    if (!searchClearRevealed) searchClearButton.visibility = View.INVISIBLE
                }.start()
        }
    }

    /** Chromatic query glyphs, with normal selection and an uncolored capsule. */
    private fun showSearchMatch(hasQuery: Boolean) {
        searchChromaticInput.showMatchedInk(hasQuery)
    }

    private fun applySearchResultsLayout(search: Boolean) {
        val list = clipboardRecyclerView
        if (search) {
            list.clipToPadding = false
            normalListState = list.layoutManager?.onSaveInstanceState()
            clipboardAdapter.horizontalSearchRow = true
            list.horizontalSearchMode = true
            list.layoutManager = LinearLayoutManager(context, RecyclerView.HORIZONTAL, false)
        } else {
            clipboardAdapter.horizontalSearchRow = false
            list.horizontalSearchMode = false
            val columns = browseColumns()
            val manager = StaggeredGridLayoutManager(columns, StaggeredGridLayoutManager.VERTICAL)
            list.layoutManager = manager
            normalListState?.let { manager.onRestoreInstanceState(it) }
            normalListState = null
        }
        (list.layoutParams as FrameLayout.LayoutParams).let { params ->
            // Search owns the entire gap between its fixed 48dp field and the
            // REAL alphabet top. A fixed 96dp card lane left a dead band on
            // a reference device even though the outer Search body was expanded.
            params.height = ViewGroup.LayoutParams.MATCH_PARENT
            params.topMargin = if (search) 48.dpToPx(resources) else 0
            params.bottomMargin = if (search) searchKeyboardClearance else 0
            params.gravity = if (search) Gravity.TOP else Gravity.CENTER_HORIZONTAL
            list.layoutParams = params
        }
        val top = if (search) 0 else resources.getDimensionPixelSize(R.dimen.panel_content_top_inset) +
            if (::recoveredSection.isInitialized && recoveredSection.visibility == View.VISIBLE)
                recoveredSection.layoutParams.height else 0
        list.setPadding(list.paddingLeft, top, list.paddingRight,
            if (search) 0 else list.paddingBottom)
        (placeholderView.layoutParams as FrameLayout.LayoutParams).let { params ->
            params.gravity = if (search) Gravity.TOP else Gravity.CENTER
            params.topMargin = if (search) 48.dpToPx(resources) else 0
            params.bottomMargin = if (search) searchKeyboardClearance else 0
            params.height = if (search) ViewGroup.LayoutParams.MATCH_PARENT
                else ViewGroup.LayoutParams.WRAP_CONTENT
            placeholderView.layoutParams = params
        }
        clipboardAdapter.notifyDataSetChanged()
    }

    /** Dock the horizontal cards to the measured alphabet, including resize/rotation. */
    private fun updateSearchKeyboardClearance(measuredKeyboardHeight: Int) {
        if (!searchMode || measuredKeyboardHeight <= 0
                || searchKeyboardClearance == measuredKeyboardHeight) return
        searchKeyboardClearance = measuredKeyboardHeight
        for (view in arrayOf(clipboardRecyclerView, placeholderView)) {
            val params = view.layoutParams as FrameLayout.LayoutParams
            if (params.bottomMargin != measuredKeyboardHeight) {
                params.bottomMargin = measuredKeyboardHeight
                view.layoutParams = params
            }
        }
    }

    private fun openSearch() {
        if (searchMode || !::clipboardHistoryManager.isInitialized) return
        searchGestureGeneration++
        val switcher = KeyboardSwitcher.getInstance()
        val typing = switcher.mainKeyboardView ?: return
        prepareHeightMotion()
        searchMode = true
        clearCompactRecovery()
        recoveredSection.bind(emptyList(), {}, {})
        clipboardRecyclerView.hasExternalContent = false
        searchShifted = false
        applySearchTheme(Settings.getValues().mColors)
        applySearchResultsLayout(true)
        searchHeader.visibility = View.VISIBLE
        titleView.visibility = View.INVISIBLE
        clipboardRowKeyboard?.visibility = View.GONE
        findViewById<View>(R.id.clipboard_bottom_glass).visibility = View.GONE
        searchKeyboardHost.visibility = View.VISIBLE
        placeholderView.setText(R.string.clipboard_search_no_matches)
        (typing.parent as? ViewGroup)?.removeView(typing)
        searchKeyboardHost.addView(typing, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        updateSearchKeyboardClearance(typing.height)
        typing.visibility = View.VISIBLE
        switcher.setAlphabetKeyboard()
        typing.setKeyboardActionListener(searchTypingListener())
        PointerTracker.switchTo(typing)
        searchInput.requestFocus()
        searchInput.setSelection(searchInput.length())
        searchKeyboardHost.requestLayout()
        requestLayout()
    }

    private fun closeSearch(animate: Boolean = true) {
        if (!searchMode) return
        KeyboardMotionSpec.reset(clipboardRecyclerView)
        searchGestureGeneration++
        searchChromaticInput.showMatchedInk(false)
        if (animate) prepareHeightMotion() else cancelHeightMotion()
        searchMode = false
        refreshRecoveredTranscriptSection()
        searchHeader.visibility = View.GONE
        titleView.visibility = View.VISIBLE
        searchInput.setText("")
        clipboardAdapter.setSearchQuery("")
        searchKeyboardClearance = 0
        applySearchResultsLayout(false)
        placeholderView.setText(R.string.clipboard_empty_state)
        val switcher = KeyboardSwitcher.getInstance()
        val typing = switcher.mainKeyboardView
        if (typing != null && typing.parent === searchKeyboardHost) {
            searchKeyboardHost.removeView(typing)
            (switcher.wrapperView as? ViewGroup)?.addView(typing, 0)
            typing.setKeyboardActionListener(keyboardActionListener)
            typing.visibility = View.GONE
        }
        searchKeyboardHost.visibility = View.GONE
        clipboardRowKeyboard?.let {
            it.visibility = View.VISIBLE
            PointerTracker.switchTo(it)
            updateBottomLayerGeometry(it.height)
        }
        findViewById<View>(R.id.clipboard_bottom_glass).visibility = View.VISIBLE
        searchInput.clearFocus()
        requestLayout()
    }

    /** Called only from the separate ABC footer, never by Search typing keys. */
    fun exitSearchForAlphabet() {
        if (searchMode) closeSearch(animate = false)
    }

    /** Shared footer ABC switches once, immediately, with no 260 ms hold. */
    fun collapseSearchForFooterAlphabet(switchToAlphabet: Runnable): Boolean {
        if (!searchMode) return false
        closeSearch(animate = false)
        if (!searchMode) switchToAlphabet.run()
        return true
    }

    private fun insertSearchText(value: String) {
        val edit = searchInput.text ?: return
        val start = searchInput.selectionStart.coerceAtLeast(0)
        val end = searchInput.selectionEnd.coerceAtLeast(start)
        edit.replace(start, end, value)
        searchInput.setSelection(start + value.length)
    }

    private fun deleteSearchCharacter() {
        val edit = searchInput.text ?: return
        val start = searchInput.selectionStart.coerceAtLeast(0)
        val end = searchInput.selectionEnd.coerceAtLeast(start)
        if (end > start) { edit.delete(start, end); return }
        if (start > 0) {
            val previous = Character.offsetByCodePoints(edit, start, -1)
            edit.delete(previous, start)
        }
    }

    private fun searchTypingListener(): KeyboardActionListener {
        val base = keyboardActionListener
        return object : KeyboardActionListener by base {
            override fun onCodeInput(primaryCode: Int, x: Int, y: Int, isKeyRepeat: Boolean) {
                if (!searchMode) return
                val switcher = KeyboardSwitcher.getInstance()
                when (primaryCode) {
                    KeyCode.DELETE -> deleteSearchCharacter()
                    KeyCode.SHIFT -> {
                        searchShifted = !searchShifted
                        if (searchShifted) switcher.setAlphabetManualShiftedKeyboard()
                        else switcher.setAlphabetKeyboard()
                        switcher.mainKeyboardView?.setKeyboardActionListener(this)
                    }
                    KeyCode.SYMBOL -> {
                        switcher.setSymbolsKeyboard()
                        switcher.mainKeyboardView?.setKeyboardActionListener(this)
                    }
                    KeyCode.SYMBOL_ALPHA, KeyCode.ALPHA -> {
                        searchShifted = false
                        switcher.setAlphabetKeyboard()
                        switcher.mainKeyboardView?.setKeyboardActionListener(this)
                    }
                    KeyCode.NUMPAD -> {
                        switcher.setNumpadKeyboard()
                        switcher.mainKeyboardView?.setKeyboardActionListener(this)
                    }
                    Constants.CODE_ENTER -> searchInput.requestFocus()
                    else -> if (primaryCode >= Constants.CODE_SPACE)
                        insertSearchText(String(Character.toChars(primaryCode)))
                }
            }
            override fun onTextInput(text: String) { if (searchMode) insertSearchText(text) }
            override fun onKeyDown(keyCode: Int, keyEvent: KeyEvent): Boolean =
                searchInput.dispatchKeyEvent(keyEvent)
            override fun onKeyUp(keyCode: Int, keyEvent: KeyEvent): Boolean =
                searchInput.dispatchKeyEvent(keyEvent)
            // Decode the gesture against the same native dictionary as Emoji/GIF
            // Search, but commit only into this private filter EditText. Never
            // forward a batch event to the host application's InputConnection.
            override fun onStartBatchInput() {
                if (searchMode) searchInput.isCursorVisible = true
            }
            override fun onUpdateBatchInput(batchPointers: helium314.keyboard.latin.common.InputPointers) = Unit
            override fun onEndBatchInput(batchPointers: helium314.keyboard.latin.common.InputPointers) {
                if (!searchMode) return
                val session = searchGestureGeneration
                val keyboard = KeyboardSwitcher.getInstance().mainKeyboardView?.keyboard ?: return
                getLatinIme()?.getKlipySearchGestureSuggestion(batchPointers, keyboard,
                    object : Suggest.OnGetSuggestedWordsCallback {
                        override fun onGetSuggestedWords(words: SuggestedWords?) {
                            val text = words?.takeUnless { it.isEmpty }?.getWord(0)
                                ?.takeIf { it.isNotBlank() } ?: return
                            post {
                                if (ClipboardSearchGestureGate.accepts(searchMode,
                                    session, searchGestureGeneration,
                                    isAttachedToWindow, searchInput.hasFocus())) {
                                    insertSearchText(text)
                                }
                            }
                        }
                    })
            }
            override fun onCancelBatchInput() { searchGestureGeneration++ }
        }
    }

    private fun getLatinIme(): LatinIME? {
        var current: Context = context
        while (true) {
            if (current is LatinIME) return current
            current = (current as? ContextWrapper)?.baseContext ?: return null
        }
    }

    fun requestClearWithSlide() {
        if (searchMode || !::clipboardHistoryManager.isInitialized ||
            clipboardHistoryManager.isHistoryReadOnly()) return
        val keyboard = clipboardRowKeyboard ?: return
        val manager = clipboardHistoryManager
        // ID-only snapshot: a clip arriving or being pinned during the animation
        // invalidates consent, rather than silently deleting newly arrived data.
        val unpinnedIds = (0 until manager.getHistorySize()).mapNotNull { index ->
            manager.getHistoryEntry(index)?.takeIf { !it.isPinned }?.id
        }
        if (unpinnedIds.isEmpty()) return
        getLatinIme()?.requestClipboardClearConfirmation(keyboard, Runnable {
            val nowIds = (0 until manager.getHistorySize()).mapNotNull { index ->
                manager.getHistoryEntry(index)?.takeIf { !it.isPinned }?.id
            }
            if (unpinnedIds == nowIds && !searchMode && clipboardHistoryManager === manager &&
                !manager.isHistoryReadOnly()) {
                // Existing implementation preserves pinned clips and clears only
                // proven same-origin, same-timestamp/digest OS clipboard content.
                manager.clearHistory()
                clipboardAdapter.notifyDataSetChanged()
            }
        })
    }

    override fun onClick(view: View) {
        if (view === clearButton) {
            if (!::clipboardHistoryManager.isInitialized) return
            if (passwordPasteOnlyPanel) {
                if (clipboardHistoryManager.isPasswordPasteOnly()) clipboardHistoryManager.requestPrimaryPaste()
            } else if (!clipboardHistoryManager.isPasswordPasteOnly()) requestClearWithSlide()
        }
    }

    override fun onKeyDown(clipId: Long) {
        keyboardActionListener.onPressKey(KeyCode.NOT_SPECIFIED, 0, true, HapticEvent.KEY_PRESS)
    }

    override fun onKeyUp(clipId: Long) {
        val clipContent = clipboardHistoryManager.getHistoryEntryContent(clipId)
        val outcome = clipContent?.let(clipboardHistoryManager::pasteHistoryEntry)
        keyboardActionListener.onReleaseKey(KeyCode.NOT_SPECIFIED, false)
        if (outcome != null && outcome != helium314.keyboard.latin.ClipboardHistoryPasteOutcome.REJECTED &&
            Settings.getValues().mAlphaAfterClipHistoryEntry)
            keyboardActionListener.onCodeInput(KeyCode.ALPHA, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
    }

    private fun refreshRecoveredTranscriptSection() {
        if (!::recoveredSection.isInitialized || !::clipboardHistoryManager.isInitialized) return
        val recoveryAllowed = !searchMode && !clipboardHistoryManager.isPasswordPasteOnly() &&
            !clipboardHistoryManager.isHistoryReadOnly()
        val items = if (recoveryAllowed) clipboardHistoryManager.getRecoveredTranscripts() else emptyList()
        val ime=getLatinIme()
        if (compactLayout) {
            if (recoveredSection.visibility == View.VISIBLE) recoveredSection.bind(emptyList(), {}, {})
            refreshCompactRecovery(items, ime, recoveryAllowed && ime?.hasVoiceRecoveryChoices() == true)
            clipboardRecyclerView.hasExternalContent = false
            clipboardRecyclerView.clipToPadding = !searchMode
            val top = resources.getDimensionPixelSize(R.dimen.panel_content_top_inset)
            if (!searchMode && clipboardRecyclerView.paddingTop != top)
                clipboardRecyclerView.setPadding(clipboardRecyclerView.paddingLeft, top,
                    clipboardRecyclerView.paddingRight, clipboardRecyclerView.paddingBottom)
            return
        }
        if (recoveryAllowed && ime?.hasVoiceRecoveryChoices()==true)
            recoveredSection.bindCombined(items, ::insertRecoveredTranscript, ::dismissRecoveredTranscript,
                { ime.openVoiceRecoveryChoices(false) }, { ime.openVoiceRecoveryChoices(true) })
        else recoveredSection.bind(items, ::insertRecoveredTranscript, ::dismissRecoveredTranscript)
        if (::clipboardRecyclerView.isInitialized) {
            clipboardRecyclerView.hasExternalContent = recoveredSection.visibility == View.VISIBLE
            // The recovery heading is a fixed sibling. Do not draw scrolling text through it.
            clipboardRecyclerView.clipToPadding = recoveredSection.visibility == View.VISIBLE
        }
        if (::clipboardRecyclerView.isInitialized) {
            val top = resources.getDimensionPixelSize(R.dimen.panel_content_top_inset) +
                if (recoveredSection.visibility == View.VISIBLE) recoveredSection.layoutParams.height else 0
            if (!searchMode && clipboardRecyclerView.paddingTop != top) {
                clipboardRecyclerView.setPadding(clipboardRecyclerView.paddingLeft, top,
                    clipboardRecyclerView.paddingRight, clipboardRecyclerView.paddingBottom)
            }
        }
    }

    private fun clearCompactRecovery() {
        val wasExpanded = recoveryExpanded
        recoveryExpanded = false
        if (!::compactRecoveryButton.isInitialized) return
        compactRecoveryButton.visibility = View.GONE
        compactRecoveryScroll.visibility = View.GONE
        compactRecoveryBody.removeAllViews()
        clipboardRecyclerView.contentSuppressed = false
        if (wasExpanded && ::titleView.isInitialized &&
            ::clipboardHistoryManager.isInitialized &&
            !clipboardHistoryManager.isPasswordPasteOnly() &&
            !clipboardHistoryManager.isHistoryReadOnly()) {
            titleView.setText(R.string.clipboard)
            titleView.contentDescription = "Clipboard. Long press for Smart snippets."
        }
    }

    private fun refreshCompactRecovery(
        items: List<helium314.keyboard.latin.voice.RecoveredTranscript>,
        ime: LatinIME?,
        hasAudio: Boolean,
    ) {
        if (!::compactRecoveryButton.isInitialized) return
        if (items.isEmpty() && !hasAudio) {
            clearCompactRecovery()
            return
        }
        val colors = Settings.getValues().mColors
        val ink = colors.get(ColorType.FUNCTIONAL_KEY_TEXT)
        compactRecoveryButton.apply {
            visibility = View.VISIBLE
            isFocusable = true
            background = createHeaderButtonBackground(colors)
            setTextColor(ink)
            text = if (!recoveryExpanded && items.isNotEmpty()) items.size.toString() else ""
            val icon = context.getDrawable(if (recoveryExpanded) R.drawable.ic_arrow_back
                else if (hasAudio) R.drawable.ic_board_context_recover_audio else R.drawable.ic_board_mic)
                ?.mutate()?.apply {
                    setTint(ink)
                    val size = 22.dpToPx(resources)
                    setBounds(0, 0, size, size)
                }
            setCompoundDrawablesRelative(icon, null, null, null)
            compoundDrawablePadding = 2.dpToPx(resources)
            contentDescription = context.getString(if (recoveryExpanded)
                R.string.clipboard_recovery_back else R.string.board_voice_recovery_title)
            KeyboardTypeface.applyToTextView(this)
        }
        clipboardRecyclerView.contentSuppressed = recoveryExpanded
        compactRecoveryScroll.visibility = if (recoveryExpanded) View.VISIBLE else View.GONE
        compactRecoveryBody.removeAllViews()
        if (!recoveryExpanded) {
            titleView.setText(R.string.clipboard)
            titleView.contentDescription = "Clipboard. Long press for Smart snippets."
            return
        }
        titleView.setText(R.string.board_voice_recovery_title)
        titleView.contentDescription = titleView.text
        val bodyInk = colors.get(ColorType.KEY_TEXT)
        fun action(label: Int, perform: () -> Unit): TextView = TextView(context).apply {
            setText(label)
            gravity = Gravity.CENTER
            setTextColor(ink)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            minHeight = 44.dpToPx(resources)
            background = createHeaderButtonBackground(colors)
            isFocusable = true
            setOnClickListener { perform() }
            KeyboardTypeface.applyToTextView(this)
        }
        if (hasAudio && ime != null) {
            val audio = RecoveredTranscriptSectionView(context)
            audio.bindSavedAudio({ ime.openVoiceRecoveryChoices(false) }, { ime.openVoiceRecoveryChoices(true) })
            compactRecoveryBody.addView(audio, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 52.dpToPx(resources)))
        }
        for (item in items) {
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(8.dpToPx(resources), 6.dpToPx(resources), 8.dpToPx(resources), 4.dpToPx(resources))
                background = GradientDrawable().apply {
                    cornerRadius = 14.dpToPx(resources).toFloat()
                    colors.setColor(this, ColorType.FUNCTIONAL_KEY_BACKGROUND)
                }
            }
            val preview = TextView(context).apply {
                text = item.text.take(320)
                maxLines = 3
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextColor(bodyInk)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                KeyboardTypeface.applyToTextView(this)
            }
            card.addView(preview, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            val actions = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            fun addAction(button: TextView) = actions.addView(button,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addAction(action(R.string.clipboard_recovery_paste) { insertRecoveredTranscript(item.id) })
            addAction(action(R.string.clipboard_recovery_preview) {
                preview.text = item.text
                preview.maxLines = Int.MAX_VALUE
                preview.ellipsize = null
            })
            addAction(action(R.string.clipboard_recovery_dismiss) { dismissRecoveredTranscript(item.id) })
            card.addView(actions)
            compactRecoveryBody.addView(card, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = 6.dpToPx(resources)
            })
        }
    }

    private fun insertRecoveredTranscript(id: Long) {
        val item = clipboardHistoryManager.getRecoveredTranscript(id) ?: return
        val ime = getLatinIme() ?: return
        // The tap is an explicit new destination choice. Unlike a delayed
        // decoder callback, it may commit only to the *current* eligible field.
        if (ime.insertRecoveredVoiceText(item.text)) {
            refreshRecoveredTranscriptSection()
            announceForAccessibility(context.getString(R.string.board_recovered_transcript_inserted))
            if (Settings.getValues().mAlphaAfterClipHistoryEntry) {
                keyboardActionListener.onCodeInput(KeyCode.ALPHA,
                    Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
            }
        }
    }

    private fun dismissRecoveredTranscript(id: Long) {
        clipboardHistoryManager.consumeRecoveredTranscript(id)
        refreshRecoveredTranscriptSection()
    }

    override fun onClipInserted(position: Int) {
        if (clipboardAdapter.isFiltered) { clipboardAdapter.refreshSearchResults(); return }
        clipboardAdapter.notifyDataSetChanged() // clear-footer count may have changed
        clipboardRecyclerView.smoothScrollToPosition(position)
    }

    override fun onClipsRemoved(position: Int, count: Int) {
        if (clipboardAdapter.isFiltered) { clipboardAdapter.refreshSearchResults(); return }
        clipboardAdapter.notifyDataSetChanged()
    }

    override fun onClipMoved(oldPosition: Int, newPosition: Int) {
        if (clipboardAdapter.isFiltered) { clipboardAdapter.refreshSearchResults(); return }
        clipboardAdapter.notifyDataSetChanged()
        if (newPosition < oldPosition) clipboardRecyclerView.smoothScrollToPosition(newPosition)
    }

    override fun onSharedPreferenceChanged(prefs: SharedPreferences?, key: String?) {
        // The setting can only be changed from a settings screen, but adding it to this listener seems necessary: https://github.com/HeliBorg/HeliBoard/pull/1903#issuecomment-3478424606
        if (::clipboardHistoryManager.isInitialized && key == Settings.PREF_CLIPBOARD_HISTORY_PINNED_FIRST) {
            // Ensure settings are reloaded first
            Settings.getInstance().onSharedPreferenceChanged(prefs, key)
            clipboardHistoryManager.sortHistoryEntries()
            if (isShown && windowVisibility == VISIBLE && ::clipboardRecyclerView.isInitialized &&
                clipboardRecyclerView.adapter != null) clipboardAdapter.notifyDataSetChanged()
        }
    }
}
