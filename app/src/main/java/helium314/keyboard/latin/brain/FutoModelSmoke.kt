// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.brain

import java.io.File
import org.futo.ml.inference.SwipeDecoder

/** Synthetic native decoding only. Never reads or records user input. */
internal object FutoModelSmoke {
    fun test(root: File): Boolean {
        val alphabet = "qwertyuiopasdfghjklzxcvbnm"
        val words = arrayOf("then", "them")
        val trie = FutoSwipeTrie.create(words, intArrayOf(100, 90), alphabet)
        if (trie == 0L) return false
        var decoder: SwipeDecoder? = null
        try {
            val vocab = File(root, "chosen_planarian/vocab.txt").absolutePath
            SwipeDecoder.installCaseMappingFor(vocab)
            val engine = SwipeDecoder(File(root, "honorable_sturgeon/model_fp32.pte").absolutePath,
                File(root, "magic_macaw/model_fp32.pte").absolutePath, 1, 300, 4, true, "f",
                File(root, "chosen_planarian/context_lm.pte").absolutePath, vocab)
            decoder = engine
            val rows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
            val cx = FloatArray(alphabet.length)
            val cy = FloatArray(alphabet.length)
            rows.forEachIndexed { row, keys ->
                keys.forEachIndexed { col, key ->
                    val index = alphabet.indexOf(key)
                    cx[index] = (col + 0.5f + row * 0.25f) / 10f
                    cy[index] = (row + 0.5f) / 3f
                }
            }
            if (!engine.setMode(letters = alphabet, cx = cx, cy = cy, tries = longArrayOf(trie))) return false
            val path = "then".map { alphabet.indexOf(it) }
            val steps = 8
            val count = (path.size - 1) * steps + 1
            fun coordinate(values: FloatArray, i: Int): Float {
                val segment = minOf(i / steps, path.size - 2)
                val fraction = (i - segment * steps).toFloat() / steps
                return values[path[segment]] * (1f - fraction) + values[path[segment + 1]] * fraction
            }
            val x = FloatArray(count) { coordinate(cx, it) }
            val y = FloatArray(count) { coordinate(cy, it) }
            val t = FloatArray(count) { it * 10f }
            return engine.recognize(x, y, t, topK = 4, beamWidth = 300).any { it.word.lowercase() in words }
        } finally {
            runCatching { decoder?.close() }
            FutoSwipeTrie.destroy(trie)
        }
    }

}
