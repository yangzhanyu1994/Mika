package com.wangzan101.mika.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.window.SecureFlagPolicy
import com.wangzan101.mika.backup.BackupAuthenticationFailed
import kotlinx.coroutines.ensureActive
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.wangzan101.mika.BuildConfig
import com.wangzan101.mika.R
import com.wangzan101.mika.backup.BackupEngine
import com.wangzan101.mika.backup.BackupManifest
import com.wangzan101.mika.backup.BackupOverwriteRequired
import com.wangzan101.mika.backup.BackupTooLargeException
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaDialog
import com.wangzan101.mika.ui.components.PageScaffold
import com.wangzan101.mika.ui.components.StateCard
import com.wangzan101.mika.ui.components.TileTone
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class BackupRequest(val uri: Uri, val encrypted: Boolean, val fingerprint: String? = null)

@Composable
fun BackupScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var pendingImport by remember { mutableStateOf<BackupRequest?>(null) }
    var pendingExport by remember { mutableStateOf(false) }
    // No saveable state, Intent extra or log. Process recreation requires re-entry.
    var exportKey by remember { mutableStateOf<CharArray?>(null) }
    var overwriteKey by remember { mutableStateOf<CharArray?>(null) }
    DisposableEffect(Unit) {
        onDispose {
            exportKey?.fill('\u0000')
            overwriteKey?.fill('\u0000')
        }
    }

    fun runImport(request: BackupRequest, password: CharArray?) {
        if (request.encrypted != (password != null)) {
            password?.fill('\u0000')
            status = context.getString(R.string.backup_import_failed)
            return
        }
        scope.launch {
            busy = true
            status = null
            try {
                withContext(Dispatchers.IO) {
                    val jobContext = coroutineContext
                    val engine = BackupEngine.create(context) { jobContext.ensureActive() }
                    context.contentResolver.openInputStream(request.uri)?.use {
                        if (request.fingerprint == null) engine.import(it, password = password)
                        else engine.importConfirmed(it, request.fingerprint, password)
                    } ?: throw IOException("Could not open the backup file")
                }
            } catch (required: BackupOverwriteRequired) {
                coroutineContext.ensureActive()
                overwriteKey = password?.copyOf()
                pendingImport = BackupRequest(request.uri, request.encrypted, required.fingerprint)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: BackupAuthenticationFailed) {
                status = context.getString(R.string.backup_auth_error)
            } catch (_: Exception) {
                status = context.getString(R.string.backup_import_failed)
            } finally {
                busy = false
            }
        }.invokeOnCompletion { password?.fill('\u0000') }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val password = exportKey
        exportKey = null
        if (uri == null || password == null) {
            password?.fill('\u0000')
            if (uri != null) status = context.getString(R.string.backup_export_failed)
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            busy = true
            status = null
            try {
                val manifest = withContext(Dispatchers.IO) {
                    val jobContext = coroutineContext
                    val engine = BackupEngine.create(context) { jobContext.ensureActive() }
                    engine.export(password) {
                        context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Could not open the file")
                    }
                }
                val skipped = manifest.skippedProviderKeys.size + manifest.skippedPrefs.values.sumOf { it.size }
                status = if (skipped > 0) {
                    context.getString(R.string.backup_exported_skipped, manifest.entries.size, skipped)
                } else {
                    context.getString(R.string.backup_exported, manifest.entries.size)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: BackupTooLargeException) {
                status = context.getString(R.string.backup_export_too_large, BackupEngine.MAX_BACKUP_BYTES / (1024 * 1024))
            } catch (_: Exception) {
                status = context.getString(R.string.backup_export_failed)
            } finally {
                busy = false
            }
        }.invokeOnCompletion { password.fill('\u0000') }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            status = null
            try {
                val encrypted = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { BackupEngine.create(context).isEncrypted(it) }
                        ?: throw IOException("Could not open the backup file")
                }
                pendingImport = BackupRequest(uri, encrypted)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                status = context.getString(R.string.backup_import_failed)
            } finally {
                busy = false
            }
        }
    }

    PageScaffold(stringResource(R.string.backup_title), onBack) {
        StateCard(
            MikaIcons.Shield,
            stringResource(R.string.backup_warning_title),
            stringResource(R.string.backup_warning_body),
            TileTone.Warn,
        )

        GroupLabel(stringResource(R.string.backup_included_label))
        Text(stringResource(R.string.backup_included_body), style = MikaType.Caption, color = MikaTheme.colors.ink2)
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.backup_excluded_body), style = MikaType.Caption, color = MikaTheme.colors.ink2)
        Spacer(Modifier.height(12.dp))

        GroupCard {
            ListRow(
                MikaIcons.Download, stringResource(R.string.backup_export), stringResource(R.string.backup_export_sub),
                first = true, onClick = {
                    if (!busy) pendingExport = true
                },
            ) { }
            ListRow(
                MikaIcons.Up, stringResource(R.string.backup_import), stringResource(R.string.backup_import_sub),
                onClick = { if (!busy) importLauncher.launch(arrayOf("*/*")) },
            ) { }
        }

        status?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, style = MikaType.Caption, color = MikaTheme.colors.ink2)
        }
        Text(
            stringResource(R.string.backup_restart_note),
            Modifier.padding(top = 12.dp),
            style = MikaType.Hint, color = MikaTheme.colors.ink3,
        )
    }

    if (pendingExport) {
        BackupPasswordDialog(true, { pendingExport = false }) { password ->
            pendingExport = false
            exportKey = password
            try {
                exportLauncher.launch("mika-backup-${BuildConfig.VERSION_NAME}-${LocalDate.now()}.mika")
            } catch (_: Exception) {
                exportKey = null
                password.fill('\u0000')
                status = context.getString(R.string.backup_export_failed)
            }
        }
    }

    pendingImport?.let { request ->
        if (request.encrypted && request.fingerprint == null) {
            BackupPasswordDialog(false, { pendingImport = null }) { password ->
                pendingImport = null
                runImport(request, password)
            }
        } else {
            val replacing = request.fingerprint != null
            val dismiss = {
                pendingImport = null
                overwriteKey?.fill('\u0000')
                overwriteKey = null
            }
            MikaDialog(
                onDismissRequest = dismiss,
                title = { Text(stringResource(if (replacing) R.string.backup_import_confirm_title else R.string.backup_import)) },
                text = { Text(stringResource(if (replacing) R.string.backup_import_confirm_body else R.string.backup_legacy_warning)) },
                confirmButton = {
                    TextButton({
                        val key = overwriteKey
                        overwriteKey = null
                        pendingImport = null
                        runImport(request, key)
                    }) { Text(stringResource(if (replacing) R.string.backup_replace else R.string.backup_import)) }
                },
                dismissButton = { TextButton(dismiss) { Text(stringResource(R.string.cancel)) } },
            )
        }
    }
}

