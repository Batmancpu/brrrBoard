// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.app.AlertDialog
import android.os.SystemClock
import android.text.Spanned
import android.view.WindowManager
import android.view.inputmethod.InputConnection
import helium314.keyboard.latin.inputlogic.ContextualTextActions
import helium314.keyboard.latin.inputlogic.DraftFixPolicy
import helium314.keyboard.latin.inputlogic.InputLogic
import android.view.inputmethod.ExtractedTextRequest
import helium314.keyboard.latin.utils.getPlatformDialogThemeContext
import java.security.MessageDigest
import helium314.keyboard.latin.inputlogic.DynamicTextTemplate
import helium314.keyboard.latin.settings.TextTemplateStore
import helium314.keyboard.latin.settings.TextReplacementStore
import helium314.keyboard.latin.inputlogic.LiteralTextReplacement
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Dialog keeps a range and digest, never a selected-text preview. */
class TextToolsController(private val ime: LatinIME) {
    private var active: AlertDialog? = null
    private var loadJob: Job? = null
    private var requestGeneration = 0L
    private var selectionStart = -1
    private var selectionEnd = -1
    private val expire = Runnable { dismiss() }
    fun dismiss() {
        requestGeneration++
        loadJob?.cancel(); loadJob = null
        ime.mHandler.removeCallbacks(expire)
        val dialog = active
        active = null; selectionStart = -1; selectionEnd = -1
        dialog?.dismiss()
    }
    fun selectionChanged(start: Int,end: Int) {
        if (selectionStart >= 0 && (start != selectionStart || end != selectionEnd)) dismiss()
    }
    private fun readPlainSelection(ic: InputConnection): String? {
        val text = try { ic.getSelectedText(InputConnection.GET_TEXT_WITH_STYLES) }
            catch (_: RuntimeException) { null } ?: return null
        if (text.isEmpty() || text.length > ContextualTextActions.MAX_CHARS ||
            (text is Spanned && text.getSpans(0,text.length,Any::class.java).isNotEmpty())) return null
        return text.toString()
    }
    private fun digest(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
    private fun cursorContext(ic: InputConnection): Pair<String,String>? = try {
        val before = ic.getTextBeforeCursor(8,0)
        val after = ic.getTextAfterCursor(8,0)
        if (before == null || after == null || before.length > 8 || after.length > 8) null
        else before.toString() to after.toString()
    } catch (_: RuntimeException) { null }
    /** Acquire a bounded target only after the user invokes Fix. */
    fun requestFix() {
        dismiss()
        val values = ime.mSettings.current
        if (!ime.canRequestDraftFix()) return
        val ic = ime.currentInputConnection ?: return
        val editor = ime.currentInputEditorInfo ?: return
        val epoch = ime.editorGeneration()
        val connection = ime.mInputLogic.mConnection
        val start = connection.expectedSelectionStart
        val end = connection.expectedSelectionEnd
        if (start < 0 || end < start || end - start > DraftFixPolicy.MAX_CHARS) return
        val generation = requestGeneration
        val created = SystemClock.elapsedRealtime()
        fun current(a: Int, b: Int) = generation == requestGeneration &&
            SystemClock.elapsedRealtime() - created in 0L until 30_000L &&
            ime.canRequestDraftFix() && epoch == ime.editorGeneration() &&
            ic === ime.currentInputConnection && editor === ime.currentInputEditorInfo &&
            connection.expectedSelectionStart == a && connection.expectedSelectionEnd == b

        fun showTarget(before: String, a: Int, b: Int, originalCursor: Int?) {
            if (!current(a, b) || readPlainSelection(ic) != before) return
            val anchors = cursorContext(ic) ?: return
            val proposal = DraftFixPolicy.propose(before)
            fun restore() {
                if (originalCursor != null && current(a, b) && readPlainSelection(ic) == before &&
                    cursorContext(ic) == anchors) {
                    connection.setSelection(originalCursor, originalCursor)
                }
            }
            if (proposal == null) {
                ime.mKeyboardSwitcher.showToast("No safe changes found", false)
                restore()
                return
            }
            var dispatched = false
            fun apply() {
                if (!current(a, b) || readPlainSelection(ic) != before || cursorContext(ic) != anchors) return
                dispatched = true
                val ok = ime.mInputLogic.commitVerifiedSelectionEdit(before, proposal.text, a, b, epoch, ic,
                    InputLogic.ContextEditKind.FIX)
                ime.mKeyboardSwitcher.showToast(
                    if (ok) "Text fixed · Undo available" else "Check the editor. The change could not be verified.",
                    false)
            }
            if (!proposal.needsReview) { apply(); return }
            try {
                val changes = proposal.edits.take(5).joinToString("\n") { edit ->
                    "“${before.substring(edit.start, edit.end)}” → “${edit.replacement}”"
                }
                val dialog = AlertDialog.Builder(getPlatformDialogThemeContext(ime))
                    .setTitle("Review text fix")
                    .setMessage(changes)
                    .setPositiveButton("Apply") { _, _ -> apply() }
                    .setNegativeButton(android.R.string.cancel, null).create()
                val window = dialog.window ?: return
                val token = ime.window?.window?.attributes?.token ?: return
                window.attributes = window.attributes.apply {
                    this.token = token
                    type = WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG
                }
                window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM or WindowManager.LayoutParams.FLAG_SECURE)
                dialog.setOnDismissListener {
                    if (!dispatched) restore()
                    if (active === dialog) { active = null; selectionStart = -1; selectionEnd = -1 }
                }
                active = dialog; selectionStart = a; selectionEnd = b
                dialog.show()
                ime.mHandler.postDelayed(expire, 30_000L)
            } catch (_: RuntimeException) { restore(); dismiss() }
        }

        if (end > start) {
            val selected = readPlainSelection(ic) ?: return
            if (selected.length == end - start) showTarget(selected, start, end, null)
            return
        }
        // A full, untruncated extraction must agree with both sides of the cursor.
        // No selection or write is attempted when the host cannot prove the extent.
        val extracted = try {
            ic.getExtractedText(ExtractedTextRequest().apply {
                hintMaxChars = DraftFixPolicy.MAX_CHARS + 1
                hintMaxLines = 100
            }, 0)
        } catch (_: RuntimeException) { null }
        val whole = extracted?.text?.toString()
        val beforeCursor = try { ic.getTextBeforeCursor(DraftFixPolicy.MAX_CHARS + 1, 0)?.toString() }
            catch (_: RuntimeException) { null }
        val afterCursor = try { ic.getTextAfterCursor(DraftFixPolicy.MAX_CHARS + 1, 0)?.toString() }
            catch (_: RuntimeException) { null }
        if (SystemClock.elapsedRealtime() - created > 3_000L) return
        if (extracted?.text is Spanned &&
            (extracted.text as Spanned).getSpans(0, extracted.text.length, Any::class.java).isNotEmpty()) return
        if (extracted == null || extracted.startOffset != 0 || extracted.partialStartOffset != -1 ||
            extracted.partialEndOffset != -1 || whole == null || whole.isEmpty() ||
            whole.length > DraftFixPolicy.MAX_CHARS || extracted.selectionStart != start ||
            extracted.selectionEnd != start || start > whole.length ||
            beforeCursor != whole.substring(0, start) || afterCursor != whole.substring(start) ||
            !current(start, end)) {
            ime.mKeyboardSwitcher.showToast("Select the text to fix", false)
            return
        }
        if (DraftFixPolicy.propose(whole) == null) {
            ime.mKeyboardSwitcher.showToast("No safe changes found", false)
            return
        }
        selectionStart = 0; selectionEnd = whole.length
        if (!connection.setSelection(0, whole.length)) return
        // Wait briefly for the host selection acknowledgement. Never retry a write.
        fun awaitSelection(attempt: Int) {
            if (!current(0, whole.length)) return
            if (readPlainSelection(ic) == whole) showTarget(whole, 0, whole.length, start)
            else if (attempt < 8) ime.mHandler.postDelayed({ awaitSelection(attempt + 1) }, 150L)
        }
        ime.mHandler.postDelayed({ awaitSelection(0) }, 150L)
    }

