// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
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
            Text(release.summary, style = MaterialTheme.typography.bodyMedium)
            Text(time, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            Text(stringResource(if (release.isPublicationTime) R.string.version_history_published_at else R.string.version_history_prepared_at),
                style = MaterialTheme.typography.labelSmall)
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "Hide changes (${release.changes.size})" else "View changes (${release.changes.size})")
            }
            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    release.changes.forEachIndexed { idx, change ->
                        ExpandableChangeItem(
                            key = "${release.version}:$idx",
                            change = change,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpandableChangeItem(key: String, change: VersionHistoryChange) {
    var open by rememberSaveable(key) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { open = !open }
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "•  ${change.title}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            Text(
                text = if (open) "▾" else "▸",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AnimatedVisibility(visible = open) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(start = 14.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = change.detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (change.howToCheck.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    ) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Text(
                                text = "How to check",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = change.howToCheck,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}
