package com.vythera.vyxelapps

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Bundle
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

@Composable
fun WidgetPackCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    var compact by rememberSaveable { mutableStateOf(true) }
    com.vythera.vyxelapps.store.StorePanel(modifier.fillMaxWidth()) {
      Column {
        Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Widgets, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(com.vythera.vyxelapps.i18n.t(stringResource(R.string.widget_pack_title)), style = MaterialTheme.typography.titleSmall)
                Text(com.vythera.vyxelapps.i18n.t(stringResource(R.string.widget_pack_collapsed)), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                stringResource(if (expanded) R.string.widget_pack_collapse else R.string.widget_pack_expand))
        }
        AnimatedVisibility(expanded) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = compact, onClick = { compact = true },
                        label = { Text(stringResource(R.string.widget_compact_option)) })
                    FilterChip(selected = !compact, onClick = { compact = false },
                        label = { Text(stringResource(R.string.widget_full_option)) })
                }
                val labels = listOf(R.string.widget_search_label, R.string.widget_updates_label, R.string.widget_tracked_label)
                WidgetPack.providers.forEachIndexed { index, provider ->
                    if ((index >= 3) != compact) return@forEachIndexed
                    val destination = WidgetPack.destinations[index]
                    key(index) {
                    Column {
                        AndroidView(
                            factory = { ctx -> WidgetPack.views(ctx, destination, compact = compact).apply(ctx, null) },
                            modifier = (if (compact) Modifier.width(170.dp) else Modifier.fillMaxWidth())
                                .height(if (compact || destination == "search") 80.dp else 216.dp),
                        )
                        Row(Modifier.fillMaxWidth().padding(top = 6.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(labels[index % 3]), Modifier.weight(1f),
                                style = MaterialTheme.typography.labelLarge)
                            FilledTonalButton(onClick = {
                                val manager = AppWidgetManager.getInstance(context)
                                val preview = Bundle().apply {
                                    putParcelable(AppWidgetManager.EXTRA_APPWIDGET_PREVIEW, WidgetPack.views(context, destination, compact = compact))
                                }
                                val requested = runCatching {
                                    manager.isRequestPinAppWidgetSupported &&
                                        manager.requestPinAppWidget(ComponentName(context, provider), preview, null)
                                }.getOrDefault(false)
                                if (!requested) Toast.makeText(context, R.string.widget_pin_help, Toast.LENGTH_LONG).show()
                            }) { Text(stringResource(R.string.widget_add)) }
                        }
                    }
                    }
                }
            }
        }
      }
    }
}


