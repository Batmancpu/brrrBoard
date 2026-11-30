// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import helium314.keyboard.latin.R
import helium314.keyboard.latin.brain.PersonalFieldPolicy
import helium314.keyboard.latin.brain.PersonalLearningVault
import helium314.keyboard.settings.dialogs.SlideActionDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Composed only inside the authorized and screenshot-protected BR Brain destination. */
@Composable
internal fun PersonalVaultPanel() {
    val context = LocalContext.current
    val vault = remember(context) { PersonalLearningVault.get(context) }
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<PersonalLearningVault.Entry>?>(null) }
    var editing by remember { mutableStateOf<PersonalLearningVault.Entry?>(null) }
    var deleting by remember { mutableStateOf<PersonalLearningVault.Entry?>(null) }
    var wiping by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(true) }

    suspend fun refresh(action: () -> Unit = {}) {
        busy = true
        try {
            entries = withContext(Dispatchers.IO) {
                action()
                vault.entries()
            }
            failed = false
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            entries = null
            failed = true
        } finally {
            busy = false
        }
    }

    LaunchedEffect(vault) { refresh() }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.personal_vault_title), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.personal_vault_description), style = MaterialTheme.typography.bodySmall)
            if (failed) {
                Text(stringResource(R.string.personal_vault_unavailable), color = MaterialTheme.colorScheme.error)
            } else if (entries?.isEmpty() == true) {
                Text(stringResource(R.string.personal_vault_empty), style = MaterialTheme.typography.bodyMedium)
            }
            entries.orEmpty().forEach { entry ->
                val pin = entry.kind == PersonalFieldPolicy.Kind.PIN
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (pin) stringResource(R.string.personal_vault_saved_pin) else entry.value)
                        if (pin) Text(entry.scope, style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { editing = entry }, enabled = !busy) { Text(stringResource(R.string.personal_vault_edit)) }
                    TextButton(onClick = { deleting = entry }, enabled = !busy) { Text(stringResource(R.string.personal_vault_delete)) }
                }
            }
            TextButton(onClick = { wiping = true }, enabled = !busy) {
                Text(stringResource(R.string.personal_vault_wipe))
            }
        }
    }
    editing?.let { entry ->
        val pin = entry.kind == PersonalFieldPolicy.Kind.PIN
        var value by remember(entry) { mutableStateOf(if (pin) "" else entry.value) }
        val valid = PersonalFieldPolicy.valid(entry.kind, value)
        AlertDialog(
            onDismissRequest = { editing = null },
            properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
            title = { Text(stringResource(R.string.personal_vault_edit)) },
            text = {
                OutlinedTextField(
                    value = value,
                    onValueChange = { if (it.length <= PersonalFieldPolicy.MAX_LENGTH) value = it },
                    singleLine = true,
                    label = { Text(stringResource(if (pin) R.string.personal_vault_new_pin else R.string.personal_vault_value)) },
                    keyboardOptions = KeyboardOptions(
                        autoCorrectEnabled = false,
                        keyboardType = when (entry.kind) {
                            PersonalFieldPolicy.Kind.PIN -> KeyboardType.NumberPassword
                            PersonalFieldPolicy.Kind.EMAIL -> KeyboardType.Email
                            PersonalFieldPolicy.Kind.NAME -> KeyboardType.Text
                        }),
                    visualTransformation = if (pin) PasswordVisualTransformation() else VisualTransformation.None
                )
            },
            confirmButton = {
                TextButton(enabled = valid, onClick = {
                    editing = null
                    scope.launch { refresh { check(vault.replace(entry, value)) } }
                }) { Text(stringResource(R.string.personal_vault_save)) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(android.R.string.cancel)) } }
        )
    }
    deleting?.let { entry ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.personal_vault_delete_title)) },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    scope.launch { refresh { vault.delete(entry) } }
                }) { Text(stringResource(R.string.personal_vault_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(android.R.string.cancel)) } }
        )
    }
    if (wiping) SlideActionDialog(
        title = stringResource(R.string.personal_vault_wipe),
        explanation = stringResource(R.string.personal_vault_wipe_description),
        instruction = stringResource(R.string.personal_vault_wipe_instruction),
        onDismiss = { wiping = false },
        onConfirmed = {
            wiping = false
            scope.launch { refresh { vault.wipe() } }
        }
    )
}
