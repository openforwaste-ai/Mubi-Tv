package com.nuvio.tv.data.local

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.domain.model.TmdbSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class TmdbSettingsDataStore @Inject constructor(
    private val factory: ProfileDataStoreFactory,
    private val profileManager: ProfileManager
) {
    companion object {
        private const val FEATURE = "tmdb_settings"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Resolved profile id, for debug breadcrumbs. */
    val resolvedProfileId: Int?
        get() = profileManager.resolvedActiveProfileId.value

    /**
     * The resolved profile's store. Writes used to key on
     * activeProfileId.value, which is default profile 1 until the
     * persisted profile resolves — a toggle flipped during that
     * window landed in profile 1's file while reads followed the
     * real profile. Setters are suspend, so await the resolved id.
     */
    private suspend fun resolvedStore() =
        factory.get(profileManager.resolvedActiveProfileId.first { it != null }!!, FEATURE)

    private val enabledKey = booleanPreferencesKey("tmdb_enabled")
    private val modernHomeEnabledKey = booleanPreferencesKey("tmdb_modern_home_enabled")
    private val enrichContinueWatchingKey = booleanPreferencesKey("tmdb_enrich_continue_watching")
    private val languageKey = stringPreferencesKey("tmdb_language")
    private val useArtworkKey = booleanPreferencesKey("tmdb_use_artwork")
    private val useBasicInfoKey = booleanPreferencesKey("tmdb_use_basic_info")
    private val useDetailsKey = booleanPreferencesKey("tmdb_use_details")
    private val useCreditsKey = booleanPreferencesKey("tmdb_use_credits")
    private val useProductionsKey = booleanPreferencesKey("tmdb_use_productions")
    private val useNetworksKey = booleanPreferencesKey("tmdb_use_networks")
    private val useEpisodesKey = booleanPreferencesKey("tmdb_use_episodes")
    private val useSeasonPostersKey = booleanPreferencesKey("tmdb_use_season_posters")
    private val useTrailersKey = booleanPreferencesKey("tmdb_use_trailers")
    private val useMoreLikeThisKey = booleanPreferencesKey("tmdb_use_more_like_this")
    private val useCollectionsKey = booleanPreferencesKey("tmdb_use_collections")

    // Keyed on the RESOLVED profile, not activeProfileId: the latter
    // starts at default profile 1, so early readers would see profile
    // 1's (empty) prefs — TMDB reading as disabled — until the
    // persisted profile resolves and the flow switches stores.
    private fun Preferences.toTmdbSettings(): TmdbSettings = TmdbSettings(
        // Enabled by default when never toggled: the toggle is easy
        // to miss in Settings, and MLT/enrichment read as silently
        // off. An explicit toggle-off is still respected.
        enabled = this[enabledKey] ?: true,
        modernHomeEnabled = this[modernHomeEnabledKey] ?: false,
        enrichContinueWatching = this[enrichContinueWatchingKey] ?: true,
        language = this[languageKey] ?: "en",
        useArtwork = this[useArtworkKey] ?: true,
        useBasicInfo = this[useBasicInfoKey] ?: true,
        useDetails = this[useDetailsKey] ?: true,
        useCredits = this[useCreditsKey] ?: true,
        useProductions = this[useProductionsKey] ?: true,
        useNetworks = this[useNetworksKey] ?: true,
        useEpisodes = this[useEpisodesKey] ?: true,
        useSeasonPosters = this[useSeasonPostersKey] ?: false,
        useTrailers = this[useTrailersKey] ?: true,
        useMoreLikeThis = this[useMoreLikeThisKey] ?: true,
        useCollections = this[useCollectionsKey] ?: true
    )

    val settings: StateFlow<TmdbSettings> = profileManager.activeProfileId
        .flatMapLatest { pid ->
            factory.get(pid, FEATURE).data.map { prefs -> prefs.toTmdbSettings() }
        }
        .stateIn(scope, SharingStarted.Eagerly, TmdbSettings())

    /**
     * Direct read of the resolved profile's store, bypassing the
     * StateFlow's initial-value window entirely. Suspends until the
     * persisted profile resolves, then reads its file once — the
     * authoritative value for one-shot gating decisions.
     */
    suspend fun currentSettings(): TmdbSettings =
        resolvedStore().data.first().toTmdbSettings()

    suspend fun setEnabled(enabled: Boolean) {
        resolvedStore().edit { it[enabledKey] = enabled }
    }

    suspend fun setModernHomeEnabled(enabled: Boolean) {
        resolvedStore().edit { it[modernHomeEnabledKey] = enabled }
    }

    suspend fun setEnrichContinueWatching(enabled: Boolean) {
        resolvedStore().edit { it[enrichContinueWatchingKey] = enabled }
    }

    suspend fun setLanguage(language: String) {
        resolvedStore().edit { it[languageKey] = language.ifBlank { "en" } }
    }

    suspend fun setUseArtwork(enabled: Boolean) {
        resolvedStore().edit { it[useArtworkKey] = enabled }
    }

    suspend fun setUseBasicInfo(enabled: Boolean) {
        resolvedStore().edit { it[useBasicInfoKey] = enabled }
    }

    suspend fun setUseDetails(enabled: Boolean) {
        resolvedStore().edit { it[useDetailsKey] = enabled }
    }

    suspend fun setUseCredits(enabled: Boolean) {
        resolvedStore().edit { it[useCreditsKey] = enabled }
    }

    suspend fun setUseProductions(enabled: Boolean) {
        resolvedStore().edit { it[useProductionsKey] = enabled }
    }

    suspend fun setUseNetworks(enabled: Boolean) {
        resolvedStore().edit { it[useNetworksKey] = enabled }
    }

    suspend fun setUseEpisodes(enabled: Boolean) {
        resolvedStore().edit { it[useEpisodesKey] = enabled }
    }

    suspend fun setUseSeasonPosters(enabled: Boolean) {
        resolvedStore().edit { it[useSeasonPostersKey] = enabled }
    }

    suspend fun setUseTrailers(enabled: Boolean) {
        resolvedStore().edit { it[useTrailersKey] = enabled }
    }

    suspend fun setUseMoreLikeThis(enabled: Boolean) {
        resolvedStore().edit { it[useMoreLikeThisKey] = enabled }
    }

    suspend fun setUseCollections(enabled: Boolean) {
        resolvedStore().edit { it[useCollectionsKey] = enabled }
    }
}
