package com.nuvio.tv

import android.view.MotionEvent

import androidx.compose.material3.TextButton

import androidx.compose.material3.AlertDialog

import androidx.compose.ui.zIndex
import com.nuvio.tv.ui.theme.CinemaGlyphs
import com.nuvio.tv.ui.screens.home.cinema.LocalCinemaPlace
import com.nuvio.tv.ui.screens.home.cinema.CinemaPlace
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import com.nuvio.tv.ui.screens.home.cinema.LocalCinemaProfile
import com.nuvio.tv.ui.screens.home.cinema.CinemaProfile
import com.nuvio.tv.ui.util.isRtlLayout
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.core.view.WindowCompat
import com.nuvio.tv.ui.mobile.setMobileContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.widthIn
import com.nuvio.tv.ui.components.tvKeyClick
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.nuvio.tv.ui.screens.ambient.AmbientIdleController
import com.nuvio.tv.ui.screens.ambient.AmbientModeHost
import com.nuvio.tv.ui.screens.ambient.LocalAmbientIdleController
import com.nuvio.tv.ui.components.LocalStartupLoadingState
import com.nuvio.tv.ui.components.tvKeyClick
import com.nuvio.tv.ui.components.LocalStartupSplashEnabled
import com.nuvio.tv.ui.components.StartupLoadingState
import com.nuvio.tv.ui.components.StartupDestination
import com.nuvio.tv.ui.components.shouldShowStartupSplash
import com.nuvio.tv.ui.components.startupDestinationForRoute
import com.nuvio.tv.core.runtime.PluginRuntimeHooks
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.os.ConfigurationCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.lifecycleScope
import androidx.metrics.performance.JankStats
import androidx.metrics.performance.PerformanceMetricsState
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.DrawerValue
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.ModalNavigationDrawer
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import androidx.tv.material3.contentColorFor
import androidx.tv.material3.rememberDrawerState
import com.nuvio.tv.R
import com.nuvio.tv.core.auth.AuthManager
import com.nuvio.tv.core.auth.DeviceSessionRegistration
import com.nuvio.tv.core.deeplink.DeepLinkHandler
import com.nuvio.tv.core.deeplink.DeepLinkInstallResult
import com.nuvio.tv.data.repository.TrackingAddonConsentController
import com.nuvio.tv.ui.components.TrackingAddonConsentDialog
import com.nuvio.tv.core.deeplink.DeepLinkParser
import com.nuvio.tv.core.player.PlayerWindowBackdrop
import com.nuvio.tv.core.party.PartyRepository
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.sync.ProfileSyncService
import com.nuvio.tv.core.sync.StartupSyncService
import com.nuvio.tv.core.tracking.TrackingProgressRefreshCoordinator
import com.nuvio.tv.core.tracking.TrackingRefreshIntent
import com.nuvio.tv.data.local.AppOnboardingDataStore
import com.nuvio.tv.data.local.AuthSessionNoticeDataStore
import com.nuvio.tv.data.local.ExperienceModeDataStore
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.local.StartupAuthNotice
import com.nuvio.tv.data.local.ThemeDataStore
import com.nuvio.tv.data.repository.MemberAccessRepository
import com.nuvio.tv.data.remote.supabase.AvatarRepository
import com.nuvio.tv.data.simkl.SimklRewatchConsentRepository
import com.nuvio.tv.domain.model.AppFont
import com.nuvio.tv.domain.model.AppTheme
import com.nuvio.tv.domain.model.CustomThemeColors
import com.nuvio.tv.domain.model.AuthState
import com.nuvio.tv.domain.model.CardDepthStyle
import com.nuvio.tv.domain.model.CosmeticEntitlement
import com.nuvio.tv.domain.model.DiscoverLocation
import com.nuvio.tv.domain.model.ExperienceMode
import com.nuvio.tv.domain.model.MemberAccess
import com.nuvio.tv.domain.model.SettingsUiStyle
import com.nuvio.tv.domain.model.resolveAppTheme
import com.nuvio.tv.domain.model.resolveCustomThemeColors
import com.nuvio.tv.domain.deeplink.AppDeepLink
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.ui.components.NuvioScrollDefaults
import com.nuvio.tv.ui.components.BrandWordmark
import com.nuvio.tv.ui.components.LocalCardDepthStyle
import com.nuvio.tv.ui.components.LocalLandscapePosterMode
import com.nuvio.tv.ui.components.LocalAlwaysBackdropWithLogo
import com.nuvio.tv.ui.components.ProfileAvatarCircle
import com.nuvio.tv.ui.components.RewatchPromptOverlay
import com.nuvio.tv.ui.navigation.LocalNavViewModelStoreOwner
import com.nuvio.tv.ui.navigation.NuvioNavHost
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.navigation.rememberNavSessionViewModelStoreOwner
import com.nuvio.tv.ui.screens.party.PartyEffects
import com.nuvio.tv.ui.membership.LocalMemberAccess
import com.nuvio.tv.ui.screens.account.AuthQrSignInScreen
import com.nuvio.tv.ui.screens.addon.EssentialAddonSetupScreen
import com.nuvio.tv.ui.screens.profile.ProfileSelectionScreen
import com.nuvio.tv.ui.theme.NuvioComponents
import com.nuvio.tv.ui.theme.NuvioLayout
import com.nuvio.tv.ui.theme.NuvioMotion
import com.nuvio.tv.ui.theme.NuvioPrimitives
import com.nuvio.tv.ui.theme.NuvioRadii
import com.nuvio.tv.ui.theme.NuvioStrokes
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.ThemeColors
import com.nuvio.tv.ui.theme.accentBrush
import com.nuvio.tv.ui.theme.brandWordmarkResource
import com.nuvio.tv.ui.util.LocalFastHorizontalNavigationEnabled
import com.nuvio.tv.ui.util.LocalRecompositionHighlighterEnabled
import com.nuvio.tv.ui.util.rememberDrawerItemFocusRequesters
import com.nuvio.tv.ui.util.rememberRawSvgPainter
import com.nuvio.tv.updater.UpdateViewModel
import com.nuvio.tv.updater.ui.UpdateBannerHost
import dagger.hilt.android.AndroidEntryPoint
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.BoxWithConstraints

val LocalSidebarExpanded = compositionLocalOf { false }
val LocalRootContentInset = compositionLocalOf { 0.dp }
val LocalContentFocusRequester = compositionLocalOf { FocusRequester.Default }

private const val SIDEBAR_AUTO_COLLAPSE_DELAY_MS = 3_000L
private const val SIDEBAR_FOCUS_RECOVERY_ATTEMPTS = 15

private const val MAX_SUPPORTED_FONT_SCALE = 1.15f

/** Carries the active profile's picture choice down to the Cinema hero. */
private class CinemaAvatarChoice(val avatarId: String?, val defaultImage: String?, val onChoose: (String?) -> Unit)

private val LocalCinemaAvatarChoice =
    androidx.compose.runtime.staticCompositionLocalOf<CinemaAvatarChoice?> { null }

data class DrawerItem(
    val route: String,
    val label: String,
    val iconRes: Int? = null,
    val icon: ImageVector? = null
)

private data class MainUiPrefs(
    val theme: AppTheme = AppTheme.WHITE,
    val customThemeColors: CustomThemeColors = CustomThemeColors.Default,
    val memberAccess: MemberAccess = MemberAccess.None,
    val font: AppFont = AppFont.INTER,
    val amoledMode: Boolean = false,
    val amoledSurfacesMode: Boolean = false,
    val hasChosenLayout: Boolean? = null,
    val experienceMode: ExperienceMode? = null,
    val experienceModeLoaded: Boolean = false,
    val addonSetupSkipped: Boolean = false,
    val sidebarCollapsed: Boolean = false,
    val modernSidebarEnabled: Boolean = false,
    val modernSidebarBlurPref: Boolean = false,
    val cinemaLayout: Boolean = false,
    val discoverLocation: DiscoverLocation? = null,
    val hideCalendar: Boolean = false,
    val smoothBringIntoViewEnabled: Boolean = true,
    val fastHorizontalNavigationEnabled: Boolean = false,
    val composeHighlighterEnabled: Boolean = false,
    val settingsUiStyle: SettingsUiStyle = SettingsUiStyle.CLASSIC,
    val cardDepthStyle: CardDepthStyle = CardDepthStyle(),
    val landscapePosterMode: Boolean = false,
    val alwaysBackdropWithLogo: Boolean = false
)

@AndroidEntryPoint
open class MainActivity : ComponentActivity() {

    @Inject
    lateinit var themeDataStore: ThemeDataStore

    @Inject
    lateinit var layoutPreferenceDataStore: LayoutPreferenceDataStore

    @Inject
    lateinit var experienceModeDataStore: ExperienceModeDataStore

    @Inject
    lateinit var memberAccessRepository: MemberAccessRepository

    @Inject
    lateinit var libraryRepository: com.nuvio.tv.domain.repository.LibraryRepository

    @Inject
    lateinit var addonRepository: AddonRepository

    @Inject
    lateinit var trackingProgressRefreshCoordinator: TrackingProgressRefreshCoordinator

    @Inject
    lateinit var startupSyncService: StartupSyncService

    @Inject
    lateinit var profileSyncService: ProfileSyncService

    @Inject
    lateinit var profileManager: ProfileManager

    @Inject
    lateinit var authManager: AuthManager

    @Inject
    lateinit var deviceSessionRegistration: DeviceSessionRegistration

    @Inject
    lateinit var authSessionNoticeDataStore: AuthSessionNoticeDataStore

    @Inject
    lateinit var appOnboardingDataStore: AppOnboardingDataStore

    @Inject
    lateinit var avatarRepository: AvatarRepository

    @Inject
    lateinit var trailerPlayerPool: com.nuvio.tv.core.player.TrailerPlayerPool

    @Inject
    lateinit var backgroundTrailerController: com.nuvio.tv.core.player.BackgroundTrailerController

    @Inject
    lateinit var externalPlaybackTracker: com.nuvio.tv.core.player.ExternalPlaybackTracker

    @Inject
    lateinit var deepLinkHandler: DeepLinkHandler

    @Inject
    lateinit var trackingAddonConsentController: TrackingAddonConsentController

    @Inject
    lateinit var partyRepository: PartyRepository

    /*
     * Held in the activity, not in the player screen: the rewatch question has to survive navigation,
     * the way mobile holds it in `MainAppContent.kt`. `SimklRewatchConsentRepository` is a `@Singleton`
     * and not a `@HiltViewModel`, so it is injected into the activity, not taken from `hiltViewModel`.
     */
    @Inject
    lateinit var rewatchConsentRepository: SimklRewatchConsentRepository

    private val pendingDeepLinkUrl = MutableStateFlow<String?>(null)
    private val pendingLaunchIntent = MutableStateFlow<Intent?>(null)

    private lateinit var jankStats: JankStats

    /** Activity-level launcher for external video players. Survives all navigation changes. */
    private val externalPlayerLauncher = registerForActivityResult(
        com.nuvio.tv.core.player.ExternalPlayerResultContract()
    ) { result ->
        Log.d("MainActivity", "External player ActivityResult: $result")
        externalPlaybackTracker.onActivityResult(result)
    }

    /** True until the first onResume after onCreate completes. */
    private var isFirstResumeAfterCreate = false

    @OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
    override fun attachBaseContext(newBase: Context) {
        val tag = LocaleCache.localeTag.takeIf { it != LocaleCache.UNSET }

        if (!tag.isNullOrEmpty()) {
            val locale = Locale.forLanguageTag(tag)
            Locale.setDefault(locale)
            val config = Configuration(newBase.resources.configuration)
            config.setLocale(locale)
            super.attachBaseContext(newBase.createConfigurationContext(config))
        } else {
            // Cache not ready yet (very early cold start) — use system locale
            // The IO coroutine in Application.onCreate will finish before any activity
            // is usually created, but if not, we just use system locale until next launch
            super.attachBaseContext(newBase)
        }
    }

    private var openingAnimation by mutableStateOf<OpeningAnimation?>(null)

