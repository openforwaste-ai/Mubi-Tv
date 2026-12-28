package com.nuvio.tv

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.StrictMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.NetworkFetcher
import coil3.network.okhttp.asNetworkClient
import com.nuvio.tv.core.image.CollectionCoverNetworkClient
import com.nuvio.tv.core.image.CustomPosterFallbackInterceptor
import com.nuvio.tv.core.image.HardwareBitmapSettingInterceptor
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.gif.GifDecoder
import coil3.gif.AnimatedImageDecoder
import coil3.svg.SvgDecoder
import coil3.request.crossfade
import coil3.request.allowHardware
import coil3.request.allowRgb565
import coil3.bitmapFactoryMaxParallelism

import okio.Path.Companion.toOkioPath
import com.nuvio.tv.core.diagnostics.SessionRecorder
import com.nuvio.tv.core.diagnostics.SentryInitializer
import com.nuvio.tv.core.image.StaleWhileRevalidateCacheStrategy
import com.nuvio.tv.core.runtime.PluginRuntimeHooks
import com.nuvio.tv.core.sync.androidtv.AndroidTvChannelSyncService
import com.nuvio.tv.core.network.IPv4FirstDns
import com.nuvio.tv.core.network.NoDelaySocketFactory
import com.nuvio.tv.core.network.imageConnectivityChecker
import com.nuvio.tv.data.local.AddonPreferences
import com.nuvio.tv.data.repository.CatalogCrawlerJobService
import com.nuvio.tv.data.repository.CatalogHealthCrawler
import com.nuvio.tv.data.repository.ServerHealthStore
import com.nuvio.tv.data.local.ImagePerformancePreferences
import com.nuvio.tv.data.local.SentrySettingsDataStore
import com.nuvio.tv.data.mediaserver.DefaultServerSeed
import com.nuvio.tv.data.mediaserver.ServerRepository
import com.nuvio.tv.data.mediaserver.ServerUserStateProjection
import com.nuvio.tv.data.mediaserver.plex.PlexArtworkInterceptor
import com.nuvio.tv.data.mediaserver.plex.PlexArtworkSigner
import com.nuvio.tv.data.mediaserver.silo.SiloArtworkInterceptor
import com.nuvio.tv.data.mediaserver.silo.SiloArtworkRefresher
import com.nuvio.tv.data.simkl.SimklAnimeIdPreferenceHolder
import com.nuvio.tv.ui.mobile.isMobileTestBuild
import com.nuvio.tv.ui.screens.home.HomeCatalogPrefetcher
import com.nuvio.tv.ui.screens.settings.MemoryBudget
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@HiltAndroidApp
class NuvioApplication : Application(), SingletonImageLoader.Factory {

    @Inject lateinit var androidTvChannelSyncService: Lazy<AndroidTvChannelSyncService>
    @Inject lateinit var sentrySettingsDataStore: SentrySettingsDataStore
    @Inject lateinit var imagePerformancePreferences: ImagePerformancePreferences
    @Inject lateinit var simklAnimeIdPreferenceHolder: SimklAnimeIdPreferenceHolder
    @Inject lateinit var serverUserStateProjection: Lazy<ServerUserStateProjection>
    @Inject lateinit var plexArtworkSigner: Lazy<PlexArtworkSigner>
    @Inject lateinit var siloArtworkRefresher: Lazy<SiloArtworkRefresher>
    @Inject lateinit var homeCatalogPrefetcher: Lazy<HomeCatalogPrefetcher>
    @Inject lateinit var catalogHealthCrawler: Lazy<CatalogHealthCrawler>
    @Inject lateinit var pluginManager: com.nuvio.tv.core.plugin.PluginManager
    @Inject lateinit var addonPreferences: AddonPreferences
    @Inject lateinit var serverRepository: ServerRepository

