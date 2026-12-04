package com.vythera.vyxelapps.store.features

import com.vythera.vyxelapps.store.groupRowSurface
import com.vythera.vyxelapps.store.GroupToggleRow
import com.vythera.vyxelapps.store.GroupPosition
import com.vythera.vyxelapps.expressive.ui.theme.Sym
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import kotlinx.coroutines.launch
import com.vythera.vyxelapps.expressive.ui.theme.glassControl
import com.vythera.vyxelapps.expressive.ui.theme.glassButtonColors

import coil3.compose.AsyncImage

import androidx.compose.ui.layout.ContentScale

import androidx.compose.material3.Slider

import androidx.compose.animation.animateColorAsState
import com.vythera.vyxelapps.expressive.ui.theme.glassActionFill
import com.vythera.vyxelapps.expressive.ui.theme.glassActionInk
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Image
import androidx.compose.ui.platform.LocalContext
import com.vythera.vyxelapps.expressive.ui.theme.VyxelSkin
import com.vythera.vyxelapps.expressive.ui.theme.palette
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Forum
import com.vythera.vyxelapps.expressive.ui.openUrl
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import com.vythera.vyxelapps.i18n.t
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.vythera.vyxelapps.expressive.data.Settings
import com.vythera.vyxelapps.expressive.ui.formatSize
import com.vythera.vyxelapps.expressive.ui.theme.MotionIntensity
import com.vythera.vyxelapps.expressive.ui.theme.ThemeMode
import com.vythera.vyxelapps.expressive.ui.theme.VyxelMotion
import com.vythera.vyxelapps.expressive.ui.theme.glassSurface

