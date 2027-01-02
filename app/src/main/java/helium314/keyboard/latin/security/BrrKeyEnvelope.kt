// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.UserNotAuthenticatedException
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.security.KeyStore
import java.security.SecureRandom
import java.util.concurrent.locks.ReentrantReadWriteLock
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.concurrent.read
import kotlin.concurrent.write

/**
 * Unified hardware-wrapped Master DEK envelope for brrBoard encrypted stores.
 * Derives purpose-separated 256-bit subkeys in RAM via HKDF-SHA256 so row-level
 * operations avoid per-row Android Keystore TEE round-trips.
 *
 * VaultGestureStore remains intentionally separate and is NOT managed here.
 */
object BrrKeyEnvelope {
    private const val TAG = "BrrKeyEnvelope"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val MASTER_KEK_ALIAS = "com.mangoloads.board.master_kek_v1"
    private const val DEK_WRAP_FILE = "brr_dek_v1.wrap"
    private const val GCM_TAG_BITS = 128
    private const val GCM_IV_BYTES = 12
    private const val DEK_BYTES = 32
    private const val WRAP_MAGIC = 0x42523331 // "BR31"

    enum class Store(val info: String, val maxPlaintextBytes: Int) {
        CLIPBOARD_TEXT("brrBoard/clipboard_text/v1", 512 * 1024),
        CLIPBOARD_IMAGE("brrBoard/clipboard_image/v1", 16 * 1024 * 1024),
        BLIND_HMAC("brrBoard/blind_hmac/v1", 64 * 1024),
        SMART_SNIPPETS("brrBoard/smart_snippets/v1", 256 * 1024),
        SMART_PASTE("brrBoard/smart_paste/v1", 256 * 1024),
        ADAPTIVE_TOUCH("brrBoard/adaptive_touch/v1", 256 * 1024),
        SWIPE_CORRECTIONS("brrBoard/swipe_corrections/v1", 256 * 1024),
        EMOJI_PATTERNS("brrBoard/emoji_patterns/v1", 256 * 1024),
        USER_HISTORY("brrBoard/user_history/v1", 2 * 1024 * 1024),
        KNN_LM("brrBoard/knn_lm/v1", 2 * 1024 * 1024),
        VOICE_RECOVERY_AUDIO("brrBoard/voice_recovery_audio/v1", 16 * 1024 * 1024),
        VOICE_RECOVERY_TEXT("brrBoard/voice_recovery_text/v1", 256 * 1024),
    }

    private val lock = ReentrantReadWriteLock()
    private val random = SecureRandom()

    @Volatile
    private var epoch: Long = 0L
    private var masterDek: ByteArray? = null
    private val subkeys = HashMap<Store, ByteArray>()

    private fun wrapFile(context: Context): File =
        File(context.createDeviceProtectedStorageContext().let { context.noBackupFilesDir }, DEK_WRAP_FILE)

