package com.vythera.vyxelapps.store

import com.vythera.vyxelapps.expressive.ui.theme.Sym
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.model.Platform
import com.vythera.vyxelapps.expressive.data.model.SourceId
import com.vythera.vyxelapps.expressive.ui.components.AppIcon
import com.vythera.vyxelapps.expressive.ui.openUrl
import com.vythera.vyxelapps.expressive.ui.readableText
import com.vythera.vyxelapps.i18n.t
import android.content.Context
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import coil3.request.ImageRequest

// ─────────────────────────────────────────────────────────────────────────────
//  Explore, laid out the way the big stores lay out discovery: one search pill
//  that owns the filters, categories as round bubbles, an editorial carousel,
//  ranked charts in columns of three, a row of new arrivals, then the long list.
//  Every surface is a StoreTile, so glass skins get real liquid glass.
// ─────────────────────────────────────────────────────────────────────────────

/** One category as Explore shows it: how many apps, and a few faces from it. */
class BentoCategory(val label: String, val icon: ImageVector, val count: Int, val faces: List<AppItem>)

/** Search as the page's front door, with the platform and source filters behind one button. */
@Composable
fun ExploreSearchPill(appCount: Int, activeFilters: Int, onSearch: () -> Unit, onFilters: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    StoreTile(onSearch, Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(50)) {
        Row(Modifier.padding(start = 18.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Sym.Search, null, Modifier.size(22.dp), tint = scheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            Text(t("Search {n} apps").replace("{n}", "%,d".format(appCount)), Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            BadgedBox(badge = { if (activeFilters > 0) Badge { Text("$activeFilters") } }) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(scheme.primary.copy(alpha = .16f)).clickable(onClick = onFilters),
                    contentAlignment = Alignment.Center) {
                    Icon(Sym.Tune, t("Filters"), Modifier.size(20.dp), tint = scheme.primary)
                }
            }
        }
    }
}

/** Categories as round, tinted bubbles with a label under each — the stores' category row. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CategoryBubbles(categories: List<BentoCategory>, selected: String, allKey: String, trendingKey: String,
    trendingLabel: String, developerKey: String? = null, onSelect: (String) -> Unit) {
    val entries = buildList {
        add(Triple(allKey, t("All"), Sym.Apps))
        // Second, so it is on screen without scrolling the row.
        if (developerKey != null) add(Triple(developerKey, t("More from dev"), Sym.AutoAwesome))
        add(Triple(trendingKey, trendingLabel, Sym.LocalFireDepartment))
        categories.forEach { add(Triple(it.label, t(it.label), it.icon)) }
    }
    // Expressive's shape library in the theme's own tones, instead of a rainbow of circles.
    val shapes = listOf(MaterialShapes.Cookie9Sided, MaterialShapes.Clover4Leaf, MaterialShapes.Sunny, MaterialShapes.Pentagon,
            MaterialShapes.Cookie6Sided, MaterialShapes.Arch, MaterialShapes.Gem, MaterialShapes.SoftBurst).map { it.toShape() }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 2.dp)) {
        items(entries.size, key = { entries[it].first }) { index ->
            val (key, label, icon) = entries[index]
            val active = key == selected
            val scheme = MaterialTheme.colorScheme
            val fill by animateColorAsState(if (active) scheme.primary else scheme.secondaryContainer, label = "bubbleFill")
            val ink by animateColorAsState(if (active) scheme.onPrimary else scheme.onSecondaryContainer, label = "bubbleInk")
            val turn by androidx.compose.animation.core.animateFloatAsState(if (active) 45f else 0f,
                androidx.compose.animation.core.spring(.6f, 300f), label = "bubbleTurn")
            Column(Modifier.width(70.dp).clip(RoundedCornerShape(16.dp)).clickable { onSelect(key) }.padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(58.dp), contentAlignment = Alignment.Center) {
                    // The shape turns a little when picked; the icon stays upright.
                    Box(Modifier.matchParentSize().graphicsLayer { rotationZ = turn }.clip(shapes[index % shapes.size]).background(fill))
                    Icon(icon, null, Modifier.size(24.dp), tint = ink)
                }
                Text(label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, maxLines = 2,
                    overflow = TextOverflow.Ellipsis, fontWeight = if (active) FontWeight.Bold else null,
                    color = if (active) scheme.primary else scheme.onSurface, lineHeight = 13.sp)
            }
        }
    }
}

private const val HERO_PREFS = "explore_hero"

/**
 * The seed for the Explore hero photos: the date plus how many times Explore has been
 * refreshed that day, so each day opens on a new photo and a refresh brings another.
 * Kept on disk so a restart (or no connection) shows the photo already cached.
 */
