package com.wangzan101.mika.ui

import com.wangzan101.mika.R
import com.wangzan101.mika.pocket.PocketGuardManager
import com.wangzan101.mika.i18n.tr
import com.wangzan101.mika.i18n.trPlural
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.wangzan101.mika.settings.ProviderConnection
import android.app.ActivityManager
import android.app.AlarmManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Column
import com.wangzan101.mika.ui.components.EmptyNote
import com.wangzan101.mika.ui.components.MikaDialog
import com.wangzan101.mika.ui.components.SearchField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.wangzan101.mika.BuildConfig
import com.wangzan101.mika.cap.sandbox.SandboxState
import com.wangzan101.mika.capsule.CapsuleMode
import com.wangzan101.mika.core.agent.SpeedFlags
import com.wangzan101.mika.core.cap.sandbox.SandboxStatus
import com.wangzan101.mika.core.model.ModelRole
import com.wangzan101.mika.core.shell.BuiltinShellStatus
import com.wangzan101.mika.record.RunStore
import com.wangzan101.mika.settings.AccessibilityState
import com.wangzan101.mika.settings.FeatureFlags
import com.wangzan101.mika.settings.Prerequisites
import com.wangzan101.mika.settings.Problem
import com.wangzan101.mika.settings.ProviderStore
import com.wangzan101.mika.settings.NetProxyStore
import com.wangzan101.mika.settings.WebFetchConfig
import com.wangzan101.mika.settings.WebFetchSettings
import com.wangzan101.mika.settings.WebSearchConfig
import com.wangzan101.mika.settings.WebSearchSettings
import com.wangzan101.mika.cap.web.WebProxy
import com.wangzan101.mika.settings.SystemStatus
import com.wangzan101.mika.settings.notificationOverview
import com.wangzan101.mika.task.ParallelCapability
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.MikaSwitch
import com.wangzan101.mika.ui.components.PageScaffold
import com.wangzan101.mika.ui.components.RadioRow
import com.wangzan101.mika.ui.components.PillTone
import com.wangzan101.mika.ui.components.RowChevron
import com.wangzan101.mika.ui.components.RowValue
import com.wangzan101.mika.ui.components.StateCard
import com.wangzan101.mika.ui.components.StatusPill
import com.wangzan101.mika.ui.components.TileTone
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.i18n.AppLanguage
import com.wangzan101.mika.telegram.TelegramConnectionState
import com.wangzan101.mika.telegram.ui.TelegramEntryStatus
import com.wangzan101.mika.telegram.ui.TelegramSettingsScreen
import com.wangzan101.mika.wechat.WechatConnectionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val SHIZUKU_SETUP_GUIDE_URL = "https://shizuku.rikka.app/guide/setup/"

/** 设置里能进入的子页面;[Home] 是设置首页,[Advanced] 集中放置连接、维护和工程能力。 */
private enum class SettingsPage { Home, Advanced, VoiceHub, AppAccess, SmsLogin, PhoneOps, Calls, Wechat, Telegram, Discord, Slack, DuringWork, Capsule, Language, AssistantAppearance, Notifications, Location, Recommendations, AppLaunch, Sandbox, Plugins, EnvVars, Recovery, SelfCheck, ComputerAccess, McpServers, Root, Developer, DeviceDirectories, RunStats, Proactive, Backup }

/**
 * 设置页:总状态卡 + 常用 / 我的数据 / 其他。高级与其他只增加一层,各子页返回来时的页面。
 * 模型页由 [onOpenModels]、记忆与数据由 [onOpenMemory]、关于页由 [onOpenAbout] 交给 Activity。
 * 修复动作由 [onFix] 交给 Activity 去做(请求权限、跳转系统设置)。
 */
