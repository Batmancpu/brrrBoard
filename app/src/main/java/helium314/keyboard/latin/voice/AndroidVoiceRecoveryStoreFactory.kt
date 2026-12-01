// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.UserManager
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** Dedicated key and ordinary CE no-backup app storage. No plaintext fallback. */
internal object AndroidVoiceRecoveryStoreFactory {
    private const val ALIAS = "com.mangoloads.board.voice_recovery_audio_v2"
    fun clock(context: Context): VoiceRecoveryCheckpointCodec.Clock =
        VoiceRecoveryCheckpointCodec.Clock(System.currentTimeMillis(), SystemClock.elapsedRealtime(),
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1))

    private fun root(context: Context): File {
        val ce = context.applicationContext
        check(Build.VERSION.SDK_INT >= 24 && !ce.isDeviceProtectedStorage)
        check(ce.getSystemService(UserManager::class.java)?.isUserUnlocked == true)
        return File(ce.noBackupFilesDir, "voice-recovery-audio-v2")
    }

    fun scan(context: Context): List<VoiceRecoveryCheckpointStore.Recording> {
        val root = root(context)
        if (!root.isDirectory) return emptyList()
        check(context.getSystemService(KeyguardManager::class.java)?.isDeviceLocked == false)
        VoiceRecoveryCheckpointStore.pruneUnavailable(root, clock(context))
        return open(context) { true }.scan()
    }

    fun revoke(context: Context, id: java.util.UUID) =
        VoiceRecoveryCheckpointStore.revokeById(root(context), id)

    fun open(context: Context, privacyPermits: () -> Boolean): VoiceRecoveryCheckpointStore {
        require(Build.VERSION.SDK_INT >= 24)
        val ce = context.applicationContext
        check(!ce.isDeviceProtectedStorage)
        fun allowed(): Boolean = privacyPermits() &&
            ce.getSystemService(UserManager::class.java)?.isUserUnlocked == true &&
            ce.getSystemService(KeyguardManager::class.java)?.isDeviceLocked == false
        check(allowed())
        val key = key()
        check(allowed())
        return VoiceRecoveryCheckpointStore(root(ce), key, { clock(ce) }, ::allowed)
    }

    @Synchronized private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore")
        store.load(null)
        val existing = store.getKey(ALIAS, null)
        if (existing is SecretKey) return existing
        check(!store.containsAlias(ALIAS))
        val spec = KeyGenParameterSpec.Builder(ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .setUserAuthenticationRequired(false)
        if (Build.VERSION.SDK_INT >= 35) spec.setUnlockedDeviceRequired(true)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(spec.build())
        }.generateKey()
    }
}
