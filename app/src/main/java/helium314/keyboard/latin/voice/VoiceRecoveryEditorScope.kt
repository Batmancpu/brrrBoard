// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

/** Keeps a RAM-only transcript attached to the editor that produced it. */
internal class VoiceRecoveryEditorScope {
    private var editorEpoch: Long? = null

    fun remember(epoch: Long) {
        editorEpoch = epoch
    }

    fun allows(epoch: Long): Boolean {
        val owner = editorEpoch ?: return false
        if (owner == epoch) return true
        editorEpoch = null
        return false
    }

    fun clear() {
        editorEpoch = null
    }
}
