package com.vythera.vyxelapps.expressive.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vythera.vyxelapps.expressive.data.offline.OfflineCatalog
import com.vythera.vyxelapps.expressive.ui.StoreViewModel
import com.vythera.vyxelapps.expressive.ui.formatRelativeTime
import com.vythera.vyxelapps.expressive.ui.formatSize
import com.vythera.vyxelapps.i18n.t

/** Storage ceilings offered for the offline copy, in megabytes. */
private val LIMITS = listOf(25, 50, 100, 250)

/**
 * One line for the collapsed settings header: what is saved and when.
 *
 * Shared by both shells so the header reads the same wherever it is.
 */
@Composable
fun offlineCatalogSummary(stats: OfflineCatalog.Stats?, enabled: Boolean): String = when {
    !enabled -> t("Off — browsing and search need a connection")
    stats == null || stats.apps == 0 -> t("Nothing saved yet")
    else -> t("{apps} apps · {size} · synced {when}")
        .replace("{apps}", "%,d".format(stats.apps))
        .replace("{size}", formatSize(stats.bytes))
        .replace(
            "{when}",
            if (stats.lastSync > 0) formatRelativeTime(stats.lastSync) else t("partly"),
        )
}

/**
 * The offline catalogue's controls, drawn in whichever shell hosts them.
 *
 * Colours come from `MaterialTheme`, which both shells populate, so there is one
 * copy of this logic rather than one per shell drifting apart.
 */
@Composable
fun OfflineCatalogPanel(viewModel: StoreViewModel, modifier: Modifier = Modifier) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val stats by viewModel.offlineStats.collectAsStateWithLifecycle()
    val syncing by viewModel.offlineSyncing.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.refreshOfflineStats() }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            text = t(
                "Keeps every source's app list on this phone, so browsing and search " +
                    "work without a connection and answer before the network does. " +
                    "Releases and files still load when you open an app."
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        SwitchLine(
            title = t("Keep an offline catalogue"),
            subtitle = t("Synced once a day in the background"),
            checked = settings.offlineCatalog,
            onChange = viewModel::setOfflineCatalog,
        )

        if (!settings.offlineCatalog) return@Column

        SwitchLine(
            title = t("Sync on Wi-Fi only"),
            subtitle = t("Scheduled syncs wait for an unmetered network"),
            checked = settings.offlineWifiOnly,
            onChange = viewModel::setOfflineWifiOnly,
        )

        Column {
            Text(
                text = t("Storage limit"),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = t("Past the limit, apps not updated in the longest time go first"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LIMITS.forEach { mb ->
                    val selected = settings.offlineLimitMb == mb
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceContainerHighest
                            )
                            .clickable { viewModel.setOfflineLimitMb(mb) }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "$mb MB",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        StatusBlock(stats, syncing)

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PanelButton(
                label = if (syncing != null) t("Syncing…") else t("Sync now"),
                primary = true,
                enabled = syncing == null,
                onClick = viewModel::syncOfflineNow,
                modifier = Modifier.weight(1f),
            )
            PanelButton(
                label = t("Clear"),
                primary = false,
                enabled = syncing == null && (stats?.apps ?: 0) > 0,
                onClick = viewModel::clearOfflineCatalog,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun StatusBlock(stats: OfflineCatalog.Stats?, syncing: String?) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = offlineCatalogSummary(stats, enabled = true),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (syncing != null) {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(Modifier.fillMaxWidth().clip(RoundedCornerShape(50)))
            Spacer(Modifier.height(6.dp))
            Text(
                text = syncing,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // Why a source is behind, in its own words — a GitHub quota wait reads very
        // differently from a source that is down.
        stats?.notes?.entries?.sortedBy { it.key.ordinal }?.forEach { (source, note) ->
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${source.fullName}: ${t(note)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SwitchLine(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun PanelButton(
    label: String,
    primary: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .then(
                if (primary) Modifier.background(if (enabled) scheme.primary else scheme.surfaceContainerHighest)
                else Modifier.border(1.dp, scheme.outlineVariant, RoundedCornerShape(50))
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = when {
                !enabled -> scheme.onSurfaceVariant.copy(alpha = 0.6f)
                primary -> scheme.onPrimary
                else -> scheme.onSurface
            },
            maxLines = 1,
        )
    }
}
