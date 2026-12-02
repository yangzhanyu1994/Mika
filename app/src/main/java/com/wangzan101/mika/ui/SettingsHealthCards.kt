package com.wangzan101.mika.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.R
import com.wangzan101.mika.core.shell.BuiltinShellStatus
import com.wangzan101.mika.settings.AccessibilityState
import com.wangzan101.mika.settings.Prerequisites
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.PillTone
import com.wangzan101.mika.ui.components.StatusPill
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType

enum class HealthScenarioId {
    BackgroundAppOps,
    LockScreenSchedule,
    OfflineVoice,
    ComputerMcp,
}

enum class HealthMissingItem {
    MainModel,
    PhoneHelper,
    Accessibility,
    AndroidVersion,
    LockScreenSwitch,
    LockScreenCredential,
    LockScreenBlocked,
    ExactAlarm,
    BatteryOptimization,
    Notifications,
    OfflineAsr,
    OfflineTts,
    McpDisabled,
}

sealed interface HealthFixAction {
    data object OpenModels : HealthFixAction
    data object OpenPhoneOps : HealthFixAction
    data object OpenDuringWork : HealthFixAction
    data object OpenExactAlarm : HealthFixAction
    data object OpenBatterySettings : HealthFixAction
    data object OpenNotifications : HealthFixAction
    data object OpenVoiceHub : HealthFixAction
    data object OpenComputerMcp : HealthFixAction
}

@Immutable
data class HealthCheckInput(
    val sdkInt: Int,
    val hasMainModel: Boolean,
    val builtinShell: BuiltinShellStatus,
    val accessibility: AccessibilityState,
    val notificationsAllowed: Boolean,
    val lockScreenLocalEnabled: Boolean,
    val lockScreenCredentialConfigured: Boolean,
    val lockScreenAttemptBlocked: Boolean,
    val exactAlarmAllowed: Boolean,
    val ignoringBatteryOptimizations: Boolean,
    val localSpeechReady: Boolean,
    val localTtsReady: Boolean,
    val mcpEnabled: Boolean,
)

@Immutable
data class ScenarioHealth(
    val id: HealthScenarioId,
    val ready: Boolean,
    val missing: List<HealthMissingItem>,
    val primaryAction: HealthFixAction,
)

/** 计算四个核心使用场景的就绪度与第一优先修复动作（纯函数，可直接 JVM 单测）。 */
internal fun evaluateScenarioHealth(input: HealthCheckInput): List<ScenarioHealth> {
    val appOpsMissing = buildList {
        if (input.sdkInt < Prerequisites.MIN_SDK) add(HealthMissingItem.AndroidVersion)
        if (!input.hasMainModel) add(HealthMissingItem.MainModel)
        if (input.sdkInt >= Prerequisites.MIN_SDK && input.builtinShell != BuiltinShellStatus.Running) {
            add(HealthMissingItem.PhoneHelper)
        }
        if (input.sdkInt >= Prerequisites.MIN_SDK && input.accessibility != AccessibilityState.On) {
            add(HealthMissingItem.Accessibility)
        }
    }
    val appOpsAction = when (appOpsMissing.firstOrNull()) {
        HealthMissingItem.MainModel -> HealthFixAction.OpenModels
        else -> HealthFixAction.OpenPhoneOps
    }

    val lockMissing = buildList {
        if (!input.lockScreenLocalEnabled) add(HealthMissingItem.LockScreenSwitch)
        if (!input.lockScreenCredentialConfigured) add(HealthMissingItem.LockScreenCredential)
        else if (input.lockScreenAttemptBlocked) add(HealthMissingItem.LockScreenBlocked)
        if (!input.exactAlarmAllowed) add(HealthMissingItem.ExactAlarm)
        if (!input.ignoringBatteryOptimizations) add(HealthMissingItem.BatteryOptimization)
        if (!input.notificationsAllowed) add(HealthMissingItem.Notifications)
    }
    val lockAction = when (lockMissing.firstOrNull()) {
        HealthMissingItem.ExactAlarm -> HealthFixAction.OpenExactAlarm
        HealthMissingItem.BatteryOptimization -> HealthFixAction.OpenBatterySettings
        HealthMissingItem.Notifications -> HealthFixAction.OpenNotifications
        else -> HealthFixAction.OpenDuringWork
    }

    val voiceMissing = buildList {
        if (!input.localSpeechReady) add(HealthMissingItem.OfflineAsr)
        if (!input.localTtsReady) add(HealthMissingItem.OfflineTts)
    }

    val mcpMissing = if (input.mcpEnabled) emptyList() else listOf(HealthMissingItem.McpDisabled)

    return listOf(
        ScenarioHealth(HealthScenarioId.BackgroundAppOps, appOpsMissing.isEmpty(), appOpsMissing, appOpsAction),
        ScenarioHealth(HealthScenarioId.LockScreenSchedule, lockMissing.isEmpty(), lockMissing, lockAction),
        ScenarioHealth(HealthScenarioId.OfflineVoice, voiceMissing.isEmpty(), voiceMissing, HealthFixAction.OpenVoiceHub),
        ScenarioHealth(HealthScenarioId.ComputerMcp, mcpMissing.isEmpty(), mcpMissing, HealthFixAction.OpenComputerMcp),
    )
}

