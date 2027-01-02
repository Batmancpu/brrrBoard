// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.os.Process
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Bounded, priority-separated shared thread pools for brrBoard.
 * Prevents priority inversion between interactive reads, background writes,
 * semantic emoji search, and offline voice inference.
 */
object BrrExecutors {
    private fun pool(
        name: String,
        maxThreads: Int,
        priority: Int,
        queueCapacity: Int = 64,
        keepAliveSeconds: Long = 30L
    ): ThreadPoolExecutor {
        val counter = AtomicInteger(1)
        val factory = ThreadFactory { runnable ->
            Thread({
                Process.setThreadPriority(priority)
                runnable.run()
            }, "brr-$name-${counter.getAndIncrement()}").apply {
                isDaemon = true
            }
        }
        return ThreadPoolExecutor(
            maxThreads,
            maxThreads,
            keepAliveSeconds,
            TimeUnit.SECONDS,
            LinkedBlockingQueue(queueCapacity),
            factory,
            ThreadPoolExecutor.DiscardOldestPolicy()
        ).apply {
            allowCoreThreadTimeOut(true)
        }
    }

    /** Interactive encrypted reads and search. */
    @JvmField
    val vaultRead: ThreadPoolExecutor = pool("vault-read", 2, Process.THREAD_PRIORITY_DEFAULT)

    /** Background fsync and coalesced encrypted writes. */
    @JvmField
    val vaultWrite: ThreadPoolExecutor = pool("vault-write", 1, Process.THREAD_PRIORITY_BACKGROUND)

    /** Tier-1 BR Brain precompute slot (latest-only replaceable work). */
    @JvmField
    val brainT1: ThreadPoolExecutor = pool("brain-t1", 1, Process.THREAD_PRIORITY_DEFAULT, queueCapacity = 2)

    /** Shared semantic emoji search executor. */
    @JvmField
    val emojiSearch: ThreadPoolExecutor = pool("emoji-search", 1, Process.THREAD_PRIORITY_DEFAULT, queueCapacity = 8)

    /** Audio capture / PCM ring-buffer processing. */
    @JvmField
    val voicePcm: ThreadPoolExecutor = pool("voice-pcm", 1, Process.THREAD_PRIORITY_AUDIO, queueCapacity = 32)

    /** Offline STT recognition worker (DEFAULT priority so ONNX inherits fast cores). */
    @JvmField
    val voiceStt: ThreadPoolExecutor = pool("voice-stt", 1, Process.THREAD_PRIORITY_DEFAULT, queueCapacity = 4)

    /** Auxiliary bounded background work. */
    @JvmField
    val aux: ThreadPoolExecutor = pool("aux", 2, Process.THREAD_PRIORITY_BACKGROUND)
}
