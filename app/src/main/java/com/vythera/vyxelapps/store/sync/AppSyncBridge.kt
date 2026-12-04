package com.vythera.vyxelapps.store.sync

import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.Color
import com.vythera.vyxelapps.AppViewModel
import com.vythera.vyxelapps.expressive.data.Settings
import com.vythera.vyxelapps.expressive.ui.StoreViewModel
import com.vythera.vyxelapps.expressive.ui.theme.navGlassSettings
import com.vythera.vyxelapps.store.LocalAccountViewModel
import com.vythera.vyxelapps.store.SyncBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Reads and writes the app's data for account sync and file backups.
 *
 * The data lives in three places — the store engine (sources, look, follows), the
 * catalogue engine (favourites, repos, tracked apps, history, accent) and the account
 * (profile) — and this is the one place that knows all three.
 */
class AppSyncBridge(
    private val store: StoreViewModel,
    private val app: AppViewModel,
    private val accounts: LocalAccountViewModel,
) : SyncBridge {

    /** Apps the person installed. System packages and untouched preinstalls stay off the account. */
    private fun userApps(installed: Map<String, com.vythera.vyxelapps.expressive.install.InstalledApp>): Collection<String> =
        installed.filterValues { !it.isSystem }.keys

    private fun build(settings: Settings, installed: Collection<String>): SyncPayload {
        val s = app.state
        return SyncCodec.build(
            profile = accounts.state.value.profile,
            accent = s.accentColor?.value,
            store = settings,
            app = s.settings,
            favourites = Json.parseToJsonElement(app.favouritesJson()),
            customRepos = s.customRepos,
            follows = store.feed.subscriptions.value,
            installed = installed,
            history = s.installHistory,
            now = System.currentTimeMillis(),
            photo = customPhoto(),
        )
    }

    /** The photo picked in Vyxel for this account, if any. A photo left from another account stays here. */
    private fun customPhoto(): String? {
        val saved = app.state.profile
        val email = accounts.state.value.profile?.email.orEmpty()
        if (saved.email.isNotBlank() && !saved.email.equals(email, true)) return null
        return ProfilePhoto.encode(app.getApplication(), saved.photoUri)
    }

    private fun applyPhoto(photo: String?) {
        val context = app.getApplication<android.app.Application>()
        val saved = app.state.profile
        val email = accounts.state.value.profile?.email.orEmpty()
        when {
            photo != null -> ProfilePhoto.restore(context, photo)?.let { uri ->
                if (uri != saved.photoUri) app.updateProfile(saved.copy(email = email.ifBlank { saved.email }, photoUri = uri))
            }
            // Only a photo that came from another phone is removed; one picked here stays.
            ProfilePhoto.isSyncedCopy(context, saved.photoUri) -> {
                app.updateProfile(saved.copy(photoUri = ""))
                ProfilePhoto.deleteSyncedCopy(context)
            }
        }
    }

    /** Emits only once real settings and a real installed-apps scan are in, never placeholders. */
    override val local: Flow<SyncPayload> = combine(
        snapshotFlow {
            val s = app.state
            listOf(s.favourites, s.customRepos, s.accentColor, s.installHistory, s.settings.trackedApps,
                s.settings.showPreReleases, s.settings.language, s.settings.fontName, s.settings.liquidGlassNavEnabled,
                s.profile.photoUri, s.profile.email,
                    s.settings.liquidGlassNavBlurEnabled,s.settings.liquidGlassNavEdgeEnabled,s.settings.liquidGlassNavRefractionEnabled,
                    s.settings.liquidGlassNavBlur,s.settings.liquidGlassNavEdge,s.settings.liquidGlassNavRefraction)
        },
        store.storedSettings,
        store.feed.subscriptions,
        store.installedSnapshot.filterNotNull(),
        accounts.state.map { it.profile },
    ) { _, settings, _, installed, _ -> build(settings, userApps(installed)).copy(exportedAt = 0L) }
        .distinctUntilChanged()

    override suspend fun current(): SyncPayload {
        val settings = store.storedSettings.first()
        val installed = userApps(store.installedSnapshot.value ?: store.installed.value)
        return withContext(Dispatchers.Main) { build(settings, installed) }
    }

    override suspend fun apply(payload: SyncPayload) = withContext(Dispatchers.Main) {
        payload.appearance?.let { a ->
            app.setAccentColor(a.accent?.toULongOrNull()?.let { Color(it) })
            a.fontName?.let {app.updateSettings(app.state.settings.copy(fontName=it))}
            if(listOf(a.dockGlass,a.dockBlurEnabled,a.dockEdgeEnabled,a.dockRefractionEnabled,a.dockBlur,a.dockEdge,a.dockRefraction).any {it!=null}) {
                val current=app.state.settings.navGlassSettings()
                app.updateSettings(current.copy(enabled=a.dockGlass ?: current.enabled,
                    blurEnabled=a.dockBlurEnabled ?: current.blurEnabled,edgeEnabled=a.dockEdgeEnabled ?: current.edgeEnabled,
                    refractionEnabled=a.dockRefractionEnabled ?: current.refractionEnabled,
                    blur=a.dockBlur ?: current.blur,edge=a.dockEdge ?: current.edge,refraction=a.dockRefraction ?: current.refraction)
                    .applyTo(app.state.settings))
            }
        }
        payload.profile?.let { applyPhoto(it.photo) }
        payload.library?.let { lib ->
            app.applySyncedLibrary(lib.favourites.toString(), lib.customRepos.map { it.toCustomRepo() })
        }
        if (payload.library != null || payload.preferences != null) {
            var settings = app.state.settings
            payload.library?.let { settings = settings.copy(trackedApps = it.trackedApps.map { t -> t.toTrackedApp() }) }
            payload.preferences?.let { p ->
                settings = settings.copy(showPreReleases = p.preReleases, language = p.language)
            }
            app.updateSettings(settings)
        }
        store.applySynced(payload)
        payload.apps?.let { apps ->
            val here = store.installed.value.keys
            app.mergeInstallHistory(apps.history.map { it.toHistory() }, here)
            store.markRestorable(apps.installed)
        }
        Unit
    }
}
