package com.vythera.vyxelapps.expressive.core.net

import android.content.Context
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Where GitHub files and the F-Droid repository are actually fetched from.
 *
 * For readers on connections where github.com and f-droid.org crawl — much of
 * mainland China, parts of Iran and Russia, a lot of mobile networks — both can be
 * swapped for something closer:
 *
 *  - **GitHub proxy.** A gh-proxy style service takes a full GitHub URL appended to
 *    its own address and streams the file back. Only file hosts are routed through it
 *    (release downloads, raw files); the REST API is never proxied, because a proxy
 *    in front of the API would see the reader's token.
 *  - **F-Droid mirror.** F-Droid publishes a list of official mirrors carrying the
 *    same signed repository. Only `/repo/` is rewritten; f-droid.org's own web API has
 *    no mirrors.
 *
 * Applied as an OkHttp interceptor on every client that fetches these, so the index
 * download, the APK download and both shells follow the setting without each call
 * site knowing. Kept in SharedPreferences rather than DataStore because the
 * interceptor has to read it synchronously on whatever thread OkHttp calls it from.
 *
 * Every APK still goes through the installer's signature check, so a proxy can slow a
 * download down or break it but cannot slip in an update signed by someone else.
 */
object NetRoutes {

    /** A preset choice: its label for the picker and the address it stands for. */
    data class Choice(val label: String, val url: String)

    /** gh-proxy style services that answered when this list was made. */
    val GITHUB_PROXIES = listOf(
        Choice("ghfast.top", "https://ghfast.top/"),
        Choice("gh-proxy.com", "https://gh-proxy.com/"),
        Choice("ghproxy.net", "https://ghproxy.net/"),
        Choice("gh.llkk.cc", "https://gh.llkk.cc/"),
    )

    /** Official F-Droid mirrors, from f-droid.org's own mirror list. */
    val FDROID_MIRRORS = listOf(
        Choice("f-droid.org (default)", DEFAULT_FDROID),
        Choice("Tsinghua TUNA · China", "https://mirrors.tuna.tsinghua.edu.cn/fdroid/repo"),
        Choice("Nanjing University · China", "https://mirrors.nju.edu.cn/fdroid/repo"),
        Choice("CERNET · China", "https://mirrors.cernet.edu.cn/fdroid/repo"),
        Choice("OSS Planet · Taiwan", "https://mirror.ossplanet.net/fdroid/repo"),
        Choice("Freedif · Singapore", "https://mirror.freedif.org/fdroid/repo"),
        Choice("Cyberbits · France", "https://mirror.cyberbits.eu/fdroid/repo"),
        Choice("tetaneutral.net · France", "https://fdroid.tetaneutral.net/fdroid/repo"),
        Choice("FAU · Germany", "https://ftp.fau.de/fdroid/repo"),
        Choice("AG DSN · Germany", "https://ftp.agdsn.de/fdroid/repo"),
        Choice("Kumi Systems · Austria", "https://mirror.kumi.systems/fdroid/repo"),
        Choice("Init7 · Switzerland", "https://mirror.init7.net/fdroid/repo"),
        Choice("dotsrc · Denmark", "https://mirrors.dotsrc.org/fdroid/repo"),
        Choice("Purdue · United States", "https://plug-mirror.rcac.purdue.edu/fdroid/repo"),
        Choice("FCIX · United States", "https://mirror.fcix.net/fdroid/repo"),
    )

    const val DEFAULT_FDROID = "https://f-droid.org/repo"

    private const val PREFS = "vyxel_net_routes"
    private const val KEY_PROXY = "github_proxy"
    private const val KEY_MIRROR = "fdroid_mirror"

    @Volatile
    var githubProxy: String = ""
        private set

    @Volatile
    var fdroidMirror: String = DEFAULT_FDROID
        private set

