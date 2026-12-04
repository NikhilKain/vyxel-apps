package com.vythera.vyxelapps.store

import com.vythera.vyxelapps.expressive.ui.theme.Sym
import androidx.compose.material.icons.automirrored.rounded.ManageSearch
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vythera.vyxelapps.expressive.ui.formatSize
import com.vythera.vyxelapps.i18n.t

/**
 * Library's header as a bento: storage as a ring rather than a thin bar, and the three
 * numbers people come here for — updates, installed, tracked — as tiles that also take
 * them there. The two tools sit underneath as pills.
 */
@Composable
fun LibraryBento(
    used: Long, total: Long,
    updateCount: Int, installedCount: Int, trackedCount: Int,
    onUpdates: () -> Unit, onInstalled: () -> Unit, onTracked: () -> Unit,
    onManage: () -> Unit, onTrack: () -> Unit,
) {
    val gap = 10.dp
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        Row(Modifier.fillMaxWidth().height(176.dp), horizontalArrangement = Arrangement.spacedBy(gap)) {
            StorePanel(Modifier.weight(1f).fillMaxHeight(), shape = RoundedCornerShape(26.dp)) {
                Column(Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StorageRing(if (total > 0) used.toFloat() / total else 0f, Modifier.size(100.dp))
                    Text(if (total > 0) "${formatSize(used)} / ${formatSize(total)}" else t("Device storage"),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(gap)) {
                StatTile(Sym.SystemUpdate, updateCount, if (updateCount == 1) t("update") else t("updates"),
                    highlight = updateCount > 0, modifier = Modifier.weight(1f).fillMaxWidth(), onClick = onUpdates)
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    StatTile(Sym.Apps, installedCount, t("installed"), compact = true,
                        modifier = Modifier.weight(1f).fillMaxHeight(), onClick = onInstalled)
                    StatTile(Sym.TrackChanges, trackedCount, t("tracked"), compact = true,
                        modifier = Modifier.weight(1f).fillMaxHeight(), onClick = onTracked)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            ToolPill(Sym.ManageSearch, t("Manage apps"), Modifier.weight(1f), onManage)
            ToolPill(Sym.Add, t("Track an app"), Modifier.weight(1f), onTrack)
        }
    }
}

@Composable
private fun StorageRing(fraction: Float, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val shown by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(900), label = "storage")
    val track = scheme.onSurface.copy(alpha = .1f)
    val arc = if (fraction > .9f) scheme.error else scheme.primary
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = Stroke(width = 11.dp.toPx(), cap = StrokeCap.Round)
            val inset = stroke.width / 2
            val size = androidx.compose.ui.geometry.Size(this.size.width - stroke.width, this.size.height - stroke.width)
            val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
            drawArc(track, 135f, 270f, false, topLeft, size, style = stroke)
            drawArc(arc, 135f, 270f * shown, false, topLeft, size, style = stroke)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${(fraction * 100).toInt()}%", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(t("used"), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun StatTile(icon: ImageVector, value: Int, label: String, modifier: Modifier, highlight: Boolean = false,
    compact: Boolean = false, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    StoreTile(onClick, modifier, shape = RoundedCornerShape(if (compact) 22.dp else 26.dp)) {
        if (highlight) Box(Modifier.matchParentSize().background(scheme.primary.copy(alpha = .16f)))
        if (compact) Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Icon(icon, null, Modifier.size(18.dp), tint = scheme.primary)
            Spacer(Modifier.weight(1f))
            Text("$value", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1)
        } else Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text("$value", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                    color = if (highlight) scheme.primary else scheme.onSurface)
                Text(label, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
            }
            Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(scheme.primary.copy(alpha = .16f)),
                contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(20.dp), tint = scheme.primary) }
        }
    }
}

@Composable
private fun ToolPill(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    StoreTile(onClick, modifier.height(48.dp), shape = RoundedCornerShape(50)) {
        Row(Modifier.padding(horizontal = 14.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
