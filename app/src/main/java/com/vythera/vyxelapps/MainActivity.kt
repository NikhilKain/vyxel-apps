package com.vythera.vyxelapps

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vythera.vyxelapps.expressive.data.toGitHubRepo
import com.vythera.vyxelapps.expressive.ui.StoreViewModel
import com.vythera.vyxelapps.store.LocalAccountViewModel
import com.vythera.vyxelapps.store.VyxelStore
import java.util.Locale

/** Single native store UI. Catalog, download, install and update engines are unchanged. */
class MainActivity : ComponentActivity() {
    private companion object {
        /** The language the activity was last recreated for, so a mismatch can never loop. */
        @Volatile var recreatedFor: String? = null
    }
    private var widgetRequest by mutableStateOf<WidgetRequest?>(null)
    // Update alerts need this on Android 13+; the system remembers the answer.
    private val requestNotifications=registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
    override fun attachBaseContext(newBase: Context) {
        val code=newBase.getSharedPreferences("vyxel_prefs",Context.MODE_PRIVATE).getString("user_language_code","en") ?: "en"
        val locale=Locale.forLanguageTag(code);Locale.setDefault(locale)
        val config=Configuration(newBase.resources.configuration);config.setLocale(locale)
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent);setIntent(intent);widgetRequest=WidgetPack.request(intent)
    }
    override fun onResume() {super.onResume();AdminCheckIn.onResume();com.vythera.vyxelapps.expressive.install.InstallResultReceiver.onAppResumed(this)}
    override fun onPause() {com.vythera.vyxelapps.expressive.install.InstallResultReceiver.onAppPaused();AdminCheckIn.onPause();super.onPause()}
    override fun onStop() {
        if(android.os.Build.VERSION.SDK_INT>=33) {
            (window.decorView.getTag(R.id.vyxel_launch_ripple_tag) as? com.vythera.vyxelapps.store.LiquidRippleEffect)?.cancel()
        }
        super.onStop()
    }

    /** Original Vyxel launch: the splash icon grows while the liquid ripple spreads from it. */
    private fun configureLaunchAnimation(savedInstanceState: Bundle?) {
        if(savedInstanceState!=null || widgetRequest!=null || !android.animation.ValueAnimator.areAnimatorsEnabled()) return
        if(android.os.Build.VERSION.SDK_INT>=31) {
            splashScreen.setOnExitAnimationListener { splash ->
                var removed=false
                val remove=Runnable {if(!removed) {removed=true;splash.remove()}}
                try {
                    val icon=runCatching {splash.iconView}.getOrNull()
                    val location=IntArray(2)
                    icon?.getLocationInWindow(location)
                    com.vythera.vyxelapps.store.LiquidRippleLauncher.trigger(window.decorView,
                        icon?.let {location[0]+it.width/2f},icon?.let {location[1]+it.height/2f})
                    icon?.animate()?.scaleX(1.25f)?.scaleY(1.25f)?.setDuration(450L)
                        ?.setInterpolator(android.view.animation.DecelerateInterpolator())?.start()
                    splash.animate().alpha(0f).setDuration(450L)
                        .setInterpolator(android.view.animation.AccelerateInterpolator()).withEndAction(remove).start()
                    window.decorView.postDelayed(remove,850L)
                } catch(_: Exception) {remove.run()}
            }
        } else {
            window.decorView.post {if(!isFinishing && !isDestroyed) com.vythera.vyxelapps.store.LiquidRippleLauncher.trigger(window.decorView)}
        }
    }

    /** Set once the real UI (or the start-up error) has composed; releases the splash. */
    @Volatile private var contentReady=false

    /**
     * Keeps the system splash up while saved state loads in the background, so the first frame people see is Home in their own theme,
     * not a loading screen or Material standing in for it. The main thread stays free, so
     * the splash and its ripple exit stay smooth. Capped so a stuck load never holds the app.
     */
    private fun holdFirstFrameUntilReady() {
        val content=findViewById<android.view.View>(android.R.id.content)
        val giveUpAt=android.os.SystemClock.uptimeMillis()+5_000
        content.viewTreeObserver.addOnPreDrawListener(object: android.view.ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if(!contentReady && android.os.SystemClock.uptimeMillis()<giveUpAt) return false
                content.viewTreeObserver.removeOnPreDrawListener(this)
                return true
            }
        })
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState);enableEdgeToEdge();widgetRequest=WidgetPack.request(intent)
        configureLaunchAnimation(savedInstanceState)
        holdFirstFrameUntilReady()
        AdminCheckIn.start(this)
        setContent {
            val accounts: LocalAccountViewModel = viewModel()
            val store: StoreViewModel = viewModel()
            val app: AppViewModel = viewModel()
            if(!app.initialized) {
                // Normally never drawn: the system splash covers this wait. It shows only for
                // a start-up error (with Retry), or if loading outlasts the splash's cap.
                if(app.initializationError!=null) SideEffect {contentReady=true}
                com.vythera.vyxelapps.store.StartupScreen(app.initializationError) {viewModelStore.clear();recreate()}
                return@setContent
            }
            SideEffect {contentReady=true}
            LaunchedEffect(accounts,store,app) {
                val bridge=com.vythera.vyxelapps.store.sync.AppSyncBridge(store,app,accounts)
                store.syncBridge=bridge
                accounts.attach(bridge)
            }
            LaunchedEffect(store,app) {
                store.installedSnapshot.collect {snapshot -> if(snapshot!=null) app.reconcileInstalled(snapshot)}
            }
            DisposableEffect(store,app) {
                store.onInstalled={item,path,pkg -> app.recordInstall(item.toGitHubRepo(),item.version.orEmpty(),path,pkg)}
                store.onUninstalled={app.clearRemovedApps()}
                val observer=androidx.lifecycle.LifecycleEventObserver {_,event ->
                    if(event==androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                        store.refreshInstalled()
                        app.refreshUpdatesIfStale()
                    }
                    if(event==androidx.lifecycle.Lifecycle.Event.ON_STOP) app.flushNavGlassSettings()
                    // Leaving the app is the last good moment to back up.
                    if(event==androidx.lifecycle.Lifecycle.Event.ON_PAUSE) accounts.flush()
                }
                lifecycle.addObserver(observer)
                onDispose {lifecycle.removeObserver(observer);store.onInstalled=null;store.onUninstalled=null}
            }
            // Derived, so the root only recomposes when the language itself changes.
            val language by remember(app) {derivedStateOf {app.state.settings.language}}
            // Apply the chosen language to the activity's locale too (dates, numbers and
            // right-to-left layout), then recreate once so the configuration takes hold.
            LaunchedEffect(language) {
                val code=translationCodeFor(language)
                val prefs=getSharedPreferences("vyxel_prefs",Context.MODE_PRIVATE)
                if(prefs.getString("user_language_code","en")!=code) prefs.edit().putString("user_language_code",code).commit()
                if(resources.configuration.locales[0].language!=code && recreatedFor!=code) {recreatedFor=code;recreate()}
            }
            LaunchedEffect(Unit) {
                if(android.os.Build.VERSION.SDK_INT>=33 &&
                    checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)
                    requestNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
            val tr=remember(language) {com.vythera.vyxelapps.i18n.translatorFor(language)}
            val strings=remember(language) {com.vythera.vyxelapps.i18n.fillEnglishDefaults(stringsForLanguage(language).copy(),tr)}
            val nav=remember(language) {com.vythera.vyxelapps.i18n.fillEnglishDefaults(navStringsForLanguage(language).copy(),tr)}
            val expressive=remember(language) {com.vythera.vyxelapps.i18n.fillEnglishDefaults(com.vythera.vyxelapps.expressive.ui.expressiveStringsFor(language).copy(),tr)}
            LaunchedEffect(language) {store.currentLanguage=language;store.setStrings(expressive)}
            CompositionLocalProvider(LocalStrings provides strings,LocalNavStrings provides nav,
                com.vythera.vyxelapps.expressive.ui.LocalExpressiveStrings provides expressive,
                com.vythera.vyxelapps.i18n.LocalTr provides tr) {
                com.vythera.vyxelapps.store.ProvideUiScale {VyxelStore(accounts,store,app,widgetRequest) {widgetRequest=null;intent.removeExtra(WidgetPack.EXTRA_DESTINATION)}}
                AdminCheckIn.lock?.let {lock -> com.vythera.vyxelapps.expressive.ui.theme.VyxelTheme {AdminLockScreen(lock)}}
            }
        }
    }
}