@Composable
fun StoreOptionsContent(
    settings: Settings,
    cacheSize: Long,
    tokenRejected: Boolean,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onThemeMode: (ThemeMode) -> Unit,
    onDynamicColor: (Boolean) -> Unit,
    onMotionIntensity: (MotionIntensity) -> Unit,
    onSoftLight: (Boolean) -> Unit = {},
    onShowDesktopSources: (Boolean) -> Unit,
    onGithubToken: (String) -> Unit,
    onClearCache: () -> Unit,
    contentPadding: PaddingValues,
    listState: LazyListState,
    /** Header line for the offline catalogue card; see OfflineCatalogPanel. */
    offlineSummary: String = "",
    apkMirrorKeyPresent: Boolean = false,
    onApkMirrorKey: (String) -> Unit = {},
    onApkMirrorOpen: (String) -> Unit = {},
    /** The offline catalogue controls, supplied by the shell that owns the view model. */
    offlinePanel: (@Composable () -> Unit)? = null,
    /** Cloud backup status (Google account), supplied by the shell that owns the account. */
    syncCard: (@Composable () -> Unit)? = null,
    /** Settings → About: the "Check for updates" control, supplied by the shell that owns the app model. */
    updateCheck: (@Composable () -> Unit)? = null,
    onSkin: (VyxelSkin) -> Unit = {},
    /**
     * The nav bar's own glass trio.
     *
     * Separate from the tile sliders above because the floating bar sits over content
     * rather than over the wallpaper, and wants a heavier blur than a card does.
     * Classic has had these since the theme shipped; only the tile trio was ported.
     */
    glassNavBlur: Float = 7f,
    glassNavEdge: Float = 1f,
    glassNavRefraction: Float = 1f,
    glassNavEnabled: Boolean = true,
    glassNavBlurEnabled: Boolean = true,
    glassNavEdgeEnabled: Boolean = true,
    glassNavRefractionEnabled: Boolean = true,
    onGlassNavEnabled: (Boolean) -> Unit = {},
    onGlassNavBlurEnabled: (Boolean) -> Unit = {},
    onGlassNavEdgeEnabled: (Boolean) -> Unit = {},
    onGlassNavRefractionEnabled: (Boolean) -> Unit = {},
    onGlassNavBlur: (Float) -> Unit = {},
    onGlassNavEdge: (Float) -> Unit = {},
    onGlassNavRefraction: (Float) -> Unit = {},
    /** Current language name, as stored in Classic's shared settings. */
    language: String = "English",
    onLanguage: (String) -> Unit = {},
    /** Opens Classic's custom-repo manager; Expressive had no entry point to it. */
    onManageRepos: () -> Unit = {},
    customRepoCount: Int = 0,
    /** Opens Classic's profile screen — favourites, browse history, rollback. */
    onOpenLibrary: () -> Unit = {},
    /** Opens the Sources screen, which used to be a tab of its own. */
    onOpenSources: () -> Unit = {},
    onOpenUpdatePreferences: (() -> Unit)? = null,
    onAutoUpdateEnabled: ((Boolean) -> Unit)? = null,
    onOpenHelp: (() -> Unit)? = null,
    favouriteCount: Int = 0,
    /**
     * Whether pre-release builds are offered. Lives in Classic's shared settings and
     * gates version selection in both shells, so it belongs on both settings screens.
     */
    showPreReleases: Boolean = false,
    onShowPreReleases: (Boolean) -> Unit = {},
    /** Restores every app the user has hidden from search and the home screen. */
    onClearHidden: () -> Unit = {},
    /** Root state, for the module installer. Probed only when the user asks. */
    rootManager: com.vythera.vyxelapps.root.RootManager =
        com.vythera.vyxelapps.root.RootManager.None,
    rootChecking: Boolean = false,
    onCheckRoot: () -> Unit = {},
    /** The accent from the colour wheel, shared with Classic; null follows the scheme. */
    accent: androidx.compose.ui.graphics.Color? = null,
    onAccent: (androidx.compose.ui.graphics.Color?) -> Unit = {},
    /** Browsing preferences that used to sit on the profile page. */
    onSafeSearch: (Boolean) -> Unit = {},
    onSearchTopShortcut: (Boolean) -> Unit = {},
    onFetchAllSources: (Boolean) -> Unit = {},
    onShowDescriptions: (Boolean) -> Unit = {},
    onUpdateAlerts: (() -> Unit)? = null,
    onOpenProfile: (() -> Unit)? = null,
    fontName: String = "Default",
    onFont: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var token by remember(settings.githubToken) { mutableStateOf(settings.githubToken) }
    val s = com.vythera.vyxelapps.LocalStrings.current
    val xs = com.vythera.vyxelapps.expressive.ui.LocalExpressiveStrings.current
    val ctx = LocalContext.current
    val activeSkin = com.vythera.vyxelapps.expressive.ui.theme.LocalVyxelSkin.current
    val showAccent = activeSkin.supportsAccent && !settings.dynamicColor
    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val keyboard=LocalSoftwareKeyboardController.current
    val focus=LocalFocusManager.current
    val translator=com.vythera.vyxelapps.i18n.LocalTr.current
    fun matches(keywords: String, vararg labels: String): Boolean {
        val needle=query.trim()
        return needle.isEmpty() || keywords.contains(needle,true) || labels.any {translator(it).contains(needle,true)}
    }
    val profileMatches=matches("profile account backup personal","Profile settings","Account","Backup")
    val appearanceMatches=matches("appearance font fonts typeface typography themes look glass dock mode dark amoled display size accent color colour motion animation widgets light soft softer brightness",
        "Appearance","Font","Themes","Liquid glass","Nav Bar","Motion","Accent colour","Display size","Softer light surfaces")
    val storeMatches=matches("store sources repositories library favourites browsing desktop prereleases descriptions safe search hidden back to top",
        "Store","App sources","Repositories","Favourites","Hidden apps","Search back-to-top button")
    val installationMatches=matches("installation shizuku root device alerts notifications github token pat apkmirror parse key updates",
        "Installation","Notifications","GitHub token","Device")
    val updatesMatch = onAutoUpdateEnabled != null &&
        matches("app updates auto-update apps automatic updates wifi wi-fi", "Auto-update apps", "Update preferences")
    val dataMatches=matches("data storage cache offline network mirrors proxy backup export import cloud sync help support community telegram about github code repo contribute",
        "Data & connections","Storage","Offline catalogue","Network & mirrors","Backup","Community","About","Source code")
    var languageDialog by remember { mutableStateOf(false) }
    val jumpScope = androidx.compose.runtime.rememberCoroutineScope()
    // Positions of the cards the setup summary jumps to, counted the way the list below
    // lays them out while no search is typed (the summary only shows then).
    val fontIndex = 2 + (if (onOpenProfile != null) 1 else 0) + 2
    // font, dock, light/dark mode, display size, [accent], motion
    val modeIndex = fontIndex + 2
    val motionIndex = modeIndex + 2 + (if (showAccent) 1 else 0)
    fun jumpTo(index: Int) { jumpScope.launch { listState.animateScrollToItem(index) } }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 22.dp,
            end = 22.dp,
            top = contentPadding.calculateTopPadding() + 16.dp,
            bottom = contentPadding.calculateBottomPadding() + 32.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // Same header as Today and Explore. Language sits up here, in reach of someone
        // who can't read the language the app is currently in.
        item(key = "title") {
            com.vythera.vyxelapps.store.ReferencePageHeader("Settings","Make Vyxel Apps yours",Sym.Settings) {
                com.vythera.vyxelapps.store.ExpressiveTonalButton(onClick = { languageDialog = true }, modifier = Modifier.glassControl(),
                    colors = glassButtonColors(androidx.compose.material3.ButtonDefaults.filledTonalButtonColors())) {
                    Icon(Sym.Translate, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(com.vythera.vyxelapps.i18n.nativeLanguageName(language), maxLines = 1)
                }
            }
        }

        item(key = "settings-search") {
            // Yomi searches in an outlined pill; the other skins keep their rounded field.
            val fieldShape = if (com.vythera.vyxelapps.store.yomiActive) CircleShape else RoundedCornerShape(18.dp)
            androidx.compose.material3.OutlinedTextField(query,{query=it},Modifier.fillMaxWidth().glassControl(fieldShape),
                placeholder={Text(t("Search settings"))},singleLine=true,shape=fieldShape,
                keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),
                keyboardActions=KeyboardActions(onSearch={keyboard?.hide();focus.clearFocus()}),
                leadingIcon={Icon(Sym.Search,null)},
                trailingIcon={if(query.isNotBlank()) androidx.compose.material3.IconButton(onClick={query=""}) {Icon(Sym.Close,t("Clear"))}})
        }
        if(onOpenProfile!=null && profileMatches) item(key="profile") {
            com.vythera.vyxelapps.store.ReferenceActionTile("Profile settings","Account, backup and personal details",Sym.AccountCircle,onOpenProfile)
        }
        if (query.isBlank()) item(key = "summary") {
            com.vythera.vyxelapps.store.SetupSummary(
                theme = xs.skinDefault,
                font = com.vythera.vyxelapps.store.storeFontLabel(fontName),
                language = language,
                motion = when (settings.motionIntensity) {
                    MotionIntensity.Calm -> xs.motionCalm
                    MotionIntensity.Balanced -> xs.motionBalanced
                    MotionIntensity.Expressive -> xs.motionExpressive
                },
                onTheme = { jumpTo(modeIndex) },
                onFont = { jumpTo(fontIndex) },
                onLanguage = { languageDialog = true },
                onMotion = { jumpTo(motionIndex) },
            )
        }
        // ── Look ─────────────────────────────────────────────────────────────
        if (appearanceMatches) {
            item(key="heading-Palette") { PreferenceHeading("Appearance","Themes, colour and motion",Sym.Palette) }
            item(key="font") {
                SettingsCard(t("Font"),Sym.TextFields) {com.vythera.vyxelapps.store.FontPreference(fontName,onFont)}
            }
            // Dock effects can be disabled independently of the page's theme.
            item(key = "glassnav") {
                CollapsibleSettingsCard(
                    title = s.navBarLabel, icon = Sym.Dock,
                    subtitle = t(if(glassNavEnabled) "Liquid glass dock: blur, edge and refraction" else "Solid dock"),
                ) {
                    GroupToggleRow(Sym.Dock,t("Liquid glass dock"),glassNavEnabled,GroupPosition.Single,
                        subtitle=t(if(glassNavEnabled) "Blur, edge and refraction" else "Accent selection with high-contrast text"),onChange=onGlassNavEnabled)
                    AnimatedVisibility(glassNavEnabled) {
                        Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
                            if(android.os.Build.VERSION.SDK_INT>=31) {
                                GroupToggleRow(Sym.Tune,t("Dock blur"),glassNavBlurEnabled,GroupPosition.Single,
                                    onChange=onGlassNavBlurEnabled)
                                if(glassNavBlurEnabled) GlassSlider(s.blurIntensity, "${glassNavBlur.toInt()} dp", glassNavBlur, 0f..28f, onGlassNavBlur)
                            } else Text(t("Dock blur requires Android 12 or later."),style=MaterialTheme.typography.bodySmall)
                            GroupToggleRow(Sym.Dock,t("Dock edge highlights"),glassNavEdgeEnabled,GroupPosition.Single,
                                onChange=onGlassNavEdgeEnabled)
                            if(glassNavEdgeEnabled) GlassSlider(s.edgeEffect, "${(glassNavEdge * 100).toInt()}%", glassNavEdge, 0f..2f, onGlassNavEdge)
                            if(android.os.Build.VERSION.SDK_INT>=33) {
                                GroupToggleRow(Sym.Tune,t("Dock refraction"),glassNavRefractionEnabled,GroupPosition.Single,
                                    onChange=onGlassNavRefractionEnabled)
                                if(glassNavRefractionEnabled) GlassSlider(s.refraction, "${(glassNavRefraction * 100).toInt()}%", glassNavRefraction, 0f..2f, onGlassNavRefraction)
                            } else Text(t("Dock refraction requires Android 13 or later."),style=MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            item(key = "mode") {
                SettingsCard(s.appearance, Sym.DarkMode) {
                    // A skin that brings its own palette answers these questions itself.
                    if (activeSkin.ownsPalette && !activeSkin.followsThemeMode) {
                        Text(t("Light and dark appearance follow the selected skin."), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (activeSkin.followsThemeMode) {
                        // AMOLED is a tile below, not a fourth mode: it goes on top of any
                        // dark look. A stored AMOLED mode still reads as Dark with it on.
                        val mode = if (settings.themeMode == ThemeMode.Amoled) ThemeMode.Dark else settings.themeMode
                        val modes = listOf(ThemeMode.System, ThemeMode.Light, ThemeMode.Dark)
                        com.vythera.vyxelapps.store.ConnectedChoice(
                            listOf(xs.modeSystem to Sym.BrightnessAuto, xs.modeLight to Sym.LightMode, xs.modeDark to Sym.DarkMode),
                            selected = modes.indexOf(mode),
                        ) { onThemeMode(modes[it]) }
                    }
                    val isDarkNow = MaterialTheme.colorScheme.background.luminance() < 0.5f
                    val tiles = buildList {
                        if (!isDarkNow && activeSkin == VyxelSkin.Default) add(TileSpec(t("Softer light surfaces"), Sym.LightMode,
                            settings.softLight, onSoftLight))
                        if (isDarkNow) add(TileSpec(t("AMOLED black"), Sym.Contrast,
                            com.vythera.vyxelapps.expressive.ui.theme.amoledBlackOn() || settings.themeMode == ThemeMode.Amoled) { on ->
                            com.vythera.vyxelapps.expressive.ui.theme.AmoledBlack.set(ctx, on)
                            if (!on && settings.themeMode == ThemeMode.Amoled) onThemeMode(ThemeMode.Dark)
                        })
                        // Material You seeds the stock palette from the wallpaper; a skin
                        // with its own scheme leaves it nothing to seed.
                        if (!activeSkin.ownsPalette) {
                            add(TileSpec(xs.dynamicColour, Sym.Wallpaper, settings.dynamicColor, onDynamicColor))
                            add(TileSpec(xs.saturatedColours, Sym.InvertColors,
                                com.vythera.vyxelapps.expressive.ui.theme.saturatedColoursOn()) {
                                com.vythera.vyxelapps.expressive.ui.theme.SaturatedColours.set(ctx, it)
                            })
                        }
                    }
                    if (tiles.isNotEmpty()) ToggleTiles(tiles)
                }
            }

            // Phones with a large font or screen zoom (common on Samsung) render
            // everything oversized; Auto evens that out, the others pin a size.
            item(key = "uiscale") {
                val scaleMode by com.vythera.vyxelapps.store.UiScale.state(ctx)
                val modes = com.vythera.vyxelapps.store.UiScale.Mode.entries
                SettingsCard(t("Display size"), Sym.FormatSize) {
                    // Four short labels: icons would squeeze them, so the track is text only.
                    com.vythera.vyxelapps.store.GlassSegmented(
                        options = modes.map { t(it.label) to null },
                        selected = modes.indexOf(scaleMode),
                    ) { com.vythera.vyxelapps.store.UiScale.set(ctx, modes[it]) }
                }
            }

            // With the wallpaper palette off the colour has to come from somewhere.
            if (showAccent) item(key = "accent") {
                AccentCard(accent = accent, onAccent = onAccent)
            }

            item(key = "motion") {
                SettingsCard(xs.sectionMotion, Sym.Animation) {
                    com.vythera.vyxelapps.store.GlassSegmented(
                        options = MotionIntensity.entries.map {
                            when (it) {
                                MotionIntensity.Calm -> xs.motionCalm
                                MotionIntensity.Balanced -> xs.motionBalanced
                                MotionIntensity.Expressive -> xs.motionExpressive
                            } to when (it) {
                                MotionIntensity.Calm -> Sym.SelfImprovement
                                MotionIntensity.Balanced -> Sym.Balance
                                MotionIntensity.Expressive -> Sym.AutoAwesome
                            }
                        },
                        selected = MotionIntensity.entries.indexOf(settings.motionIntensity),
                    ) { onMotionIntensity(MotionIntensity.entries[it]) }
                }
            }

            item(key = "widgets") {
                com.vythera.vyxelapps.WidgetPackCard()
            }
        }

        // ── Store ────────────────────────────────────────────────────────────
        if (storeMatches) {
            item(key="heading-TravelExplore") { PreferenceHeading("Discovery","Sources and browsing preferences",Sym.TravelExplore) }
            item(key = "library") {
                SettingsCard(t("Your library"), Sym.Favorite) {
                    NavRow(
                        icon = Sym.Favorite,
                        title = s.favourites,
                        subtitle = if (favouriteCount > 0) "$favouriteCount  ·  ${s.installHistory}" else s.installHistory,
                        onClick = onOpenLibrary,
                    )
                    NavRow(
                        icon = Sym.Layers,
                        title = xs.tabSources,
                        subtitle = t("{on} of {total} on")
                            .replace("{on}", settings.enabledSources.size.toString())
                            .replace("{total}", com.vythera.vyxelapps.expressive.data.model.SourceId.entries.size.toString()),
                        onClick = onOpenSources,
                    )
                    NavRow(
                        icon = Sym.Code,
                        title = s.addYourOwnRepo,
                        subtitle = if (customRepoCount > 0) "$customRepoCount" else s.addFirstRepo,
                        onClick = onManageRepos,
                    )
                }
            }

            item(key = "browsing") {
                SettingsCard(t("Browsing"), Sym.Storefront) {
                    ToggleTiles(
                        listOf(
                            TileSpec(xs.showDesktopSources, Sym.DesktopWindows, settings.showDesktopSources, onShowDesktopSources),
                            TileSpec(s.showPreReleases, Sym.Science, showPreReleases, onShowPreReleases),
                            TileSpec(t("Show app descriptions"), Sym.Notes, settings.showDescriptions, onShowDescriptions),
                            TileSpec(t("Safe search"), Sym.Shield, settings.safeSearch, onSafeSearch),
                            TileSpec(t("Search back-to-top button"), Sym.ExpandLess, settings.searchTopShortcut, onSearchTopShortcut),
                            TileSpec(t("Search all sources"), Sym.TravelExplore, settings.fetchAllSources, onFetchAllSources),
                        ),
                    )
                }
            }

            item(key = "hidden") {
                // Hidden apps are invisible by design, so the only way to find out what
                // is hidden — or to change your mind — is a control that says so.
                SettingsCard(xs.hiddenAppsTitle, Sym.VisibilityOff) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (settings.hiddenPackages.isEmpty()) xs.hiddenAppsNone
                            else String.format(xs.hiddenAppsCount, settings.hiddenPackages.size),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        if (settings.hiddenPackages.isNotEmpty()) ActionPill(xs.restoreAllHidden, onClick = onClearHidden)
                    }
                }
            }
        }

        if (updatesMatch && onAutoUpdateEnabled != null) item(key = "app-updates-settings") {
            SettingsCard(t("App updates"), Sym.Refresh) {
                com.vythera.vyxelapps.store.AutoUpdateSwitch(
                    "Auto-update apps",
                    "Install verified updates in the background. Vyxel will notify you when Android needs your approval.",
                    settings.autoUpdateEnabled,
                    onAutoUpdateEnabled,
                )
                onOpenUpdatePreferences?.let {
                    com.vythera.vyxelapps.store.SettingsRow(
                        "Update preferences", "Wi-Fi, paused apps and preferred sources", Sym.Tune, it,
                    )
                }
            }
        }

        // ── Device ───────────────────────────────────────────────────────────
        if (installationMatches) {
            item(key="heading-InstallMobile") { PreferenceHeading("Installation & services","Device integration and API access",Sym.InstallMobile) }
            item(key = "access") {
                var shizukuAvailable by remember { mutableStateOf(com.vythera.vyxelapps.ShizukuInstaller.isAvailable()) }
                var shizukuGranted by remember { mutableStateOf(com.vythera.vyxelapps.ShizukuInstaller.hasPermission()) }
                SettingsCard(s.installationSection, Sym.InstallMobile) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatusTile(
                            title = "Shizuku",
                            status = when {
                                shizukuAvailable && shizukuGranted -> s.shizukuActive
                                shizukuAvailable -> s.shizukuRunning
                                else -> s.shizukuNotRunning
                            },
                            active = shizukuAvailable && shizukuGranted,
                            badge = {
                                androidx.compose.foundation.Image(
                                    painter = androidx.compose.ui.res.painterResource(com.vythera.vyxelapps.R.drawable.ic_shizuku),
                                    contentDescription = null, modifier = Modifier.size(36.dp),
                                )
                            },
                            action = when {
                                shizukuAvailable && shizukuGranted -> null
                                shizukuAvailable -> s.grantLabel
                                else -> s.refresh
                            },
                            modifier = Modifier,
                        ) {
                            if (shizukuAvailable) com.vythera.vyxelapps.ShizukuInstaller.requestPermission(1001)
                            shizukuAvailable = com.vythera.vyxelapps.ShizukuInstaller.isAvailable()
                            shizukuGranted = com.vythera.vyxelapps.ShizukuInstaller.hasPermission()
                        }
                        StatusTile(
                            title = xs.rootSectionTitle,
                            status = when {
                                rootChecking -> xs.rootChecking
                                !rootManager.available -> xs.rootNone
                                rootManager.version.isBlank() -> String.format(xs.rootActiveNoVersion, rootManager.label)
                                else -> String.format(xs.rootActive, rootManager.label, rootManager.version)
                            },
                            active = rootManager.available,
                            badge = { Icon(Sym.AdminPanelSettings, null, Modifier.size(30.dp)) },
                            action = if (rootManager.available) null else xs.rootCheck,
                            modifier = Modifier,
                            onAction = onCheckRoot,
                        )
                    }
                }
            }

            if (onUpdateAlerts != null) item(key = "alerts") {
                SettingsCard(t("Notifications"), Sym.Notifications) {
                    NavRow(
                        icon = Sym.NotificationsActive,
                        title = t("Update alerts"),
                        subtitle = t("Manage Android notification settings"),
                        onClick = onUpdateAlerts,
                    )
                }
            }

            // Keys are set once and rarely revisited: folded to a status line until opened.
            item(key = "apkmirror") {
                CollapsibleSettingsCard(
                    title = "APKMirror", icon = Sym.Key,
                    subtitle = if (apkMirrorKeyPresent) t("Parse key saved") else t("No Parse key"),
                ) {
                    com.vythera.vyxelapps.store.ApkMirrorSettings(apkMirrorKeyPresent,onApkMirrorKey,onApkMirrorOpen)
                }
            }

            item(key = "github") {
                CollapsibleSettingsCard(
                    title = s.githubSection, icon = Sym.Code,
                    subtitle = when {
                        tokenRejected -> t("Token rejected")
                        settings.githubToken.isNotEmpty() -> t("Token saved")
                        else -> t("No token · lower rate limit")
                    },
                    initiallyExpanded = tokenRejected,
                ) {
                    Text(xs.githubTokenDesc, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (tokenRejected) Text(xs.tokenRejectedDesc, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                    // Revealing is opt-in and resets whenever the stored token changes, so
                    // the default is still hidden; copying beats re-typing 40 characters.
                    var revealToken by remember(settings.githubToken) { mutableStateOf(false) }
                    androidx.compose.material3.OutlinedTextField(
                        value = token,
                        onValueChange = { token = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = CircleShape,
                        placeholder = { Text(t("ghp_…")) },
                        leadingIcon = { Icon(Sym.Key, null) },
                        visualTransformation = if (revealToken) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            if (token.isNotEmpty()) Row {
                                androidx.compose.material3.IconButton(onClick = { revealToken = !revealToken }) {
                                    Icon(if (revealToken) Sym.VisibilityOff else Sym.Visibility,
                                        if (revealToken) s.hideTokenLabel else s.showTokenLabel)
                                }
                                androidx.compose.material3.IconButton(onClick = {
                                    ctx.getSystemService(android.content.ClipboardManager::class.java)
                                        ?.setPrimaryClip(android.content.ClipData.newPlainText("GitHub token", token))
                                }) { Icon(Sym.ContentCopy, s.copyTokenLabel) }
                            }
                        },
                    )
                    // "Saved" only when something actually is: on a fresh install both the
                    // field and the store are empty, which is not a saved token.
                    val dirty = token != settings.githubToken
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (settings.githubToken.isNotEmpty()) com.vythera.vyxelapps.store.ExpressiveTonalButton(
                            onClick = { token = ""; onGithubToken("") },
                            modifier = Modifier.weight(1f),
                        ) { Text(xs.clearLabel) }
                        com.vythera.vyxelapps.store.ExpressiveButton(
                            onClick = { onGithubToken(token) },
                            enabled = dirty,
                            modifier = Modifier.weight(1f),
                        ) { Text(if (dirty || settings.githubToken.isEmpty()) s.save else xs.savedLabel) }
                    }
                    com.vythera.vyxelapps.GitHubQuotaMeter()
                }
            }
        }

        // ── Data ─────────────────────────────────────────────────────────────
        if (dataMatches) {
            item(key="heading-Storage") { PreferenceHeading("Data & connections","Storage, backup and network routes",Sym.Storage) }
            if (syncCard != null) item(key = "cloud") { syncCard() }
            item(key = "backup") {
                SettingsCard(s.backupRestore, Sym.Backup) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ActionTile(xs.exportLabel, Sym.Upload, 200, Modifier.weight(1f), onExport)
                        ActionTile(xs.importLabel, Sym.Download, 140, Modifier.weight(1f), onImport)
                    }
                }
            }

            if (offlinePanel != null) item(key = "offline") {
                CollapsibleSettingsCard(
                    title = t("Offline catalogue"), icon = Sym.OfflineBolt,
                    subtitle = offlineSummary,
                ) { offlinePanel() }
            }

            item(key = "network") {
                CollapsibleSettingsCard(
                    title = t("Network & mirrors"), icon = Sym.Wifi,
                    subtitle = com.vythera.vyxelapps.expressive.ui.components.networkRoutesSummary(),
                ) { com.vythera.vyxelapps.expressive.ui.components.NetworkRoutesPanel() }
            }

            item(key = "community") {
                val context = androidx.compose.ui.platform.LocalContext.current
                val rows = buildList<Triple<String, String, Pair<androidx.compose.ui.graphics.vector.ImageVector, () -> Unit>>> {
                    add(Triple(t("Vyxel on Telegram"), t("Official announcements, releases, changelogs and updates for Vyxel Apps."),
                        Sym.Send to { context.openUrl(com.vythera.vyxelapps.VYXEL_TELEGRAM_URL) }))
                    add(Triple(t("Source code"), t("Explore the project, report issues and contribute on GitHub"),
                        Sym.Code to { context.openUrl("https://github.com/NikhilKain/vyxel-apps") }))
                    if (onOpenHelp != null) add(Triple(t("Help & support"), t("Ask a question, or reach the community"), Sym.SupportAgent to onOpenHelp))
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(t("Community"), Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    com.vythera.vyxelapps.store.RowGroup(rows.size) { i, position ->
                        val (title, subtitle, action) = rows[i]
                        com.vythera.vyxelapps.store.GroupRow(action.first, title, position, subtitle, onClick = action.second)
                    }
                }
            }

            item(key = "about") {
                com.vythera.vyxelapps.store.StoreCard(Modifier.fillMaxWidth(), MaterialTheme.colorScheme.secondaryContainer) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            com.vythera.vyxelapps.store.Eyebrow(s.about, MaterialTheme.colorScheme.onSecondaryContainer)
                            // Read from BuildConfig, not a literal: the hardcoded "1.0.0"
                            // disagreed with the Classic screen after the 1.0.8 bump.
                            Text("Vyxel Apps ${com.vythera.vyxelapps.BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
                            Text(xs.aboutBlurb, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                            Text("Google Sans Flex · SIL Open Font License",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSecondaryContainer)
                            updateCheck?.invoke()
                        }
                        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(com.vythera.vyxelapps.R.drawable.vyxel_mark),null,Modifier.size(44.dp))
                    }
                }
            }
        }

        if(query.isNotBlank() && !appearanceMatches && !storeMatches && !installationMatches && !dataMatches && !updatesMatch &&
            !(onOpenProfile!=null && profileMatches)) item(key="no-settings-results") {
            com.vythera.vyxelapps.store.EmptyStore("No matching settings","Try font, installation or network.",Sym.SearchOff,"Clear search",{query=""})
        }
        item(key = "credit") { com.vythera.vyxelapps.store.MadeWithLove() }
    }

    if (languageDialog) com.vythera.vyxelapps.store.LanguageSheet(
        current = language,
        onSelect = { onLanguage(it); languageDialog = false },
        onDismiss = { languageDialog = false },
    )

}

