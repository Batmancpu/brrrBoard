// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import java.util.concurrent.atomic.AtomicLong

/**
 * RAM-only, same-process coordinator between Vault Setup and the real brrBoard IME keyboard.
 * Active only while the user is authenticated inside Vault Setup in Enroll or Test mode.
 */
object VaultPracticeSession {
    enum class Mode {
        OFF, ENROLL, TEST
    }

    private val tokenCounter = AtomicLong(1L)

    @Volatile private var mode: Mode = Mode.OFF
    @Volatile private var activeToken: Long = 0L
    @Volatile private var onTraceCallback: ((FloatArray) -> Unit)? = null
    @Volatile private var onRejectCallback: ((VaultStrokeCapture.RejectReason) -> Unit)? = null

    @JvmStatic fun isActive(): Boolean = mode != Mode.OFF && activeToken != 0L
    @JvmStatic fun currentMode(): Mode = mode
    @JvmStatic fun currentToken(): Long = activeToken

    @Synchronized
    fun start(
        newMode: Mode,
        onTrace: (FloatArray) -> Unit,
        onRejectedReason: (VaultStrokeCapture.RejectReason) -> Unit,
    ): Long {
        if (newMode == Mode.OFF) {
            clear()
            return 0L
        }
        val token = tokenCounter.incrementAndGet()
        mode = newMode
        activeToken = token
        onTraceCallback = onTrace
        onRejectCallback = onRejectedReason
        return token
    }

    @Synchronized
    fun clear(expectedToken: Long = 0L) {
        if (expectedToken != 0L && activeToken != expectedToken) return
        mode = Mode.OFF
        activeToken = 0L
        onTraceCallback = null
        onRejectCallback = null
    }

    @JvmStatic
    fun deliverTrace(trace: FloatArray) {
        val cb = onTraceCallback ?: return
        if (!isActive()) return
        val copy = trace.copyOf()
        try {
            cb.invoke(copy)
        } finally {
            copy.fill(0f)
        }
    }

    @JvmStatic
    fun deliverReject(reason: VaultStrokeCapture.RejectReason) {
        val cb = onRejectCallback ?: return
        if (!isActive()) return
        cb.invoke(reason)
    }
}