@Composable
internal fun ScenarioHealthGrid(
    scenarios: List<ScenarioHealth>,
    onAction: (HealthFixAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (scenarios.isEmpty()) return
    Column(modifier.fillMaxWidth().testTag("settings-health-grid")) {
        GroupLabel(stringResource(R.string.health_section_title))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            scenarios.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { item ->
                        ScenarioCard(item, onAction, Modifier.weight(1f))
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ScenarioCard(
    item: ScenarioHealth,
    onAction: (HealthFixAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MikaTheme.colors
    val title: String
    val icon: ImageVector
    when (item.id) {
        HealthScenarioId.BackgroundAppOps -> {
            title = stringResource(R.string.health_app_ops)
            icon = MikaIcons.Hand
        }
        HealthScenarioId.LockScreenSchedule -> {
            title = stringResource(R.string.health_lock_schedule)
            icon = MikaIcons.Alarm
        }
        HealthScenarioId.OfflineVoice -> {
            title = stringResource(R.string.health_offline_voice)
            icon = MikaIcons.Mic
        }
        HealthScenarioId.ComputerMcp -> {
            title = stringResource(R.string.health_computer_mcp)
            icon = MikaIcons.Desktop
        }
    }
    val (pillText, pillTone) = when {
        item.ready -> stringResource(R.string.health_ready) to PillTone.Ok
        item.id == HealthScenarioId.ComputerMcp -> stringResource(R.string.health_off) to PillTone.Neutral
        else -> pluralStringResource(R.plurals.health_missing_n, item.missing.size, item.missing.size) to PillTone.Warn
    }
    val detail = if (item.ready) {
        when (item.id) {
            HealthScenarioId.BackgroundAppOps -> stringResource(R.string.health_app_ops_ok)
            HealthScenarioId.LockScreenSchedule -> stringResource(R.string.health_lock_schedule_ok)
            HealthScenarioId.OfflineVoice -> stringResource(R.string.health_offline_voice_ok)
            HealthScenarioId.ComputerMcp -> stringResource(R.string.health_computer_mcp_ok)
        }
    } else {
        missingLabel(item.missing.first())
    }

    Column(
        modifier
            .heightIn(min = 94.dp)
            .clip(MikaShapes.Card)
            .background(c.surface)
            .border(0.5.dp, c.edge, MikaShapes.Card)
            .clickable(role = Role.Button) { onAction(item.primaryAction) }
            .padding(12.dp)
            .testTag("health-card-${item.id.name}"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Icon(
                icon,
                null,
                Modifier.size(18.dp),
                tint = if (item.ready) c.ok else if (item.id == HealthScenarioId.ComputerMcp) c.ink3 else c.warn,
            )
            StatusPill(pillText, pillTone)
        }
        Text(title, style = MikaType.BodyStrong, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(detail, style = MikaType.Hint, color = if (item.ready) c.ink3 else c.ink2, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun missingLabel(item: HealthMissingItem): String = when (item) {
    HealthMissingItem.MainModel -> stringResource(R.string.health_missing_model)
    HealthMissingItem.PhoneHelper -> stringResource(R.string.health_missing_helper)
    HealthMissingItem.Accessibility -> stringResource(R.string.health_missing_a11y)
    HealthMissingItem.AndroidVersion -> stringResource(R.string.health_missing_android)
    HealthMissingItem.LockScreenSwitch -> stringResource(R.string.health_missing_lock_switch)
    HealthMissingItem.LockScreenCredential -> stringResource(R.string.health_missing_lock_cred)
    HealthMissingItem.LockScreenBlocked -> stringResource(R.string.health_missing_lock_blocked)
    HealthMissingItem.ExactAlarm -> stringResource(R.string.health_missing_alarm)
    HealthMissingItem.BatteryOptimization -> stringResource(R.string.health_missing_battery)
    HealthMissingItem.Notifications -> stringResource(R.string.health_missing_notif)
    HealthMissingItem.OfflineAsr -> stringResource(R.string.health_missing_asr)
    HealthMissingItem.OfflineTts -> stringResource(R.string.health_missing_tts)
    HealthMissingItem.McpDisabled -> stringResource(R.string.health_computer_mcp_off)
}
