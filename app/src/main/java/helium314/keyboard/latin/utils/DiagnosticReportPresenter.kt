// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import helium314.keyboard.settings.SettingsDestination

/** All report actions live in the internal screen. */
internal object DiagnosticReportPresenter {
    @Suppress("UNUSED_PARAMETER")
    fun show(context: Context, scope: CoroutineScope) {
        SettingsDestination.navigateTo(SettingsDestination.Diagnostics)
    }

    internal fun requiresExport(report: String): Boolean =
        !helium314.keyboard.latin.ClipboardTextCapacity.accepts(DiagnosticExportFormat.groupCounters(report))
}
