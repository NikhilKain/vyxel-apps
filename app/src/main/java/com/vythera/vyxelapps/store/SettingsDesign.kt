package com.vythera.vyxelapps.store

import com.vythera.vyxelapps.expressive.ui.theme.Sym
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vythera.vyxelapps.expressive.ui.theme.glassActionFill
import com.vythera.vyxelapps.expressive.ui.theme.glassActionInk
import com.vythera.vyxelapps.expressive.ui.theme.glassSurface
import com.vythera.vyxelapps.i18n.nativeLanguageName
import com.vythera.vyxelapps.i18n.t

// ─────────────────────────────────────────────────────────────────────────────
//  Settings controls that show what they change.
//
//  The generic versions were a radio list, a chip cloud and a plain list: each one
//  asked the reader to imagine the result. These draw it instead — the theme as a
//  tiny phone in its own colours, each language greeting in its own script, the
//  current setup summarised at the top so nothing needs opening just to be read.
// ─────────────────────────────────────────────────────────────────────────────

private val Pill = RoundedCornerShape(50)

/** A recessed fill that reads on every skin: glass skins make the container ramp bright and translucent. */
@Composable
fun quietFill(): Color = MaterialTheme.colorScheme.onSurface.copy(alpha = .07f)

/** One-of-several choice: the Expressive connected button group (see [ConnectedChoice]). */
@Composable
fun GlassSegmented(
    options: List<Pair<String, ImageVector?>>,
    selected: Int,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit,
) = ConnectedChoice(options, selected, modifier, onSelect)

/** System, light and dark drawn as three tiny phones; System is split down the middle. */
@Composable
fun ThemeModePreviews(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        labels.forEachIndexed { index, label ->
            val active = index == selected
            val ring by animateColorAsState(if (active) scheme.primary else scheme.outlineVariant.copy(alpha = .5f), label = "modeRing")
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).clickable { onSelect(index) }
                    .semantics { role = Role.RadioButton; this.selected = active }.padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier.fillMaxWidth().height(104.dp)
                        .border(if (active) 2.5.dp else 1.dp, ring, RoundedCornerShape(18.dp))
                        .padding(5.dp).clip(RoundedCornerShape(13.dp)),
                ) {
                    when (index) {
                        0 -> Row(Modifier.fillMaxSize()) {
                            MiniScreen(dark = false, accent = scheme.primary, modifier = Modifier.weight(1f))
                            MiniScreen(dark = true, accent = scheme.primary, modifier = Modifier.weight(1f))
                        }
                        1 -> MiniScreen(dark = false, accent = scheme.primary, modifier = Modifier.fillMaxSize())
                        else -> MiniScreen(dark = true, accent = scheme.primary, modifier = Modifier.fillMaxSize())
                    }
                }
                Text(label, style = MaterialTheme.typography.labelLarge,
                    color = if (active) scheme.primary else scheme.onSurface,
                    fontWeight = if (active) FontWeight.SemiBold else null, maxLines = 1)
            }
        }
    }
}

@Composable
private fun MiniScreen(dark: Boolean, accent: Color, modifier: Modifier) {
    val bg = if (dark) Color(0xFF15161B) else Color(0xFFF3F3F7)
    val card = if (dark) Color(0xFF262731) else Color.White
    val line = if (dark) Color(0x40FFFFFF) else Color(0x26000000)
    Column(modifier.fillMaxHeight().background(bg).padding(7.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.fillMaxWidth(.6f).height(6.dp).clip(Pill).background(line))
        repeat(2) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(card).padding(5.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(accent))
                Box(Modifier.weight(1f).height(4.dp).clip(Pill).background(line))
            }
        }
        Spacer(Modifier.weight(1f))
        Box(Modifier.align(Alignment.CenterHorizontally).fillMaxWidth(.75f).height(9.dp).clip(Pill).background(card))
    }
}

/**
 * The setup at a glance, at the top of Settings: a miniature of the app in the live
 * theme and typeface, and the four choices people change most, each one tap away.
 */
