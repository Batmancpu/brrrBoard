// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.brain

import android.content.Context
import android.os.Build
import android.os.UserManager
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID

/** Immutable, verified model generations. Only signed APK data is copied here. */
internal object FutoModelStore {
    private const val MANIFEST = "offline-futo-manifest.json"
    private const val ASSETS = "futo-swipe"
    private val expected = setOf(
        "honorable_sturgeon/model_fp32.pte", "honorable_sturgeon/metadata.json",
        "magic_macaw/model_fp32.pte", "magic_macaw/metadata.json",
        "chosen_planarian/context_lm.pte", "chosen_planarian/metadata.json",
        "chosen_planarian/vocab.txt", "scoring.json"
    )
    private data class Entry(val path: String, val length: Long, val sha256: String)
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it.toInt() and 255) }
    private fun digest(bytes: ByteArray) = hex(MessageDigest.getInstance("SHA-256").digest(bytes))

    private fun manifest(context: Context): Pair<String, List<Entry>> {
        val bytes = context.assets.open(MANIFEST).use { it.readBytes() }
        val json = JSONObject(String(bytes, Charsets.UTF_8))
        require(json.getInt("schema") == 1 && json.getString("contract") == "futo-swipe-jni-v1")
        val array = json.getJSONArray("files")
        val entries = (0 until array.length()).map {
            val item = array.getJSONObject(it)
            Entry(item.getString("path"), item.getLong("length"), item.getString("sha256"))
        }
        require(entries.size == expected.size && entries.map { it.path }.toSet() == expected)
        require(entries.all { it.length in 1..64_000_000L && it.sha256.matches(Regex("[0-9a-f]{64}")) })
        return digest(bytes) to entries
    }

    private fun safeFile(root: File, path: String): File {
        val file = File(root, path).absoluteFile
        if (file.canonicalFile != file) throw IOException("Unsafe model path")
        return file
    }

    private fun valid(root: File, entries: List<Entry>): Boolean = try {
        entries.all { entry ->
            val file = safeFile(root, entry.path)
            if (!file.isFile || file.length() != entry.length) false else {
                val hash = MessageDigest.getInstance("SHA-256")
                file.inputStream().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        hash.update(buffer, 0, n)
                    }
                }
                hex(hash.digest()) == entry.sha256
            }
        }
    } catch (_: IOException) { false }

    private val stageName = Regex("""\.stage-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}""")
    private val generationName = Regex("""gen-[0-9a-f]{64}-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}""")
    private val smoked = mutableSetOf<String>()
    private val expectedDirectories = expected.flatMap { path ->
        val parts = path.split('/')
        (1 until parts.size).map { parts.take(it).joinToString("/") }
    }.toSet()

    /** Called under the writer lock. Validate the entire tree before deleting
     * anything. Unknown entries and symbolic links are preserved for review. */
    internal fun discardStage(root: File, stage: File): Boolean {
        return try {
            val canonicalRoot = root.canonicalFile
            check(stage.parentFile?.absoluteFile == canonicalRoot && stageName.matches(stage.name))
            check(stage.canonicalFile == stage.absoluteFile)
            if (!stage.exists()) return true
            check(stage.isDirectory)
            val files = mutableListOf<File>()
            val directories = mutableListOf<File>()
            fun inspect(dir: File, prefix: String) {
                val children = dir.listFiles() ?: throw IOException("Cannot inspect staging")
                for (child in children) {
                    check(child.canonicalFile == child.absoluteFile)
                    val relative = if (prefix.isEmpty()) child.name else "$prefix/${child.name}"
                    when {
                        relative in expected && child.isFile -> files.add(child)
                        relative in expectedDirectories && child.isDirectory -> {
                            inspect(child, relative)
                            directories.add(child)
                        }
                        else -> throw IOException("Unknown staging entry")
                    }
                }
            }
            inspect(stage, "")
            files.all { it.delete() } && directories.all { it.delete() } && stage.delete()
        } catch (_: Exception) { false }
    }

    /** Resolve only an app-owned model directory for the isolated native probe. */
    internal fun modelForSmoke(context: Context, name: String): File? = try {
        val app = context.applicationContext
        check(Build.VERSION.SDK_INT < 24 ||
            (app.getSystemService(UserManager::class.java)?.isUserUnlocked == true && !app.isDeviceProtectedStorage))
        check(stageName.matches(name) || generationName.matches(name))
        val root = File(app.noBackupFilesDir.canonicalFile, "futo-model-generations").absoluteFile
        val stage = safeFile(root, name)
        stage.takeIf { root.canonicalFile == root && it.isDirectory }
    } catch (_: Exception) { null }

    /** Call on the model preparation worker. A process lock serializes staging. */
    @Synchronized fun prepare(context: Context): File {
        val ce = if (Build.VERSION.SDK_INT >= 24) {
            check(context.getSystemService(UserManager::class.java)?.isUserUnlocked == true) { "Storage locked" }
            context.applicationContext.also { check(!it.isDeviceProtectedStorage) { "Credential storage unavailable" } }
        } else context
        val (generation, entries) = manifest(context)
        val root = File(ce.noBackupFilesDir.canonicalFile, "futo-model-generations").absoluteFile
        check(root.canonicalFile == root && (root.isDirectory || root.mkdirs())) { "Model storage unavailable" }
        val lockFile = safeFile(root, "writer.lock")
        return java.io.RandomAccessFile(lockFile, "rw").channel.use { channel ->
            channel.lock().use {
                // A process may have died before its finally block. Only remove
                // recognized staging trees while holding the same writer lock.
                root.listFiles()?.filter { stageName.matches(it.name) }
                    ?.forEach { discardStage(root, it) }
                root.listFiles()?.filter { it.name.startsWith("gen-$generation-") && it.isDirectory }
                    ?.firstOrNull { existing ->
                        valid(existing, entries) && (existing.name in smoked ||
                            FutoStageSmoke.verify(ce, existing.name).also { if (it) smoked.add(existing.name) })
                    }?.let { return@use it }
                val required = entries.sumOf { it.length } + 16L * 1024 * 1024
                check(root.usableSpace >= required) { "Insufficient model storage" }
                val stage = safeFile(root, ".stage-" + UUID.randomUUID())
                check(stage.mkdir()) { "Cannot stage models" }
                try {
                    for (entry in entries) {
                        val target = safeFile(stage, entry.path)
                        val parent = target.parentFile ?: throw IOException("Missing model directory")
                        check(parent.isDirectory || parent.mkdirs())
                        val hash = MessageDigest.getInstance("SHA-256")
                        var count = 0L
                        context.assets.open("$ASSETS/${entry.path}").use { input ->
                            FileOutputStream(target).use { output ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    val n = input.read(buffer)
                                    if (n < 0) break
                                    count += n
                                    check(count <= entry.length) { "Model length exceeded" }
                                    hash.update(buffer, 0, n)
                                    output.write(buffer, 0, n)
                                }
                                output.fd.sync()
                            }
                        }
                        check(count == entry.length && hex(hash.digest()) == entry.sha256) { "Model verification failed" }
                    }
                    check(valid(stage, entries)) { "Staged model verification failed" }
                    // Native code runs in a private process. A crash or timeout
                    // leaves the previous generation untouched.
                    check(FutoStageSmoke.verify(ce, stage.name)) { "Staged model smoke test failed" }
                    val ready = safeFile(root, "gen-$generation-" + UUID.randomUUID())
                    check(stage.renameTo(ready)) { "Cannot activate model generation" }
                    smoked.add(ready.name)
                    ready
                } finally {
                    if (stage.exists()) discardStage(root, stage)
                }
            }
        }
    }
}
