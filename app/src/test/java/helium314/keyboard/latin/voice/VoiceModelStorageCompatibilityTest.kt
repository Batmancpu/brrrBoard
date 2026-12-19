// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFalse
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class VoiceModelStorageCompatibilityTest {
    private val bytes = byteArrayOf(1, 2, 3, 4)
    private val hash = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it.toInt() and 255) }

    @Test
    fun verifiedModelInCredentialStorageRemainsDiscoverableAfterStorageDefaultChanges() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pack = VoiceModelPack(
            id = "test-pack-ce-fallback",
            assetDir = "unused",
            assets = listOf(VoiceModelAsset("encoder.onnx", 4L, hash)),
        )
        val credentialDir = File(context.noBackupFilesDir, pack.modelDir)
        val deviceDir = File(context.createDeviceProtectedStorageContext().noBackupFilesDir, pack.modelDir)
        credentialDir.deleteRecursively()
        deviceDir.deleteRecursively()
        credentialDir.mkdirs()
        File(credentialDir, ".verified-${pack.id}").writeText("verified v1\n")
        File(credentialDir, "encoder.onnx").writeBytes(byteArrayOf(1, 2, 3, 4))

        try {
            assertFalse(VoiceModelInstaller.isInstalled(context, pack))
            assertTrue(VoiceModelInstaller.verifyInstalled(context, pack))
            assertTrue(VoiceModelInstaller.isInstalled(context, pack))
            assertEquals(credentialDir.absolutePath,
                VoiceModelInstaller.modelDir(context, pack).absolutePath)
        } finally {
            credentialDir.deleteRecursively()
            deviceDir.deleteRecursively()
        }
    }

    @Test fun sameLengthCorruptionCannotBecomeVerified() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pack = VoiceModelPack("test-corrupt", "unused", listOf(VoiceModelAsset("encoder.onnx", 4L, hash)))
        val dir = File(context.noBackupFilesDir, pack.modelDir)
        try {
            dir.mkdirs()
            File(dir, ".verified-${pack.id}").writeText("verified v1")
            File(dir, "encoder.onnx").writeBytes(bytes)
            assertTrue(VoiceModelInstaller.verifyInstalled(context, pack))
            File(dir, "encoder.onnx").writeBytes(byteArrayOf(4, 3, 2, 1))
            assertFalse(VoiceModelInstaller.verifyInstalled(context, pack))
            assertFalse(VoiceModelInstaller.isInstalled(context, pack))
        } finally { dir.deleteRecursively() }
    }

    @Test fun fluidProManifestPinsExactSizeAndUniqueMigrationId() {
        val pack = FluidProVoiceModelManifest.pack
        assertEquals(727_877_572L, pack.assets.sumOf { it.size })
        assertEquals(4, pack.assets.size)
        assertTrue(pack.assets.all { it.sha256.matches(Regex("[0-9a-f]{64}")) })
        assertTrue(FluidProVoiceModelManifest.retiredPacks.none { it.id == pack.id })
        assertEquals(2, FluidProVoiceModelManifest.retiredPacks.size)
    }

    @Test fun retireLegacyRequiresReplacement() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val legacy = VoiceModelPack("test-legacy-retire","unused",listOf(VoiceModelAsset("encoder.onnx",4L,hash)))
        val ultra = VoiceModelPack("test-ultra-retire","unused",listOf(VoiceModelAsset("encoder.onnx",4L,hash)))
        val oldDirs = listOf(File(context.applicationContext.noBackupFilesDir,legacy.modelDir),
            File(context.createDeviceProtectedStorageContext().noBackupFilesDir,legacy.modelDir)).distinct()
        val replacement = File(context.applicationContext.noBackupFilesDir,ultra.modelDir)
        val unrelated = File(context.applicationContext.noBackupFilesDir,"test-unrelated-keep")
        unrelated.writeText("must survive")
        assertFalse(context.applicationContext.isDeviceProtectedStorage)
        fun stage(dir: File,pack: VoiceModelPack) {
            dir.mkdirs()
            File(dir,".verified-${pack.id}").writeText("verified v1")
            File(dir,"encoder.onnx").writeBytes(byteArrayOf(1,2,3,4))
        }
        try {
            oldDirs.forEach { stage(it,legacy) }
            assertFalse(VoiceModelInstaller.retireLegacyAfterReplacement(context,ultra,legacy))
            assertTrue(oldDirs.all { it.exists() })
            stage(replacement,ultra)
            assertTrue(VoiceModelInstaller.verifyInstalled(context,ultra))
            assertTrue(VoiceModelInstaller.retireLegacyAfterReplacement(context,ultra,legacy))
            assertTrue(oldDirs.none { it.exists() })
            assertTrue(VoiceModelInstaller.isInstalled(context,ultra))
            assertEquals("must survive", unrelated.readText())
        } finally { oldDirs.forEach { it.deleteRecursively() }; replacement.deleteRecursively(); unrelated.delete() }
    }

}
