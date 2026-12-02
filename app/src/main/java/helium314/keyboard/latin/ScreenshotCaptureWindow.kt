// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

/** Auto discovery is never retroactive across an unobserved/private interval. */
internal object ScreenshotCaptureWindow {
    // OEM filename capture timestamp is only used with a complete public-window
    // baseline and a newly observed document ID, never modification time alone.
    private val filename = Regex("(?i)^screenshot[_ -](\\d{4})[-_]?(\\d{2})[-_]?(\\d{2})[T_ -]?(\\d{2})[-_:]?(\\d{2})[-_:]?(\\d{2})(?:[._ -]|$)")
    fun namedCaptureTime(name: String): Long? {
        val match = filename.find(name) ?: return null
        return runCatching {
            val (year,month,day,hour,minute,second) = match.destructured
            java.util.Calendar.getInstance().apply {
                clear()
                isLenient = false
                set(year.toInt(),month.toInt()-1,day.toInt(),hour.toInt(),minute.toInt(),second.toInt())
            }.timeInMillis
        }.getOrNull()
    }

    fun admitsSafFallback(name: String, newDocument: Boolean, baselineAt: Long,
                          modified: Long, observedSince: Long, now: Long): Long? {
        if (!newDocument || baselineAt <= 0L || !admits(modified,observedSince,now)) return null
        val captured = namedCaptureTime(name) ?: return null
        return captured.takeIf { admits(it,maxOf(baselineAt,observedSince),now) && it <= modified }
    }

    fun admits(captured: Long, observedSince: Long, now: Long): Boolean =
        observedSince > 0L && captured > 0L && captured >= observedSince &&
            captured <= now && now - captured <= 300_000L
}
