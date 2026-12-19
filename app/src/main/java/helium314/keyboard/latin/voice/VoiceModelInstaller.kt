// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import android.content.Context
import android.os.Build
import android.os.StatFs
import android.os.UserManager
import android.util.AtomicFile
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Optionally copies pinned bootstrap APK model assets into private no-backup storage.
 * Subsequent updates use the same verified copy without bundling weights again.
 * Never downloads a model, opens a socket or writes microphone audio.
 * Call from a background worker only.
 */
internal object VoiceModelInstaller {
    enum class InstallState { NOT_INSTALLED, INSTALLING, READY, FAILED }
    data class Progress(val state: InstallState, val percent: Int)

    @Volatile var installState = InstallState.NOT_INSTALLED
        private set
    @Volatile var installPercent = 0
        private set
    private val progressByModel = ConcurrentHashMap<String, Progress>()
    private val invalidPacks = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val verifiedDirectories = ConcurrentHashMap<String, File>()

    fun modelDir(context: Context): File = modelDir(context, FluidProVoiceModelManifest.pack)
    fun modelDir(context: Context, pack: VoiceModelPack): File {
        verifiedDirectories[pack.id]?.let { if (isInstalledAt(it, pack)) return it }
        val directories = modelDirectories(context, pack)
        return directories.firstOrNull { isInstalledAt(it, pack) } ?: directories.last()
    }

    fun isInstalled(context: Context): Boolean = isInstalled(context, FluidProVoiceModelManifest.pack)

    fun isInstalled(context: Context, pack: VoiceModelPack): Boolean {
        val directory = verifiedDirectories[pack.id] ?: return false
        return pack.id !in invalidPacks && isInstalledAt(directory, pack)
    }

