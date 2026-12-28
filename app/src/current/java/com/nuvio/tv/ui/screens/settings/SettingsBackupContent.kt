package com.nuvio.tv.ui.screens.settings

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import com.nuvio.tv.R
import com.nuvio.tv.core.diagnostics.SessionRecorder
import com.nuvio.tv.ui.mobile.isMobileTestBuild
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

@Composable
fun SettingsBackupContent(
    initialFocusRequester: FocusRequester? = null,
    viewModel: SettingsBackupViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var pendingImportJson by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        if (result.resultCode != Activity.RESULT_OK || uri == null) {
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            busy = true
            status = null
            try {
                val json = viewModel.exportJson()
                withContext(Dispatchers.IO) {
                    val stream = context.contentResolver.openOutputStream(uri)
                        ?: throw IOException("Could not open destination")
                    stream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                }
                status = context.getString(R.string.settings_backup_exported)
            } catch (e: Exception) {
                status = context.getString(
                    R.string.settings_backup_failed,
                    e.message ?: e.javaClass.simpleName
                )
            }
            busy = false
        }
    }

    val reportExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        if (result.resultCode != Activity.RESULT_OK || uri == null) {
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            busy = true
            status = null
            try {
                val text = withContext(Dispatchers.IO) {
                    val exported = SessionRecorder.exportText()
                    if (exported.contains("[session] start")) {
                        exported
                    } else {
                        // No live session in memory (app restarted
                        // after a crash): fall back to the report the
                        // crash handler flushed to disk.
                        SessionRecorder.lastCrashReportFile(context)
                            ?.readText(Charsets.UTF_8)
                            ?: exported
                    }
                }
                withContext(Dispatchers.IO) {
                    val stream = context.contentResolver.openOutputStream(uri)
                        ?: throw IOException("Could not open destination")
                    stream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                }
                status = context.getString(R.string.session_report_exported)
            } catch (e: Exception) {
                status = context.getString(
                    R.string.settings_backup_failed,
                    e.message ?: e.javaClass.simpleName
                )
            }
            busy = false
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        if (result.resultCode != Activity.RESULT_OK || uri == null) {
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            busy = true
            status = null
            try {
                val text = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)
                        ?.bufferedReader(Charsets.UTF_8)
                        ?.use { it.readText() }
                        ?: throw IOException("Could not open file")
                }
                pendingImportJson = text
            } catch (e: Exception) {
                status = context.getString(
                    R.string.settings_backup_failed,
                    e.message ?: e.javaClass.simpleName
                )
            }
            busy = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(NuvioTheme.spacing.lg),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
    ) {
        Text(
            text = stringResource(R.string.settings_backup),
            style = MaterialTheme.typography.titleLarge
        )
        Text(
            text = stringResource(R.string.settings_backup_description),
            style = MaterialTheme.typography.bodyMedium
        )
        Button(
            onClick = {
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "application/json"
                    putExtra(Intent.EXTRA_TITLE, "mubitv-settings-backup.json")
                }
                exportLauncher.launch(intent)
            },
            enabled = !busy,
            modifier = if (initialFocusRequester != null) {
                Modifier.focusRequester(initialFocusRequester)
            } else {
                Modifier
            }
        ) {
            Text(stringResource(R.string.settings_backup_export))
        }
        if (isMobileTestBuild) {
            OutlinedButton(
                onClick = {
                    val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TITLE, "mubitv-session-report.txt")
                    }
                    reportExportLauncher.launch(intent)
                },
                enabled = !busy
            ) {
                Text(stringResource(R.string.session_report_export))
            }
        }
        OutlinedButton(
            onClick = {
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "application/json"
                    putExtra(
                        Intent.EXTRA_MIME_TYPES,
                        arrayOf("application/json", "text/plain", "text/*")
                    )
                }
                importLauncher.launch(intent)
            },
            enabled = !busy
        ) {
            Text(stringResource(R.string.settings_backup_import))
        }
        status?.let { message ->
            Text(message, style = MaterialTheme.typography.bodyMedium)
        }
    }

    pendingImportJson?.let { json ->
        AlertDialog(
            onDismissRequest = { pendingImportJson = null },
            title = { Text(stringResource(R.string.settings_backup_import_confirm_title)) },
            text = { Text(stringResource(R.string.settings_backup_import_confirm_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingImportJson = null
                        scope.launch {
                            busy = true
                            status = null
                            try {
                                val sections = viewModel.importJson(json)
                                status = context.getString(
                                    R.string.settings_backup_imported,
                                    sections
                                )
                            } catch (e: Exception) {
                                status = context.getString(
                                    R.string.settings_backup_failed,
                                    e.message ?: e.javaClass.simpleName
                                )
                            }
                            busy = false
                        }
                    }
                ) {
                    Text(stringResource(R.string.settings_backup_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingImportJson = null }) {
                    Text(stringResource(R.string.settings_backup_cancel))
                }
            }
        )
    }
}
