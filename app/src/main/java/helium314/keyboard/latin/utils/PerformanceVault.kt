// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.content.Context
import android.os.UserManager
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import helium314.keyboard.compat.isDeviceLocked
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Small purpose-separated CE/no-backup aggregates. Worker threads only. No plaintext fallback. */
internal class PerformanceVault(private val purpose: String, private val limit: Int) {
    private val alias = "com.mangoloads.board.performance.$purpose.v1"
    private val aad = alias.toByteArray(Charsets.UTF_8)
    fun available(c: Context): Boolean = !c.isDeviceProtectedStorage &&
        c.getSystemService(UserManager::class.java)?.isUserUnlocked == true && !isDeviceLocked(c)
    private fun file(c: Context) = AtomicFile(File(c.noBackupFilesDir, "performance-$purpose-v1.enc"))
    private fun key(create: Boolean): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(alias, null)
        if (existing is SecretKey) return existing
        check(create && existing == null)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).setRandomizedEncryptionRequired(true).build())
        }.generateKey()
    }
    fun read(c: Context): ByteArray? {
        check(available(c))
        val f = file(c)
        if (!f.baseFile.exists() && !File(f.baseFile.path + ".bak").exists()) return null
        val encrypted = f.openRead().use { input ->
            val buf = ByteArray(limit + 29)
            var n = 0
            while (n < buf.size) {
                val count = input.read(buf, n, buf.size - n)
                if (count <= 0) break
                n += count
            }
            require(n in 28..limit + 28)
            buf.copyOf(n)
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, encrypted, 0, 12))
        cipher.updateAAD(aad)
        return cipher.doFinal(encrypted, 12, encrypted.size - 12)
    }
    fun write(c: Context, plain: ByteArray) {
        require(plain.size <= limit)
        check(available(c))
        val f = file(c)
        // Existing encrypted data must never be replaced after key loss.
        val exists = f.baseFile.exists() || File(f.baseFile.path + ".bak").exists()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(!exists))
        cipher.updateAAD(aad)
        require(cipher.iv.size == 12)
        val encrypted = cipher.iv + cipher.doFinal(plain)
        check(available(c))
        val out = f.startWrite()
        try { out.write(encrypted); f.finishWrite(out) }
        catch (e: Exception) { f.failWrite(out); throw e }
    }
}
