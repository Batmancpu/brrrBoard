// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeImportRestartContractTest {
    @Test fun importingDoesNotTerminateTheProcess() {
        val root = generateSequence(File(requireNotNull(System.getProperty("user.dir")))) { it.parentFile }
            .first { File(it, "src/main/java/helium314/keyboard/settings").isDirectory ||
                File(it, "app/src/main/java/helium314/keyboard/settings").isDirectory }
        val prefix = if (File(root, "src/main/java/helium314/keyboard/settings").isDirectory)
            "src/main/java/helium314/keyboard/settings" else "app/src/main/java/helium314/keyboard/settings"
        for (path in listOf("screens/GestureTypingScreen.kt", "preferences/LoadGestureLibPreference.kt")) {
            val source = File(root, "$prefix/$path").readText()
            val installer = source.substringAfter("fun renameToLibFileAndRestart(").substringBefore("val launcher = filePicker")
            assertFalse(path, installer.contains("Runtime.getRuntime().exit"))
            assertTrue(path, installer.contains("importedSuccessfully = true"))
        }
    }
}