    @OptIn(ExperimentalFoundationApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) TvNavFocusHub.onAppStart()
        com.nuvio.tv.ui.mobile.TouchUiBridge.init()
        if (com.nuvio.tv.ui.mobile.CrashReporter.showLastCrash(this)) return
        isFirstResumeAfterCreate = true
        window?.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))

        // Wire the Activity-level launcher to the tracker
        externalPlaybackTracker.activityLauncher = externalPlayerLauncher

        PluginRuntimeHooks.onActivityCreate(this)

        window?.decorView?.post {
            val snapshot = com.nuvio.tv.core.player.DisplayCapabilities.detect(this)
            com.nuvio.tv.core.player.DisplayCapabilities.logSummary(snapshot)
        }

        // Extract extras set by the Continue Watching launcher channel preview programs.
        val isFreshLaunch = isFreshLaunchIntent(
            hasSavedInstanceState = savedInstanceState != null,
            intentFlags = intent?.flags ?: 0
        )
        val launchContentId = intent?.getStringExtra("contentId")?.takeIf { isFreshLaunch }
        val launchContentType = intent?.getStringExtra("contentType")
        val launchMode = intent?.getStringExtra("launchMode")
        val launchVideoId = intent?.getStringExtra("videoId")
        val launchName = intent?.getStringExtra("name")
        val launchPoster = intent?.getStringExtra("poster")
        val launchBackdrop = intent?.getStringExtra("backdrop")
        val launchLogo = intent?.getStringExtra("logo")
        val launchSeason = intent?.getIntExtra("season", -1)?.takeIf { it >= 0 }
        val launchEpisode = intent?.getIntExtra("episode", -1)?.takeIf { it >= 0 }
        val launchEpisodeTitle = intent?.getStringExtra("episodeTitle")
        captureDeepLinkIntent(intent)

        // App-wide edge-to-edge: draw behind transparent system bars everywhere
        // (no opaque black strip). Screens that need it apply WindowInsets
        // padding in Compose; the player toggles its own immersive flags.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        // Always-dark UI: keep system icons light (white) over the transparent bars,
        // regardless of the DayNight app theme variant.
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        setMobileContent {
            var hasSelectedProfileThisSession by rememberSaveable { mutableStateOf(false) }
            var startupSession by remember { mutableIntStateOf(0) }
            // Triggered immediately on profile click (before system confirms selection).
            var splashTriggered by remember { mutableStateOf(false) }
            var onboardingCompletedThisSession by remember { mutableStateOf(false) }
            var onboardingProfileSyncInProgress by remember { mutableStateOf(false) }
            val hasSeenAuthQrFlow = remember(appOnboardingDataStore) {
                appOnboardingDataStore.hasSeenAuthQrOnFirstLaunch.map<Boolean, Boolean?> { it }
            }
            val hasSeenAuthQrOnFirstLaunch by hasSeenAuthQrFlow.collectAsState(initial = null)
            val authState by authManager.authState.collectAsState()
            val context = LocalContext.current

            LaunchedEffect(authSessionNoticeDataStore, context) {
                authSessionNoticeDataStore.pendingNotice.collect { notice ->
                    if (notice == StartupAuthNotice.NUVIO) {
                        Toast.makeText(
                            context,
                            context.getString(R.string.auth_notice_nuvio_logged_out),
                            Toast.LENGTH_LONG
                        ).show()
                        authSessionNoticeDataStore.consumeNotice(notice)
                    }
                }
            }

            val activeProfileId by profileManager.activeProfileId.collectAsState()
            val startupSplashEnabled by profileManager.startupSplashEnabled.collectAsState()
            val startupLoadingState = remember(activeProfileId, startupSession) { StartupLoadingState() }
            var postStartupReady by remember { mutableStateOf(false) }
            LaunchedEffect(startupLoadingState.complete) {
                if (startupLoadingState.complete) {
                    postStartupReady = true
                }
            }
            LaunchedEffect(Unit) {
                kotlinx.coroutines.delay(3_000L)
                postStartupReady = true
            }

            if (postStartupReady) {
                PartyEffects(partyRepository)
            }

            LaunchedEffect(hasSeenAuthQrOnFirstLaunch, authState) {
                if (hasSeenAuthQrOnFirstLaunch == false) {
                    appOnboardingDataStore.setHasSeenAuthQrOnFirstLaunch(true)
                    onboardingCompletedThisSession = true
                }
            }

            val profiles by profileManager.profiles.collectAsState()
            val hasEverSelectedProfile by profileManager.hasEverSelectedProfile.collectAsState()
            val rememberLastProfileEnabled by profileManager.rememberLastProfileEnabled.collectAsState()
            val activeProfile = remember(activeProfileId, profiles) {
                profiles.firstOrNull { it.id == activeProfileId }
            }
            var profilePinStates by remember { mutableStateOf<Map<Int, Boolean>>(emptyMap()) }

            LaunchedEffect(authState, profiles) {
                if (authState is AuthState.FullAccount) {
                    profileSyncService.pullProfileLockStates()
                        .onSuccess { profilePinStates = it }
                        .onFailure { profilePinStates = emptyMap() }
                } else {
                    profilePinStates = emptyMap()
                }
            }

            val activeProfileHasPin = remember(activeProfileId, profilePinStates) {
                profilePinStates[activeProfileId] == true
            }

            var profileSwitchedManually by remember { mutableStateOf(false) }
            val shouldAutoSelectProfile = rememberLastProfileEnabled &&
                hasEverSelectedProfile && !activeProfileHasPin &&
                !hasSelectedProfileThisSession && !profileSwitchedManually
            if (shouldAutoSelectProfile && !splashTriggered) {
                splashTriggered = true
                hasSelectedProfileThisSession = true
            }
            LaunchedEffect(shouldAutoSelectProfile) {
                if (shouldAutoSelectProfile) {
                    if (authManager.authState.value is AuthState.FullAccount) {
                        startupSyncService.requestSyncNow()
                    }
                }
            }

            var avatarCatalog by remember { mutableStateOf(emptyList<com.nuvio.tv.data.remote.supabase.AvatarCatalogItem>()) }
            val avatarMemberAccess by memberAccessRepository.access.collectAsState()
            val hasProfileAvatarAccess = avatarMemberAccess.entitlements
                .includes(CosmeticEntitlement.PROFILE_AVATARS)

            LaunchedEffect(postStartupReady, hasProfileAvatarAccess) {
                if (!postStartupReady) return@LaunchedEffect
                avatarCatalog = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching {
                        avatarRepository.getAvatarCatalog(hasProfileAvatarAccess)
                    }.getOrDefault(emptyList())
                }
            }

            val account = authState as? AuthState.FullAccount
            val defaultAvatar = remember(activeProfile, avatarCatalog, account) {
                activeProfile?.avatarUrl?.takeIf { it.isNotBlank() }
                    ?: activeProfile?.avatarId?.let { avatarRepository.getAvatarImageUrl(it, avatarCatalog) }
                    ?: account?.photoUrl
            }
            // A sidebar choice must never overwrite the synced profile photo.
            val sidebarPrefs = remember { context.getSharedPreferences("sidebar_avatars", MODE_PRIVATE) }
            val avatarKey = "${account?.userId ?: "local"}:$activeProfileId"
            var sidebarAvatar by remember(avatarKey) { mutableStateOf(sidebarPrefs.getString(avatarKey, null)) }
            val activeProfileAvatarImageUrl = when (val choice = sidebarAvatar) {
                null -> defaultAvatar
                "initial" -> null
                else -> com.nuvio.tv.ui.components.AvatarPresets.imageUrl(context, choice) ?: defaultAvatar
            }

            val mainUiPrefsFlow = remember(
                activeProfileId,
                startupSession,
                themeDataStore,
                layoutPreferenceDataStore,
                experienceModeDataStore,
                memberAccessRepository
            ) {
                val activeThemeFlow = combine(
                    themeDataStore.themeSelection,
                    memberAccessRepository.access
                ) { selection, memberAccess ->
                    selection.copy(
                        theme = resolveAppTheme(selection.theme, memberAccess.entitlements),
                        customColors = resolveCustomThemeColors(selection.customColors, memberAccess.tier)
                    ) to memberAccess
                }
                // Group flows into two batches to reduce intermediate flow allocations.
                // Each batch uses a single combine() instead of chaining .combine() calls,
                // which avoids N intermediate flow objects and redundant emissions on startup.
                val themeAndExperienceFlow = combine(
                    activeThemeFlow,
                    themeDataStore.selectedFont,
                    themeDataStore.amoledMode,
                    themeDataStore.amoledSurfacesMode,
                    experienceModeDataStore.mode,
                ) { themeAndAccess, font, amoledMode, amoledSurfacesMode, experienceMode ->
                    MainUiPrefs(
                        theme = themeAndAccess.first.theme ?: AppTheme.WHITE,
                        customThemeColors = themeAndAccess.first.customColors,
                        memberAccess = themeAndAccess.second,
                        font = font,
                        amoledMode = amoledMode,
                        amoledSurfacesMode = amoledSurfacesMode,
                        experienceMode = experienceMode,
                        experienceModeLoaded = true,
                    )
                }
                val layoutAndFeaturesFlow = combine(
                    layoutPreferenceDataStore.hasChosenLayout,
                    layoutPreferenceDataStore.sidebarCollapsedByDefault,
                    layoutPreferenceDataStore.modernSidebarEnabled,
                    layoutPreferenceDataStore.modernSidebarBlurEnabled,
                    combine(
                        layoutPreferenceDataStore.discoverLocation,
                        layoutPreferenceDataStore.hideCalendar,
                        layoutPreferenceDataStore.selectedLayout,
                        ::Triple
                    ),
                ) { hasChosenLayout, sidebarCollapsed, modernSidebarEnabled, modernSidebarBlurPref, (discoverLocation, hideCalendar, layout) ->
                    MainUiPrefs(
                        hasChosenLayout = hasChosenLayout,
                        sidebarCollapsed = sidebarCollapsed,
                        modernSidebarEnabled = modernSidebarEnabled,
                        modernSidebarBlurPref = modernSidebarBlurPref,
                        cinemaLayout = layout == com.nuvio.tv.domain.model.HomeLayout.CINEMA,
                        discoverLocation = discoverLocation,
                        hideCalendar = hideCalendar,
                    )
                }
                val extraFeaturesFlow = combine(
                    experienceModeDataStore.addonSetupSkipped,
                    layoutPreferenceDataStore.smoothBringIntoViewEnabled,
                    layoutPreferenceDataStore.fastHorizontalNavigationEnabled,
                    layoutPreferenceDataStore.composeHighlighterEnabled,
                    themeDataStore.settingsUiStyle,
                ) { addonSetupSkipped, smoothBringIntoView, fastHorizontalNav, composeHighlighter, settingsUiStyle ->
                    MainUiPrefs(
                        addonSetupSkipped = addonSetupSkipped,
                        smoothBringIntoViewEnabled = smoothBringIntoView,
                        fastHorizontalNavigationEnabled = fastHorizontalNav,
                        composeHighlighterEnabled = composeHighlighter,
                        settingsUiStyle = settingsUiStyle,
                    )
                }
                val landscapePrefsFlow = combine(
                    layoutPreferenceDataStore.modernLandscapePostersEnabled,
                    layoutPreferenceDataStore.alwaysShowLandscapeClearlogo
                ) { landscape, backdropWithLogo -> landscape to backdropWithLogo }

                combine(
                    themeAndExperienceFlow,
                    layoutAndFeaturesFlow,
                    extraFeaturesFlow,
                    layoutPreferenceDataStore.cardDepthStyle,
                    landscapePrefsFlow
                ) { themePrefs, layoutPrefs, extraPrefs, cardDepthStyle, (landscapePosterMode, alwaysBackdropWithLogo) ->
                    themePrefs.copy(
                        hasChosenLayout = layoutPrefs.hasChosenLayout,
                        sidebarCollapsed = layoutPrefs.sidebarCollapsed,
                        modernSidebarEnabled = layoutPrefs.modernSidebarEnabled,
                        modernSidebarBlurPref = layoutPrefs.modernSidebarBlurPref,
                        cinemaLayout = layoutPrefs.cinemaLayout,
                        discoverLocation = layoutPrefs.discoverLocation,
                        hideCalendar = layoutPrefs.hideCalendar,
                        addonSetupSkipped = extraPrefs.addonSetupSkipped,
                        smoothBringIntoViewEnabled = extraPrefs.smoothBringIntoViewEnabled,
                        fastHorizontalNavigationEnabled = extraPrefs.fastHorizontalNavigationEnabled,
                        composeHighlighterEnabled = extraPrefs.composeHighlighterEnabled,
                        settingsUiStyle = extraPrefs.settingsUiStyle,
                        cardDepthStyle = cardDepthStyle,
                        landscapePosterMode = landscapePosterMode,
                        alwaysBackdropWithLogo = alwaysBackdropWithLogo
                    )
                }
            }
            val mainUiPrefs by key(activeProfileId, startupSession) {
                mainUiPrefsFlow.collectAsState(initial = MainUiPrefs(hasChosenLayout = null))
            }
            val installedAddons by key(activeProfileId, startupSession) {
                remember(addonRepository) {
                    addonRepository.getInstalledAddons()
                }.collectAsState(initial = null)
            }
            val discoverLocation = mainUiPrefs.discoverLocation
            val hideCalendar = mainUiPrefs.hideCalendar

            NuvioTheme(
                appTheme = mainUiPrefs.theme,
                customThemeColors = mainUiPrefs.customThemeColors,
                appFont = mainUiPrefs.font,
                amoledMode = mainUiPrefs.amoledMode,
                amoledSurfacesMode = mainUiPrefs.amoledSurfacesMode,
                settingsUiStyle = mainUiPrefs.settingsUiStyle
            ) {
                val defaultBringIntoViewSpec = LocalBringIntoViewSpec.current
                val bringIntoViewSpec = if (mainUiPrefs.cinemaLayout) {
                    NuvioScrollDefaults.cinemaScrollSpec
                } else if (mainUiPrefs.smoothBringIntoViewEnabled) {
                    NuvioScrollDefaults.smoothScrollSpec
                } else {
                    defaultBringIntoViewSpec
                }
                val systemDensity = LocalDensity.current
                val phoneFontScale by layoutPreferenceDataStore.phoneFontScale.collectAsState(1f)
                val pipEnabledPref by layoutPreferenceDataStore.pipEnabled.collectAsState(true)
                val pipOnBackPref by layoutPreferenceDataStore.pipOnBack.collectAsState(false)
                val pipOnHomePref by layoutPreferenceDataStore.pipOnHome.collectAsState(false)
                // Phone/tablet text scaling: the user's in‑app font size
                // multiplies the (already clamped) system font scale so
                // text grows everywhere — home, settings, player. TV
                // builds keep exactly the previous behaviour.
                val phoneFontUserScale = if (com.nuvio.tv.ui.mobile.isTvFlavorBuild) {
                    1f
                } else {
                    phoneFontScale.coerceIn(0.70f, 2.00f)
                }
                // Symbols/pills follow at a damped rate (about half the
                // text delta) so doubling the font never doubles chrome.
                val phoneUiScale = (1f + (phoneFontUserScale - 1f) * 0.55f).coerceIn(0.88f, 1.45f)
                val clampedFontScaleDensity = remember(systemDensity, phoneFontUserScale) {
                    Density(
                        density = systemDensity.density,
                        fontScale = systemDensity.fontScale.coerceAtMost(MAX_SUPPORTED_FONT_SCALE) * phoneFontUserScale
                    )
                }
                val highlighterEnabled = BuildConfig.IS_DEBUG_BUILD && mainUiPrefs.composeHighlighterEnabled
                com.nuvio.tv.ui.util.RecompositionHighlighterFlag.enabled = highlighterEnabled
                @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
                val libraryMembershipLookup = remember {
                    val noLibraryMembership = com.nuvio.tv.core.tracking.LibraryMembershipLookup { _, _ -> false }
                    layoutPreferenceDataStore.showLibraryBadge
                        .distinctUntilChanged()
                        .flatMapLatest { showLibraryBadge ->
                            if (showLibraryBadge) libraryRepository.membershipLookup else flowOf(noLibraryMembership)
                        }
                }.collectAsState(initial = com.nuvio.tv.core.tracking.LibraryMembershipLookup { _, _ -> false })
                CompositionLocalProvider(
                    com.nuvio.tv.ui.components.LocalLibraryMembershipLookup provides libraryMembershipLookup,
                    com.nuvio.tv.ui.theme.LocalCinemaStyle provides mainUiPrefs.cinemaLayout,
                    LocalDensity provides clampedFontScaleDensity,
                    com.nuvio.tv.ui.mobile.LocalPhoneUiScale provides phoneUiScale,
                    LocalBringIntoViewSpec provides bringIntoViewSpec,
                    LocalFastHorizontalNavigationEnabled provides mainUiPrefs.fastHorizontalNavigationEnabled,
                    LocalRecompositionHighlighterEnabled provides highlighterEnabled,
                    LocalCardDepthStyle provides mainUiPrefs.cardDepthStyle,
                    LocalLandscapePosterMode provides (mainUiPrefs.landscapePosterMode && !mainUiPrefs.cinemaLayout),
                    LocalAlwaysBackdropWithLogo provides mainUiPrefs.alwaysBackdropWithLogo,
                    LocalMemberAccess provides mainUiPrefs.memberAccess,
                    LocalAmbientIdleController provides ambientIdleController,
                    com.nuvio.tv.core.player.LocalTrailerPlayerPool provides trailerPlayerPool,
                    com.nuvio.tv.core.player.LocalBackgroundTrailerController provides backgroundTrailerController,
                    LocalStartupLoadingState provides startupLoadingState,
                    LocalStartupSplashEnabled provides (startupSplashEnabled && openingAnimation?.visible == true)
                ) {
                val transparentPlayerBackdrop = PlayerWindowBackdrop.isTransparentRequested
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    shape = RectangleShape,
                    colors = SurfaceDefaults.colors(
                        containerColor = if (transparentPlayerBackdrop) {
                            Color.Transparent
                        } else {
                            NuvioTheme.colors.Background
                        },
                        contentColor = contentColorFor(NuvioTheme.colors.Background)
                    )
                ) {
                    // Wrap everything in a Box. This prevents any black flash between
                    // profile selection and the home content
                    Box(modifier = Modifier.fillMaxSize()) {

                    var startupDestination = StartupDestination.Loading
                    val surfaceContentReady = hasSeenAuthQrOnFirstLaunch != null &&
                        authState !is AuthState.Loading

                    if (!surfaceContentReady) {
                        // Still loading auth state; nothing to show yet.
                    } else if (
                        false && // sign-in screen removed
                        hasSeenAuthQrOnFirstLaunch == false &&
                        authState !is AuthState.FullAccount &&
                        !onboardingCompletedThisSession
                    ) {
                        startupDestination = StartupDestination.Setup
                        AuthQrSignInScreen(
                            onBackPress = { finish() },
                            onContinue = {
                                lifecycleScope.launch {
                                    val shouldRunRemoteOnboardingSync =
                                        authManager.authState.value is AuthState.FullAccount

                                    if (shouldRunRemoteOnboardingSync) {
                                        if (onboardingProfileSyncInProgress) return@launch
                                        onboardingProfileSyncInProgress = true
                                        val maxAttempts = 3
                                        var synced = false
                                        for (attempt in 0 until maxAttempts) {
                                            val result = profileSyncService.pullFromRemote()
                                            if (result.isSuccess) {
                                                synced = true
                                                break
                                            }
                                            if (attempt < maxAttempts - 1) {
                                                delay(1_000)
                                            }
                                        }
                                        if (!synced) {
                                            android.util.Log.w(
                                                "MainActivity",
                                                "Onboarding profile sync failed after retries; continuing"
                                            )
                                        }
                                    }
                                    appOnboardingDataStore.setHasSeenAuthQrOnFirstLaunch(true)
                                    onboardingCompletedThisSession = true
                                    onboardingProfileSyncInProgress = false
                                }
                                if (authManager.authState.value is AuthState.FullAccount) {
                                    startupSyncService.requestSyncNow()
                                }
                            }
                        )
                    } else {

                    val shouldShowProfileSelection =
                        !hasSelectedProfileThisSession && (profiles.size > 1 || activeProfileHasPin)

                    if (shouldShowProfileSelection) {
                        startupDestination = if (splashTriggered) StartupDestination.Loading else StartupDestination.ProfileSelection
                        ProfileSelectionScreen(
                            onProfileClicked = {
                                splashTriggered = true
                            },
                            onProfileSelectionFailed = {
                                splashTriggered = false
                            },
                            onProfileSelected = {
                                hasSelectedProfileThisSession = true
                                if (authManager.authState.value is AuthState.FullAccount) {
                                    startupSyncService.requestSyncNow()
                                }
                            }
                        )
                    } else {

                    val layoutChosen = mainUiPrefs.hasChosenLayout
                    val prefsLoading = layoutChosen == null || !mainUiPrefs.experienceModeLoaded || installedAddons == null
                    if (!prefsLoading) {
                    val effectiveExperienceMode = mainUiPrefs.experienceMode
                        ?: if (layoutChosen) ExperienceMode.ADVANCED else null
                    val needsExperienceSelection = effectiveExperienceMode == null
                    val needsEssentialAddonSetup =
                        effectiveExperienceMode == ExperienceMode.ESSENTIAL &&
                            installedAddons.orEmpty().isEmpty() &&
                            !mainUiPrefs.addonSetupSkipped
                    val pendingDeepLink by pendingDeepLinkUrl.collectAsState()

                    LaunchedEffect(pendingDeepLink) {
                        val url = pendingDeepLink ?: return@LaunchedEffect
                        val deepLink = DeepLinkParser.parse(url)
                        if (deepLink is AppDeepLink.AddonInstall && (needsEssentialAddonSetup || !layoutChosen)) {
                            Toast.makeText(context, context.getString(R.string.addon_installing), Toast.LENGTH_SHORT).show()
                            val installResult = deepLinkHandler.installAddon(deepLink.manifestUrl)
                            if (pendingDeepLinkUrl.value == url) {
                                pendingDeepLinkUrl.value = null
                            }
                            if (installResult !is DeepLinkInstallResult.ConsentRequired) {
                                Toast.makeText(context, installResult.message, Toast.LENGTH_LONG).show()
                            }
                        }
                    }

                    val pendingTrackingInstall by trackingAddonConsentController.pending.collectAsState()
                    pendingTrackingInstall?.let { pending ->
                        TrackingAddonConsentDialog(
                            addonName = pending.addon.displayName.ifBlank { pending.addon.baseUrl },
                            onInstall = {
                                lifecycleScope.launch {
                                    val installed = trackingAddonConsentController.install() ?: return@launch
                                    Toast.makeText(
                                        context,
                                        context.getString(
                                            R.string.addon_install_success,
                                            installed.displayName.ifBlank { installed.baseUrl }
                                        ),
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            },
                            onDismiss = trackingAddonConsentController::dismiss
                        )
                    }

                    if (needsEssentialAddonSetup) {
                        startupDestination = StartupDestination.Setup
                        EssentialAddonSetupScreen(
                            onSkip = {
                                lifecycleScope.launch {
                                    experienceModeDataStore.setAddonSetupSkipped(true)
                                }
                            }
                        )
                    } else {
                    // Cinema always uses the overlay sidebar and keeps it out of sight until opened.
                    val sidebarCollapsed = mainUiPrefs.sidebarCollapsed || mainUiPrefs.cinemaLayout
                    val modernSidebarEnabled = mainUiPrefs.modernSidebarEnabled || mainUiPrefs.cinemaLayout
                    val modernSidebarBlurEnabled =
                        mainUiPrefs.modernSidebarBlurPref && !mainUiPrefs.cinemaLayout && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
                    val hideBuiltInHeadersForFloatingPill = modernSidebarEnabled && !sidebarCollapsed

                    val startDestination = when {
                        needsExperienceSelection -> Screen.ExperienceModeSelection.route
                        layoutChosen -> Screen.Home.route
                        else -> Screen.LayoutSelection.route
                    }
                    val navController = rememberNavController()
                    val navViewModelStoreOwner = rememberNavSessionViewModelStoreOwner(navController)
                    var optimisticRoute by remember { mutableStateOf<String?>(null) }
                    val navBackStackEntry by navController.currentBackStackEntryAsState()
                    val actualRoute = navBackStackEntry?.destination?.route
                    val currentRoute = optimisticRoute ?: actualRoute
                    startupDestination = startupDestinationForRoute(actualRoute ?: startDestination)

                    LaunchedEffect(actualRoute) {
                        optimisticRoute = null
                        ambientIdleController.onInteraction()
                    }

                    // The player and home are routes inside this activity, so leaving the
                    // player or returning home never reaches onResume. Ask for the same
                    // throttled watch state pull a foreground return gets.
                    LaunchedEffect(navController) {
                        var previousRoute: String? = null
                        navController.currentBackStackEntryFlow.collect { entry ->
                            val route = entry.destination.route
                            if (route == previousRoute) return@collect
                            val leftPlayer = previousRoute == Screen.Player.route
                            val returnedHome = previousRoute != null && route == Screen.Home.route
                            if (leftPlayer || returnedHome) {
                                startupSyncService.requestNavigationSync()
                            }
                            previousRoute = route
                        }
                    }

                    // Auto-play next episode for EXTERNAL players: the tracker resolves the
                    // next episode and we navigate into the same Screen.Stream auto-play route
                    // the internal onPlaybackEnded path uses. Collected from the root composable
                    // so it survives StreamScreen's self-pop and a process kill (metadata is
                    // recovered from disk and the event replayed).
                    LaunchedEffect(navController) {
                        externalPlaybackTracker.autoPlayNext.collect { next ->
                            if (!externalPlaybackTracker.claimAutoPlayNextNavigation(next)) {
                                return@collect
                            }
                            Log.d(
                                "MainActivity",
                                "autoPlayNext received: S${next.nextSeason}E${next.nextEpisode} " +
                                    "videoId=${next.nextVideoId}; navigating to Stream"
                            )
                            navController.navigate(
                                Screen.Stream.createRoute(
                                    videoId = next.nextVideoId,
                                    contentType = next.contentType,
                                    title = next.contentName,
                                    poster = next.poster,
                                    backdrop = next.backdrop,
                                    logo = next.logo,
                                    season = next.nextSeason,
                                    episode = next.nextEpisode,
                                    year = next.year,
                                    contentId = next.contentId,
                                    contentName = next.contentName,
                                    returnToDetailOnBack = next.contentType.equals("series", ignoreCase = true),
                                    profileId = next.profileId
                                )
                            ) {
                                // Replace any lingering Stream screen (e.g. the previous
                                // episode's, restored from the backstack after a process restart).
                                popUpTo(Screen.Stream.route) { inclusive = true }
                                launchSingleTop = true
                            }
                        }
                    }

                    // Navigate to content when launched from the Continue Watching channel row.
                    LaunchedEffect(navController) {
                        if (launchContentId != null && launchContentType != null && layoutChosen) {
                            if (launchMode == "stream" && launchVideoId != null && launchName != null) {
                                navController.navigate(
                                    Screen.Stream.createRoute(
                                        videoId = launchVideoId,
                                        contentType = launchContentType,
                                        title = launchName,
                                        poster = launchPoster,
                                        backdrop = launchBackdrop,
                                        logo = launchLogo,
                                        season = launchSeason,
                                        episode = launchEpisode,
                                        episodeName = launchEpisodeTitle,
                                        contentId = launchContentId,
                                        contentName = launchName,
                                        returnToDetailOnBack = launchContentType.equals("series", ignoreCase = true),
                                        returnToHomeOnBack = true
                                    )
                                )
                            } else {
                                navController.navigate(
                                    Screen.Detail.createRoute(
                                        itemId = launchContentId,
                                        itemType = launchContentType
                                    )
                                )
                            }
                        }
                    }

                    val pendingLaunch by pendingLaunchIntent.collectAsState()
                    LaunchedEffect(navController, layoutChosen, pendingLaunch) {
                        val intent = pendingLaunch ?: return@LaunchedEffect
                        if (!layoutChosen) return@LaunchedEffect
                        pendingLaunchIntent.value = null
                        val contentId = intent.getStringExtra("contentId") ?: return@LaunchedEffect
                        val contentType = intent.getStringExtra("contentType") ?: return@LaunchedEffect
                        val videoId = intent.getStringExtra("videoId")
                        val name = intent.getStringExtra("name")
                        if (videoId != null && name != null) {
                            navController.navigate(
                                Screen.Stream.createRoute(
                                    videoId = videoId,
                                    contentType = contentType,
                                    title = name,
                                    poster = intent.getStringExtra("poster"),
                                    backdrop = intent.getStringExtra("backdrop"),
                                    logo = intent.getStringExtra("logo"),
                                    season = intent.getIntExtra("season", -1).takeIf { it >= 0 },
                                    episode = intent.getIntExtra("episode", -1).takeIf { it >= 0 },
                                    episodeName = intent.getStringExtra("episodeTitle"),
                                    contentId = contentId,
                                    contentName = name,
                                    returnToDetailOnBack = contentType.equals("series", ignoreCase = true),
                                    returnToHomeOnBack = true
                                )
                            )
                        } else {
                            navController.navigate(
                                Screen.Detail.createRoute(
                                    itemId = contentId,
                                    itemType = contentType
                                )
                            )
                        }
                    }

                    LaunchedEffect(navController, layoutChosen, pendingDeepLink) {
                        val url = pendingDeepLink ?: return@LaunchedEffect
                        if (!layoutChosen) return@LaunchedEffect
                        when (val deepLink = DeepLinkParser.parse(url)) {
                            is AppDeepLink.Meta -> {
                                pendingDeepLinkUrl.value = null
                                navController.navigate(
                                    Screen.Detail.createRoute(
                                        itemId = deepLink.id,
                                        itemType = deepLink.type
                                    )
                                ) {
                                    launchSingleTop = true
                                }
                            }
                            is AppDeepLink.Party -> {
                                pendingDeepLinkUrl.value = null
                                navController.navigate(Screen.WatchParty.createRoute(deepLink.code)) {
                                    launchSingleTop = true
                                }
                            }
                            is AppDeepLink.AddonInstall -> {
                                navController.navigate(Screen.AddonManager.route) {
                                    launchSingleTop = true
                                }
                                Toast.makeText(context, context.getString(R.string.addon_installing), Toast.LENGTH_SHORT).show()
                                val installResult = deepLinkHandler.installAddon(deepLink.manifestUrl)
                                if (pendingDeepLinkUrl.value == url) {
                                    pendingDeepLinkUrl.value = null
                                }
                                if (installResult !is DeepLinkInstallResult.ConsentRequired) {
                                    Toast.makeText(context, installResult.message, Toast.LENGTH_LONG).show()
                                }
                            }
                            null -> {
                                pendingDeepLinkUrl.value = null
                            }
                        }
                    }

                    val view = LocalView.current
                    LaunchedEffect(currentRoute) {
                        val holder = PerformanceMetricsState.getHolderForHierarchy(view)
                        if (currentRoute != null) {
                            holder.state?.putState("Screen", currentRoute)
                        }
                    }

                    LaunchedEffect(hideCalendar, currentRoute) {
                        if (hideCalendar && currentRoute == Screen.Calendar.route) {
                            navController.navigate(Screen.Home.route) {
                                popUpTo(navController.graph.startDestinationId) { saveState = false }
                                launchSingleTop = true
                            }
                        }
                    }

                    val rootRoutes = remember(discoverLocation, hideCalendar) {
                        buildSet {
                            add(Screen.Home.route)
                            add(Screen.Search.route)
                            add(Screen.LiveTv.route)
                            add(Screen.Library.route)
                            add(Screen.History.route)
                            if (!hideCalendar) {
                                add(Screen.Calendar.route)
                            }
                            add(Screen.Settings.route)
                            add(Screen.Discover.route)
                        }
                    }

                    val strNavHome = stringResource(R.string.nav_home)
                    val strNavDiscover = stringResource(R.string.nav_discover)
                    val strNavSearch = stringResource(R.string.nav_search)
                    val strNavLibrary = stringResource(R.string.nav_library)
                    val strNavLiveTv = stringResource(R.string.nav_live_tv)
                    val strNavHistory = stringResource(R.string.nav_history)
                    val strNavCalendar = stringResource(R.string.nav_calendar)
                    val strNavSettings = stringResource(R.string.nav_settings)
                    val hiddenSidebarRoutes by layoutPreferenceDataStore.hiddenSidebarRoutes.collectAsState(emptySet())
                    val sidebarTabOrder by layoutPreferenceDataStore.sidebarTabOrder.collectAsState(emptyList())
                    val drawerItems = remember(
                        strNavHome,
                        strNavDiscover,
                        strNavSearch,
                        strNavLibrary,
                        strNavLiveTv,
                        strNavHistory,
                        strNavCalendar,
                        strNavSettings,
                        discoverLocation,
                        hideCalendar,
                        mainUiPrefs.cinemaLayout
                    ) {
                        val search = DrawerItem(
                            route = Screen.Search.route,
                            label = strNavSearch,
                            iconRes = R.raw.sidebar_search
                        )
                        buildList {
                            // Search leads in the Cinema sidebar.
                            if (mainUiPrefs.cinemaLayout && !com.nuvio.tv.ui.mobile.isTvFlavorBuild) add(search)
                            add(
                                DrawerItem(
                                    route = Screen.Home.route,
                                    label = strNavHome,
                                    icon = CinemaGlyphs.House
                                )
                            )
                            add(
                                DrawerItem(
                                    route = Screen.Discover.route,
                                    label = strNavDiscover,
                                    icon = CinemaGlyphs.Compass
                                )
                            )
                            if (!mainUiPrefs.cinemaLayout || com.nuvio.tv.ui.mobile.isTvFlavorBuild) add(search)
                            add(
                                DrawerItem(
                                    route = Screen.LiveTv.route,
                                    label = strNavLiveTv,
                                    icon = CinemaGlyphs.LiveTv
                                )
                            )
                            add(
                                DrawerItem(
                                    route = Screen.Library.route,
                                    label = strNavLibrary,
                                    iconRes = R.raw.sidebar_library
                                )
                            )
                            add(
                                DrawerItem(
                                    route = Screen.History.route,
                                    label = strNavHistory,
                                    icon = CinemaGlyphs.History
                                )
                            )
                            if (!hideCalendar) {
                                add(
                                    DrawerItem(
                                        route = Screen.Calendar.route,
                                        label = strNavCalendar,
                                        icon = CinemaGlyphs.Calendar
                                    )
                                )
                            }
                            add(
                                DrawerItem(
                                    route = Screen.Settings.route,
                                    label = strNavSettings,
                                    iconRes = R.raw.sidebar_settings
                                )
                            )
                        }
                    }
                    val orderedDrawerItems = remember(drawerItems, sidebarTabOrder) {
                        if (sidebarTabOrder.isEmpty()) {
                            drawerItems
                        } else {
                            drawerItems.sortedBy { item ->
                                val orderIndex = sidebarTabOrder.indexOf(item.route)
                                if (orderIndex < 0) Int.MAX_VALUE else orderIndex
                            }
                        }
                    }
                    val visibleDrawerItems = remember(orderedDrawerItems, hiddenSidebarRoutes) {
                        val filtered = orderedDrawerItems.filterNot { it.route in hiddenSidebarRoutes }
                        if (filtered.isEmpty()) orderedDrawerItems else filtered
                    }
                    val selectedDrawerRoute = visibleDrawerItems.firstOrNull { item ->
                        currentRoute == item.route || currentRoute?.startsWith("${item.route}/") == true
                    }?.route
                    val selectedDrawerItem = visibleDrawerItems.firstOrNull { it.route == selectedDrawerRoute } ?: visibleDrawerItems.first()

                    val confirmExitEnabled by profileManager.confirmExitEnabled.collectAsState()
                    var backPressedOnce by remember { mutableStateOf(false) }
                    LaunchedEffect(backPressedOnce) {
                        if (backPressedOnce) {
                            delay(2000L)
                            backPressedOnce = false
                        }
                    }
                    val handleExitApp: () -> Unit = {
                        if (!confirmExitEnabled || backPressedOnce) {
                            finishAffinity()
                            finishAndRemoveTask()
                            if (confirmExitEnabled) {
                                // Kill the process to free RAM on low-memory devices.
                                android.os.Process.killProcess(android.os.Process.myPid())
                            }
                        } else {
                            backPressedOnce = true
                            Toast.makeText(this@MainActivity, getString(R.string.confirm_exit_toast), Toast.LENGTH_SHORT).show()
                        }
                    }

                    val updateViewModel: UpdateViewModel = hiltViewModel(this@MainActivity)
                    val updateState by updateViewModel.uiState.collectAsState()
                    val updateBannerState = updateState.copy(
                        showBanner = updateState.showBanner && currentRoute?.startsWith("player/") != true
                    )

                    UpdateBannerHost(
                        state = updateBannerState,
                        onDismissBanner = updateViewModel::dismissBanner,
                        onDownload = updateViewModel::downloadUpdate,
                        onInstall = updateViewModel::installUpdateOrRequestPermission,
                        onConfirmOptimizedInstall = updateViewModel::confirmOptimizedInstall,
                        onUseSystemInstaller = updateViewModel::installWithSystemInstaller,
                        onDismissOptimizedInstallNotice = updateViewModel::dismissOptimizedInstallNotice,
                        onDismissUnknownSources = updateViewModel::dismissUnknownSourcesDialog,
                        onOpenUnknownSources = updateViewModel::openUnknownSourcesSettings,
                        onFeedbackShown = updateViewModel::consumeFeedbackMessage
                    ) {
                        val handleSwitchProfile = {
                            startupSession++
                            splashTriggered = false
                            profileSwitchedManually = true
                            hasSelectedProfileThisSession = false
                        }
                        val avatarChoice = remember(avatarKey, sidebarAvatar, defaultAvatar) {
                            CinemaAvatarChoice(sidebarAvatar, defaultAvatar) { id ->
                                sidebarAvatar = id
                                sidebarPrefs.edit().putString(avatarKey, id).apply()
                            }
                        }
                        // Touch-capable includes leanback TVs with a
                        // touchscreen: they get the phone bottom bar
                        // and player instead of the wide TV sidebar.
                        val touch = com.nuvio.tv.ui.mobile.isTouchCapableDevice()
                        val isTvDevice = com.nuvio.tv.ui.mobile.isTelevisionDevice()
                        // Dedicated TV builds get the bottom-bar/sidebar choice too.
                        val navTouch = touch || com.nuvio.tv.ui.mobile.isTvFlavorBuild
                        var pillNav by remember { mutableStateOf(sidebarPrefs.getBoolean("pill_nav", true)) }
                        // Bottom bar <-> sidebar toggle: the pill bar's last
                        // button switches to the sidebar, and the sidebar's
                        // last item ("Bottom bar") switches back. The only
                        // lock is cinema style on phones/tablets, which
                        // keeps the bottom bar with no sidebar button;
                        // TVs (including touchscreen TVs) get the cinema
                        // sidebar button too, opening the cinema sidebar.
                        val cinemaPillLocked = mainUiPrefs.cinemaLayout && touch && !isTvDevice
                        val pillOn = if (com.nuvio.tv.ui.mobile.isTvFlavorBuild) false else pillNav || cinemaPillLocked
                        val showPillToggle = !cinemaPillLocked
                        val switchRequest = com.nuvio.tv.ui.mobile.TouchUiBridge.switchRequest.intValue
                        LaunchedEffect(switchRequest) {
                            if (switchRequest > 0) {
                                pillNav = true
                                sidebarPrefs.edit().putBoolean("pill_nav", true).apply()
                            }
                        }
                        androidx.compose.runtime.SideEffect {
                            com.nuvio.tv.ui.mobile.TouchUiBridge.pillActive.value = navTouch && pillOn
                            com.nuvio.tv.ui.mobile.TouchUiBridge.playerRoute.value = currentRoute?.startsWith("player/") == true
                            com.nuvio.tv.ui.mobile.TouchUiBridge.settingsRoute.value = currentRoute in setOf(
                                Screen.Settings.route, Screen.Account.route,
                                Screen.AddonManager.route, Screen.Plugins.route
                            )
                            com.nuvio.tv.ui.mobile.TouchUiBridge.pipEnabled.value =
                                com.nuvio.tv.ui.mobile.isPipFlavorBuild && pipEnabledPref
                            com.nuvio.tv.ui.mobile.TouchUiBridge.pipOnBack.value =
                                com.nuvio.tv.ui.mobile.isPipFlavorBuild && pipOnBackPref
                            com.nuvio.tv.ui.mobile.TouchUiBridge.pipOnHome.value =
                                com.nuvio.tv.ui.mobile.isPipFlavorBuild && pipOnHomePref
                        }
                        Box(modifier = Modifier.fillMaxSize()) {
                            val bottomBarWidthScale by layoutPreferenceDataStore.bottomBarWidthScale.collectAsState(1f)
                            val bottomBarHeightScale by layoutPreferenceDataStore.bottomBarHeightScale.collectAsState(1f)
                            val sidebarWidthScale by layoutPreferenceDataStore.sidebarWidthScale.collectAsState(1f)
                            val sidebarHeightScale by layoutPreferenceDataStore.sidebarHeightScale.collectAsState(1f)
                            val topBarWidthScale by layoutPreferenceDataStore.topBarWidthScale.collectAsState(1f)
                            val topBarHeightScale by layoutPreferenceDataStore.topBarHeightScale.collectAsState(1f)
                            // Sidebar width follows how many nav symbols are
                            // shown: hiding tabs narrows the panel a touch
                            // (factor is exactly 1 when everything is shown).
                            val navVisibleFraction = remember(visibleDrawerItems.size, hiddenSidebarRoutes) {
                                val total = visibleDrawerItems.size + hiddenSidebarRoutes.size
                                if (total <= 0) 1f else (visibleDrawerItems.size.toFloat() / total).coerceIn(0f, 1f)
                            }
                            val effectiveSidebarWidthScale = sidebarWidthScale * (0.92f + 0.08f * navVisibleFraction)
                            val pillItems = if (showPillToggle) {
                                com.nuvio.tv.ui.mobile.withBarToggle(
                                    visibleDrawerItems,
                                    sidebarTabOrder,
                                    hiddenSidebarRoutes,
                                    "Sidebar",
                                    com.nuvio.tv.ui.mobile.SidebarGlyph
                                )
                            } else {
                                visibleDrawerItems
                            }
                            if (!com.nuvio.tv.ui.mobile.isTvFlavorBuild && navTouch && !com.nuvio.tv.ui.mobile.TouchUiBridge.trailerOnScreen && (currentRoute in rootRoutes && currentRoute != Screen.Settings.route || currentRoute == Screen.Detail.route)) {
                                com.nuvio.tv.ui.mobile.IconPillNav(
                                    items = pillItems,
                                    selected = selectedDrawerRoute,
                                    expanded = pillOn,
                                    showToggle = false,
                                    widthScale = bottomBarWidthScale,
                                    heightScale = bottomBarHeightScale,
                                    onToggle = {
                                        pillNav = !pillNav
                                        sidebarPrefs.edit().putBoolean("pill_nav", pillNav).apply()
                                    },
                                    onClick = { route ->
                                        if (route == com.nuvio.tv.ui.mobile.BAR_TOGGLE_ROUTE) {
                                            pillNav = !pillNav
                                            sidebarPrefs.edit().putBoolean("pill_nav", pillNav).apply()
                                        } else {
                                            navController.navigate(route) {
                                                popUpTo(navController.graph.startDestinationId) { inclusive = route == Screen.Home.route }
                                                launchSingleTop = true
                                            }
                                        }
                                    },
                                    modifier = Modifier
                                        .align(if (pillOn) androidx.compose.ui.Alignment.BottomCenter else androidx.compose.ui.Alignment.BottomStart)
                                        .zIndex(10f)
                                )
                            }

                            CompositionLocalProvider(
                                LocalNavViewModelStoreOwner provides navViewModelStoreOwner,
                                LocalCinemaAvatarChoice provides avatarChoice
                            ) {
                                if (modernSidebarEnabled) {
                                    ModernSidebarScaffold(
                                        longPressBackHeld = longPressBackHeld,
                                        navController = navController,
                                        startDestination = startDestination,
                                        currentRoute = currentRoute,
                                        rootRoutes = if (navTouch && pillOn) emptySet() else rootRoutes,
                                        drawerItems = if (navTouch && !pillOn && !com.nuvio.tv.ui.mobile.isTvFlavorBuild) com.nuvio.tv.ui.mobile.withBarToggle(visibleDrawerItems, sidebarTabOrder, hiddenSidebarRoutes, "Bottom bar", com.nuvio.tv.ui.mobile.BottomBarGlyph) else visibleDrawerItems,
                                        selectedDrawerRoute = selectedDrawerRoute,
                                        selectedDrawerItem = selectedDrawerItem,
                                        sidebarCollapsed = sidebarCollapsed,
                                        modernSidebarBlurEnabled = modernSidebarBlurEnabled,
                                        hideBuiltInHeaders = hideBuiltInHeadersForFloatingPill,
                                        activeProfileName = activeProfile?.name ?: "",
                                        activeProfileColorHex = activeProfile?.avatarColorHex ?: "#1E88E5",
                                        activeProfileAvatarImageUrl = activeProfileAvatarImageUrl,
                                        showProfileSelector = profiles.size > 1,
                                        onSwitchProfile = handleSwitchProfile,
                                        sidebarWidthScale = effectiveSidebarWidthScale,
                                        sidebarHeightScale = sidebarHeightScale,
                                        topBarWidthScale = topBarWidthScale,
                                        topBarHeightScale = topBarHeightScale,
                                        startExpanded = touch && isTvDevice && mainUiPrefs.cinemaLayout && !pillOn,
                                        onNavigate = { if (!it.startsWith("action:")) optimisticRoute = it },
                                        onExitApp = handleExitApp
                                    )
                                } else {
                                    LegacySidebarScaffold(
                                        longPressBackHeld = longPressBackHeld,
                                        navController = navController,
                                        startDestination = startDestination,
                                        currentRoute = currentRoute,
                                        rootRoutes = if (navTouch && pillOn) emptySet() else rootRoutes,
                                        drawerItems = if (navTouch && !pillOn && !com.nuvio.tv.ui.mobile.isTvFlavorBuild) com.nuvio.tv.ui.mobile.withBarToggle(visibleDrawerItems, sidebarTabOrder, hiddenSidebarRoutes, "Bottom bar", com.nuvio.tv.ui.mobile.BottomBarGlyph) else visibleDrawerItems,
                                        selectedDrawerRoute = selectedDrawerRoute,
                                        sidebarCollapsed = sidebarCollapsed,
                                        sidebarWidthScale = effectiveSidebarWidthScale,
                                        sidebarHeightScale = sidebarHeightScale,
                                        topBarWidthScale = topBarWidthScale,
                                        topBarHeightScale = topBarHeightScale,
                                        hideBuiltInHeaders = false,
                                        activeProfileName = activeProfile?.name ?: "",
                                        activeProfileColorHex = activeProfile?.avatarColorHex ?: "#1E88E5",
                                        activeProfileAvatarImageUrl = activeProfileAvatarImageUrl,
                                        showProfileSelector = profiles.size > 1,
                                        onSwitchProfile = handleSwitchProfile,
                                        onNavigate = { if (!it.startsWith("action:")) optimisticRoute = it },
                                        onExitApp = handleExitApp
                                    )
                                }
                            }

                            val autoNextOverlay by externalPlaybackTracker.autoNextOverlay.collectAsState()
                            autoNextOverlay?.let { ov ->
                                com.nuvio.tv.ui.screens.player.LoadingOverlay(
                                    visible = true,
                                    backdropUrl = ov.backdrop,
                                    logoUrl = ov.logo,
                                    title = ov.title,
                                    message = ov.message ?: stringResource(R.string.external_auto_next_loading),
                                    progress = ov.progress,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }


                            val isTrailerPlaying by trailerPlayerPool.isTrailerPlaying.collectAsState()
                            LaunchedEffect(isTrailerPlaying) {
                                if (!isTrailerPlaying) ambientIdleController.onInteraction()
                            }
                            /*
                             * The rewatch question belongs at the same layer as `NuvioNavHost`, above
                             * the screens and next to the other app wide overlays. Hanging it in
                             * `PlayerScreen` alone would drop it when moving to another screen, even
                             * though the answer is still being written. Mobile has it in
                             * `MainAppContent.kt` at the same level.
                             */
                            RewatchPromptOverlay(repository = rewatchConsentRepository)
                            AmbientModeHost(
                                controller = ambientIdleController,
                                allowed = currentRoute?.startsWith("player/") != true &&
                                    autoNextOverlay == null &&
                                    !isTrailerPlaying,
                                onShown = { trailerPlayerPool.stop() }
                            )
                        }
                    }
                } 
            } 
        } 
    }

                    LaunchedEffect(startupDestination, startupLoadingState) {
                        if (startupDestination == StartupDestination.Content) {
                            startupLoadingState.complete = true
                        }
                    }
                    val showSplash = shouldShowStartupSplash(
                        enabled = startupSplashEnabled,
                        complete = startupLoadingState.complete,
                        destination = startupDestination
                    )
                    // OpeningAnimation owns the only launch artwork. Home reports readiness here.
                    LaunchedEffect(showSplash, openingAnimation) {
                        if (!showSplash) openingAnimation?.onContentReady()
                    }
                    }
                }
                }
            }
        }

        if (savedInstanceState == null) openingAnimation = OpeningAnimation.playOnce(this)

        if (BuildConfig.IS_DEBUG_BUILD) jankStats = JankStats.createAndTrack(window) { frameData ->
            if (frameData.isJank) {
                Log.w(
                    "JankStats",
                    "JANK: ${frameData.frameDurationUiNanos / 1_000_000}ms | states: ${frameData.states}"
                )
            }
        }
    }

    private fun runForegroundResumeSync() {
        (application as? NuvioApplication)?.startDeferredServices()
        memberAccessRepository.refreshIfStale()
        startupSyncService.requestForegroundSync()
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            deviceSessionRegistration.requestForegroundRegistration()
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Home-button PiP (mobiletest flavor): pressing Home in the player
        // floats the video instead of backgrounding the app.
        if (com.nuvio.tv.ui.mobile.isPipFlavorBuild &&
            com.nuvio.tv.ui.mobile.TouchUiBridge.pipEnabled.value &&
            com.nuvio.tv.ui.mobile.TouchUiBridge.pipOnHome.value &&
            com.nuvio.tv.ui.mobile.TouchUiBridge.playerRoute.value
        ) {
            // Direct entry first (the classic path); if the system
            // refuses it, publish auto-enter params so this very Home
            // transition can still convert to PiP. The user is leaving
            // anyway, so a refusal here costs nothing -- unlike
            // moveTaskToBack, which must never be used to force PiP.
            if (com.nuvio.tv.ui.mobile.enterPipMode(this) !=
                com.nuvio.tv.ui.mobile.PipEntryResult.ENTERED
            ) {
                com.nuvio.tv.ui.mobile.publishAutoEnterPipParams(this)
            }
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode)
        if (com.nuvio.tv.ui.mobile.isPipFlavorBuild) {
            val wasInPip = com.nuvio.tv.ui.mobile.TouchUiBridge.pipMode.value
            com.nuvio.tv.ui.mobile.TouchUiBridge.pipMode.value = isInPictureInPictureMode
            // Clear auto-enter params published for a Home-press PiP
            // attempt -- but only when actually exiting PiP. Clearing
            // on every false event can race a pending auto-enter
            // transition and cancel the PiP entry it was meant for.
            if (wasInPip && !isInPictureInPictureMode) {
                com.nuvio.tv.ui.mobile.clearAutoEnterPipParams(this)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Drop any stale auto-enter PiP params from a previous
        // user-leave attempt so ordinary navigation stays ordinary.
        if (com.nuvio.tv.ui.mobile.isPipFlavorBuild && !isInPictureInPictureMode) {
            com.nuvio.tv.ui.mobile.clearAutoEnterPipParams(this)
        }
        // Re-evaluate after attachment and on foreground returns, including HDMI mode changes.
        // The player owns the display while video frame-rate matching is active.
        window.decorView.post { com.nuvio.tv.core.player.FrameRateUtils.applyUiRefreshRate(this) }
        ambientIdleController.dismiss()
        if (::jankStats.isInitialized) jankStats.isTrackingEnabled = true
        val firstResume = isFirstResumeAfterCreate
        if (firstResume) {
            isFirstResumeAfterCreate = false
            val syncDispatched = java.util.concurrent.atomic.AtomicBoolean(false)
            val dispatchOnce = {
                if (syncDispatched.compareAndSet(false, true)) {
                    runForegroundResumeSync()
                }
            }
            fullyDrawnReporter.addOnReportDrawnListener { dispatchOnce() }
            lifecycleScope.launch {
                kotlinx.coroutines.delay(3_000L)
                dispatchOnce()
            }
        } else {
            runForegroundResumeSync()
        }
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            val refreshIntent = if (firstResume) {
                TrackingRefreshIntent.INVALIDATED
            } else {
                TrackingRefreshIntent.AUTOMATIC
            }
            trackingProgressRefreshCoordinator.refreshConnected(refreshIntent)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureDeepLinkIntent(intent)
        captureLaunchIntent(intent)
    }

    private fun captureDeepLinkIntent(intent: Intent?) {
        val url = intent?.dataString?.trim()?.takeIf(String::isNotBlank) ?: return
        pendingDeepLinkUrl.value = url
    }

    private fun captureLaunchIntent(intent: Intent?) {
        val contentId = intent?.getStringExtra("contentId") ?: return
        val launchMode = intent.getStringExtra("launchMode") ?: return
        if (launchMode != "stream") return
        pendingLaunchIntent.value = intent
    }

    override fun onPause() {
        super.onPause()
        if (::jankStats.isInitialized) jankStats.isTrackingEnabled = false
    }

    // Intercept Back at the Activity level, before any Compose BackHandler, so the auto-next loader
    // can always be dismissed. Compose back-dispatch ordering kept putting the destination screen's
    // handler above the loader's, so Back never reached it.
    // Tracks whether a long-press Back sequence is in progress. When true, all Back
    // key events are consumed at the Activity level so that repeated DOWN events from a
    // held Back key don't cascade through Compose BackHandlers (e.g. opening the sidebar
    // and then immediately exiting the app).
    val longPressBackHeld = mutableStateOf(false)

    private val ambientIdleController = AmbientIdleController()

    override fun onUserInteraction() {
        super.onUserInteraction()
        ambientIdleController.onInteraction()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (openingAnimation?.consumeKey(event) == true) return true
        if (ambientIdleController.consumeKeyEvent(event)) return true
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) TvNavFocusHub.keyPresses++
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (longPressBackHeld.value) {
                if (event.action == KeyEvent.ACTION_UP) longPressBackHeld.value = false
                return true
            }
        }
        if (event.keyCode == KeyEvent.KEYCODE_BACK &&
            externalPlaybackTracker.autoNextOverlay.value != null
        ) {
            if (event.action == KeyEvent.ACTION_UP) {
                Log.d("ExtAutoNext", "dispatchKeyEvent BACK -> dismissAutoNextOverlay (loader showing)")
                externalPlaybackTracker.dismissAutoNextOverlay()
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    // TV builds are remote-driven: D-pad and mouse only. Finger/stylus touches
    // are swallowed here so no tap or swipe can reach the UI; mouse pointer
    // events (tool type MOUSE) pass through normally. Phone/tablet unaffected.
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (com.nuvio.tv.ui.mobile.isTvFlavorBuild &&
            ev.getToolType(0) != MotionEvent.TOOL_TYPE_MOUSE
        ) {
            return true
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onStart() {
        // Returning from an external player: raise the auto-next loader before the player's
        // result is dispatched and before the window repaints, so the transition shows the
        // loader instantly with no episode-list flash. No-op unless a series episode is being
        // tracked; onActivityResult keeps it for a completion or dismisses it otherwise.
        externalPlaybackTracker.raiseAutoNextOverlayOnReturn()
        super.onStart()
        startupSyncService.startPeriodicSurfacePulls()
    }

    override fun onStop() {
        externalPlaybackTracker.onExternalPlayerCoveredApp()
        super.onStop()
        startupSyncService.stopPeriodicSurfacePulls()
    }

    override fun onDestroy() {
        super.onDestroy()
        PluginRuntimeHooks.onActivityDestroy()
    }
}

@Composable
private fun SidebarFocusRecoveryEffect(
    drawerItems: List<DrawerItem>,
    selectedDrawerRoute: String?,
    drawerItemFocusRequesters: Map<String, FocusRequester>,
    sidebarOwnsFocus: Boolean,
    sidebarHasFocus: Boolean
) {
    LaunchedEffect(drawerItems, sidebarOwnsFocus, selectedDrawerRoute, sidebarHasFocus) {
        if (!sidebarOwnsFocus) {
            return@LaunchedEffect
        }
        val selectedVisible = selectedDrawerRoute != null && drawerItems.any { it.route == selectedDrawerRoute }
        if (selectedVisible && sidebarHasFocus) {
            return@LaunchedEffect
        }
        val targetRoute = if (selectedVisible) selectedDrawerRoute else drawerItems.firstOrNull()?.route
        val requester = targetRoute?.let { drawerItemFocusRequesters[it] } ?: return@LaunchedEffect
        repeat(SIDEBAR_FOCUS_RECOVERY_ATTEMPTS) {
            repeat(2) { withFrameNanos { } }
            if (runCatching { requester.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
        }
    }
}

/**
 * TV: away from Home there is no top bar to hold the focus, so a page that did
 * not focus anything itself gets its first item focused.
 */
@Composable
private fun TvPageFocusEffect(currentRoute: String?, rootRoutes: Set<String>, contentHasFocus: State<Boolean>) {
    val focusManager = LocalFocusManager.current
    LaunchedEffect(currentRoute) {
        if (!com.nuvio.tv.ui.mobile.isTvFlavorBuild) return@LaunchedEffect
        if (currentRoute == Screen.Home.route || currentRoute !in rootRoutes) return@LaunchedEffect
        delay(700)
        if (!contentHasFocus.value) focusManager.moveFocus(FocusDirection.Down)
    }
}

/**
 * TV Home shortcut: holding the remote's Left key for 1 second at a
 * left dead end (e.g. the first poster of a row, where a Left tap goes
 * nowhere) moves focus up to the top navigation bar without scrolling
 * the page. The shortcut only arms when the press *starts* at a dead
 * end — detected by probing Left focus movement and immediately
 * restoring it — so holding Left mid-row (10th poster) keeps walking
 * left through the row exactly as before and never jumps to the bar.
 * Hero stepping (Play / + / i and hero paging) is untouched because the
 * probe returns the event unconsumed in every non-armed case. Once the
 * jump fires, Left repeats are swallowed until key-up so the still-held
 * button cannot walk focus off the bar. TV builds, Home route only.
 */
@Composable
private fun Modifier.tvLongLeftFocusToTopBar(
    enabled: Boolean,
    isRtl: Boolean,
    topBarRequester: () -> FocusRequester?
): Modifier {
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val enabledState = rememberUpdatedState(enabled)
    val requesterState = rememberUpdatedState(topBarRequester)
    val isRtlState = rememberUpdatedState(isRtl)
    var holdJob by remember { mutableStateOf<Job?>(null) }
    var triggered by remember { mutableStateOf(false) }
    LaunchedEffect(enabled) {
        if (!enabled) {
            holdJob?.cancel()
            holdJob = null
            triggered = false
        }
    }
    return this.onPreviewKeyEvent { event ->
        if (!enabledState.value) return@onPreviewKeyEvent false
        val edgeKey = if (isRtlState.value) Key.DirectionRight else Key.DirectionLeft
        if (event.key != edgeKey) return@onPreviewKeyEvent false
        if (triggered) {
            if (event.type == KeyEventType.KeyUp) triggered = false
            return@onPreviewKeyEvent true
        }
        when (event.type) {
            KeyEventType.KeyUp -> {
                holdJob?.cancel()
                holdJob = null
                false
            }
            KeyEventType.KeyDown -> {
                if (event.nativeKeyEvent.repeatCount > 0 || TvNavFocusHub.topBarHasFocus) {
                    // Auto-repeat traversal (mid-row hold) and presses
                    // inside the bar itself are never the shortcut.
                    false
                } else {
                    val probeDirection = if (isRtlState.value) FocusDirection.Right else FocusDirection.Left
                    val restoreDirection = if (isRtlState.value) FocusDirection.Left else FocusDirection.Right
                    val canMoveLeft = focusManager.moveFocus(probeDirection)
                    if (canMoveLeft) {
                        // Not at a dead end: put focus back and let the
                        // press behave exactly as a normal Left tap/hold.
                        focusManager.moveFocus(restoreDirection)
                        false
                    } else {
                        // Left dead end: arm the 1s hold. The press
                        // itself still flows to the content (which stays
                        // put), and key-up before the delay cancels.
                        holdJob?.cancel()
                        holdJob = scope.launch {
                            delay(1_000)
                            val target = requesterState.value()
                            if (target != null && runCatching { target.requestFocus() }.isSuccess) {
                                triggered = true
                            }
                            holdJob = null
                        }
                        false
                    }
                }
            }
            else -> false
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun LegacySidebarScaffold(
    longPressBackHeld: MutableState<Boolean>,
    navController: NavHostController,
    startDestination: String,
    currentRoute: String?,
    rootRoutes: Set<String>,
    drawerItems: List<DrawerItem>,
    selectedDrawerRoute: String?,
    sidebarCollapsed: Boolean,
    hideBuiltInHeaders: Boolean,
    activeProfileName: String,
    activeProfileColorHex: String,
    activeProfileAvatarImageUrl: String?,
    showProfileSelector: Boolean,
    onSwitchProfile: () -> Unit,
    onNavigate: (String) -> Unit,
    sidebarWidthScale: Float = 1f,
    sidebarHeightScale: Float = 1f,
    topBarWidthScale: Float = 1f,
    topBarHeightScale: Float = 1f,
    onExitApp: () -> Unit
) {
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val drawerItemFocusRequesters = rememberDrawerItemFocusRequesters(drawerItems)
    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val showSidebar = currentRoute in rootRoutes
    val topBarHazeState = remember {
        if (com.nuvio.tv.ui.mobile.isTvFlavorBuild &&
            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
        ) {
            HazeState()
        } else {
            null
        }
    }

    LaunchedEffect(currentRoute) {
        longPressBackHeld.value = false
        drawerState.setValue(DrawerValue.Closed)
    }

    val sidebarTokens = NuvioComponents.tokens.sidebar
    val legacyWidthScale = sidebarWidthScale
    val closedDrawerWidth = if (com.nuvio.tv.ui.mobile.isTvFlavorBuild) 0.dp else if (sidebarCollapsed) NuvioTheme.spacing.none else sidebarTokens.legacyCollapsedWidth * legacyWidthScale
    val openDrawerWidth = sidebarTokens.legacyExpandedWidth * legacyWidthScale
    val openDrawerItemWidth = sidebarTokens.itemWidth

    val focusManager = LocalFocusManager.current
    val isRtl = isRtlLayout()
    val contentFocusRequester = remember { FocusRequester() }
    var pendingContentFocusTransfer by remember { mutableStateOf(false) }
    var pendingSidebarFocusRequest by remember { mutableStateOf(false) }
    var drawerHasFocus by remember { mutableStateOf(false) }
    // Bumped on every key event the drawer sees so the auto-collapse timer
    // resets while the user navigates between drawer items.
    var legacyDrawerInteractionVersion by remember { mutableStateOf(0) }
    var showExitConfirmDialog by remember { mutableStateOf(false) }


    BackHandler(enabled = currentRoute in rootRoutes && drawerState.currentValue == DrawerValue.Closed && !com.nuvio.tv.ui.mobile.isTvFlavorBuild) {
        pendingSidebarFocusRequest = true
        if (!com.nuvio.tv.ui.mobile.isTvFlavorBuild) drawerState.setValue(DrawerValue.Open)
    }

    BackHandler(enabled = currentRoute in rootRoutes && drawerState.currentValue == DrawerValue.Open && !showExitConfirmDialog) {
        if (longPressBackHeld.value) return@BackHandler
        if (com.nuvio.tv.ui.mobile.isTvFlavorBuild) {
            showExitConfirmDialog = true
        } else {
            onExitApp()
        }
    }

    // TV: the drawer never opens, so Back on a root route asks before exiting.
    BackHandler(enabled = com.nuvio.tv.ui.mobile.isTvFlavorBuild && currentRoute in rootRoutes && !showExitConfirmDialog) {
        if (currentRoute == Screen.Home.route) {
            // As on other TV apps: Back from the page goes to the menu first,
            // and Back on the menu asks to exit.
            val menu = TvNavFocusHub.topHomeRequester
            if (TvNavFocusHub.topBarHasFocus || menu == null ||
                !runCatching { menu.requestFocus() }.isSuccess
            ) {
                showExitConfirmDialog = true
            }
        } else {
            navigateToDrawerRoute(navController, currentRoute, Screen.Home.route)
        }
    }

    if (showExitConfirmDialog && com.nuvio.tv.ui.mobile.isTvFlavorBuild) {
        TvExitConfirmDialog(
            onDismiss = { showExitConfirmDialog = false },
            onConfirmExit = {
                showExitConfirmDialog = false
                onExitApp()
            }
        )
    }

    LaunchedEffect(drawerState.currentValue, pendingContentFocusTransfer) {
        if (!pendingContentFocusTransfer || drawerState.currentValue != DrawerValue.Closed) {
            return@LaunchedEffect
        }
        repeat(2) { withFrameNanos { } }
        runCatching { contentFocusRequester.requestFocus() }
        pendingContentFocusTransfer = false
    }

    LaunchedEffect(drawerState.currentValue, selectedDrawerRoute, showSidebar, pendingSidebarFocusRequest) {
        if (!showSidebar || !pendingSidebarFocusRequest || drawerState.currentValue != DrawerValue.Open) {
            return@LaunchedEffect
        }
        val targetRoute = selectedDrawerRoute ?: drawerItems.firstOrNull()?.route ?: run {
            pendingSidebarFocusRequest = false
            return@LaunchedEffect
        }
        val requester = drawerItemFocusRequesters[targetRoute] ?: run {
            pendingSidebarFocusRequest = false
            return@LaunchedEffect
        }
        repeat(2) { withFrameNanos { } }
        runCatching { requester.requestFocus() }
        pendingSidebarFocusRequest = false
    }

    SidebarFocusRecoveryEffect(
        drawerItems = drawerItems,
        selectedDrawerRoute = selectedDrawerRoute,
        drawerItemFocusRequesters = drawerItemFocusRequesters,
        sidebarOwnsFocus = showSidebar && drawerState.currentValue == DrawerValue.Open,
        sidebarHasFocus = drawerHasFocus
    )

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = { drawerValue ->
            if (showSidebar) {
                val drawerWidth = if (drawerValue == DrawerValue.Open) openDrawerWidth else closedDrawerWidth
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(drawerWidth)
                        .background(if (com.nuvio.tv.ui.mobile.isTvFlavorBuild && drawerValue == DrawerValue.Closed) Color.Transparent else NuvioTheme.colors.Background)
                        .padding(NuvioTheme.spacing.card.outer)
                        .selectableGroup()
                        .onFocusChanged { drawerHasFocus = it.hasFocus }
                        .onPreviewKeyEvent { keyEvent ->
                            if (keyEvent.type == KeyEventType.KeyDown) {
                                legacyDrawerInteractionVersion++
                            }
                            val closeKey = if (isRtl) Key.DirectionLeft else Key.DirectionRight
                            // On TV the pill rail is the only sidebar: further
                            // Left never opens the legacy drawer. The key falls
                            // through so content focus lands on the Home item.
                            if (keyEvent.key == closeKey && keyEvent.type == KeyEventType.KeyDown) {
                                drawerState.setValue(DrawerValue.Closed)
                                pendingContentFocusTransfer = false
                                true
                            } else {
                                false
                            }
                        }
                ) {
                    val isExpanded = drawerValue == DrawerValue.Open
                    val itemWidth by animateDpAsState(
                        targetValue = if (isExpanded) openDrawerItemWidth else NuvioTheme.sizes.avatars.md,
                        animationSpec = tween(durationMillis = NuvioMotion.tokens.durations.fast, easing = NuvioMotion.tokens.easings.standard),
                        label = "legacySidebarItemWidth"
                    )

                    if (isExpanded) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .fillMaxWidth()
                        ) {
                            Spacer(modifier = Modifier.height(30.dp))
                            if (showProfileSelector && activeProfileName.isNotEmpty()) {
                                var isProfileFocused by remember { mutableStateOf(false) }
                                val profileItemShape = NuvioTheme.shapes.navItem
                                val profileLeadingInset = NuvioTheme.spacing.lg + NuvioTheme.spacing.xxs
                                val profileAvatarSize = NuvioTheme.sizes.sidebar.leadingVisual
                                val profileLabelStart = 60.dp
                                val profileGapAfterAvatar =
                                    (profileLabelStart - profileLeadingInset - profileAvatarSize).coerceAtLeast(NuvioTheme.spacing.none)
                                val profileBgColor = if (isProfileFocused) NuvioTheme.colors.FocusBackground else Color.Transparent
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .width(itemWidth)
                                            .height(sidebarTokens.itemHeight)
                                            .background(color = profileBgColor, shape = profileItemShape)
                                            .onFocusChanged { isProfileFocused = it.isFocused }
                                            .clickable {
                                                onSwitchProfile()
                                                drawerState.setValue(DrawerValue.Closed)
                                            }
                                            .semantics { role = Role.Button },
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Spacer(modifier = Modifier.width(profileLeadingInset))
                                        ProfileAvatarCircle(
                                            name = activeProfileName,
                                            colorHex = activeProfileColorHex,
                                            size = profileAvatarSize,
                                            avatarImageUrl = activeProfileAvatarImageUrl,
                                            imageCrossfade = false
                                        )
                                        Spacer(modifier = Modifier.width(profileGapAfterAvatar))
                                        Text(
                                            text = activeProfileName,
                                            color = if (isProfileFocused) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Start,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            } else {
                                if (!com.nuvio.tv.ui.mobile.isTvFlavorBuild) {
    BrandWordmark(
                                        contentDescription = stringResource(R.string.app_name),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(42.dp)
                                    )
                                }
                            }
                        }
                    }

                    val onLegacyItemClick: (String) -> Unit = { route ->
                        keyboardController?.hide()
                        onNavigate(route)
                        navigateToDrawerRoute(
                            navController = navController,
                            currentRoute = currentRoute,
                            targetRoute = route
                        )
                        drawerState.setValue(DrawerValue.Closed)
                        pendingContentFocusTransfer = currentRoute == route
                    }
                    if (!com.nuvio.tv.ui.mobile.isTvFlavorBuild) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .offset(y = 28.dp)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.Start
                    ) {
                        drawerItems.forEach { item ->
                            key(item.route) {
                                LegacySidebarButton(
                                    label = item.label,
                                    iconRes = item.iconRes,
                                    icon = item.icon,
                                    selected = selectedDrawerRoute == item.route,
                                    expanded = isExpanded,
                                    onClick = { onLegacyItemClick(item.route) },
                                    heightScale = sidebarHeightScale,
                                    modifier = Modifier.focusRequester(
                                        drawerItemFocusRequesters.getValue(item.route)
                                    )
                                        .width(itemWidth)
                                        .offset(x = NuvioTheme.spacing.md)
                                )
                    }
                        }
                    }
                }
            }
        }
        }
    ) {
        // Applied per root destination (not on the NavHost container) so it only changes
        // with the collapse setting, never during a navigation transition.
        val rootContentInset by animateDpAsState(
            targetValue = if (!showSidebar || com.nuvio.tv.ui.mobile.isTvFlavorBuild || (sidebarCollapsed && !com.nuvio.tv.ui.mobile.isTvFlavorBuild)) {
                NuvioTheme.spacing.none
            } else {
                NuvioLayout.tokens.sidebarContentOffset
            },
            animationSpec = tween(NuvioMotion.tokens.durations.medium),
            label = "rootContentInset"
        )
        val contentHasFocus = remember { mutableStateOf(false) }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (topBarHazeState != null) Modifier.hazeSource(topBarHazeState) else Modifier
                )
                .onFocusChanged { contentHasFocus.value = it.hasFocus }
                .then(
                    Modifier.tvLongLeftFocusToTopBar(
                        enabled = com.nuvio.tv.ui.mobile.isTvFlavorBuild &&
                            showSidebar &&
                            currentRoute == Screen.Home.route,
                        isRtl = isRtl,
                        topBarRequester = {
                            drawerItemFocusRequesters[selectedDrawerRoute]
                                ?: drawerItemFocusRequesters[Screen.Home.route]
                        }
                    )
                )
                .onPreviewKeyEvent { keyEvent ->
                    // Long-press Back on a root route directly opens the sidebar,
                    // bypassing the "scroll row to start" BackHandler in home content.
                    if (keyEvent.key == Key.Back) {
                        if (
                            keyEvent.type == KeyEventType.KeyDown &&
                            showSidebar &&
                            drawerState.currentValue == DrawerValue.Closed &&
                            currentRoute in rootRoutes &&
                            !com.nuvio.tv.ui.mobile.isTvFlavorBuild &&
                            keyEvent.nativeKeyEvent.isLongPress
                        ) {
                            if (!longPressBackHeld.value) {
                                longPressBackHeld.value = true
                                pendingSidebarFocusRequest = true
                                drawerState.setValue(DrawerValue.Open)
                            }
                            return@onPreviewKeyEvent true
                        }
                        if (longPressBackHeld.value) {
                            if (keyEvent.type == KeyEventType.KeyUp) longPressBackHeld.value = false
                            return@onPreviewKeyEvent true
                        }
                    }
                    false
                }
                .onKeyEvent { keyEvent ->
                    val openKey = if (isRtl) Key.DirectionRight else Key.DirectionLeft
                    if (
                        showSidebar &&
                        drawerState.currentValue == DrawerValue.Closed &&
                        keyEvent.type == KeyEventType.KeyDown &&
                        keyEvent.key == openKey
                    ) {
                        if (focusManager.moveFocus(if (isRtl) FocusDirection.Right else FocusDirection.Left)) {
                            true
                        } else {
                            if (!com.nuvio.tv.ui.mobile.isTvFlavorBuild) {
                                pendingSidebarFocusRequest = true
                                drawerState.setValue(DrawerValue.Open)
                            } else {
                                // TV: navigation is the top bar; Left at the
                                // content edge is a dead end (focus stays put).
                            }
                            true
                        }
                    } else {
                        false
                    }
                }
        ) {
            TvPageFocusEffect(currentRoute, rootRoutes, contentHasFocus)
            CompositionLocalProvider(
                LocalSidebarExpanded provides (drawerState.currentValue == DrawerValue.Open),
                LocalRootContentInset provides rootContentInset,
                LocalContentFocusRequester provides contentFocusRequester
            ) {
                NuvioNavHost(
                    navController = navController,
                    startDestination = startDestination,
                    hideBuiltInHeaders = hideBuiltInHeaders,
                    discoverIsRoot = Screen.Discover.route in rootRoutes
                )
            }
            if (com.nuvio.tv.ui.mobile.isTvFlavorBuild && currentRoute == Screen.Home.route) {
                // TV navigation is the top bar; there is no sidebar.
                TvTopNavBar(
                    onExitDown = { runCatching { contentFocusRequester.requestFocus() } },
                    drawerItems = drawerItems,
                    selectedDrawerRoute = selectedDrawerRoute,
                    drawerItemFocusRequesters = drawerItemFocusRequesters,
                    onItemClick = { item ->
                        navigateToDrawerRoute(
                            navController = navController,
                            currentRoute = currentRoute,
                            targetRoute = item.route
                        )
                        pendingContentFocusTransfer = currentRoute == item.route
                    },
                    hazeState = topBarHazeState,
                    widthScale = topBarWidthScale,
                    heightScale = topBarHeightScale,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 20.dp, top = 28.dp)
                )
            }
        }
    }
}

