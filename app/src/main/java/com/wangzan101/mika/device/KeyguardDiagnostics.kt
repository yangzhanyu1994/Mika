package com.wangzan101.mika.device

import com.wangzan101.mika.core.device.CredentialKind

/** 锁屏识别诊断只保留系统控件的技术属性;资源名和类名也限制字符与长度,不接纳屏上文字。 */
internal object KeyguardDiagnostics {
    fun name(value: CharSequence?): String = value?.toString().orEmpty().take(160).map { c ->
        if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in "_.\$:/-") c else '_'
    }.joinToString("").ifEmpty { "unknown" }

    fun window(
        index: Int,
        focused: Boolean,
        passwordNodes: Int,
        digits: Int,
        padKeys: Int,
        pinLayout: Boolean,
    ): String = "window[index=$index,focused=$focused,password_nodes=$passwordNodes,digits=$digits," +
        "pad_keys=$padKeys,pin_layout=$pinLayout]"

    /** 凭据页取自哪份列表,以及各份列表的大小:分辨「整份窗口列表为空」「屏号不对」「活动窗口不是 SystemUI」。 */
    fun source(source: String, displayIds: List<Int>, legacyWindows: Int, activeRootPackage: CharSequence?): String =
        "keyguard_source[source=$source,display_ids=${displayIds.joinToString("/").ifEmpty { "none" }}," +
            "legacy_windows=$legacyWindows,active_root=${activeRootPackage?.let(::name) ?: "none"}]"

    fun windowInfo(
        index: Int,
        type: Int,
        packageName: CharSequence?,
        focused: Boolean,
        active: Boolean,
    ): String = "window_info[index=$index,type=$type,package=${name(packageName)},focused=$focused,active=$active]"

    fun probe(matches: Int, detected: CredentialKind?, ready: Boolean): String =
        "credential_probe[matches=$matches,detected=${detected?.name?.lowercase() ?: "none"},ready=$ready]"

    fun field(
        id: CharSequence?,
        className: CharSequence?,
        editable: Boolean,
        numeric: Boolean,
        untyped: Boolean,
        digitPad: Boolean,
        focused: Boolean,
        match: CredentialKind?,
    ): String = "field[id=${name(id)},class=${name(className)},editable=$editable,numeric=$numeric," +
        "untyped=$untyped,digit_pad=$digitPad,focused=$focused,match=${match?.name?.lowercase() ?: "none"}]"

    /** 将解锁失败状态码和脱敏诊断整理为可读中文原因，不含任何凭据或屏上文字。 */
    fun explainFailure(
        status: String,
        storedKind: CredentialKind? = null,
        detectedKind: CredentialKind? = null,
        diagnostics: List<String> = emptyList(),
    ): String? = when (status) {
        "accessibility_unavailable" -> "原因：手机无障碍服务当前未连接，无法识别锁屏页面。"
        "notification_unavailable" -> "原因：通知权限受限，无法启动锁屏运行保护。"
        "helper_unavailable" -> "原因：手机操作助手当前未连接，无法亮屏或输入锁屏凭据。"
        "attempt_blocked" -> "原因：上次自动解锁未成功，系统已锁定重试；请手动解锁一次手机后再试。"
        "credential_required", "credential_unavailable" -> "原因：未检测到可用锁屏凭据，请重新保存锁屏 PIN 或密码。"
        "credential_kind_mismatch" -> {
            val expected = kindLabel(storedKind)
            val actual = kindLabel(detectedKind)
            "原因：已保存的锁屏凭据类型为「$expected」，与当前锁屏页识别到的「$actual」不一致。"
        }
        "wake_failed" -> "原因：未能点亮手机屏幕。"
        "dismiss_failed" -> "原因：未能触发上滑或进入系统解锁界面。"
        "input_failed" -> "原因：系统拒绝向锁屏输入凭据，请确认没有其他浮窗遮挡锁屏。"
        "unlock_failed" -> "原因：已提交解锁但屏幕仍处于锁定状态，请检查保存的锁屏凭据是否与系统一致。"
        "unsupported_keyguard" -> explainUnsupported(diagnostics)
        else -> null
    }

    private fun kindLabel(kind: CredentialKind?): String = when (kind) {
        CredentialKind.Pin -> "数字 PIN"
        CredentialKind.Password -> "密码"
        null -> "未知"
    }

    private fun explainUnsupported(diagnostics: List<String>): String {
        val summary = diagnostics.take(8).joinToString("; ")
        val detail = when {
            "accessibility_unavailable" in diagnostics -> "无障碍服务当前不可用，无法读取锁屏控件"
            "keyguard_not_active" in diagnostics -> "唤醒后未处于标准激活锁屏态"
            diagnostics.any { it == "systemui_windows=0" } -> "未在当前屏幕读取到 SystemUI 锁屏窗口"
            diagnostics.any { it.startsWith("field[") } -> "检测到了锁屏输入框但与当前凭据类型或规则不匹配"
            diagnostics.any { it.contains("pin_layout=false") && it.contains("digits=0") } ->
                "未露出数字键盘或密码输入框（可能仍停留在息屏/生物识别引导页）"
            else -> "未能识别当前厂商锁屏界面控件结构"
        }
        return if (summary.isBlank()) "原因：$detail。" else "原因：$detail（诊断：$summary）。"
    }
}
