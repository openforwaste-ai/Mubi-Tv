package com.nuvio.tv.data.local

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.BuildConfig
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
@OptIn(ExperimentalCoroutinesApi::class)
class AddonPreferences @Inject constructor(
    private val factory: ProfileDataStoreFactory,
    private val profileManager: ProfileManager
) {
    companion object {
        private const val FEATURE = "addon_preferences"
    }

    private fun effectiveProfileId(): Int {
        val active = profileManager.activeProfile
        return if (active != null && active.usesPrimaryAddons) 1 else profileManager.activeProfileId.value
    }

    private fun store(profileId: Int = effectiveProfileId()) =
        factory.get(profileId, FEATURE)

    private val effectiveProfileIdFlow: Flow<Int> = combine(
        profileManager.activeProfileId,
        profileManager.profiles
    ) { activeProfileId, profiles ->
        val activeProfile = profiles.firstOrNull { it.id == activeProfileId }
        if (activeProfile?.usesPrimaryAddons == true) 1 else activeProfileId
    }.distinctUntilChanged()

    private val gson = Gson()
    private val orderedUrlsKey = stringPreferencesKey("installed_addon_urls_ordered")
    private val legacyUrlsKey = stringSetPreferencesKey("installed_addon_urls")
    private val userSetNamesKey = stringPreferencesKey("addon_user_set_names")
    private val addonEnabledStatesKey = stringPreferencesKey("installed_addon_enabled_states")
    private val customStreamRemovedKey = booleanPreferencesKey("custom_stream_addons_removed_v1")
    private val penguPlaySeededKey = booleanPreferencesKey("penguplay_addon_seeded_v1")
    private val penguPlayRemovedKey = booleanPreferencesKey("penguplay_addon_removed_v1")
    private val mobileTestFastSeededKey = booleanPreferencesKey("mobiletest_fast_addons_seeded_v1")
    private val mobileTestFastRemovedKey = stringPreferencesKey("mobiletest_fast_addons_removed_v1")
    private val manifestSuffix = "/manifest.json"

    private fun canonicalizeUrl(url: String): String {
        val trimmed = url.trim().trimEnd('/')
        val queryStart = trimmed.indexOf('?')
        val path = if (queryStart >= 0) trimmed.substring(0, queryStart) else trimmed
        val query = if (queryStart >= 0) trimmed.substring(queryStart) else ""
        val cleanPath = if (path.endsWith(manifestSuffix, ignoreCase = true)) {
            path.dropLast(manifestSuffix.length).trimEnd('/')
        } else {
            path.trimEnd('/')
        }
        return cleanPath + query
    }

    val installedAddonUrls: Flow<List<String>> = effectiveProfileIdFlow.flatMapLatest { pid ->
        factory.get(pid, FEATURE).data.map { preferences ->
            val json = preferences[orderedUrlsKey]
            if (json != null) {
                parseUrlList(json)
            } else {
                val legacySet = preferences[legacyUrlsKey] ?: getDefaultAddons()
                legacySet.toList()
            }
        }
    }

    val addonEnabledStates: Flow<Map<String, Boolean>> = effectiveProfileIdFlow.flatMapLatest { pid ->
        factory.get(pid, FEATURE).data.map { preferences ->
            preferences[addonEnabledStatesKey]
                ?.let(::parseEnabledStateMap)
                .orEmpty()
        }
    }

    suspend fun ensureMigrated() {
        val ds = store()
        val prefs = ds.data.first()
        if (prefs[orderedUrlsKey] == null) {
            val legacySet = prefs[legacyUrlsKey] ?: getDefaultAddons()
            ds.edit { preferences ->
                preferences[orderedUrlsKey] = gson.toJson(legacySet.toList())
                preferences.remove(legacyUrlsKey)
            }
        }
    }

    /**
     * One-time removal of the custom MovieBox/NetMirror stream addons
     * that earlier builds seeded into installs (see [removedCustomStreamAddonUrls]).
     * Runs once per profile store; anyone who installs them again by URL
     * afterwards keeps them.
     */
    suspend fun removeCustomStreamAddonsIfNeeded() {
        val ds = store()
        if (ds.data.first()[customStreamRemovedKey] == true) return
        ds.edit { preferences ->
            val current = getCurrentList(preferences).toMutableList()
            val states = getCurrentEnabledStates(preferences).toMutableMap()
            var changed = false
            for (url in removedCustomStreamAddonUrls) {
                val normalizedUrl = canonicalizeUrl(url)
                val index = current.indexOfFirst {
                    canonicalizeUrl(it).equals(normalizedUrl, ignoreCase = true)
                }
                if (index != -1) {
                    current.removeAt(index)
                    changed = true
                }
                if (states.remove(normalizedUrl) != null) changed = true
            }
            if (changed) {
                preferences[orderedUrlsKey] = gson.toJson(current)
                preferences[addonEnabledStatesKey] = gson.toJson(states)
                preferences.remove(legacyUrlsKey)
            }
            preferences[customStreamRemovedKey] = true
        }
    }

    private val penguPlayAddonUrl =
        "https://pengu.uk/%7B%22auth_token%22%3A%22pW7UZaJ6PP6eliHwKdTR4SsiRmN-yHdmM_B5gGl0vGY%22%7D/manifest.json"

    /**
     * One-time seeding of the PenguPlay addon (stable stream URLs, which
     * also lets the disk cache hit across sessions). Runs once per
     * profile store; removing the addon afterwards is respected.
     */
    suspend fun seedPenguPlayAddonIfNeeded() {
        val ds = store()
        val snapshot = ds.data.first()
        // An explicit in-app removal is respected forever; anything else
        // (fresh install, a profile that never seeded, a legacy-list
        // cleanup that dropped the URL) self-heals by re-adding it.
        if (snapshot[penguPlayRemovedKey] == true) return
        val normalizedUrl = canonicalizeUrl(penguPlayAddonUrl)
        val alreadyPresent = getCurrentList(snapshot)
            .any { canonicalizeUrl(it).equals(normalizedUrl, ignoreCase = true) }
        if (alreadyPresent && snapshot[penguPlaySeededKey] == true) return
        ds.edit { preferences ->
            val current = getCurrentList(preferences)
            if (current.none { canonicalizeUrl(it).equals(normalizedUrl, ignoreCase = true) }) {
                preferences[orderedUrlsKey] = gson.toJson(current + normalizedUrl)
                val states = getCurrentEnabledStates(preferences).toMutableMap()
                states[normalizedUrl] = true
                preferences[addonEnabledStatesKey] = gson.toJson(states)
            }
            preferences.remove(legacyUrlsKey)
            preferences[penguPlaySeededKey] = true
        }
    }

    /**
     * Fast torrent-source addons seeded in every variant except
     * Play Store (see seedMobileTestFastAddonsIfNeeded). They were
     * originally mobiletest-only; since the fast-streaming stack was
     * restored to the other variants they seed there too (the
     * Play Store flavor ships with plugins disabled).
     * Torrentio, the ElfHosted Comet and the Midnight MediaFusion all serve streams from their
     * root manifest without any per-user configuration. For
     * MediaFusion the Midnight public instance is seeded instead
     * of ElfHosted's: ElfHosted's root manifest returns no streams
     * (its public instance also has P2P off), while Midnight's
     * root manifest serves P2P streams (Zilean/DMM) with no config.
     * AIOStreams is seeded from a generated personal config on
     * Viren070's public instance (its root manifest declares no
     * resources; the generated direct manifest serves streams).
     */
    private val mobileTestFastAddonUrls = listOf(
        "https://torrentio.strem.fun",
        "https://comet.elfhosted.com",
        "https://mediafusionfortheweebs.midnightignite.me",
        "https://aiostreams.viren070.me/stremio/b57f236c-f3ac-4ecd-97f7-7f86b877d534/eyJpIjoiejY3c0ljbXl6dFUzWG1xOG4wWHpBUT09IiwiZSI6IlUzdWlMVWthNmliYzE0dHpkYkxvR1RYcTc3ZjAzbXNwd1NiUWthQ0MxN1E9IiwidCI6ImEifQ/manifest.json"
    )

    /**
     * One-time seeding of the fast torrent addons (all variants
     * except Play Store). Runs once per profile store; an explicit
     * in-app removal
     * is respected forever (see [removeAddon]). Seeded addons go to
     * the front of the list so the fastest sources are
     * queried/presented first.
     */
    suspend fun seedMobileTestFastAddonsIfNeeded() {
        if (BuildConfig.FLAVOR == "playstore") return
        val ds = store()
        val snapshot = ds.data.first()
        val removedUrls = parseUrlList(snapshot[mobileTestFastRemovedKey] ?: "[]")
            .map(::canonicalizeUrl)
        val wantedUrls = mobileTestFastAddonUrls
            .map(::canonicalizeUrl)
            .filter { wanted -> removedUrls.none { it.equals(wanted, ignoreCase = true) } }
        val current = getCurrentList(snapshot)
        val missingUrls = wantedUrls.filter { wanted ->
            current.none { canonicalizeUrl(it).equals(wanted, ignoreCase = true) }
        }
        if (missingUrls.isEmpty() && snapshot[mobileTestFastSeededKey] == true) return
        ds.edit { preferences ->
            val editCurrent = getCurrentList(preferences)
            val stillMissing = wantedUrls.filter { wanted ->
                editCurrent.none { canonicalizeUrl(it).equals(wanted, ignoreCase = true) }
            }
            if (stillMissing.isNotEmpty()) {
                val kept = editCurrent.filter { existing ->
                    stillMissing.none { canonicalizeUrl(existing).equals(it, ignoreCase = true) }
                }
                preferences[orderedUrlsKey] = gson.toJson(stillMissing + kept)
                val states = getCurrentEnabledStates(preferences).toMutableMap()
                stillMissing.forEach { states[it] = true }
                preferences[addonEnabledStatesKey] = gson.toJson(states)
            }
            preferences.remove(legacyUrlsKey)
            preferences[mobileTestFastSeededKey] = true
        }
    }

    suspend fun addAddon(url: String): Boolean {
           val active = profileManager.activeProfile
           if (active != null && !active.isPrimary && active.usesPrimaryAddons) return false
        var changed = false
        store().edit { preferences ->
            val current = getCurrentList(preferences)
            val normalizedUrl = canonicalizeUrl(url)
            if (current.any { canonicalizeUrl(it).equals(normalizedUrl, ignoreCase = true) }) return@edit
            preferences[orderedUrlsKey] = gson.toJson(current + normalizedUrl)
            val states = getCurrentEnabledStates(preferences).toMutableMap()
            states[normalizedUrl] = true
            preferences[addonEnabledStatesKey] = gson.toJson(states)
            if (normalizedUrl.equals(canonicalizeUrl(penguPlayAddonUrl), ignoreCase = true)) {
                preferences.remove(penguPlayRemovedKey)
            }
            if (mobileTestFastAddonUrls.map(::canonicalizeUrl)
                    .any { it.equals(normalizedUrl, ignoreCase = true) }
            ) {
                val removed = parseUrlList(preferences[mobileTestFastRemovedKey] ?: "[]")
                    .map(::canonicalizeUrl)
                    .filter { !it.equals(normalizedUrl, ignoreCase = true) }
                preferences[mobileTestFastRemovedKey] = gson.toJson(removed)
            }
            changed = true
        }
        return changed
    }

    suspend fun removeAddon(url: String): Boolean {
           val active = profileManager.activeProfile
           if (active != null && !active.isPrimary && active.usesPrimaryAddons) return false
        var changed = false
        store().edit { preferences ->
            val current = getCurrentList(preferences).toMutableList()
            val normalizedUrl = canonicalizeUrl(url)

            val indexToRemove = current.indexOfFirst {
                canonicalizeUrl(it).equals(normalizedUrl, ignoreCase = true)
            }
            if (indexToRemove != -1) {
                current.removeAt(indexToRemove)
            }
            if (indexToRemove == -1) return@edit
            preferences[orderedUrlsKey] = gson.toJson(current)
            val states = getCurrentEnabledStates(preferences).toMutableMap()
            states.remove(normalizedUrl)
            preferences[addonEnabledStatesKey] = gson.toJson(states)
            if (normalizedUrl.equals(canonicalizeUrl(penguPlayAddonUrl), ignoreCase = true)) {
                preferences[penguPlayRemovedKey] = true
            }
            if (mobileTestFastAddonUrls.map(::canonicalizeUrl)
                    .any { it.equals(normalizedUrl, ignoreCase = true) }
            ) {
                val removed = parseUrlList(preferences[mobileTestFastRemovedKey] ?: "[]")
                    .map(::canonicalizeUrl)
                    .toMutableList()
                if (removed.none { it.equals(normalizedUrl, ignoreCase = true) }) {
                    removed += normalizedUrl
                }
                preferences[mobileTestFastRemovedKey] = gson.toJson(removed)
            }
            changed = true
        }
        return changed
    }

    suspend fun setAddonOrder(urls: List<String>): Boolean {
            val active = profileManager.activeProfile
            if (active != null && !active.isPrimary && active.usesPrimaryAddons) return false
        var changed = false
        store().edit { preferences ->
            val orderedUrls = urls.map(::canonicalizeUrl)
            val currentUrls = getCurrentList(preferences).map(::canonicalizeUrl)
            if (orderedUrls == currentUrls) return@edit
            preferences[orderedUrlsKey] = gson.toJson(orderedUrls)
            val currentStates = getCurrentEnabledStates(preferences)
            preferences[addonEnabledStatesKey] = gson.toJson(
                orderedUrls.associateWith { url -> currentStates[url] ?: true }
            )
            changed = true
        }
        return changed
    }

    suspend fun setAddonEnabled(url: String, enabled: Boolean): Boolean {
        val active = profileManager.activeProfile
        if (active != null && !active.isPrimary && active.usesPrimaryAddons) return false
        var changed = false
        store().edit { preferences ->
            val states = getCurrentEnabledStates(preferences).toMutableMap()
            val normalizedUrl = canonicalizeUrl(url)
            if ((states[normalizedUrl] ?: true) == enabled) return@edit
            states[normalizedUrl] = enabled
            preferences[addonEnabledStatesKey] = gson.toJson(states)
            changed = true
        }
        return changed
    }

    suspend fun setAddonEnabledStates(states: Map<String, Boolean>) {
        val active = profileManager.activeProfile
        if (active != null && !active.isPrimary && active.usesPrimaryAddons) return
        store().edit { preferences ->
            preferences[addonEnabledStatesKey] = gson.toJson(
                states.mapKeys { (url, _) -> canonicalizeUrl(url) }
            )
        }
    }

    private fun getCurrentList(preferences: Preferences): List<String> {
        val json = preferences[orderedUrlsKey]
        return if (json != null) {
            parseUrlList(json)
        } else {
            val legacySet = preferences[legacyUrlsKey] ?: getDefaultAddons()
            legacySet.toList()
        }
    }

    private fun parseUrlList(json: String): List<String> {
        return try {
            val type = object : TypeToken<List<String>>() {}.type
            gson.fromJson(json, type) ?: getDefaultAddons().toList()
        } catch (e: Exception) {
            getDefaultAddons().toList()
        }
    }

    val userSetNames: Flow<Map<String, String>> = effectiveProfileIdFlow.flatMapLatest { pid ->
        factory.get(pid, FEATURE).data.map { preferences ->
            val json = preferences[userSetNamesKey]
            if (json != null) parseNameMap(json) else emptyMap()
        }
    }

    suspend fun setUserSetNames(names: Map<String, String>) {
        store().edit { preferences ->
            preferences[userSetNamesKey] = gson.toJson(
                names.mapKeys { (url, _) -> canonicalizeUrl(url) }
            )
        }
    }

    private fun parseNameMap(json: String): Map<String, String> {
        return try {
            val type = object : TypeToken<Map<String, String>>() {}.type
            val parsed: Map<String, String> = gson.fromJson(json, type) ?: emptyMap()
            parsed.mapKeys { (url, _) -> canonicalizeUrl(url) }
        } catch (e: Exception) {
            emptyMap()
        }
    }

    private fun getCurrentEnabledStates(preferences: Preferences): Map<String, Boolean> {
        val json = preferences[addonEnabledStatesKey] ?: return emptyMap()
        return parseEnabledStateMap(json)
    }

    private fun parseEnabledStateMap(json: String): Map<String, Boolean> {
        return try {
            val type = object : TypeToken<Map<String, Boolean>>() {}.type
            val parsed: Map<String, Boolean> = gson.fromJson(json, type) ?: emptyMap()
            parsed.mapKeys { (url, _) -> canonicalizeUrl(url) }
        } catch (e: Exception) {
            emptyMap()
        }
    }

    /**
     * Custom stream-only addons (see addons/ in repo) that earlier builds
     * seeded/preinstalled. No longer bundled: fresh installs never get
     * them, and [removeCustomStreamAddonsIfNeeded] strips them from
     * existing installs.
     */
    private val removedCustomStreamAddonUrls = listOf(
        "https://nuvio-moviebox-mqxq.onrender.com",
        "https://nuvio-netmirror.onrender.com"
    )

    private fun getDefaultAddons(): Set<String> = setOf(
        "https://v3-cinemeta.strem.io",
        "https://opensubtitles-v3.strem.io"
    )
}
