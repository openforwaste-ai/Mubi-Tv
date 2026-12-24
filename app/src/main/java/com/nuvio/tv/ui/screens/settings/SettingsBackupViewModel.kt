package com.nuvio.tv.ui.screens.settings

import androidx.lifecycle.ViewModel
import com.nuvio.tv.data.local.SettingsBackupManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class SettingsBackupViewModel @Inject constructor(
    private val backupManager: SettingsBackupManager
) : ViewModel() {

    suspend fun exportJson(): String = backupManager.exportSettingsJson()

    /** Returns the number of store sections successfully applied. */
    suspend fun importJson(jsonText: String): Int = backupManager.importSettingsJson(jsonText)
}
