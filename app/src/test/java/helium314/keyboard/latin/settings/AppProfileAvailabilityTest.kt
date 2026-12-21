// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.settings

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AppProfileAvailabilityTest {
    @Test
    fun directBootStorageIsUnavailableAndCannotApplyAlwaysOverride() {
        val context: Context = RuntimeEnvironment.getApplication().createDeviceProtectedStorageContext()
        assertTrue(context.isDeviceProtectedStorage)

        val profile = AppProfileStore.get(context, "test.editor")

        assertEquals(AppProfileStore.SuggestionChoice.INHERIT, profile.suggestionChoice())
        assertFalse(profile.suggestions(global = false))
        assertFalse(profile.alwaysSuggestWhenPossible)
        assertFalse(AppProfileStore.storageAvailable(context))
        assertFalse(
            AppProfileStore.save(
                context,
                "test.editor",
                AppProfileStore.Profile(
                    suggestions = true,
                    alwaysSuggestWhenPossible = true
                )
            )
        )
    }
}
