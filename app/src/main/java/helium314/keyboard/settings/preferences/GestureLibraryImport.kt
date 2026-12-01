// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import android.content.Context
import helium314.keyboard.latin.utils.DeviceProtectedUtils
import android.net.Uri
import android.os.Build
import android.os.Process
import android.system.Os
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ChecksumCalculator
import helium314.keyboard.latin.utils.JniUtils
import helium314.keyboard.latin.utils.SwipeDiagnostics
import helium314.keyboard.latin.utils.SwipeLibraryStorage
import helium314.keyboard.latin.utils.SwipeTestSession
import helium314.keyboard.latin.utils.protectedPrefs
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipFile

private const val MAX_LIBRARY_BYTES = 8 * 1024 * 1024
private const val MAX_ARCHIVE_BYTES = 64 * 1024 * 1024
private const val GOOGLE_MODULE_BASENAME = "libjni_latinimegoogle.so"

internal fun stageGestureLibrary(context: Context, uri: Uri): File {
    SwipeDiagnostics.beginImport(context)
    SwipeDiagnostics.recordImportStage(context, "opening selected document")
    SwipeTestSession.flush()
    val appFilesDir = DeviceProtectedUtils.getFilesDir(context)
        ?: throw IOException("App data directory unavailable")
    val staged = File.createTempFile("gesture-lib-", ".tmp", appFilesDir)
    val selected = File(context.cacheDir, staged.name)
    var stagedSuccessfully = false
    try {
        val source = context.contentResolver.openInputStream(uri) ?: throw IOException("Empty selection")
        SwipeDiagnostics.recordImportStage(context, "copying selected document; limit=64MiB")
        source.use { input -> selected.outputStream().use { input.copyBounded(it, MAX_ARCHIVE_BYTES) } }
        val isZip = selected.inputStream().use { it.read() == 0x50 && it.read() == 0x4b }
        SwipeDiagnostics.recordImportStage(context, "selection copied; kind=${if (isZip) "zip" else "raw"}; bytes=${selected.length()}; process_abi=${gestureProcessAbi()}")
        if (isZip) {
            ZipFile(selected).use { zip ->
                // GApps packages vary their directory prefix and can ship more than one ABI.
                // Select an unambiguous match for the ABI of the running process.
                val matches = zip.entries().asSequence()
                    .filter { !it.isDirectory && it.name.substringAfterLast('/') == GOOGLE_MODULE_BASENAME }
                    .toList()
                SwipeDiagnostics.recordImportStage(context, "archive scan; matching library entries=${matches.size}")
                if (matches.isEmpty()) throw GestureImportException("The archive does not contain $GOOGLE_MODULE_BASENAME.")
                if (matches.size > 16) throw GestureImportException("The archive contains too many swipe libraries.")
                val entry = if (matches.size == 1) matches.single() else {
                    val compatible = matches.filter { candidate ->
                        try {
                            zip.getInputStream(candidate).use { validateElfHeader(it, gestureProcessAbi()) }
                            true
                        } catch (_: IOException) {
                            false
                        }
                    }
                    SwipeDiagnostics.recordImportStage(context, "archive ABI scan; compatible=${compatible.size}; total=${matches.size}")
                    when (compatible.size) {
                        0 -> throw GestureImportException("No swipe library matches the running ${gestureProcessAbi()} ABI.")
                        1 -> compatible.single()
                        else -> throw GestureImportException("Multiple swipe libraries match the running ABI. Import the intended .so directly.")
                    }
                }
                if (entry.size > MAX_LIBRARY_BYTES || entry.size == 0L)
                    throw GestureImportException("The swipe library is empty or exceeds 8 MiB.")
                SwipeDiagnostics.recordImportStage(context, "extracting selected archive entry; declared_bytes=${entry.size}")
                zip.getInputStream(entry).use { input ->
                    staged.outputStream().use { output ->
                        if (!staged.setReadOnly()) throw IOException("Cannot protect staged library")
                        input.copyBounded(output)
                    }
                }
            }
        } else {
            if (selected.length() > MAX_LIBRARY_BYTES) {
                throw GestureImportException("The swipe library exceeds 8 MiB.")
            }
            SwipeDiagnostics.recordImportStage(context, "staging raw native library")
            selected.inputStream().use { input ->
                staged.outputStream().use { output ->
                    if (!staged.setReadOnly()) throw IOException("Cannot protect staged library")
                    input.copyBounded(output)
                }
            }
        }
        val stagedChecksum = ChecksumCalculator.checksum(staged).orEmpty()
        SwipeDiagnostics.recordImportCandidate(context, staged, stagedChecksum)
        SwipeDiagnostics.recordImportStage(context, "validating candidate ELF and process ABI")
        validateElfLibrary(staged)
        SwipeDiagnostics.recordImportStage(context, "ELF and ABI validated; bytes=${staged.length()}; sha256=$stagedChecksum")
        stagedSuccessfully = true
        return staged
    } finally {
        selected.delete()
        if (!stagedSuccessfully) staged.delete()
    }
}

