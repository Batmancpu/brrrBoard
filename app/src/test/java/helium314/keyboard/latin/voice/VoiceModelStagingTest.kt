// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowStatFs

@RunWith(RobolectricTestRunner::class)
class VoiceModelStagingTest {
    private val bytes = byteArrayOf(4, 8, 15, 16, 23, 42)
    private val hash = MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it.toInt() and 255) }

    private fun withPack(id: String, test: (Context, VoiceModelPack, File, File) -> Unit) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pack = VoiceModelPack(id, "unused", listOf(VoiceModelAsset("encoder.onnx", bytes.size.toLong(), hash)))
        val dir = VoiceModelInstaller.modelDir(context, pack)
        val de = File(context.createDeviceProtectedStorageContext().noBackupFilesDir, pack.modelDir)
        val stage = File(requireNotNull(dir.parentFile), ".installing-$id")
        dir.deleteRecursively(); de.deleteRecursively(); stage.deleteRecursively()
        val parent = requireNotNull(dir.parentFile)
        // Robolectric defaults to zero available blocks. Model staging checks real free space.
        ShadowStatFs.registerStats(parent, 1_000_000, 900_000, 900_000)
        try { test(context, pack, dir, stage) }
        finally {
            ShadowStatFs.unregisterStats(parent)
            dir.deleteRecursively(); de.deleteRecursively(); stage.deleteRecursively()
        }
    }

    @Test fun truncatedAndCorruptInputsNeverActivate() = withPack("test-stage-corrupt") { context, pack, dir, stage ->
        for (bad in listOf(bytes.copyOf(2), ByteArray(bytes.size) { 1 })) {
            assertFalse(VoiceModelInstaller.installVerifiedSource(context, pack) { ByteArrayInputStream(bad) })
            assertFalse(dir.exists())
            assertFalse(stage.exists())
            assertFalse(VoiceModelInstaller.verifyInstalled(context, pack))
        }
        assertTrue(VoiceModelInstaller.installVerifiedSource(context, pack) { ByteArrayInputStream(bytes) })
        assertArrayEquals(bytes, File(dir, "encoder.onnx").readBytes())
    }

    @Test fun interruptionPreservesUnrelatedFilesAndCanResume() = withPack("test-stage-interrupt") { context, pack, dir, stage ->
        val keep = File(requireNotNull(dir.parentFile), "test-unrelated-stage")
        keep.parentFile?.mkdirs()
        keep.writeText("preserve")
        try {
            assertFalse(VoiceModelInstaller.installVerifiedSource(context, pack) { throw IOException("synthetic") })
            assertFalse(dir.exists())
            assertTrue(VoiceModelInstaller.installVerifiedSource(context, pack) { ByteArrayInputStream(bytes) })
            assertEquals("preserve", keep.readText())
        } finally { keep.delete() }
    }

    @Test fun competingWriterCannotChangeStaging() = withPack("test-stage-lock") { context, pack, dir, _ ->
        val parent = requireNotNull(dir.parentFile)
        parent.mkdirs()
        java.io.RandomAccessFile(File(parent, ".writer.lock"), "rw").channel.use { channel ->
            channel.lock().use {
                var opened = false
                assertFalse(VoiceModelInstaller.installVerifiedSource(context, pack) {
                    opened = true
                    ByteArrayInputStream(bytes)
                })
                assertFalse(opened)
                assertFalse(dir.exists())
            }
        }
        assertTrue(VoiceModelInstaller.installVerifiedSource(context, pack) { ByteArrayInputStream(bytes) })
        assertArrayEquals(bytes, File(dir, "encoder.onnx").readBytes())
    }

    @Test fun unknownStagingContentsAreNeverDeleted() = withPack("test-stage-unknown") { context, pack, dir, stage ->
        stage.mkdirs()
        val unknown = File(stage, "unrecognized")
        unknown.writeText("preserve")
        assertFalse(VoiceModelInstaller.installVerifiedSource(context, pack) { ByteArrayInputStream(bytes) })
        assertFalse(dir.exists())
        assertEquals("preserve", unknown.readText())
    }

    @Test fun failedNativeProbePreservesPriorData() = withPack("test-stage-probe") { context, pack, dir, stage ->
        dir.mkdirs()
        val prior = File(dir, "unrecognized").apply { writeText("preserve") }
        val rejected = VoiceModelInstaller.installVerifiedSource(context, pack, stageProbe = { staged ->
            assertTrue(File(staged, "encoder.onnx").isFile)
            assertFalse(File(staged, ".verified-${pack.id}").exists())
            false
        }) { ByteArrayInputStream(bytes) }
        assertFalse(rejected)
        assertEquals("preserve", prior.readText())
        assertFalse(stage.exists())
    }

    @Test fun successfulProbePrecedesActivation() = withPack("test-stage-probe-ok") { context, pack, dir, _ ->
        var probed = false
        assertTrue(VoiceModelInstaller.installVerifiedSource(context, pack, stageProbe = { staged ->
            probed = true
            assertFalse(dir.exists())
            assertArrayEquals(bytes, File(staged, "encoder.onnx").readBytes())
            true
        }) { ByteArrayInputStream(bytes) })
        assertTrue(probed)
        assertTrue(dir.isDirectory)
    }
}
