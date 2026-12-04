package com.vythera.vyxelapps.store

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vythera.vyxelapps.expressive.data.model.SourceId
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.ui.StoreViewModel
import com.vythera.vyxelapps.expressive.ui.theme.Sym
import com.vythera.vyxelapps.i18n.t
import com.vythera.vyxelapps.updater.parseSkippedVersion

@Composable
internal fun UpdateOptionsMenu(item: AppItem, engine: StoreViewModel, canSkip: Boolean = true,
    onStopTracking: (() -> Unit)? = null) {
    val pkg = item.packageName?.takeIf { '.' in it }
    if (pkg == null && onStopTracking == null) return
    val settings by engine.settings.collectAsStateWithLifecycle()
    var expanded by remember(item.id) { mutableStateOf(false) }
    var chooseSource by remember(item.id) { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }, modifier = Modifier.size(48.dp)) {
            Icon(Sym.Tune, t("Update options for {app}").replace("{app}", item.displayName))
        }
        DropdownMenu(expanded, { expanded = false }) {
            if (pkg != null && canSkip && !item.version.isNullOrBlank()) DropdownMenuItem(
                text = { Text(t("Skip version {version}").replace("{version}", item.version.orEmpty())) },
                onClick = { expanded = false; engine.setVersionSkipped(pkg, item.version.orEmpty(), true) })
            if (pkg != null) {
                val excluded = pkg in settings.excludedUpdatePackages
                DropdownMenuItem(text = { Text(t(if (excluded) "Include in updates" else "Exclude from updates")) },
                    onClick = { expanded = false; engine.setUpdateExcluded(pkg, !excluded) })
                if (settings.autoUpdateEnabled && !excluded) {
                    val paused = pkg in settings.autoUpdateExcludedPackages
                    DropdownMenuItem(
                        text = { Text(t(if (paused) "Resume automatic updates" else "Pause automatic updates")) },
                        onClick = { expanded = false; engine.setAutoUpdateExcluded(pkg, !paused) },
                    )
                }
                DropdownMenuItem(text = { Text(t("Update source") + ": " + (settings.sourceLocks[pkg]?.displayName ?: t("Default"))) },
                    onClick = { expanded = false; chooseSource = true })
            }
            if (onStopTracking != null) DropdownMenuItem(text = { Text(t("Stop tracking")) },
                onClick = { expanded = false; onStopTracking() })
        }
    }
    if (chooseSource && pkg != null) UpdateSourcePicker("Update source for ${item.displayName}",
        settings.sourceLocks[pkg], settings.enabledSources, "Use the default preference",
        { engine.setSourceLock(pkg, it); chooseSource = false }, { chooseSource = false })
}

