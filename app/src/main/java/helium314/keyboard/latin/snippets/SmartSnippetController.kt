// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.snippets

import android.content.Context
import android.os.SystemClock
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.FrameLayout
import android.os.Build
import android.view.Gravity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import helium314.keyboard.keyboard.clipboard.ClipboardHistoryView
import androidx.core.content.ContextCompat
import androidx.core.view.isGone
import androidx.core.view.ViewCompat
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.AppsManager
import helium314.keyboard.latin.ClipboardEntityExtractor
import helium314.keyboard.latin.ClipboardHistoryEntry
import helium314.keyboard.latin.ClipboardHistoryManager
import helium314.keyboard.latin.ClipboardImageHistoryClip
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.brain.SmartPastePolicy
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.databinding.ClipboardSuggestionBinding
import helium314.keyboard.latin.suggestions.ClipboardAccessoryView
import helium314.keyboard.latin.utils.getPlatformDialogThemeContext
import java.util.Calendar

/** Main-thread UI receipts, no background monitoring or word-model involvement. */
internal class SmartSnippetController(
    private val ime: LatinIME, private val history: ClipboardHistoryManager
) {
    private val session = SmartSnippetSession()
    private var root: ClipboardAccessoryView? = null
    private var visibleRule: SnippetRule? = null
    private var visibleEpoch = -1L
    private var visibleConnection: InputConnection? = null
    private var expiry: Runnable? = null
    private var refresh: Runnable? = null
    private var panel: View? = null
    private var hiddenAccessibility = emptyList<Pair<View, Int>>()
    private var configuredRules: List<SnippetRule> = emptyList()
    private var notBefore = 0L
    private var activePackage: String? = null

    private fun privateEditor() = !history.mayConfigureSmartSnippets()
    private fun mayConfigure() = !privateEditor() && Settings.getInstance().current.mClipboardHistoryEnabled
    private fun eligibleEditor(editor: EditorInfo?) = !privateEditor() &&
        editor?.packageName != ime.packageName &&
        Settings.getInstance().current.mClipboardHistoryEnabled &&
        !Settings.getInstance().current.isApplicationSpecifiedCompletionsOn() &&
        SmartPastePolicy.destination(editor) == SmartPastePolicy.Destination.GENERAL &&
        editor?.hintText?.toString()?.let {
            !Regex("(?i)\\b(search|password|username|user name|login|credit card|security code|card number|cvv|cvc)\\b").containsMatchIn(it.take(160))
        } != false &&
        editor?.fieldName?.let {
            !Regex("(?i)(search|password|username|login|cardnumber|cvv|cvc)").containsMatchIn(it.take(160))
        } != false
    private fun panelOpen() = KeyboardSwitcher.getInstance().run {
        isShowingClipboardHistory || isShowingEmojiPalettes || isShowingAiWritingTools ||
            isShowingAccessPointMenu || isShowingKlipyPalettes
    }
    private fun clock() = SystemClock.elapsedRealtime()
    private fun boundary(): SnippetBoundary = when (ime.cachedSmartSnippetBoundary()) {
        1 -> SnippetBoundary.EMPTY
        2 -> SnippetBoundary.NEW_LINE
        else -> SnippetBoundary.NONE
    }
    // The host may not provide initial cursor offsets (e.g. some Compose/WebView editors).
    // Only use a coherent surrounding-text receipt in that case; never guess selection.
    private fun verifiedBoundary(connection: InputConnection): SnippetBoundary {
        val cached = boundary()
        if (cached != SnippetBoundary.NONE)
            return if (liveBoundary(connection,cached)) cached else SnippetBoundary.NONE
        if (Build.VERSION.SDK_INT < 31 || ime.smartPasteIsComposing()) return SnippetBoundary.NONE
        return try {
            val surrounding = connection.getSurroundingText(1,1,0) ?: return SnippetBoundary.NONE
            if (surrounding.selectionStart != surrounding.selectionEnd ||
                surrounding.selectionEnd != surrounding.text.length ||
                surrounding.selectionStart < 0) return SnippetBoundary.NONE
            val before = surrounding.text.subSequence(0,surrounding.selectionStart)
            when {
                before.isEmpty() && surrounding.offset == 0 -> SnippetBoundary.EMPTY
                before.endsWith("\n") -> SnippetBoundary.NEW_LINE
                else -> SnippetBoundary.NONE
            }
        } catch (_: RuntimeException) { SnippetBoundary.NONE }
    }
    private fun eligible(rule: SnippetRule, boundary: SnippetBoundary, calendar: Calendar, now: Long): Boolean {
        val pkg = activePackage ?: return false
        return session.eligible(rule,pkg,now,SmartSnippetStore.today(calendar),calendar.get(Calendar.DAY_OF_WEEK),
            calendar.get(Calendar.HOUR_OF_DAY),boundary,visibleRule?.id == rule.id && root?.retired == false)
    }
    private fun candidates(boundary: SnippetBoundary): List<SnippetRule> {
        val now = clock()
        val cal = Calendar.getInstance()
        return configuredRules.filter { eligible(it,boundary,cal,now) }
    }

    fun beginEditor(editor: EditorInfo?) {
        hide()
        dismissDialog()
        if (!eligibleEditor(editor)) {
            if (privateEditor()) { SmartSnippetStore.discardCache(); session.reset() }
            configuredRules = emptyList()
            if (editor?.packageName != activePackage) session.reset()
            activePackage = editor?.packageName
            return
        }
        val pkg = editor?.packageName ?: return
        if (pkg != activePackage) notBefore = 0L
        configuredRules = SmartSnippetStore.snapshot(ime).filter { it.matches(pkg) }
        session.enter(pkg,clock(),configuredRules)
        activePackage = pkg
        candidates(SnippetBoundary.NONE) // Start each fixed window on editor entry, not on first render.
    }
    fun resumeEditor(editor: EditorInfo?) {
        // Startup callbacks can arrive before onWindowShown; do not renew an existing visit.
        if (activePackage != editor?.packageName || configuredRules.isEmpty()) beginEditor(editor)
        else if (eligibleEditor(editor)) session.enter(editor!!.packageName,clock(),configuredRules)
        if (configuredRules.isNotEmpty()) scheduleRefresh(80)
    }
    fun clipboardClosed() {
        dismissDialog()
        if (configuredRules.isNotEmpty()) scheduleRefresh(120)
    }
    fun windowHidden() {
        session.hide(clock()); hide(); dismissDialog(); configuredRules = emptyList()
    }
    fun privacyBoundary() {
        hide(); dismissDialog(); session.reset(); configuredRules = emptyList(); activePackage = null
        SmartSnippetStore.discardCache()
    }
    fun hide() {
        expiry?.let { ime.mHandler.removeCallbacks(it) }; expiry = null
        refresh?.let { ime.mHandler.removeCallbacks(it) }; refresh = null
        val old = root
        root = null; visibleRule = null; visibleConnection = null; visibleEpoch = -1L
        old?.retire()
    }
    fun onTyping() {
        if (root != null) dismissDialog()
        if (configuredRules.isEmpty() && root == null) return
        notBefore = clock() + 120L
        hide()
        scheduleRefresh(350)
    }
    fun selectionChanged(start: Int, end: Int) {
        if (configuredRules.isEmpty() && root == null) return
        if (start < 0 || start != end || !eligibleEditor(ime.currentInputEditorInfo)) {
            if (root != null) { hide(); ime.mHandler.postResumeSuggestions(false) }
            return
        }
        if (boundary() == SnippetBoundary.NONE && root != null) { hide(); ime.mHandler.postResumeSuggestions(false) }
        if (root == null && configuredRules.isNotEmpty()) scheduleRefresh(350)
    }
    private fun scheduleRefresh(delay: Long) {
        refresh?.let { ime.mHandler.removeCallbacks(it) }
        val epoch = ime.editorGeneration()
        val task = Runnable {
            refresh = null
            if (ime.editorGeneration() == epoch && ime.isInputViewShown && !panelOpen())
                ime.tryShowSmartSnippet()
        }
        refresh = task
        ime.mHandler.postDelayed(task,delay)
    }
    private fun textEntry(rule: SnippetRule): ClipboardHistoryEntry? {
        val entry = history.getHistoryEntryContent(rule.id) ?: return null
        return entry.takeIf { it.isPinned && !ClipboardImageHistoryClip.hasImageHistoryPrefix(it.text) &&
            !ClipboardEntityExtractor.excludeFromAutomaticHistory(it.text) &&
            SmartSnippetStore.fingerprint(it.text) == rule.fingerprint }
    }
    private fun liveBoundary(connection: InputConnection, expected: SnippetBoundary): Boolean {
        return try {
            val before = connection.getTextBeforeCursor(1,0) ?: return false
            val after = connection.getTextAfterCursor(1,0) ?: return false
            if (after.isNotEmpty()) false else when(expected) {
                SnippetBoundary.EMPTY -> before.isEmpty()
                SnippetBoundary.NEW_LINE -> before.toString() == "\n"
                else -> false
            }
        } catch (_: RuntimeException) { false }
    }

    fun suggestion(editor: EditorInfo?, parent: ViewGroup): View? {
        if (configuredRules.isEmpty() && root == null) return null
        if (panel != null) return root?.takeUnless { it.retired }
        if (clock() < notBefore) return null
        if (!eligibleEditor(editor) || panelOpen() || ime.smartPasteIsComposing() || activePackage != editor?.packageName) {
            hide(); return null
        }
        val connection = ime.currentInputConnection ?: return null
        val b = if (boundary() != SnippetBoundary.NONE) boundary() else if (candidates(SnippetBoundary.EMPTY).isNotEmpty() || candidates(SnippetBoundary.NEW_LINE).isNotEmpty()) verifiedBoundary(connection) else SnippetBoundary.NONE
        if (b == SnippetBoundary.NONE) { hide(); return null }
        val epoch = ime.editorGeneration()
        val eligible = candidates(b)
        val shown = visibleRule
        val existing = root
        if (existing != null && !existing.retired && shown != null && shown in eligible &&
            visibleConnection === connection && visibleEpoch == epoch) return existing
        hide()
        if (eligible.isEmpty() || verifiedBoundary(connection) != b) return null
        val rule = eligible.firstOrNull { textEntry(it) != null } ?: return null
        val binding = ClipboardSuggestionBinding.inflate(LayoutInflater.from(ime),parent,false)
        val view = binding.root
        view.isSmartSnippet = true
        val colors = Settings.getInstance().current.mColors
        val title = if (eligible.size > 1) rule.title + "  ·  +" + (eligible.size - 1) else rule.title
        view.configure(colors,title,false)
        view.prefersProminent = true
        binding.clipboardSuggestionPreview.isGone = true
        binding.clipboardSuggestionText.setCompoundDrawablesRelative(
            ContextCompat.getDrawable(ime,android.R.drawable.ic_menu_edit)?.mutate()?.apply {
                val size = (18 * ime.resources.displayMetrics.density).toInt()
                setBounds(0,0,size,size); colors.setColor(this,ColorType.SUGGESTION_AUTO_CORRECT)
            },null,null,null)
        val close = binding.clipboardSuggestionChrome
        close.isGone = false
        close.setCompoundDrawablesRelative(
            ContextCompat.getDrawable(ime,android.R.drawable.ic_menu_close_clear_cancel)?.mutate()?.apply {
                val size = (20 * ime.resources.displayMetrics.density).toInt()
                setBounds(0,0,size,size); colors.setColor(this,ColorType.SUGGESTION_AUTO_CORRECT)
            },null,null,null)
        close.contentDescription = "Dismiss smart suggestions for this app visit"
        close.setOnClickListener {
            if (root !== view || view.retired || !view.isShown) return@setOnClickListener
            configuredRules.forEach { session.consume(it.id) }
            hide(); ime.mHandler.postResumeSuggestions(false)
        }
        binding.clipboardSuggestionPaste.contentDescription = "Paste " + rule.title +
            if (eligible.size > 1) ". Long press for other smart snippets." else ""
        binding.clipboardSuggestionPaste.setOnClickListener {
            if (root === view && !view.retired && view.isShown) paste(rule,epoch,connection)
        }
        binding.clipboardSuggestionPaste.setOnLongClickListener {
            if (root !== view || view.retired || !view.isShown) false else {
                chooseSnippet(eligible,epoch,connection); true
            }
        }
        ViewCompat.addAccessibilityAction(binding.clipboardSuggestionPaste,"Smart snippet options") { _,_ ->
            if (root !== view || view.retired || !view.isShown) false else {
                chooseSnippet(eligible,epoch,connection); true
            }
        }
        root = view; visibleRule = rule; visibleConnection = connection; visibleEpoch = epoch
        session.markShown(rule.id)
        val task = Runnable {
            if (root === view) { dismissDialog(); hide(); ime.mHandler.postResumeSuggestions(false) }
        }
        expiry = task
        ime.mHandler.postDelayed(task,(session.deadline(rule.id)-clock()).coerceAtLeast(0L))
        return view
    }

    private fun paste(rule: SnippetRule, epoch: Long, connection: InputConnection) {
        if (!ime.isInputViewShown || ime.editorGeneration() != epoch ||
            ime.currentInputConnection !== connection || !eligibleEditor(ime.currentInputEditorInfo) ||
            ime.smartPasteIsComposing() || panelOpen() || clock() < notBefore) return
        val b = verifiedBoundary(connection)
        val live = SmartSnippetStore.snapshot(ime).firstOrNull { it == rule } ?: return
        if (!eligible(live,b,Calendar.getInstance(),clock()) || b == SnippetBoundary.NONE) {
            hide(); ime.mHandler.postResumeSuggestions(false); return
        }
        val entry = textEntry(live) ?: run { hide(); ime.mHandler.postResumeSuggestions(false); return }
        // Reuse the guarded explicit commit path; never pass snippet text to word learning.
        if (ime.insertSmartPasteEntity(entry.text,epoch,connection)) {
            session.consume(live.id)
            if (!SmartSnippetStore.markUsed(ime,live)) toast("Daily usage could not be saved")
            configuredRules = SmartSnippetStore.snapshot(ime).filter { it.matches(activePackage.orEmpty()) }
            hide(); ime.mHandler.postResumeSuggestions(false)
        }
    }

    private fun chooseSnippet(rules: List<SnippetRule>, epoch: Long, connection: InputConnection) {
        val choices = rules.filter { textEntry(it) != null }
        if (choices.isEmpty()) return
        showPanel("Smart snippets", "Cancel" to { dismissDialog() }) {
            choices.forEach { rule -> row("Paste " + rule.title) {
                dismissDialog(); paste(rule,epoch,connection)
            } }
            row("Dismiss for this visit") {
                dismissDialog()
                configuredRules.forEach { session.consume(it.id) }
                hide(); ime.mHandler.postResumeSuggestions(false)
            }
        }
    }

    private fun theme(): Context = getPlatformDialogThemeContext(ime)
    private fun toast(message: String) = KeyboardSwitcher.getInstance().showToast(message,false)

    fun dismissDialog() {
        val old = panel; panel = null
        (old?.parent as? ViewGroup)?.removeView(old)
        hiddenAccessibility.forEach { (view, previous) -> view.importantForAccessibility = previous }
        hiddenAccessibility = emptyList()
    }

    /** Use the existing IME hierarchy, not a separate WindowManager dialog/token.
     *  Keep the host editor focused and block touches to keys/cards behind the panel.
     */
    private fun panelHost(): FrameLayout? {
        val switcher = KeyboardSwitcher.getInstance()
        val clipboard = switcher.clipboardHistoryView as? ClipboardHistoryView
        if (clipboard?.isShown == true && clipboard.isAttachedToWindow)
            return clipboard.getChildAt(0) as? FrameLayout
        var candidate = switcher.mainKeyboardView?.parent
        while (candidate is ViewGroup) {
            if (candidate is FrameLayout && candidate.isShown && candidate.isAttachedToWindow &&
                candidate.height > 0 && candidate.width > 0) return candidate
            candidate = candidate.parent
        }
        return null
    }

    private inner class PanelContent(val layout: LinearLayout, val layer: View, val ink: Int) {
        private val ctx = layout.context
        fun label(message: String) {
            layout.addView(TextView(ctx).apply {
                text = message; textSize = 14f; setTextColor(ink)
                setPadding(dp(12),dp(8),dp(12),dp(4))
            })
        }
        fun row(title: String, action: () -> Unit) {
            layout.addView(actionButton(ctx,title,ink) {
                if (panel === layer && mayConfigure() && layer.isShown) action()
            }, LinearLayout.LayoutParams(-1,-2))
        }
        fun check(title: String, checked: Boolean, action: (Boolean) -> Unit) {
            layout.addView(CheckBox(ctx).apply {
                text = title; textSize = 14f; setTextColor(ink); isChecked = checked
                minHeight = dp(44)
                setOnCheckedChangeListener { _, value ->
                    if (panel === layer && mayConfigure()) action(value)
                }
            }, LinearLayout.LayoutParams(-1,-2))
        }
    }
    private fun dp(value: Int) = (value * ime.resources.displayMetrics.density + .5f).toInt()
    private fun actionButton(ctx: Context, title: String, ink: Int, action: () -> Unit) =
        Button(ctx).apply {
            text = title; isAllCaps = false; textSize = 14f; setTextColor(ink)
            minHeight = dp(44); minimumHeight = dp(44)
            setOnClickListener { action() }
        }

    private fun showPanel(title: String, vararg actions: Pair<String, () -> Unit>,
                          content: PanelContent.() -> Unit): Boolean {
        if (!mayConfigure()) { toast("Smart snippets unavailable in this private editor"); return false }
        val host = panelHost() ?: run { toast("Open Clipboard again to configure Smart snippets"); return false }
        dismissDialog()
        val ctx = theme()
        val dark = helium314.keyboard.keyboard.KeyboardTheme.isDarkThemeActive(ime)
        val background = if (dark) 0xff202124.toInt() else 0xfff8f8fa.toInt()
        val fg = if (dark) Color.WHITE else 0xff171719.toInt()
        val layer = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            isFocusable = false
            elevation = dp(20).toFloat()
            setPadding(dp(8),dp(4),dp(8),dp(4))
            this.background = GradientDrawable().apply {
                setColor(background); cornerRadius = dp(14).toFloat()
            }
        }
        val epoch = ime.editorGeneration()
        val header = TextView(ctx).apply {
            text = title; setTextColor(fg); textSize = 17f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER; minHeight = dp(40)
        }
        layer.addView(header, LinearLayout.LayoutParams(-1,-2))
        val rows = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(ctx).apply {
            isFillViewport = false; addView(rows, ViewGroup.LayoutParams(-1,-2))
        }
        layer.addView(scroll, LinearLayout.LayoutParams(-1,0,1f))
        val footer = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        actions.forEach { (label, action) ->
            footer.addView(actionButton(ctx,label,fg) {
                if (panel !== layer) return@actionButton
                if (ime.editorGeneration() != epoch || !mayConfigure()) dismissDialog()
                else action()
            }, LinearLayout.LayoutParams(0,-2,1f))
        }
        layer.addView(footer, LinearLayout.LayoutParams(-1,-2))
        PanelContent(rows,layer,fg).content()
        hiddenAccessibility = (0 until host.childCount).map { host.getChildAt(it) }.map {
            it to it.importantForAccessibility
        }
        hiddenAccessibility.forEach { (view,_) ->
            view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        panel = layer
        host.addView(layer, FrameLayout.LayoutParams(-1,-1))
        layer.bringToFront()
        layer.announceForAccessibility(title)
        return true
    }
    private fun isValidText(entry: ClipboardHistoryEntry) =
        entry.text.isNotBlank() && !ClipboardImageHistoryClip.hasImageHistoryPrefix(entry.text) &&
        !ClipboardEntityExtractor.excludeFromAutomaticHistory(entry.text)

    fun itemMenu(id: Long) {
        if (!mayConfigure()) { toast("Clipboard options unavailable in this private editor"); return }
        val entry = history.getHistoryEntryContent(id) ?: run { toast("Clipboard item no longer available"); return }
        val canSuggest = isValidText(entry)
        val pinned = entry.isPinned
        val epoch = ime.editorGeneration()
        showPanel("Clipboard item", "Cancel" to { dismissDialog() }) {
            row(if (pinned) "Unpin" else "Pin") {
                dismissDialog()
                if (epoch == ime.editorGeneration() && history.getHistoryEntryContent(id)?.isPinned == pinned)
                    history.toggleClipPinned(id)
            }
            row("Smart suggestion") {
                if (canSuggest) configure(id)
                else toast("Smart suggestions require ordinary text up to 4,096 characters, without sensitive codes")
            }
            row("Manage Smart snippets") { manage() }
        }
    }
    fun beforeUnpin(id: Long): Boolean {
        if (SmartSnippetStore.snapshot(ime).none { it.id == id }) return true
        if (!SmartSnippetStore.remove(ime,id)) { toast("Could not remove smart suggestion"); return false }
        session.forget(id); configuredRules = configuredRules.filterNot { it.id == id }
        if (visibleRule?.id == id) hide()
        return true
    }
    fun manage() {
        if (!mayConfigure()) return
        val rules = SmartSnippetStore.snapshot(ime)
        showPanel("Smart snippets", "Close" to { dismissDialog() }) {
            if (rules.isEmpty()) label("Long-press a clipboard text item or tap its options button to create a smart suggestion.")
            rules.forEach { rule ->
                row(rule.title + if (rule.enabled) "" else " (off)") {
                    if (textEntry(rule) == null) {
                        showPanel("Snippet no longer available", "Back" to { manage() },
                            "Remove" to {
                                if (SmartSnippetStore.remove(ime,rule.id)) {
                                    session.forget(rule.id); configuredRules = configuredRules.filterNot { it.id == rule.id }
                                    manage()
                                } else toast("Could not remove smart suggestion")
                            }) { label("The pinned clipboard entry is missing or changed.") }
                    } else configure(rule.id)
                }
            }
        }
    }
    private fun configure(id: Long) {
        if (!mayConfigure()) return
        val entry = history.getHistoryEntryContent(id)?.takeIf(::isValidText) ?: return
        if (!SmartSnippetStore.storageAvailable(ime)) { toast("Smart snippet storage unavailable"); return }
        val rules = SmartSnippetStore.snapshot(ime)
        val fingerprint = SmartSnippetStore.fingerprint(entry.text)
        val existing = rules.firstOrNull { it.id == id && it.fingerprint == fingerprint }
        val pkg = ime.currentInputEditorInfo?.packageName.orEmpty()
        val appLabel = AppsManager(ime).getPackagesAndNames().firstOrNull { it.first == pkg }?.second?.take(48) ?: "Saved"
        val next = existing ?: SnippetRule(id,fingerprint,
            title = appLabel + " snippet " + (rules.size + 1),
            packages = if (pkg.isNotBlank()) setOf(pkg) else emptySet())
        editRule(next,existing != null,ime.editorGeneration())
    }

    private fun editRule(rule: SnippetRule, existing: Boolean, epoch: Long) {
        if (epoch != ime.editorGeneration() || !mayConfigure()) return
        var draft = rule
        showPanel("Smart suggestion", "Cancel" to { dismissDialog() }, "Save" to {
            val live = history.getHistoryEntryContent(rule.id)
            if (live == null || !isValidText(live) || SmartSnippetStore.fingerprint(live.text) != rule.fingerprint ||
                !draft.valid()) { toast("Choose at least one app and a valid clipboard item") }
            else {
                if (!live.isPinned) history.toggleClipPinned(live.id)
                if (history.getHistoryEntryContent(live.id)?.isPinned != true || !SmartSnippetStore.save(ime,draft)) {
                    toast("Could not save smart suggestion")
                } else {
                    session.forget(rule.id)
                    val pkg = ime.currentInputEditorInfo?.packageName.orEmpty()
                    activePackage = pkg
                    configuredRules = SmartSnippetStore.snapshot(ime).filter { it.matches(pkg) }
                    session.enter(pkg,clock(),configuredRules)
                    candidates(SnippetBoundary.NONE)
                    hide(); dismissDialog(); toast("Smart suggestion saved")
                    // Return to the normal keyboard so a new eligible rule can appear now.
                    KeyboardSwitcher.getInstance().setAlphabetKeyboard()
                    scheduleRefresh(120)
                }
            }
        }) {
            label(rule.title)
            check("Automatic suggestions",rule.enabled) { draft = draft.copy(enabled=it) }
            row("Applications · " + if(rule.allApps) "All apps" else "${rule.packages.size} selected") {
                chooseApps(draft,existing,epoch)
            }
            val frequencies = listOf("Once per app visit","Once daily until pasted","Every keyboard opening")
            row("Frequency · " + frequencies[rule.cadence.ordinal]) {
                showPanel("Frequency","Back" to { editRule(draft,existing,epoch) }) {
                    SnippetCadence.values().forEach { value ->
                        row(frequencies[value.ordinal]) { editRule(draft.copy(cadence=value),existing,epoch) }
                    }
                }
            }
            row("Suggestion window · ${rule.durationSeconds} seconds") {
                showPanel("Suggestion window","Back" to { editRule(draft,existing,epoch) }) {
                    listOf(30,60,120,300).forEach { seconds ->
                        row(if(seconds==30) "30 seconds" else "${seconds/60} minute(s)") {
                            editRule(draft.copy(durationSeconds=seconds),existing,epoch)
                        }
                    }
                }
            }
            check("Reappear when the field is empty",rule.emptyAgain) { draft = draft.copy(emptyAgain=it) }
            check("Reappear at a new empty line",rule.newLine) { draft = draft.copy(newLine=it) }
            row("Schedule · " + if(rule.days == 127 && rule.startHour == 0 && rule.endHour == 24) "Any time" else "Custom") {
                chooseSchedule(draft,existing,epoch)
            }
            if (existing) row("Remove smart suggestion") {
                if (SmartSnippetStore.remove(ime,rule.id)) {
                    session.forget(rule.id); configuredRules = configuredRules.filterNot { it.id == rule.id }
                    hide(); dismissDialog()
                } else toast("Could not remove smart suggestion")
            }
            label("Rename in Settings → Tools → Clipboard → Smart snippets.")
        }
    }

    private fun chooseApps(rule: SnippetRule, existing: Boolean, epoch: Long) {
        if (epoch != ime.editorGeneration() || !mayConfigure()) return
        val apps = AppsManager(ime).getPackagesAndNames().toMap().toMutableMap()
        (rule.packages + ime.currentInputEditorInfo?.packageName.orEmpty()).filter { it.isNotBlank() }
            .forEach { if (it !in apps) apps[it] = it }
        val selected = rule.packages.toMutableSet()
        var all = rule.allApps
        showPanel("Choose applications","Back" to { editRule(rule,existing,epoch) }, "Done" to {
            if ((!all && selected.isEmpty()) || selected.size > 64) toast("Choose 1–64 apps, or All apps")
            else editRule(rule.copy(allApps=all,packages=selected.toSet()),existing,epoch)
        }) {
            check("All apps",all) { all = it }
            apps.entries.sortedBy { it.value.lowercase() }.forEach { (pkg,name) ->
                check(name,pkg in selected) { on -> if (on) selected.add(pkg) else selected.remove(pkg) }
            }
        }
    }
    private fun chooseSchedule(rule: SnippetRule,existing: Boolean,epoch: Long) {
        if (epoch != ime.editorGeneration() || !mayConfigure()) return
        var draft = rule
        showPanel("Schedule","Back" to { editRule(rule,existing,epoch) }, "Done" to {
            if (draft.days == 0) toast("Select at least one day") else editRule(draft,existing,epoch)
        }) {
            listOf("Sunday","Monday","Tuesday","Wednesday","Thursday","Friday","Saturday").forEachIndexed { i,name ->
                check(name,rule.days and (1 shl i) != 0) { on ->
                    draft = draft.copy(days=if(on) draft.days or (1 shl i) else draft.days and (1 shl i).inv())
                }
            }
            fun chooseHour(start: Boolean) {
                showPanel(if(start) "From" else "Until", "Back" to { chooseSchedule(draft,existing,epoch) }) {
                    (0..(if(start) 23 else 24)).forEach { hour ->
                        row("%02d:00".format(hour)) {
                            chooseSchedule(if(start) draft.copy(startHour=hour) else draft.copy(endHour=hour),existing,epoch)
                        }
                    }
                }
            }
            row("From · %02d:00".format(rule.startHour)) { chooseHour(true) }
            row("Until · %02d:00".format(rule.endHour)) { chooseHour(false) }
        }
    }
}
