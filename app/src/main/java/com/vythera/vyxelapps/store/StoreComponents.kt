package com.vythera.vyxelapps.store
import com.vythera.vyxelapps.expressive.ui.theme.Sym

import com.vythera.vyxelapps.expressive.ui.theme.glassControl
import com.vythera.vyxelapps.expressive.ui.theme.glassButtonColors

import com.vythera.vyxelapps.i18n.t
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import com.vythera.vyxelapps.expressive.ui.theme.LocalMotionIntensity
import com.vythera.vyxelapps.expressive.ui.theme.MotionIntensity
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.ui.components.AppIcon
import com.vythera.vyxelapps.expressive.ui.theme.LocalVyxelShapes
import com.vythera.vyxelapps.expressive.ui.theme.glassSurface

@Composable
fun StoreCard(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.surfaceContainer, content: @Composable ColumnScope.() -> Unit) {
    val style = LocalStoreStyle.current
    val shape = LocalVyxelShapes.current.Card
    val border = MaterialTheme.colorScheme.outlineVariant
    // The stock look separates cards by tone alone, as Material 3 does; an outline on every
    // card read as a wireframe. Glass keeps its rim.
    val outlined = style.floating
    Column(modifier.glassSurface(if(style.floating) MaterialTheme.colorScheme.surfaceContainer else color,shape)
        .then(if(outlined) Modifier.border(1.dp,border.copy(alpha=if(style.floating) .8f else .4f),shape) else Modifier)
        .padding(16.dp), verticalArrangement=Arrangement.spacedBy(12.dp)) {
        val scope=this
        CompositionLocalProvider(com.vythera.vyxelapps.expressive.ui.theme.LocalInsideGlass provides true) {scope.content()}
    }
}

/** All standalone tiles use the same captured wallpaper, blur, lens and edge controls. */
@Composable
fun StoreTile(onClick: () -> Unit, modifier: Modifier = Modifier,
    shape: Shape = LocalVyxelShapes.current.Card,
    color: Color = MaterialTheme.colorScheme.surfaceContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    content: @Composable BoxScope.() -> Unit) {
    val glass=LocalStoreStyle.current.floating
    Surface(onClick=onClick,
        modifier=if(glass) modifier.glassSurface(MaterialTheme.colorScheme.surfaceContainer,shape) else modifier,
        shape=shape,color=if(glass) Color.Transparent else color,
        contentColor=if(glass) MaterialTheme.colorScheme.onSurface else contentColor) {
        CompositionLocalProvider(com.vythera.vyxelapps.expressive.ui.theme.LocalInsideGlass provides true) {Box(propagateMinConstraints=true,content=content)}
    }
}

/** Non-interactive panel companion to StoreTile, for settings summaries and status cards. */
@Composable
fun StorePanel(modifier: Modifier = Modifier, shape: Shape = LocalVyxelShapes.current.Card,
    color: Color = MaterialTheme.colorScheme.surfaceContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    content: @Composable () -> Unit) {
    val glass=LocalStoreStyle.current.floating
    Surface(modifier=if(glass) modifier.glassSurface(MaterialTheme.colorScheme.surfaceContainer,shape) else modifier,
        shape=shape,color=if(glass) Color.Transparent else color,
        contentColor=if(glass) MaterialTheme.colorScheme.onSurface else contentColor) {
        CompositionLocalProvider(com.vythera.vyxelapps.expressive.ui.theme.LocalInsideGlass provides true,content=content)
    }
}

@Composable
fun Eyebrow(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    // Sentence case, not spaced capitals: the shouting label was the most template-like
    // thing on every card. Keys stay in capitals so existing translations still match.
    val shown = t(text).let { if (it == it.uppercase()) it.lowercase().replaceFirstChar { c -> c.titlecase() } else it }
    Text(shown, style = MaterialTheme.typography.labelLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = color)
}