/** The glass tuning sliders, drawn as Stride's pill slider with a rolling cookie thumb. */
@Composable
fun GlassSlider(
    label: String,
    readout: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) = com.vythera.vyxelapps.store.LabeledSlider(label, readout, value, range, onChange)

/** Section names arrive in caps from the old string tables; the store sets titles in sentence case. */
private fun String.sentence(): String =
    if (any { it.isLetter() } && this == uppercase()) lowercase().replaceFirstChar { it.titlecase() } else this

/** A grouped surface that folds its tuning controls away until asked. */
@Composable
private fun CollapsibleSettingsCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    subtitle: String? = null,
    initiallyExpanded: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    var expanded by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(initiallyExpanded) }
    val turn by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = VyxelMotion.expressive(),
        label = "cardChevron",
    )
    Column(Modifier.fillMaxWidth()) {
        com.vythera.vyxelapps.store.GroupRow(icon, title.sentence(),
            if (expanded) com.vythera.vyxelapps.store.GroupPosition.Top else com.vythera.vyxelapps.store.GroupPosition.Single,
            subtitle, onClick = { expanded = !expanded }) {
            Icon(Sym.ExpandMore, null, Modifier.size(24.dp).graphicsLayer { rotationZ = turn },
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        androidx.compose.animation.AnimatedVisibility(visible = expanded) {
            Column(Modifier.fillMaxWidth().padding(top = 3.dp)
                .groupRowSurface(com.vythera.vyxelapps.store.GroupPosition.Bottom).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
        }
    }
}

/**
 * A titled section: a small label, then the content on one grouped surface. Rows the
 * section holds ([NavRow], [ToggleTiles]) sit on that surface without one of their own.
 */
@Composable
private fun SettingsCard(
    title: String,
    @Suppress("UNUSED_PARAMETER") icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title.sentence(), Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge,
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.fillMaxWidth().groupRowSurface(com.vythera.vyxelapps.store.GroupPosition.Single).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }
}

/** A section label in the Expressive style: small, bold, primary, no ornament. */
@Composable
private fun PreferenceHeading(title: String, @Suppress("UNUSED_PARAMETER") subtitle: String, @Suppress("UNUSED_PARAMETER") icon: androidx.compose.ui.graphics.vector.ImageVector) {
    com.vythera.vyxelapps.store.SectionLabel(t(title))
}

@Composable
private fun ActionPill(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    com.vythera.vyxelapps.store.ExpressiveTonalButton(onClick = onClick, modifier = modifier.heightIn(min = 44.dp).glassControl(), colors = glassButtonColors(androidx.compose.material3.ButtonDefaults.filledTonalButtonColors())) {
        Text(label, maxLines = 1)
    }
}

@Composable
private fun RowBadge(icon: androidx.compose.ui.graphics.vector.ImageVector) = com.vythera.vyxelapps.store.IconBadge(icon)

/** Settings row that opens a page, styled like the store's own settings rows. */
@Composable
private fun NavRow(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: () -> Unit,
) {
    // Title left, the current value right, the way grouped settings lists answer
    // "what is this set to" without opening anything.
    // A short value ("18 of 18 on") sits on the right; a sentence goes under the title,
    // where it no longer squeezes the title down to "Add Your O…".
    val inline = subtitle.length <= 16
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) RowBadge(icon)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (!inline) Text(subtitle, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        if (inline) Text(subtitle, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Icon(Sym.ChevronRight, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private class TileSpec(
    val title: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val checked: Boolean,
    val onChange: (Boolean) -> Unit,
)

/** Toggles as rows, each with Stride's switch carrying the feature's icon in its thumb. */
@Composable
private fun ToggleTiles(tiles: List<TileSpec>) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        tiles.forEach { tile ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .toggleable(value = tile.checked, role = androidx.compose.ui.semantics.Role.Switch) { tile.onChange(it) }
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RowBadge(tile.icon)
                Text(tile.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                com.vythera.vyxelapps.store.VyxelSwitch(tile.checked, tile.onChange, tile.icon)
            }
        }
    }
}
/** A capability with its live state (Shizuku, root) and the one action that changes it. */
@Composable
private fun StatusTile(
    title: String,
    status: String,
    active: Boolean,
    badge: @Composable () -> Unit,
    action: String?,
    modifier: Modifier,
    onAction: () -> Unit,
) {
    // One line each: badge, name with its live state, and the single action or a lit dot.
    val scheme = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(com.vythera.vyxelapps.store.quietFill()),
            contentAlignment = Alignment.Center) { badge() }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            Text(status, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        if (action != null) com.vythera.vyxelapps.store.ExpressiveTonalButton(onClick = onAction, modifier = Modifier.glassControl(),
            contentPadding = PaddingValues(horizontal = 14.dp), colors = glassButtonColors(androidx.compose.material3.ButtonDefaults.filledTonalButtonColors())) {
            Text(action, maxLines = 1)
        }
        else Box(Modifier.size(10.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Color(0xFF34C759)))
    }
}

/** A big tappable tile for a one-shot action, tinted with a hue of its own. */
@Composable
private fun ActionTile(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    hue: Int,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val style = com.vythera.vyxelapps.store.LocalStoreStyle.current
    val material = style.id == "material"
    // A pill, not a tile: a one-shot action needs a target, not a billboard.
    val pill = RoundedCornerShape(50)
    com.vythera.vyxelapps.store.StoreTile(
        onClick = onClick,
        modifier = modifier.height(50.dp),
        shape = pill,
        color = if (material) com.vythera.vyxelapps.store.oklch(if (style.dark) .3 else .93, .06, hue)
        else MaterialTheme.colorScheme.secondaryContainer,
        contentColor = if (material) com.vythera.vyxelapps.store.oklch(if (style.dark) .95 else .25, .05, hue)
        else MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(19.dp))
            Spacer(Modifier.width(8.dp))
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/**
 * Accent: a row of ready-made colours plus a custom one. The wheel stays folded until
 * Custom is tapped, and folds itself away again once a colour is saved or picked.
 */
@Composable
private fun AccentCard(accent: androidx.compose.ui.graphics.Color?, onAccent: (androidx.compose.ui.graphics.Color?) -> Unit) {
    val xs = com.vythera.vyxelapps.expressive.ui.LocalExpressiveStrings.current
    val scheme = MaterialTheme.colorScheme
    var wheelOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var draft by remember(accent) { mutableStateOf(accent) }
    val presets = remember { listOf(290, 340, 25, 60, 145, 220).map { com.vythera.vyxelapps.store.oklch(.55, .17, it) } }
    val custom = accent != null && accent !in presets
    SettingsCard(xs.accentWheel, Sym.ColorLens) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            AccentSwatch(selected = accent == null, brush = androidx.compose.ui.graphics.SolidColor(scheme.surfaceContainerHighest),
                icon = Sym.AutoMode) { onAccent(null); wheelOpen = false }
            presets.forEach { c ->
                AccentSwatch(selected = accent == c, brush = androidx.compose.ui.graphics.SolidColor(c)) { onAccent(c); wheelOpen = false }
            }
            AccentSwatch(
                selected = custom || wheelOpen,
                brush = androidx.compose.ui.graphics.Brush.sweepGradient(
                    listOf(androidx.compose.ui.graphics.Color.Red, androidx.compose.ui.graphics.Color.Yellow,
                        androidx.compose.ui.graphics.Color.Green, androidx.compose.ui.graphics.Color.Cyan,
                        androidx.compose.ui.graphics.Color.Blue, androidx.compose.ui.graphics.Color.Magenta,
                        androidx.compose.ui.graphics.Color.Red),
                ),
                icon = Sym.Tune,
            ) { wheelOpen = !wheelOpen }
        }
        AnimatedVisibility(visible = wheelOpen) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                com.vythera.vyxelapps.HsvColorWheel(
                    color = draft ?: scheme.primary,
                    onColorChange = { draft = it },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    com.vythera.vyxelapps.store.ExpressiveTonalButton(
                        onClick = { draft = accent; wheelOpen = false },
                        modifier = Modifier.weight(1f),
                    ) { Text(com.vythera.vyxelapps.i18n.t("Cancel")) }
                    com.vythera.vyxelapps.store.ExpressiveButton(
                        onClick = { onAccent(draft); wheelOpen = false },
                        enabled = draft != accent,
                        modifier = Modifier.weight(1f),
                    ) { Text(xs.accentSave) }
                }
            }
        }
    }
}

@Composable
private fun AccentSwatch(
    selected: Boolean,
    brush: androidx.compose.ui.graphics.Brush,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier.size(34.dp)
            .clip(if (selected) RoundedCornerShape(12.dp) else CircleShape)
            .background(brush)
            .then(if (selected) Modifier.border(2.dp, scheme.onSurface, RoundedCornerShape(12.dp)) else Modifier)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        when {
            icon != null -> Icon(icon, null, Modifier.size(18.dp),
                tint = if (brush is androidx.compose.ui.graphics.SolidColor) scheme.onSurfaceVariant else androidx.compose.ui.graphics.Color.White)
            selected -> Icon(Sym.Check, null, Modifier.size(18.dp), tint = androidx.compose.ui.graphics.Color.White)
        }
    }
}
