// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

/** In-process undelivered text. Fixed deadlines; no silent eviction or serialization. */
internal class FailedVoiceRecoveryWindow {
    data class Entry(val session: Long, val text: String, val partial: Boolean,
                     val timestamp: Long, val audioId: String?)
    private val entries = LinkedHashMap<Long, Entry>()
    fun stage(session: Long, text: String, partial: Boolean, now: Long, audioId: String?): Boolean {
        prune(now)
        if (text.isBlank() || text.length > MAX_CHARS) return false
        val prior = entries[session]
        if (prior == null && entries.size >= MAX_ENTRIES) return false
        if (entries.values.sumOf { if (it.session == session) 0 else it.text.length } + text.length > MAX_TOTAL) return false
        entries[session] = Entry(session, text, partial, prior?.timestamp ?: now, prior?.audioId ?: audioId)
        return true
    }
    fun all(now: Long): List<Entry> { prune(now); return entries.values.toList() }
    fun get(id: Long, now: Long): Entry? { prune(now); return entries[id] }
    fun remove(id: Long): Boolean = entries.remove(id) != null
    fun clear() = entries.clear()
    private fun prune(now: Long) {
        entries.values.removeAll { now - it.timestamp !in 0L until RETENTION_MS }
    }
    companion object {
        const val RETENTION_MS = 600_000L
        const val MAX_CHARS = 262_144
        const val MAX_TOTAL = 524_288
        const val MAX_ENTRIES = 4
    }
}
