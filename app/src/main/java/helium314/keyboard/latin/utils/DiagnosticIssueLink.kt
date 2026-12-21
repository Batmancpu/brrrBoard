// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.content.Intent
import android.net.Uri

/** Fixed public template. Report contents are never accepted as URL input. */
internal object DiagnosticIssueLink {
    @JvmStatic fun intent(): Intent {
        val uri = Uri.parse("https://github.com/Batmancpu/brrrBoard/issues/new").buildUpon()
            .appendQueryParameter("title", "brrBoard issue")
            .appendQueryParameter("body", "Expected behavior:\n\nActual behavior:\n\nSteps to reproduce:\n\nApp version:\n\nAttach or paste the diagnostic report after reviewing it.")
            .build()
        return Intent(Intent.ACTION_VIEW, uri)
    }
}
