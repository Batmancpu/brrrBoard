// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ExecutionException
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * Limits independent report contributors without waiting indefinitely for a
 * blocked platform call. A stuck contributor can occupy at most one of two
 * daemon workers. Later sections remain available as explicit status lines.
 */
internal class DiagnosticSectionRunner(
    private val sectionTimeoutMs: Long = 1500,
    totalTimeoutMs: Long = 10000,
    private val executor: ThreadPoolExecutor = sharedExecutor
) {
    private val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(totalTimeoutMs)
    private val maxSectionChars = 16_384
    private val maxSectionBytes = 16_384

    fun collect(name: String, block: () -> String): String {
        val remaining = deadline - System.nanoTime()
        if (remaining <= 0 || Thread.currentThread().isInterrupted) return "$name=timed_out"
        val future = try {
            executor.submit<String> { block() }
        } catch (_: RejectedExecutionException) {
            return "$name=unavailable"
        }
        return try {
            val limit = minOf(remaining, TimeUnit.MILLISECONDS.toNanos(sectionTimeoutMs))
            val result = future.get(limit, TimeUnit.NANOSECONDS)
            if (result.isBlank() || result.length > maxSectionChars || exceedsUtf8Budget(result)) "$name=invalid" else result
        } catch (_: TimeoutException) {
            future.cancel(true)
            executor.purge()
            "$name=timed_out"
        } catch (_: InterruptedException) {
            future.cancel(true)
            Thread.currentThread().interrupt()
            "$name=unavailable"
        } catch (_: ExecutionException) {
            "$name=unavailable"
        }
    }

    private fun exceedsUtf8Budget(value: String): Boolean {
        var bytes = 0
        var index = 0
        while (index < value.length) {
            val current = value[index]
            bytes += when {
                current.code <= 0x7f -> 1
                current.code <= 0x7ff -> 2
                Character.isHighSurrogate(current) && index + 1 < value.length && Character.isLowSurrogate(value[index + 1]) -> 4
                else -> 3
            }
            if (bytes > maxSectionBytes) return true
            index += if (Character.isHighSurrogate(current) && index + 1 < value.length && Character.isLowSurrogate(value[index + 1])) 2 else 1
        }
        return false
    }

    companion object {
        private val sharedExecutor = ThreadPoolExecutor(
            2, 2, 30, TimeUnit.SECONDS, ArrayBlockingQueue(2),
            { task -> Thread(task, "brr-diagnostic").apply { isDaemon = true } },
            ThreadPoolExecutor.AbortPolicy()
        ).apply { allowCoreThreadTimeOut(true) }
    }
}
