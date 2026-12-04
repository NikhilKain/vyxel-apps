package com.vythera.vyxelapps.store.sync

import com.vythera.vyxelapps.AppSettings
import com.vythera.vyxelapps.CustomRepo
import com.vythera.vyxelapps.InstallHistoryEntry
import com.vythera.vyxelapps.TrackedApp
import com.vythera.vyxelapps.expressive.data.Settings
import com.vythera.vyxelapps.expressive.data.feed.Subscription
import com.vythera.vyxelapps.expressive.data.model.SourceId
import com.vythera.vyxelapps.store.LocalProfile
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.*
import org.junit.Test

class SyncPayloadTest {

    @Test fun sourcePreferencesAndSoftLightRoundTripWithOldBackupCompatibility() {
        val base=sample()
        val prefs=base.preferences!!.copy(preferredUpdateSource="GitHub",sourceLocks=mapOf("org.app" to "FDroid"))
        val appearance=base.appearance!!.copy(softLight=false)
        val payload=base.copy(preferences=prefs,appearance=appearance)
        for(restored in listOf(SyncCodec.decode(SyncCodec.encode(payload)),SyncCodec.decode(SyncCodec.encodeCloud(payload)))) {
            assertEquals(prefs,restored.preferences);assertEquals(appearance,restored.appearance)
        }
        val old=SyncCodec.decode("""{"version":2,"preferences":{},"appearance":{}}""")
        assertNull(old.preferences!!.preferredUpdateSource);assertNull(old.preferences!!.sourceLocks);assertNull(old.appearance!!.softLight)
        val automatic=payload.copy(preferences=prefs.copy(preferredUpdateSource="",sourceLocks=emptyMap()))
        assertEquals("",SyncCodec.decode(SyncCodec.encode(automatic)).preferences!!.preferredUpdateSource)
    }
    @Test fun trackedMetadataAndReleaseOwnershipSurviveBackup() {
        val tracked=SyncTracked("track","","Example","owner/app","https://github.com/owner/app",
            "GitHub","GitHub:owner/app","https://example.org/icon.png","2.0",12345L,true)
        val payload=sample().copy(library=LibrarySection(trackedApps=listOf(tracked)))
        val restored=SyncCodec.decode(SyncCodec.encode(payload)).library!!.trackedApps.single()
        assertEquals(tracked,restored)
        assertEquals("GitHub:owner/app",restored.toTrackedApp().sourceAppId)
        assertEquals(true,restored.toTrackedApp().feedManaged)
    }
    @Test fun independentDockEffectsAndStrengthsSurviveFileAndCloudBackup() {
        val appearance=sample().appearance!!.copy(dockBlurEnabled=false,dockEdgeEnabled=true,dockRefractionEnabled=false,
            dockBlur=17f,dockEdge=1.5f,dockRefraction=.7f)
        val payload=sample().copy(appearance=appearance)
        assertEquals(appearance,SyncCodec.decode(SyncCodec.encode(payload)).appearance)
        assertEquals(appearance,SyncCodec.decode(SyncCodec.encodeCloud(payload)).appearance)
        val old=SyncCodec.decode("""{"version":2,"appearance":{"dockGlass":false}}""").appearance!!
        assertNull(old.dockBlurEnabled)
        assertNull(old.dockEdgeEnabled)
        assertNull(old.dockRefractionEnabled)
        assertNull(old.dockBlur)
    }
    @Test fun updatePreferencesSurviveFileAndCloudBackups() {
        val prefs = sample().preferences!!.copy(excludedUpdatePackages = setOf("org.excluded"),
            skippedUpdateVersions = setOf("org.skipped\n2.0"), excludePlayUpdates = true)
        val payload = sample().copy(preferences = prefs)
        assertEquals(prefs, SyncCodec.decode(SyncCodec.encode(payload)).preferences)
        assertEquals(prefs, SyncCodec.decode(SyncCodec.encodeCloud(payload)).preferences)
        val old = SyncCodec.decode("""{"version":2,"preferences":{"safeSearch":true}}""").preferences!!
        assertNull(old.excludedUpdatePackages)
        assertNull(old.skippedUpdateVersions)
        assertNull(old.excludePlayUpdates)
    }
    @Test fun dockOptOutSurvivesBackupAndOlderBackupsLeaveItAlone() {
        val payload=sample().let {it.copy(appearance=it.appearance!!.copy(dockGlass=false))}
        assertEquals(false,SyncCodec.decode(SyncCodec.encode(payload)).appearance!!.dockGlass)
        assertEquals(false,SyncCodec.decode(SyncCodec.encodeCloud(payload)).appearance!!.dockGlass)
        assertNull(SyncCodec.decode("""{"version":2,"appearance":{"themeMode":"Dark"}}""").appearance!!.dockGlass)
    }
    @Test fun fontChoiceSurvivesFileAndCloudBackup() {
        val payload=sample().let {it.copy(appearance=it.appearance!!.copy(fontName="Poppins"))}
        assertEquals("Poppins",SyncCodec.decode(SyncCodec.encode(payload)).appearance!!.fontName)
        assertEquals("Poppins",SyncCodec.decode(SyncCodec.encodeCloud(payload)).appearance!!.fontName)
    }

