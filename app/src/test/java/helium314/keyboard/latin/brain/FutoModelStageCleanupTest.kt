// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.brain

import java.io.File
import java.nio.file.Files
import java.util.UUID
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FutoModelStageCleanupTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun stage(root: File): File =
        File(root, ".stage-${UUID.randomUUID()}").apply { mkdirs() }

    @Test fun removesOnlyRecognizedInterruptedStage() {
        val root = temporary.root.canonicalFile
        val stage = stage(root)
        File(stage, "honorable_sturgeon").mkdirs()
        File(stage, "honorable_sturgeon/model_fp32.pte").writeText("synthetic")
        File(stage, "scoring.json").writeText("synthetic")
        assertTrue(FutoModelStore.discardStage(root, stage))
        assertFalse(stage.exists())
    }

    @Test fun unknownFilesAndLinksPreserveTheWholeStage() {
        val root = temporary.root.canonicalFile
        val stage = stage(root)
        val known = File(stage, "scoring.json").apply { writeText("keep") }
        val unknown = File(stage, "unknown").apply { writeText("keep") }
        assertFalse(FutoModelStore.discardStage(root, stage))
        assertEquals("keep", known.readText())
        assertEquals("keep", unknown.readText())
        unknown.delete()
        val outside = File(root, "outside").apply { writeText("outside") }
        Files.createSymbolicLink(File(stage, "chosen_planarian").toPath(), outside.toPath())
        assertFalse(FutoModelStore.discardStage(root, stage))
        assertEquals("outside", outside.readText())
        assertEquals("keep", known.readText())
    }

    @Test fun rejectsUnrecognizedStageNamesAndOtherRoots() {
        val root = temporary.root.canonicalFile
        val other = File(root, "not-a-stage").apply { mkdirs() }
        assertFalse(FutoModelStore.discardStage(root, other))
        val nested = File(root, "nested").apply { mkdirs() }
        val stage = stage(nested)
        assertFalse(FutoModelStore.discardStage(root, stage))
        assertTrue(stage.exists())
    }
}
