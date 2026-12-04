package com.vythera.vyxelapps

import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.model.SourceId
import com.vythera.vyxelapps.expressive.data.source.looksLikeApp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LooksLikeAppTest {
    private fun repo(name: String, summary: String = "", topics: List<String> = emptyList()) =
        AppItem(name, SourceId.GitHub, name, summary = summary, categories = topics)

    @Test fun sourceOnlyReposAreNotApps() {
        assertFalse(repo("androidKotlinCleanArchitecture", "Android kotlin clean architecture").looksLikeApp())
        assertFalse(repo("react-native-wechat", "WeChat login, share, favorite and payment").looksLikeApp())
        assertFalse(repo("compose-samples", "Official Jetpack Compose samples").looksLikeApp())
        assertFalse(repo("awesome-android", "A curated list").looksLikeApp())
    }
    @Test fun realAppsStay() {
        assertTrue(repo("SimpMusic", "A cross-platform music app using YouTube Music for backend").looksLikeApp())
        assertTrue(repo("Stride", "Material 3 Expressive step counter for Android").looksLikeApp())
        assertTrue(AppItem("x", SourceId.FDroid, "SDK Monitor", summary = "Track SDK versions").looksLikeApp())
    }
}