    private var prefs: android.content.SharedPreferences? = null

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        githubProxy = normaliseProxy(p.getString(KEY_PROXY, "").orEmpty())
        fdroidMirror = normaliseMirror(p.getString(KEY_MIRROR, DEFAULT_FDROID).orEmpty())
    }

    /** Blank turns the proxy off. Anything else must be an https address. */
    fun setGithubProxy(value: String) {
        githubProxy = normaliseProxy(value)
        prefs?.edit()?.putString(KEY_PROXY, githubProxy)?.apply()
    }

    fun setFdroidMirror(value: String) {
        fdroidMirror = normaliseMirror(value)
        prefs?.edit()?.putString(KEY_MIRROR, fdroidMirror)?.apply()
    }

    /** Measure the current connection instead of guessing from the user's IP/location. */
    suspend fun fastestMirror(): Choice? = coroutineScope {
        val permits = Semaphore(4)
        val client = okhttp3.OkHttpClient.Builder().callTimeout(5, java.util.concurrent.TimeUnit.SECONDS).build()
        FDROID_MIRRORS.map { choice -> async(Dispatchers.IO) {
            permits.withPermit {
                val started = System.nanoTime()
                try {
                    client.newCall(okhttp3.Request.Builder().url(choice.url + "/entry.jar")
                        .header("Range", "bytes=0-0").build()).execute().use { response ->
                        if (response.isSuccessful && response.body?.byteStream()?.read() != -1)
                            choice to (System.nanoTime() - started) else null
                    }
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { null }
            }
        } }.awaitAll().filterNotNull().minByOrNull { it.second }?.first
    }

    /** "https://host/" with exactly one trailing slash, or blank when unusable. */
    fun normaliseProxy(value: String): String {
        val trimmed = value.trim()
        if (trimmed.isBlank()) return ""
        val withScheme = if (trimmed.startsWith("http", ignoreCase = true)) trimmed else "https://$trimmed"
        if (!withScheme.startsWith("https://", ignoreCase = true)) return ""
        if (withScheme.toHttpUrlOrNull() == null) return ""
        return withScheme.trimEnd('/') + "/"
    }

    /** A repo address ending in the repo directory, no trailing slash. */
    fun normaliseMirror(value: String): String {
        val trimmed = value.trim().trimEnd('/')
        if (trimmed.isBlank()) return DEFAULT_FDROID
        val withScheme = if (trimmed.startsWith("http", ignoreCase = true)) trimmed else "https://$trimmed"
        if (!withScheme.startsWith("https://", ignoreCase = true)) return DEFAULT_FDROID
        if (withScheme.toHttpUrlOrNull() == null) return DEFAULT_FDROID
        return withScheme
    }

    /**
     * The address a request should really go to.
     *
     * Public so the system download manager — which saves module zips and APK copies
     * and has no interceptor — can be pointed at the same place.
     */
    fun rewrite(url: String): String {
        val proxy = githubProxy
        if (proxy.isNotEmpty() && isGithubFile(url)) return proxy + url
        val mirror = fdroidMirror
        if (mirror != DEFAULT_FDROID && url.startsWith("$DEFAULT_FDROID/")) {
            return mirror + url.removePrefix(DEFAULT_FDROID)
        }
        return url
    }

    /**
     * Release downloads, raw files and archives — the GitHub hosts gh-proxy serves.
     * The API host is deliberately absent.
     */
    private fun isGithubFile(url: String): Boolean {
        val u = url.lowercase()
        return u.startsWith("https://raw.githubusercontent.com/") ||
            u.startsWith("https://objects.githubusercontent.com/") ||
            u.startsWith("https://codeload.github.com/") ||
            u.startsWith("https://gist.githubusercontent.com/") ||
            (u.startsWith("https://github.com/") &&
                (u.contains("/releases/download/") || u.contains("/raw/") || u.contains("/archive/")))
    }

    /** Rewrites each request before it leaves; a no-op while both settings are default. */
    val interceptor = Interceptor { chain ->
        val request = chain.request()
        val original = request.url.toString()
        val target = rewrite(original)
        if (target == original) return@Interceptor chain.proceed(request)
        val url = target.toHttpUrlOrNull() ?: return@Interceptor chain.proceed(request)
        chain.proceed(request.newBuilder().url(url).build())
    }
}
