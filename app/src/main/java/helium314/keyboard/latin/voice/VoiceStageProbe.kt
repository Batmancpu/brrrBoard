// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.Process
import android.util.Log
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Verify native voice loading before publishing a staged pack on supported hardware. */
internal object VoiceStageProbe {
    private val calls = Executors.newSingleThreadExecutor { task ->
        Thread(task, "brrBoard-voice-probe-call").apply { isDaemon = true }
    }

    fun verify(context: Context, pack: VoiceModelPack, stage: File): Boolean {
        // The Fluid Pro native runtime is ARM64-only. Other architectures retain
        // their existing data compatibility and report voice unavailable.
        if (pack != FluidProVoiceModelManifest.pack || Build.SUPPORTED_ABIS.firstOrNull() != "arm64-v8a")
            return true
        if (Looper.myLooper() == Looper.getMainLooper()) return false
        val app = context.applicationContext
        val call = calls.submit<Boolean> {
            val uri = Uri.parse("content://${app.packageName}.voice-stage-smoke")
            app.contentResolver.call(uri, "verify", stage.absolutePath, null)?.getBoolean("valid", false) == true
        }
        return try {
            call.get(180, TimeUnit.SECONDS)
        } catch (error: Exception) {
            call.cancel(true)
            if (error is InterruptedException) Thread.currentThread().interrupt()
            Log.w("VoiceStageProbe", "probe_call_failed_" + error.javaClass.simpleName)
            false
        }
    }
}

/** Native faults and watchdog expiry affect only this private process. */
class VoiceStageProbeProvider : ContentProvider() {
    private val watchdog = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "brrBoard-voice-probe-watchdog").apply { isDaemon = true }
    }
    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        fun result(ok: Boolean) = Bundle().apply { putBoolean("valid", ok) }
        if (Binder.getCallingUid() != Process.myUid() || method != "verify" || arg == null ||
            Build.SUPPORTED_ABIS.firstOrNull() != "arm64-v8a") return result(false)
        val app = context ?: return result(false)
        val deadline = watchdog.schedule({ Process.killProcess(Process.myPid()) }, 150, TimeUnit.SECONDS)
        val ok = try {
            val stage = VoiceModelInstaller.stagedForSmoke(app, arg)
            stage != null && VoiceModelSmoke.test(stage, FluidProVoiceModelManifest.pack)
        } catch (error: Throwable) {
            Log.w("VoiceStageProbe", "native_probe_failed_" + error.javaClass.simpleName)
            false
        } finally {
            deadline.cancel(false)
        }
        return result(ok)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
