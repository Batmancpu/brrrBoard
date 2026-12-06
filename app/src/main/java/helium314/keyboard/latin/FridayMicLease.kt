// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.app.BroadcastOptions
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.RequiresApi
import java.io.IOException
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** Optional cooperative lease with the already-running Friday wake service.
 * No audio, editor content, package inventory, persistent ID or new permission is sent.
 * A missing/older/stopped Friday keeps the existing Android recording path. */
internal class FridayMicLease private constructor(
    private val context: Context,
    private val token: String,
) : AutoCloseable {
    private val closed = AtomicBoolean(false)

    fun renew() {
        if (!closed.get()) send(RENEW)
    }

    override fun close() {
        if (closed.compareAndSet(false, true)) send(END)
    }

    private fun intent(action: String): Intent =
        Intent(action).setPackage(FRIDAY).addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            .putExtra("token", token).putExtra("issued", SystemClock.elapsedRealtime())

    private fun send(action: String) {
        if (Build.VERSION.SDK_INT >= 34) runCatching {
            context.sendBroadcast(intent(action), null, identityOptions())
        }
    }

    @RequiresApi(34)
    private fun identityOptions() = BroadcastOptions.makeBasic().setShareIdentityEnabled(true).toBundle()

    @RequiresApi(34)
    private fun request(): Int {
        val reply = AtomicInteger(NO_PEER)
        val arrived = CountDownLatch(1)
        context.sendOrderedBroadcast(
            intent(BEGIN), null, identityOptions(), object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    reply.set(resultCode)
                    arrived.countDown()
                }
            }, Handler(Looper.getMainLooper()), NO_PEER, null, null,
        )
        return if (arrived.await(2_200L, TimeUnit.MILLISECONDS)) reply.get() else TIMED_OUT
    }

    companion object {
        const val FRIDAY = "com.mangoloads.siri"
        const val BEGIN = "com.mangoloads.siri.MIC_BEGIN"
        const val RENEW = "com.mangoloads.siri.MIC_RENEW"
        const val END = "com.mangoloads.siri.MIC_END"
        const val HEARTBEAT_MS = 2_000L
        private const val MIN_VERSION = 34L
        internal const val NO_PEER = 0
        internal const val ACK = 210
        internal const val BUSY = 211
        internal const val DENIED = 212
        internal const val TIMED_OUT = -1

        /** An unresolved request must not open a competing recorder. A confirmed absent peer remains compatible. */
        internal fun rejectsCapture(reply: Int) = reply != NO_PEER && reply != ACK

        /** Called exclusively on the recording worker, not the input/UI thread. */
        fun acquire(context: Context): FridayMicLease? {
            if (Build.VERSION.SDK_INT < 34) return null
            @Suppress("DEPRECATION")
            val compatible = runCatching {
                context.packageManager.getPackageInfo(FRIDAY, 0).longVersionCode >= MIN_VERSION
            }.getOrDefault(false)
            if (!compatible) return null
            val lease = FridayMicLease(context.applicationContext, UUID.randomUUID().toString())
            val reply = try {
                lease.request()
            } catch (interrupted: InterruptedException) {
                lease.close()
                Thread.currentThread().interrupt()
                throw IOException("Microphone handover interrupted", interrupted)
            } catch (_: Exception) {
                TIMED_OUT
            }
            if (reply == ACK) return lease
            // Clean up any request delivered after a local timeout or cancellation.
            lease.close()
            if (rejectsCapture(reply)) throw IOException("Friday microphone handover not confirmed — retry dictation")
            return null
        }
    }
}