@Composable
private fun LegacySidebarButton(
    label: String,
    iconRes: Int?,
    icon: ImageVector?,
    selected: Boolean,
    expanded: Boolean,
    heightScale: Float = 1f,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val itemShape = NuvioTheme.shapes.navItem
    val backgroundColor by animateColorAsState(
        targetValue = when {
            isFocused -> NuvioTheme.colors.FocusBackground
            expanded && selected -> Color.White
            else -> Color.Transparent
        },
        label = "legacySidebarItemBackground"
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            isFocused -> NuvioTheme.colors.TextPrimary
            expanded && selected -> Color.Black
            else -> NuvioTheme.colors.TextSecondary
        },
        label = "legacySidebarItemContent"
    )
    val iconTint by animateColorAsState(
        targetValue = when {
            isFocused -> NuvioTheme.colors.TextPrimary
            expanded && selected -> Color.Black
            selected -> NuvioTheme.colors.Secondary
            !expanded -> NuvioTheme.colors.TextTertiary
            else -> NuvioTheme.colors.TextSecondary
        },
        label = "legacySidebarItemIconTint"
    )
    val selectedCollapsedIconBrush = if (selected && !expanded) {
        NuvioTheme.palette.accentBrush()
    } else {
        null
    }
    val itemScale by animateFloatAsState(
        targetValue = if (isFocused && expanded) 1.1f else 1f,
        animationSpec = tween(durationMillis = NuvioMotion.tokens.durations.fast, easing = NuvioMotion.tokens.easings.standard),
        label = "legacySidebarItemScale"
    )

    Card(
        onClick = onClick,
        modifier = modifier
            .height(NuvioComponents.tokens.sidebar.itemHeight * (1f + (heightScale.coerceIn(0.7f, 1.75f) - 1f) * 0.6f))
            .graphicsLayer {
                scaleX = itemScale
                scaleY = itemScale
                transformOrigin = TransformOrigin.Center
            }
            .focusProperties { canFocus = expanded || com.nuvio.tv.ui.mobile.isTvFlavorBuild }
            .onFocusChanged { isFocused = it.hasFocus },
        colors = CardDefaults.colors(
            containerColor = backgroundColor,
            focusedContainerColor = backgroundColor,
        ),
        border = CardDefaults.border(
            border = androidx.tv.material3.Border.None,
            focusedBorder = androidx.tv.material3.Border(
                border = androidx.compose.foundation.BorderStroke(NuvioStrokes.tokens.thin, Color.Transparent),
                shape = itemShape
            )
        ),
        shape = CardDefaults.shape(shape = itemShape),
        scale = CardDefaults.scale(focusedScale = 1f, pressedScale = 1f)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .semantics {
                    contentDescription = label
                    role = Role.Tab
                    this.selected = selected
                }
        ) {
        DrawerItemIcon(
            iconRes = iconRes,
            icon = icon,
            tint = iconTint,
            brush = selectedCollapsedIconBrush,
            modifier = Modifier
                .size(NuvioComponents.tokens.sidebar.iconSize)
                .align(Alignment.CenterStart)
                .offset(x = 13.dp)
        )
        if (expanded) {
            com.nuvio.tv.ui.components.AutoResizeText(
                text = label,
                color = contentColor,
                textAlign = TextAlign.Start,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 54.dp, end = 14.dp)
            )
        }
    }
}
}