    private fun getOrCreateMasterKek(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(MASTER_KEK_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            MASTER_KEK_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUnlockedDeviceRequired(true)
            .build()
        gen.init(spec)
        return gen.generateKey()
    }

    /** Ensures the Master DEK is unwrapped in RAM. Returns false on transient lock/IO errors without deleting ciphertext. */
    fun ensureUnlocked(context: Context): Boolean = lock.write {
        if (masterDek != null) return@write true
        try {
            val file = File(context.noBackupFilesDir, DEK_WRAP_FILE)
            val kek = getOrCreateMasterKek()
            if (file.exists()) {
                val raw = file.readBytes()
                if (raw.size < 4 + GCM_IV_BYTES + DEK_BYTES + 16) return@write false
                val iv = raw.copyOfRange(4, 4 + GCM_IV_BYTES)
                val ct = raw.copyOfRange(4 + GCM_IV_BYTES, raw.size)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, kek, GCMParameterSpec(GCM_TAG_BITS, iv))
                val dek = cipher.doFinal(ct)
                if (dek.size != DEK_BYTES) return@write false
                masterDek = dek
                epoch++
                true
            } else {
                val dek = ByteArray(DEK_BYTES).also { random.nextBytes(it) }
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, kek)
                val iv = cipher.iv
                val ct = cipher.doFinal(dek)
                val out = ByteArray(4 + iv.size + ct.size)
                out[0] = (WRAP_MAGIC ushr 24).toByte()
                out[1] = (WRAP_MAGIC ushr 16).toByte()
                out[2] = (WRAP_MAGIC ushr 8).toByte()
                out[3] = WRAP_MAGIC.toByte()
                System.arraycopy(iv, 0, out, 4, iv.size)
                System.arraycopy(ct, 0, out, 4 + iv.size, ct.size)
                val tmp = File(file.parentFile, "$DEK_WRAP_FILE.tmp")
                FileOutputStream(tmp).use { fos ->
                    fos.write(out)
                    fos.fd.sync()
                }
                if (!tmp.renameTo(file)) {
                    tmp.delete()
                    dek.fill(0)
                    return@write false
                }
                masterDek = dek
                epoch++
                true
            }
        } catch (e: UserNotAuthenticatedException) {
            Log.w(TAG, "Device locked; deferring DEK unwrap")
            false
        } catch (t: Throwable) {
            Log.w(TAG, "Transient DEK unwrap failure: ${t.javaClass.simpleName}")
            false
        }
    }

    /** HKDF-SHA256 single-block derivation (32 bytes). */
    internal fun hkdfSha256(ikm: ByteArray, info: ByteArray, outLen: Int = 32): ByteArray {
        val zeroSalt = ByteArray(32)
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(zeroSalt, "HmacSHA256"))
        val prk = mac.doFinal(ikm)
        mac.init(SecretKeySpec(prk, "HmacSHA256"))
        mac.update(info)
        mac.update(1.toByte())
        val okm = mac.doFinal()
        return if (okm.size == outLen) okm else okm.copyOf(outLen)
    }

    private fun subkeyLocked(store: Store): ByteArray {
        val cached = subkeys[store]
        if (cached != null) return cached
        val dek = masterDek ?: error("BrrKeyEnvelope is locked")
        return hkdfSha256(dek, store.info.toByteArray(Charsets.UTF_8), 32).also {
            subkeys[store] = it
        }
    }

    fun encrypt(store: Store, plaintext: ByteArray, aad: ByteArray? = null): ByteArray? {
        if (plaintext.size > store.maxPlaintextBytes) return null
        return lock.read {
            if (masterDek == null) return@read null
            val key = SecretKeySpec(subkeyLocked(store), "AES")
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            if (aad != null && aad.isNotEmpty()) cipher.updateAAD(aad)
            val iv = cipher.iv
            val ct = cipher.doFinal(plaintext)
            ByteArray(iv.size + ct.size).apply {
                System.arraycopy(iv, 0, this, 0, iv.size)
                System.arraycopy(ct, 0, this, iv.size, ct.size)
            }
        }
    }

    fun decrypt(store: Store, payload: ByteArray, aad: ByteArray? = null): ByteArray? {
        if (payload.size < GCM_IV_BYTES + 16) return null
        return lock.read {
            if (masterDek == null) return@read null
            try {
                val key = SecretKeySpec(subkeyLocked(store), "AES")
                val iv = payload.copyOfRange(0, GCM_IV_BYTES)
                val ct = payload.copyOfRange(GCM_IV_BYTES, payload.size)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
                if (aad != null && aad.isNotEmpty()) cipher.updateAAD(aad)
                val pt = cipher.doFinal(ct)
                if (pt.size > store.maxPlaintextBytes) null else pt
            } catch (_: Throwable) {
                null
            }
        }
    }

    fun computeBlindHmac(token: ByteArray): ByteArray? = lock.read {
        if (masterDek == null) return@read null
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(subkeyLocked(Store.BLIND_HMAC), "HmacSHA256"))
        mac.doFinal(token)
    }

    /** Drains all in-flight operations under write-lock and zeroes all in-memory key material. */
    fun zeroize() = lock.write {
        epoch++
        masterDek?.fill(0)
        masterDek = null
        subkeys.values.forEach { it.fill(0) }
        subkeys.clear()
    }

    /** Shreds the wrapped DEK and Master KEK. Leaves VaultGestureStore completely untouched. */
    fun cryptoShredAll(context: Context) {
        zeroize()
        runCatching { File(context.noBackupFilesDir, DEK_WRAP_FILE).delete() }
        runCatching { File(context.noBackupFilesDir, "$DEK_WRAP_FILE.tmp").delete() }
        runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (ks.containsAlias(MASTER_KEK_ALIAS)) ks.deleteEntry(MASTER_KEK_ALIAS)
        }
    }
}
