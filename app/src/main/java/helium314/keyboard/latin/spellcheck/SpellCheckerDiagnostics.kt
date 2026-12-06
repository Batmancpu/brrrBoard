// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.spellcheck

import android.os.Build
import android.os.SystemClock
import java.util.ArrayDeque
import java.util.EnumMap
import java.util.Locale

/** Bounded process-local spellchecker health evidence. Never receives editor text. */
object SpellCheckerDiagnostics {
    enum class Event {
        REQUEST, NO_MAIN_DICTIONARY, FILTERED_TOKEN, VALID_WORD, INVALID_WORD,
        REVIEWED_CONTRACTION, SUGGESTIONS_FOUND, NO_SUGGESTIONS, FAILURE
    }
    private data class Sample(val elapsed: Long, val event: Event, val value: Int, val language: String, val detail: String)
    private const val CAPACITY = 96
    private val counts = EnumMap<Event, Long>(Event::class.java)
    private val samples = ArrayDeque<Sample>(CAPACITY)
    private var start = SystemClock.elapsedRealtime()

    @Synchronized
    @JvmStatic
    fun record(event: Event, value: Int = -1, locale: Locale? = null, safeDetail: String = "") {
        val now = SystemClock.elapsedRealtime()
        counts[event] = (counts[event] ?: 0L) + 1L
        if (samples.size >= CAPACITY) samples.removeFirst()
        // Accept only short class/event identifiers. Avoid allocating a Regex
        // on the spellchecker hot path, and never accept editor text here.
        val detail = safeDetail.takeIf { value ->
            value.length in 1..48 && value.all { it in 'A'..'Z' || it in 'a'..'z' ||
                it in '0'..'9' || it == '_' || it == '.' || it == '-' }
        }.orEmpty()
        samples.addLast(Sample(now - start, event, value.coerceIn(-1, 4096), locale?.language.orEmpty(), detail))
    }

    @Synchronized
    @JvmStatic
    fun report(): String = buildString {
        appendLine("schema=1 api=${Build.VERSION.SDK_INT} retention=process_ram_only")
        appendLine("content_policy=no_words_no_editor_text_no_suggestions_text")
        Event.values().forEach { appendLine("count_${it.name.lowercase(Locale.ROOT)}=${counts[it] ?: 0}") }
        appendLine("recent_samples=${samples.size}")
        samples.forEach { sample ->
            appendLine("t=${sample.elapsed}ms event=${sample.event.name} value=${sample.value} language=${sample.language.ifEmpty { "unknown" }} detail=${sample.detail.ifEmpty { "none" }}")
        }
    }
}
