package com.wangzan101.mika.device

/** 生物识别优先的锁屏页(没有密码框、也没有数字键盘)需要一次「用密码解锁」的回退点击。 */
internal object KeyguardReveal {
    data class Bounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width get() = right - left
        val height get() = bottom - top
        val area get() = width.toLong() * height.toLong()
    }

    data class Candidate(val bounds: Bounds, val clickable: Boolean, val digit: Boolean, val viewId: String = "", val label: String = "")

    /**
     * 从 SystemUI 窗口的候选中挑一个最可能是「切换到凭据输入」的点击目标：
     * 1) 优先识别生物识别引导页上的显式凭据切换按钮（按 viewId / 文案语义，排除取消/紧急呼叫/相机等干扰按钮）；
     * 2) 无显式命中时，沿用几何兜底：排除数字键和不可点节点，只留覆盖窗口 [minAreaFraction] 以上的大目标，取面积最大者。
     * 没有符合条件的目标时返回 null——宁可不动，也不乱点。
     */
    fun fallbackTarget(candidates: List<Candidate>, window: Bounds, minAreaFraction: Float): Bounds? =
        fallbackCandidate(candidates, window, minAreaFraction)?.bounds

    fun fallbackCandidate(candidates: List<Candidate>, window: Bounds, minAreaFraction: Float): Candidate? {
        if (!valid(window)) return null
        val eligible = candidates.filter { candidate ->
            candidate.clickable && !candidate.digit && valid(candidate.bounds) &&
                inside(candidate.bounds, window) && !isExcluded(candidate)
        }
        val minExplicitArea = window.area * MIN_EXPLICIT_AREA_FRACTION
        val maxExplicitArea = window.area * MAX_EXPLICIT_AREA_FRACTION
        val explicit = eligible.filter { candidate ->
            val area = candidate.bounds.area.toFloat()
            area >= minExplicitArea && area <= maxExplicitArea && isCredentialButton(candidate)
        }.minByOrNull { it.bounds.area }
        if (explicit != null) return explicit

        val minArea = window.area * minAreaFraction
        val maxArea = window.area * MAX_FALLBACK_AREA_FRACTION
        return eligible
            .filter { candidate ->
                val area = candidate.bounds.area.toFloat()
                area >= minArea && area <= maxArea
            }
            .maxByOrNull { it.bounds.area }
    }

    private fun isExcluded(candidate: Candidate): Boolean {
        val id = candidate.viewId.lowercase()
        val text = candidate.label.lowercase()
        return EXCLUDED_TOKENS.any { token -> token in id || token in text }
    }

    private fun isCredentialButton(candidate: Candidate): Boolean {
        val id = candidate.viewId.lowercase()
        val text = candidate.label.lowercase()
        return CREDENTIAL_VIEW_IDS.any { it in id } || CREDENTIAL_LABELS.any { it in text }
    }

    private const val MIN_EXPLICIT_AREA_FRACTION = 0.002f
    private const val MAX_EXPLICIT_AREA_FRACTION = 0.40f
    private const val MAX_FALLBACK_AREA_FRACTION = 0.85f

    private val EXCLUDED_TOKENS = listOf(
        "sim", "emergency", "紧急", "sos", "cancel", "取消", "dismiss",
        "camera", "phone", "dialer", "flashlight", "torch", "media", "相机", "电话", "手电筒",
    )

    private val CREDENTIAL_VIEW_IDS = listOf(
        "use_pin", "use_password", "use_credential", "biometric_fallback",
        "credential_button", "fallback_button", "button_use_credential", "bouncer",
    )

    private val CREDENTIAL_LABELS = listOf(
        "使用密码", "使用 pin", "使用pin", "密码解锁", "输入密码", "改用密码", "改用 pin", "改用pin",
        "数字密码", "混合密码", "use pin", "use password", "use passcode",
        "enter pin", "enter password", "unlock with pin", "unlock with password",
    )

    fun center(bounds: Bounds): Pair<Int, Int> = (bounds.left + bounds.right) / 2 to (bounds.top + bounds.bottom) / 2

    private fun valid(b: Bounds): Boolean = b.right > b.left && b.bottom > b.top

    private fun inside(b: Bounds, w: Bounds): Boolean = b.left >= w.left && b.top >= w.top &&
        b.right <= w.right && b.bottom <= w.bottom
}
