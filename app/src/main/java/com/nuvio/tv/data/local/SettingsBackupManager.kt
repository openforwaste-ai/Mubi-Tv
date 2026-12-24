package com.nuvio.tv.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.preferences.core.edit
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.sync.androidtv.TvChannelPreferences
import com.nuvio.tv.core.torrent.TorrentSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Exports/imports the entire app settings layer — every DataStore and
 * SharedPreferences file — as a single JSON document, so a complete setup
 * can be backed up and restored (e.g. after a reinstall or on a new device).
 */
@Singleton
class SettingsBackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val factory: ProfileDataStoreFactory,
    private val profileManager: ProfileManager,
    private val torrentSettings: TorrentSettings,
    private val tvChannelPreferences: TvChannelPreferences,
    private val appOnboardingDataStore: AppOnboardingDataStore,
    private val authSessionNoticeDataStore: AuthSessionNoticeDataStore,
    private val debugSettingsDataStore: DebugSettingsDataStore,
    private val sentrySettingsDataStore: SentrySettingsDataStore,
    private val memberAccessDataStore: MemberAccessDataStore,
    private val profileLockStateDataStore: ProfileLockStateDataStore,
    private val profileDataStore: ProfileDataStore,
    private val lastPlayedStreamStore: LastPlayedStreamStore,
    private val deviceLocalPlayerPreferences: DeviceLocalPlayerPreferences
) {

    private data class DelegateStore(
        val name: String,
        val snapshot: suspend () -> Map<String, Any?>,
        val restore: suspend (Map<String, Any?>) -> Unit
    )

    /**
     * Stores that own their DataStore via a `preferencesDataStore` delegate.
     * They must be read/written through their owning class — opening a second
     * DataStore instance for the same file is not allowed.
     */
    private val delegateStores: List<DelegateStore> by lazy {
        listOf(
            DelegateStore(
                "torrent_settings",
                { torrentSettings.preferencesSnapshot() },
                { torrentSettings.restorePreferencesSnapshot(it) }
            ),
            DelegateStore(
                "tv_channel_prefs",
                { tvChannelPreferences.preferencesSnapshot() },
                { tvChannelPreferences.restorePreferencesSnapshot(it) }
            ),
            DelegateStore(
                "app_onboarding",
                { appOnboardingDataStore.preferencesSnapshot() },
                { appOnboardingDataStore.restorePreferencesSnapshot(it) }
            ),
            DelegateStore(
                "auth_session_notice_store",
                { authSessionNoticeDataStore.preferencesSnapshot() },
                { authSessionNoticeDataStore.restorePreferencesSnapshot(it) }
            ),
            DelegateStore(
                "debug_settings",
                { debugSettingsDataStore.preferencesSnapshot() },
                { debugSettingsDataStore.restorePreferencesSnapshot(it) }
            ),
            DelegateStore(
                "sentry_settings",
                { sentrySettingsDataStore.preferencesSnapshot() },
                { sentrySettingsDataStore.restorePreferencesSnapshot(it) }
            ),
            DelegateStore(
                "member_access",
                { memberAccessDataStore.preferencesSnapshot() },
                { memberAccessDataStore.restorePreferencesSnapshot(it) }
            ),
            DelegateStore(
                "profile_lock_state",
                { profileLockStateDataStore.preferencesSnapshot() },
                { profileLockStateDataStore.restorePreferencesSnapshot(it) }
            ),
            DelegateStore(
                "profile_settings",
                { profileDataStore.preferencesSnapshot() },
                { profileDataStore.restorePreferencesSnapshot(it) }
            ),
            DelegateStore(
                "last_played_streams",
                { lastPlayedStreamStore.preferencesSnapshot() },
                { lastPlayedStreamStore.restorePreferencesSnapshot(it) }
            ),
            DelegateStore(
                "device_local_player_prefs",
                { deviceLocalPlayerPreferences.preferencesSnapshot() },
                { deviceLocalPlayerPreferences.restorePreferencesSnapshot(it) }
            )
        )
    }

    suspend fun exportSettingsJson(): String = withContext(Dispatchers.IO) {
        val profileId = profileManager.activeProfileId.value
        val root = JSONObject()
        root.put("app", APP_TAG)
        root.put("version", BACKUP_VERSION)
        root.put("exportedAt", System.currentTimeMillis())
        root.put("profileId", profileId)

        val stores = JSONObject()
        val features = (FACTORY_FEATURES + factory.cachedFeatureNames(profileId)).toSortedSet()
        for (feature in features) {
            suspendCatching {
                SettingsBackupCodec.preferencesToMap(factory.get(profileId, feature).data.first())
            }?.takeIf { it.isNotEmpty() }?.let { values ->
                stores.put(feature, SettingsBackupCodec.mapToJsonObject(values))
            }
        }
        for (store in delegateStores) {
            suspendCatching { store.snapshot() }
                ?.takeIf { it.isNotEmpty() }
                ?.let { values -> stores.put(store.name, SettingsBackupCodec.mapToJsonObject(values)) }
        }
        root.put("stores", stores)

        val sharedPreferences = JSONObject()
        for (name in SHARED_PREFERENCE_NAMES) {
            val all = context.getSharedPreferences(name, Context.MODE_PRIVATE).all
            if (all.isNotEmpty()) {
                sharedPreferences.put(name, SettingsBackupCodec.mapToJsonObject(all))
            }
        }
        root.put("sharedPreferences", sharedPreferences)
        root.toString(2)
    }

    /** Returns the number of store sections successfully applied. */
    suspend fun importSettingsJson(jsonText: String): Int = withContext(Dispatchers.IO) {
        val root = JSONObject(jsonText)
        val stores = root.optJSONObject("stores")
        val sharedPreferences = root.optJSONObject("sharedPreferences")
        if (stores == null && sharedPreferences == null) {
            throw IllegalArgumentException("Not a Mubi TV settings backup file")
        }
        val profileId = profileManager.activeProfileId.value
        var appliedSections = 0

        if (stores != null) {
            // profile_settings holds the profile registry itself, so it is
            // applied last, after everything else.
            val names = stores.keys().asSequence().toList()
                .sortedWith(compareBy({ it == PROFILE_STORE }, { it }))
            for (name in names) {
                val section = stores.optJSONObject(name) ?: continue
                val values = SettingsBackupCodec.jsonObjectToMap(section)
                if (values.isEmpty()) continue
                val applied = suspendCatching {
                    val delegate = delegateStores.firstOrNull { it.name == name }
                    if (delegate != null) {
                        delegate.restore(values)
                    } else {
                        val dataStore = factory.get(profileId, name)
                        val current = SettingsBackupCodec.preferencesToMap(dataStore.data.first())
                        dataStore.edit { prefs -> prefs.applyImportedSettings(values, current) }
                    }
                    true
                } ?: false
                if (applied) appliedSections++
            }
        }

        if (sharedPreferences != null) {
            for (name in sharedPreferences.keys()) {
                val section = sharedPreferences.optJSONObject(name) ?: continue
                val values = SettingsBackupCodec.jsonObjectToMap(section)
                if (values.isEmpty()) continue
                try {
                    applyToSharedPreferences(
                        context.getSharedPreferences(name, Context.MODE_PRIVATE),
                        values
                    )
                    appliedSections++
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Skip sections that fail to apply; the rest still import.
                }
            }
        }
        appliedSections
    }

    private fun applyToSharedPreferences(
        preferences: SharedPreferences,
        values: Map<String, Any?>
    ) {
        val current = preferences.all
        val editor = preferences.edit()
        for ((name, raw) in values) {
            if (raw == null) continue
            val converted = SettingsBackupCodec.convertValue(raw, current[name]) ?: continue
            when (converted) {
                is String -> editor.putString(name, converted)
                is Boolean -> editor.putBoolean(name, converted)
                is Int -> editor.putInt(name, converted)
                is Long -> editor.putLong(name, converted)
                is Float -> editor.putFloat(name, converted)
                is Double -> editor.putFloat(name, converted.toFloat())
                is Set<*> -> editor.putStringSet(
                    name,
                    converted.filterIsInstance<String>().toSet()
                )
                is List<*> -> editor.putStringSet(
                    name,
                    converted.mapNotNull { it?.toString() }.toSet()
                )
            }
        }
        editor.apply()
    }

    private suspend fun <T> suspendCatching(block: suspend () -> T): T? =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

    private companion object {
        const val APP_TAG = "MubiTV"
        const val BACKUP_VERSION = 1
        const val PROFILE_STORE = "profile_settings"

        /** Every profile-scoped DataStore feature routed through [ProfileDataStoreFactory]. */
        val FACTORY_FEATURES = setOf(
            "addon_preferences",
            "ambient_mode_settings",
            "animeskip_settings",
            "audio_delay_route_preference",
            "binge_group_cache",
            "collections",
            "debrid_settings",
            "discover_selection",
            "episode_shuffle",
            "experience_settings",
            "layout_settings",
            "library_preferences",
            "live_tv",
            "mdblist_playback",
            "mdblist_settings",
            "mdblist_sync",
            "player_settings",
            "playback_diagnostics",
            "plugin_settings",
            "search_history",
            "startup_sync_state",
            "stream_badge_settings",
            "stream_link_cache",
            "theme_settings",
            "tmdb_settings",
            "track_preference",
            "trailer_settings",
            "trakt_auth_store",
            "trakt_library",
            "trakt_settings",
            "watched_items_preferences",
            "watched_series_cache",
            "watch_progress_archive_preferences",
            "watch_progress_preferences",
            "watch_progress_recent_preferences",
            "watch_state_pending_mutations"
        )

        /** Every SharedPreferences file used by the app. */
        val SHARED_PREFERENCE_NAMES = setOf(
            "addon_manifest_cache",
            "app_locale",
            "cloud_library_playback_progress",
            "cloud_library_playback_sessions",
            "external_playback_pending",
            "image_performance",
            "member_access_snapshot",
            "member_catalogs",
            "nuvio_audio_sync",
            "nuvio_audio_sync_settings",
            "nuvio_simkl_auth",
            "nuvio_tv_autosync",
            "plugin_seed_flags",
            "server_configuration",
            "server_seed",
            "sidebar_avatars",
            "usenet_indexer_state",
            "usenet_performance",
            "usenet_source_stats",
            "usenet_sources",
            "usenet_startup_diagnostics",
            "usenet_unplayable_releases"
        )
    }
}
