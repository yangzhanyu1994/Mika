package com.wangzan101.mika.core.run

/** 谁启动这次运行；与单个动作的 Invoker 完全分开。 */
enum class RunOrigin { Ui, Channel, Trigger, Mcp, Child }

/** 用户能否在本次运行中及时处理提问或确认。 */
enum class Attendance { Present, Reachable, Unattended }

data class RunProvenance(
    val origin: RunOrigin = RunOrigin.Ui,
    val attendance: Attendance = Attendance.Present,
    val allowMemoryCapture: Boolean = true,
    /** Set by the host from the persisted trigger, never from user/model arguments. */
    val externalSchedule: Boolean = false,
) {
    val externalRequest: Boolean get() = origin == RunOrigin.Mcp || externalSchedule
    val requiresApprovalChecks: Boolean get() = externalRequest || attendance == Attendance.Unattended
}
