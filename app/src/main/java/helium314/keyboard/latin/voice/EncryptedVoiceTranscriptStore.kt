// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.os.UserManager
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Worker-only, purpose-separated authenticated CE/no-backup transcript snapshots.
 * Only normal-mode entries may enter this store. Package identity is encrypted.
 * Existing audio checkpoints remain independently recoverable.
 */
internal object EncryptedVoiceTranscriptStore {
    private const val ALIAS = "com.mangoloads.board.voice_recovery_text_v1"
    private const val MAGIC = 0x42525431
    private const val MAX_BYTES = FailedVoiceRecoveryWindow.MAX_CHARS * 4
    private const val MAX_SEALED = MAX_BYTES + 2048
    private val name = Regex("draft-([0-9]+)\\.brt(?:\\.bak|\\.new)?")

    private fun root(context: Context): File {
        val ce = context.applicationContext
        check(Build.VERSION.SDK_INT >= 24 && !ce.isDeviceProtectedStorage)
        check(ce.getSystemService(UserManager::class.java)?.isUserUnlocked == true)
        return File(ce.noBackupFilesDir, "voice-recovery-text-v1")
    }
    private fun unlocked(context: Context): Boolean =
        context.getSystemService(UserManager::class.java)?.isUserUnlocked == true &&
            context.getSystemService(KeyguardManager::class.java)?.isDeviceLocked == false