    private fun requestTemplates(ic: InputConnection, editor: android.view.inputmethod.EditorInfo,
                                 epoch: Long, start: Int, locale: java.util.Locale) {
        val original = cursorContext(ic) ?: return
        val beforeDigest = digest(original.first)
        val afterDigest = digest(original.second)
        val created = SystemClock.elapsedRealtime()
        val generation = requestGeneration
        selectionStart = start; selectionEnd = start
        fun current(): Boolean = generation == requestGeneration &&
            SystemClock.elapsedRealtime()-created in 0L until 30_000L &&
            ime.isInputViewShown && epoch == ime.editorGeneration() &&
            ic === ime.currentInputConnection && editor === ime.currentInputEditorInfo &&
            ime.mInputLogic.mConnection.expectedSelectionStart == start &&
            ime.mInputLogic.mConnection.expectedSelectionEnd == start &&
            ime.mayUseTransientCorrectionMemory(ime.mSettings.current)
        loadJob = CoroutineScope(Dispatchers.Main.immediate).launch {
            val saved = withContext(Dispatchers.IO) { TextTemplateStore.load(ime) }
            if (!current()) { if (generation == requestGeneration) dismiss(); return@launch }
            val templates = saved?.templates.orEmpty()
            try {
                val dialog = AlertDialog.Builder(getPlatformDialogThemeContext(ime))
                    .setTitle("Text tools")
                    .setItems((listOf("Fix text") + templates.map { it.name }).toTypedArray()) { _, index ->
                        if (!current()) return@setItems
                        if (index == 0) { requestFix(); return@setItems }
                        if (saved == null || TextTemplateStore.revision() != saved.revision) return@setItems
                        val live = cursorContext(ic) ?: return@setItems
                        if (!MessageDigest.isEqual(beforeDigest,digest(live.first)) ||
                            !MessageDigest.isEqual(afterDigest,digest(live.second))) return@setItems
                        val rendered = DynamicTextTemplate.renderNow(templates[index - 1],locale) ?: return@setItems
                        if (!ime.mInputLogic.commitVerifiedTemplate(rendered.text,rendered.cursor,start,
                                epoch,ic,live.first,live.second))
                            ime.mKeyboardSwitcher.showToast("Insertion could not be verified. Check the editor before trying again.",false)
                    }.setNegativeButton(android.R.string.cancel,null).create()
                val window = dialog.window ?: run { dismiss(); return@launch }
                val token = ime.window?.window?.attributes?.token ?: run { dismiss(); return@launch }
                window.attributes = window.attributes.apply {
                    this.token = token
                    type = WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG
                }
                window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM or WindowManager.LayoutParams.FLAG_SECURE)
                dialog.setOnDismissListener {
                    if (active === dialog) {
                        active = null; selectionStart = -1; selectionEnd = -1
                        ime.mHandler.removeCallbacks(expire)
                        requestGeneration++
                    }
                }
                active = dialog
                dialog.show()
                ime.mHandler.postDelayed(expire,(30_000L-(SystemClock.elapsedRealtime()-created)).coerceAtLeast(0L))
            } catch (_: RuntimeException) { dismiss() }
        }
    }

    private fun requestReplacementRules(ic: InputConnection, editor: android.view.inputmethod.EditorInfo,
                                        epoch: Long, start: Int, end: Int, fingerprint: ByteArray,
                                        created: Long) {
        dismiss()
        val generation = requestGeneration
        selectionStart = start; selectionEnd = end
        fun current(): Boolean = generation == requestGeneration &&
            SystemClock.elapsedRealtime()-created in 0L until 30_000L &&
            ime.isInputViewShown && epoch == ime.editorGeneration() &&
            ic === ime.currentInputConnection && editor === ime.currentInputEditorInfo &&
            ime.mInputLogic.mConnection.expectedSelectionStart == start &&
            ime.mInputLogic.mConnection.expectedSelectionEnd == end &&
            ime.mayUseTransientCorrectionMemory(ime.mSettings.current)
        loadJob = CoroutineScope(Dispatchers.Main.immediate).launch {
            val saved = withContext(Dispatchers.IO) { TextReplacementStore.load(ime) }
            if (!current()) { if (generation == requestGeneration) dismiss(); return@launch }
            if (saved == null || saved.rules.isEmpty()) {
                ime.mKeyboardSwitcher.showToast("Add rules in brrBoard Settings → Tools → Text tools",false)
                dismiss(); return@launch
            }
            try {
                val dialog = AlertDialog.Builder(getPlatformDialogThemeContext(ime))
                    .setTitle("Find & replace in selection")
                    .setItems(saved.rules.map { it.name }.toTypedArray()) { _, index ->
                        if (!current() || TextReplacementStore.revision() != saved.revision) return@setItems
                        val before = readPlainSelection(ic) ?: return@setItems
                        if (!MessageDigest.isEqual(fingerprint,digest(before))) return@setItems
                        val rule = saved.rules[index]
                        val result = LiteralTextReplacement.replace(before,rule.find,rule.replacement,
                            rule.matchCase,rule.wholeWord,rule.all, protectStructured = true)
                        if (result == null) {
                            ime.mKeyboardSwitcher.showToast("No safe matching replacement",false)
                            return@setItems
                        }
                        if (current() && ime.mInputLogic.commitVerifiedSelectionEdit(before,result.text,start,end,epoch,ic))
                            ime.mKeyboardSwitcher.showToast("Replacement applied",false)
                        else ime.mKeyboardSwitcher.showToast("Replacement could not be verified. Check the editor.",false)
                    }.setNegativeButton(android.R.string.cancel,null).create()
                val window = dialog.window ?: run { dismiss(); return@launch }
                val token = ime.window?.window?.attributes?.token ?: run { dismiss(); return@launch }
                window.attributes = window.attributes.apply {
                    this.token = token
                    type = WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG
                }
                window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM or WindowManager.LayoutParams.FLAG_SECURE)
                dialog.setOnDismissListener { if (active === dialog) dismiss() }
                active = dialog
                dialog.show()
                ime.mHandler.postDelayed(expire,(30_000L-(SystemClock.elapsedRealtime()-created)).coerceAtLeast(0L))
            } catch (_: RuntimeException) { dismiss() }
        }
    }

    fun request() {
        dismiss()
        val values = ime.mSettings.current
        if (!ime.isInputViewShown || !ime.mayUseTransientCorrectionMemory(values)) return
        val ic = ime.currentInputConnection ?: return
        val editor = ime.currentInputEditorInfo ?: return
        val epoch = ime.editorGeneration()
        val connection = ime.mInputLogic.mConnection
        val start = connection.expectedSelectionStart
        val end = connection.expectedSelectionEnd
        if (start >= 0 && end == start) {
            requestTemplates(ic,editor,epoch,start,values.mLocale)
            return
        }
        if (start < 0 || end <= start || end-start > ContextualTextActions.MAX_CHARS) {
            ime.mKeyboardSwitcher.showToast("Select plain text first",false)
            return
        }
        val selected = readPlainSelection(ic) ?: run {
            ime.mKeyboardSwitcher.showToast("Select plain text without formatting", false)
            return
        }
        if (selected.length != end-start) return
        val fingerprint = digest(selected)
        val now = SystemClock.elapsedRealtime()
        val recommended = ContextualTextActions.recommendedWhitespaceAction(selected)
        val actions = if (recommended == null) ContextualTextActions.Action.entries.toList()
            else listOf(recommended) + ContextualTextActions.Action.entries.filter { it != recommended }
        val locale = values.mLocale
        try {
            val dialog = AlertDialog.Builder(getPlatformDialogThemeContext(ime))
                .setTitle("Edit selected text")
                .setItems((actions.map { it.label } + listOf("Find & replace", "Fix selection")).toTypedArray()) { _, index ->
                    if (SystemClock.elapsedRealtime()-now !in 0L until 30_000L ||
                        !ime.isInputViewShown || epoch != ime.editorGeneration() ||
                        ic !== ime.currentInputConnection || editor !== ime.currentInputEditorInfo ||
                        connection.expectedSelectionStart != start || connection.expectedSelectionEnd != end ||
                        !ime.mayUseTransientCorrectionMemory(ime.mSettings.current)) return@setItems
                    val before = readPlainSelection(ic) ?: return@setItems
                    if (!MessageDigest.isEqual(fingerprint,digest(before))) return@setItems
                    if (index == actions.size) {
                        requestReplacementRules(ic,editor,epoch,start,end,fingerprint,now)
                        return@setItems
                    }
                    if (index == actions.size + 1) { requestFix(); return@setItems }
                    val after = ContextualTextActions.transform(before,actions[index],locale) ?: return@setItems
                    ime.mInputLogic.commitVerifiedSelectionEdit(before,after,start,end,epoch,ic)
                }.setNegativeButton(android.R.string.cancel,null).create()
            val window = dialog.window ?: return
            val token = ime.window?.window?.attributes?.token ?: return
            window.attributes = window.attributes.apply {
                this.token = token
                type = WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG
            }
            window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM or WindowManager.LayoutParams.FLAG_SECURE)
            dialog.setOnDismissListener { if (active === dialog) {
                active = null; selectionStart = -1; selectionEnd = -1
                ime.mHandler.removeCallbacks(expire)
            } }
            active = dialog; selectionStart = start; selectionEnd = end
            dialog.show()
            ime.mHandler.postDelayed(expire,30_000)
        } catch (_: RuntimeException) { dismiss() }
    }
}