// Auto-collapse the floating pill back to icon-only when the user reveals
// its label (DPAD UP from content) and then leaves it idle. The DPAD DOWN
// path already collapses it instantly, this just covers the case where the
// user releases UP and walks away.
@Composable
private fun FloatingPillAutoCollapseEffect(
    showSidebar: Boolean,
    isFloatingPillIconOnly: Boolean,
    keepFloatingPillExpanded: Boolean,
    isSidebarExpanded: Boolean,
    pillExpandRequestCount: androidx.compose.runtime.IntState,
    onCollapse: () -> Unit
) {
    val requestCount = pillExpandRequestCount.intValue
    LaunchedEffect(isFloatingPillIconOnly, keepFloatingPillExpanded, showSidebar, isSidebarExpanded, requestCount) {
        if (!showSidebar || isFloatingPillIconOnly || keepFloatingPillExpanded || isSidebarExpanded) {
            return@LaunchedEffect
        }
        delay(SIDEBAR_AUTO_COLLAPSE_DELAY_MS)
        onCollapse()
    }
}

@Composable
private fun ModernSidebarScaffold(
    longPressBackHeld: MutableState<Boolean>,
    navController: NavHostController,
    startDestination: String,
    currentRoute: String?,
    rootRoutes: Set<String>,
    drawerItems: List<DrawerItem>,
    selectedDrawerRoute: String?,
    selectedDrawerItem: DrawerItem,
    sidebarCollapsed: Boolean,
    modernSidebarBlurEnabled: Boolean,
    hideBuiltInHeaders: Boolean,
    activeProfileName: String,
    activeProfileColorHex: String,
    activeProfileAvatarImageUrl: String?,
    showProfileSelector: Boolean,
    onSwitchProfile: () -> Unit,
    onNavigate: (String) -> Unit,
    startExpanded: Boolean = false,
    sidebarWidthScale: Float = 1f,
    sidebarHeightScale: Float = 1f,
    topBarWidthScale: Float = 1f,
    topBarHeightScale: Float = 1f,
    onExitApp: () -> Unit
) {
    val showSidebar = currentRoute in rootRoutes
    val topBarHazeState = remember {
        if (com.nuvio.tv.ui.mobile.isTvFlavorBuild &&
            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
        ) {
            HazeState()
        } else {
            null
        }
    }
    val sidebarTokens = NuvioComponents.tokens.sidebar
    val navWidthScale = sidebarWidthScale
    val collapsedSidebarWidth = if (sidebarCollapsed) NuvioTheme.spacing.none else sidebarTokens.collapsedWidth * navWidthScale
    val openSidebarWidth = sidebarTokens.expandedWidth * navWidthScale

    val focusManager = LocalFocusManager.current
    val isRtl = isRtlLayout()
    val contentFocusRequester = remember { FocusRequester() }
    val drawerItemFocusRequesters = rememberDrawerItemFocusRequesters(drawerItems)
    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current

    var isSidebarExpanded by remember(startExpanded) { mutableStateOf(startExpanded && !com.nuvio.tv.ui.mobile.isTvFlavorBuild) }
    var sidebarCollapsePending by remember { mutableStateOf(false) }
    var pendingContentFocusTransfer by remember { mutableStateOf(false) }
    var pendingSidebarFocusRequest by remember { mutableStateOf(false) }
    var sidebarHasFocus by remember { mutableStateOf(false) }
    var focusedDrawerIndex by remember { mutableStateOf(-1) }
    var isFloatingPillIconOnly by remember { mutableStateOf(false) }
    val pillExpandRequestCountState = remember { mutableIntStateOf(0) }
    val keepFloatingPillExpanded = false
    val keepSidebarFocusDuringCollapse =
        isSidebarExpanded || sidebarCollapsePending || pendingContentFocusTransfer
    val cinema = com.nuvio.tv.ui.theme.LocalCinemaStyle.current
    val cinemaPlace = remember { CinemaPlace() }
    var switcherOpen by remember { mutableStateOf(false) }
    val hasSidebarProfileItem = (cinema || showProfileSelector) && activeProfileName.isNotEmpty()
    val sidebarTopBoundaryIndex = if (hasSidebarProfileItem) drawerItems.size else 0
    val latestSwitchProfile by rememberUpdatedState(onSwitchProfile)
    val avatarChoice = LocalCinemaAvatarChoice.current
    // Opened from the profile picture: Back and Right return there instead of leaving the app.
    var sidebarFromProfile by remember { mutableStateOf(false) }
    LaunchedEffect(isSidebarExpanded) { if (!isSidebarExpanded) sidebarFromProfile = false }
    // Shown for a single profile too: the picture can still be changed from here.
    val cinemaProfile = remember(avatarChoice, activeProfileName, activeProfileColorHex, activeProfileAvatarImageUrl) {
        if (activeProfileName.isNotEmpty()) {
            CinemaProfile(
                name = activeProfileName,
                colorHex = activeProfileColorHex,
                avatarImageUrl = activeProfileAvatarImageUrl,
                avatarId = avatarChoice?.avatarId,
                defaultImage = avatarChoice?.defaultImage,
                onChooseAvatar = { avatarId -> avatarChoice?.onChoose?.invoke(avatarId) },
                onSwitch = { latestSwitchProfile() },
                onOpenSidebar = {
                    if (!isSidebarExpanded) {
                        sidebarFromProfile = true
                        if (!com.nuvio.tv.ui.mobile.isTvFlavorBuild) isSidebarExpanded = true
                        sidebarCollapsePending = false
                        pendingSidebarFocusRequest = true
                    }
                }
            )
        } else {
            null
        }
    }

    LaunchedEffect(showSidebar) {
        if (!showSidebar) {
            switcherOpen = false
            isSidebarExpanded = false
            sidebarCollapsePending = false
            pendingContentFocusTransfer = false
            pendingSidebarFocusRequest = false
            isFloatingPillIconOnly = false
        }
    }

    // Collapse sidebar when navigating between root routes (e.g. Settings -> Home via Back)
    LaunchedEffect(currentRoute) {
        if (isSidebarExpanded && showSidebar) {
            sidebarCollapsePending = true
        }
    }

    LaunchedEffect(keepFloatingPillExpanded, showSidebar) {
        if (!showSidebar || keepFloatingPillExpanded) {
            isFloatingPillIconOnly = false
        }
    }

    // Expand pill label briefly after navigating to a different root route
    LaunchedEffect(selectedDrawerRoute) {
        if (showSidebar && !isSidebarExpanded) {
            isFloatingPillIconOnly = false
            pillExpandRequestCountState.intValue += 1
        }
    }

    BackHandler(enabled = currentRoute in rootRoutes && !isSidebarExpanded && !sidebarCollapsePending && !switcherOpen && !com.nuvio.tv.ui.mobile.isTvFlavorBuild) {
        if (!com.nuvio.tv.ui.mobile.isTvFlavorBuild) isSidebarExpanded = true
        sidebarCollapsePending = false
        pendingSidebarFocusRequest = true
    }

    BackHandler(enabled = currentRoute in rootRoutes && isSidebarExpanded && !sidebarCollapsePending) {
        if (longPressBackHeld.value) return@BackHandler
        if (sidebarFromProfile) {
            pendingContentFocusTransfer = true
            sidebarCollapsePending = true
        } else {
            onExitApp()
        }
    }

    LaunchedEffect(sidebarCollapsePending, isSidebarExpanded, showSidebar) {
        if (!showSidebar || !sidebarCollapsePending) {
            return@LaunchedEffect
        }
        if (!isSidebarExpanded) {
            sidebarCollapsePending = false
            return@LaunchedEffect
        }
        if (!cinema) delay(95L)
        isSidebarExpanded = false
        sidebarCollapsePending = false
    }

    FloatingPillAutoCollapseEffect(
        showSidebar = showSidebar,
        isFloatingPillIconOnly = isFloatingPillIconOnly,
        keepFloatingPillExpanded = keepFloatingPillExpanded,
        isSidebarExpanded = isSidebarExpanded,
        pillExpandRequestCount = pillExpandRequestCountState,
        onCollapse = { isFloatingPillIconOnly = true }
    )

    val sidebarVisible = showSidebar && (isSidebarExpanded || !sidebarCollapsed)
    val sidebarHazeState = remember { HazeState() }
    // Panel is always laid out at full expanded width; open/close is
    // purely a graphicsLayer transform (scale + alpha) so Compose never
    // re-layouts and haze doesn't re-render blur every frame.
    val sidebarWidth = if (!showSidebar) NuvioTheme.spacing.none else if (com.nuvio.tv.ui.mobile.isTvFlavorBuild) collapsedSidebarWidth else if (sidebarVisible) openSidebarWidth else collapsedSidebarWidth
    val animationDuration = if (sidebarVisible) 400 else 300
    val animationEasing = if (sidebarVisible) FastOutSlowInEasing else FastOutLinearInEasing

    val sidebarSlideX = NuvioTheme.spacing.none
    val sidebarSurfaceAlpha by animateFloatAsState(
        targetValue = if (isSidebarExpanded) 1f else 0f,
        animationSpec = tween(durationMillis = if (isSidebarExpanded) 280 else 200, easing = animationEasing),
        label = "sidebarSurfaceAlpha"
    )
    val shouldApplySidebarHaze = showSidebar && modernSidebarBlurEnabled && !com.nuvio.tv.ui.mobile.isTvFlavorBuild
    val sidebarTransition = updateTransition(
        targetState = isSidebarExpanded,
        label = "sidebarTransition"
    )
    // Labels and icons are always at full size — the panel is rendered
    // complete and the open/close animation is purely graphicsLayer.
    val sidebarLabelAlpha = 1f
    val sidebarExpandProgress by sidebarTransition.animateFloat(
        transitionSpec = {
            if (targetState) {
                if (cinema) com.nuvio.tv.ui.theme.CinemaTokens.sidebarIn
                else tween(durationMillis = NuvioMotion.tokens.durations.sidebarPanelIn, easing = FastOutSlowInEasing)
            } else {
                if (cinema) com.nuvio.tv.ui.theme.CinemaTokens.sidebarOut
                else tween(durationMillis = NuvioMotion.tokens.durations.sidebarPanelOut, easing = LinearOutSlowInEasing)
            }
        },
        label = "sidebarExpandProgress"
    ) { expanded ->
        if (expanded) 1f else 0f
    }

    // derivedStateOf prevents per-frame recomposition — only triggers when the boolean crosses the threshold
    val sidebarBlocksContentKeys by remember { derivedStateOf { sidebarExpandProgress > 0.2f } }
    val sidebarShowExpandedPanel by remember { derivedStateOf { sidebarExpandProgress > 0.01f } }
    // One blurred still of the page, taken as the sidebar opens and dropped once it has closed.
    val sidebarGlass = com.nuvio.tv.ui.components.rememberGlassSnapshot(
        active = cinema && showSidebar && (isSidebarExpanded || sidebarShowExpandedPanel)
    )
    val sidebarShowCollapsedPill by remember { derivedStateOf { sidebarExpandProgress < 0.98f } }

    val sidebarIconScale = 1f
    val sidebarBloomScale = 1f
    val sidebarDeflateOffsetX = NuvioTheme.spacing.none
    val sidebarDeflateOffsetY = NuvioTheme.spacing.none

    LaunchedEffect(isSidebarExpanded, sidebarCollapsePending, pendingContentFocusTransfer, showSidebar) {
        if (!showSidebar || !pendingContentFocusTransfer || isSidebarExpanded || sidebarCollapsePending) {
            return@LaunchedEffect
        }
        repeat(2) { withFrameNanos { } }
        runCatching { contentFocusRequester.requestFocus() }
        pendingContentFocusTransfer = false
    }

    LaunchedEffect(isSidebarExpanded, pendingSidebarFocusRequest, showSidebar, selectedDrawerRoute) {
        if (!showSidebar || !pendingSidebarFocusRequest || !isSidebarExpanded) {
            return@LaunchedEffect
        }
        val targetRoute = selectedDrawerRoute ?: drawerItems.firstOrNull()?.route ?: run {
            pendingSidebarFocusRequest = false
            return@LaunchedEffect
        }
        val requester = drawerItemFocusRequesters[targetRoute] ?: run {
            pendingSidebarFocusRequest = false
            return@LaunchedEffect
        }
        repeat(2) { withFrameNanos { } }
        runCatching { requester.requestFocus() }
        pendingSidebarFocusRequest = false
    }

    SidebarFocusRecoveryEffect(
        drawerItems = drawerItems,
        selectedDrawerRoute = selectedDrawerRoute,
        drawerItemFocusRequesters = drawerItemFocusRequesters,
        sidebarOwnsFocus = showSidebar && isSidebarExpanded && !sidebarCollapsePending,
        sidebarHasFocus = sidebarHasFocus
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                Modifier.tvLongLeftFocusToTopBar(
                    enabled = com.nuvio.tv.ui.mobile.isTvFlavorBuild &&
                        showSidebar &&
                        currentRoute == Screen.Home.route,
                    isRtl = isRtl,
                    topBarRequester = {
                        drawerItemFocusRequesters[selectedDrawerRoute]
                            ?: drawerItemFocusRequesters[Screen.Home.route]
                    }
                )
            )
            .onPreviewKeyEvent { keyEvent ->
                // Consume all Back key events after long-press until released,
                // preventing the exit-app BackHandler from firing during the hold.
                if (longPressBackHeld.value && keyEvent.key == Key.Back) {
                    if (keyEvent.type == KeyEventType.KeyUp) longPressBackHeld.value = false
                    return@onPreviewKeyEvent true
                }
                false
            }
    ) {
        val contentHasFocus = remember { mutableStateOf(false) }
        TvPageFocusEffect(currentRoute, rootRoutes, contentHasFocus)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onFocusChanged { contentHasFocus.value = it.hasFocus }
                .then(
                    when {
                        shouldApplySidebarHaze -> Modifier.hazeSource(state = sidebarHazeState)
                        else -> Modifier
                    }
                )
                .then(
                    if (topBarHazeState != null) Modifier.hazeSource(topBarHazeState) else Modifier
                )
                .onPreviewKeyEvent { keyEvent ->
                    // Long-press Back on a root route directly opens the sidebar,
                    // bypassing the "scroll row to start" BackHandler in home content.
                    if (keyEvent.key == Key.Back) {
                        if (
                            keyEvent.type == KeyEventType.KeyDown &&
                            showSidebar &&
                            !isSidebarExpanded &&
                            !sidebarCollapsePending &&
                            currentRoute in rootRoutes &&
                            !com.nuvio.tv.ui.mobile.isTvFlavorBuild &&
                            keyEvent.nativeKeyEvent.isLongPress
                        ) {
                            if (!longPressBackHeld.value) {
                                longPressBackHeld.value = true
                                isSidebarExpanded = true
                                sidebarCollapsePending = false
                                pendingSidebarFocusRequest = true
                            }
                            return@onPreviewKeyEvent true
                        }
                        if (longPressBackHeld.value) {
                            if (keyEvent.type == KeyEventType.KeyUp) longPressBackHeld.value = false
                            return@onPreviewKeyEvent true
                        }
                    }
                    if (
                        isSidebarExpanded &&
                        !sidebarCollapsePending &&
                        sidebarBlocksContentKeys &&
                        keyEvent.type == KeyEventType.KeyDown &&
                        isBlockedContentKey(keyEvent.key)
                    ) {
                        true
                    } else {
                        false
                    }
                }
                .onKeyEvent { keyEvent ->
                    if (showSidebar && !isSidebarExpanded && !switcherOpen && keyEvent.type == KeyEventType.KeyDown) {
                        if (!keepFloatingPillExpanded) {
                            when (keyEvent.key) {
                                Key.DirectionDown -> isFloatingPillIconOnly = true
                                Key.DirectionUp -> {
                                    isFloatingPillIconOnly = false
                                    pillExpandRequestCountState.intValue += 1
                                }
                                else -> Unit
                            }
                        }
                        val openKey = if (isRtl) Key.DirectionRight else Key.DirectionLeft
                        if (keyEvent.key == openKey) {
                            if (focusManager.moveFocus(if (isRtl) FocusDirection.Right else FocusDirection.Left)) {
                                true
                            } else {
                                if (!com.nuvio.tv.ui.mobile.isTvFlavorBuild) {
                                    isSidebarExpanded = true
                                    sidebarCollapsePending = false
                                    pendingSidebarFocusRequest = true
                                } else {
                                    // TV: navigation is the top bar; Left at the
                                    // content edge is a dead end (focus stays put).
                                }
                                true
                            }
                        } else {
                            false
                        }
                    } else {
                        false
                    }
                }
        ) {
            CompositionLocalProvider(
                LocalSidebarExpanded provides isSidebarExpanded,
                LocalContentFocusRequester provides contentFocusRequester,
                LocalCinemaProfile provides cinemaProfile,
                LocalCinemaPlace provides cinemaPlace
            ) {
                NuvioNavHost(
                    navController = navController,
                    startDestination = startDestination,
                    hideBuiltInHeaders = hideBuiltInHeaders,
                    discoverIsRoot = Screen.Discover.route in rootRoutes
                )
            }
        }

        if (showSidebar && (cinema || sidebarVisible || sidebarShowExpandedPanel || com.nuvio.tv.ui.mobile.isTvFlavorBuild)) {
            val panelShape = RoundedCornerShape(sidebarTokens.panelRadius)
            val showExpandedPanel = isSidebarExpanded || sidebarShowExpandedPanel

            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .then(
                        if (cinema) {
                            Modifier.fillMaxSize()
                        } else {
                            Modifier
                                .width(openSidebarWidth)
                                .padding(start = NuvioTheme.spacing.lg - NuvioTheme.spacing.xxs, top = NuvioTheme.spacing.lg, bottom = NuvioTheme.spacing.md, end = NuvioTheme.spacing.sm)
                        }
                    )
                    .graphicsLayer {
                        val progress = sidebarExpandProgress
                        if (cinema) return@graphicsLayer
                        alpha = sidebarSurfaceAlpha
                        val s = 0.92f + 0.08f * progress
                        scaleX = s
                        scaleY = s
                        transformOrigin = TransformOrigin(0f, 0f)
                    }
                    .selectableGroup()
                    .onFocusChanged { sidebarHasFocus = it.hasFocus }
                    .onPreviewKeyEvent { keyEvent ->
                        if (!isSidebarExpanded || keyEvent.type != KeyEventType.KeyDown) {
                            return@onPreviewKeyEvent false
                        }
                        when (keyEvent.key) {
                            Key.DirectionUp -> {
                                if (focusedDrawerIndex == sidebarTopBoundaryIndex) {
                                    true
                                } else {
                                    // Move focus within the sidebar; consume unconditionally
                                    // so focus never escapes into the content behind.
                                    focusManager.moveFocus(FocusDirection.Up)
                                    true
                                }
                            }

                            Key.DirectionDown -> {
                                if (sidebarFromProfile &&
                                    focusedDrawerIndex == sidebarTopBoundaryIndex &&
                                    selectedDrawerRoute == Screen.Home.route
                                ) {
                                    pendingContentFocusTransfer = true
                                    sidebarCollapsePending = true
                                    true
                                } else if (focusedDrawerIndex == drawerItems.lastIndex) {
                                    // Already at the bottom drawer item — stay put.
                                    true
                                } else if (focusedDrawerIndex == drawerItems.size && hasSidebarProfileItem) {
                                    // Profile → first drawer item: skip moveFocus (the
                                    // Spacer gap causes it to land in content) and
                                    // request the first drawer item directly.
                                    drawerItems.firstOrNull()?.route?.let { route ->
                                        drawerItemFocusRequesters[route]?.requestFocus()
                                    }
                                    true
                                } else {
                                    focusManager.moveFocus(FocusDirection.Down)
                                    true
                                }
                            }

                            Key.DirectionRight, Key.DirectionLeft -> {
                                val collapseKey = if (isRtl) Key.DirectionLeft else Key.DirectionRight
                                if (keyEvent.key == collapseKey) {
                                    pendingContentFocusTransfer = sidebarFromProfile
                                    sidebarCollapsePending = true
                                    true
                                } else {
                                    false
                                }
                            }

                            else -> false
                        }
                    }
            ) {
                if (cinema || showExpandedPanel) {
                    val panelItemClick: (String) -> Unit = { targetRoute ->
                        keyboardController?.hide()
                        onNavigate(targetRoute)
                        navigateToDrawerRoute(
                            navController = navController,
                            currentRoute = currentRoute,
                            targetRoute = targetRoute
                        )
                        pendingSidebarFocusRequest = false
                        isSidebarExpanded = false
                        sidebarCollapsePending = false
                        pendingContentFocusTransfer = currentRoute == targetRoute
                    }
                    if (cinema) CinemaSidebar(
                        progress = { sidebarExpandProgress },
                        expanded = isSidebarExpanded,
                        place = cinemaPlace,
                        drawerItems = drawerItems,
                        selectedDrawerRoute = selectedDrawerRoute,
                        focusedIndex = focusedDrawerIndex,
                        focusEnabled = keepSidebarFocusDuringCollapse && !switcherOpen,
                        glass = sidebarGlass,
                        drawerItemFocusRequesters = drawerItemFocusRequesters,
                        onDrawerItemFocused = { focusedDrawerIndex = it },
                        onDrawerItemClick = panelItemClick,
                        profile = cinemaProfile,
                        switcherOpen = switcherOpen,
                        hasOtherProfiles = showProfileSelector,
                        onOpenSwitcher = {
                            switcherOpen = true
                            isSidebarExpanded = false
                            sidebarCollapsePending = false
                        },
                        onCloseSwitcher = {
                            switcherOpen = false
                            pendingContentFocusTransfer = true
                        },
                        onRequestExpand = {
                            // TV: the pill rail is the only sidebar — never expand.
                            if (!com.nuvio.tv.ui.mobile.isTvFlavorBuild && !isSidebarExpanded) {
                                isSidebarExpanded = true
                                sidebarCollapsePending = false
                                pendingSidebarFocusRequest = true
                            }
                        }
                    ) else ModernSidebarBlurPanel(
                        drawerItems = drawerItems,
                        selectedDrawerRoute = selectedDrawerRoute,
                        keepSidebarFocusDuringCollapse = keepSidebarFocusDuringCollapse,
                        sidebarLabelAlpha = sidebarLabelAlpha,
                        sidebarIconScale = sidebarIconScale,
                        sidebarExpandProgress = sidebarExpandProgress,
                        heightScale = sidebarHeightScale,
                        blurEnabled = modernSidebarBlurEnabled,
                        sidebarHazeState = sidebarHazeState,
                        panelShape = panelShape,
                        drawerItemFocusRequesters = drawerItemFocusRequesters,
                        onDrawerItemFocused = { focusedDrawerIndex = it },
                        onDrawerItemClick = panelItemClick,
                        activeProfileName = activeProfileName,
                        activeProfileColorHex = activeProfileColorHex,
                        activeProfileAvatarImageUrl = activeProfileAvatarImageUrl,
                        showProfileSelector = showProfileSelector,
                        onSwitchProfile = onSwitchProfile
                    )
                }
            }

            if (com.nuvio.tv.ui.mobile.isTvFlavorBuild && currentRoute == Screen.Home.route) {
                // TV navigation is the top bar (phone bottom-bar analog);
                // there is no sidebar on TV in any layout.
                TvTopNavBar(
                    onExitDown = { runCatching { contentFocusRequester.requestFocus() } },
                    drawerItems = drawerItems,
                    selectedDrawerRoute = selectedDrawerRoute,
                    drawerItemFocusRequesters = drawerItemFocusRequesters,
                    onItemClick = { item ->
                        onNavigate(item.route)
                        navigateToDrawerRoute(
                            navController = navController,
                            currentRoute = currentRoute,
                            targetRoute = item.route
                        )
                        pendingContentFocusTransfer = currentRoute == item.route
                    },
                    onItemFocused = { focusedDrawerIndex = it },
                    hazeState = topBarHazeState,
                    widthScale = topBarWidthScale,
                    heightScale = topBarHeightScale,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 20.dp, top = 28.dp)
                )
            } else if (
                !com.nuvio.tv.ui.mobile.isTvFlavorBuild &&
                !sidebarCollapsed &&
                sidebarShowCollapsedPill &&
                selectedDrawerRoute != Screen.Search.route
            ) {
                CollapsedSidebarPill(
                    label = selectedDrawerItem.label,
                    iconRes = selectedDrawerItem.iconRes,
                    icon = selectedDrawerItem.icon,
                    iconOnly = com.nuvio.tv.ui.mobile.isTvFlavorBuild || (isFloatingPillIconOnly && !keepFloatingPillExpanded),
                    blurEnabled = modernSidebarBlurEnabled,
                    hazeState = if (modernSidebarBlurEnabled && !com.nuvio.tv.ui.mobile.isTvFlavorBuild) sidebarHazeState else null,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset {
                            IntOffset(
                                (NuvioTheme.spacing.lg - NuvioTheme.spacing.xxs).roundToPx(),
                                (NuvioTheme.spacing.lg + sidebarDeflateOffsetY).roundToPx()
                            )
                        }
                        .graphicsLayer {
                            val progress = sidebarExpandProgress
                            alpha = 1f - progress
                            val s = 0.9f + (0.1f * (1f - progress))
                            scaleX = s
                            scaleY = s
                            transformOrigin = TransformOrigin(0f, 0f)
                        },
                    onExpand = {
                        if (!com.nuvio.tv.ui.mobile.isTvFlavorBuild) isSidebarExpanded = true
                        sidebarCollapsePending = false
                        pendingSidebarFocusRequest = true
                    }
                )
            }
        }
    }
}