    /**
     * One-time disable of the seeded PenguPlay Jellyfin connection
     * (kept, not removed): playback now uses the PenguPlay addon, whose
     * stable URLs also let the disk cache hit across sessions. Runs
     * once, so manually re-enabling the server in settings is respected.
     */
    private fun disableSeededPenguPlayServer(prefs: android.content.SharedPreferences) {
        if (prefs.getBoolean("penguplay_server_disabled_v1", false)) return
        serverRepository.uiState.value.connections
            .filter { it.providerId == DefaultServerSeed.PROVIDER_ID }
            .forEach { serverRepository.setEnabled(it.id, enabled = false) }
        prefs.edit().putBoolean("penguplay_server_disabled_v1", true).apply()
    }

    /**
     * One-time first-launch sign-in to the personal default Jellyfin
     * server (see [DefaultServerSeed]) so it is connected out of the
     * box, then disabled once (see [disableSeededPenguPlayServer]) in
     * favor of the PenguPlay addon. Runs at most once per install: the done-flag is
     * persisted after the attempt, an already-connected server for the
     * address is left untouched, and removing the server later in
     * settings is never undone by re-seeding.
     */
    private suspend fun seedDefaultServerIfNeeded() {
        val prefs = getSharedPreferences("server_seed", MODE_PRIVATE)
        // The seeded PenguPlay server ships with its catalog-metadata (poster
        // metadata) addon OFF. Connections seeded by older builds had it on,
        // so switch it off once for installs that already seeded.
        if (!prefs.getBoolean("penguplay_catalog_metadata_off_v1", false)) {
            serverRepository.uiState.value.connections
                .filter { it.providerId == DefaultServerSeed.PROVIDER_ID }
                .forEach { serverRepository.setCatalogMetadata(it.id, enabled = false) }
            prefs.edit().putBoolean("penguplay_catalog_metadata_off_v1", true).apply()
        }
        if (prefs.getBoolean("default_server_seeded_v3", false)) {
            disableSeededPenguPlayServer(prefs)
            return
        }
        val provider = serverRepository.providers
            .firstOrNull { it.id == DefaultServerSeed.PROVIDER_ID } ?: return
        // Retry a few times within this launch (first-launch network /
        // profile races), then leave the flag unset so the next launch
        // tries again. The flag is only persisted after a completed
        // attempt — v2 burned its flag on the old mis-transcribed
        // password, so corrected credentials ship under v3.
        repeat(3) { attempt ->
            try {
                val alreadyConnected = serverRepository.uiState.value.connections.any { connection ->
                    connection.providerId == DefaultServerSeed.PROVIDER_ID &&
                        connection.address.trimEnd('/').equals(
                            DefaultServerSeed.ADDRESS.trimEnd('/'), ignoreCase = true
                        )
                }
                if (!alreadyConnected) {
                    val connection = serverRepository.connect(
                        provider = provider,
                        address = DefaultServerSeed.ADDRESS,
                        username = DefaultServerSeed.USERNAME,
                        password = DefaultServerSeed.PASSWORD
                    )
                }
                prefs.edit().putBoolean("default_server_seeded_v3", true).apply()
                disableSeededPenguPlayServer(prefs)
                return
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w(
                    "NuvioApplication",
                    "Default server seed attempt ${attempt + 1} failed " +
                        "(${e.javaClass.simpleName}: ${e.message}); will retry"
                )
                if (attempt < 2) delay(15_000)
            }
        }
    }

    private val appStartupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val deferredServicesStarted = java.util.concurrent.atomic.AtomicBoolean(false)

    fun startDeferredServices() {
        if (!deferredServicesStarted.compareAndSet(false, true)) return
        appStartupScope.launch {
            androidTvChannelSyncService.get().start()
        }
    }

