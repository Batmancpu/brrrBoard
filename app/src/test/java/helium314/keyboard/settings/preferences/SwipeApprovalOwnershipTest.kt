// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SwipeApprovalOwnershipTest {
    @Test fun bothImportSurfacesTransferOwnershipBeforeAsyncInstall() {
        val root = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
            .first { File(it, "src/main/java/helium314/keyboard/settings").isDirectory ||
                File(it, "app/src/main/java/helium314/keyboard/settings").isDirectory }
        val prefix = if (File(root, "src/main/java/helium314/keyboard/settings").isDirectory)
            "src/main/java/helium314/keyboard/settings" else "app/src/main/java/helium314/keyboard/settings"
        for (path in listOf("screens/GestureTypingScreen.kt", "preferences/LoadGestureLibPreference.kt")) {
            val source = File(root, "$prefix/$path").readText()
            val approval = source.substringAfter("val approvedPath = tempFilePath")
            assertTrue(path, source.contains("tempFilePath?.let { path ->"))
            assertTrue(path, approval.indexOf("tempFilePath = null") in 0 until
                approval.indexOf("renameToLibFileAndRestart(tempFile"))
        }
    }
}