    private fun ids(dir: File): Set<Long> {
        if (!dir.exists()) return emptySet()
        check(dir.isDirectory)
        return checkNotNull(dir.list()).mapNotNull {
            name.matchEntire(it)?.groupValues?.get(1)?.toLongOrNull()
        }.toSet()
    }
    private fun file(dir: File, id: Long) = AtomicFile(File(dir, "draft-$id.brt"))
    private fun key(dir: File): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val old = ks.getKey(ALIAS, null)
        if (old is SecretKey) return old
        // Do not generate a replacement key over existing ciphertext.
        check(!ks.containsAlias(ALIAS) && ids(dir).isEmpty())
        val builder = KeyGenParameterSpec.Builder(ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).setKeySize(256)
            .setUserAuthenticationRequired(false)
        if (Build.VERSION.SDK_INT >= 35) builder.setUnlockedDeviceRequired(true)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(builder.build())
        }.generateKey()
    }
    private fun aad(id: Long) = "brrBoard/voice-text/v1/$id".toByteArray(Charsets.UTF_8)
    private fun boundedWrite(out: DataOutputStream, value: String, limit: Int) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        try { require(bytes.size <= limit); out.writeInt(bytes.size); out.write(bytes) }
        finally { bytes.fill(0) }
    }
    private fun boundedRead(input: DataInputStream, limit: Int): String {
        val n = input.readInt()
        require(n in 0..limit && n <= input.available())
        val bytes = ByteArray(n)
        return try { input.readFully(bytes); bytes.toString(Charsets.UTF_8) }
        finally { bytes.fill(0) }
    }

    @Synchronized fun write(context: Context, entry: FailedVoiceRecoveryWindow.Entry,
                            permitted: () -> Boolean) {
        require(entry.privateEpoch == null && entry.session >= 0 && !entry.originPackage.isNullOrBlank())
        check(permitted() && unlocked(context))
        val dir = root(context)
        if (!dir.isDirectory) check(dir.mkdirs())
        val existing = ids(dir)
        check(entry.session in existing || existing.size < FailedVoiceRecoveryWindow.MAX_ENTRIES)
        val clock = AndroidVoiceRecoveryStoreFactory.clock(context)
        val age = clock.elapsed - entry.timestamp
        require(age in 0L until FailedVoiceRecoveryWindow.RETENTION_MS)
        val wall = clock.wall - age
        require(wall > 0 && clock.boot >= 0)
        val k = key(dir)
        val raw = ByteArrayOutputStream()
        DataOutputStream(raw).use { out ->
            out.writeInt(MAGIC); out.writeLong(entry.session); out.writeLong(wall)
            out.writeLong(entry.timestamp); out.writeInt(clock.boot); out.writeBoolean(entry.partial)
            boundedWrite(out, checkNotNull(entry.originPackage), 512)
            boundedWrite(out, entry.audioId.orEmpty(), 64)
            boundedWrite(out, entry.text, MAX_BYTES)
        }
        val plain = raw.toByteArray()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, k)
        require(cipher.iv.size == 12)
        cipher.updateAAD(aad(entry.session))
        val sealed = try { cipher.iv + cipher.doFinal(plain) } finally { plain.fill(0); raw.reset() }
        try {
            require(sealed.size <= MAX_SEALED)
            check(permitted() && unlocked(context))
            val target = file(dir, entry.session)
            val out = target.startWrite()
            try {
                out.write(sealed)
                check(permitted() && unlocked(context))
                target.finishWrite(out)
            } catch (failure: Exception) {
                target.failWrite(out)
                throw failure
            }
            // AtomicFile.finishWrite may log a rename failure on some platform
            // versions rather than throw. Check the exact bounded ciphertext.
            target.openRead().use { input ->
                check(input.channel.size() == sealed.size.toLong())
                val actual = ByteArray(sealed.size)
                try {
                    DataInputStream(input).readFully(actual)
                    check(java.security.MessageDigest.isEqual(sealed, actual))
                } finally { actual.fill(0) }
            }
        } finally { sealed.fill(0) }
    }

    @Synchronized fun scan(context: Context): List<FailedVoiceRecoveryWindow.Entry> {
        check(unlocked(context))
        val dir = root(context)
        val ids = ids(dir)
        if (ids.isEmpty()) return emptyList()
        val k = key(dir)
        val now = AndroidVoiceRecoveryStoreFactory.clock(context)
        val result = ArrayList<FailedVoiceRecoveryWindow.Entry>()
        for (id in ids.sorted().take(FailedVoiceRecoveryWindow.MAX_ENTRIES)) {
            check(unlocked(context))
            val target = file(dir, id)
            val entry = try {
                val sealed = target.openRead().use { input ->
                    val size = input.channel.size()
                    require(size in 29L..MAX_SEALED.toLong())
                    ByteArray(size.toInt()).also { DataInputStream(input).readFully(it) }
                }
                val plain = try {
                    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                    cipher.init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, sealed, 0, 12))
                    cipher.updateAAD(aad(id))
                    cipher.doFinal(sealed, 12, sealed.size - 12)
                } finally { sealed.fill(0) }
                try {
                    DataInputStream(ByteArrayInputStream(plain)).use { input ->
                        require(input.readInt() == MAGIC && input.readLong() == id)
                        val created = VoiceRecoveryCheckpointCodec.Clock(input.readLong(), input.readLong(), input.readInt())
                        val partial = input.readBoolean()
                        val pkg = boundedRead(input, 512)
                        val audio = boundedRead(input, 64).ifBlank { null }
                        val text = boundedRead(input, MAX_BYTES)
                        require(input.available() == 0 && pkg.isNotBlank() &&
                            text.isNotBlank() && text.length <= FailedVoiceRecoveryWindow.MAX_CHARS)
                        if (!VoiceRecoveryCheckpointCodec.eligible(created, now)) null
                        else FailedVoiceRecoveryWindow.Entry(id, text, partial, created.elapsed, audio, pkg)
                    }
                } finally { plain.fill(0) }
            } catch (_: javax.crypto.AEADBadTagException) { null }
              catch (_: IllegalArgumentException) { null }
              catch (_: java.io.EOFException) { null }
            if (entry == null) target.delete() else result.add(entry)
        }
        check(unlocked(context))
        return result
    }
    @Synchronized fun delete(context: Context, session: Long) {
        require(session >= 0)
        val dir = root(context)
        file(dir, session).delete()
        check(session !in ids(dir))
    }
}
