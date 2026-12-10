// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

/** Fixed deadlines, bounded memory, no silent eviction. Private entries are editor-epoch scoped. */
internal class FailedVoiceRecoveryWindow {
    data class Entry(val session: Long, val text: String, val partial: Boolean,
                     val timestamp: Long, val audioId: String?, val originPackage: String?,
                     val privateEpoch: Long? = null) {
        val retention: Long get() = if (privateEpoch != null) PRIVATE_RETENTION_MS else RETENTION_MS
        val deadline: Long get() = timestamp + retention
    }
    private val entries = LinkedHashMap<Long, Entry>()
    fun stage(session: Long, text: String, partial: Boolean, now: Long, audioId: String?,
              originPackage: String? = null, privateEpoch: Long? = null): Boolean {
        prune(now)
        val prior = entries[session]
        if (prior != null && (prior.originPackage != originPackage || prior.privateEpoch != privateEpoch)) return false
        return put(Entry(session, text, partial, prior?.timestamp ?: now,
            prior?.audioId ?: audioId, originPackage, privateEpoch))
    }
    private fun put(entry: Entry): Boolean {
        if (entry.text.isBlank() || entry.text.length > MAX_CHARS) return false
        if (!entries.containsKey(entry.session) && entries.size >= MAX_ENTRIES) return false
        if (entries.values.sumOf { if (it.session == entry.session) 0 else it.text.length } +
            entry.text.length > MAX_TOTAL) return false
        entries[entry.session] = entry
        return true
    }
    fun restore(entry: Entry, now: Long): Boolean {
        prune(now)
        if (entry.privateEpoch != null || now - entry.timestamp !in 0L until RETENTION_MS) return false
        if (entries.containsKey(entry.session)) return true
        return put(entry)
    }
    fun all(now: Long): List<Entry> { prune(now); return entries.values.toList() }
    fun get(id: Long, now: Long): Entry? { prune(now); return entries[id] }
    fun forPackage(now: Long, packageName: String?, privateEpoch: Long? = null): List<Entry> =
        if (packageName.isNullOrBlank()) emptyList() else all(now).filter {
            it.originPackage == packageName && it.privateEpoch == privateEpoch
        }
    fun getForPackage(id: Long, now: Long, packageName: String?, privateEpoch: Long? = null): Entry? =
        forPackage(now, packageName, privateEpoch).firstOrNull { it.session == id }
    fun remove(id: Long): Boolean = entries.remove(id) != null
    fun removeForAudio(audioId: String): List<Entry> {
        val linked = entries.values.filter { it.audioId == audioId }
        linked.forEach { entries.remove(it.session) }
        return linked
    }
    fun clearPrivate() { entries.values.removeAll { it.privateEpoch != null } }
    fun clear() = entries.clear()
    private fun prune(now: Long) {
        entries.values.removeAll { now - it.timestamp !in 0L until it.retention }
    }
    companion object {
        const val PRIVATE_RETENTION_MS = 600_000L
        const val RETENTION_MS = 24L * 60 * 60 * 1000
        const val MAX_CHARS = 262_144
        const val MAX_TOTAL = 524_288
        const val MAX_ENTRIES = 4
    }
}
