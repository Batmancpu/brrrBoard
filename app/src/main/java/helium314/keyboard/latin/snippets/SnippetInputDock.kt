// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.snippets

import android.content.Context
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.keyboard.Keyboard
import helium314.keyboard.keyboard.KeyboardActionListener
import helium314.keyboard.keyboard.KeyboardId
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.MainKeyboardView
import helium314.keyboard.keyboard.clipboard.ClipboardHistoryView
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.AudioAndHapticFeedbackManager
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.Suggest
import helium314.keyboard.latin.SuggestedWords
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.InputPointers

internal fun snippetTextField(p: SnippetScenePalette,value: String,hint: String,maxLength: Int) =
    EditText(p.context).apply {
        setSingleLine(true)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        setShowSoftInputOnFocus(false)
        filters = arrayOf(InputFilter.LengthFilter(maxLength))
        setTextColor(p.ink); setHintTextColor(p.secondary); textSize = 15f
        background = p.shape(p.tile,12,p.rim)
        setPadding(p.dp(10),0,p.dp(10),0)
        this.hint = hint
        setText(value); setSelection(length())
    }

/** One temporary loan of the actual normal keyboard view. No custom key rows, no
 * host listener delegation, no host InputConnection operations and no learning.
 * All callbacks are revoked before a page or editor boundary restores the view.
 */
