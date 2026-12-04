package com.vythera.vyxelapps.store

import com.vythera.vyxelapps.expressive.ui.theme.Sym
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.unit.LayoutDirection
import com.vythera.vyxelapps.expressive.ui.theme.StrideMotion
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.model.Platform
import com.vythera.vyxelapps.expressive.data.model.SourceId
import com.vythera.vyxelapps.expressive.data.model.isDeviceOnly
import com.vythera.vyxelapps.expressive.ui.components.AppIcon
import com.vythera.vyxelapps.expressive.ui.theme.LocalInsideGlass
import com.vythera.vyxelapps.expressive.ui.theme.LocalVyxelShapes
import com.vythera.vyxelapps.expressive.ui.theme.glassSurface
import com.vythera.vyxelapps.expressive.ui.theme.glassControl
import com.vythera.vyxelapps.i18n.t

/** A small chrome control's fill: clear under a glass skin, so the glass behind it shows, and [color] otherwise. */
@Composable
fun chromeFill(color: Color): Color = if (com.vythera.vyxelapps.LocalGlassBgBackdrop.current != null) Color.Transparent else color

@Composable
fun PlatformMenu(selected: String?, onSelect: (String?)->Unit) {
    var open by remember {mutableStateOf(false)}
    Box {
        com.vythera.vyxelapps.store.ExpressiveTonalButton(onClick={open=true},modifier=Modifier.glassControl(RoundedCornerShape(50)),contentPadding=PaddingValues(horizontal=12.dp,vertical=9.dp),
            border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant),shape=RoundedCornerShape(50)) {
            Icon(if(selected=="Android") Sym.Android else Sym.Devices,null,Modifier.size(17.dp))
            Spacer(Modifier.width(7.dp))
            Text(selected?.let {t(it)} ?: t("Platforms"),style=MaterialTheme.typography.labelMedium)
            Icon(if(open) Sym.ExpandLess else Sym.ExpandMore,null,Modifier.padding(start=6.dp).size(17.dp))
        }
        DropdownMenu(expanded=open,onDismissRequest={open=false},containerColor=dialogContainerColor()) {
            DropdownMenuItem(text={Text(t("All platforms"))},onClick={onSelect(null);open=false},
                leadingIcon={Icon(Sym.Devices,null)},trailingIcon={if(selected==null) Icon(Sym.Check,null)})
            Platform.entries.filter {it!=Platform.Module}.forEach {platform ->
                DropdownMenuItem(text={Text(t(platform.name))},onClick={onSelect(platform.name);open=false},
                    leadingIcon={Icon(when(platform) {Platform.Android->Sym.Android;Platform.Windows->Sym.DesktopWindows;else->Sym.Computer},null)},
                    trailingIcon={if(selected==platform.name) Icon(Sym.Check,null)})
            }
        }
    }
}

