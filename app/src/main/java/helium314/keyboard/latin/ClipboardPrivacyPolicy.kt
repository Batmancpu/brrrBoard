// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.ClipData
import android.text.InputType
import android.view.inputmethod.EditorInfo
import helium314.keyboard.compat.ClipboardManagerCompat
import helium314.keyboard.latin.utils.InputTypeUtils

/** Applies one policy to collection, history panels, and clipboard suggestions. */
object ClipboardPrivacyPolicy {
    enum class HistoryAccess { BLOCKED, BROWSE_ONLY, FULL }

    @JvmStatic
    fun isPrivateEditor(editor: EditorInfo?, incognito: Boolean): Boolean {
        if (incognito) return true
        // A newly created IME has no trusted editor yet. Never ingest the
        // system clipboard merely because the keyboard service was started.
        val input = editor ?: return true
        return InputTypeUtils.isAnyPasswordInputType(input.inputType) ||
            input.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0
    }

    /** Incognito may inspect already saved clips, but never authorizes insertion or edits. */
    @JvmStatic
    fun historyAccess(editor: EditorInfo?, incognito: Boolean): HistoryAccess {
        if (editor == null || isPrivateEditor(editor, false)) return HistoryAccess.BLOCKED
        return if (incognito) HistoryAccess.BROWSE_ONLY else HistoryAccess.FULL
    }

    @JvmStatic
    fun mayPasteHistoryEntry(editor: EditorInfo?, incognito: Boolean): Boolean =
        historyAccess(editor, incognito) == HistoryAccess.FULL

    /**
     * Password fields are private for learning and history, but an explicitly
     * requested, confirmation-gated paste can be useful for password managers.
     * This exception is unavailable to global/app Incognito, secure apps and
     * the protected vault editor.
     */
    @JvmStatic
    fun isPasswordPasteOnlyEditor(
        editor: EditorInfo?,
        globalIncognito: Boolean,
        appPrivateProfile: Boolean,
        secureApp: Boolean,
        vaultPrivate: Boolean,
    ): Boolean {
        if (editor == null) return false
        return isPasswordPasteOnlyInputType(editor.inputType, globalIncognito,
            appPrivateProfile, secureApp, vaultPrivate)
    }

    @JvmStatic
    fun isPasswordPasteOnlyInputType(
        inputType: Int,
        globalIncognito: Boolean,
        appPrivateProfile: Boolean,
        secureApp: Boolean,
        vaultPrivate: Boolean,
    ): Boolean {
        if (globalIncognito || appPrivateProfile || secureApp || vaultPrivate) return false
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return (inputType and InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT &&
            variation in setOf(
                InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            )
    }

    /** Strict plain-text extraction for the one-time password-manager paste action. */
    @JvmStatic
    fun passwordPasteText(clip: ClipData): String? {
        if (clip.itemCount != 1 || !clip.description.hasMimeType("text/plain")) return null
        val item = clip.getItemAt(0)
        return passwordPasteText(
            isPlainText = true,
            hasUri = item.uri != null,
            hasIntent = item.intent != null,
            hasHtml = item.htmlText != null,
            text = item.text,
        )
    }

    /** Pure validation core shared by Android ClipData and fast JVM regressions. */
    @JvmStatic
    fun passwordPasteText(
        isPlainText: Boolean,
        hasUri: Boolean,
        hasIntent: Boolean,
        hasHtml: Boolean,
        text: CharSequence?,
    ): String? {
        if (!isPlainText || hasUri || hasIntent || hasHtml || text == null) return null
        return text.toString().takeIf { it.length in 1..65_536 }
    }

    /** Accept only explicit plain text; never coerce HTML, provider URIs or intents. */
    fun boundedPlainText(clip: ClipData): String? {
        if (clip.itemCount != 1 ||
            !(clip.description.hasMimeType("text/plain") || clip.description.hasMimeType("text/html")) ||
            clip.description.label?.toString() == "brrBoard diagnostic report" ||
            ClipboardManagerCompat.getClipSensitivity(clip.description) == true) return null
        val item = clip.getItemAt(0)
        if (item.uri != null || item.intent != null) return null
        // HTML MIME may accompany a separately supplied plain-text value. Never
        // invoke coerceToText, parse HTML or read an external URI to obtain it.
        val value = item.text ?: return null
        return value.takeIf { ClipboardTextCapacity.accepts(it) }?.toString()
    }

    @JvmStatic
    fun mayCollect(editor: EditorInfo?, incognito: Boolean, sensitiveClip: Boolean): Boolean =
        !sensitiveClip && !isPrivateEditor(editor, incognito)
}