fun exploreHeroSeed(context: Context): String {
    val prefs = context.getSharedPreferences(HERO_PREFS, Context.MODE_PRIVATE)
    val today = java.time.LocalDate.now().toString()
    val count = if (prefs.getString("day", null) == today) prefs.getInt("count", 0) else 0
    return "$today-$count"
}

/** Moves the hero to the next photo for today, and returns its seed. */
fun nextExploreHeroSeed(context: Context): String {
    val prefs = context.getSharedPreferences(HERO_PREFS, Context.MODE_PRIVATE)
    val today = java.time.LocalDate.now().toString()
    val count = (if (prefs.getString("day", null) == today) prefs.getInt("count", 0) else 0) + 1
    prefs.edit().putString("day", today).putInt("count", count).apply()
    return "$today-$count"
}

/**
 * The editorial carousel: one large card per app over a wallpaper photo from Lorem
 * Picsum (Unsplash photos, free to use, no key), chosen by [photoSeed].
 */
@Composable
fun FeaturedPager(apps: List<AppItem>, onOpen: (AppItem) -> Unit, photoSeed: String) {
    val context = androidx.compose.ui.platform.LocalContext.current
    if (apps.isEmpty()) return
    val pager = rememberPagerState { apps.size }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HorizontalPager(pager, pageSpacing = 12.dp, contentPadding = PaddingValues(end = 28.dp)) { page ->
            val item = apps[page]
            val shape = RoundedCornerShape(28.dp)
            Box(Modifier.fillMaxWidth().height(214.dp).clip(shape).background(MaterialTheme.colorScheme.primary.copy(alpha = .35f))
                .clickable { onOpen(item) }) {
                // One photo per card. The fixed size keeps the cache key stable, so the
                // photo comes straight from disk offline; on failure the tonal fill shows.
                val photo = remember(photoSeed, page) {
                    ImageRequest.Builder(context).data("https://picsum.photos/seed/vyxel-$photoSeed-$page/1080/720")
                        .size(1080, 720).build()
                }
                AsyncImage(photo, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                // Darkest at the foot where the name sits, a little at the top for the label,
                // so white text reads on any photo in either theme.
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = .38f), .35f to Color.Black.copy(alpha = .12f), 1f to Color.Black.copy(alpha = .82f))))
                Column(Modifier.matchParentSize().padding(18.dp)) {
                    Text(t("Featured"), style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = .9f), fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        AppIcon(item, 60.dp, Modifier.border(2.dp, Color.White.copy(alpha = .7f), com.vythera.vyxelapps.expressive.ui.components.AppIconShape))
                        Column(Modifier.weight(1f)) {
                            Text(item.displayName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                                color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(remember(item.id, item.displaySummary) { item.displaySummary.readableText() }, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = .85f),
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(item.source.displayName, style = MaterialTheme.typography.labelMedium, color = Color.White,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = .18f)).padding(horizontal = 10.dp, vertical = 4.dp))
                        if (item.stars > 0) {
                            Icon(Sym.Star, null, Modifier.size(15.dp), tint = Color(0xFFFFC107))
                            Text(compactCount(item.stars.toLong()), style = MaterialTheme.typography.labelMedium, color = Color.White)
                        }
                        Spacer(Modifier.weight(1f))
                        // Vythera's own apps go to Google Play; everything else to its page.
                        val play = item.developerPlayUrl()
                        Text(if (play != null) t("Google Play") else t("View"), style = MaterialTheme.typography.labelLarge, color = Color.Black, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White)
                                .clickable { if (play != null) context.openUrl(play) else onOpen(item) }.padding(horizontal = 16.dp, vertical = 7.dp))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            repeat(apps.size) { i ->
                val active = i == pager.currentPage
                val width by animateDpAsState(if (active) 22.dp else 7.dp, label = "dot")
                val color by animateColorAsState(if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = .25f), label = "dotColor")
                Box(Modifier.padding(horizontal = 3.dp).height(7.dp).width(width).clip(RoundedCornerShape(50)).background(color))
            }
        }
    }
}

