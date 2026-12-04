package com.vythera.vyxelapps.expressive.data.source

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ApkMirrorApiTest {
    private val app=ApkMirrorApi.app("https://www.apkmirror.com/apk/mozilla/firefox/")!!
    private fun payload(extra: String="") = """{"status":"success","data":{"match_status":"matched","min_sdk":28,"architectures":["arm64-v8a"],"file_format":"APKM","download_url":"https://downloadr2.apkmirror.com/app.apkm?signature=test","file_name":"org.mozilla.firefox_120_2arch.apkm","version":"120","version_code":120,"download_url_expires_at":"2030-01-01T01:00:00Z"$extra}}"""
    private val time=java.time.Instant.parse("2030-01-01T00:00:00Z").toEpochMilli()
    @Test fun acceptsOnlyApkMirrorLinksOrSlugs() {
        assertEquals("mozilla/firefox",ApkMirrorApi.slug("mozilla/firefox"))
        assertEquals("mozilla/firefox",ApkMirrorApi.slug("https://www.apkmirror.com/apk/mozilla/firefox/firefox-120-release/"))
        listOf("https://evil.test/apk/mozilla/firefox/","https://www.apkmirror.com.evil.test/apk/mozilla/firefox/","http://apkmirror.com/apk/mozilla/firefox/","https://u:p@apkmirror.com/apk/mozilla/firefox/","mozilla/firefox/extra","../firefox").forEach {assertNull(it,ApkMirrorApi.slug(it))}
    }
    @Test fun parsesBundleMetadata() {
        val item=ApkMirrorApi.parse(payload(),app,33,"arm64-v8a",time)
        assertEquals("APKM",item.downloadFormat)
        assertEquals("org.mozilla.firefox",item.packageName)
        assertEquals(120L,item.versionCode)
        assertFalse(item.needsReleaseLookup)
    }
    @Test fun rejectsIncompatibleUnsafeAndExpiredResults() {
        val responses=listOf(payload().replace("\"min_sdk\":28","\"min_sdk\":35"),
            payload().replace("arm64-v8a","x86_64"),payload().replace("https://downloadr2","http://downloadr2"),
            payload().replace("APKM","EXE"),payload().replace("01:00:00Z","00:00:10Z"),
            payload().replace("\"matched\"","\"no compatible variant\""))
        responses.forEach {body -> assertThrows(IllegalStateException::class.java) {ApkMirrorApi.parse(body,app,33,"arm64-v8a",time)}}
    }
    @Test fun cachesPaidCallsRefreshesAndInvalidatesOnKeyChange() = runBlocking {
        var calls=0;var clock=time;var key="test-key"
        val api=ApkMirrorApi({key},33,"arm64-v8a",{clock}) {url,credential ->
            calls++;assertFalse(url.contains(key));assertEquals(key,credential)
            assertTrue(url.contains("android_api=33"));assertTrue(url.contains("architecture=arm64-v8a"));payload()
        }
        api.resolve(app);api.resolve(app);assertEquals(1,calls)
        clock+=16*60_000;api.resolve(app);assertEquals(2,calls)
        key="new-key";api.resolve(app);assertEquals(3,calls)
        key="";try {api.resolve(app);fail("Missing key must fail")} catch(_:IllegalStateException) {}
        assertEquals(3,calls)
    }
    @Test fun acceptsUniversalApk() {
        val item=ApkMirrorApi.parse(payload().replace("arm64-v8a","universal").replace("\"APKM\"","\"APK\""),app,33,"x86_64",time)
        assertEquals("APK",item.downloadFormat)
    }
}