@Composable
fun SectionTitle(title: String, action: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(t(title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        if(action != null) IconButton(onClick=action) { Icon(Sym.ArrowForward,"See $title") }
    }
}

@Composable
fun AppRow(item: AppItem, onClick: () -> Unit, rank: Int? = null, glassCard: Boolean = true, trailing: @Composable () -> Unit = {}) {
    ReferenceRepoCard(item,onClick,trailing=trailing)
}

@Composable
fun ChoiceRow(options: List<String>, selected: String, choose: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup().glassSurface(MaterialTheme.colorScheme.surfaceContainerHigh,RoundedCornerShape(50))
        .border(1.dp,MaterialTheme.colorScheme.outlineVariant,RoundedCornerShape(50)).padding(4.dp),horizontalArrangement=Arrangement.spacedBy(3.dp)) {
        options.forEach { option ->
            val active = selected == option
            val glass = LocalStoreStyle.current.floating
            val shape = RoundedCornerShape(50)
            val surface = if(glass) Modifier.glassSurface(MaterialTheme.colorScheme.surfaceContainer,shape)
                .then(if(active) Modifier.border(2.dp,MaterialTheme.colorScheme.primary,shape) else Modifier) else Modifier
            Surface(onClick={choose(option)},Modifier.weight(1f).heightIn(min=48.dp).then(surface)
                .semantics {this.selected=active;role=Role.RadioButton},
                shape=shape,
                color=if(glass) Color.Transparent else if(active) MaterialTheme.colorScheme.primary else Color.Transparent,
                contentColor=if(glass && active) MaterialTheme.colorScheme.primary else if(active && !glass) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant) {
                Box(Modifier.padding(8.dp),contentAlignment=Alignment.Center) { Text(t(option),style=MaterialTheme.typography.labelLarge,maxLines=1,overflow=TextOverflow.Ellipsis) }
            }
        }
    }
}

@Composable
fun EmptyStore(title: String, body: String, icon: ImageVector = Sym.SearchOff, action: String? = null, onAction: () -> Unit = {}) {
    if (yomiActive) {
        // Yomi's calm empty state: a large shaped badge, a headline and one line of guidance, no card.
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            ShapeBadge(icon, Modifier.yomiReveal(), androidx.compose.material3.MaterialShapes.Flower, 96.dp)
            Spacer(Modifier.height(20.dp))
            Text(t(title), Modifier.yomiReveal(1), style = MaterialTheme.typography.titleLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text(t(body), Modifier.yomiReveal(2), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            if (action != null) {
                Spacer(Modifier.height(16.dp))
                FilledTonalButton(onClick = onAction, modifier = Modifier.yomiReveal(3)) { Text(t(action)) }
            }
        }
        return
    }
    Column(Modifier.fillMaxWidth().glassSurface(MaterialTheme.colorScheme.surfaceContainer,LocalVyxelShapes.current.Card).padding(24.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(17.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha=.12f)),contentAlignment=Alignment.Center) {
            Icon(icon,null,Modifier.size(26.dp),tint=MaterialTheme.colorScheme.primary)
        }
        Text(t(title),style=MaterialTheme.typography.titleLarge,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
        Text(t(body),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign=androidx.compose.ui.text.style.TextAlign.Center)
        if(action != null) FilledTonalButton(modifier=Modifier.glassControl(),colors=glassButtonColors(ButtonDefaults.filledTonalButtonColors()),onClick=onAction) { Text(t(action)) }
    }
}

@Composable
fun SettingsRow(title: String, subtitle: String, icon: ImageVector, onClick: () -> Unit) {
    if (yomiActive) {
        GroupRow(icon, t(title), GroupPosition.Single, t(subtitle), onClick = onClick)
        return
    }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick=onClick).padding(vertical=12.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.secondaryContainer),contentAlignment=Alignment.Center) {
            Icon(icon,null,Modifier.size(21.dp),tint=MaterialTheme.colorScheme.onSecondaryContainer)
        }
        Column(Modifier.weight(1f)) { Text(t(title),style=MaterialTheme.typography.titleMedium); Text(t(subtitle),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }
        Icon(Sym.ArrowForward,null,Modifier.size(18.dp))
    }
}

/** The quiet sign-off at the foot of the long pages. */
@Composable
fun MadeWithLove(modifier: Modifier = Modifier) {
    Text(
        t("Made with ❤️ for the community by Vythera"),
        modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .55f),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
}

/**
 * Dialog background that is always opaque. Glass skins make the container colours
 * near-transparent so cards show the wallpaper, and a dialog drawn with them let the
 * page show straight through its text.
 */
@Composable
fun dialogContainerColor(): Color = MaterialTheme.colorScheme.run {
    surfaceContainerHigh.compositeOver(background.copy(alpha = 1f))
}