@Composable
private fun chartArrowColors() = IconButtonDefaults.iconButtonColors(containerColor = tonalFill(), contentColor = MaterialTheme.colorScheme.primary,
    disabledContainerColor = chromeFill(MaterialTheme.colorScheme.onSurface.copy(alpha = .05f)), disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = .3f))

/** A section title with an optional "See all". */
@Composable
fun ExploreSectionTitle(title: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        if (action != null) SectionAction(action, onAction)
    }
}

/** Ranked charts in columns of three that swipe sideways, numbers set large. */
@Composable
fun TopCharts(apps: List<AppItem>, onOpen: (AppItem) -> Unit) {
    if (apps.isEmpty()) return
    val pages=remember(apps) {apps.chunked(3)}
    val pager=rememberPagerState(pageCount={pages.size})
    val scope=rememberCoroutineScope()
    Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
    HorizontalPager(state=pager,modifier=Modifier.fillMaxWidth().heightIn(min=232.dp),pageSpacing=12.dp) {page ->
        Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        pages[page].forEachIndexed {row,item ->
            Row(Modifier.fillMaxWidth().heightIn(min=72.dp).clip(RoundedCornerShape(18.dp)).clickable { onOpen(item) }
                .padding(vertical=8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${page*3+row+1}", Modifier.width(30.dp), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
                AppIcon(item, 48.dp, shared = true)
                Column(Modifier.weight(1f)) {
                    Text(item.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    // Source and stars: a repo's first topic is usually just "android".
                    Text(listOfNotNull(item.source.displayName, item.stars.takeIf { it > 0 }?.let { "★ " + compactCount(it.toLong()) }).joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        }
    }
    if(pages.size>1) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End,verticalAlignment=Alignment.CenterVertically) {
        Text("${pager.currentPage+1} / ${pages.size}",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
        IconButton(onClick={scope.launch {pager.animateScrollToPage((pager.currentPage-1).coerceIn(0,(pager.pageCount-1).coerceAtLeast(0)))}},enabled=pager.currentPage>0,colors=chartArrowColors()) {
            Icon(Sym.ArrowBack,t("Previous chart page"))
        }
        IconButton(onClick={scope.launch {pager.animateScrollToPage((pager.currentPage+1).coerceIn(0,(pager.pageCount-1).coerceAtLeast(0)))}},enabled=pager.currentPage<pages.lastIndex,colors=chartArrowColors()) {
            Icon(Sym.ArrowForward,t("Next chart page"))
        }
    }
    }
}

/** New arrivals as tall cards: the icon, the name, and what it is for. */
@Composable
fun NewArrivals(apps: List<AppItem>, onOpen: (AppItem) -> Unit) {
    if (apps.isEmpty()) return
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(apps, key = { "new:" + it.id }) { item ->
            StoreTile({ onOpen(item) }, Modifier.width(148.dp).height(196.dp), shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.Top) {
                        AppIcon(item, 52.dp, shared = true)
                        Spacer(Modifier.weight(1f))
                        Text(t("New"), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primary.copy(alpha = .14f)).padding(horizontal = 7.dp, vertical = 3.dp))
                    }
                    Text(item.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(remember(item.id, item.displaySummary) { item.displaySummary.readableText() }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 4, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Sources, modules and a random app as three small pills. */
@Composable
fun ExploreShortcuts(onSources: () -> Unit, onModules: () -> Unit, onSurprise: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ShortcutPill(Sym.Public, t("Sources"), Modifier.weight(1f), onSources)
        ShortcutPill(Sym.Extension, t("Modules"), Modifier.weight(1f), onModules)
        ShortcutPill(Sym.Casino, t("Surprise"), Modifier.weight(1f), onSurprise)
    }
}

@Composable
private fun ShortcutPill(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    StoreTile(onClick, modifier.height(48.dp), shape = RoundedCornerShape(50)) {
        Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(28.dp).background(tonalFill(), CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Platform and source filters, out of the page and into one sheet. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExploreFilterSheet(platform: String?, source: String?, sources: List<SourceId>,
    onPlatform: (String?) -> Unit, onSource: (String?) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = dialogContainerColor()) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(t("Filters"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Eyebrow(t("PLATFORM"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceToggle(platform == null, { onPlatform(null) }, label = { Text(t("All platforms")) }, leadingIcon = { Icon(Sym.Devices, null, Modifier.size(18.dp)) })
                Platform.entries.filter { it != Platform.Module }.forEach { p ->
                    ChoiceToggle(platform == p.name, { onPlatform(p.name) }, label = { Text(t(p.name)) },
                        leadingIcon = { Icon(when (p) { Platform.Android -> Sym.Android; Platform.Windows -> Sym.DesktopWindows; else -> Sym.Computer }, null, Modifier.size(18.dp)) })
                }
            }
            Eyebrow(t("SOURCE"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceToggle(source == null, { onSource(null) }, label = { Text(t("All sources")) })
                sources.forEach { s -> ChoiceToggle(source == s.name, { onSource(s.name) }, label = { Text(s.displayName) }) }
            }
            if (platform != null || source != null) TextButton(onClick = { onPlatform(null); onSource(null) }) {
                Icon(Sym.RestartAlt, null); Spacer(Modifier.width(6.dp)); Text(t("Reset filters"))
            }
        }
    }
}

/**
 * Three apps as one bento row. The rhythm alternates — a tall tile with two stacked
 * beside it, then mirrored — so the list reads as a mosaic instead of a column of
 * identical cards; a remainder of one or two shares a single wide row.
 */
@Composable
fun AppBentoRow(apps: List<AppItem>, rowIndex: Int, onOpen: (AppItem) -> Unit) {
    val gap = 10.dp
    when (apps.size) {
        3 -> Row(Modifier.fillMaxWidth().height(268.dp), horizontalArrangement = Arrangement.spacedBy(gap)) {
            val tall = @Composable { AppBentoTile(apps[0], tall = true, Modifier.weight(1f).fillMaxHeight()) { onOpen(apps[0]) } }
            val pair = @Composable {
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(gap)) {
                    AppBentoTile(apps[1], tall = false, Modifier.weight(1f).fillMaxWidth()) { onOpen(apps[1]) }
                    AppBentoTile(apps[2], tall = false, Modifier.weight(1f).fillMaxWidth()) { onOpen(apps[2]) }
                }
            }
            if (rowIndex % 2 == 0) { tall(); pair() } else { pair(); tall() }
        }
        else -> Row(Modifier.fillMaxWidth().height(129.dp), horizontalArrangement = Arrangement.spacedBy(gap)) {
            apps.forEachIndexed { i, app ->
                AppBentoTile(app, tall = false, Modifier.weight(if (apps.size == 2 && i == 0) 1.4f else 1f).fillMaxHeight()) { onOpen(app) }
            }
        }
    }
}

@Composable
private fun AppBentoTile(item: AppItem, tall: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    StoreTile(onClick, modifier, shape = RoundedCornerShape(26.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(if (tall) 8.dp else 4.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                AppIcon(item, if (tall) 64.dp else 40.dp, shared = true)
                Spacer(Modifier.weight(1f))
                if (item.stars > 0) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Icon(Sym.Star, null, Modifier.size(13.dp), tint = Color(0xFFFFC107))
                    Text(compactCount(item.stars.toLong()), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                }
            }
            if (tall) Spacer(Modifier.weight(1f))
            Text(item.displayName, style = if (tall) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(remember(item.id, item.displaySummary) { item.displaySummary.readableText() }, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
                maxLines = if (tall) 3 else 1, overflow = TextOverflow.Ellipsis)
            if (tall) Text(item.source.displayName, style = MaterialTheme.typography.labelMedium, color = scheme.primary,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(scheme.primary.copy(alpha = .14f)).padding(horizontal = 9.dp, vertical = 4.dp))
        }
    }
}

private fun compactCount(n: Long): String = when {
    n >= 1_000_000 -> "%.1fM".format(n / 1_000_000.0).replace(".0M", "M")
    n >= 1_000 -> "%.1fK".format(n / 1_000.0).replace(".0K", "K")
    else -> n.toString()
}