internal fun installGestureLibrary(context: Context, staged: File, checksum: String) {
    SwipeDiagnostics.recordImportStage(context, "revalidating approved candidate before install")
    SwipeTestSession.flush()
    val appFilesDir = DeviceProtectedUtils.getFilesDir(context)
        ?: throw IOException("App data directory unavailable")
    val destination = File(appFilesDir, JniUtils.JNI_LIB_IMPORT_FILE_NAME)
    val recovery = File(appFilesDir, JniUtils.JNI_LIB_IMPORT_FILE_NAME + ".recovery")
    val recoveryTemp = File(appFilesDir, JniUtils.JNI_LIB_IMPORT_FILE_NAME + ".recovery.tmp")
    validateElfLibrary(staged)
    if (checksum.isBlank() || ChecksumCalculator.checksum(staged) != checksum) throw IOException("Library checksum changed")
    val prefs = context.protectedPrefs()
    val oldChecksum = prefs.getString(Settings.PREF_LIBRARY_CHECKSUM, JniUtils.expectedDefaultChecksum())
    val previous = File(appFilesDir, JniUtils.JNI_LIB_IMPORT_FILE_NAME + ".previous")
    SwipeDiagnostics.recordImportStage(context, "checking previous transaction and active library")
    if (SwipeTestSession.isRecording()) SwipeTestSession.flush()
    // A verified re-import of the same already approved bytes only needs to
    // repair the recovery copy; it must not replace the loaded inode.
    if (oldChecksum == checksum && destination.isFile && ChecksumCalculator.checksum(destination) == checksum) {
        SwipeDiagnostics.recordImportStage(context, "identical approved library; refreshing recovery copy")
        SwipeLibraryStorage.copyVerified(destination, recovery, checksum)
        staged.delete()
        SwipeDiagnostics.recordImportSuccess(context, checksum)
        return
    }
    if (previous.exists()) throw IOException("Previous library recovery pending")
    if (destination.isFile && !oldChecksum.isNullOrBlank() &&
        ChecksumCalculator.checksum(destination) == oldChecksum) {
        SwipeDiagnostics.recordImportStage(context, "copying previous approved library")
        SwipeLibraryStorage.copyVerified(destination, previous, oldChecksum)
    }
    var destinationReplaced = false
    try {
        // Commit a durable, checksum-addressed independent recovery copy before replacing the
        // active file. Both files live in device-protected storage so it survives
        // ordinary app updates and can be used before first unlock.
        SwipeDiagnostics.recordImportStage(context, "creating durable recovery copy")
        if (SwipeTestSession.isRecording()) SwipeTestSession.flush()
        recoveryTemp.delete()
        SwipeLibraryStorage.copyVerified(staged, recovery, checksum)
        SwipeDiagnostics.recordImportStage(context, "replacing active library")
        if (SwipeTestSession.isRecording()) SwipeTestSession.flush()
        Os.rename(staged.absolutePath, destination.absolutePath)
        destinationReplaced = true
        SwipeDiagnostics.recordImportStage(context, "committing approved checksum")
        if (SwipeTestSession.isRecording()) SwipeTestSession.flush()
        if (!prefs.edit().putString(Settings.PREF_LIBRARY_CHECKSUM, checksum)
                .putString(JniUtils.PREVIOUS_LIBRARY_CHECKSUM, oldChecksum).commit())
            throw IOException("Cannot commit library checksum")
    } catch (error: Exception) {
        if (destinationReplaced && previous.isFile) {
            Os.rename(previous.absolutePath, destination.absolutePath)
            // A failed replacement must leave recovery aligned with the restored
            // selection, otherwise startup correctly rejects the stale checksum.
            runCatching {
                recoveryTemp.delete()
                SwipeLibraryStorage.copyVerified(destination, recovery, oldChecksum.orEmpty())
            }
        } else if (destinationReplaced) {
            destination.delete()
        } else {
            previous.delete()
            // The active selection was never replaced; restore its recovery copy
            // if staging the new copy had already advanced the recovery path.
            if (destination.isFile) runCatching {
                recoveryTemp.delete()
                SwipeLibraryStorage.copyVerified(destination, recovery, oldChecksum.orEmpty())
            }
        }
        prefs.edit().putString(Settings.PREF_LIBRARY_CHECKSUM, oldChecksum)
            .remove(JniUtils.PREVIOUS_LIBRARY_CHECKSUM).commit()
        recoveryTemp.delete()
        throw error
    }
    SwipeDiagnostics.recordImportSuccess(context, checksum)
    // The previous bytes survive until the next successful native load.
}