@Composable
internal fun UpdatePreferencesPanel(engine: StoreViewModel, navigate: (String) -> Unit) {
    val settings by engine.settings.collectAsStateWithLifecycle()
    val installed by engine.installedItems.collectAsStateWithLifecycle()
    val names = remember(installed) { installed.associate { it.packageName to it.displayName } }
    val excluded = remember(settings.excludedUpdatePackages, names) {
        settings.excludedUpdatePackages.sortedBy { names[it] ?: it }
    }
    val skipped = remember(settings.skippedUpdateVersions) {
        settings.skippedUpdateVersions.mapNotNull(::parseSkippedVersion).sortedWith(compareBy({ it.first }, { it.second }))
    }
    val playLabel = t("Exclude Google Play apps")
    var chooseSource by remember { mutableStateOf(false) }
    var chooseApp by remember { mutableStateOf(false) }
    var appQuery by remember { mutableStateOf("") }
    val lockRows = remember(settings.sourceLocks, names) { settings.sourceLocks.toList().sortedBy { names[it.first] ?: it.first } }
    LazyColumn(contentPadding = PaddingValues(22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { ReferencePageHeader("Update preferences", "Choose which apps and versions appear", Sym.Tune) }
        item(key = "automatic-updates") {
            StoreCard(Modifier.fillMaxWidth()) {
                AutoUpdateSwitch(
                    "Auto-update apps",
                    "Install verified updates in the background. Vyxel will notify you when Android needs your approval.",
                    settings.autoUpdateEnabled,
                    engine::setAutoUpdateEnabled,
                )
                if (settings.autoUpdateEnabled) {
                    AutoUpdateSwitch(
                        "Wi-Fi only",
                        "Download automatic updates on Wi-Fi.",
                        settings.autoUpdateWifiOnly,
                        engine::setAutoUpdateWifiOnly,
                    )
                    Text(t("Use an app’s Update options to pause automatic updates for that app."),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (settings.autoUpdateEnabled && settings.autoUpdateExcludedPackages.isNotEmpty()) {
            item(key = "auto-update-paused") { SectionTitle("Paused automatic updates") }
            items(settings.autoUpdateExcludedPackages.sortedBy { names[it] ?: it }, key = { "auto-pause:$it" }) { pkg ->
                PreferenceEntry(names[pkg] ?: pkg, pkg, "Resume") { engine.setAutoUpdateExcluded(pkg, false) }
            }
        }
        item { StoreCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(playLabel, style = MaterialTheme.typography.titleMedium)
                    Text(t("Hide updates for apps whose recorded installer is Google Play. Apps with an unknown installer remain included."),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(settings.excludePlayUpdates, engine::setExcludePlayUpdates,
                    modifier = Modifier.minimumInteractiveComponentSize().semantics {
                        contentDescription = playLabel
                    })
            }
            SettingsRow("Preferred update source", settings.preferredUpdateSource?.displayName ?: "Automatic · newest compatible release",
                Sym.Storefront, { chooseSource = true })
            Text(t("Prefer this source when it has a match; otherwise use another enabled source. A per-app source lock takes priority."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SettingsRow("Update sources", "Disabled app sources are also excluded from update checks", Sym.Public,
                { navigate("App sources") })
        } }
        if (lockRows.isNotEmpty()) item { SectionTitle("Per-app sources") }
        items(lockRows, key = { "source:${it.first}" }) { (pkg, source) ->
            PreferenceEntry(names[pkg] ?: pkg, source.displayName, "Use default") { engine.setSourceLock(pkg, null) }
        }
        item { Row(verticalAlignment = Alignment.CenterVertically) {
            Text(t("Excluded apps"), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = { chooseApp = true }) { Text(t("Add app")) }
        } }
        item { Text(t("Use an app’s update options in Library to exclude it. Exclusions apply to checks, Update all, badges and update notifications."),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (excluded.isEmpty()) item { Text(t("No apps excluded"), style = MaterialTheme.typography.bodyMedium) }
        items(excluded, key = { "excluded:$it" }) { pkg -> PreferenceEntry(names[pkg] ?: pkg, pkg, "Include") {
            engine.setUpdateExcluded(pkg, false)
        } }
        item { SectionTitle("Skipped versions") }
        item { Text(t("Only the listed version is skipped. A later release can appear normally. Restoring a choice starts a fresh check."),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (skipped.isEmpty()) item { Text(t("No versions skipped"), style = MaterialTheme.typography.bodyMedium) }
        items(skipped, key = { "skipped:${it.first}:${it.second}" }) { (pkg, version) ->
            PreferenceEntry(names[pkg] ?: pkg, "$pkg · $version", "Restore") { engine.setVersionSkipped(pkg, version, false) }
        }
    }
    if (chooseSource) UpdateSourcePicker("Preferred update source", settings.preferredUpdateSource,
        settings.enabledSources, "Automatic · newest compatible release",
        { engine.setPreferredUpdateSource(it); chooseSource = false }, { chooseSource = false })
    if (chooseApp) AlertDialog(containerColor=dialogContainerColor(), onDismissRequest={chooseApp=false},
        title={Text(t("Exclude an app from updates"))}, text={Column {
            OutlinedTextField(appQuery,{appQuery=it},label={Text(t("Search installed apps"))},singleLine=true)
            LazyColumn(Modifier.heightIn(max=360.dp)) {
                items(installed.filter { it.displayName.contains(appQuery,true) || it.packageName.orEmpty().contains(appQuery,true) },key={it.id}) { item ->
                    TextButton(onClick={item.packageName?.let { engine.setUpdateExcluded(it,true) }; chooseApp=false}) {
                        Column(Modifier.fillMaxWidth()) { Text(item.displayName);Text(item.packageName.orEmpty(),style=MaterialTheme.typography.bodySmall) }
                    }
                }
            }
        }},confirmButton={TextButton(onClick={chooseApp=false}) {Text(t("Done"))}})
}

/** Only sources supported by the installed-app updater are offered here. */
internal val updateSources = listOf(SourceId.GitHub, SourceId.GitLab, SourceId.FDroid,
    SourceId.IzzyOnDroid, SourceId.Aptoide, SourceId.ApkPure)

@Composable
internal fun UpdateSourcePicker(title: String, selected: SourceId?, enabled: Set<SourceId>,
    automaticLabel: String, onSelect: (SourceId?) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(containerColor=dialogContainerColor(), onDismissRequest=onDismiss,
        title={Text(t(title))}, text={LazyColumn {
            item { TextButton(onClick={onSelect(null)},modifier=Modifier.fillMaxWidth()) {
                RadioButton(selected==null,onClick=null);Text(t(automaticLabel),Modifier.weight(1f))
            } }
            items(updateSources) { source -> TextButton(onClick={onSelect(source)},enabled=source in enabled,
                modifier=Modifier.fillMaxWidth()) {
                RadioButton(selected==source,onClick=null,enabled=source in enabled)
                Column(Modifier.weight(1f)) {Text(source.displayName)
                    if(source !in enabled) Text(t("Disabled in App sources"),style=MaterialTheme.typography.bodySmall)
                }
            } }
        }},confirmButton={TextButton(onClick=onDismiss) {Text(t("Cancel"))}})
}

@Composable
internal fun AutoUpdateSwitch(title: String, summary: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val label = t(title)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleMedium)
            Text(t(summary), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, onChange, modifier = Modifier.minimumInteractiveComponentSize().semantics {
            contentDescription = label
        })
    }
}

@Composable
private fun PreferenceEntry(name: String, detail: String, action: String, onAction: () -> Unit) {
    StoreCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleSmall)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = onAction) { Text(t(action)) }
        }
    }
}
