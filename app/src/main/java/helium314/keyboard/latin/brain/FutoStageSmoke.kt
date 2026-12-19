// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.brain

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Looper
import android.os.Process
import android.util.Log
import helium314.keyboard.latin.BuildConfig
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** A bounded native probe. The writer retains its lock until the probe returns. */
internal object FutoStageSmoke {
    private const val TAG = "FutoStageSmoke"
    private val calls = Executors.newSingleThreadExecutor { task ->
        Thread(task, "brrBoard-probe-call").apply { isDaemon = true }
    }

    internal fun trace(event: String) { if (BuildConfig.DEBUG) Log.i(TAG, event) }

    fun verify(context: Context, name: String): Boolean {
        if (Looper.myLooper() == Looper.getMainLooper()) return false
        val app = context.applicationContext
        val call = calls.submit<Boolean> {
            val uri = Uri.parse("content://${app.packageName}.futo-stage-smoke")
            app.contentResolver.call(uri, "verify", name, null)?.getBoolean("valid", false) == true
        }
        return try {
            call.get(75, TimeUnit.SECONDS)
        } catch (error: Exception) {
            call.cancel(true)
            if (error is InterruptedException) Thread.currentThread().interrupt()
            Log.w(TAG, "probe_call_failed_" + error.javaClass.simpleName)
            false
        }
    }

    internal fun result(ok: Boolean) = Bundle().apply { putBoolean("valid", ok) }
}

/** The private provider runs native decoding in its own process. It exposes no data. */
class FutoStageSmokeProvider : ContentProvider() {
    private val watchdog = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "brrBoard-probe-watchdog").apply { isDaemon = true }
    }

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        if (Binder.getCallingUid() != Process.myUid() || method != "verify" || arg == null)
            return FutoStageSmoke.result(false)
        val app = context ?: return FutoStageSmoke.result(false)
        FutoStageSmoke.trace("probe_received")
        val deadline = watchdog.schedule({ Process.killProcess(Process.myPid()) }, 65, TimeUnit.SECONDS)
        val ok = try {
            val root = FutoModelStore.modelForSmoke(app, arg)
            if (root == null) {
                Log.w("FutoStageSmoke", "invalid_model_directory")
                false
            } else FutoModelSmoke.test(root).also {
                if (!it) Log.w("FutoStageSmoke", "native_decode_rejected")
            }
        } catch (error: Throwable) {
            Log.w("FutoStageSmoke", "native_probe_failed_" + error.javaClass.simpleName)
            false
        } finally {
            deadline.cancel(false)
        }
        FutoStageSmoke.trace("probe_complete")
        return FutoStageSmoke.result(ok)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