@Composable
private fun CollapsedSidebarPill(
    label: String,
    iconRes: Int?,
    icon: ImageVector?,
    iconOnly: Boolean,
    blurEnabled: Boolean,
    hazeState: HazeState? = null,
    tvRail: Boolean = false,
    modifier: Modifier = Modifier,
    onExpand: () -> Unit
) {
    var tvFocused by remember { mutableStateOf(false) }
    val pillShape = RoundedCornerShape(NuvioRadii.tokens.full)
    val colors = NuvioTheme.colors
    val bgElevated = colors.BackgroundElevated
    val bgCard = colors.BackgroundCard
    val borderBase = colors.Border
    val mediaColors = colors.media
    val pillBackgroundBrush = remember(blurEnabled) {
        val alpha = if (blurEnabled) 0.65f else 0.96f
        Brush.verticalGradient(listOf(
            Color(0xFF1C1C1E).copy(alpha = alpha),
            Color(0xFF1C1C1E).copy(alpha = alpha)
        ))
    }

    Row(
        modifier = modifier
            .focusProperties { canFocus = tvRail }
            .onFocusChanged { if (tvRail) tvFocused = it.isFocused }
            .then(if (tvRail) Modifier.tvKeyClick { onExpand() } else Modifier)
            .clickable(onClick = onExpand)
            .semantics {
                role = Role.Button
                contentDescription = label
            }
            .padding(horizontal = NuvioTheme.spacing.hairline, vertical = NuvioTheme.spacing.xxs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .height(NuvioTheme.sizes.player.control)
                .clip(pillShape)
                .then(
                    if (blurEnabled && hazeState != null) {
                        Modifier.hazeEffect(state = hazeState) {
                            blurRadius = 24.dp
                            inputScale = HazeInputScale.Fixed(0.66f)
                        }
                    } else {
                        Modifier
                    }
                )
                .then(
                    if (tvRail && tvFocused) Modifier.background(Color.White, pillShape)
                    else Modifier.background(brush = pillBackgroundBrush, shape = pillShape)
                )
        ) {
            Row(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .padding(start = 5.dp, end = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(NuvioTheme.sizes.sidebar.leadingVisual),
                    contentAlignment = Alignment.Center
                ) {
                    DrawerItemIcon(
                        iconRes = iconRes,
                        icon = icon,
                        tint = if (tvRail && tvFocused) Color.Black else NuvioTheme.colors.text.onOverlay,
                        modifier = Modifier
                            .size(NuvioTheme.sizes.sidebar.leadingVisual - NuvioTheme.spacing.md)
                            .offset(y = (-0.5).dp)
                    )
                }

                AnimatedVisibility(
                    visible = !iconOnly,
                    enter = expandHorizontally(
                            animationSpec = tween(NuvioMotion.tokens.durations.fast, easing = FastOutSlowInEasing),
                            expandFrom = Alignment.Start,
                            clip = true
                        ),
                    exit = shrinkHorizontally(
                            animationSpec = tween(NuvioMotion.tokens.durations.fast, easing = FastOutSlowInEasing),
                            shrinkTowards = Alignment.Start,
                            clip = true
                        )
                ) {
                    Text(
                        text = label,
                        color = if (tvRail && tvFocused) Color.Black else NuvioTheme.colors.text.onOverlay,
                        style = androidx.tv.material3.MaterialTheme.typography.titleLarge.copy(
                            lineHeight = 30.sp
                        ),
                        modifier = Modifier
                            .padding(start = 9.dp, end = NuvioTheme.spacing.md - 5.dp)
                            .offset(y = (-0.5).dp),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

private fun navigateToDrawerRoute(
    navController: NavHostController,
    currentRoute: String?,
    targetRoute: String
) {
    if (targetRoute == "action:bottom_bar") {
        com.nuvio.tv.ui.mobile.TouchUiBridge.switchRequest.intValue++
        return
    }
    if (currentRoute == targetRoute) {
        if (targetRoute == Screen.Home.route) {
            // Scroll Home to top by clearing saved focus/scroll state on the ViewModel.
            val homeEntry = try {
                navController.getBackStackEntry(Screen.Home.route)
            } catch (_: IllegalArgumentException) {
                // "home" not yet on the back stack (e.g. nav graph not fully initialized).
                return
            }
            val homeViewModel = androidx.lifecycle.ViewModelProvider(homeEntry)[com.nuvio.tv.ui.screens.home.HomeViewModel::class.java]
            homeViewModel.requestScrollToTop()
        }
        return
    }
    try {
        navController.navigate(targetRoute) {
            popUpTo(navController.graph.startDestinationId) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    } catch (e: IllegalArgumentException) {
        Log.w("NuvioNavigation", "Route not found in nav graph: $targetRoute", e)
    }
}

private fun isBlockedContentKey(key: Key): Boolean {
    return key == Key.DirectionUp ||
        key == Key.DirectionDown ||
        key == Key.DirectionLeft ||
        key == Key.DirectionRight ||
        key == Key.DirectionCenter ||
        key == Key.Enter
}

@Composable
internal fun DrawerItemIcon(
    iconRes: Int?,
    icon: ImageVector?,
    modifier: Modifier = Modifier,
    tint: Color = androidx.tv.material3.LocalContentColor.current,
    brush: Brush? = null
) {
    val iconModifier = if (brush == null) {
        modifier
    } else {
        modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
                onDrawWithContent {
                    drawContent()
                    drawRect(brush = brush, blendMode = BlendMode.SrcIn)
                }
            }
    }
    val iconTint = if (brush == null) tint else Color.White
    when {
        icon != null -> Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = iconModifier
        )

        iconRes != null -> Icon(
            painter = rememberRawSvgPainter(iconRes),
            contentDescription = null,
            tint = iconTint,
            modifier = iconModifier
        )
    }
}

object LocaleCache {
    const val UNSET = "__UNSET__"

    @Volatile
    var localeTag: String = UNSET
}

@Composable
private fun TvExitPill(label: String, requester: FocusRequester, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.12f else 1f, tween(140), label = "exitPillScale")
    val shape = RoundedCornerShape(50)
    Box(
        Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(if (focused) Color.White else Color.White.copy(alpha = 0.14f), shape)
            .border(1.dp, if (focused) Color.White else Color.White.copy(alpha = 0.4f), shape)
            .focusRequester(requester)
            .onFocusChanged { focused = it.isFocused }
            .tvKeyClick { onClick() }
            .clickable { onClick() }
            .padding(horizontal = 34.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (focused) Color.Black else Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun TvExitConfirmDialog(onDismiss: () -> Unit, onConfirmExit: () -> Unit) {
    val noRequester = remember { FocusRequester() }
    val yesRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        repeat(2) { withFrameNanos { } }
        runCatching { noRequester.requestFocus() }
    }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .widthIn(max = 560.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xE61A1C1F))
                .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(20.dp))
                .padding(horizontal = 36.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                stringResource(R.string.exit_confirm_title),
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(R.string.exit_confirm_message),
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 15.sp
            )
            Spacer(Modifier.height(22.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                TvExitPill(stringResource(R.string.exit_confirm_no), noRequester, onDismiss)
                TvExitPill(stringResource(R.string.exit_confirm_yes), yesRequester, onConfirmExit)
            }
        }
    }
}
