package com.wangzan101.mika.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import com.wangzan101.mika.ui.components.MikaDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.R
import com.wangzan101.mika.settings.McpProbe
import com.wangzan101.mika.settings.McpServerConfig
import com.wangzan101.mika.settings.McpServerStore
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaSwitch
import com.wangzan101.mika.ui.components.PageScaffold
import com.wangzan101.mika.ui.components.SegmentedControl
import com.wangzan101.mika.ui.components.RowChevron
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.theme.MikaIcons
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.launch

/** 设置 › MCP 服务器:连接外部 MCP server(outbound),和「连接电脑」的 inbound 设置分开。 */
@Composable
fun McpServersScreen(store: McpServerStore, onBack: () -> Unit) {
    val servers by store.servers.collectAsState()
    val health by store.health.collectAsState()
    var editing by remember { mutableStateOf<McpServerConfig?>(null) }
    var adding by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var refreshOnStart by remember { mutableStateOf(store.refreshOnStart()) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(store) { store.probeOnSettingsOpen() }
    val autoChecking = health.values.any { it.probe == McpProbe.Checking }

    PageScaffold(stringResource(R.string.mcp_servers_title), onBack) {
        GroupCard {
            ListRow(
                MikaIcons.Link, stringResource(R.string.mcp_refresh_on_start),
                stringResource(R.string.mcp_refresh_on_start_sub), first = true,
                onClick = {
                    refreshOnStart = !refreshOnStart
                    store.setRefreshOnStart(refreshOnStart)
                },
            ) {
                MikaSwitch(refreshOnStart, {
                    refreshOnStart = it
                    store.setRefreshOnStart(it)
                }, Modifier.testTag("mcp-refresh-on-start"))
            }
        }
        if (servers.isEmpty()) {
            GroupCard {
                ListRow(MikaIcons.Link, stringResource(R.string.mcp_servers_empty), stringResource(R.string.mcp_servers_empty_sub), first = true)
            }
        } else {
            GroupCard {
                servers.forEachIndexed { i, server ->
                    val state = health[server.id]
                    val address = if (server.transport == "stdio") server.command else server.url
                    ListRow(
                        MikaIcons.Link, server.name,
                        subtitle = (state?.let {
                            when {
                                it.probe == McpProbe.Checking -> stringResource(R.string.mcp_servers_testing)
                                it.ok -> stringResource(R.string.mcp_servers_status_ok, it.tools.size)
                                else -> stringResource(R.string.mcp_servers_status_fail, it.message.orEmpty())
                            }
                        } ?: address),
                        detail = state?.let { address },
                        first = i == 0,
                        onClick = { editing = server },
                    ) {
                        MikaSwitch(server.enabled, { on -> store.setEnabled(server.id, on) })
                    }
                }
            }
        }
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MikaButton(stringResource(R.string.mcp_servers_add), { adding = true }, size = ButtonSize.Small)
            MikaButton(
                stringResource(if (refreshing || autoChecking) R.string.mcp_servers_testing else R.string.mcp_servers_refresh_all),
                {
                    refreshing = true
                    scope.launch {
                        try {
                            store.testAll()
                        } finally {
                            refreshing = false
                        }
                    }
                },
                size = ButtonSize.Small,
                enabled = !refreshing && !autoChecking && servers.any { it.enabled },
            )
        }
        GroupLabel(stringResource(R.string.mcp_servers_help))
        Text(
            stringResource(R.string.mcp_servers_help_text),
            Modifier.padding(horizontal = 16.dp),
        )
    }

    if (adding || editing != null) {
        McpServerDialog(
            store = store,
            initial = editing,
            onDismiss = { adding = false; editing = null },
            onChanged = { adding = false; editing = null },
        )
    }
}

