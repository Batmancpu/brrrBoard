// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

/** Isolated in-memory fixture. Never reads or changes Android's clipboard or editor. */
internal object ClipboardSyntheticSelfTest {
    private class Editor : ClipboardPasteTransaction.Host {
        val text = StringBuilder()
        override fun current() = true
        override fun receipt(before: Int) = ClipboardPasteTransaction.Receipt(
            text.length, text.length, text.takeLast(before).toString())
        override fun beginBatch() = true
        override fun endBatch() = Unit
        override fun commit(text: String): Boolean { this.text.append(text); return true }
    }

    fun run(): List<Pair<String, Boolean>> {
        val sample = "Synthetic line\r\nनमस्ते 👨‍👩‍👧‍👦 e\u0301\t".repeat(16000)
        val editor = Editor()
        val outcome = ClipboardPasteTransaction.execute(sample, editor)
        return listOf(
            "Unicode and line breaks" to (editor.text.toString() == sample),
            "Bounded paste receipt" to outcome.verified,
            "Malformed Unicode rejected" to !ClipboardTextCapacity.accepts("\uD800"),
            "Oversized text rejected" to !ClipboardTextCapacity.accepts("x".repeat(ClipboardTextCapacity.MAX_CLIP_BYTES + 1))
        )
    }
}
