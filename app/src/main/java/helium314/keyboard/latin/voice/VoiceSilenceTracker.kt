// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

/** No audio or text retained. Capture and analysis each publish an immutable
 * progress receipt; the UI never waits for the capture or inference worker.
 * Count only contiguous analyzed PCM, not time spent waiting for inference. */
internal class VoiceSilenceTracker(private val replayBytes: Long = 0L) {
    private data class Capture(val bytes: Long = 0, val lastAudible: Long = 0, val atMs: Long = -1)
    private data class Analysis(val bytes: Long = 0, val quietBytes: Long = 0)
    @Volatile private var capture = Capture(replayBytes, replayBytes)
    @Volatile private var analysis = Analysis()

    // AudioRecord thread only; raw audibility is a conservative veto on
    // stopping before the speech detector has analyzed the latest audio.
    fun captured(count: Int, audible: Boolean, nowMs: Long) {
        if (count <= 0) return
        val old = capture
        val end = old.bytes + count
        capture = Capture(end, if (audible) end else old.lastAudible, nowMs)
    }

    // Analysis worker only; null means unknown, not silence.
    fun analyzed(count: Int, speech: Boolean?) {
        if (count <= 0) return
        val old = analysis
        val end = old.bytes + count
        val fresh = (end - maxOf(old.bytes, replayBytes)).coerceAtLeast(0)
        analysis = Analysis(end, if (speech == false) old.quietBytes + fresh else 0)
    }

    /** Null = no trustworthy quiet countdown; zero = normal Stop is safe.
     * Allow small normal model lookahead, not a stalled/unscored backlog.
     * An unprocessed audible tail vetoes the warning and automatic Stop. */
    fun remainingMs(nowMs: Long): Long? {
        val a = analysis
        val c = capture
        val lag = c.bytes - a.bytes
        if (c.atMs < 0 || nowMs - c.atMs !in 0L..500L ||
            lag !in 0L..MAX_LAG_BYTES || c.lastAudible > a.bytes) return null
        return (SILENCE_MS - a.quietBytes * 1000L / PrivateVoiceChunker.BYTES_PER_SECOND)
            .coerceAtLeast(0)
    }

    companion object {
        const val SILENCE_MS = 20_000L
        private const val MAX_LAG_BYTES = 2L * PrivateVoiceChunker.BYTES_PER_SECOND
    }
}
