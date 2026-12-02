// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.settings.preferences.Preference
import android.widget.Toast

/** Only microphone access applies to offline voice; ordinary typing never needs it.
 * Other permissions are feature-owned, not inferred from manifest declarations.
 */
internal object NecessaryPermissionAccess {
    fun microphoneGranted(context: Context): Boolean =
        Build.VERSION.SDK_INT < 23 || ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
}

/** Activity-scoped, never saved in navigation or confused with actual Android access. */
internal class NecessaryPermissionsCoordinator(private val activity: SettingsActivity) {
    private val denialHistory by lazy {
        activity.getSharedPreferences("brr_permission_request_history_v1", Context.MODE_PRIVATE)
    }
    var microphoneGranted by mutableStateOf(NecessaryPermissionAccess.microphoneGranted(activity))
        private set
    var promptPending by mutableStateOf(false)
        private set
    private var ownSystemFlow = false
    private val request = activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // Record only denial history; never treat the callback as actual access.
        if (Build.VERSION.SDK_INT >= 23) {
            denialHistory.edit().putBoolean("mic_blocked",
                !granted && !activity.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)).apply()
        }
        refresh()
    }

    fun onStart() {
        refresh()
        if (!ownSystemFlow) promptPending = !microphoneGranted
    }
    fun onResume() {
        refresh()
        ownSystemFlow = false
    }
    private fun refresh() {
        microphoneGranted = NecessaryPermissionAccess.microphoneGranted(activity)
        if (microphoneGranted) {
            promptPending = false
            if (denialHistory.getBoolean("mic_blocked", false))
                denialHistory.edit().remove("mic_blocked").apply()
        }
    }
    fun dismissPrompt() { promptPending = false }
    fun openPermissionSettings() {
        dismissPrompt()
        ownSystemFlow = true
        try {
            activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", activity.packageName, null)))
        } catch (_: Exception) {
            ownSystemFlow = false
            Toast.makeText(activity, "Open Android app settings to manage microphone access.", Toast.LENGTH_LONG).show()
        }
    }
    fun requestMicrophone() {
        dismissPrompt()
        refresh()
        if (microphoneGranted) {
            openPermissionSettings()
            return
        }
        if (Build.VERSION.SDK_INT >= 23 && denialHistory.getBoolean("mic_blocked", false) &&
            !activity.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            openPermissionSettings()
            return
        }
        ownSystemFlow = true
        try { request.launch(Manifest.permission.RECORD_AUDIO) }
        catch (_: Exception) { ownSystemFlow = false; openPermissionSettings() }
    }
}

@Composable
internal fun MicrophonePermissionPrompt(coordinator: NecessaryPermissionsCoordinator) {
    if (!coordinator.promptPending || coordinator.microphoneGranted) return
    AlertDialog(
        onDismissRequest = coordinator::dismissPrompt,
        title = { Text("Microphone access") },
        text = {
            Text("Enable offline voice typing. Speech is processed on your device. Ordinary keyboard typing works without microphone access.",
                style = MaterialTheme.typography.bodyMedium)
        },
        confirmButton = { TextButton(onClick = coordinator::requestMicrophone) { Text("Grant permission") } },
        dismissButton = { TextButton(onClick = coordinator::dismissPrompt) { Text("Not now") } },
    )
}

@Composable
internal fun MicrophonePermissionControl() {
    val context = LocalContext.current
    val coordinator = (context.getActivity() as? SettingsActivity)?.necessaryPermissions ?: return
    Preference(
        name = "Microphone access",
        description = if (coordinator.microphoneGranted) "Granted · manage in Android settings"
            else "Not granted · required only for offline voice typing",
        onClick = coordinator::requestMicrophone,
        icon = helium314.keyboard.latin.R.drawable.ic_settings_about,
    )
}

@Composable
internal fun NecessaryPermissionsScreen(onClickBack: () -> Unit) {
    SearchSettingsScreen(onClickBack, "Necessary permissions", emptyList()) {
        MicrophonePermissionControl()
    }
}