@Composable
fun SetupSummary(
    theme: String, font: String, language: String, motion: String,
    onTheme: () -> Unit, onFont: () -> Unit, onLanguage: () -> Unit, onMotion: () -> Unit,
) {
    StoreCard(Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            LivePreview(Modifier.width(96.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Eyebrow(t("YOUR SETUP"))
                SummaryChip(Sym.Palette, theme, onTheme)
                SummaryChip(Sym.TextFields, font, onFont)
                SummaryChip(Sym.Translate, nativeLanguageName(language), onLanguage)
                SummaryChip(Sym.Animation, motion, onMotion)
            }
        }
    }
}

@Composable
private fun LivePreview(modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    // Glass skins carry translucent containers; flatten them so the miniature reads.
    val ground = scheme.background.copy(alpha = 1f)
    fun solid(c: Color) = c.compositeOver(ground)
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier.aspectRatio(.56f).clip(shape).background(ground)
            .border(1.dp, scheme.outlineVariant.copy(alpha = .6f), shape).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Aa", style = MaterialTheme.typography.titleLarge, color = scheme.onSurface, fontWeight = FontWeight.Bold)
        repeat(3) { i ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(solid(scheme.surfaceContainerHigh)).padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(11.dp).clip(CircleShape).background(if (i == 0) scheme.primary else scheme.tertiary))
                Box(Modifier.weight(1f).height(4.dp).clip(Pill).background(scheme.onSurface.copy(alpha = .22f)))
            }
        }
        Box(Modifier.fillMaxWidth(.7f).height(14.dp).clip(Pill).background(scheme.primary))
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth().height(14.dp).clip(Pill).background(solid(scheme.surfaceContainerHighest)),
            horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            repeat(4) { i -> Box(Modifier.size(5.dp).clip(CircleShape).background(if (i == 0) scheme.primary else scheme.onSurface.copy(alpha = .35f))) }
        }
    }
}

@Composable
private fun SummaryChip(icon: ImageVector, value: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(Pill).background(quietFill())
            .clickable(onClick = onClick).padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(16.dp), tint = scheme.primary)
        Text(value, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(Sym.KeyboardArrowRight, null, Modifier.size(18.dp), tint = scheme.onSurfaceVariant)
    }
}

/** Languages stored in AppSettings.language, each with a native greeting. */
private val LANGUAGES = listOf(
    "English" to "Hello", "Hindi" to "नमस्ते", "Spanish" to "Hola", "French" to "Bonjour",
    "German" to "Hallo", "Japanese" to "こんにちは", "Portuguese" to "Olá", "Italian" to "Ciao",
    "Russian" to "Привет", "Chinese" to "你好", "Korean" to "안녕하세요", "Arabic" to "مرحبا",
    "Dutch" to "Hallo", "Turkish" to "Merhaba", "Polish" to "Cześć", "Swedish" to "Hej",
    "Vietnamese" to "Xin chào",
)

/** Language as tiles, each greeting in its own script, so it can be found without reading English. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguageSheet(current: String, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = dialogContainerColor()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(t("Language"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(t("Choose your language"), style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            LazyVerticalGrid(
                GridCells.Fixed(2),
                Modifier.fillMaxWidth().heightIn(max = 540.dp),
                contentPadding = PaddingValues(bottom = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(LANGUAGES, key = { it.first }) { (language, hello) ->
                    val active = language == current
                    val shape = RoundedCornerShape(20.dp)
                    Column(
                        Modifier.height(116.dp).clip(shape)
                            .background(if (active) scheme.primaryContainer else quietFill())
                            .border(if (active) 2.dp else 1.dp, if (active) scheme.primary else scheme.outlineVariant.copy(alpha = .4f), shape)
                            .clickable { onSelect(language) }
                            .semantics { role = Role.RadioButton; selected = active }
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(hello, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                                color = if (active) scheme.onPrimaryContainer else scheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (active) Icon(Sym.CheckCircle, t("Selected"), Modifier.size(20.dp), tint = scheme.primary)
                        }
                        Text(nativeLanguageName(language), style = MaterialTheme.typography.titleSmall,
                            color = if (active) scheme.onPrimaryContainer else scheme.onSurface)
                        if (nativeLanguageName(language) != language) Text(language, style = MaterialTheme.typography.bodySmall,
                            color = if (active) scheme.onPrimaryContainer.copy(alpha = .75f) else scheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
