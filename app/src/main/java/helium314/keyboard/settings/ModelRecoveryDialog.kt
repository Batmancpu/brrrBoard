// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import helium314.keyboard.latin.utils.SafeDiagnosticCopy
import helium314.keyboard.latin.utils.TransitionDiagnostics
import helium314.keyboard.latin.voice.BoardModelRecovery
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Shown only inside Settings. All clipboard and browser actions require a tap. */
internal object ModelRecoveryDialog {
    fun show(activity: SettingsActivity, scope: CoroutineScope, health: BoardModelRecovery.Health,
        recheck: () -> Unit) {
        if (activity.isFinishing || activity.isDestroyed) return
        val density = activity.resources.displayMetrics.density
        fun dp(n: Int) = (n * density + .5f).toInt()
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(12))
        }
        fun label(text: String) = TextView(activity).apply {
            this.text = text
            textSize = 16f
            setPadding(0, dp(6), 0, dp(8))
        }.also { content.addView(it) }
        fun action(text: String, click: () -> Unit) = Button(activity).apply {
            this.text = text
            minHeight = dp(48)
            setOnClickListener { click() }
        }.also { content.addView(it) }
        val ready = health.state == BoardModelRecovery.State.READY
        label(if (ready) "Offline models are ready." else health.affected.joinToString(" · "))
        val missing = health.state == BoardModelRecovery.State.MISSING
        if (missing) label("Some offline features need files. Basic typing remains available.")
        if (health.state == BoardModelRecovery.State.FAILED)
            label("The voice runtime could not start. Recheck, then try voice typing again.")
        val link = BoardModelRecovery.fullLink(activity)
        if (missing && link != null) {
            action("Get full APK") {
                runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) }
                    .onFailure { Toast.makeText(activity, "No browser available. You can copy the link.", Toast.LENGTH_LONG).show() }
            }
            action("Copy link") {
                val copied = runCatching {
                    activity.getSystemService(ClipboardManager::class.java)
                        ?.setPrimaryClip(ClipData.newPlainText("brrBoard full APK", link))
                        ?: error("Clipboard unavailable")
                }.isSuccess
                Toast.makeText(activity, if (copied) "Full APK link copied" else "Could not copy link", Toast.LENGTH_SHORT).show()
            }
            label("Open the full APK after downloading. If your installer refuses the same version, keep brrBoard installed and check for a newer full release.")
        }
        lateinit var dialog: AlertDialog
        if (missing) action("Restore from full APK") {
            dialog.dismiss()
            activity.selectFullApk()
        }
        action("Recheck") {
            dialog.dismiss()
            recheck()
        }
        action("Run offline model test") {
            val progress = AlertDialog.Builder(activity).setTitle("Offline model test")
                .setMessage("Checking synthetic input in an isolated process.")
                .setNegativeButton("Cancel", null).show()
            val cancel = helium314.keyboard.latin.voice.BoardModelSelfTest.start(activity.applicationContext) { result ->
                if (!activity.isFinishing && !activity.isDestroyed) {
                    progress.dismiss()
                    AlertDialog.Builder(activity).setTitle("Offline model test").setMessage(result)
                        .setPositiveButton(android.R.string.ok, null).show()
                }
            }
            progress.setOnDismissListener { cancel() }
        }
        val details = label("Status · ${health.state.name.lowercase()}. A failed model check can also be caused by storage or runtime availability.")
        details.visibility = android.view.View.GONE
        action("Details") {
            details.visibility = if (details.visibility == android.view.View.VISIBLE) android.view.View.GONE else android.view.View.VISIBLE
        }
        action("Copy diagnostics") {
            scope.launch {
                val report = withContext(Dispatchers.IO) {
                    runCatching { TransitionDiagnostics.reportText(activity.applicationContext) }.getOrNull()
                }
                if (report == null || activity.isFinishing || activity.isDestroyed) {
                    Toast.makeText(activity, "Diagnostic report unavailable", Toast.LENGTH_SHORT).show()
                } else if (!SafeDiagnosticCopy.copy(activity, scope, report)) {
                    Toast.makeText(activity, "Could not copy diagnostics", Toast.LENGTH_SHORT).show()
                }
            }
        }.apply { gravity = Gravity.CENTER }
        val scroll = ScrollView(activity).apply { addView(content) }
        dialog = AlertDialog.Builder(activity)
            .setTitle(if (ready) "Offline model health" else if (missing) "⚠ Some offline features need files" else "Offline model check failed")
            .setView(scroll)
            .setNegativeButton(if (ready) "Done" else "Later", null)
            .show()
    }
}
