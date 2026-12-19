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
                root.listFiles()?.filter { it.name.startsWith("gen-$generation-") && it.isDirectory }
                    ?.firstOrNull { valid(it, entries) }?.let { return@use it }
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
                    val ready = safeFile(root, "gen-$generation-" + UUID.randomUUID())
                    check(stage.renameTo(ready)) { "Cannot activate model generation" }
                    ready
                } finally {
                    // Only this invocation's private staging directory is removed.
                    if (stage.exists()) stage.deleteRecursively()
                }
            }
        }
    }
}
