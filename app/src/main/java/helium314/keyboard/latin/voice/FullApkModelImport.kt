// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipFile

/**
 * Imports only the pinned data entries from an official, positively
 * versioned APK. The selected file is never installed, executed or loaded as code.
 */
internal object FullApkModelImport {
    private const val MAX_ARCHIVE = 1_500_000_000L
    private const val MARGIN = 64L * 1024 * 1024

    @Suppress("DEPRECATION")
    private fun signatures(info: PackageInfo): Set<String> =
        if (Build.VERSION.SDK_INT >= 28)
            info.signingInfo?.apkContentsSigners?.map { java.security.MessageDigest.getInstance("SHA-256").digest(it.toByteArray())
                .joinToString("") { byte -> "%02x".format(byte.toInt() and 255) } }?.toSet().orEmpty()
        else info.signatures?.map { java.security.MessageDigest.getInstance("SHA-256").digest(it.toByteArray())
                .joinToString("") { byte -> "%02x".format(byte.toInt() and 255) } }?.toSet().orEmpty()

    @Suppress("DEPRECATION")
    private fun version(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()

    /** Remove only our interrupted private archive copies, never user files. */
    @Synchronized fun cleanup(context: Context) {
        val root = context.applicationContext.noBackupFilesDir.canonicalFile
        root.listFiles()?.filter {
            it.name.matches(Regex("model-import-[0-9]+\\.apk")) && it.isFile &&
                it.canonicalFile == File(root, it.name)
        }?.forEach { it.delete() }
    }

    @Suppress("DEPRECATION")
    @Synchronized fun restore(context: Context, uri: Uri): Boolean {
        if (uri.scheme != "content") return false
        val app = context.applicationContext
        if (app.packageName != "com.mangoloads.board") return false
        val pack = FluidProVoiceModelManifest.pack
        cleanup(app)
        val root = app.noBackupFilesDir
        val reserve = pack.assets.sumOf { it.size } + MARGIN
        if (root.usableSpace < reserve) return false
        val archive = runCatching { File.createTempFile("model-import-", ".apk", root) }.getOrNull() ?: return false
        return try {
            var count = 0L
            val stream = app.contentResolver.openInputStream(uri) ?: return false
            stream.use { input ->
                FileOutputStream(archive).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        val previous = count
                        count += n
                        require(count <= MAX_ARCHIVE)
                        if (count / (4 * 1024 * 1024) != previous / (4 * 1024 * 1024))
                            require(root.usableSpace >= reserve)
                        output.write(buffer, 0, n)
                    }
                    output.fd.sync()
                }
            }
            require(count > 0)
            val pm = app.packageManager
            val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
                else PackageManager.GET_SIGNATURES
            val installed = pm.getPackageInfo(app.packageName, flags)
            val source = pm.getPackageArchiveInfo(archive.absolutePath, flags) ?: return false
            val trusted = signatures(installed)
            require(trusted.isNotEmpty() && signatures(source) == trusted)
            // Exact pinned data hashes establish compatibility even for an older full APK.
            require(source.packageName == app.packageName && version(source) > 0)
            ArchiveSafety.validate(archive)
            ZipFile(archive).use { zip ->
                val entries = zip.entries()
                val names = HashSet<String>()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    val name = entry.name
                    require(names.size < 100_000 && names.add(name))
                    require(name.isNotEmpty() && !name.startsWith("/") && '\\' !in name && '\u0000' !in name)
                    require(name.removeSuffix("/").split('/').none { it.isEmpty() || it == "." || it == ".." })
                }
                val prefix = "assets/${pack.assetDir}/"
                val expected = pack.assets.associateBy { prefix + it.name }
                require(names.filter { it.startsWith(prefix) && !it.endsWith("/") }.toSet() == expected.keys)
                for ((name, asset) in expected) {
                    val entry = zip.getEntry(name) ?: error("Missing model")
                    require(!entry.isDirectory && entry.size == asset.size && entry.compressedSize > 0)
                    require(entry.size / entry.compressedSize <= 200)
                }
                VoiceModelInstaller.installVerifiedSource(app, pack) { asset ->
                    zip.getInputStream(zip.getEntry(prefix + asset.name) ?: error("Missing model"))
                }
            }
        } catch (_: Exception) {
            false
        } finally {
            archive.delete()
        }
    }
}