    @Test fun olderBackupsDoNotImposeADefaultFont() {
        val legacy=SyncCodec.decode("""{"version":2,"appearance":{"themeMode":"Dark"}}""")
        assertNull(legacy.appearance!!.fontName)
    }

    @Test fun aFontChangeWinsTheAppearanceConflictByTimestamp() {
        val before=sample().let {it.copy(appearance=it.appearance!!.copy(updatedAt=100L,fontName="Inter"))}
        val changed=before.copy(appearance=before.appearance!!.copy(fontName="Nunito"))
        val stamped=SyncCodec.stamp(changed,before,200L)
        assertEquals(200L,stamped.appearance!!.updatedAt)
        assertEquals("Nunito",SyncCodec.merge(before,stamped).appearance!!.fontName)
    }

    private val secret = "ghp_DO_NOT_SYNC_1234567890"

    private fun sample(now: Long = 1_000L) = SyncCodec.build(
        profile = LocalProfile("a@b.c", "Ada Lovelace", interests = setOf("music")),
        accent = 0xFF6750A4UL,
        store = Settings(githubToken = secret, hiddenPackages = setOf("com.hidden")),
        app = AppSettings(githubToken = secret, language = "Deutsch",
            trackedApps = listOf(TrackedApp(id = "t1", packageName = "org.t", appName = "T", repoFullName = "o/t", repoUrl = "https://github.com/o/t"))),
        favourites = JsonArray(listOf(JsonPrimitive("fav-1"))),
        customRepos = listOf(CustomRepo(id = "r1", name = "Repo", url = "https://repo.example/fdroid/repo")),
        follows = listOf(Subscription(id = "s1", source = SourceId.entries.first(), name = "Followed", subscribedAt = 5L)),
        installed = listOf("org.b", "org.a"),
        history = listOf(InstallHistoryEntry(1L, "a", "o", "v1", "/data/x.apk", installedAt = 10L, packageName = "org.a", source = "github")),
        now = now,
    )

    @Test fun profilePhotoTravelsAndOlderBackupsHaveNone() {
        val withPhoto = SyncCodec.build(
            profile = LocalProfile("a@b.c", "Ada"), accent = null, store = Settings(), app = AppSettings(),
            favourites = JsonArray(emptyList()), customRepos = emptyList(), follows = emptyList(),
            installed = emptyList(), history = emptyList(), now = 1L, photo = "/9j/4AAQ",
        )
        assertEquals("/9j/4AAQ", SyncCodec.decode(SyncCodec.encode(withPhoto)).profile!!.photo)
        assertNull(SyncCodec.decode("""{"version":2,"profile":{"name":"Ada"}}""").profile!!.photo)
        assertNull(sample().profile!!.photo)
    }

    @Test fun roundTripsVersion2() {
        val payload = SyncCodec.stamp(sample(), null, 1_000L)
        val back = SyncCodec.decode(SyncCodec.encode(payload))
        assertEquals(payload, back)
        assertEquals(2, back.version)
        assertEquals(listOf("org.a", "org.b"), back.apps!!.installed)
        assertEquals("Deutsch", back.preferences!!.language)
        assertEquals(setOf("com.hidden"), back.sources!!.hidden)
        assertEquals(1, back.library!!.trackedApps.size)
    }