@Composable
fun SettingsScreen(
    store: ProviderStore,
    status: SystemStatus,
    androidRelease: String,
    onFix: (Fix) -> Unit,
    onBack: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenMemory: (() -> Unit)? = null,
    /** 任务运行里的「自主模式」:当前值和换它的办法。 */
    autonomous: Boolean = false,
    onAutonomous: (Boolean) -> Unit = {},
    /** 查到的新版本号;有它时「关于 Mika」一行写「x 可更新」带红点。 */
    updateVersion: String? = null,
    onOpenAbout: () -> Unit = {},
    /** 外部 MCP server 设置(outbound);为空时不显示入口。 */
    mcpServers: com.wangzan101.mika.settings.McpServerStore? = null,
    onOpenSpeech: () -> Unit = {},
    onOpenVoice: () -> Unit = {},
    /** 人格设置;为空时不显示入口。 */
    onOpenPersonas: (() -> Unit)? = null,
    onOpenBrowser: (() -> Unit)? = null,
    onOpenFiles: (() -> Unit)? = null,
    onOpenMiniApps: () -> Unit = {},
    openPhoneOps: Boolean = false,
    onPhoneOpsOpened: () -> Unit = {},
    openWechat: Boolean = false,
    onWechatOpened: () -> Unit = {},
    openWebSearch: Boolean = false,
    onWebSearchOpened: () -> Unit = {},
) {
    val settingsScroll = rememberScrollState()
    val advancedScroll = rememberScrollState()
    val configs by store.configs.collectAsState()
    val roles by store.roles.collectAsState()
    // 开发者选项里的「看图定位已验证」跟着看图模型(看图用主模型时是主模型那条配置)
    val visionConfig = remember(configs, roles) { store.configFor(ModelRole.Vision) }
    var page by rememberSaveable { mutableStateOf(when {
        openPhoneOps -> SettingsPage.PhoneOps
        openWechat -> SettingsPage.Wechat
        else -> SettingsPage.Home
    }) }
    var voiceHubChild by rememberSaveable { mutableStateOf(false) }
    var explaining by remember { mutableStateOf<Problem?>(null) }
    // 「完全退出」先问一句:任务、胶囊和通知都会停
    var confirmingQuit by remember { mutableStateOf(false) }

    LaunchedEffect(openPhoneOps) {
        if (openPhoneOps) {
            page = SettingsPage.PhoneOps
            onPhoneOpsOpened()
        }
    }
    LaunchedEffect(openWechat) {
        if (openWechat) {
            page = SettingsPage.Wechat
            onWechatOpened()
        }
    }

    fun fix(f: Fix) = when (f) {
        Fix.AddModel -> onOpenModels()
        Fix.OpenPhoneOps -> page = SettingsPage.PhoneOps
        else -> onFix(f)
    }
    val onProblem: (Problem) -> Unit = { p -> StatusCopy.directFix(p)?.let(::fix) ?: run { explaining = p } }

    // 同时操作手机的任务数(手机座位):设备能力按此刻算
    val context = LocalContext.current
    val recommendedTasks = remember { (context.applicationContext as com.wangzan101.mika.MikaApp).recommendedTasks }
    val shellManager = remember { com.wangzan101.mika.cap.phone.PhoneServices.of(context).shellManager }
    val root = remember { shellManager.root }
    val rootState by root.state.collectAsState()
    LaunchedEffect(Unit) { root.refresh() }
    val wechat = remember { (context.applicationContext as com.wangzan101.mika.MikaApp).wechat }
    val wechatState by wechat.state.collectAsState()
    val telegram = remember { (context.applicationContext as com.wangzan101.mika.MikaApp).telegram }
    val telegramState by telegram.state.collectAsState()
    val discord = remember { (context.applicationContext as com.wangzan101.mika.MikaApp).discord }
    val slack = remember { (context.applicationContext as com.wangzan101.mika.MikaApp).slack }
    val flags = remember { FeatureFlags.get(context) }
    var personalStart by remember { mutableStateOf(flags.personalStart()) }
    var splashSkip by remember { mutableStateOf(flags.splashSkip()) }
    var parallelMax by remember { mutableIntStateOf(flags.parallelMax()) }
    var keepScreenOn by remember { mutableStateOf(flags.keepScreenOn()) }
    val pocketPrefs = remember(context) { context.getSharedPreferences(PocketGuardManager.PREFS, 0) }
    var pocketGuard by remember { mutableStateOf(pocketPrefs.getBoolean(PocketGuardManager.ENABLED, false)) }
    var pocketCompletionLock by remember { mutableStateOf(pocketPrefs.getBoolean(PocketGuardManager.LOCK_ON_COMPLETION, false)) }
    var showTaskCost by remember { mutableStateOf(flags.showTaskCost()) }
    var triggerRunMinutes by remember { mutableStateOf(flags.triggerRunMinutes()) }
    var muteTarget by remember { mutableStateOf(flags.muteTarget()) }
    var animationsOff by remember { mutableStateOf(flags.animationsOffInTasks()) }
    var operatingPace by remember { mutableStateOf(flags.operatingPace()) }
    var stepLimit by remember { mutableStateOf(flags.taskStepLimit()) }
    var tokenBudget by remember { mutableStateOf(flags.taskTokenBudget()) }
    var selfConfig by remember { mutableStateOf(flags.selfConfig()) }
    var selfOperate by remember { mutableStateOf(flags.selfOperate()) }
    var deviceFiles by remember { mutableStateOf(flags.deviceFiles()) }
    var pipOperate by remember { mutableStateOf(flags.pipOperate()) }
    var externalSchedule by remember { mutableStateOf(flags.externalSchedule()) }
    var capsuleMode by remember { mutableStateOf(flags.capsuleMode()) }
    var capsuleIdleOpacity by remember { mutableStateOf(flags.capsuleIdleOpacity()) }
    var capsuleCardScale by remember { mutableStateOf(flags.capsuleCardScale()) }
    var capsuleTap by remember { mutableStateOf(flags.capsuleTapAction()) }
    // 换语言时界面会重建,这里每次进来读一次即可
    val language = remember { AppLanguage.current(context) }
    var speed by remember { mutableStateOf(flags.speedFlags()) }
    val scope = rememberCoroutineScope()
    val sandboxStatus by remember { SandboxState.get(context) }.status.collectAsState()
    // 网络代理:只在这里改;读设置要解密、看浏览器支不支持要加载 WebView,都放到后台
    val proxies = remember { NetProxyStore.get(context) }
    var proxy by remember { mutableStateOf<String?>(null) }
    var browserProxy by remember { mutableStateOf<WebProxy.Mode?>(null) }
    var editingProxy by remember { mutableStateOf(false) }
    LaunchedEffect(proxy) {
        if (proxy == null) proxy = withContext(Dispatchers.IO) { proxies.get() }
        browserProxy = withContext(Dispatchers.IO) { WebProxy.mode() }
    }
    val searchSettings = remember { WebSearchSettings.get(context) }
    var webSearch by remember { mutableStateOf<WebSearchConfig?>(null) }
    var editingSearch by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { webSearch = withContext(Dispatchers.IO) { searchSettings.get() } }
    LaunchedEffect(openWebSearch, webSearch != null) {
        if (openWebSearch && webSearch != null) {
            editingSearch = true
            onWebSearchOpened()
        }
    }
    val fetchSettings = remember { WebFetchSettings.get(context) }
    var webFetch by remember { mutableStateOf<WebFetchConfig?>(null) }
    var editingFetch by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { webFetch = withContext(Dispatchers.IO) { fetchSettings.get() } }
    val mcp = remember { (context.applicationContext as com.wangzan101.mika.MikaApp).mcp }
    val mcpNetworkOn by mcp.settings.enabled.collectAsState()
    val mcpUsbOn by mcp.usb.enabled.collectAsState()
    val mcpOn = mcpNetworkOn || mcpUsbOn
    val pluginRegistry = remember { (context.applicationContext as com.wangzan101.mika.MikaApp).plugins }
    val pluginRecords by pluginRegistry.plugins.collectAsState()
    val parallel = ParallelSetting(
        parallelMax,
        ParallelCapability.detect(
            status.sdkInt, context.getSystemService(ActivityManager::class.java).isLowRamDevice, parallelMax,
        ),
    )
    val mikaApp = context.applicationContext as com.wangzan101.mika.MikaApp
    val deviceAccessConfig by mikaApp.deviceAccess.settings.config.collectAsState()
    val localSpeechReady = com.wangzan101.mika.voice.LocalSpeechModels.isReady(context)
    val localTtsReady = com.wangzan101.mika.voice.LocalTtsModels.isReady(context)
    val exactAlarmAllowed = remember(status) {
        if (Build.VERSION.SDK_INT >= 31) {
            runCatching { context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true }.getOrDefault(true)
        } else true
    }
    val ignoringBattery = remember(status) {
        runCatching { context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true }.getOrDefault(true)
    }
    val scenarios = remember(
        status, roles.main, deviceAccessConfig, exactAlarmAllowed, ignoringBattery, localSpeechReady, localTtsReady, mcpOn,
    ) {
        evaluateScenarioHealth(
            HealthCheckInput(
                sdkInt = status.sdkInt,
                hasMainModel = roles.main != null,
                builtinShell = status.builtinShell,
                accessibility = status.accessibility,
                notificationsAllowed = status.notificationsAllowed,
                lockScreenLocalEnabled = deviceAccessConfig.localEnabled,
                lockScreenCredentialConfigured = deviceAccessConfig.kind != null,
                lockScreenAttemptBlocked = deviceAccessConfig.blocked,
                exactAlarmAllowed = exactAlarmAllowed,
                ignoringBatteryOptimizations = ignoringBattery,
                localSpeechReady = localSpeechReady,
                localTtsReady = localTtsReady,
                mcpEnabled = mcpOn,
            ),
        )
    }
    val handleHealthAction: (HealthFixAction) -> Unit = { action ->
        when (action) {
            HealthFixAction.OpenModels -> onOpenModels()
            HealthFixAction.OpenPhoneOps -> page = SettingsPage.PhoneOps
            HealthFixAction.OpenDuringWork -> page = SettingsPage.DuringWork
            HealthFixAction.OpenExactAlarm -> {
                val pkgUri = Uri.fromParts("package", context.packageName, null)
                val target = if (Build.VERSION.SDK_INT >= 31) {
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkgUri)
                } else {
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
                }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(target) }.onFailure {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
            }
            HealthFixAction.OpenBatterySettings -> {
                val pkgUri = Uri.fromParts("package", context.packageName, null)
                val target = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(target) }.onFailure {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
            }
            HealthFixAction.OpenNotifications -> fix(Fix.AllowNotifications)
            HealthFixAction.OpenVoiceHub -> page = SettingsPage.VoiceHub
            HealthFixAction.OpenComputerMcp -> page = SettingsPage.ComputerAccess
        }
    }

    // 开发者选项只在调试版和性能测试版里列出:发布版的各开关按评测结果统一定默认值
    val toHome = { voiceHubChild = false; page = SettingsPage.Home }
    val toAdvanced = { page = SettingsPage.Advanced }
    val back = {
        page = when (page) {
            SettingsPage.RunStats, SettingsPage.DeviceDirectories -> SettingsPage.Developer
            SettingsPage.Proactive -> SettingsPage.Home
            SettingsPage.SelfCheck -> SettingsPage.Recovery
            SettingsPage.Calls, SettingsPage.Notifications -> if (voiceHubChild) {
                voiceHubChild = false
                SettingsPage.VoiceHub
            } else {
                SettingsPage.Home
            }
            SettingsPage.Sandbox, SettingsPage.Recovery, SettingsPage.ComputerAccess,
            SettingsPage.McpServers, SettingsPage.Root, SettingsPage.Developer, SettingsPage.EnvVars -> SettingsPage.Advanced
            else -> SettingsPage.Home
        }
    }

    if (page != SettingsPage.Home) BackHandler { back() }

    val basicGroup = stringResource(R.string.settings_basic)
    val privacyGroup = stringResource(R.string.settings_privacy)
    val prefsGroup = stringResource(R.string.settings_group_preferences)
    val otherGroup = stringResource(R.string.settings_other)
    val advancedGroup = stringResource(R.string.settings_advanced)
    val searchEntries = buildList {
        add(SettingsSearchEntry("models", stringResource(R.string.settings_model), stringResource(R.string.settings_model_sub), basicGroup, listOf("model", "provider", "token", "usage", "api", "key", "模型", "用量", "服务商"), MikaIcons.Spark, TileTone.Accent, onOpenModels))
        add(SettingsSearchEntry("voice-hub", stringResource(R.string.voice_hub_title), stringResource(R.string.voice_hub_sub), basicGroup, listOf("voice", "speech", "asr", "tts", "offline", "sensevoice", "kokoro", "melotts", "语音", "播报", "离线", "朗读"), MikaIcons.Sound, TileTone.Accent) { page = SettingsPage.VoiceHub })
        add(SettingsSearchEntry("speech-asr", stringResource(R.string.voice_hub_asr_title), stringResource(R.string.role_speech_what), basicGroup, listOf("asr", "speech", "sensevoice", "mic", "离线识别", "语音转文字", "转写"), MikaIcons.Mic, TileTone.Accent, onOpenSpeech))
        add(SettingsSearchEntry("voice-tts", stringResource(R.string.voice_hub_tts_title), stringResource(R.string.role_voice_what), basicGroup, listOf("tts", "kokoro", "melo", "read", "朗读", "声音", "离线朗读", "试听"), MikaIcons.Sound, TileTone.Accent, onOpenVoice))
        add(SettingsSearchEntry("calls", stringResource(R.string.calls_title), stringResource(R.string.calls_entry_sub), basicGroup, listOf("call", "phone", "doubao", "来电", "通话", "电话"), MikaIcons.Phone, TileTone.Ok) { voiceHubChild = false; page = SettingsPage.Calls })
        add(SettingsSearchEntry("wechat", stringResource(R.string.wechat_title), stringResource(R.string.wechat_settings_sub), basicGroup, listOf("wechat", "微信"), MikaIcons.Chats, TileTone.Ok) { page = SettingsPage.Wechat })
        add(SettingsSearchEntry("telegram", stringResource(R.string.telegram_title), "", basicGroup, listOf("telegram", "tg", "电报"), MikaIcons.Message, TileTone.Accent) { page = SettingsPage.Telegram })
        add(SettingsSearchEntry("discord", stringResource(R.string.discord_title), "", basicGroup, listOf("discord", "dc"), MikaIcons.Message, TileTone.Accent) { page = SettingsPage.Discord })
        add(SettingsSearchEntry("slack", stringResource(R.string.slack_title), "", basicGroup, listOf("slack"), MikaIcons.Message, TileTone.Accent) { page = SettingsPage.Slack })
        add(SettingsSearchEntry("phone-ops", stringResource(R.string.settings_row_a11y), stringResource(R.string.settings_a11y_sub), privacyGroup, listOf("a11y", "accessibility", "shizuku", "adb", "wireless", "无障碍", "无线调试", "手机操作", "助手"), MikaIcons.Hand, TileTone.Ok) { page = SettingsPage.PhoneOps })
        onOpenBrowser?.let { open ->
            add(SettingsSearchEntry("browser", stringResource(R.string.drawer_browser), "", privacyGroup, listOf("browser", "web", "login", "浏览器", "网页"), MikaIcons.Globe, TileTone.Neutral, open))
        }
        onOpenFiles?.let { open ->
            add(SettingsSearchEntry("files", stringResource(R.string.file_library_title), "", privacyGroup, listOf("file", "workspace", "文件"), MikaIcons.Paperclip, TileTone.Neutral, open))
        }
        add(SettingsSearchEntry("location", stringResource(R.string.location_title), stringResource(R.string.location_row_sub), privacyGroup, listOf("location", "gps", "位置", "定位"), MikaIcons.Location, TileTone.Ok) { page = SettingsPage.Location })
        add(SettingsSearchEntry("notifications", StatusCopy.NOTIFICATIONS, stringResource(R.string.settings_notif_sub), privacyGroup, listOf("notification", "quiet", "alarm", "通知", "免打扰", "频道", "闹钟"), MikaIcons.Bell, TileTone.Warn) { voiceHubChild = false; page = SettingsPage.Notifications })
        add(SettingsSearchEntry("app-access", stringResource(R.string.appaccess_title), stringResource(R.string.appaccess_row_sub), privacyGroup, listOf("app", "permission", "应用权限", "隐私"), MikaIcons.Shield, TileTone.Warn) { page = SettingsPage.AppAccess })
        add(SettingsSearchEntry("capsule", stringResource(R.string.settings_row_overlay), CapsuleSettingsCopy.SUBTITLE, privacyGroup, listOf("capsule", "overlay", "floating", "悬浮胶囊", "悬浮窗口"), MikaIcons.Screens, TileTone.Accent) { page = SettingsPage.Capsule })
        add(SettingsSearchEntry("proactive", stringResource(R.string.proactive_title), stringResource(R.string.proactive_entry_sub), prefsGroup, listOf("proactive", "scene", "主动", "场景"), MikaIcons.Bolt, TileTone.Accent) { page = SettingsPage.Proactive })
        onOpenPersonas?.let { open ->
            add(SettingsSearchEntry("persona", stringResource(R.string.persona_title), stringResource(R.string.persona_sub), prefsGroup, listOf("persona", "人格", "人设"), MikaIcons.User, TileTone.Accent, open))
        }
        add(SettingsSearchEntry("miniapps", stringResource(R.string.miniapp_flag_title), "", prefsGroup, listOf("miniapp", "mini app", "小应用"), MikaIcons.Apps, TileTone.Accent, onOpenMiniApps))
        add(SettingsSearchEntry("during-work", stringResource(R.string.settings_row_run), stringResource(R.string.settings_during_work_sub), prefsGroup, listOf("lock", "keyguard", "pin", "autonomous", "pace", "budget", "animation", "锁屏", "息屏", "解锁", "凭据", "自主", "节奏", "动画", "系统动画", "执行方式", "任务运行"), MikaIcons.Sliders, TileTone.Warn) { page = SettingsPage.DuringWork })
        add(SettingsSearchEntry("language", stringResource(R.string.settings_language_appearance), "", prefsGroup, listOf("language", "theme", "dark", "aurora", "语言", "主题", "深色", "浅色", "外观"), MikaIcons.Moon, TileTone.Neutral) { page = SettingsPage.Language })
        add(SettingsSearchEntry("assistant-appearance", stringResource(R.string.assistant_appearance), "", prefsGroup, listOf("assistant", "overlay", "avatar", "助手外观"), MikaIcons.Eye, TileTone.Accent) { page = SettingsPage.AssistantAppearance })
        add(SettingsSearchEntry("recommendations", stringResource(R.string.recommendations_title), stringResource(R.string.recommendations_sub), prefsGroup, listOf("recommend", "推荐"), MikaIcons.Bookmark, TileTone.Neutral) { page = SettingsPage.Recommendations })
        add(SettingsSearchEntry("app-launch", stringResource(R.string.app_launch_title), stringResource(R.string.app_launch_sub), prefsGroup, listOf("launch", "startup", "应用启动"), MikaIcons.Apps, TileTone.Neutral) { page = SettingsPage.AppLaunch })
        add(SettingsSearchEntry("sms-login", stringResource(R.string.sms_login_title), stringResource(R.string.sms_login_default_off), prefsGroup, listOf("sms", "otp", "短信", "验证码"), MikaIcons.Lock, TileTone.Warn) { page = SettingsPage.SmsLogin })
        add(SettingsSearchEntry("splash-skip", stringResource(R.string.settings_splash_skip), stringResource(R.string.settings_splash_skip_sub), prefsGroup, listOf("splash", "ad", "skip", "开屏", "广告", "跳过"), MikaIcons.Phone, TileTone.Neutral) {
            val next = !splashSkip
            flags.setSplashSkip(next)
            splashSkip = next
        })
        onOpenMemory?.let { open ->
            add(SettingsSearchEntry("memory", stringResource(R.string.settings_memory_data), stringResource(R.string.settings_memory_sub), otherGroup, listOf("memory", "graph", "skill", "记忆", "知识图谱", "技能"), MikaIcons.Heart, TileTone.Accent, open))
        }
        add(SettingsSearchEntry("backup", stringResource(R.string.backup_title), stringResource(R.string.backup_sub), otherGroup, listOf("backup", "export", "import", "备份", "导出", "恢复"), MikaIcons.Download, TileTone.Neutral) { page = SettingsPage.Backup })
        add(SettingsSearchEntry("about", stringResource(R.string.settings_about), "", otherGroup, listOf("about", "version", "update", "关于", "版本", "更新"), MikaIcons.Info, TileTone.Neutral, onOpenAbout))
        add(SettingsSearchEntry("proxy", NetProxyCopy.TITLE, stringResource(R.string.net_proxy_row_sub), advancedGroup, listOf("proxy", "http", "socks", "代理", "网络代理"), MikaIcons.Link, TileTone.Neutral) { editingProxy = true })
        add(SettingsSearchEntry("web-search", stringResource(R.string.web_search_title), stringResource(R.string.web_search_row_sub), advancedGroup, listOf("search", "联网搜索"), MikaIcons.Globe, TileTone.Neutral) { editingSearch = true })
        add(SettingsSearchEntry("web-fetch", stringResource(R.string.web_fetch_title), stringResource(R.string.web_fetch_row_sub), advancedGroup, listOf("fetch", "网页读取"), MikaIcons.Doc, TileTone.Neutral) { editingFetch = true })
        add(SettingsSearchEntry("sandbox", stringResource(R.string.settings_sandbox), "", advancedGroup, listOf("sandbox", "linux", "alpine", "沙箱", "计算环境"), MikaIcons.Terminal, TileTone.Neutral) { page = SettingsPage.Sandbox })
        add(SettingsSearchEntry("plugins", stringResource(R.string.plugins_title), "", advancedGroup, listOf("plugin", "插件"), MikaIcons.Spark, TileTone.Accent) { page = SettingsPage.Plugins })
        add(SettingsSearchEntry("env-vars", stringResource(R.string.env_vars_title), "", advancedGroup, listOf("env", "环境变量"), MikaIcons.Code, TileTone.Neutral) { page = SettingsPage.EnvVars })
        add(SettingsSearchEntry("computer-mcp", stringResource(R.string.mcp_title), "", advancedGroup, listOf("mcp", "port", "usb", "computer", "端口", "电脑", "连接电脑"), MikaIcons.Desktop, TileTone.Ok) { page = SettingsPage.ComputerAccess })
        if (mcpServers != null) {
            add(SettingsSearchEntry("mcp-servers", stringResource(R.string.mcp_servers_title), "", advancedGroup, listOf("mcp", "server", "服务器"), MikaIcons.Link, TileTone.Neutral) { page = SettingsPage.McpServers })
        }
        if (status.sdkInt >= Prerequisites.MIN_SDK) {
            add(SettingsSearchEntry("recovery", stringResource(R.string.settings_recovery), "", advancedGroup, listOf("recovery", "battery", "repair", "自检", "恢复", "修复", "电池"), MikaIcons.Wrench, TileTone.Warn) { page = SettingsPage.Recovery })
        }
        add(SettingsSearchEntry("developer", stringResource(R.string.settings_developer), "", advancedGroup, listOf("developer", "eval", "grounding", "开发者"), MikaIcons.Code, TileTone.Neutral) { page = SettingsPage.Developer })
    }

    val visiblePage = when {
        page == SettingsPage.Root && !rootState.suPresent -> SettingsPage.Advanced
        else -> page
    }
    when (visiblePage) {
        SettingsPage.Home -> SettingsContent(
            status = status, androidRelease = androidRelease,
            mainModel = roles.main?.let { id -> configs.firstOrNull { it.id == id } }?.let(ProviderConnection::displayName),
            onBack = onBack, onProblem = onProblem, onOpenModels = onOpenModels,
            onOpenPhoneOps = { page = SettingsPage.PhoneOps },
            onOpenCalls = { voiceHubChild = false; page = SettingsPage.Calls },
            onOpenVoiceHub = { page = SettingsPage.VoiceHub },
            scenarios = scenarios,
            onHealthAction = handleHealthAction,
            searchEntries = searchEntries,
            wechatState = wechatState, wechatBound = wechat.store.account() != null,
            onOpenWechat = { page = SettingsPage.Wechat },
            telegramState = telegramState, telegramBound = telegram.store.account() != null,
            onOpenTelegram = { page = SettingsPage.Telegram },
            discord = discord,
            onOpenDiscord = { page = SettingsPage.Discord },
            slack = slack,
            onOpenSlack = { page = SettingsPage.Slack },
            onOpenAppAccess = { page = SettingsPage.AppAccess },
            onOpenBrowser = onOpenBrowser,
            onOpenFiles = onOpenFiles,
            onOpenMiniApps = onOpenMiniApps,
            onOpenSmsLogin = { page = SettingsPage.SmsLogin },
            onOpenDuringWork = { page = SettingsPage.DuringWork },
            capsuleMode = capsuleMode, onOpenCapsule = { page = SettingsPage.Capsule },
            onOpenNotifications = { voiceHubChild = false; page = SettingsPage.Notifications },
            onOpenLocation = { page = SettingsPage.Location },
            language = language, onOpenLanguage = { page = SettingsPage.Language },
            onOpenAssistantAppearance = { page = SettingsPage.AssistantAppearance },
            scrollState = settingsScroll,
            personalStart = personalStart,
            onPersonalStart = { flags.setPersonalStart(it); personalStart = it },
            splashSkip = splashSkip,
            onSplashSkip = { flags.setSplashSkip(it); splashSkip = it },
            onOpenMemory = onOpenMemory,
            onOpenBackup = { page = SettingsPage.Backup },
            onOpenRecommendations = { page = SettingsPage.Recommendations },
            onOpenAppLaunch = { page = SettingsPage.AppLaunch },
            onOpenProactive = { page = SettingsPage.Proactive },
            onOpenPersonas = onOpenPersonas,
            onOpenAdvanced = { page = SettingsPage.Advanced },
            versionName = BuildConfig.VERSION_NAME, updateVersion = updateVersion, onOpenAbout = onOpenAbout,
            onQuit = { confirmingQuit = true },
        )
        SettingsPage.VoiceHub -> VoiceHubScreen(
            status = status,
            onBack = toHome,
            onOpenSpeech = onOpenSpeech,
            onOpenVoice = onOpenVoice,
            onOpenCalls = { voiceHubChild = true; page = SettingsPage.Calls },
            onOpenNotifications = { voiceHubChild = true; page = SettingsPage.Notifications },
        )
        SettingsPage.Advanced -> AdvancedSettingsContent(
            scrollState = advancedScroll,
            proxy = proxy, proxyNote = proxy?.let { NetProxyCopy.subtitle(it, browserProxy) }, onOpenProxy = { editingProxy = true },
            webSearch = webSearch, onOpenWebSearch = { editingSearch = true },
            webFetch = webFetch, onOpenWebFetch = { editingFetch = true },
            sandbox = sandboxStatus, onOpenSandbox = { page = SettingsPage.Sandbox },
            pluginsCount = pluginRecords.size, onOpenPlugins = { page = SettingsPage.Plugins },
            onOpenEnvVars = { page = SettingsPage.EnvVars },
            showRecovery = status.sdkInt >= Prerequisites.MIN_SDK, onOpenRecovery = { page = SettingsPage.Recovery },
            computerAccess = mcpOn, onOpenComputerAccess = { page = SettingsPage.ComputerAccess },
            mcpServersCount = mcpServers?.servers?.value?.size, onOpenMcpServers = { page = SettingsPage.McpServers },
            showRoot = rootState.suPresent, rootCommands = rootState.commands, onOpenRoot = { page = SettingsPage.Root },
            showDeveloper = true, onOpenDeveloper = { page = SettingsPage.Developer },
            onOpenProactive = { page = SettingsPage.Proactive },
            onBack = toHome,
        )
        SettingsPage.AppAccess -> AppAccessScreen(onBack = toHome)
        SettingsPage.SmsLogin -> SmsLoginSettingsScreen(onBack = toHome)
        SettingsPage.Wechat -> WechatSettingsScreen(wechat, onBack = toHome)
        SettingsPage.Telegram -> TelegramSettingsScreen(telegram, onBack = toHome)
        SettingsPage.Discord -> com.wangzan101.mika.discord.ui.DiscordSettingsScreen(discord, onBack = toHome)
        SettingsPage.Slack -> com.wangzan101.mika.slack.ui.SlackSettingsScreen(slack, onBack = toHome)
        SettingsPage.PhoneOps -> PhoneOpsScreen(
            status, androidRelease, onProblem,
            onRepair = { onFix(Fix.RepairPhoneHelper) }, onUnpair = { onFix(Fix.UnpairPhoneHelper) }, onBack = toHome,
            onSelectTransport = { shellManager.engine.selectTransport(it) },
            onGrantShizuku = {
                if (!shellManager.shizuku.openGrantPermissionOrApp(context)) {
                    openInBrowser(context, SHIZUKU_SETUP_GUIDE_URL)
                }
            },
            onOpenShizukuGuide = { openInBrowser(context, SHIZUKU_SETUP_GUIDE_URL) },
            onRefreshShizuku = { shellManager.refreshShizukuAsync() },
        )
        SettingsPage.Calls -> {
            val app = context.applicationContext as com.wangzan101.mika.MikaApp
            CallSettingsScreen(app.calls, onBack = back, voice = app.voice, onPickSpeech = onOpenSpeech)
        }
        SettingsPage.Notifications -> NotificationsScreen(status, onFix = ::fix, onBack = back)
        SettingsPage.Location -> com.wangzan101.mika.ui.LocationSettingsScreen(onBack = back)
        SettingsPage.DuringWork -> DuringWorkScreen(
            keepScreenOn, onKeepScreenOn = { flags.setKeepScreenOn(it); keepScreenOn = it },
            muteTarget, onMuteTarget = { flags.setMuteTarget(it); muteTarget = it },
            parallel, onParallelMax = { flags.setParallelMax(it); parallelMax = it }, onBack = toHome,
            autonomous = autonomous, onAutonomous = onAutonomous,
            animationsOff = animationsOff, onAnimationsOff = { flags.setAnimationsOffInTasks(it); animationsOff = it },
            operatingPace = operatingPace, onOperatingPace = { flags.setOperatingPace(it); operatingPace = it },
            stepLimit = stepLimit, onStepLimit = { flags.setTaskStepLimit(it); stepLimit = it },
            showTaskCost = showTaskCost, onShowTaskCost = { flags.setShowTaskCost(it); showTaskCost = it },
            triggerRunMinutes = triggerRunMinutes, onTriggerRunMinutes = { flags.setTriggerRunMinutes(it); triggerRunMinutes = it },
            pocketGuard = pocketGuard, onPocketGuard = {
                pocketPrefs.edit().putBoolean(PocketGuardManager.ENABLED, it).apply()
                pocketGuard = it
            },
            pocketCompletionLock = pocketCompletionLock, onPocketCompletionLock = {
                pocketPrefs.edit().putBoolean(PocketGuardManager.LOCK_ON_COMPLETION, it).apply()
                pocketCompletionLock = it
            },
            tokenBudget = tokenBudget, onTokenBudget = { flags.setTaskTokenBudget(it); tokenBudget = it },
            selfConfig = selfConfig, onSelfConfig = { flags.setSelfConfig(it); selfConfig = it },
            selfOperate = selfOperate, onSelfOperate = { flags.setSelfOperate(it); selfOperate = it },
            pipOperate = pipOperate, onPipOperate = { flags.setPipOperate(it); pipOperate = it },
            externalSchedule = externalSchedule, onExternalSchedule = { flags.setExternalSchedule(it); externalSchedule = it },
            deviceSettings = (context.applicationContext as com.wangzan101.mika.MikaApp).deviceAccess.settings,
            deviceAccess = (context.applicationContext as com.wangzan101.mika.MikaApp).deviceAccess.access,
        )
        SettingsPage.AssistantAppearance -> AssistantAppearanceScreen(onBack = toHome)
        SettingsPage.Language -> LanguageScreen(language, onLanguage = { AppLanguage.set(context, it) }, onBack = toHome)
        SettingsPage.Recommendations -> RecommendedTasksScreen(recommendedTasks, onBack = toHome)
        SettingsPage.AppLaunch -> AppLaunchPrefsScreen(onBack = toHome)
        SettingsPage.Capsule -> CapsuleScreen(
            capsuleMode, onMode = { flags.setCapsuleMode(it); capsuleMode = it }, onBack = toHome,
            idleOpacity = capsuleIdleOpacity,
            onIdleOpacity = { flags.setCapsuleIdleOpacity(it); capsuleIdleOpacity = it },
            cardScale = capsuleCardScale,
            onCardScale = { flags.setCapsuleCardScale(it); capsuleCardScale = it },
            tapAction = capsuleTap,
            onTapAction = { flags.setCapsuleTapAction(it); capsuleTap = it },
        )
        SettingsPage.Plugins -> PluginsScreen(pluginRegistry, onBack = toHome)
        SettingsPage.EnvVars -> EnvVarSettingsScreen(remember { com.wangzan101.mika.settings.EnvVarStore.get(context) }, onBack = toAdvanced)
        SettingsPage.Sandbox -> SandboxScreen(onBack = toAdvanced)
        SettingsPage.Recovery -> RecoveryScreen(onBack = toAdvanced, onOpenSelfCheck = { page = SettingsPage.SelfCheck })
        SettingsPage.SelfCheck -> SelfCheckScreen(status, onBack = back)
        SettingsPage.ComputerAccess -> McpScreen(mcp, onBack = toAdvanced)
        SettingsPage.McpServers -> mcpServers?.let { McpServersScreen(it, onBack = toAdvanced) }
        SettingsPage.Root -> RootScreen(helperRow = status.sdkInt >= Prerequisites.MIN_SDK, onBack = toAdvanced)
        SettingsPage.Developer -> DeveloperOptionsScreen(
            speed, onSpeed = { flags.setSpeed(it); speed = it }, onBack = toAdvanced,
            deviceFiles = deviceFiles, onDeviceFiles = { flags.setDeviceFiles(it); deviceFiles = it },
            grounding = visionConfig?.let { GroundingSetting(it.model, it.capabilities.groundingVerified) },
            onGrounding = { verified -> scope.launch { withContext(Dispatchers.IO) { store.setVisionGroundingVerified(verified) } } },
            onOpenRunStats = if (com.wangzan101.mika.record.DetailedTraces.supportedBuild) ({ page = SettingsPage.RunStats }) else null,
            onDeviceDirectories = { page = SettingsPage.DeviceDirectories },
        )
        SettingsPage.DeviceDirectories -> DeviceDirectoriesScreen(
            remember { com.wangzan101.mika.settings.DeviceDirectoryStore.get(context) },
            remember { com.wangzan101.mika.cap.phone.PhoneServices.of(context).hub },
            onBack = { page = SettingsPage.Developer },
        )
        SettingsPage.RunStats -> RunStatsScreen(remember { RunStore(context).metrics }, onBack = back)
        SettingsPage.Proactive -> com.wangzan101.mika.proactive.ProactiveScreen(onBack = back)
        SettingsPage.Backup -> BackupScreen(onBack = toHome)
    }

    if (editingProxy) NetProxyDialog(
        initial = proxy.orEmpty(),
        onDismiss = { editingProxy = false },
        onSave = { v ->
            scope.launch {
                withContext(Dispatchers.IO) { proxies.set(v) }
                proxy = v.trim()
                editingProxy = false
            }
        },
    )

    if (editingSearch) WebSearchDialog(
        initial = webSearch ?: WebSearchConfig(),
        onDismiss = { editingSearch = false },
        onSave = { config ->
            scope.launch {
                withContext(Dispatchers.IO) { searchSettings.set(config) }
                webSearch = searchSettings.get()
                editingSearch = false
            }
        },
    )

    if (editingFetch) WebFetchDialog(
        initial = webFetch ?: WebFetchConfig(),
        onDismiss = { editingFetch = false },
        onSave = { config ->
            scope.launch {
                withContext(Dispatchers.IO) { fetchSettings.set(config) }
                webFetch = fetchSettings.get()
                editingFetch = false
            }
        },
    )

    explaining?.let { p ->
        val e = StatusCopy.explain(p, androidRelease)
        MikaDialog(
            onDismissRequest = { explaining = null },
            title = { Text(e.title) },
            text = {
                Column {
                    Text(e.body)
                    e.secondaryAction?.let { (label, destination) ->
                        TextButton(onClick = {
                            explaining = null
                            fix(destination)
                        }) { Text(label) }
                    }
                }
            },
            confirmButton = {
                if (e.action != null && e.fix != null) {
                    TextButton({ explaining = null; fix(e.fix) }) { Text(e.action) }
                } else {
                    TextButton({ explaining = null }) { Text(stringResource(R.string.ok_got_it)) }
                }
            },
            dismissButton = if (e.fix != null) ({ TextButton({ explaining = null }) { Text(stringResource(R.string.cancel)) } }) else null,
        )
    }

    if (confirmingQuit) {
        MikaDialog(
            onDismissRequest = { confirmingQuit = false },
            title = { Text(stringResource(R.string.quit_title)) },
            text = { Text(stringResource(R.string.quit_confirm_body)) },
            confirmButton = {
                TextButton({ confirmingQuit = false; com.wangzan101.mika.quit.MikaQuit.quit(context) }) {
                    Text(stringResource(R.string.quit_confirm_action), color = MikaTheme.colors.bad)
                }
            },
            dismissButton = { TextButton({ confirmingQuit = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** 不带状态的设置首页,便于测试。首页只列常用入口,高级能力统一从 [onOpenAdvanced] 进入。 */
@Composable
fun SettingsContent(
    status: SystemStatus,
    androidRelease: String,
    /** 当前主模型的名字;没有可用的主模型时为空。 */
    mainModel: String?,
    onBack: () -> Unit,
    onProblem: (Problem) -> Unit,
    onOpenModels: () -> Unit,
    onOpenPhoneOps: () -> Unit = {},
    onOpenCalls: () -> Unit = {},
    wechatState: WechatConnectionState = WechatConnectionState.NeedsBinding,
    wechatBound: Boolean = false,
    onOpenWechat: () -> Unit = {},
    telegramState: TelegramConnectionState = TelegramConnectionState.NeedsBinding,
    telegramBound: Boolean = false,
    onOpenTelegram: () -> Unit = {},
    discord: com.wangzan101.mika.discord.DiscordRuntime? = null,
    onOpenDiscord: () -> Unit = {},
    slack: com.wangzan101.mika.slack.SlackRuntime? = null,
    onOpenSlack: () -> Unit = {},
    onOpenAppAccess: () -> Unit = {},
    onOpenSmsLogin: () -> Unit = {},
    onOpenDuringWork: () -> Unit = {},
    /** 悬浮胶囊此刻的选择,写在「悬浮胶囊」一行的右边。 */
    capsuleMode: CapsuleMode = CapsuleMode.DEFAULT,
    onOpenCapsule: () -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    onOpenLocation: () -> Unit = {},
    /** 此刻选的界面语言,写在「语言与外观」一行的右边。 */
    language: AppLanguage = AppLanguage.System,
    onOpenLanguage: () -> Unit = {},
    onOpenMemory: (() -> Unit)? = null,
    onOpenBackup: (() -> Unit)? = null,
    onOpenRecommendations: () -> Unit = {},
    onOpenAppLaunch: () -> Unit = {},
    onOpenProactive: (() -> Unit)? = null,
    onOpenPersonas: (() -> Unit)? = null,
    onOpenBrowser: (() -> Unit)? = null,
    onOpenFiles: (() -> Unit)? = null,
    onOpenMiniApps: () -> Unit = {},
    onOpenAdvanced: () -> Unit = {},
    versionName: String = "",
    updateVersion: String? = null,
    onOpenAbout: () -> Unit = {},
    personalStart: Boolean = false,
    onPersonalStart: ((Boolean) -> Unit)? = null,
    splashSkip: Boolean = true,
    onSplashSkip: ((Boolean) -> Unit)? = null,
    onQuit: () -> Unit = {},
    onOpenAssistantAppearance: (() -> Unit)? = null,
    onOpenVoiceHub: () -> Unit = onOpenCalls,
    scenarios: List<ScenarioHealth> = emptyList(),
    onHealthAction: (HealthFixAction) -> Unit = {},
    searchEntries: List<SettingsSearchEntry> = emptyList(),
    scrollState: ScrollState = rememberScrollState(),
) {
    var pickingHome by remember { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val check = Prerequisites.check(status, hasMainModel = mainModel != null)
    PageScaffold(stringResource(R.string.settings_title), onBack, scrollState = scrollState) {
        if (searchEntries.isNotEmpty()) {
            SearchField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = stringResource(R.string.settings_search_hint),
                modifier = Modifier.testTag("settings-search"),
            )
        }
        if (searchEntries.isNotEmpty() && searchQuery.isNotBlank()) {
            val hits = remember(searchEntries, searchQuery) { filterSettingsEntries(searchEntries, searchQuery) }
            if (hits.isEmpty()) {
                EmptyNote(stringResource(R.string.settings_search_empty), Modifier.testTag("settings-search-empty"))
            } else {
                GroupCard(Modifier.testTag("settings-search-results")) {
                    hits.forEachIndexed { index, entry ->
                        ListRow(
                            icon = entry.icon,
                            title = entry.title,
                            subtitle = entry.subtitle.ifBlank { entry.group },
                            first = index == 0,
                            tone = entry.tone,
                            onClick = {
                                searchQuery = ""
                                entry.onClick()
                            },
                        ) { RowChevron() }
                    }
                }
            }
            return@PageScaffold
        }

        StatusSummary(check, onProblem)
        ScenarioHealthGrid(scenarios, onHealthAction)

        GroupLabel(stringResource(R.string.settings_basic))
        GroupCard {
            ListRow(MikaIcons.Spark, stringResource(R.string.settings_model), stringResource(R.string.settings_model_sub), first = true, tone = TileTone.Accent, onClick = onOpenModels) {
                RowValue(mainModel ?: stringResource(R.string.settings_not_set))
                RowChevron()
            }
            ListRow(MikaIcons.Sound, stringResource(R.string.voice_hub_title), stringResource(R.string.voice_hub_sub), tone = TileTone.Accent, onClick = onOpenVoiceHub) { RowChevron() }
            ListRow(MikaIcons.Chats, stringResource(R.string.wechat_title), stringResource(R.string.wechat_settings_sub), tone = TileTone.Ok, onClick = onOpenWechat) {
                WechatEntryStatus(wechatState, wechatBound)
                RowChevron()
            }
            ListRow(MikaIcons.Message, stringResource(R.string.telegram_title), onClick = onOpenTelegram) {
                TelegramEntryStatus(telegramState, telegramBound)
                RowChevron()
            }
            if (discord != null) {
                ListRow(MikaIcons.Message, stringResource(R.string.discord_title), onClick = onOpenDiscord) {
                    Text(
                        com.wangzan101.mika.discord.ui.DiscordEntryStatus(discord),
                        style = com.wangzan101.mika.ui.theme.MikaType.Caption,
                        color = MikaTheme.colors.ink3,
                    )
                    RowChevron()
                }
            }
            if (slack != null) {
                ListRow(MikaIcons.Message, stringResource(R.string.slack_title), onClick = onOpenSlack) {
                    Text(
                        com.wangzan101.mika.slack.ui.SlackEntryStatus(slack),
                        style = com.wangzan101.mika.ui.theme.MikaType.Caption,
                        color = MikaTheme.colors.ink3,
                    )
                    RowChevron()
                }
            }
        }

        GroupLabel(stringResource(R.string.settings_privacy))
        GroupCard {
            ListRow(MikaIcons.Hand, stringResource(R.string.settings_row_a11y), first = true, tone = TileTone.Ok, onClick = onOpenPhoneOps) {
                PhoneOpsPill(status)
                RowChevron()
            }
            onOpenBrowser?.let { open ->
                ListRow(MikaIcons.Globe, stringResource(R.string.drawer_browser), tone = TileTone.Neutral, onClick = open) { RowChevron() }
            }
            onOpenFiles?.let { open ->
                ListRow(MikaIcons.Paperclip, stringResource(R.string.file_library_title), tone = TileTone.Neutral, onClick = open) { RowChevron() }
            }
            val (notifText, notifTone) = StatusCopy.notificationSummary(status.notificationOverview().summary)
            ListRow(MikaIcons.Location, stringResource(R.string.location_title), stringResource(R.string.location_row_sub), tone = TileTone.Ok, onClick = onOpenLocation) { RowChevron() }
            ListRow(MikaIcons.Bell, StatusCopy.NOTIFICATIONS, stringResource(R.string.settings_notif_sub), tone = TileTone.Warn, onClick = onOpenNotifications) {
                RowValue(notifText, notifTone)
                RowChevron()
            }
            ListRow(MikaIcons.Shield, stringResource(R.string.appaccess_title), stringResource(R.string.appaccess_row_sub), tone = TileTone.Warn, onClick = onOpenAppAccess) { RowChevron() }
            ListRow(MikaIcons.Screens, stringResource(R.string.settings_row_overlay), CapsuleSettingsCopy.SUBTITLE, tone = TileTone.Accent, onClick = onOpenCapsule) {
                RowValue(CapsuleSettingsCopy.label(capsuleMode))
                RowChevron()
            }
        }

        GroupLabel(stringResource(R.string.settings_group_preferences))
        GroupCard {
            onOpenProactive?.let { open ->
                ListRow(MikaIcons.Bolt, stringResource(R.string.proactive_title),
                    stringResource(R.string.proactive_entry_sub), first = true, tone = TileTone.Accent, onClick = open) { RowChevron() }
            }
            ListRow(MikaIcons.Apps, stringResource(R.string.miniapp_flag_title), first = onOpenProactive == null, tone = TileTone.Accent, onClick = onOpenMiniApps) { RowChevron() }
            com.wangzan101.mika.miniapp.ui.MiniAppRepoRow()
            onOpenPersonas?.let {
                ListRow(MikaIcons.User, stringResource(R.string.persona_title), stringResource(R.string.persona_sub), tone = TileTone.Accent, onClick = it) { RowChevron() }
            }
            ListRow(MikaIcons.Sliders, stringResource(R.string.settings_row_run), stringResource(R.string.settings_during_work_sub), tone = TileTone.Warn, onClick = onOpenDuringWork) { RowChevron() }
            ListRow(MikaIcons.Moon, stringResource(R.string.settings_language_appearance), tone = TileTone.Neutral, onClick = onOpenLanguage) {
                RowValue(languageLabel(language))
                RowChevron()
            }
            onOpenAssistantAppearance?.let {
                ListRow(MikaIcons.Eye, stringResource(R.string.assistant_appearance), tone = TileTone.Accent, onClick = it) { RowChevron() }
            }
            val homeLabel = stringResource(R.string.settings_home_title)
            ListRow(MikaIcons.Home, homeLabel, stringResource(R.string.settings_personal_start_sub), tone = TileTone.Neutral, onClick = onPersonalStart?.let { { pickingHome = true } }) {
                RowValue(stringResource(if (personalStart) R.string.settings_home_personal else R.string.settings_home_chat))
                if (onPersonalStart != null) RowChevron()
            }
            onSplashSkip?.let { change ->
                val label = stringResource(R.string.settings_splash_skip)
                ListRow(MikaIcons.Phone, label, stringResource(R.string.settings_splash_skip_sub), onClick = { change(!splashSkip) }) {
                    MikaSwitch(splashSkip, change, Modifier.semantics { contentDescription = label })
                }
            }
            ListRow(
                MikaIcons.Bookmark,
                stringResource(R.string.recommendations_title),
                stringResource(R.string.recommendations_sub),
                tone = TileTone.Neutral,
                onClick = onOpenRecommendations,
            ) { RowChevron() }
            ListRow(
                MikaIcons.Apps,
                stringResource(R.string.app_launch_title),
                stringResource(R.string.app_launch_sub),
                tone = TileTone.Neutral,
                onClick = onOpenAppLaunch,
            ) { RowChevron() }
            ListRow(MikaIcons.Lock, stringResource(R.string.sms_login_title), stringResource(R.string.sms_login_default_off), tone = TileTone.Warn, onClick = onOpenSmsLogin) { RowChevron() }
        }

        GroupLabel(stringResource(R.string.settings_other))
        GroupCard {
            onOpenMemory?.let {
                ListRow(MikaIcons.Heart, stringResource(R.string.settings_memory_data), stringResource(R.string.settings_memory_sub), first = true, tone = TileTone.Accent, onClick = it) { RowChevron() }
            }
            onOpenBackup?.let {
                ListRow(MikaIcons.Download, stringResource(R.string.backup_title), stringResource(R.string.backup_sub),
                    first = onOpenMemory == null, tone = TileTone.Neutral, onClick = it) { RowChevron() }
            }
            ListRow(
                MikaIcons.Wrench, stringResource(R.string.settings_network_diagnostics), stringResource(R.string.settings_advanced_sub),
                first = onOpenMemory == null && onOpenBackup == null, tone = TileTone.Neutral, onClick = onOpenAdvanced,
            ) { RowChevron() }
            ListRow(MikaIcons.Info, stringResource(R.string.settings_about), tone = TileTone.Neutral, onClick = onOpenAbout) {
                TrailingValue(AboutCopy.settingsValue(updateVersion, versionName))
                RowChevron()
            }
            ListRow(
                MikaIcons.Power, stringResource(R.string.settings_quit_row), stringResource(R.string.quit_row_sub),
                titleColor = MikaTheme.colors.bad, tone = TileTone.Bad, onClick = onQuit,
            ) { RowChevron() }
        }
    }
    if (pickingHome) {
        val choose = onPersonalStart
        MikaDialog(
            onDismissRequest = { pickingHome = false },
            title = { Text(stringResource(R.string.settings_home_title)) },
            text = {
                Column {
                    RadioRow(stringResource(R.string.settings_home_chat), selected = !personalStart, first = true, onClick = {
                        choose?.invoke(false)
                        pickingHome = false
                    })
                    RadioRow(stringResource(R.string.settings_home_personal), selected = personalStart, onClick = {
                        choose?.invoke(true)
                        pickingHome = false
                    })
                }
            },
            confirmButton = { TextButton({ pickingHome = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** 高级与其他:网络与连接、维护、开发者三组;各能力仍使用原来的完整子页。 */
@Composable
fun AdvancedSettingsContent(
    scrollState: ScrollState = rememberScrollState(),
    onBack: () -> Unit,
    proxy: String? = null,
    proxyNote: String? = null,
    onOpenProxy: () -> Unit = {},
    webSearch: WebSearchConfig? = null,
    onOpenWebSearch: () -> Unit = {},
    webFetch: WebFetchConfig? = null,
    onOpenWebFetch: () -> Unit = {},
    sandbox: SandboxStatus? = null,
    onOpenSandbox: () -> Unit = {},
    pluginsCount: Int? = null,
    onOpenPlugins: () -> Unit = {},
    onOpenEnvVars: () -> Unit = {},
    showRecovery: Boolean = true,
    onOpenRecovery: () -> Unit = {},
    computerAccess: Boolean? = null,
    onOpenComputerAccess: () -> Unit = {},
    mcpServersCount: Int? = null,
    onOpenMcpServers: () -> Unit = {},
    showRoot: Boolean = false,
    rootCommands: Boolean = false,
    onOpenRoot: () -> Unit = {},
    showDeveloper: Boolean = false,
    onOpenDeveloper: () -> Unit = {},
    onOpenProactive: () -> Unit = {},
) {
    PageScaffold(stringResource(R.string.settings_advanced), onBack, scrollState = scrollState) {
        val sandboxRow = sandbox?.takeIf { it !is SandboxStatus.Unsupported }
        GroupCard {
            ListRow(MikaIcons.Code, stringResource(R.string.env_vars_title), first = true, onClick = onOpenEnvVars) { RowChevron() }
        }
        if (proxy != null || webSearch != null || webFetch != null || sandboxRow != null || pluginsCount != null || computerAccess != null || mcpServersCount != null || showRoot) {
            GroupLabel(stringResource(R.string.settings_connections))
            GroupCard {
                var first = true
                fun take(): Boolean = first.also { first = false }
                proxy?.let {
                    ListRow(MikaIcons.Link, NetProxyCopy.TITLE, proxyNote, first = take(), onClick = onOpenProxy) {
                        RowValue(NetProxyCopy.value(it))
                        RowChevron()
                    }
                }
                webSearch?.let { config ->
                    ListRow(MikaIcons.Globe, stringResource(R.string.web_search_title), stringResource(R.string.web_search_row_sub), first = take(), onClick = onOpenWebSearch) {
                        RowValue(WebSearchCopy.value(config)); RowChevron()
                    }
                }
                webFetch?.let { config ->
                    ListRow(MikaIcons.Doc, stringResource(R.string.web_fetch_title), stringResource(R.string.web_fetch_row_sub), first = take(), onClick = onOpenWebFetch) {
                        RowValue(WebFetchCopy.value(config)); RowChevron()
                    }
                }
                if (sandboxRow != null) {
                    ListRow(MikaIcons.Terminal, stringResource(R.string.settings_sandbox), first = take(), onClick = onOpenSandbox) {
                        RowValue(sandboxValue(sandboxRow)); RowChevron()
                    }
                }
                pluginsCount?.let {
                    ListRow(MikaIcons.Spark, stringResource(R.string.plugins_title), first = take(), onClick = onOpenPlugins) {
                        RowValue(trPlural(R.plurals.plugins_count, it)); RowChevron()
                    }
                }
                computerAccess?.let { on ->
                    ListRow(MikaIcons.Desktop, stringResource(R.string.mcp_title), first = take(), onClick = onOpenComputerAccess) {
                        RowValue(stringResource(if (on) R.string.state_on else R.string.state_off)); RowChevron()
                    }
                }
                mcpServersCount?.let { count ->
                    ListRow(MikaIcons.Link, stringResource(R.string.mcp_servers_title), first = take(), onClick = onOpenMcpServers) {
                        RowValue(stringResource(R.string.mcp_servers_count, count)); RowChevron()
                    }
                }
                if (showRoot) {
                    ListRow(MikaIcons.Key, PhoneSetupCopy.ROOT_GROUP, PhoneSetupCopy.rootEntryLine(rootCommands), first = take(), onClick = onOpenRoot) {
                        RowChevron()
                    }
                }
            }
        }
        GroupCard {
            ListRow(null, stringResource(R.string.proactive_title), stringResource(R.string.proactive_entry_sub), first = true, onClick = onOpenProactive) { RowChevron() }
        }
        if (showRecovery) {
            GroupLabel(stringResource(R.string.settings_maintenance))
            GroupCard {
                ListRow(MikaIcons.Wrench, stringResource(R.string.settings_recovery), first = true, onClick = onOpenRecovery) { RowChevron() }
            }
        }
        if (showDeveloper) {
            GroupLabel(stringResource(R.string.settings_developer_group))
            GroupCard {
                ListRow(MikaIcons.Code, stringResource(R.string.settings_developer), first = true, onClick = onOpenDeveloper) { RowChevron() }
            }
        }
    }
}

/** 「手机操作」一行尾部的状态胶囊:无障碍和内置助手都就绪才是「可用」。 */
@Composable
private fun PhoneOpsPill(status: SystemStatus) {
    when {
        status.sdkInt < Prerequisites.MIN_SDK -> StatusPill(stringResource(R.string.pill_unsupported), PillTone.Neutral)
        status.builtinShell == BuiltinShellStatus.Running && status.accessibility == AccessibilityState.On -> StatusPill(stringResource(R.string.pill_available), PillTone.Ok)
        else -> StatusPill(stringResource(R.string.pill_needs_attention), PillTone.Warn)
    }
}

private fun sandboxValue(s: SandboxStatus): String = when (s) {
    is SandboxStatus.Ready -> tr(R.string.sandbox_ready)
    is SandboxStatus.Installing -> tr(R.string.sandbox_preparing)
    is SandboxStatus.Broken -> tr(R.string.pill_needs_attention)
    else -> tr(R.string.sandbox_not_prepared)
}

/**
 * 页面顶上的总状态:一切正常是「一切就绪」;否则变成第一个问题的提示,带修复按钮。
 * 焦点提醒改不了,只在手机操作页的「系统版本」一行里提示,不占这里。
 */
@Composable
private fun StatusSummary(check: Prerequisites.Check, onProblem: (Problem) -> Unit) {
    val problem = check.problems.firstOrNull { it != Problem.FocusMayLeak }
    if (problem == null) {
        StateCard(MikaIcons.Check, stringResource(R.string.all_ready), stringResource(R.string.settings_all_ready_detail), TileTone.Ok, Modifier.testTag("settings-status"))
    } else {
        val copy = StatusCopy.banner(problem)
        StateCard(
            MikaIcons.Exclaim, copy.title, copy.detail,
            if (problem in check.blockers) TileTone.Bad else TileTone.Warn,
            Modifier.testTag("settings-status"),
        ) {
            MikaButton(copy.link, { onProblem(problem) }, kind = ButtonKind.Tonal, size = ButtonSize.Small)
        }
    }
}
