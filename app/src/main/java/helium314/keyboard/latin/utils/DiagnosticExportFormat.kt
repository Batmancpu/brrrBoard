// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

/** Public report fields must not expose exact historical timestamps or device identity. */
internal object DiagnosticExportFormat {
    fun ageMinutes(timestamp: Long, now: Long): String =
        if (timestamp <= 0 || timestamp > now) "unknown"
        else ((now - timestamp) / 60_000L).coerceAtMost(525_600L).toString()

    /** Group long numeric counters in generated reports to avoid card-number collisions.
     * The same formatted value is copied and optionally saved. User text never uses this.
     */
    private val longCounter = Regex("(?m)(?<==)[0-9]{13,}(?=\\s|$)")
    fun groupCounters(report: String): String = longCounter.replace(report) { match ->
        match.value.chunked(4).joinToString("_")
    }

    private val exception = Regex("exception_[1-4]=[A-Za-z0-9_.$]+")
    private val frame = Regex(" at ((?:helium314\\.keyboard|com\\.mangoloads\\.board|java|android|kotlin)\\.[A-Za-z0-9_.$]+)\\([A-Za-z0-9_.$-]+:[0-9]+\\)")
    private val safeState = Regex("(?:voice_active=[A-Za-z0-9_-]+|voice_(?:fluid_pro|110m|ultra)_verified=(?:true|false)|toolbar_visible_keys=[A-Z0-9_,]*|biometric_permission=(?:granted|missing)|live_state=unavailable)")

    fun exitReason(reason: Int): String = when (reason) {
        0 -> "unknown"
        1 -> "self_exit"
        2 -> "signaled"
        3 -> "low_memory"
        4 -> "crash"
        5 -> "native_crash"
        6 -> "anr"
        7 -> "initialization_failure"
        8 -> "permission_change"
        9 -> "excessive_resources"
        10 -> "user_requested"
        11 -> "user_stopped"
        12 -> "dependency_died"
        13 -> "other"
        14 -> "freezer"
        15 -> "package_state_change"
        16 -> "package_updated"
        else -> "unrecognized"
    }

    fun crashSummary(stored: String, now: Long): String = buildString {
        appendLine("brrBoard safe crash summary")
        val lines = stored.lineSequence().take(160).toList()
        val version = lines.firstOrNull { it.matches(Regex("app_version=[A-Za-z0-9_.:$-]{1,96}")) }
        appendLine("crash_build=${version?.substringAfter('=') ?: "unknown"}")
        var state = false
        var hasAppFrame = false
        var hasException = false
        var framesWritten = 0
        val frames = ArrayList<String>()
        fun flushFrames() {
            val app = frames.firstOrNull { it.startsWith(" at helium314.keyboard.") || it.startsWith(" at com.mangoloads.board.") }
            if (app != null && framesWritten < 8) {
                appendLine(app)
                hasAppFrame = true
                framesWritten++
            }
            for (frame in frames) {
                if (frame != app && framesWritten < 8) {
                    appendLine(frame)
                    framesWritten++
                }
            }
            frames.clear()
        }
        for (line in lines) {
            when {
                line.startsWith("timestamp_ms=") -> {
                    val time = line.substringAfter('=').toLongOrNull() ?: 0L
                    appendLine("crash_age_minutes=${ageMinutes(time, now)}")
                }
                line == "current_safe_state" -> { flushFrames(); state = true }
                exception.matches(line) -> { flushFrames(); appendLine(line); hasException = true }
                frame.matches(line) -> if (frames.size < 24) frames.add(line)
                state && safeState.matches(line) -> appendLine(line)
            }
        }
        flushFrames()
        appendLine("crash_app_frame=${if (hasAppFrame) "present" else "unavailable"}")
        appendLine("crash_symbolication=${if (version == null) "build_unknown" else "matching_build_required"}")
        if (!hasException) appendLine("crash_details=none")
    }
}
