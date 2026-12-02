package com.wangzan101.mika.ui

import com.wangzan101.mika.core.shell.BuiltinShellStatus
import com.wangzan101.mika.settings.AccessibilityState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsHealthCardsTest {
    private fun fullReadyInput() = HealthCheckInput(
        sdkInt = 35,
        hasMainModel = true,
        builtinShell = BuiltinShellStatus.Running,
        accessibility = AccessibilityState.On,
        notificationsAllowed = true,
        lockScreenLocalEnabled = true,
        lockScreenCredentialConfigured = true,
        lockScreenAttemptBlocked = false,
        exactAlarmAllowed = true,
        ignoringBatteryOptimizations = true,
        localSpeechReady = true,
        localTtsReady = true,
        mcpEnabled = true,
    )

    @Test
    fun allFourScenariosReadyWhenFullyConfigured() {
        val result = evaluateScenarioHealth(fullReadyInput())
        assertEquals(4, result.size)
        assertTrue(result.all { it.ready && it.missing.isEmpty() })
    }

    @Test
    fun missingModelTakesPriorityForAppOps() {
        val result = evaluateScenarioHealth(
            fullReadyInput().copy(
                hasMainModel = false,
                accessibility = AccessibilityState.Off,
            ),
        )
        val appOps = result.first { it.id == HealthScenarioId.BackgroundAppOps }
        assertFalse(appOps.ready)
        assertEquals(listOf(HealthMissingItem.MainModel, HealthMissingItem.Accessibility), appOps.missing)
        assertEquals(HealthFixAction.OpenModels, appOps.primaryAction)
    }

    @Test
    fun lockScreenReportsMissingAlarmBatteryAndBlockedCredential() {
        val result = evaluateScenarioHealth(
            fullReadyInput().copy(
                lockScreenAttemptBlocked = true,
                exactAlarmAllowed = false,
                ignoringBatteryOptimizations = false,
            ),
        )
        val lock = result.first { it.id == HealthScenarioId.LockScreenSchedule }
        assertFalse(lock.ready)
        assertEquals(
            listOf(
                HealthMissingItem.LockScreenBlocked,
                HealthMissingItem.ExactAlarm,
                HealthMissingItem.BatteryOptimization,
            ),
            lock.missing,
        )
        assertEquals(HealthFixAction.OpenDuringWork, lock.primaryAction)

        val alarmOnly = evaluateScenarioHealth(fullReadyInput().copy(exactAlarmAllowed = false))
            .first { it.id == HealthScenarioId.LockScreenSchedule }
        assertEquals(HealthFixAction.OpenExactAlarm, alarmOnly.primaryAction)
    }

    @Test
    fun offlineVoiceAndComputerMcpMapToDedicatedFixes() {
        val result = evaluateScenarioHealth(
            fullReadyInput().copy(
                localSpeechReady = false,
                localTtsReady = false,
                mcpEnabled = false,
            ),
        )
        val voice = result.first { it.id == HealthScenarioId.OfflineVoice }
        assertEquals(listOf(HealthMissingItem.OfflineAsr, HealthMissingItem.OfflineTts), voice.missing)
        assertEquals(HealthFixAction.OpenVoiceHub, voice.primaryAction)

        val mcp = result.first { it.id == HealthScenarioId.ComputerMcp }
        assertEquals(listOf(HealthMissingItem.McpDisabled), mcp.missing)
        assertEquals(HealthFixAction.OpenComputerMcp, mcp.primaryAction)
    }
}