    @Test fun neverCarriesSecretsOrLocalPaths() {
        val text = SyncCodec.encode(sample())
        assertFalse("GitHub token leaked", text.contains(secret))
        assertFalse(text.contains("githubToken", ignoreCase = true))
        listOf("apkMirrorKey", "parseKey", "apiKey", "licenseKey", "\"token\"").forEach { assertFalse(it, text.contains(it, ignoreCase = true)) }
        assertFalse(text.contains("licen", ignoreCase = true))
        assertFalse(text.contains("entitlement", ignoreCase = true))
        assertFalse("APK path leaked", text.contains("/data/x.apk"))
        assertFalse(text.contains("\"packages\""))
    }

    @Test fun readsVersion1Export() {
        val v1 = """{"version":1,"exportedAt":42,"packages":["org.one","org.two"],"somethingNew":true}"""
        val p = SyncCodec.decode(v1)
        assertEquals(2, p.version)
        assertEquals(listOf("org.one", "org.two"), p.apps!!.installed)
        assertNull(p.packages)
        assertNull(p.library)
    }

    @Test fun stampKeepsTimeOfUnchangedSections() {
        val first = SyncCodec.stamp(sample(), null, 1_000L)
        val changed = sample().let { it.copy(preferences = it.preferences!!.copy(language = "English")) }
        val second = SyncCodec.stamp(changed, first, 9_000L)
        assertEquals(1_000L, second.library!!.updatedAt)
        assertEquals(1_000L, second.apps!!.updatedAt)
        assertEquals(9_000L, second.preferences!!.updatedAt)
    }

    @Test fun mergeTakesNewestSectionAndRemoteOnTie() {
        val base = SyncCodec.stamp(sample(), null, 1_000L)
        val local = base.copy(
            preferences = base.preferences!!.copy(language = "Local", updatedAt = 5_000L),
            sources = base.sources!!.copy(hidden = setOf("local"), updatedAt = 1_000L),
        )
        val remote = base.copy(
            preferences = base.preferences!!.copy(language = "Remote", updatedAt = 4_000L),
            sources = base.sources!!.copy(hidden = setOf("remote"), updatedAt = 1_000L),
            appearance = base.appearance!!.copy(skin = "Remote", updatedAt = 7_000L),
        )
        val merged = SyncCodec.merge(local, remote)
        assertEquals("Local", merged.preferences!!.language)
        assertEquals(setOf("remote"), merged.sources!!.hidden)
        assertEquals("Remote", merged.appearance!!.skin)
        // A section only one side has survives.
        assertNotNull(SyncCodec.merge(local.copy(profile = null), remote).profile)
    }

    @Test fun carryInstalledKeepsOtherPhonesAppsButDropsRemovedOnes() {
        val account = SyncPayload(apps = AppsSection(1L, listOf("org.old", "org.gone"), listOf(
            SyncInstall("org.old", "v1", installedAt = 1L), SyncInstall("org.gone", "v1", installedAt = 1L),
            SyncInstall("org.a", "v0", installedAt = 1L))))
        val here = SyncPayload(apps = AppsSection(2L, listOf("org.a"), listOf(SyncInstall("org.a", "v2", installedAt = 9L))))
        // org.gone was on this phone last time and has been uninstalled since.
        val out = SyncCodec.carryInstalled(here, account, previousHere = setOf("org.a", "org.gone"))
        assertEquals(listOf("org.a", "org.old"), out.apps!!.installed)
        assertEquals(listOf("org.a", "org.old"), out.apps!!.history.map { it.packageName })
        assertEquals("v2", out.apps!!.history.first { it.packageName == "org.a" }.tag)
    }

    @Test fun emptyPhoneHasNoUserData() {
        val empty = SyncCodec.build(null, null, Settings(), AppSettings(), JsonArray(emptyList()),
            emptyList(), emptyList(), emptyList(), emptyList(), 0L)
        assertFalse(SyncCodec.hasUserData(empty))
        assertTrue(SyncCodec.hasUserData(sample()))
    }
}
