// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

/** Public report fields must not expose exact historical timestamps or device identity. */
internal object DiagnosticExportFormat {
    fun ageMinutes(timestamp: Long, now: Long): String =
        if (timestamp <= 0 || timestamp > now) "unknown"
        else ((now - timestamp) / 60_000L).coerceAtMost(525_600L).toString()

    private val exception = Regex("exception_[1-4]=[A-Za-z0-9_.$]+")
    private val frame = Regex(" at ((?:helium314\\.keyboard|com\\.mangoloads\\.board|java|android|kotlin)\\.[A-Za-z0-9_.$]+)\\([A-Za-z0-9_.$-]+:[0-9]+\\)")
    private val safeState = Regex("(?:voice_active=[A-Za-z0-9_-]+|voice_(?:fluid_pro|110m|ultra)_verified=(?:true|false)|toolbar_visible_keys=[A-Z0-9_,]*|biometric_permission=(?:granted|missing)|live_state=unavailable)")

    fun crashSummary(stored: String, now: Long): String = buildString {
        appendLine("brrBoard safe crash summary")
        var state = false
        for (line in stored.lineSequence().take(160)) {
            when {
                line.startsWith("timestamp_ms=") -> {
                    val time = line.substringAfter('=').toLongOrNull() ?: 0L
                    appendLine("crash_age_minutes=${ageMinutes(time, now)}")
                }
                line == "current_safe_state" -> state = true
                exception.matches(line) || frame.matches(line) -> appendLine(line)
                state && safeState.matches(line) -> appendLine(line)
            }
        }
        if (!stored.contains("exception_")) appendLine("crash_details=unavailable")
    }
}
