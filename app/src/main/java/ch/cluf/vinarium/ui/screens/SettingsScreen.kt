// Status strings resolved from the current context inside coroutine callbacks.
@file:Suppress("LocalContextGetResourceValueCall")

package ch.cluf.vinarium.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import ch.cluf.vinarium.AppContainer
import ch.cluf.vinarium.BuildConfig
import ch.cluf.vinarium.R
import ch.cluf.vinarium.core.Support
import ch.cluf.vinarium.data.backup.BackupCounts
import ch.cluf.vinarium.data.backup.BackupErrorReason
import ch.cluf.vinarium.data.backup.BackupException
import ch.cluf.vinarium.data.backup.BackupNaming
import ch.cluf.vinarium.data.backup.StagedBackup
import ch.cluf.vinarium.data.export.CellarCsvNaming
import ch.cluf.vinarium.data.pdf.InventoryPdfExporter
import ch.cluf.vinarium.data.sync.CompleteLinkMode
import ch.cluf.vinarium.data.sync.ConnectionTest
import ch.cluf.vinarium.data.sync.LoginCredentials
import ch.cluf.vinarium.data.sync.SyncResult
import ch.cluf.vinarium.data.sync.SyncScheduler
import ch.cluf.vinarium.settings.AppLanguage
import ch.cluf.vinarium.settings.AppLocale
import ch.cluf.vinarium.settings.ThemeMode
import ch.cluf.vinarium.ui.AppNav
import ch.cluf.vinarium.ui.components.ConfirmDialog
import ch.cluf.vinarium.ui.components.DangerButton
import ch.cluf.vinarium.ui.components.DetailLine
import ch.cluf.vinarium.ui.components.FormField
import ch.cluf.vinarium.ui.components.OutlinedAccentButton
import ch.cluf.vinarium.ui.format.Formatters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

private enum class LinkDecisionMode {
    PULL_EMPTY_LOCAL,
    PUSH_LOCAL,
    REPLACE_LOCAL,
}

private data class PendingDecision(
    val serverEmpty: Boolean,
    val mode: LinkDecisionMode,
)

private data class PendingRestore(
    val staged: StagedBackup,
    val current: BackupCounts,
)

