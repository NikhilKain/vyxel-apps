package com.vythera.vyxelapps.store

import com.vythera.vyxelapps.expressive.ui.theme.Sym
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.vythera.vyxelapps.R
import com.vythera.vyxelapps.googleFontCache
import com.vythera.vyxelapps.googleFontNames
import com.vythera.vyxelapps.loadGoogleFont
import com.vythera.vyxelapps.i18n.t
import kotlinx.coroutines.launch

val bundledStoreFonts = linkedMapOf(
    "Google Sans Flex" to R.font.vyxel_google_sans_flex,
    "Inter" to R.font.vyxel_inter,
    "Roboto" to R.font.vela_roboto,
    "Nunito" to R.font.komi_nunito,
    "Figtree" to R.font.vela_figtree,
    "Instrument Sans" to R.font.vela_instrument_sans,
    "Space Grotesk" to R.font.vela_space,
    "Chakra Petch" to R.font.vela_chakra,
    "Unbounded" to R.font.vela_unbounded,
    "Instrument Serif" to R.font.vela_instrument_serif,
    "Orbitron" to R.font.orbitron_variable,
    "Share Tech Mono" to R.font.share_tech_mono,
    "Aqua Grotesque" to R.font.vyxel_aqua_grotesque,
    "Kilo" to R.font.kilo,
    "Chococooky" to R.font.chococooky,
)
private val READABLE_FONTS = listOf("Default", "Inter", "Roboto", "Nunito", "Figtree", "Instrument Sans", "Space Grotesk")
private val systemStoreFonts = listOf("System", "Serif", "Monospace", "Cursive", "Roboto Condensed", "Roboto Medium", "Roboto Light", "Roboto Thin", "Roboto Black")
val storeFontNames: List<String> = (listOf("Default") + bundledStoreFonts.keys + systemStoreFonts + googleFontNames).distinct()

fun storeFontLabel(name: String) = if(name=="Default") "Theme default" else name
fun storeFontIsLocal(name: String) = name=="Default" || name in bundledStoreFonts || name in systemStoreFonts
/** Google Sans Flex is one variable file: each weight is an axis setting, not a separate font. */
val GoogleSansFlex: FontFamily by lazy {
    FontFamily(listOf(300, 400, 500, 600, 700, 800, 900).map { w ->
        Font(R.font.vyxel_google_sans_flex, androidx.compose.ui.text.font.FontWeight(w),
            variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(androidx.compose.ui.text.font.FontVariation.weight(w)))
    })
}

private val bundledFamilies by lazy {bundledStoreFonts.mapValues {(_,resource)->FontFamily(Font(resource))}}

fun storeFontFamily(name: String): FontFamily = when (name) {
    "Default", "Google Sans Flex" -> GoogleSansFlex
    else -> bundledFamilies[name] ?: com.vythera.vyxelapps.fontFamilyFor(name)
}

/**
 * The font card as a type specimen: the current face set large, then a strip of "Aa"
 * tiles each drawn in its own face, so choosing is comparing rather than reading names.
 * The full catalogue (system and Google fonts) stays one tap away behind "More fonts".
 */
@Composable
fun FontPreference(selected: String, onSelect: (String)->Unit) {
    var open by remember {mutableStateOf(false)}
    val scheme=MaterialTheme.colorScheme
    // Text faces only. Display fonts (Orbitron, Kilo, Chococooky…) set a whole app in a
    // headline face and read as broken, so they live behind "More fonts" instead.
    val strip=remember(selected) {READABLE_FONTS.let {if(selected in it) it else listOf(selected)+it}}
    Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text(t("The quick brown fox jumps over the lazy dog"),style=MaterialTheme.typography.bodyLarge,
            fontFamily=storeFontFamily(selected),color=scheme.onSurfaceVariant,maxLines=1,
            overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        val listState=rememberLazyListState()
        LaunchedEffect(Unit) {strip.indexOf(selected).takeIf {it>0}?.let {listState.scrollToItem(it)}}
        LazyRow(state=listState,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            items(strip,key={it}) {name -> SpecimenTile(name,name==selected) {onSelect(name)}}
            item(key="more") {SpecimenTile(null,false) {open=true}}
        }
    }
    if(open) FontPicker(selected,onSelect,{open=false})
}