private fun validateElfLibrary(file: File) {
    file.inputStream().use { validateElfHeader(it, gestureProcessAbi()) }
}

internal class GestureImportException(message: String) : IOException(message)

internal fun gestureProcessAbi(): String = (if (Process.is64Bit()) Build.SUPPORTED_64_BIT_ABIS
    else Build.SUPPORTED_32_BIT_ABIS).firstOrNull() ?: "unknown"

internal fun validateElfHeader(input: InputStream, abi: String) {
    val header = input.readNBytesCompat(20)
    if (header.size < 20) throw GestureImportException("The file is too short to contain an ELF header.")
    if (header[0] != 0x7f.toByte() || header[1] != 0x45.toByte() || header[2] != 0x4c.toByte() ||
        header[3] != 0x46.toByte() || header[5] != 1.toByte() || header[6] != 1.toByte())
        throw GestureImportException("The file is not a little-endian ELF library.")
    val (elfClass, machine) = when (abi) {
        "arm64-v8a" -> 2 to 183
        "armeabi-v7a" -> 1 to 40
        "x86_64" -> 2 to 62
        "x86" -> 1 to 3
        else -> throw GestureImportException("Unsupported process ABI: $abi.")
    }
    fun u16(offset: Int) = (header[offset].toInt() and 255) or ((header[offset+1].toInt() and 255) shl 8)
    val actualClass = header[4].toInt()
    if (actualClass !in 1..2) throw GestureImportException("Unrecognized ELF bitness.")
    if (actualClass != elfClass) {
        throw GestureImportException("This library is ${actualClass * 32}-bit. brrBoard is running as a ${elfClass * 32}-bit process.")
    }
    if (u16(16) != 3) throw GestureImportException("The ELF file is not a shared library.")
    if (u16(18) != machine) throw GestureImportException("This library targets a different CPU. Expected $abi.")
}

private fun InputStream.readNBytesCompat(count: Int): ByteArray {
    val header = ByteArray(count)
    var offset = 0
    while (offset < count) {
        val read = read(header, offset, count - offset)
        if (read < 0) break
        offset += read
    }
    return header.copyOf(offset)
}

private fun InputStream.copyBounded(output: OutputStream, limit: Int = MAX_LIBRARY_BYTES) {
    var total = 0
    val buffer = ByteArray(8192)
    while (true) {
        val size = read(buffer)
        if (size < 0) break
        total += size
        if (total > limit) throw GestureImportException("The selection exceeds ${limit / (1024 * 1024)} MiB.")
        output.write(buffer, 0, size)
    }
    if (total == 0) throw IOException("Empty library")
}
