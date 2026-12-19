// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.brain

import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.util.Log
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** A bounded native probe. The writer retains its lock until the probe returns. */
internal object FutoStageSmoke {
    private const val REQUEST = 1
    private const val RESULT = 2
    private const val TAG = "FutoStageSmoke"

    fun verify(context: Context, name: String): Boolean {
        if (Looper.myLooper() == Looper.getMainLooper()) return false
        val app = context.applicationContext
        val done = AtomicBoolean(false)
        val latch = CountDownLatch(1)
        val success = AtomicBoolean(false)
        fun finish(ok: Boolean) {
            if (done.compareAndSet(false, true)) {
                success.set(ok)
                latch.countDown()
            }
        }
        val reply = Messenger(Handler(Looper.getMainLooper()) { message ->
            if (message.what == RESULT) finish(message.arg1 == 1)
            true
        })
        val connection = object : ServiceConnection {
            override fun onServiceConnected(component: ComponentName, binder: IBinder) {
                if (done.get()) return
                try {
                    val request = Message.obtain(null, REQUEST)
                    request.data = Bundle().apply { putString("generation", name) }
                    request.replyTo = reply
                    Messenger(binder).send(request)
                } catch (_: Exception) { finish(false) }
            }
            override fun onServiceDisconnected(component: ComponentName) {
                Log.w(TAG, "probe_disconnected")
                finish(false)
            }
            override fun onBindingDied(component: ComponentName) = finish(false)
            override fun onNullBinding(component: ComponentName) = finish(false)
        }
        var bound = false
        return try {
            bound = app.bindService(Intent(app, FutoStageSmokeService::class.java), connection, Context.BIND_AUTO_CREATE)
            if (!bound) {
                Log.w(TAG, "bind_failed")
                false
            } else if (!latch.await(75, TimeUnit.SECONDS)) {
                Log.w(TAG, "probe_timeout")
                false
            } else success.get()
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        } catch (_: Exception) {
            false
        } finally {
            done.set(true)
            if (bound) runCatching { app.unbindService(connection) }
        }
    }

    private fun serve(message: Message, started: AtomicBoolean, main: Handler, context: Context) {
        val reply = message.replyTo ?: return
        val name = message.data.getString("generation")
        if (message.what != REQUEST || name == null || !started.compareAndSet(false, true)) {
            runCatching { reply.send(Message.obtain(null, RESULT, 0)) }
            return
        }
        val watchdog = Runnable { Process.killProcess(Process.myPid()) }
        main.postDelayed(watchdog, 65_000L)
        // Capture values before leaving the Handler because Message is recycled.
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            val ok = try {
                val root = FutoModelStore.modelForSmoke(context, name)
                if (root == null) {
                    Log.w(TAG, "invalid_model_directory")
                    false
                } else FutoModelSmoke.test(root).also {
                    if (!it) Log.w(TAG, "native_decode_rejected")
                }
            } catch (error: Throwable) {
                Log.w(TAG, "native_probe_failed_" + error.javaClass.simpleName)
                false
            }
            main.removeCallbacks(watchdog)
            started.set(false)
            runCatching { reply.send(Message.obtain(null, RESULT, if (ok) 1 else 0)) }
        }, "brrBoard-staged-model-probe").apply { isDaemon = true; start() }
    }

    class ServiceHandler(val context: Context, private val started: AtomicBoolean) :
        Handler(Looper.getMainLooper()) {
        override fun handleMessage(message: Message) {
            FutoStageSmoke.serve(message, started, this, context)
        }
    }
}

/** Native crashes and watchdog expiry are confined to this private process. */
class FutoStageSmokeService : Service() {
    private val started = AtomicBoolean(false)
    private val messenger by lazy { Messenger(FutoStageSmoke.ServiceHandler(applicationContext, started)) }
    override fun onBind(intent: Intent?): IBinder = messenger.binder
    override fun onDestroy() {
        super.onDestroy()
        if (started.get()) Process.killProcess(Process.myPid())
    }
}