@Composable
private fun SpecimenTile(name: String?, selected: Boolean, onClick: ()->Unit) {
    val scheme=MaterialTheme.colorScheme
    val shape=RoundedCornerShape(20.dp)
    Column(Modifier.width(76.dp).height(80.dp).clip(shape)
        .background(if(selected) scheme.primaryContainer else quietFill())
        .border(if(selected) 2.dp else 1.dp,if(selected) scheme.primary else scheme.outlineVariant.copy(alpha=.4f),shape)
        .clickable(onClick=onClick).padding(10.dp),verticalArrangement=Arrangement.SpaceBetween) {
        if(name==null) {
            Icon(Sym.Add,null,Modifier.size(24.dp),tint=scheme.primary)
            Text(t("More fonts"),style=MaterialTheme.typography.labelMedium,maxLines=2)
        } else {
            Row(verticalAlignment=Alignment.Top) {
                Text("Aa",Modifier.weight(1f),fontFamily=storeFontFamily(name),style=MaterialTheme.typography.titleLarge,
                    color=if(selected) scheme.onPrimaryContainer else scheme.onSurface,maxLines=1)
                if(selected) Icon(Sym.CheckCircle,t("Selected"),Modifier.size(16.dp),tint=scheme.primary)
            }
            Text(if(name=="Default") t("Default") else name,style=MaterialTheme.typography.labelMedium,maxLines=1,
                overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                color=if(selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun FontPicker(selected: String, onSelect: (String)->Unit, onDismiss: ()->Unit) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var query by remember {mutableStateOf("")}
    var loading by remember {mutableStateOf<String?>(null)}
    var error by remember {mutableStateOf<String?>(null)}
    ModalBottomSheet(onDismissRequest=onDismiss,containerColor=dialogContainerColor()) {
        Column(Modifier.fillMaxWidth().padding(horizontal=20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text(t("Choose font"),style=MaterialTheme.typography.headlineSmall)
            Text(t("Bundled fonts work offline. More fonts download when selected and are saved on this phone."),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(query,{query=it},Modifier.fillMaxWidth(),singleLine=true,placeholder={Text(t("Search fonts"))},leadingIcon={Icon(Sym.Search,null)})
            error?.let {Text(t(it),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.error)}
            LazyColumn(Modifier.fillMaxWidth().heightIn(max=450.dp),contentPadding=PaddingValues(bottom=32.dp)) {
                items(storeFontNames.filter {storeFontLabel(it).contains(query.trim(),true)},key={it}) {name ->
                    val local=storeFontIsLocal(name)
                    val ready=local || googleFontCache.containsKey(name)
                    Row(Modifier.fillMaxWidth().clickable(enabled=loading==null) {
                        if(ready) {onSelect(name);onDismiss()}
                        else scope.launch {
                            loading=name;error=null
                            loadGoogleFont(context,name)
                            if(googleFontCache.containsKey(name)) {onSelect(name);onDismiss()}
                            else error="Couldn't download this font. Check your connection or choose a bundled font."
                            loading=null
                        }
                    }.padding(vertical=10.dp),horizontalArrangement=Arrangement.spacedBy(14.dp),verticalAlignment=Alignment.CenterVertically) {
                        // The face itself, not its name, is what is being chosen.
                        Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp))
                            .background(if(selected==name) MaterialTheme.colorScheme.primaryContainer else quietFill()),
                            contentAlignment=Alignment.Center) {
                            if(ready) Text("Ag",fontFamily=storeFontFamily(name),style=MaterialTheme.typography.titleLarge)
                            else Icon(Sym.CloudDownload,null,Modifier.size(20.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                            Text(t(storeFontLabel(name)),style=MaterialTheme.typography.titleMedium,
                                fontFamily=if(ready) storeFontFamily(name) else MaterialTheme.typography.titleMedium.fontFamily)
                            Text(t(when {name=="Default" -> "Google Sans Flex"
                                local -> "Available offline";ready -> "Downloaded";else -> "Download on selection"}),
                                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        when {
                            loading==name -> LoadingIndicator(Modifier.size(28.dp))
                            selected==name -> Icon(Sym.CheckCircle,t("Selected"),tint=MaterialTheme.colorScheme.primary)
                            !ready -> Icon(Sym.Download,t("Download font"),tint=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant.copy(alpha=.4f))
                }
            }
        }
    }
}
