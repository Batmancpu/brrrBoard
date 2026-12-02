// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.R
import helium314.keyboard.settings.SearchScreen
import helium314.keyboard.settings.SettingsVisuals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun VersionHistoryScreen(onClickBack: () -> Unit) {
    val context = LocalContext.current
    var releases by remember(context) { mutableStateOf<List<VersionHistoryEntry>>(emptyList()) }
    var loaded by remember(context) { mutableStateOf(false) }
    LaunchedEffect(context) {
        releases = withContext(Dispatchers.IO) { VersionHistoryCatalog.load(context) }
        loaded = true
    }
    if (releases.isEmpty()) {
        helium314.keyboard.settings.SearchSettingsScreen(onClickBack, stringResource(R.string.version_history), emptyList(), hideTopSearchBar = true) {
            Text(if (loaded) stringResource(R.string.version_history_empty) else "Loading release history…",
                Modifier.padding(20.dp))
        }
    } else SearchScreen(
        onClickBack = onClickBack,
        title = { Text(stringResource(R.string.version_history)) },
        filteredItems = { _: String -> releases },
        itemKey = { it.version },
        hideTopSearchBar = true,
        itemContent = { release -> ReleaseCard(release) }
    )
}

@Composable
private fun ReleaseCard(release: VersionHistoryEntry) {
    val installed = release.version == BuildConfig.VERSION_NAME
    var expanded by rememberSaveable(release.version) { mutableStateOf(installed) }
    val time = remember(release) { VersionHistoryCatalog.localTime(release) }
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(SettingsVisuals.groupRadius),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (installed) Text("Installed version", color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelMedium)
            Text("v${release.version}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text(release.summary, style = MaterialTheme.typography.bodyLarge)
            Text(time, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            Text(stringResource(if (release.isPublicationTime) R.string.version_history_published_at else R.string.version_history_prepared_at),
                style = MaterialTheme.typography.labelSmall)
            TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Hide changes" else "View changes") }
            if (expanded) release.changes.forEach { change ->
                HorizontalDivider()
                Text(change.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(change.detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