    /** Full verification runs on the provisioning worker, never on a key press. */
    @Synchronized fun verifyInstalled(context: Context, pack: VoiceModelPack): Boolean {
        val directory = modelDirectories(context, pack).firstOrNull { dir ->
            isInstalledAt(dir, pack) && pack.assets.all { asset ->
                runCatching {
                    val file = File(dir, asset.name)
                    if (file.canonicalFile != file.absoluteFile) return@runCatching false
                    val hash = MessageDigest.getInstance("SHA-256")
                    file.inputStream().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            hash.update(buffer, 0, n)
                        }
                    }
                    hex(hash.digest()) == asset.sha256
                }.getOrDefault(false)
            }
        }
        if (directory != null) {
            verifiedDirectories[pack.id] = directory
            invalidPacks.remove(pack.id)
        } else {
            verifiedDirectories.remove(pack.id)
            invalidPacks.add(pack.id)
        }
        return directory != null
    }

    private fun isInstalledAt(dir: File, pack: VoiceModelPack): Boolean {
        if (!File(dir, ".verified-${pack.id}").isFile) return false
        return pack.assets.all { asset -> File(dir, asset.name).length() == asset.size }
    }

    private fun modelDirectories(context: Context, pack: VoiceModelPack): List<File> {
        // v1.0.255 changed the app's default storage from device-protected to
        // credential-protected. Keep finding valid packs in either location;
        // never copy 600+ MiB simply to change directories during an update.
        val deviceContext = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N)
            context.createDeviceProtectedStorageContext() else context
        val directories = mutableListOf(File(deviceContext.noBackupFilesDir, pack.modelDir))
        val userManager = context.getSystemService(UserManager::class.java)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N || userManager?.isUserUnlocked == true) {
            // Android's public SDK has no createCredentialProtectedStorageContext().
            // The manifest's application context is now CE. Refuse any DE alias.
            val credential = context.applicationContext ?: context
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N || !credential.isDeviceProtectedStorage)
                directories += File(credential.noBackupFilesDir, pack.modelDir)
        }
        return directories.distinctBy { it.absolutePath }
    }

    /** Called only after actual native replacement recognition and verified delivery; preserve the legacy
     * pack when replacement verification fails or credential storage is locked. */
    @Synchronized
    internal fun retireLegacyAfterReplacement(context: Context,
        replacement: VoiceModelPack = FluidProVoiceModelManifest.pack,
        legacy: VoiceModelPack = UltraVoiceModelManifest.pack): Boolean {
        if (replacement.id == legacy.id || !isInstalled(context,replacement)) return false
        val user = context.getSystemService(UserManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && user?.isUserUnlocked != true) return false
        return runCatching {
            val app = context.applicationContext ?: context
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && app.isDeviceProtectedStorage) return false
            var complete = true
            for (dir in modelDirectories(context,legacy)) {
                val parent = requireNotNull(dir.parentFile)
                for (target in listOf(dir, File(parent, ".installing-${legacy.id}"))) {
                    check(target.canonicalFile == File(parent.canonicalFile,target.name))
                    if (target.exists()) {
                        if (!target.isDirectory) { complete = false; continue }
                        // Delete only pinned model assets and the verified marker.
                        // An unrecognized file or nested directory is never traversed.
                        for (name in legacy.assets.map { it.name } + ".verified-${legacy.id}") {
                            val file = File(target,name)
                            if (file.exists() && (!file.isFile || !file.delete())) complete = false
                        }
                        if (!target.delete()) complete = false
                    }
                }
            }
            complete
        }.getOrDefault(false)
    }

    private const val DELIVERY_MARKER = ".delivery-verified-v1"

    /** Persist only a content-free migration receipt after the settled native result. */
    @Synchronized
    internal fun confirmFluidDeliveryAndRetire(context: Context): Boolean {
        val pack = FluidProVoiceModelManifest.pack
        if (!isInstalled(context, pack)) return false
        val receipt = AtomicFile(File(modelDir(context, pack), DELIVERY_MARKER))
        val saved = runCatching {
            val stream = receipt.startWrite()
            try {
                stream.write("verified delivery v1\n".toByteArray(Charsets.UTF_8))
                receipt.finishWrite(stream)
            } catch (error: Exception) {
                receipt.failWrite(stream)
                throw error
            }
        }.isSuccess
        return saved && retireObsoleteAsrPacks(context)
    }

    /** After process death resume only previously authorized, verified private ASR cleanup. */
    @Synchronized
    internal fun resumeVerifiedRetirement(context: Context): Boolean {
        val pack = FluidProVoiceModelManifest.pack
        if (!isInstalled(context, pack)) return false
        val receipt = File(modelDir(context, pack), DELIVERY_MARKER)
        val confirmed = runCatching {
            receipt.isFile && receipt.length() <= 64 && receipt.readText() == "verified delivery v1\n"
        }.getOrDefault(false)
        return confirmed && retireObsoleteAsrPacks(context)
    }

    /** Only known ASR packs and known staging files; never touch other model families or user data. */
    @Synchronized
    private fun retireObsoleteAsrPacks(context: Context): Boolean {
        val replacement = FluidProVoiceModelManifest.pack
        if (!isInstalled(context, replacement)) return false
        val outcomes = FluidProVoiceModelManifest.retiredPacks.map { old ->
            retireLegacyAfterReplacement(context, replacement, old)
        }
        return outcomes.all { it }
    }

    /** The installer owns these exact names. Refuse to remove unknown files or follow links. */
    private fun clearStagedPack(dir: File, pack: VoiceModelPack): Boolean {
        if (!dir.exists()) return true
        return runCatching {
            val parent = requireNotNull(dir.parentFile)
            check(dir.isDirectory && dir.canonicalFile == File(parent.canonicalFile, dir.name))
            val allowed = (pack.assets.map { it.name } + listOf(".verified-${pack.id}", DELIVERY_MARKER,
                "$DELIVERY_MARKER.bak", "$DELIVERY_MARKER.new")).toSet()
            val children = requireNotNull(dir.listFiles())
            check(children.all { child -> child.name in allowed && child.isFile &&
                child.canonicalFile == File(dir.canonicalFile, child.name) })
            children.all { it.delete() } && dir.delete()
        }.getOrDefault(false)
    }

    fun hasBundled(context: Context, pack: VoiceModelPack): Boolean {
        if (pack.assets.isEmpty()) return false
        return runCatching {
            val names = context.applicationContext.assets.list(pack.assetDir)?.toSet().orEmpty()
            pack.assets.all { it.name in names }
        }.getOrDefault(false)
    }

    @Synchronized
    fun installBundledIfPresent(context: Context): Boolean = installBundledIfPresent(context, FluidProVoiceModelManifest.pack)

    /** Installs model assets only when this app update explicitly contains them. */
    @Synchronized
    fun installBundledIfPresent(context: Context, pack: VoiceModelPack): Boolean {
        if (isInstalled(context, pack)) {
            setProgress(pack, InstallState.READY, 100)
            return true
        }
        val appContext = context.applicationContext
        // Normal lightweight updates intentionally omit these assets. A verified
        // model copied by an earlier release was already returned above.
        if (!hasBundled(appContext, pack)) {
            setProgress(pack, InstallState.NOT_INSTALLED, 0)
            return false
        }

        return installVerifiedSource(context, pack) { asset ->
            appContext.assets.open("${pack.assetDir}/${asset.name}")
        }
    }

    /** Resolve only the pinned pack's exact app-owned staging directory. */
    internal fun stagedForSmoke(context: Context, path: String): File? = try {
        val pack = FluidProVoiceModelManifest.pack
        modelDirectories(context, pack).mapNotNull { it.parentFile }.distinct()
            .map { File(it, ".installing-${pack.id}").absoluteFile }
            .firstOrNull { stage ->
                stage.path == path && stage.canonicalFile == stage && stage.isDirectory &&
                    pack.assets.all { asset ->
                        val file = File(stage, asset.name)
                        file.canonicalFile == file.absoluteFile && file.isFile && file.length() == asset.size
                    }
            }
    } catch (_: Exception) { null }

    /** Sources are never trusted by name alone. Every byte is checked against the in-app manifest. */
    @Synchronized
    internal fun installVerifiedSource(context: Context, pack: VoiceModelPack,
        stageProbe: (File) -> Boolean = { VoiceStageProbe.verify(context, pack, it) },
        open: (VoiceModelAsset) -> InputStream): Boolean {
        val destination = modelDir(context, pack)
        val parent = destination.parentFile ?: return false
        if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) return false
        // A JVM monitor only protects this process. Keep the lock file stable
        // and serialize staging and activation with every process using this store.
        return try {
            val lockFile = File(parent.canonicalFile, ".writer.lock")
            check(lockFile.canonicalFile == lockFile.absoluteFile)
            java.io.RandomAccessFile(lockFile, "rw").channel.use { channel ->
                channel.lock().use { installVerifiedSourceLocked(context, pack, destination, stageProbe, open) }
            }
        } catch (_: Exception) {
            setProgress(pack, InstallState.FAILED, 0)
            false
        }
    }

    private fun installVerifiedSourceLocked(context: Context, pack: VoiceModelPack,
        destination: File, stageProbe: (File) -> Boolean, open: (VoiceModelAsset) -> InputStream): Boolean {
        if (verifyInstalled(context, pack)) {
            setProgress(pack, InstallState.READY, 100)
            return true
        }
        setProgress(pack, InstallState.INSTALLING, 0)

        val parent = requireNotNull(destination.parentFile)
        if (!parent.exists() && !parent.mkdirs()) {
            setProgress(pack, InstallState.FAILED, 0)
            return false
        }
        val stage = File(parent, ".installing-${pack.id}")
        if (!clearStagedPack(stage, pack)) {
            setProgress(pack, InstallState.FAILED, 0)
            return false
        }
        // Keep room for the complete staged model plus filesystem/metadata overhead.
        // The verified prior pack remains untouched if the device is short on space.
        val totalBytes = pack.assets.sumOf { it.size }
        val requiredBytes = totalBytes + 64L * 1024L * 1024L
        val availableBytes = runCatching { StatFs(parent.absolutePath).availableBytes }.getOrDefault(0L)
        if (availableBytes < requiredBytes) {
            setProgress(pack, InstallState.FAILED, 0)
            return false
        }
        if (!stage.mkdirs()) {
            setProgress(pack, InstallState.FAILED, 0)
            return false
        }
        try {
            var completedBytes = 0L
            for (asset in pack.assets) {
                val file = File(stage, asset.name)
                open(asset).use { input ->
                    FileOutputStream(file).use { output ->
                        val digest = MessageDigest.getInstance("SHA-256")
                        val transferred = copyAndDigest(input, output, digest, asset.size) { currentBytes ->
                            setProgress(pack, InstallState.INSTALLING,
                                (((completedBytes + currentBytes) * 100L) / totalBytes).toInt().coerceIn(0, 99))
                        }
                        require(transferred == asset.size) { "Offline voice model has an unexpected size" }
                        require(hex(digest.digest()) == asset.sha256) { "Offline voice model hash mismatch" }
                        output.fd.sync()
                    }
                }
                completedBytes += asset.size
            }
            require(stageProbe(stage)) { "Staged voice model smoke test failed" }
            File(stage, ".verified-${pack.id}").writeText("verified v1\n")
            require(clearStagedPack(destination, pack)) { "Unknown or inaccessible model files; preserving them" }
            require(stage.renameTo(destination)) { "Could not activate the offline voice model" }
            invalidPacks.remove(pack.id)
            val ready = verifyInstalled(context, pack)
            setProgress(pack, if (ready) InstallState.READY else InstallState.FAILED, if (ready) 100 else 0)
            return ready
        } catch (_: Exception) {
            clearStagedPack(stage, pack)
            setProgress(pack, InstallState.FAILED, 0)
            return false
        }
    }

    fun progress(pack: VoiceModelPack): Progress = progressByModel[pack.id]
        ?: if (pack.id == FluidProVoiceModelManifest.ID) Progress(installState, installPercent)
        else Progress(InstallState.NOT_INSTALLED, 0)

    private fun setProgress(pack: VoiceModelPack, state: InstallState, percent: Int) {
        val safePercent = percent.coerceIn(0, 100)
        progressByModel[pack.id] = Progress(state, safePercent)
        BoardModelRecovery.progress(safePercent)
        if (pack.id == FluidProVoiceModelManifest.ID) {
            installState = state
            installPercent = safePercent
        }
    }

    private fun copyAndDigest(input: InputStream, output: FileOutputStream,
        digest: MessageDigest, limit: Long, progress: (Long) -> Unit): Long {
        val buffer = ByteArray(32 * 1024)
        var bytes = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (count == 0) continue
            require(bytes + count <= limit) { "Model length exceeded" }
            digest.update(buffer, 0, count)
            output.write(buffer, 0, count)
            bytes += count
            if ((bytes / (1024L * 1024L)) != ((bytes - count) / (1024L * 1024L))) {
                progress(bytes)
            }
        }
        buffer.fill(0)
        return bytes
    }

    private fun hex(bytes: ByteArray): String = buildString(bytes.size * 2) {
        for (b in bytes) append("%02x".format(b.toInt() and 0xff))
    }
}
