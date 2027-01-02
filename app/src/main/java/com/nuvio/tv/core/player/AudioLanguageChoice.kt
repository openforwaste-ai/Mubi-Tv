package com.nuvio.tv.core.player

import android.content.Context
import com.nuvio.tv.data.local.PlayerSettingsDataStore
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface AudioLanguageChoiceEntryPoint {
    fun playerSettingsDataStore(): PlayerSettingsDataStore
}

/**
 * Keeps the source list's Language filter as the audio language playback picks by.
 * [codes] are the filter's language codes; empty means All.
 */
internal fun rememberAudioLanguageChoice(context: Context, codes: Set<String>) {
    val labels = codes.mapNotNull { code ->
        if (code == "multi") AUTO_PLAY_AUDIO_MULTI_LABEL
        else AUTO_PLAY_AUDIO_LANGUAGE_CODES.entries.firstOrNull { it.value == code }?.key
    }
    // "Others" alone names no language.
    if (labels.isEmpty() && codes.isNotEmpty()) return
    val store = EntryPointAccessors
        .fromApplication(context.applicationContext, AudioLanguageChoiceEntryPoint::class.java)
        .playerSettingsDataStore()
    CoroutineScope(Dispatchers.IO).launch { store.setStreamAutoPlayAudioLanguages(labels) }
}