@Composable
fun SettingsScreen(container: AppContainer, nav: AppNav) {
    val repository = container.repository
    val prefs = container.prefs
    val sync = container.syncEngine
    val backupService = container.backupService
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pdfExporter = remember(context) { InventoryPdfExporter(context) }

    var linked by remember { mutableStateOf(prefs.linked) }
    var savedUrl by remember { mutableStateOf(prefs.nextcloudUrl.orEmpty()) }
    var savedLogin by remember { mutableStateOf(prefs.login.orEmpty()) }
    var lastSyncAt by remember { mutableStateOf(prefs.lastSyncAt) }
    var language by remember { mutableStateOf(AppLocale.currentLanguage(context)) }
    var languageDialogOpen by remember { mutableStateOf(false) }
    var themeMode by remember { mutableStateOf(container.themeMode) }
    var themeDialogOpen by remember { mutableStateOf(false) }

    var url by remember { mutableStateOf(prefs.nextcloudUrl.orEmpty()) }
    var login by remember { mutableStateOf(prefs.login.orEmpty()) }
    var password by remember { mutableStateOf(prefs.appPassword.orEmpty()) }

    var busy by remember { mutableStateOf(false) }
    var busyLabel by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var testResult by remember { mutableStateOf<ConnectionTest?>(null) }
    var linkResult by remember { mutableStateOf<SyncResult?>(null) }
    var syncResult by remember { mutableStateOf<SyncResult?>(null) }
    var loginFlowWaiting by remember { mutableStateOf(false) }
    var pollJob by remember { mutableStateOf<Job?>(null) }
    var pendingDecision by remember { mutableStateOf<PendingDecision?>(null) }
    var confirmDisconnect by remember { mutableStateOf(false) }
    var pdfExporting by remember { mutableStateOf(false) }
    var csvExporting by remember { mutableStateOf(false) }
    var csvAllCellars by remember { mutableStateOf(false) }
    var backupBusy by remember { mutableStateOf(false) }
    var backupBusyLabel by remember { mutableStateOf<String?>(null) }
    var pendingRestore by remember { mutableStateOf<PendingRestore?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            pollJob?.cancel()
        }
    }

    suspend fun proceedWithCredentials(creds: LoginCredentials) {
        withContext(Dispatchers.IO) {
            prefs.nextcloudUrl = creds.serverUrl
            prefs.login = creds.loginName
            prefs.appPassword = creds.appPassword
        }
        url = prefs.nextcloudUrl.orEmpty()
        login = prefs.login.orEmpty()
        password = prefs.appPassword.orEmpty()
        savedUrl = url
        savedLogin = login
        errorMessage = null
        busy = true
        busyLabel = context.getString(R.string.settings_probing)
        try {
            val serverEmpty = withContext(Dispatchers.IO) { sync.probeServerEmpty() }
            val localData = withContext(Dispatchers.IO) { repository.hasLocalData() }
            pendingDecision = when {
                !localData -> PendingDecision(serverEmpty, LinkDecisionMode.PULL_EMPTY_LOCAL)
                serverEmpty -> PendingDecision(true, LinkDecisionMode.PUSH_LOCAL)
                else -> PendingDecision(false, LinkDecisionMode.REPLACE_LOCAL)
            }
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            errorMessage = t.message ?: context.getString(R.string.error_generic)
        } finally {
            busy = false
            busyLabel = null
        }
    }

    fun startCompleteLink(mode: CompleteLinkMode) {
        if (busy) return
        busy = true
        busyLabel = context.getString(R.string.settings_linking)
        errorMessage = null
        testResult = null
        linkResult = null
        pendingDecision = null
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) { sync.completeLink(mode) }
                linkResult = result
                if (result.ok) {
                    withContext(Dispatchers.IO) { prefs.linked = true }
                    SyncScheduler.schedulePeriodic(context)
                    linked = true
                    savedUrl = prefs.nextcloudUrl.orEmpty()
                    savedLogin = prefs.login.orEmpty()
                    lastSyncAt = prefs.lastSyncAt
                    url = savedUrl
                    login = savedLogin
                } else {
                    errorMessage = result.message ?: context.getString(R.string.settings_result_failed)
                }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                errorMessage = t.message ?: context.getString(R.string.error_generic)
            } finally {
                busy = false
                busyLabel = null
            }
        }
    }

    fun testConnection() {
        if (busy) return
        val cleanUrl = url.trim().trimEnd('/')
        val cleanLogin = login.trim()
        if (cleanUrl.isEmpty() || cleanLogin.isEmpty() || password.isEmpty()) {
            errorMessage = context.getString(R.string.settings_credentials_required)
            return
        }
        if (!cleanUrl.startsWith("https://", ignoreCase = true)) {
            errorMessage = context.getString(R.string.settings_url_invalid)
            return
        }
        errorMessage = null
        testResult = null
        busy = true
        busyLabel = context.getString(R.string.settings_testing)
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    sync.testConnection(cleanUrl, cleanLogin, password)
                }
                testResult = result
                if (result.ok) {
                    busy = false
                    busyLabel = null
                    proceedWithCredentials(LoginCredentials(cleanUrl, cleanLogin, password))
                } else {
                    errorMessage = context.getString(
                        R.string.settings_test_failed,
                        result.message ?: context.getString(R.string.error_generic),
                    )
                }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                errorMessage = t.message ?: context.getString(R.string.error_generic)
            } finally {
                busy = false
                busyLabel = null
            }
        }
    }

    fun startLoginFlow() {
        if (busy) return
        val cleanUrl = url.trim().trimEnd('/')
        if (cleanUrl.isEmpty()) {
            errorMessage = context.getString(R.string.settings_credentials_required)
            return
        }
        if (!cleanUrl.startsWith("https://", ignoreCase = true)) {
            errorMessage = context.getString(R.string.settings_url_invalid)
            return
        }
        errorMessage = null
        testResult = null
        linkResult = null
        busy = true
        busyLabel = context.getString(R.string.settings_login_flow_starting)
        scope.launch {
            try {
                val session = withContext(Dispatchers.IO) { sync.startLoginFlow(cleanUrl) }
                busy = false
                busyLabel = null
                url = cleanUrl
                try {
                    val loginUri = Uri.parse(session.loginUrl)
                    if (!loginUri.scheme.equals("https", ignoreCase = true) || loginUri.host.isNullOrBlank()) {
                        throw IllegalArgumentException("Login URL must be https")
                    }
                    context.startActivity(Intent(Intent.ACTION_VIEW, loginUri))
                } catch (_: Throwable) {
                    errorMessage = context.getString(R.string.settings_browser_error)
                    return@launch
                }
                loginFlowWaiting = true
                pollJob?.cancel()
                pollJob = scope.launch {
                    var errors = 0
                    while (isActive) {
                        delay(2000)
                        try {
                            val creds = withContext(Dispatchers.IO) { sync.pollLoginFlow(session) }
                            loginFlowWaiting = false
                            proceedWithCredentials(creds)
                            break
                        } catch (c: CancellationException) {
                            throw c
                        } catch (e: UnsupportedOperationException) {
                            loginFlowWaiting = false
                            errorMessage = e.message ?: context.getString(R.string.error_generic)
                            break
                        } catch (_: Throwable) {
                            errors++
                            if (errors >= 60) {
                                loginFlowWaiting = false
                                errorMessage = context.getString(R.string.settings_login_flow_timeout)
                                break
                            }
                        }
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                errorMessage = t.message ?: context.getString(R.string.error_generic)
            } finally {
                busy = false
                busyLabel = null
            }
        }
    }

    fun cancelLoginFlow() {
        pollJob?.cancel()
        pollJob = null
        loginFlowWaiting = false
        nav.showMessage(context.getString(R.string.settings_login_flow_cancelled))
    }

    fun syncNow() {
        if (busy) return
        busy = true
        busyLabel = context.getString(R.string.settings_syncing)
        errorMessage = null
        syncResult = null
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) { sync.syncNow() }
                syncResult = result
                lastSyncAt = withContext(Dispatchers.IO) { prefs.lastSyncAt }
                if (result.ok) {
                    nav.showMessage(result.message ?: context.getString(R.string.settings_result_ok))
                } else {
                    errorMessage = result.message ?: context.getString(R.string.settings_result_failed)
                }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                errorMessage = t.message ?: context.getString(R.string.error_generic)
            } finally {
                busy = false
                busyLabel = null
            }
        }
    }

    fun exportInventoryPdf() {
        if (pdfExporting) return
        pdfExporting = true
        scope.launch {
            try {
                val report = withContext(Dispatchers.IO) { repository.inventoryReport() }
                if (report.isEmpty) {
                    nav.showMessage(context.getString(R.string.pdf_empty_message))
                    return@launch
                }
                val file = withContext(Dispatchers.IO) { pdfExporter.export(report) }
                context.startActivity(pdfExporter.shareIntent(file))
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                nav.showMessage(t.message ?: context.getString(R.string.error_generic))
            } finally {
                pdfExporting = false
            }
        }
    }

    fun copyBackupTo(uri: Uri) {
        if (backupBusy) return
        backupBusy = true
        backupBusyLabel = context.getString(R.string.backup_exporting)
        scope.launch {
            var tempFile: File? = null
            try {
                val export = withContext(Dispatchers.IO) {
                    backupService.createExportArchive().also { tempFile = it.file }
                }
                val size = withContext(Dispatchers.IO) {
                    val output = context.contentResolver.openOutputStream(uri, "w")
                        ?: throw IOException("Cannot open backup destination")
                    output.use { out ->
                        export.file.inputStream().use { input -> input.copyTo(out) }
                    }
                    export.file.length()
                }
                val counts = export.manifest.counts
                nav.showMessage(
                    context.getString(
                        R.string.backup_export_success,
                        counts.bottles,
                        counts.wines,
                        counts.photos,
                        Formatter.formatShortFileSize(context, size),
                    ),
                )
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                deletePartialDocument(context, uri)
                nav.showMessage(backupErrorMessage(context, t))
            } finally {
                val file = tempFile
                if (file != null) {
                    withContext(NonCancellable + Dispatchers.IO) { file.delete() }
                }
                backupBusy = false
                backupBusyLabel = null
            }
        }
    }

    fun writeCsvTo(uri: Uri, allCellars: Boolean) {
        if (csvExporting) return
        csvExporting = true
        scope.launch {
            var started = false
            try {
                val document = withContext(Dispatchers.IO) {
                    repository.exportCsv(activeCellarOnly = !allCellars)
                }
                withContext(Dispatchers.IO) {
                    val output = context.contentResolver.openOutputStream(uri, "w")
                        ?: throw IOException("Cannot open CSV destination")
                    started = true
                    output.use { out ->
                        out.write(document.content.toByteArray(Charsets.UTF_8))
                    }
                }
                nav.showMessage(
                    context.getString(R.string.csv_export_success, document.rowCount),
                )
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                if (started) deletePartialDocument(context, uri)
                nav.showMessage(t.message ?: context.getString(R.string.error_generic))
            } finally {
                csvExporting = false
            }
        }
    }

    fun stageRestoreFrom(uri: Uri) {
        if (backupBusy) return
        if (prefs.linked) {
            nav.showMessage(context.getString(R.string.backup_error_linked))
            return
        }
        backupBusy = true
        backupBusyLabel = context.getString(R.string.backup_importing)
        scope.launch {
            try {
                val staged = withContext(Dispatchers.IO) {
                    val input = context.contentResolver.openInputStream(uri)
                        ?: throw IOException("Cannot open backup file")
                    input.use { backupService.readForRestore(it) }
                }
                val current = withContext(Dispatchers.IO) { backupService.currentCounts() }
                pendingRestore = PendingRestore(staged, current)
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                nav.showMessage(backupErrorMessage(context, t))
            } finally {
                backupBusy = false
                backupBusyLabel = null
            }
        }
    }

    val createBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        if (uri != null) copyBackupTo(uri)
    }
    val createCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        if (uri != null) writeCsvTo(uri, csvAllCellars)
    }
    val openBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) stageRestoreFrom(uri)
    }

    fun startExportBackup() {
        if (backupBusy) return
        createBackupLauncher.launch(BackupNaming.fileName())
    }

    fun startExportCsv(allCellars: Boolean) {
        if (csvExporting) return
        csvAllCellars = allCellars
        createCsvLauncher.launch(CellarCsvNaming.fileName(allCellars))
    }

    fun startRestoreBackup() {
        if (backupBusy) return
        if (prefs.linked) {
            nav.showMessage(context.getString(R.string.backup_error_linked))
            return
        }
        openBackupLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
    }

    fun cancelRestore() {
        val pending = pendingRestore ?: return
        pendingRestore = null
        scope.launch {
            withContext(Dispatchers.IO) { backupService.discardStaged(pending.staged) }
        }
    }

    fun confirmRestore() {
        val pending = pendingRestore ?: return
        pendingRestore = null
        if (backupBusy) {
            pendingRestore = pending
            return
        }
        if (prefs.linked) {
            nav.showMessage(context.getString(R.string.backup_error_linked))
            scope.launch { withContext(Dispatchers.IO) { backupService.discardStaged(pending.staged) } }
            return
        }
        backupBusy = true
        backupBusyLabel = context.getString(R.string.backup_restoring)
        scope.launch {
            try {
                val manifest = withContext(Dispatchers.IO) { backupService.restore(pending.staged) }
                val counts = manifest.counts
                nav.showMessage(
                    context.getString(R.string.backup_restore_success, counts.bottles, counts.wines),
                )
                container.notifyDataReplaced()
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                nav.showMessage(backupErrorMessage(context, t))
            } finally {
                backupBusy = false
                backupBusyLabel = null
            }
        }
    }

    fun openSupportLink() {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Support.SUPPORT_URL)))
        } catch (_: Throwable) {
            nav.showMessage(context.getString(R.string.settings_browser_error))
        }
    }

    fun disconnect() {
        if (busy) return
        busy = true
        busyLabel = context.getString(R.string.settings_disconnecting)
        errorMessage = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) { sync.disconnect() }
            } catch (c: CancellationException) {
                throw c
            } catch (_: Throwable) {
                // Unlink locally even if the engine reports an error.
            } finally {
                withContext(Dispatchers.IO) { prefs.clearLink() }
                SyncScheduler.cancel(context)
                linked = false
                savedUrl = ""
                savedLogin = ""
                lastSyncAt = null
                url = ""
                login = ""
                password = ""
                testResult = null
                linkResult = null
                syncResult = null
                pendingDecision = null
                busy = false
                busyLabel = null
            }
            nav.showMessage(context.getString(R.string.settings_disconnected))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.settings_title),
            style = MaterialTheme.typography.headlineSmall,
        )

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_nextcloud_section),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = stringResource(R.string.settings_nextcloud_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (busy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    busyLabel?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                val currentTest = testResult
                if (currentTest != null && currentTest.ok) {
                    TestResultView(currentTest)
                }

                if (!linked) {
                    if (loginFlowWaiting) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = stringResource(R.string.settings_login_flow_waiting),
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                TextButton(onClick = { cancelLoginFlow() }) {
                                    Text(stringResource(R.string.action_cancel))
                                }
                            }
                        }
                    } else {
                        FormField(
                            value = url,
                            onValueChange = { url = it },
                            label = stringResource(R.string.settings_url),
                            placeholder = "https://",
                            enabled = !busy,
                            keyboardType = KeyboardType.Uri,
                        )
                        FormField(
                            value = login,
                            onValueChange = { login = it },
                            label = stringResource(R.string.settings_login),
                            enabled = !busy,
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text(stringResource(R.string.settings_app_password)) },
                            singleLine = true,
                            enabled = !busy,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            onClick = { testConnection() },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.settings_test_connection))
                        }
                        OutlinedAccentButton(
                            text = stringResource(R.string.settings_login_flow),
                            onClick = { startLoginFlow() },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !busy,
                        )
                    }
                } else {
                    DetailLine(
                        label = stringResource(R.string.settings_connected_server),
                        value = savedUrl,
                    )
                    DetailLine(
                        label = stringResource(R.string.settings_connected_login),
                        value = savedLogin,
                    )
                    DetailLine(
                        label = stringResource(R.string.settings_last_sync),
                        value = lastSyncAt?.let { Formatters.formatDateTime(it) }
                            ?: stringResource(R.string.settings_never),
                    )
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_linked_notice),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                    Button(
                        onClick = { syncNow() },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.settings_sync_now))
                    }
                    DangerButton(
                        text = stringResource(R.string.settings_disconnect),
                        onClick = { confirmDisconnect = true },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy,
                    )
                    linkResult?.let { result ->
                        SyncResultCard(
                            title = stringResource(R.string.settings_link_result_title),
                            result = result,
                        )
                    }
                    syncResult?.let { result ->
                        SyncResultCard(
                            title = stringResource(R.string.settings_sync_result_title),
                            result = result,
                        )
                    }
                }

                val error = errorMessage
                if (error != null) {
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_appearance_section),
                    style = MaterialTheme.typography.titleMedium,
                )
                AppearanceSettingRow(
                    label = stringResource(R.string.settings_language),
                    value = stringResource(language.labelRes),
                    onClick = { languageDialogOpen = true },
                )
                AppearanceSettingRow(
                    label = stringResource(R.string.settings_theme),
                    value = stringResource(themeModeLabelRes(themeMode)),
                    onClick = { themeDialogOpen = true },
                )
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_export_section),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = stringResource(R.string.settings_export_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedAccentButton(
                    text = stringResource(
                        if (pdfExporting) R.string.settings_exporting
                        else R.string.settings_export_pdf_button,
                    ),
                    onClick = { exportInventoryPdf() },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !pdfExporting,
                )
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_csv_section),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = stringResource(R.string.settings_csv_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (csvExporting) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        text = stringResource(R.string.csv_exporting),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedAccentButton(
                    text = stringResource(R.string.settings_csv_export_active_button),
                    onClick = { startExportCsv(allCellars = false) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !csvExporting,
                )
                OutlinedAccentButton(
                    text = stringResource(R.string.settings_csv_export_all_button),
                    onClick = { startExportCsv(allCellars = true) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !csvExporting,
                )
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_backup_section),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = stringResource(R.string.settings_backup_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (linked) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_backup_linked_notice),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
                if (backupBusy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    backupBusyLabel?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                OutlinedAccentButton(
                    text = stringResource(R.string.settings_backup_export_button),
                    onClick = { startExportBackup() },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !backupBusy && !busy,
                )
                DangerButton(
                    text = stringResource(R.string.settings_backup_restore_button),
                    onClick = { startRestoreBackup() },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !backupBusy && !busy && !linked,
                )
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_about_section),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(text = "Vinarium", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = stringResource(R.string.settings_about_version, BuildConfig.VERSION_NAME),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.settings_about_license),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.settings_about_privacy),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_support_section),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = stringResource(R.string.settings_support_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedAccentButton(
                    text = stringResource(R.string.settings_support_button),
                    onClick = { openSupportLink() },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    val decision = pendingDecision
    if (decision != null) {
        when (decision.mode) {
            LinkDecisionMode.PULL_EMPTY_LOCAL -> AlertDialog(
                onDismissRequest = { pendingDecision = null },
                title = { Text(stringResource(R.string.settings_link_confirm_title)) },
                text = {
                    Text(
                        stringResource(
                            if (decision.serverEmpty) R.string.settings_link_confirm_pull_empty_local
                            else R.string.settings_link_confirm_pull_server_data,
                        ),
                    )
                },
                confirmButton = {
                    TextButton(onClick = { startCompleteLink(CompleteLinkMode.PULL_SERVER) }) {
                        Text(stringResource(R.string.settings_link_confirm))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingDecision = null }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                },
            )
            LinkDecisionMode.PUSH_LOCAL -> AlertDialog(
                onDismissRequest = { pendingDecision = null },
                title = { Text(stringResource(R.string.settings_push_title)) },
                text = { Text(stringResource(R.string.settings_push_body)) },
                confirmButton = {
                    TextButton(onClick = { startCompleteLink(CompleteLinkMode.PUSH_LOCAL) }) {
                        Text(stringResource(R.string.settings_push_confirm))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingDecision = null }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                },
            )
            LinkDecisionMode.REPLACE_LOCAL -> AlertDialog(
                onDismissRequest = { pendingDecision = null },
                title = { Text(stringResource(R.string.settings_replace_title)) },
                text = { Text(stringResource(R.string.settings_replace_body)) },
                confirmButton = {
                    TextButton(onClick = { startCompleteLink(CompleteLinkMode.PULL_SERVER) }) {
                        Text(
                            stringResource(R.string.settings_replace_confirm),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingDecision = null }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                },
            )
        }
    }

    if (confirmDisconnect) {
        ConfirmDialog(
            title = stringResource(R.string.settings_disconnect_title),
            message = stringResource(R.string.settings_disconnect_body),
            confirmLabel = stringResource(R.string.settings_disconnect_confirm),
            destructive = true,
            onConfirm = {
                confirmDisconnect = false
                disconnect()
            },
            onDismiss = { confirmDisconnect = false },
        )
    }

    val restore = pendingRestore
    if (restore != null) {
        AlertDialog(
            onDismissRequest = { cancelRestore() },
            title = { Text(stringResource(R.string.backup_restore_confirm_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(
                            R.string.backup_restore_confirm_file,
                            restore.staged.manifest.counts.bottles,
                            restore.staged.manifest.counts.wines,
                            restore.staged.manifest.counts.photos,
                        ),
                    )
                    Text(
                        stringResource(
                            R.string.backup_restore_confirm_current,
                            restore.current.bottles,
                            restore.current.wines,
                        ),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { confirmRestore() }) {
                    Text(
                        stringResource(R.string.backup_restore_confirm_action),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { cancelRestore() }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (languageDialogOpen) {
        SingleChoiceDialog(
            title = stringResource(R.string.settings_language),
            options = AppLanguage.entries.map { stringResource(it.labelRes) },
            selectedIndex = AppLanguage.entries.indexOf(language),
            onSelect = { index ->
                val selected = AppLanguage.entries[index]
                languageDialogOpen = false
                if (selected != language) {
                    language = selected
                    AppLocale.apply(context, selected)
                }
            },
            onDismiss = { languageDialogOpen = false },
        )
    }

    if (themeDialogOpen) {
        SingleChoiceDialog(
            title = stringResource(R.string.settings_theme),
            options = ThemeMode.entries.map { stringResource(themeModeLabelRes(it)) },
            selectedIndex = ThemeMode.entries.indexOf(themeMode),
            onSelect = { index ->
                val selected = ThemeMode.entries[index]
                themeDialogOpen = false
                if (selected != themeMode) {
                    themeMode = selected
                    container.updateThemeMode(selected)
                }
            },
            onDismiss = { themeDialogOpen = false },
        )
    }
}

@StringRes
private fun themeModeLabelRes(mode: ThemeMode): Int = when (mode) {
    ThemeMode.SYSTEM -> R.string.settings_theme_system
    ThemeMode.LIGHT -> R.string.settings_theme_light
    ThemeMode.DARK -> R.string.settings_theme_dark
    ThemeMode.OLED -> R.string.settings_theme_oled
}

private suspend fun deletePartialDocument(context: Context, uri: Uri) {
    withContext(Dispatchers.IO) {
        val deleted = runCatching {
            DocumentsContract.deleteDocument(context.contentResolver, uri)
        }.getOrDefault(false)
        if (!deleted) {
            try {
                context.contentResolver.delete(uri, null, null)
            } catch (_: Throwable) {
                // Best effort: the destination provider may not support deletion.
            }
        }
    }
}

private fun backupErrorMessage(context: Context, error: Throwable): String = when (error) {
    is BackupException -> when (error.reason) {
        BackupErrorReason.NOT_A_ZIP -> context.getString(R.string.backup_error_not_zip)
        BackupErrorReason.MISSING_MANIFEST -> context.getString(R.string.backup_error_missing_manifest)
        BackupErrorReason.MISSING_DATA -> context.getString(R.string.backup_error_missing_data)
        BackupErrorReason.UNSUPPORTED_SCHEMA ->
            context.getString(R.string.backup_error_schema, error.detail ?: "?")
        BackupErrorReason.CORRUPT_JSON -> context.getString(R.string.backup_error_corrupt_json)
        BackupErrorReason.INVALID_DATA -> context.getString(R.string.backup_error_invalid_data)
        BackupErrorReason.BROKEN_REFERENCE -> context.getString(R.string.backup_error_broken_reference)
        BackupErrorReason.COUNTS_MISMATCH -> context.getString(R.string.backup_error_counts)
        BackupErrorReason.TOO_LARGE -> context.getString(R.string.backup_error_too_large)
        BackupErrorReason.INVALID_PHOTO -> context.getString(R.string.backup_error_invalid_photo)
        BackupErrorReason.LINKED_MODE -> context.getString(R.string.backup_error_linked)
    }
    else -> error.message ?: context.getString(R.string.error_generic)
}

@Composable
private fun AppearanceSettingRow(
    label: String,
    value: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SingleChoiceDialog(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                options.forEachIndexed { index, label ->
                    val selected = index == selectedIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = selected,
                                role = Role.RadioButton,
                                onClick = { onSelect(index) },
                            )
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected, onClick = null)
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
private fun TestResultView(result: ConnectionTest) {
    val containerColor = if (result.ok) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.errorContainer
    }
    val contentColor = if (result.ok) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onErrorContainer
    }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            val text = if (result.ok) {
                stringResource(R.string.settings_test_ok)
            } else {
                result.message?.let { stringResource(R.string.settings_test_failed, it) }
                    ?: stringResource(R.string.settings_result_failed)
            }
            Text(text = text, style = MaterialTheme.typography.bodyMedium)
            val empty = result.emptyServer
            if (empty != null) {
                Text(
                    text = stringResource(
                        if (empty) R.string.settings_server_empty else R.string.settings_server_busy,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun SyncResultCard(title: String, result: SyncResult) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = result.message?.takeIf { it.isNotBlank() }
                    ?: stringResource(
                        if (result.ok) R.string.settings_result_ok else R.string.settings_result_failed,
                    ),
                style = MaterialTheme.typography.bodyMedium,
                color = if (result.ok) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.error
                },
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_result_pulled, result.pulled),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.settings_result_pushed, result.pushed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.settings_result_conflicts, result.conflicts),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (result.downloadedPhotos > 0) {
                    Text(
                        text = stringResource(R.string.settings_result_photos, result.downloadedPhotos),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
