// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeDictionaryGateContractTest {
    @Test fun dictionaryGateRefreshIsNotDiscardedOnEditorChange() {
        val root = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
            .first { File(it, "src/main/java/helium314/keyboard/latin/LatinIME.java").isFile ||
                File(it, "app/src/main/java/helium314/keyboard/latin/LatinIME.java").isFile }
        val source = sequenceOf(
            File(root, "src/main/java/helium314/keyboard/latin/LatinIME.java"),
            File(root, "app/src/main/java/helium314/keyboard/latin/LatinIME.java")
        ).first { it.isFile }.readText()
        val callback = source.substringAfter("public void onUpdateMainDictionaryAvailability(")
            .substringBefore("void resetDictionaryFacilitatorIfNecessary()")
        val read = callback.indexOf("mDictionaryFacilitator.hasAtLeastOneInitializedMainDictionary()")
        val gate = callback.indexOf("PointerTracker.setMainDictionaryAvailability(currentDictionaryReady)")
        val stale = callback.indexOf("!mEditorSessionGeneration.accepts(generation)")
        assertTrue(read >= 0 && read < gate && gate < stale)
    }
}
