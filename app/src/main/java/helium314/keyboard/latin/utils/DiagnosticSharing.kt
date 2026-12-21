// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID

/** Only the diagnostic cache directory is exposed to this provider. */
class DiagnosticFileProvider : FileProvider()

internal object DiagnosticSharing {
    private const val LIFETIME = 15 * 60 * 1000L
    private fun directory(context: Context) = File(context.cacheDir, "diagnostic-share")
    fun cleanup(context: Context) {
        val now = System.currentTimeMillis()
        directory(context).listFiles()?.filter {
            it.isFile && (now < it.lastModified() || now - it.lastModified() >= LIFETIME)
        }?.forEach { remove(context, it) }
    }
    private fun uri(context: Context, file: File) =
        FileProvider.getUriForFile(context, "${context.packageName}.diagnostic-share", file)
    private fun remove(context: Context, file: File) {
        runCatching { context.revokeUriPermission(uri(context, file), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        file.delete()
    }
    fun chooser(context: Context, snapshot: ReportSnapshot): Intent {
        cleanup(context)
        val dir = directory(context)
        check(dir.isDirectory || dir.mkdirs())
        val file = File(dir, "${UUID.randomUUID()}.txt")
        try {
            file.outputStream().use { it.write(snapshot.text.toByteArray(Charsets.UTF_8)); it.flush() }
            val uri = uri(context, file)
            val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            send.clipData = ClipData.newUri(context.contentResolver, "Diagnostics", uri)
            Handler(Looper.getMainLooper()).postDelayed({ remove(context.applicationContext, file) }, LIFETIME)
            return Intent.createChooser(send, "Share / Email").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: Exception) {
            remove(context, file)
            throw e
        }
    }
}