internal class SnippetInputDock(context: Context, private val ime: LatinIME,
    private val field: EditText, private val allowed: () -> Boolean,
    private val done: () -> Unit,
    private val recoveryEditor: Boolean = false) : FrameLayout(context) {
    private var borrowed: MainKeyboardView? = null
    private var originalParent: ViewGroup? = null
    private var originalParams: ViewGroup.LayoutParams? = null
    private var originalIndex = 0
    private var originalVisibility = View.GONE
    private var originalKeyboard: Keyboard? = null
    private var layer = KeyboardId.ELEMENT_ALPHABET
    private var generation = 0L
    private var active = false
    val isOpen get() = active && borrowed != null
    init { visibility = GONE }
    private fun live() = isOpen && allowed() && isAttachedToWindow && isShown &&
        borrowed?.parent === this
    private fun moveCursor(delta: Int) {
        if (!live()) return
        val text = field.text ?: return
        generation++
        val cursor = field.selectionEnd.coerceIn(0,text.length)
        val available = if(delta<0) Character.codePointCount(text,0,cursor)
            else Character.codePointCount(text,cursor,text.length)
        val move = if(delta<0) delta.coerceAtLeast(-available) else delta.coerceAtMost(available)
        field.setSelection(Character.offsetByCodePoints(text,cursor,move))
    }
    private fun insert(value: String) {
        if (!live()) return
        generation++
        val text = field.text ?: return
        val a = field.selectionStart.coerceIn(0,text.length)
        val b = field.selectionEnd.coerceIn(0,text.length)
        text.replace(minOf(a,b),maxOf(a,b),
            if (recoveryEditor) value else value.replace('\n',' ').replace('\r',' '))
    }
    private fun delete(forward: Boolean = false) {
        if (!live()) return
        generation++
        val text = field.text ?: return
        val a = field.selectionStart.coerceIn(0,text.length)
        val b = field.selectionEnd.coerceIn(0,text.length)
        if(a!=b) text.delete(minOf(a,b),maxOf(a,b))
        else if(!forward && a>0) text.delete(Character.offsetByCodePoints(text,a,-1),a)
        else if(forward && a<text.length) text.delete(a,Character.offsetByCodePoints(text,a,1))
    }
    private fun setLayer(next: Int) {
        if (!live()) return
        val keyboard = KeyboardSwitcher.getInstance().getSnippetInputKeyboard(next) ?: return
        generation++
        layer = next
        borrowed?.setKeyboard(keyboard)
        borrowed?.cancelLayerPresentation()
    }
    private val listener = object : KeyboardActionListener.Adapter() {
        override fun onPressKey(primaryCode: Int, repeatCount: Int, isSinglePointer: Boolean, hapticEvent: HapticEvent) {
            if (live()) AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(primaryCode,borrowed,hapticEvent)
        }
        override fun onCodeInput(primaryCode: Int,x: Int,y: Int,isKeyRepeat: Boolean) {
            if (!live()) return
            when(primaryCode) {
                KeyCode.DELETE -> delete()
                KeyCode.SHIFT -> setLayer(when(layer) {
                    KeyboardId.ELEMENT_SYMBOLS -> KeyboardId.ELEMENT_SYMBOLS_SHIFTED
                    KeyboardId.ELEMENT_SYMBOLS_SHIFTED -> KeyboardId.ELEMENT_SYMBOLS
                    KeyboardId.ELEMENT_ALPHABET_MANUAL_SHIFTED -> KeyboardId.ELEMENT_ALPHABET
                    else -> KeyboardId.ELEMENT_ALPHABET_MANUAL_SHIFTED
                })
                KeyCode.ALPHA, KeyCode.SYMBOL_ALPHA -> setLayer(KeyboardId.ELEMENT_ALPHABET)
                KeyCode.SYMBOL -> setLayer(KeyboardId.ELEMENT_SYMBOLS)
                KeyCode.NUMPAD -> setLayer(KeyboardId.ELEMENT_NUMPAD)
                KeyCode.ARROW_LEFT -> moveCursor(-1)
                KeyCode.ARROW_RIGHT -> moveCursor(1)
                Constants.CODE_ENTER -> if (recoveryEditor) insert("\n") else done()
                KeyCode.ACTION_NEXT, KeyCode.ACTION_PREVIOUS -> done()
                else -> if(primaryCode >= Constants.CODE_SPACE && Character.isValidCodePoint(primaryCode)) {
                    insert(String(Character.toChars(primaryCode)))
                    if(layer==KeyboardId.ELEMENT_ALPHABET_MANUAL_SHIFTED) setLayer(KeyboardId.ELEMENT_ALPHABET)
                }
            }
        }
        override fun onTextInput(text: String) { insert(text) }
        override fun onHorizontalSpaceSwipe(steps: Int): Boolean {
            if (!live()) return false
            moveCursor(steps)
            return true
        }
        override fun onTouchpadCursorMove(horizontalSteps: Int,verticalSteps: Int) { moveCursor(horizontalSteps) }
        override fun toggleNumpad(withSliding: Boolean,forceReturnToAlpha: Boolean): Boolean {
            if(!live()) return false
            setLayer(if(layer==KeyboardId.ELEMENT_NUMPAD || forceReturnToAlpha) KeyboardId.ELEMENT_ALPHABET else KeyboardId.ELEMENT_NUMPAD)
            return true
        }
        override fun onStartBatchInput() { generation++ }
        override fun onCancelBatchInput() { generation++ }
        override fun onEndBatchInput(batchPointers: InputPointers) {
            if(!live() || recoveryEditor) return
            val keyboard = borrowed?.keyboard ?: return
            val receipt = ++generation
            // Same read-only external-input gesture path used by Clipboard Search.
            ime.getKlipySearchGestureSuggestion(batchPointers,keyboard,object : Suggest.OnGetSuggestedWordsCallback {
                override fun onGetSuggestedWords(words: SuggestedWords?) {
                    val text = words?.takeUnless { it.isEmpty }?.getWord(0)?.takeIf { it.isNotBlank() } ?: return
                    post { if(live() && generation==receipt) insert(text) }
                }
            })
        }
    }
    fun hardwareKey(event: KeyEvent) {
        if(!live() || event.action != KeyEvent.ACTION_DOWN) return
        when(event.keyCode) {
            KeyEvent.KEYCODE_DEL -> delete()
            KeyEvent.KEYCODE_FORWARD_DEL -> delete(true)
            KeyEvent.KEYCODE_DPAD_LEFT -> moveCursor(-1)
            KeyEvent.KEYCODE_DPAD_RIGHT -> moveCursor(1)
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> if (recoveryEditor) insert("\n") else done()
            else -> {
                val code=event.unicodeChar
                if(!event.isCtrlPressed && !event.isMetaPressed && code>=Constants.CODE_SPACE &&
                    Character.isValidCodePoint(code)) insert(String(Character.toChars(code)))
            }
        }
    }
    fun open(): Boolean {
        if(isOpen) { field.requestFocus(); return true }
        if(!allowed() || !isAttachedToWindow) return false
        val switcher = KeyboardSwitcher.getInstance()
        if(!switcher.isShowingClipboardHistory && !recoveryEditor) return false
        val keyboard = switcher.mainKeyboardView ?: return false
        val parent = keyboard.parent as? ViewGroup ?: return false
        if(parent !== switcher.wrapperView) return false
        val letters = switcher.getSnippetInputKeyboard(KeyboardId.ELEMENT_ALPHABET) ?: return false
        if(!keyboard.beginSnippetInput(listener)) return false
        originalParent = parent; originalParams = keyboard.layoutParams; originalIndex = parent.indexOfChild(keyboard)
        originalVisibility = keyboard.visibility; originalKeyboard = keyboard.keyboard
        borrowed = keyboard; active = true; generation++; layer = KeyboardId.ELEMENT_ALPHABET
        return try {
            parent.removeView(keyboard)
            addView(keyboard,LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.WRAP_CONTENT,Gravity.BOTTOM))
            visibility = VISIBLE
            keyboard.visibility = VISIBLE
            keyboard.setKeyboard(letters)
            keyboard.cancelLayerPresentation()
            keyboard.activateInputTarget()
            field.requestFocus()
            true
        } catch (_: RuntimeException) {
            close(); false
        }
    }
    fun close() {
        val keyboard=borrowed ?: return
        active=false; generation++
        val parent=originalParent
        val params=originalParams
        val restore=originalKeyboard
        val switcher=KeyboardSwitcher.getInstance()
        if(switcher.mainKeyboardView === keyboard) {
            keyboard.activateInputTarget()
            keyboard.cancelAllOngoingEvents()
            if(keyboard.parent===this) removeView(keyboard)
            if(keyboard.parent==null && parent!=null && params!=null) {
                parent.addView(keyboard,originalIndex.coerceIn(0,parent.childCount),params)
            }
            if(restore!=null) keyboard.setKeyboard(restore)
            keyboard.cancelLayerPresentation()
            keyboard.visibility=originalVisibility
            keyboard.endSnippetInput(listener,ime.mKeyboardActionListener)
            if (!recoveryEditor)
                (switcher.clipboardHistoryView as? ClipboardHistoryView)?.restoreSnippetPointerTarget()
        } else {
            keyboard.abandonSnippetInput(listener)
            if(keyboard.parent===this) removeView(keyboard)
        }
        borrowed=null; originalParent=null; originalParams=null; originalKeyboard=null
        visibility=GONE
        field.clearFocus()
    }
    override fun onDetachedFromWindow() {
        // Controller closes synchronously on ordinary navigation. An unexpected
        // framework detach revokes input immediately, then restores outside the
        // ViewGroup's detach traversal if the controller has not already done so.
        active=false; generation++
        if(borrowed!=null) ime.mHandler.post { close() }
        super.onDetachedFromWindow()
    }
}