    companion object {
        /**
         * Shared cookie jar for CloudStream extension HTTP requests.
         * Accessible so the player's OkHttpClient can share cookies
         * obtained during scraping (e.g., session tokens needed for playback).
         */
        val extensionCookieJar: CookieJar = object : CookieJar {
            private val store = ConcurrentHashMap<String, MutableList<Cookie>>()

            override fun loadForRequest(url: HttpUrl): List<Cookie> {
                val hostCookies = store[url.host] ?: return emptyList()
                synchronized(hostCookies) {
                    return hostCookies.filter { cookie ->
                        cookie.expiresAt > System.currentTimeMillis()
                    }
                }
            }

            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                val hostCookies = store.getOrPut(url.host) { mutableListOf() }
                synchronized(hostCookies) {
                    cookies.forEach { newCookie ->
                        hostCookies.removeAll { it.name == newCookie.name }
                        hostCookies.add(newCookie)
                    }
                }
            }
        }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (SessionRecorder.isEnabled()) {
            SessionRecorder.log("app", "onTrimMemory level=$level")
            SessionRecorder.flushNow()
        }
    }

    override fun onCreate() {
        // Before super.onCreate(): Hilt creates injected services there, and the budget is read once.
        MemoryBudget.init(this)
        super.onCreate()
        // Test app only: start recording the whole session (every
        // tap, pick, retry and load time, plus crashes) from the
        // very first moment, for exported bug reports.
        if (isMobileTestBuild) {
            SessionRecorder.start(this)
        }
        registerActivityLifecycleCallbacks(com.nuvio.tv.core.usenet.UsenetAppLifecycle())
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                if (activity is MainActivity) {
                    appStartupScope.launch { homeCatalogPrefetcher.get().startIfNeeded() }
                    appStartupScope.launch {
                        ServerHealthStore.initialize(this@NuvioApplication)
                        ServerHealthStore.importMasterIfNeeded(this@NuvioApplication)
                    }
                    if (isMobileTestBuild) {
                        // System-scheduled background bursts keep server
                        // research progressing even when the app is swiped
                        // away; the foreground loop covers app-open time.
                        CatalogCrawlerJobService.schedule(this@NuvioApplication)
                        appStartupScope.launch { catalogHealthCrawler.get().start() }
                    }
                    appStartupScope.launch { serverUserStateProjection.get().start() }
                }
            }
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
        SentryInitializer.start(this, sentrySettingsDataStore)
        PluginRuntimeHooks.onApplicationCreate(this)
        // One-time install of the bundled default extension repository
        // (user-removable from the Plugins screen; never re-added after removal).
        appStartupScope.launch {
            // One-time seeding of the fast torrent addons (test build
            // only; the seed function itself no-ops in regular builds).
            // Runs FIRST, before the plugin-repo seed below fetches
            // over the network: on a fresh test-build install the
            // first searches must already find the seeded addons, so
            // tapping a poster and pressing Play works on the very
            // first run with nothing to enable by hand. This is a
            // fast local DataStore write, so nothing else waits on
            // the network for it.
            runCatching { addonPreferences.seedMobileTestFastAddonsIfNeeded() }
                .onFailure { android.util.Log.w("NuvioApplication", "Mobiletest fast addon seed failed: ${it.message}") }
            runCatching { pluginManager.seedDefaultRepositoryIfNeeded() }
                .onFailure { android.util.Log.w("NuvioApplication", "Default repo seed failed: ${it.message}") }
            // One-time removal of the custom MovieBox/NetMirror stream
            // addons seeded by earlier builds.
            runCatching { addonPreferences.removeCustomStreamAddonsIfNeeded() }
                .onFailure { android.util.Log.w("NuvioApplication", "Custom stream addon removal failed: ${it.message}") }
            // One-time seeding of the PenguPlay addon.
            runCatching { addonPreferences.seedPenguPlayAddonIfNeeded() }
                .onFailure { android.util.Log.w("NuvioApplication", "PenguPlay addon seed failed: ${it.message}") }
            // One-time sign-in to the personal default Jellyfin server.
            runCatching { seedDefaultServerIfNeeded() }
                .onFailure { android.util.Log.w("NuvioApplication", "Default server seed failed: ${it.message}") }
        }
        // Load locale synchronously so it's available before Activity.attachBaseContext.
        // SharedPreferences reads are fast (cached in memory after first access).
        val tag = getSharedPreferences("app_locale", Context.MODE_PRIVATE)
            .getString("locale_tag", null)
        LocaleCache.localeTag = tag ?: ""
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    override fun newImageLoader(context: android.content.Context): ImageLoader {
        val lean = com.nuvio.tv.ui.theme.CinemaDevice.isLowEnd(context)
        val imageOkHttpClient by lazy {
            val imageDispatcher = okhttp3.Dispatcher().apply {
                maxRequests = if (lean) 12 else 32
                maxRequestsPerHost = if (lean) 6 else 16
            }
            OkHttpClient.Builder()
                .dispatcher(imageDispatcher)
                .dns(IPv4FirstDns())
                .socketFactory(NoDelaySocketFactory)
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(5, TimeUnit.SECONDS)
                // Room for the one slow-path retry below to use longer timeouts; without
                // this the whole call was capped at 8s and the retry was cut off.
                .callTimeout(20, TimeUnit.SECONDS)
                .addInterceptor(PlexArtworkInterceptor { if (::plexArtworkSigner.isInitialized) plexArtworkSigner.get() else null })
                .addNetworkInterceptor(PlexArtworkInterceptor.Token { if (::plexArtworkSigner.isInitialized) plexArtworkSigner.get() else null })
                .addInterceptor(SiloArtworkInterceptor({ if (::siloArtworkRefresher.isInitialized) siloArtworkRefresher.get() else null }))
                .addInterceptor { chain ->
                    try {
                        chain.proceed(chain.request())
                    } catch (e: java.net.SocketTimeoutException) {
                        // A picture that timed out on a slow network needs MORE time on the
                        // second try, not less. The old retry shortened the timeouts, so a
                        // slow picture failed again and stayed blank.
                        chain.withConnectTimeout(6, TimeUnit.SECONDS)
                            .withReadTimeout(10, TimeUnit.SECONDS)
                            .proceed(chain.request())
                    }
                }
                .followRedirects(true)
                .followSslRedirects(true)
                .build()
        }

        val imageLoaderRef: () -> ImageLoader = { SingletonImageLoader.get(this) }

        return ImageLoader.Builder(this)
            .components {
                add(HardwareBitmapSettingInterceptor { imagePerformancePreferences.hardwareBitmapsEnabled })
                add(CustomPosterFallbackInterceptor())
                if (Build.VERSION.SDK_INT >= 28) {
                    add(AnimatedImageDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
                add(SvgDecoder.Factory())
                add(
                    NetworkFetcher.Factory(
                        networkClient = { CollectionCoverNetworkClient(imageOkHttpClient.asNetworkClient()) },
                        cacheStrategy = {
                            StaleWhileRevalidateCacheStrategy(
                                revalidationClient = { imageOkHttpClient },
                                imageLoaderProvider = imageLoaderRef,
                            )
                        },
                        connectivityChecker = ::imageConnectivityChecker,
                    )
                )
            }
            .memoryCache {
                val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                val memoryInfo = ActivityManager.MemoryInfo()
                activityManager.getMemoryInfo(memoryInfo)
                val totalRamMb = memoryInfo.totalMem / (1024 * 1024)
                // Low-RAM devices (≤2GB): use 0.15 — larger cache reduces GC pressure
                // from rapid bitmap eviction during scrolling.
                // Mid-range devices (≤3GB): use 0.20 for decent image caching.
                // Normal devices (>3GB): use 0.25 for snappy image loading.
                val cachePercent = when {
                    totalRamMb <= 2048 -> 0.15
                    totalRamMb <= 3072 -> 0.20
                    else -> 0.25
                }
                // maxSizePercent takes the share of largeMemoryClass under largeHeap (512 MB on
                // 1 GB TVs, ~77 MB of bitmaps), so when MemoryBudget sizes from a smaller heap on
                // such a TV the cache takes its share from that heap too.
                val budgetHeapBytes = MemoryBudget.heapMb * 1024L * 1024L
                val builder = MemoryCache.Builder()
                if (budgetHeapBytes < Runtime.getRuntime().maxMemory()) {
                    builder.maxSizeBytes((budgetHeapBytes * cachePercent).toLong())
                } else {
                    builder.maxSizePercent(context, cachePercent)
                }
                builder.build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache").toOkioPath())
                    .maxSizeBytes(com.nuvio.tv.core.DiskCacheBudget.ARTWORK)
                    .build()
            }
            .crossfade(false)
            .precision(coil3.size.Precision.INEXACT)
            .allowHardware(false)
            .allowRgb565(imagePerformancePreferences.rgb565Enabled)
            .bitmapFactoryMaxParallelism(if (lean) 2 else 4)
            .build()
    }
}