@Composable
internal fun McpServerDialog(
    store: McpServerStore,
    initial: McpServerConfig?,
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var url by remember { mutableStateOf(initial?.url.orEmpty()) }
    var token by remember { mutableStateOf("") }
    var allowLocal by remember { mutableStateOf(initial?.allowLocalHttp == true) }
    var trustAnnotations by remember { mutableStateOf(initial?.trust == "trust-annotations") }
    var oauth by remember { mutableStateOf(initial?.auth == "oauth") }
    var transport by remember { mutableStateOf(initial?.transport ?: "streamable-http") }
    var command by remember { mutableStateOf(initial?.command.orEmpty()) }
    var allowlist by remember { mutableStateOf(initial?.allowedTools?.joinToString(", ").orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    var signingIn by remember { mutableStateOf(false) }
    var savedId by remember { mutableStateOf(initial?.id) }
    var confirmingClearToken by remember(initial?.id) { mutableStateOf(false) }
    val savedTokenIds by store.savedTokenIds.collectAsState()
    val hasSavedToken = savedId != null && savedId in savedTokenIds
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val signInLabel = stringResource(R.string.mcp_servers_sign_in)
    val signInOk = stringResource(R.string.mcp_servers_sign_in_ok)
    val transportIds = listOf("streamable-http", "http-sse", "stdio")
    val transportLabels = listOf(
        stringResource(R.string.mcp_servers_transport_http),
        stringResource(R.string.mcp_servers_transport_sse),
        stringResource(R.string.mcp_servers_transport_stdio),
    )

    fun config() = McpServerConfig(
        id = savedId ?: initial?.id ?: java.util.UUID.randomUUID().toString(),
        name = name.trim(),
        url = if (transport == "stdio") "" else url.trim(),
        allowLocalHttp = allowLocal,
        trust = if (trustAnnotations) "trust-annotations" else "restricted",
        auth = if (oauth && transport != "stdio") "oauth" else "token",
        transport = transport,
        command = if (transport == "stdio") command.trim() else "",
        allowedTools = allowlist.split(',').map { it.trim() }.filter { it.isNotEmpty() }.takeIf { it.isNotEmpty() },
    )

    fun save(): McpServerConfig? {
        val cfg = config()
        val result = if (savedId == null) {
            val initialToken = token.takeIf { it.isNotBlank() && cfg.transport != "stdio" && cfg.auth != "oauth" }
            store.add(cfg, initialToken).onSuccess { savedId = it.id }
        } else {
            store.update(cfg).also {
                if (it.isSuccess) {
                    when {
                        cfg.transport == "stdio" || cfg.auth == "oauth" -> {
                            store.clearToken(cfg.id)
                            if (cfg.transport == "stdio") store.clearOAuth(cfg.id)
                        }
                        else -> {
                            store.clearOAuth(cfg.id)
                            if (token.isNotBlank()) store.setToken(cfg.id, token)
                        }
                    }
                }
            }
        }
        result.exceptionOrNull()?.let { error = it.message; return null }
        error = null
        return cfg
    }

    MikaDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial == null) R.string.mcp_servers_add else R.string.mcp_servers_edit)) },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.mcp_servers_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                SegmentedControl(
                    options = transportLabels,
                    selected = transportIds.indexOf(transport).coerceAtLeast(0),
                    onSelect = { transport = transportIds[it] },
                    modifier = Modifier.padding(top = 8.dp),
                )
                if (transport == "stdio") {
                    OutlinedTextField(
                        command, { command = it },
                        label = { Text(stringResource(R.string.mcp_servers_command)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                    Text(stringResource(R.string.mcp_servers_stdio_help), Modifier.padding(top = 4.dp))
                } else {
                    OutlinedTextField(url, { url = it }, label = { Text(stringResource(R.string.mcp_servers_url)) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    if (!oauth) {
                        OutlinedTextField(
                            token, { token = it }, label = { Text(stringResource(R.string.mcp_servers_token)) },
                            placeholder = if (hasSavedToken) ({ Text(stringResource(R.string.models_key_saved)) }) else null,
                            singleLine = true, visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        )
                        if (hasSavedToken) {
                            TextButton(
                                onClick = { confirmingClearToken = true },
                                enabled = !testing && !signingIn,
                                modifier = Modifier.testTag("mcp-manage-clear-token"),
                            ) {
                                Text(stringResource(R.string.mcp_manage_clear_token), color = com.wangzan101.mika.ui.theme.MikaTheme.colors.bad)
                            }
                        }
                    }
                }
                OutlinedTextField(
                    allowlist, { allowlist = it },
                    label = { Text(stringResource(R.string.mcp_servers_allowlist)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                if (transport != "stdio") ToggleRow(stringResource(R.string.mcp_servers_use_oauth), oauth) { oauth = it }
                if (oauth && transport != "stdio") {
                    TextButton({
                        val saved = save() ?: return@TextButton
                        signingIn = true
                        scope.launch {
                            val result = store.authorize(saved) { link ->
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(link))
                                        .addCategory(Intent.CATEGORY_BROWSABLE)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                )
                            }
                            signingIn = false
                            result.fold(
                                onSuccess = { error = signInOk },
                                onFailure = {
                                    error = context.getString(
                                        R.string.mcp_servers_sign_in_failed,
                                        it.message ?: it.javaClass.simpleName,
                                    )
                                },
                            )
                        }
                    }) { Text(signInLabel) }
                }
                if (transport != "stdio") ToggleRow(stringResource(R.string.mcp_servers_allow_local_http), allowLocal) { allowLocal = it }
                ToggleRow(stringResource(R.string.mcp_servers_trust_annotations), trustAnnotations) { trustAnnotations = it }
                error?.let { Text(it, Modifier.padding(top = 6.dp)) }
                if (testing) Text(stringResource(R.string.mcp_servers_testing), Modifier.padding(top = 6.dp))
                if (signingIn) Text(stringResource(R.string.mcp_servers_signing_in), Modifier.padding(top = 6.dp))
                if (initial != null) TextButton({ store.remove(initial.id); onChanged() }) { Text(stringResource(R.string.mcp_servers_delete)) }
            }
        },
        confirmButton = {
            TextButton({
                if (save() != null) onChanged()
            }) { Text(stringResource(R.string.mcp_servers_save)) }
        },
        dismissButton = {
            TextButton({
                val saved = save() ?: return@TextButton
                testing = true
                scope.launch {
                    val result = store.test(saved)
                    testing = false
                    result.fold(
                        onSuccess = { error = "OK: ${it.serverName ?: ""} · ${it.tools.size}" },
                        onFailure = { error = it.message ?: it.javaClass.simpleName },
                    )
                }
            }) { Text(stringResource(R.string.mcp_servers_save_test)) }
        },
    )
    if (confirmingClearToken && hasSavedToken && savedId != null) {
        MikaDialog(
            onDismissRequest = { confirmingClearToken = false },
            title = { Text(stringResource(R.string.mcp_clear_token_title)) },
            text = { Text(stringResource(R.string.mcp_clear_token_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        store.clearToken(savedId!!)
                        token = ""
                        confirmingClearToken = false
                    },
                    modifier = Modifier.testTag("mcp-clear-token-confirm"),
                ) { Text(stringResource(R.string.clear), color = com.wangzan101.mika.ui.theme.MikaTheme.colors.bad) }
            },
            dismissButton = {
                TextButton({ confirmingClearToken = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun ToggleRow(title: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Checkbox(checked, onCheckedChange = onChecked)
        Text(title, Modifier.padding(start = 4.dp))
    }
}
