// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.brain

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import android.util.AtomicFile
import java.io.FileNotFoundException
import java.security.KeyStore
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import org.json.JSONArray

/** Device-bound storage dedicated to explicit submissions in allowlisted personal fields. */
internal class PersonalLearningVault private constructor(context: Context) {
    data class Entry(val kind: PersonalFieldPolicy.Kind, val scope: String, val value: String, val confirmed: Boolean)

    private val file by lazy {
        check(!context.isDeviceProtectedStorage)
        AtomicFile(context.noBackupFilesDir.resolve("personal-field-vault"))
    }
    private val worker = ThreadPoolExecutor(1, 1, 30L, TimeUnit.SECONDS, ArrayBlockingQueue(8),
        ThreadPoolExecutor.DiscardPolicy()).apply { allowCoreThreadTimeOut(true) }

    private val editRevision = AtomicLong()
    fun revision(): Long = editRevision.get()
    fun enqueue(action: Runnable) = worker.execute(action)

    @Synchronized fun entries(): List<Entry> = read().filter(Entry::confirmed)

    @Synchronized fun record(kind: PersonalFieldPolicy.Kind, scope: String, value: String, revision: Long) {
        if (revision != revision() || !PersonalFieldPolicy.valid(kind, value) || !validScope(kind, scope)) return
        val previous = read()
        val match = previous.firstOrNull { it.kind == kind && it.scope == scope && it.value == value }
        val entry = Entry(kind, scope, value, match != null)
        write((listOf(entry) + previous.filterNot { it == match }).take(MAX_ENTRIES))
    }

    @Synchronized fun replace(entry: Entry, value: String): Boolean {
        if (!PersonalFieldPolicy.valid(entry.kind, value)) return false
        val previous = read()
        if (entry !in previous) return false
        val replacement = entry.copy(value = value)
        write(listOf(replacement) + previous.filterNot {
            it == entry || (it.kind == replacement.kind && it.scope == replacement.scope && it.value == value)
        })
        editRevision.incrementAndGet()
        return true
    }

    @Synchronized fun delete(entry: Entry) {
        write(read().filterNot { it == entry })
        editRevision.incrementAndGet()
    }

    @Synchronized fun wipe() {
        editRevision.incrementAndGet()
        keyStore().deleteEntry(KEY_ALIAS)
        file.delete()
    }

    private fun read(): List<Entry> {
        val ciphertext = try {
            file.openRead().use { stream ->
                val size = stream.channel.size()
                check(size in 1..MAX_BYTES.toLong())
                ByteArray(size.toInt()).also { java.io.DataInputStream(stream).readFully(it) }
            }
        } catch (error: FileNotFoundException) {
            if (file.baseFile.exists()) throw error
            return emptyList()
        }
        val key = keyStore().getKey(KEY_ALIAS, null) as? SecretKey
            ?: error("The personal vault key is unavailable")
        val decoded = BrainLearningVault.openWithKey(key, ciphertext)
        return try {
            val rows = JSONArray(decoded.toString(Charsets.UTF_8))
            check(rows.length() <= MAX_ENTRIES)
            List(rows.length()) { index ->
                val row = rows.getJSONArray(index)
                val kind = PersonalFieldPolicy.Kind.valueOf(row.getString(0))
                val scope = row.getString(1)
                val value = row.getString(2)
                check(validScope(kind, scope) && PersonalFieldPolicy.valid(kind, value))
                Entry(kind, scope, value, row.getBoolean(3))
            }
        } finally {
            decoded.fill(0)
        }
    }

    private fun write(entries: List<Entry>) {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(JSONArray().put(entry.kind.name).put(entry.scope).put(entry.value).put(entry.confirmed))
        }
        val bytes = array.toString().toByteArray(Charsets.UTF_8)
        val ciphertext = try {
            BrainLearningVault.sealWithKey(keyForWrite(), bytes)
        } finally {
            bytes.fill(0)
        }
        val stream = file.startWrite()
        try {
            stream.write(ciphertext)
            file.finishWrite(stream)
        } catch (error: Exception) {
            file.failWrite(stream)
            throw error
        }
    }

    private fun keyForWrite(): SecretKey {
        (keyStore().getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        fun generate(strongBox: Boolean): SecretKey {
            val spec = KeyGenParameterSpec.Builder(KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
            if (Build.VERSION.SDK_INT >= 28 && strongBox) spec.setIsStrongBoxBacked(true)
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
                init(spec.build())
                generateKey()
            }
        }
        if (Build.VERSION.SDK_INT < 28) return generate(false)
        return try {
            generate(true)
        } catch (_: StrongBoxUnavailableException) {
            generate(false)
        }
    }

    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun validScope(kind: PersonalFieldPolicy.Kind, scope: String): Boolean =
        if (kind == PersonalFieldPolicy.Kind.PIN) scope.length <= 255 && scope.matches(PACKAGE_NAME) else scope.isEmpty()

    companion object {
        private const val KEY_ALIAS = "brr_board_personal_fields_v1"
        private const val MAX_ENTRIES = 24
        private const val MAX_BYTES = 16 * 1024
        private val PACKAGE_NAME = Regex("[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)+")
        @Volatile private var instance: PersonalLearningVault? = null

        @JvmStatic fun get(context: Context): PersonalLearningVault =
            instance ?: synchronized(this) {
                instance ?: PersonalLearningVault(context.applicationContext).also { instance = it }
            }
    }
}