@Composable
fun FeedTabs(selected: String, onSelect: (String)->Unit) {
    if(yomiActive) {
        val keys=listOf("Trending","New","Updated")
        ConnectedChoice(listOf(t("Trending") to Sym.LocalFireDepartment,t("New") to Sym.AutoAwesome,t("Updated") to Sym.Schedule),
            keys.indexOf(selected)) {onSelect(keys[it])}
        return
    }
    val colors=MaterialTheme.colorScheme
    val shape=RoundedCornerShape(50)
    val tabs=listOf(Triple("Trending",Sym.LocalFireDepartment,"Trending"),
        Triple("New",Sym.AutoAwesome,"New"),Triple("Updated",Sym.Schedule,"Updated"))
    val selectedIndex=tabs.indexOfFirst {it.first==selected}
    val indicator by animateFloatAsState(selectedIndex.coerceAtLeast(0).toFloat(),
        animationSpec=StrideMotion.tabTiming(),label="feedSelector")
    Row(Modifier.fillMaxWidth().glassSurface(colors.surfaceContainerHigh,shape)
        .border(1.dp,colors.outlineVariant,shape).padding(3.dp).drawBehind {
            if(selectedIndex>=0) {
                val slot=size.width/tabs.size
                val position=if(layoutDirection==LayoutDirection.Rtl) tabs.lastIndex-indicator else indicator
                drawRoundRect(colors.primary,Offset(slot*position,0f),Size(slot,size.height),
                    CornerRadius(size.height/2f))
            }
        }) {
        tabs.forEach {(key,icon,label) ->
            val active=key==selected
            val ink by animateColorAsState(if(active) colors.onPrimary else colors.onSurfaceVariant,
                label="feedLabel")
            Surface(onClick={onSelect(key)},modifier=Modifier.weight(1f).semantics {
                this.selected=active;role=Role.Tab
            },shape=shape,color=Color.Transparent,contentColor=ink) {
                Row(Modifier.padding(horizontal=7.dp,vertical=14.dp),
                    horizontalArrangement=Arrangement.spacedBy(6.dp,Alignment.CenterHorizontally),verticalAlignment=Alignment.CenterVertically) {
                    Icon(icon,null,Modifier.size(18.dp))
                    Text(t(label),style=MaterialTheme.typography.labelMedium,maxLines=1,overflow=TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** The accent-tinted fill small controls sit on: tone instead of an outline. Glass supplies its own. */
@Composable
fun tonalFill(): Color {
    val scheme=MaterialTheme.colorScheme
    // The same tint reads far heavier on a light surface, and would outweigh the buttons it serves.
    return chromeFill(scheme.primary.copy(alpha=if(scheme.surface.luminance()>.5f) .07f else .14f))
}

/** Whether this skin outlines its surfaces. Everywhere else they separate by tone. */
@Composable
fun skinKeepsRim(): Boolean = LocalStoreStyle.current.floating

@Composable
fun HeaderAction(icon: ImageVector, label: String, onClick: ()->Unit) {
    if(yomiActive) { YomiHeaderButton(icon,t(label),onClick); return }
    Surface(onClick=onClick,shape=CircleShape,color=tonalFill(),modifier=Modifier.size(48.dp).glassControl(CircleShape)) {
        Box(contentAlignment=Alignment.Center) {Icon(icon,t(label),Modifier.size(20.dp),tint=MaterialTheme.colorScheme.primary)}
    }
}

/** A section's action ("See all", "Check now"): a small tonal pill beside its title. */
@Composable
fun SectionAction(label: String, onClick: ()->Unit, icon: ImageVector=Sym.ArrowForward, enabled: Boolean=true) {
    val shape=RoundedCornerShape(50)
    Surface(onClick=onClick,enabled=enabled,shape=shape,color=tonalFill(),modifier=Modifier.glassControl(shape)) {
        Row(Modifier.heightIn(min=36.dp).padding(start=14.dp,end=10.dp),horizontalArrangement=Arrangement.spacedBy(6.dp),verticalAlignment=Alignment.CenterVertically) {
            Text(label,style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary,maxLines=1)
            Icon(icon,null,Modifier.size(16.dp),tint=MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
fun ReferenceRepoCard(item: AppItem, onOpen: ()->Unit, featured: Boolean=false,
    showView: Boolean=false, saved: Boolean=false, onToggleSaved: (()->Unit)?=null,
    modifier: Modifier=Modifier, trailing: @Composable ()->Unit={}) {
    val colors=MaterialTheme.colorScheme
    val glass=LocalStoreStyle.current.floating
    val shape=LocalVyxelShapes.current.Card
    val background=if(featured && !glass) colors.primary.copy(alpha=.10f).compositeOver(colors.surfaceContainer) else colors.surfaceContainer
    Column(modifier.fillMaxWidth().glassSurface(background,shape).clip(shape)
        .then(if(featured) Modifier.drawBehind {
            drawCircle(colors.primary.copy(alpha=.07f),size.width*.52f,Offset(size.width*1.06f,-size.height*.25f))
            drawCircle(colors.primary.copy(alpha=.06f),size.width*.36f,Offset(size.width*1.1f,size.height*.64f))
        } else Modifier)
        .then(if(skinKeepsRim()) Modifier.border(1.dp,colors.outlineVariant.copy(alpha=if(featured) .85f else .35f),shape) else Modifier)
        .appCardClick(item,onOpen).padding(14.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement=Arrangement.spacedBy(13.dp),verticalAlignment=Alignment.Top) {
            AppIcon(item,size=if(featured) 60.dp else 52.dp,shared=true)
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Text(item.author?.takeIf {it.isNotBlank()}?.let {"$it / ${item.name}"} ?: item.source.displayName,
                    style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant,maxLines=1,overflow=TextOverflow.Ellipsis)
                Text(item.displayName,style=if(featured) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                    fontWeight=FontWeight.Bold,maxLines=2,overflow=TextOverflow.Ellipsis)
                if(LocalStoreDescriptions.current && item.displaySummary.isNotBlank()) Text(item.displaySummary,
                    style=MaterialTheme.typography.bodyMedium,color=colors.onSurfaceVariant,maxLines=2,overflow=TextOverflow.Ellipsis)
            }
            if(onToggleSaved!=null) {
                if(featured) Surface(shape=RoundedCornerShape(50),color=colors.primary.copy(alpha=.18f)) {
                    Text(t(if(item.promoLabel!=null) "Featured" else "Trending"),Modifier.padding(horizontal=8.dp,vertical=5.dp),
                        style=MaterialTheme.typography.labelSmall,color=colors.primary,maxLines=1)
                } else Surface(onClick=onToggleSaved,shape=CircleShape,color=tonalFill(),modifier=Modifier.size(40.dp)) {
                    Box(contentAlignment=Alignment.Center) {Icon(if(saved) Sym.Bookmark else Sym.BookmarkBorder,
                        t(if(saved) "Remove from favourites" else "Save to favourites"),Modifier.size(18.dp),tint=colors.primary)}
                }
            }
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(7.dp),verticalAlignment=Alignment.CenterVertically) {
                if(item.stars>0) {
                    Icon(Sym.Star,null,Modifier.size(17.dp),tint=Color(0xFFFFCE58))
                    Text(referenceCount(item.stars.toLong()),style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
                } else if(item.installs>0) {
                    Icon(Sym.Download,null,Modifier.size(16.dp),tint=colors.onSurfaceVariant)
                    Text(referenceCount(item.installs),style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
                }
                if(item.forks>0) {
                    Icon(Sym.CallSplit,null,Modifier.size(16.dp),tint=colors.onSurfaceVariant)
                    Text(referenceCount(item.forks.toLong()),style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
                }
                val language=item.categories.firstOrNull {it.equals("Kotlin",true)||it.equals("Java",true)}
                    ?: item.categories.firstOrNull() ?: item.source.displayName
                if(language!=item.source.displayName) Text(item.source.displayName,style=MaterialTheme.typography.labelSmall,color=colors.primary)
                Text(language,Modifier.clip(RoundedCornerShape(50)).background(colors.primary.copy(alpha=.12f))
                    .padding(horizontal=10.dp,vertical=5.dp),style=MaterialTheme.typography.labelSmall,maxLines=1)
            }
            CompositionLocalProvider(LocalInsideGlass provides glass) {trailing()}
            AppActionsButton(item)
            if(showView) Surface(onClick=onOpen,shape=RoundedCornerShape(50),
                modifier=Modifier.heightIn(min=48.dp),
                color=if(featured) colors.primary else colors.secondaryContainer,
                contentColor=if(featured) colors.onPrimary else colors.onSecondaryContainer) {
                Row(Modifier.padding(horizontal=14.dp,vertical=10.dp),horizontalArrangement=Arrangement.spacedBy(7.dp),verticalAlignment=Alignment.CenterVertically) {
                    Text(t("View"),style=MaterialTheme.typography.labelMedium)
                    Icon(Sym.ArrowForward,null,Modifier.size(16.dp))
                }
            }
        }
    }
}

private fun referenceCount(count: Long): String = when {
    count>=1_000_000 -> java.lang.String.format(java.util.Locale.ROOT,"%.1fM",count/1_000_000.0)
    count>=1_000 -> java.lang.String.format(java.util.Locale.ROOT,"%.1fK",count/1_000.0)
    else -> count.toString()
}

@Composable
fun ReferencePageHeader(title: String, subtitle: String, icon: ImageVector,
    actions: @Composable RowScope.()->Unit = {}) {
    if(yomiActive) {
        // Yomi: a large display title with its line beneath and the actions beside it, no badge.
        YomiHeader(t(title),Modifier.semantics {heading()},subtitle=t(subtitle).takeIf {it.isNotBlank()},actions=actions)
        return
    }
    Row(Modifier.fillMaxWidth().padding(bottom=6.dp),horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(15.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha=.12f)),contentAlignment=Alignment.Center) {
            Icon(icon,null,Modifier.size(22.dp),tint=MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Text(t(title),Modifier.semantics {heading()},style=MaterialTheme.typography.headlineLarge,fontWeight=FontWeight.Bold,
                maxLines=2,overflow=TextOverflow.Ellipsis)
            Text(t(subtitle),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines=2,overflow=TextOverflow.Ellipsis)
        }
        actions()
    }
}

@Composable
fun ReferenceActionTile(title: String, subtitle: String, icon: ImageVector, onClick: ()->Unit, modifier: Modifier=Modifier) {
    if(yomiActive) { Box(modifier) {GroupRow(icon,t(title),GroupPosition.Single,t(subtitle),onClick=onClick)}; return }
    StoreTile(onClick,modifier,shape=LocalVyxelShapes.current.Card) {
        Row(Modifier.padding(14.dp),horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically) {
            Icon(icon,null,Modifier.size(20.dp),tint=MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Text(t(title),style=MaterialTheme.typography.titleSmall,fontWeight=FontWeight.SemiBold)
                Text(t(subtitle),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=2,overflow=TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun ReferenceAppRow(item: AppItem, onClick: ()->Unit, trailing: @Composable ()->Unit={}) {
    val shape=LocalVyxelShapes.current.Card
    Row(Modifier.fillMaxWidth().glassSurface(MaterialTheme.colorScheme.surfaceContainer,shape).clip(shape)
        .clickable(onClick=onClick).padding(13.dp),horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically) {
        AppIcon(item,44.dp,shared=true)
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Text(item.displayName,style=MaterialTheme.typography.titleMedium,maxLines=1,overflow=TextOverflow.Ellipsis)
            Text(listOfNotNull(item.version,item.packageName?.takeIf {it.contains('.')}).joinToString(" · ").ifBlank {item.summary},
                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=1,overflow=TextOverflow.Ellipsis)
            if(!item.isDeviceOnly) Text(listOfNotNull(item.source.displayName,item.author?.takeIf {it.isNotBlank()}).joinToString(" · "),
                style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary,maxLines=1,overflow=TextOverflow.Ellipsis)
        }
        CompositionLocalProvider(LocalInsideGlass provides LocalStoreStyle.current.floating) {trailing()}
    }
}

@Composable
fun ReferenceDetailHero(item: AppItem) {
    StoreCard(Modifier.fillMaxWidth(),MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(horizontalArrangement=Arrangement.spacedBy(15.dp),verticalAlignment=Alignment.CenterVertically) {
            AppIcon(item,72.dp,shared=true)
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Text(item.displayName,style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
                Text(item.author ?: item.source.displayName,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.primary)
                Text(listOfNotNull(item.version,item.source.displayName).joinToString(" · "),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if(item.displaySummary.isNotBlank()) Text(item.displaySummary,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=3,overflow=TextOverflow.Ellipsis)
        item.sourceCodeUrl?.takeIf {item.source.isRepoHost}?.let {Text(it.removePrefix("https://"),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
        item.packageName?.takeIf {it.contains('.')}?.let {Text(it,style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
    }
}
