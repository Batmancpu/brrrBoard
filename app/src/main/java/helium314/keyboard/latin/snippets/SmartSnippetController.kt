// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.snippets

import android.content.Context
import android.os.SystemClock
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.FrameLayout
import android.os.Build
import android.view.Gravity
import android.text.TextUtils
import helium314.keyboard.keyboard.PanelGlassOverlayView
import helium314.keyboard.keyboard.clipboard.ClipboardGlassFrameLayout
import helium314.keyboard.latin.BoardFooterView
import android.widget.ImageButton
import android.content.res.ColorStateList
import helium314.keyboard.latin.R
import android.graphics.Color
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
    private var sceneHost: ClipboardSceneHost? = null
    private var workspaceClipboard: ClipboardHistoryView? = null
    private var workspaceFooter: BoardFooterView? = null
    private var sceneBack: (() -> Unit)? = null
    private var sourceId: Long? = null
    private var nextBackwards = false
    private var hiddenAccessibility = emptyList<Pair<View, Int>>()
    private var configuredRules: List<SnippetRule> = emptyList()
    private var notBefore = 0L
    private var activePackage: String? = null
    private var lastEditorEpoch = -1L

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

    fun beginEditor(editor: EditorInfo?, restarting: Boolean = true) {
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
        val epoch = ime.editorGeneration()
        val newEditor = !restarting && epoch != lastEditorEpoch
        session.enter(pkg,clock(),configuredRules,newEditor)
        lastEditorEpoch = epoch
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
        if (sceneHost != null) return root?.takeUnless { it.retired }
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
        val outcome = ime.commitClipboardText(entry.text,epoch,connection)
        history.showPasteOutcome(outcome)
        if (outcome.mayHaveDispatched) {
            // Ambiguous or partial delivery must never offer an immediate retry.
            session.consume(live.id)
            if (outcome.verified && !SmartSnippetStore.markUsed(ime,live)) toast("Daily usage could not be saved")
            configuredRules = SmartSnippetStore.snapshot(ime).filter { it.matches(activePackage.orEmpty()) }
            hide(); ime.mHandler.postResumeSuggestions(false)
        }
    }

    private fun chooseSnippet(rules: List<SnippetRule>, epoch: Long, connection: InputConnection) {
        val choices = rules.filter { textEntry(it) != null }
        if (choices.isEmpty()) return
        showPanel("Smart snippets", "Cancel" to { closeScene() }, anchor = root) {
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

    fun hasScene(): Boolean = sceneHost != null
    fun handleSceneBack(): Boolean {
        if (sceneHost == null) return false
        sceneBack?.invoke() ?: dismissDialog()
        return true
    }
    // Lifecycle/privacy exits are synchronous, even during a reverse animation.
    fun dismissDialog() {
        val old = sceneHost
        sceneHost = null; panel = null; sourceId = null; sceneBack = null; nextBackwards = false
        old?.cancelMotion()
        (old?.parent as? ClipboardGlassFrameLayout)?.setSnippetScene(null,null)
        (old?.parent as? ViewGroup)?.removeView(old)
        workspaceFooter?.clearSnippetNavigation(this); workspaceFooter=null
        workspaceClipboard?.setSnippetWorkspaceExpanded(false); workspaceClipboard=null
        hiddenAccessibility.forEach { (view, previous) -> view.importantForAccessibility = previous }
        hiddenAccessibility = emptyList()
    }
    private fun closeScene() {
        val current = sceneHost ?: return
        panel = null; sceneBack = null
        current.closeAnimated { if (sceneHost === current) dismissDialog() }
    }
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
    private inner class PanelContent(val layout: LinearLayout, val layer: View,
                                     val p: SnippetScenePalette, val epoch: Long) {
        private val ctx = layout.context
        fun allowed() = panel === layer && layer.isShown && sceneHost?.interactionReady() == true && ime.editorGeneration() == epoch && mayConfigure()
        fun label(message: String) {
            layout.addView(p.text(message,12f,p.secondary).apply {
                setPadding(p.dp(9),p.dp(7),p.dp(9),p.dp(4))
            })
        }
        fun row(title: String, detail: String? = null, symbol: String? = null,
                destructive: Boolean = false, action: () -> Unit) {
            val line = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                background = p.touch(); minimumHeight = p.dp(40)
                setPadding(p.dp(9),p.dp(5),p.dp(8),p.dp(5))
                isFocusable = true; setOnClickListener { if(allowed()) action() }
            }
            if (symbol != null) line.addView(p.text(symbol,17f,if(destructive) p.danger else p.accent).apply {
                gravity = Gravity.CENTER
            },LinearLayout.LayoutParams(p.dp(23),-2).apply { marginEnd=p.dp(5) })
            val text = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            text.addView(p.text(title,13f,if(destructive) p.danger else p.ink).apply {
                maxLines = 2; ellipsize = TextUtils.TruncateAt.END
            })
            if (detail != null) text.addView(p.text(detail,11f,p.secondary).apply {
                maxLines=2; ellipsize=TextUtils.TruncateAt.END
            })
            line.addView(text,LinearLayout.LayoutParams(0,-2,1f))
            line.addView(p.text("›",18f,p.secondary),LinearLayout.LayoutParams(-2,-2))
            layout.addView(line,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=p.dp(3) })
        }
        fun check(title: String, checked: Boolean, action: (Boolean) -> Unit) {
            var value = checked
            val line = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                minimumHeight = p.dp(42); background=p.touch()
                setPadding(p.dp(9),p.dp(5),p.dp(9),p.dp(5)); isFocusable=true
            }
            line.addView(p.text(title,13f).apply { maxLines=2; ellipsize=TextUtils.TruncateAt.END },
                LinearLayout.LayoutParams(0,-2,1f))
            var control = p.toggle(value)
            line.addView(control)
            ViewCompat.setStateDescription(line,if(value) "On" else "Off")
            line.setOnClickListener {
                if (!allowed()) return@setOnClickListener
                value = !value
                line.removeView(control); control = p.toggle(value); line.addView(control)
                ViewCompat.setStateDescription(line,if(value) "On" else "Off")
                action(value)
            }
            layout.addView(line,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=p.dp(3) })
        }
        fun choice(title: String, selected: Boolean, action: () -> Unit) {
            row(title, symbol=if(selected) "✓" else "○", action=action)
        }
    }
    private fun preview(p: SnippetScenePalette, entry: ClipboardHistoryEntry): View {
        val box = LinearLayout(p.context).apply {
            orientation = LinearLayout.VERTICAL
            background = p.shape(p.tile,16,if(entry.isPinned) p.accent else p.rim)
            setPadding(p.dp(9),p.dp(7),p.dp(9),p.dp(7))
        }
        box.addView(p.text(if(entry.isPinned) "Pinned clipboard" else "Clipboard preview",11f,p.secondary))
        val display = if (ClipboardImageHistoryClip.hasImageHistoryPrefix(entry.text))
            ClipboardHistoryManager.decodeImageHistoryClip(entry.text)?.label ?: "Image clipboard item"
            else entry.text
        val text = p.text(display,13f).apply {
            gravity = Gravity.TOP; setPadding(0,p.dp(6),0,0)
            setLineSpacing(p.dp(2).toFloat(),1f)
        }
        box.addView(ScrollView(p.context).apply {
            isFillViewport = true; addView(text,ViewGroup.LayoutParams(-1,-2))
        },LinearLayout.LayoutParams(-1,0,1f))
        return box
    }
    private fun showPanel(title: String, vararg actions: Pair<String, () -> Unit>,
                          anchor: View? = null, splitPreview: Boolean = false, scrollable: Boolean = true,
                          subtitle: String? = null, content: PanelContent.() -> Unit): Boolean {
        if (!mayConfigure()) { toast("Smart snippets unavailable in this private editor"); return false }
        val host = panelHost() ?: run { toast("Open Clipboard again to configure Smart snippets"); return false }
        val previousSource = sourceId
        if (sceneHost?.parent !== host) { dismissDialog(); sourceId = previousSource }
        val ctx = theme()
        val p = SnippetScenePalette(ctx,helium314.keyboard.keyboard.KeyboardTheme.isDarkThemeActive(ime))
        val expandedClipboard = (host.parent as? ClipboardHistoryView)?.takeIf { host is ClipboardGlassFrameLayout }
        val currentScene = sceneHost ?: ClipboardSceneHost(ctx).also { scene ->
            scene.fullWorkspace = expandedClipboard != null
            val source = host.findViewById<View>(R.id.clipboard_list)
                ?: KeyboardSwitcher.getInstance().mainKeyboardView
            if (source != null && source !== host) {
                val backdrop = PanelGlassOverlayView(ctx).apply {
                    configure(source,PanelGlassOverlayView.Edge.BOTTOM,p.tint)
                    setSceneRefraction(true)
                    isClickable = false
                }
                scene.addView(backdrop,FrameLayout.LayoutParams(-1,-1))
            }
            // Sharp siblings are clipped by the clipboard frame. A single light
            // material wash sits over actual blurred pixels, not the old cards.
            scene.addView(View(ctx).apply { setBackgroundColor(if(scene.fullWorkspace) p.tint else p.compactTint) },FrameLayout.LayoutParams(-1,-1))
            hiddenAccessibility = (0 until host.childCount).map { host.getChildAt(it) }.map {
                it to it.importantForAccessibility
            }
            hiddenAccessibility.forEach { (view,_) ->
                view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            }
            scene.setRim(p.dark)
            sceneHost = scene
            host.addView(scene,FrameLayout.LayoutParams(-1,-1))
            scene.bringToFront()
            scene.openFrom(anchor,host)
            if (expandedClipboard != null) {
                (host as ClipboardGlassFrameLayout).setSnippetScene(scene,scene.occlusionPath)
                workspaceClipboard=expandedClipboard
                expandedClipboard.setSnippetWorkspaceExpanded(true)
            }
        }
        val layer = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true; isFocusable = false
            setPadding(p.dp(11),p.dp(5),p.dp(11),p.dp(4))
        }
        val epoch = ime.editorGeneration()
        val header = p.text(title,16f).apply {
            typeface = android.graphics.Typeface.create("sans-serif-medium",0)
            gravity = Gravity.CENTER; minHeight=p.dp(30); maxLines=1
        }
        layer.addView(header, LinearLayout.LayoutParams(-1,-2))
        subtitle?.let {
            layer.addView(p.text(it,11f,p.secondary).apply {
                maxLines=1; ellipsize=TextUtils.TruncateAt.END; gravity=Gravity.CENTER
                setPadding(p.dp(5),0,p.dp(5),p.dp(3))
            },LinearLayout.LayoutParams(-1,-2))
        }
        val rows = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val body: View = if(scrollable) ScrollView(ctx).apply {
            isFillViewport = false; clipToPadding=true; addView(rows,ViewGroup.LayoutParams(-1,-2))
        } else rows
        val entry = if(splitPreview) sourceId?.let(history::getHistoryEntryContent) else null
        if (entry != null) {
            val wide = host.width >= p.dp(280)
            val split = LinearLayout(ctx).apply { orientation = if(wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL }
            if(wide) {
                split.addView(preview(p,entry),LinearLayout.LayoutParams(0,-1,1.22f).apply { marginEnd=p.dp(6) })
                split.addView(body,LinearLayout.LayoutParams(0,-1,1f))
            } else {
                split.addView(preview(p,entry),LinearLayout.LayoutParams(-1,0,0.4f).apply { bottomMargin=p.dp(4) })
                split.addView(body,LinearLayout.LayoutParams(-1,0,0.6f))
            }
            layer.addView(split,LinearLayout.LayoutParams(-1,0,1f))
        } else layer.addView(body,LinearLayout.LayoutParams(-1,0,1f))
        val footer = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        val invokeAction: (Pair<String,()->Unit>) -> Unit = { (name,action) ->
            if (panel === layer && currentScene.interactionReady()) {
                if (ime.editorGeneration() != epoch || !mayConfigure()) dismissDialog()
                else {
                    nextBackwards = name == "Back" || name == "Cancel" || name == "Close"
                    action()
                }
            }
        }
        actions.forEachIndexed { index, pair ->
            footer.addView(p.action(pair.first,index == actions.lastIndex && actions.size > 1 && pair.first !in setOf("Delete","Remove")) {
                invokeAction(pair)
            },LinearLayout.LayoutParams(0,p.dp(42),1f).apply { if(index>0) marginStart=p.dp(6) })
        }
        val sharedFooter = if(expandedClipboard != null) host.rootView.findViewById<BoardFooterView>(R.id.board_footer)
            ?.takeIf { it.isShown && it.isAttachedToWindow } else null
        if(sharedFooter != null) {
            val abc = ImageButton(ctx).apply {
                setImageResource(R.drawable.ic_board_abc)
                imageTintList=ColorStateList.valueOf(p.ink)
                background=p.touch(Color.TRANSPARENT,12)
                scaleType=android.widget.ImageView.ScaleType.CENTER
                contentDescription="Return to letters"
                setOnClickListener {
                    if(panel !== layer) return@setOnClickListener
                    dismissDialog(); KeyboardSwitcher.getInstance().setAlphabetKeyboard()
                }
            }
            footer.addView(abc,0,LinearLayout.LayoutParams(p.dp(54),-1).apply { marginEnd=p.dp(6) })
            footer.setPadding(p.dp(8),p.dp(3),p.dp(8),p.dp(3))
            footer.setBackgroundColor(p.tint)
            // Match the shared footer height; never create another vertical band.
            for (i in 1 until footer.childCount) {
                val child=footer.getChildAt(i)
                child.minimumHeight=0
                child.layoutParams=(child.layoutParams as LinearLayout.LayoutParams).apply { height=-1 }
            }
            if(workspaceFooter !== sharedFooter) workspaceFooter?.clearSnippetNavigation(this)
            workspaceFooter=sharedFooter
            sharedFooter.setSnippetNavigation(this,footer)
        } else layer.addView(footer,LinearLayout.LayoutParams(-1,-2).apply { topMargin=p.dp(4) })
        PanelContent(rows,layer,p,epoch).content()
        panel = layer
        sceneBack = actions.firstOrNull()?.let { first -> { invokeAction(first) } }
        currentScene.showPage(layer,nextBackwards)
        nextBackwards=false
        layer.announceForAccessibility(title)
        return true
    }
    private fun isValidText(entry: ClipboardHistoryEntry) =
        entry.text.isNotBlank() && !ClipboardImageHistoryClip.hasImageHistoryPrefix(entry.text) &&
        !ClipboardEntityExtractor.excludeFromAutomaticHistory(entry.text)

    fun itemMenu(id: Long, anchor: View? = null) {
        if (!mayConfigure()) { toast("Clipboard options unavailable in this private editor"); return }
        val entry = history.getHistoryEntryContent(id) ?: run { toast("Clipboard item no longer available"); return }
        val canSuggest = isValidText(entry)
        val pinned = entry.isPinned
        val epoch = ime.editorGeneration()
        sourceId = id
        showPanel("Clipboard item", "Close" to { closeScene() }, anchor=anchor, splitPreview=true) {
            row("Paste",symbol="↳") {
                if (epoch == ime.editorGeneration() && history.getHistoryEntryContent(id) != null) {
                    dismissDialog()
                    (KeyboardSwitcher.getInstance().clipboardHistoryView as? ClipboardHistoryView)?.onKeyUp(id)
                }
            }
            row(if (pinned) "Unpin" else "Pin",symbol="◇") {
                dismissDialog()
                if (epoch == ime.editorGeneration() && history.getHistoryEntryContent(id)?.isPinned == pinned)
                    history.toggleClipPinned(id)
            }
            row("Smart suggestion",symbol="✧") {
                if (canSuggest) configure(id)
                else toast("Smart suggestions require supported ordinary text without sensitive codes")
            }
            row("Manage snippets",symbol="☷") { manage() }
            if (!pinned) row("Delete",symbol="×",destructive=true) {
                showPanel("Delete clipboard item?", "Back" to { itemMenu(id) }, "Delete" to {
                    if (epoch == ime.editorGeneration()) {
                        dismissDialog()
                        (KeyboardSwitcher.getInstance().clipboardHistoryView as? ClipboardHistoryView)?.deleteFromItemMenu(id)
                    }
                },splitPreview=true) { label("Remove this unpinned item? Undo will remain available briefly.") }
            }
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
        showPanel("Smart snippets", "Close" to { closeScene() }) {
            if (rules.isEmpty()) label("Long-press a clipboard text item to create a smart suggestion.")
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
        sourceId = id
        if (!SmartSnippetStore.storageAvailable(ime)) { toast("Smart snippet storage unavailable"); return }
        val rules = SmartSnippetStore.snapshot(ime)
        val fingerprint = SmartSnippetStore.fingerprint(entry.text)
        val existing = rules.firstOrNull { it.id == id && it.fingerprint == fingerprint }
        val pkg = ime.currentInputEditorInfo?.packageName.orEmpty().takeUnless { it == ime.packageName }.orEmpty()
        val appLabel = AppsManager(ime).getPackagesAndNames().firstOrNull { it.first == pkg }?.second?.take(48) ?: "Saved"
        val next = existing ?: SnippetRule(id,fingerprint,
            title = appLabel + " snippet " + (rules.size + 1),
            packages = if (pkg.isNotBlank()) setOf(pkg) else emptySet())
        editRule(next,existing != null,ime.editorGeneration())
    }

    private fun editRule(rule: SnippetRule, existing: Boolean, epoch: Long) {
        if (epoch != ime.editorGeneration() || !mayConfigure()) return
        var draft = rule
        showPanel("Smart suggestion", "Back" to { itemMenu(rule.id) }, "Save" to {
            val live = history.getHistoryEntryContent(rule.id)
            if (live == null || !isValidText(live) || SmartSnippetStore.fingerprint(live.text) != rule.fingerprint ||
                !draft.valid() || (!draft.allApps && draft.packages.none { it != ime.packageName })) { toast("Choose at least one target app and a valid clipboard item") }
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
        },subtitle=history.getHistoryEntryContent(rule.id)?.text?.replace('\n',' ')?.take(100)) {
            row("Title",rule.title,symbol="Aa") { rename(draft,existing,epoch) }
            row("Preview snippet",symbol="▤") {
                showPanel("Snippet preview","Back" to { editRule(draft,existing,epoch) },splitPreview=true) { label("Original clipboard text") }
            }
            check("Automatic suggestions",rule.enabled) { draft = draft.copy(enabled=it) }
            label("Delivery")
            row("Applications",if(rule.allApps) "All apps" else if(rule.packages.isEmpty()) "Choose apps" else "${rule.packages.size} selected",symbol="▦") {
                chooseApps(draft,existing,epoch)
            }
            val frequencies = listOf("Once per app visit","Once daily until pasted","Every keyboard opening")
            row("Frequency",frequencies[rule.cadence.ordinal],symbol="↻") {
                showPanel("Frequency","Back" to { editRule(draft,existing,epoch) }) {
                    SnippetCadence.values().forEach { value ->
                        choice(frequencies[value.ordinal],draft.cadence==value) { nextBackwards=true; editRule(draft.copy(cadence=value),existing,epoch) }
                    }
                }
            }
            row("Suggestion window",if(rule.durationSeconds==30) "30 seconds" else "${rule.durationSeconds/60} minute(s)",symbol="◷") {
                showPanel("Suggestion window","Back" to { editRule(draft,existing,epoch) }) {
                    listOf(30,60,120,300).forEach { seconds ->
                        choice(if(seconds==30) "30 seconds" else "${seconds/60} minute(s)",draft.durationSeconds==seconds) {
                            nextBackwards=true; editRule(draft.copy(durationSeconds=seconds),existing,epoch)
                        }
                    }
                }
            }
            label("Reappearance")
            check("Reappear when the field is empty",rule.emptyAgain) { draft = draft.copy(emptyAgain=it) }
            check("Reappear at a new empty line",rule.newLine) { draft = draft.copy(newLine=it) }
            row("Schedule",if(rule.days == 127 && rule.startHour == 0 && rule.endHour == 24) "Any time" else "Custom",symbol="▦") {
                chooseSchedule(draft,existing,epoch)
            }
            if (existing) row("Remove smart suggestion",destructive=true) {
                if (SmartSnippetStore.remove(ime,rule.id)) {
                    session.forget(rule.id); configuredRules = configuredRules.filterNot { it.id == rule.id }
                    hide(); dismissDialog()
                } else toast("Could not remove smart suggestion")
            }
        }
    }

    private fun rename(rule: SnippetRule,existing: Boolean,epoch: Long) {
        if(epoch != ime.editorGeneration() || !mayConfigure()) return
        var title = rule.title
        showPanel("Snippet title","Back" to { editRule(rule,existing,epoch) },"Done" to {
            if(title.isBlank()) toast("Enter a title") else editRule(rule.copy(title=title.trim()),existing,epoch)
        },scrollable=false) {
            val field=p.text(title,15f).apply {
                background=p.shape(p.tile,12,p.rim); maxLines=1; ellipsize=TextUtils.TruncateAt.START
                setPadding(p.dp(10),0,p.dp(10),0)
            }
            val fieldRow = LinearLayout(p.context).apply { orientation=LinearLayout.HORIZONTAL }
            fieldRow.addView(field,LinearLayout.LayoutParams(0,p.dp(34),1f))
            fieldRow.addView(p.action("Clear") {
                if(allowed()) { title=""; field.text=title }
            }.apply { minHeight=0 },LinearLayout.LayoutParams(p.dp(58),p.dp(34)).apply { marginStart=p.dp(4) })
            layout.addView(fieldRow,LinearLayout.LayoutParams(-1,-2))
            layout.addView(SnippetLocalKeys(p,{ key ->
                if(allowed()) { title=if(key=="\b") title.dropLast(1) else (title+key).take(80); field.text=title }
            },{ if(allowed() && title.isNotBlank()) editRule(rule.copy(title=title.trim()),existing,epoch) }),
                LinearLayout.LayoutParams(-1,0,1f))
        }
    }
    private fun chooseApps(rule: SnippetRule, existing: Boolean, epoch: Long) {
        if (epoch != ime.editorGeneration() || !mayConfigure()) return
        val apps = AppsManager(ime).getPackagesAndNames().toMap().toMutableMap()
        val current = ime.currentInputEditorInfo?.packageName?.takeUnless { it == ime.packageName }
        (rule.packages + current.orEmpty()).filter { it.isNotBlank() && it != ime.packageName }
            .forEach { if (it !in apps) apps[it] = it }
        apps.remove(ime.packageName)
        val selected = rule.packages.filter { it != ime.packageName }.toMutableSet()
        var all = rule.allApps
        showPanel("Choose applications","Back" to { editRule(rule,existing,epoch) }, "Done" to {
            if ((!all && selected.isEmpty()) || selected.size > 64) toast("Choose 1–64 apps, or All apps")
            else { nextBackwards=true; editRule(rule.copy(allApps=all,packages=selected.toSet()),existing,epoch) }
        },scrollable=false) {
            layout.addView(SnippetAppPicker(p,apps,current,selected,all,{ all=it },{ allowed() }),
                LinearLayout.LayoutParams(-1,-1))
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
                        choice("%02d:00".format(hour),hour==(if(start) draft.startHour else draft.endHour)) {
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