@Composable
private fun BackupPasswordDialog(export: Boolean, cancel: () -> Unit, accept: (CharArray) -> Unit) {
    var value by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    val label = stringResource(if (export) R.string.backup_export else R.string.backup_import)
    MikaDialog(
        onDismissRequest = cancel,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text(label) },
        text = {
            Column {
                if (export) Text(stringResource(R.string.backup_warning_body))
                OutlinedTextField(
                    value, { value = it }, singleLine = true,
                    label = { Text(stringResource(R.string.backup_password)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    visualTransformation = PasswordVisualTransformation(),
                )
                if (export) OutlinedTextField(
                    confirmation, { confirmation = it }, singleLine = true,
                    label = { Text(stringResource(R.string.backup_repeat_password)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    visualTransformation = PasswordVisualTransformation(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = value.isNotBlank() && (!export || (value.length >= 8 && value == confirmation)),
                onClick = {
                    val password = value.toCharArray()
                    value = ""
                    confirmation = ""
                    accept(password)
                },
            ) { Text(label) }
        },
        dismissButton = { TextButton(cancel) { Text(stringResource(R.string.cancel)) } },
    )
}

/** The only exit after successful restore; old app data remains loaded until process exit. */
@Composable
internal fun BackupRestoredDialog(manifest: BackupManifest, onCloseApp: () -> Unit) {
    val context = LocalContext.current
    MikaDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = { Text(stringResource(R.string.backup_imported_title)) },
        text = {
            Column {
                Text(context.getString(R.string.backup_imported_body, manifest.entries.size))
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.backup_after_import_body))
            }
        },
        confirmButton = {
            TextButton(onClick = onCloseApp) { Text(stringResource(R.string.backup_close_app)) }
        },
    )
}
