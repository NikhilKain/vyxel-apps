package com.vythera.vyxelapps.expressive.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.vythera.vyxelapps.expressive.core.net.NetRoutes
import com.vythera.vyxelapps.i18n.t

/** One line for the collapsed header: what, if anything, is rerouted. */
@Composable
fun networkRoutesSummary(): String {
    val proxy = NetRoutes.githubProxy
    val mirror = NetRoutes.fdroidMirror
    val parts = buildList {
        if (proxy.isNotEmpty()) add("GitHub → " + proxy.removePrefix("https://").trimEnd('/'))
        if (mirror != NetRoutes.DEFAULT_FDROID) {
            add("F-Droid → " + mirror.removePrefix("https://").substringBefore('/'))
        }
    }
    return if (parts.isEmpty()) t("Direct connections") else parts.joinToString(" · ")
}

/**
 * GitHub download proxy and F-Droid mirror, for slow or filtered connections.
 *
 * Drawn in both shells from `MaterialTheme`, like the offline catalogue's panel. Each
 * setting is a short preset list plus a field for an address of the reader's own,
 * since the services that work best differ from one country to the next.
 */
@Composable
fun NetworkRoutesPanel() {
    var proxy by remember { mutableStateOf(NetRoutes.githubProxy) }
    var mirror by remember { mutableStateOf(NetRoutes.fdroidMirror) }
    val scope = rememberCoroutineScope()
    var testing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxWidth()) {
        Text(
            text = t("GitHub download proxy"),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = t("Routes release downloads and raw files through a gh-proxy service. The GitHub API and your token never go through it, and every APK is still checked against the installed app's signature."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        ChoiceRow(t("Off — connect directly"), proxy.isEmpty()) {
            NetRoutes.setGithubProxy(""); proxy = ""
        }
        NetRoutes.GITHUB_PROXIES.forEach { choice ->
            ChoiceRow(choice.label, proxy == choice.url) {
                NetRoutes.setGithubProxy(choice.url); proxy = NetRoutes.githubProxy
            }
        }
        CustomAddressField(
            label = t("Custom proxy address"),
            placeholder = "https://proxy.example.com/",
            current = proxy.takeIf { p -> p.isNotEmpty() && NetRoutes.GITHUB_PROXIES.none { it.url == p } }.orEmpty(),
            onSave = { value ->
                NetRoutes.setGithubProxy(value); proxy = NetRoutes.githubProxy
            },
        )

        Spacer(Modifier.height(18.dp))
        Text(
            text = t("F-Droid mirror"),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = t("Official mirrors carry the same signed repository. Pick one near you if f-droid.org is slow where you are."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        androidx.compose.material3.TextButton(enabled=!testing,onClick={
            testing=true
            scope.launch {
                try {
                    val fastest=NetRoutes.fastestMirror()
                    if(fastest!=null) {
                        NetRoutes.setFdroidMirror(fastest.url); mirror=NetRoutes.fdroidMirror
                        result="Selected ${fastest.label}"
                    } else result="No mirror responded. Your current mirror was kept."
                } finally { testing=false }
            }
        }) { Text(if(testing) "Testing mirrors…" else "Choose fastest mirror") }
        result?.let { Text(it,style=MaterialTheme.typography.bodySmall) }
        Text("Measures response time on your connection; no location lookup.",style=MaterialTheme.typography.bodySmall)
        NetRoutes.FDROID_MIRRORS.forEach { choice ->
            ChoiceRow(
                if (choice.url == NetRoutes.DEFAULT_FDROID) t("f-droid.org (default)") else choice.label,
                mirror == choice.url,
            ) {
                NetRoutes.setFdroidMirror(choice.url); mirror = NetRoutes.fdroidMirror
            }
        }
        CustomAddressField(
            label = t("Custom mirror address"),
            placeholder = "https://mirror.example.org/fdroid/repo",
            current = mirror.takeIf { m -> NetRoutes.FDROID_MIRRORS.none { it.url == m } }.orEmpty(),
            onSave = { value ->
                NetRoutes.setFdroidMirror(value); mirror = NetRoutes.fdroidMirror
            },
        )
    }
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun CustomAddressField(
    label: String,
    placeholder: String,
    current: String,
    onSave: (String) -> Unit,
) {
    var text by remember(current) { mutableStateOf(current) }
    Spacer(Modifier.height(6.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it.trim() },
            label = { Text(label) },
            placeholder = { Text(placeholder) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Done,
            ),
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = t("Use"),
            style = MaterialTheme.typography.labelLarge,
            color = if (text.isNotBlank()) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .clip(MaterialTheme.shapes.extraLarge)
                .background(
                    if (text.isNotBlank()) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceContainerHigh
                )
                .clickable(enabled = text.isNotBlank()) { onSave(text) }
                .padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
    if (text.isNotBlank() && !text.startsWith("https://", ignoreCase = true) && text.contains("://")) {
        Text(
            text = t("Only https addresses are accepted."),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
