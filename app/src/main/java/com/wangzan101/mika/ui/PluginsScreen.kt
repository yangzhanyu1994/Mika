package com.wangzan101.mika.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.wangzan101.mika.R
import com.wangzan101.mika.i18n.trPlural
import com.wangzan101.mika.plugin.DEFAULT_PERSONA_CONF
import com.wangzan101.mika.plugin.PluginErrors
import com.wangzan101.mika.plugin.PluginInstallException
import com.wangzan101.mika.plugin.PluginInstaller
import com.wangzan101.mika.plugin.PluginManifest
import com.wangzan101.mika.plugin.PluginRecord
import com.wangzan101.mika.plugin.PluginRegistry
import com.wangzan101.mika.plugin.disclosure
import com.wangzan101.mika.ui.components.FooterNote
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaSwitch
import com.wangzan101.mika.ui.components.PageScaffold
import com.wangzan101.mika.ui.components.RowChevron
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private class PluginReview(val manifest: PluginManifest, val answer: CompletableDeferred<Boolean>)

/** 插件 zip 解包校验、风险确认、安装和启停。 */
@Composable
fun PluginsScreen(registry: PluginRegistry, onBack: () -> Unit) {
    val plugins by registry.plugins.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val installer = remember { PluginInstaller(context.filesDir) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var installing by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<Throwable?>(null) }
    var review by remember { mutableStateOf<PluginReview?>(null) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || installing) return@rememberLauncherForActivityResult
        installing = true
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    installer.install(uri, context.contentResolver) { manifest ->
                        val pending = PluginReview(manifest, CompletableDeferred())
                        withContext(Dispatchers.Main.immediate) {
                            review = pending
                            try {
                                pending.answer.await()
                            } finally {
                                review = null
                            }
                        }
                    }.mapCatching { registry.install(it) }
                }
                result.onFailure {
                    if ((it as? PluginInstallException)?.code != PluginErrors.DECLINED) failure = it
                }
            } finally {
                installing = false
            }
        }
    }

    val selected = selectedId?.let { id -> plugins.firstOrNull { it.id == id } }
    if (selected != null) {
        BackHandler { selectedId = null }
        PluginDetail(
            record = selected,
            registry = registry,
            onBack = { selectedId = null },
            onRemoved = { selectedId = null },
        )
    } else {
        PageScaffold(stringResource(R.string.plugins_title), onBack) {
            GroupCard {
                ListRow(
                    MikaIcons.Plus,
                    if (installing) stringResource(R.string.plugins_installing) else stringResource(R.string.plugins_install),
                    first = true,
                    onClick = if (installing) null else ({ launcher.launch(arrayOf("application/zip")) }),
                ) { if (!installing) RowChevron() }
            }
            if (plugins.isEmpty()) {
                FooterNote(stringResource(R.string.plugins_empty) + "\n\n" + stringResource(R.string.plugins_empty_sub))
            } else {
                GroupLabel(stringResource(R.string.plugins_title))
                GroupCard {
                    plugins.forEachIndexed { i, record ->
                        ListRow(
                            MikaIcons.Spark,
                            record.name,
                            subtitle = "${stringResource(R.string.plugins_version, record.version)} · " +
                                trPlural(R.plurals.plugins_skill_count, record.skillNames.size),
                            first = i == 0,
                            onClick = { selectedId = record.id },
                        ) {
                            MikaSwitch(record.enabled, null)
                            RowChevron()
                        }
                    }
                }
            }
        }
    }

    failure?.let { e ->
        AlertDialog(
            onDismissRequest = { failure = null },
            title = { Text(stringResource(R.string.plugins_title)) },
            text = { Text(installErrorText(e)) },
            confirmButton = { TextButton({ failure = null }) { Text(stringResource(R.string.done)) } },
        )
    }

    review?.let { pending ->
        val m = pending.manifest
        val d = m.disclosure()
        val old = plugins.firstOrNull { it.id == m.id }
        val permissions = if (m.permissions.isEmpty()) stringResource(R.string.plugins_none)
            else m.permissions.distinct().joinToString()
        val warning = stringResource(R.string.plugins_disclosure_reads)
        val prompt = stringResource(R.string.plugins_disclosure_prompt)
        val caution = stringResource(R.string.plugins_empty_sub)
        val version = stringResource(R.string.plugins_version, m.version)
        val permissionLabel = stringResource(R.string.plugins_permissions)
        val skills = stringResource(R.string.plugins_skills)
        val description = buildString {
            if (m.executable) appendLine(warning)
            if (d.rewritesPrompt) appendLine("• $prompt")
            appendLine(caution)
            appendLine()
            appendLine(m.id)
            appendLine(version)
            appendLine("$permissionLabel: $permissions")
            if (m.skills.isNotEmpty()) appendLine("$skills: " + m.skills.joinToString { it.name })
            d.tools.forEach { (name, risk) -> appendLine("• $name ($risk)") }
        }
        AlertDialog(
            onDismissRequest = { pending.answer.complete(false) },
            title = { Text(stringResource(R.string.plugins_disclosure_title)) },
            text = { Text(description, Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton({ pending.answer.complete(true) }, Modifier.testTag("plugin-confirm-install")) {
                    Text(stringResource(if (old == null) R.string.plugins_confirm_enable else R.string.plugins_confirm_replace))
                }
            },
            dismissButton = { TextButton({ pending.answer.complete(false) }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun PluginDetail(record: PluginRecord, registry: PluginRegistry, onBack: () -> Unit, onRemoved: () -> Unit) {
    val scope = rememberCoroutineScope()
    var confirmUninstall by remember { mutableStateOf(false) }
    var viewingRules by remember { mutableStateOf(false) }
    val manifest = remember(record.id) { registry.manifest(record.id) }
    val hasRules = manifest?.promptTransform != null
    PageScaffold(record.name, onBack) {
        GroupCard {
            ListRow(
                null,
                stringResource(R.string.plugins_version, record.version),
                subtitle = record.description?.takeIf { it.isNotBlank() },
                first = true,
            )
            ListRow(null, stringResource(R.string.plugins_enabled)) {
                MikaSwitch(record.enabled, { on ->
                    scope.launch(Dispatchers.IO) { registry.setEnabled(record.id, on) }
                }, Modifier.testTag("plugin-enabled"))
            }
            ListRow(
                null,
                stringResource(R.string.plugins_permissions),
                subtitle = if (record.permissions.isEmpty()) stringResource(R.string.plugins_none)
                else record.permissions.joinToString(),
            )
        }
        GroupLabel(stringResource(R.string.plugins_skills))
        GroupCard {
            if (record.skillNames.isEmpty()) {
                ListRow(null, stringResource(R.string.plugins_no_skills), first = true)
            } else {
                record.skillNames.forEachIndexed { i, name ->
                    ListRow(MikaIcons.Doc, name, first = i == 0)
                }
            }
        }
        if (hasRules) {
            GroupLabel(stringResource(R.string.plugins_rules))
            GroupCard {
                ListRow(MikaIcons.Doc, stringResource(R.string.plugins_rules_view), first = true, onClick = { viewingRules = true })
                ListRow(MikaIcons.Wrench, stringResource(R.string.plugins_rules_restore), onClick = {
                    scope.launch(Dispatchers.IO) {
                        registry.pluginDir(record.id)?.let { File(it, "persona.conf").writeText(DEFAULT_PERSONA_CONF) }
                    }
                })
            }
        }
        GroupCard {
            ListRow(
                MikaIcons.Trash,
                stringResource(R.string.plugins_uninstall),
                titleColor = MikaTheme.colors.bad,
                first = true,
                onClick = { confirmUninstall = true },
            )
        }
    }
    if (confirmUninstall) {
        AlertDialog(
            onDismissRequest = { confirmUninstall = false },
            title = { Text(stringResource(R.string.plugins_uninstall)) },
            text = { Text(stringResource(R.string.plugins_uninstall_body)) },
            confirmButton = {
                TextButton({
                    confirmUninstall = false
                    scope.launch {
                        withContext(Dispatchers.IO) { registry.uninstall(record.id) }
                        onRemoved()
                    }
                }) { Text(stringResource(R.string.plugins_uninstall)) }
            },
            dismissButton = { TextButton({ confirmUninstall = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (viewingRules) {
        val content = remember(record.id) {
            val f = registry.pluginDir(record.id)?.let { File(it, "persona.conf") }
            if (f?.isFile == true) f.readText() else DEFAULT_PERSONA_CONF
        }
        AlertDialog(
            onDismissRequest = { viewingRules = false },
            title = { Text(stringResource(R.string.plugins_rules)) },
            text = { Text(content) },
            confirmButton = { TextButton({ viewingRules = false }) { Text(stringResource(R.string.done)) } },
        )
    }
}

@Composable
private fun installErrorText(e: Throwable): String {
    val code = (e as? PluginInstallException)?.code
    return when (code) {
        PluginManifest.ERR_PERMISSIONS, PluginManifest.ERR_ONLY_SKILLS -> stringResource(R.string.plugins_unsupported_in_version)
        PluginManifest.ERR_MIN_APP_TOO_HIGH -> stringResource(R.string.plugins_error_too_new)
        PluginErrors.UNSAFE_PATH -> stringResource(R.string.plugins_error_unsafe)
        PluginErrors.TOO_LARGE -> stringResource(R.string.plugins_error_too_large)
        PluginErrors.MISSING_MANIFEST -> stringResource(R.string.plugins_error_missing_manifest)
        PluginManifest.ERR_INVALID_PERMISSION, PluginManifest.ERR_TOOL,
        PluginManifest.ERR_INVALID_PROMPT_TRANSFORM, PluginManifest.ERR_SCRIPT_NOT_SH,
        PluginErrors.INVALID_MANIFEST -> stringResource(R.string.plugins_error_invalid)
        else -> stringResource(R.string.plugins_install_failed, e.message ?: code ?: e.javaClass.simpleName)
    }
}
