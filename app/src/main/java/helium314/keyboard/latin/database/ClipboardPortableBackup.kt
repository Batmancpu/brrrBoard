// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.database

import helium314.keyboard.latin.ClipboardImageHistoryClip
import helium314.keyboard.latin.ClipboardTextCapacity
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.io.ByteArrayOutputStream

/** User-selected portable text export. Plaintext ZIP entry; never automatic. */
object ClipboardPortableBackup {
    const val ENTRY_NAME = "clipboard_text_v1.json"
    private const val MAX_ROWS = 10_000
    private const val MAX_BYTES = 8*1024*1024
    data class Entry(val timestamp: Long,val pinned: Boolean,val text: String)
    fun valid(items: List<Entry>): Boolean {
        if (items.size > MAX_ROWS) return false
        var bytes = 0L
        for (item in items) {
            if (item.timestamp < 0 || item.text.isEmpty() ||
                ClipboardImageHistoryClip.hasImageHistoryPrefix(item.text)) return false
            val size = ClipboardTextCapacity.encodedSize(item.text, ClipboardTextCapacity.MAX_LEGACY_BYTES)
            if (size < 0) return false
            bytes += size
            if (bytes > MAX_BYTES) return false
        }
        return true
    }
    fun encode(items: List<Entry>): ByteArray {
        require(valid(items))
        val output = ByteArrayOutputStream()
        fun append(value: String) {
            val bytes = value.toByteArray(Charsets.UTF_8)
            try {
                require(bytes.size <= MAX_BYTES-output.size()) { "Clipboard export exceeds serialized limit" }
                output.write(bytes)
            } finally { bytes.fill(0) }
        }
        append("{\"version\":1,\"entries\":[")
        items.forEachIndexed { i,item ->
            if (i != 0) append(",")
            append(JSONObject().put("timestamp",item.timestamp).put("pinned",item.pinned).put("text",item.text).toString())
        }
        append("]}")
        return output.toByteArray()
    }
    fun decode(input: InputStream): List<Entry> {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            require(n > 0 && n <= MAX_BYTES-output.size())
            output.write(buffer,0,n)
        }
        val decoded = Charsets.UTF_8.newDecoder()
            .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
            .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
            .decode(java.nio.ByteBuffer.wrap(output.toByteArray())).toString()
        val root = JSONObject(decoded)
        require(root.getInt("version") == 1)
        val rows = root.getJSONArray("entries")
        require(rows.length() <= MAX_ROWS)
        val result = List(rows.length()) { i ->
            val row = rows.getJSONObject(i)
            require(row.get("pinned") is Boolean && row.get("text") is String)
            Entry(row.getLong("timestamp"),row.getBoolean("pinned"),row.getString("text"))
        }
        require(valid(result))
        return result
    }
}
