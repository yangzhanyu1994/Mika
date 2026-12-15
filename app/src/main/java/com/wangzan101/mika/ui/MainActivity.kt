package com.wangzan101.mika.ui

import com.wangzan101.mika.i18n.AppLanguage
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import com.wangzan101.mika.ui.components.KeyboardDismissArea
import com.wangzan101.mika.ui.components.glassSource
import com.wangzan101.mika.ui.components.rememberGlassBackdrop
import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.wangzan101.mika.confirm.ConfirmationNotifier
import com.wangzan101.mika.ui.components.MikaDialog
import com.wangzan101.mika.core.agent.Turn
import com.wangzan101.mika.core.agent.QuoteMessage
import com.wangzan101.mika.core.model.ModelRole
import com.wangzan101.mika.memory.MemoryOpen
import com.wangzan101.mika.memory.MemoryRuntime
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import androidx.compose.ui.platform.LocalContext
import com.wangzan101.mika.cap.web.WebHandover
import com.wangzan101.mika.cap.web.WebSites
import com.wangzan101.mika.browser.UserBrowser
import com.wangzan101.mika.BuildConfig
import com.wangzan101.mika.R
import com.wangzan101.mika.chat.invokesSavedSkill
import com.wangzan101.mika.chat.routeConversation
import com.wangzan101.mika.chat.routeLiveWeather
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.backup.BackupRestoreGate
import com.wangzan101.mika.about.Diagnostics
import com.wangzan101.mika.about.DiagnosticsCollector
import com.wangzan101.mika.about.MikaLinks
import com.wangzan101.mika.about.QrImage
import com.wangzan101.mika.about.ReleaseInfo
import com.wangzan101.mika.chat.ConversationStore
import com.wangzan101.mika.chat.CurrentChat
import com.wangzan101.mika.chat.SharedDraft
import com.wangzan101.mika.ExternalUriPolicy
import com.wangzan101.mika.chat.SharedDraftImporter
import com.wangzan101.mika.chat.SharedDraftStore
import com.wangzan101.mika.record.RunStore
import com.wangzan101.mika.replay.FileRouteStore
import com.wangzan101.mika.task.TaskService
import com.wangzan101.mika.settings.Prerequisites
import com.wangzan101.mika.settings.FeatureFlags
import com.wangzan101.mika.settings.ProviderStore
import com.wangzan101.mika.settings.SystemStatusMonitor
import com.wangzan101.mika.cap.phone.PhoneServices
import com.wangzan101.mika.cap.phone.setup.DeveloperSettings
import com.wangzan101.mika.cap.phone.setup.PairingNotifier
import com.wangzan101.mika.core.shell.BuiltinShellStatus
import com.wangzan101.mika.core.knowledge.GuideCatalog
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.animationsOff
import com.wangzan101.mika.ui.theme.appearanceDark
import com.wangzan101.mika.ui.theme.systemBarsFor

class MainActivity : ComponentActivity() {
    private lateinit var monitor: SystemStatusMonitor
    private var requestedConversation by mutableStateOf<String?>(null)
    private var requestedAssistant by mutableStateOf(false)
    private var requestedVoiceCall by mutableStateOf(false)
    private var requestedCalls by mutableStateOf(false)
    private var requestedCallHistoryId by mutableStateOf<String?>(null)
    private var briefBody by mutableStateOf<String?>(null)
    private var openTeach by mutableStateOf(false)
    private var requestedSharedDraft by mutableStateOf<SharedDraftRequest?>(null)
    private var shareJob: Job? = null
    private var shareSerial = 0L
    private var shareInCurrent = false
    private var shareHandled = false

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // 用户选过「不再询问」时系统不再弹窗,只能去设置里打开
        if (!granted && !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) openNotificationSettings()
        monitor.refresh()
    }

    // 安卓 12 及以前套上 App 里选的语言;13 起系统自己套
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (BackupRestoreGate.restored.value == null) {
            if (savedInstanceState == null) {
                (application as MikaApp).chat.cancelPendingSharedDraft()
            }
            requestedConversation = intent.getStringExtra(EXTRA_OPEN_CONVERSATION)
            requestedAssistant = savedInstanceState == null && intent.action == Intent.ACTION_ASSIST
            requestedVoiceCall = intent.getBooleanExtra(EXTRA_OPEN_VOICE_CALL, false)
            requestedCalls = intent.getBooleanExtra(EXTRA_OPEN_CALLS, false)
            requestedCallHistoryId = intent.getStringExtra(EXTRA_CALL_HISTORY_ID)
            briefBody = intent.getStringExtra(EXTRA_OPEN_BRIEF)
            takeTeach(intent)
            handleProactiveAlert(intent)
            takeDraftText(intent)
            shareInCurrent = savedInstanceState?.getBoolean(STATE_SHARE_IN_CURRENT, false) ?: false
            shareHandled = savedInstanceState?.getBoolean(STATE_SHARE_HANDLED, false) ?: false
            // 已处理完的分享在旋转/重建时不重复触发;真正的冷启动分享或尚未完成的后台分享继续收下。
            if (!shareHandled && (savedInstanceState == null || intent.action == Intent.ACTION_SEND)) {
                receiveShare(intent, inCurrentConversation = shareInCurrent)
            }
        }
        monitor = SystemStatusMonitor(this, PhoneServices.of(this).shellControl)
        val store = ProviderStore.get(this)
        setContent {
            // 外观按设置来,改了当场换;系统栏图标的深浅跟着界面
            val dark = appearanceDark()
            LaunchedEffect(dark) { systemBarsFor(dark) }
            MikaTheme(dark = dark, reduceMotion = animationsOff(this)) {
                val restored by BackupRestoreGate.restored.collectAsState()
                val restoredManifest = restored
                if (restoredManifest != null) {
                    BackupRestoredDialog(restoredManifest, onCloseApp = ::closeAfterBackupRestore)
                    return@MikaTheme
                }
                // 在输入框外面点一下或拖动就收起键盘,全 App 统一
                KeyboardDismissArea(Modifier.fillMaxSize()) {
                    MikaRoot(
                        store, monitor, ::perform, requestedConversation, { requestedConversation = null },
                        requestedAssistant, { requestedAssistant = false },
                        requestedVoiceCall, { requestedVoiceCall = false; intent.removeExtra(EXTRA_OPEN_VOICE_CALL) },
                        requestedCalls, requestedCallHistoryId, { requestedCalls = false; requestedCallHistoryId = null },
                        requestedSharedDraft,
                        onSharedDraftOpened = { accepted, draft ->
                            requestedSharedDraft = null
                            shareHandled = true
                            // 处理完后换掉 intent,避免后续旋转屏幕再次把这次分享当成新分享或重复弹失败提示。
                            setIntent(Intent(this@MainActivity, MainActivity::class.java))
                            if (!accepted) {
                                (application as MikaApp).sharedDrafts.discard(draft.image)
                                Toast.makeText(this@MainActivity, R.string.share_draft_failed, Toast.LENGTH_SHORT).show()
                            }
                        },
                        openTeach = openTeach,
                        onTeachOpened = { openTeach = false },
                    )
                }
                briefBody?.let { body ->
                    MikaDialog(
                        onDismissRequest = { briefBody = null },
                        title = { Text(getString(R.string.brief_view_title)) },
                        text = { Text(body) },
                        confirmButton = {
                            TextButton(onClick = { briefBody = null }) { Text(getString(R.string.done)) }
                        },
                    )
                }
            }
        }
    }

    private fun closeAfterBackupRestore() {
        // Normal quit updates cached preferences and gives services time to persist old state.
        // For restore, close without flushing any of those pre-import caches.
        try {
            finishAndRemoveTask()
        } finally {
            android.os.Process.killProcess(android.os.Process.myPid())
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (BackupRestoreGate.restored.value != null) return
        setIntent(intent)
        val app = application as MikaApp
        shareJob?.cancel()
        requestedConversation = intent.getStringExtra(EXTRA_OPEN_CONVERSATION)
        requestedAssistant = intent.action == Intent.ACTION_ASSIST
        if (intent.getBooleanExtra(EXTRA_OPEN_VOICE_CALL, false)) requestedVoiceCall = true
        requestedCalls = intent.getBooleanExtra(EXTRA_OPEN_CALLS, false)
        requestedCallHistoryId = intent.getStringExtra(EXTRA_CALL_HISTORY_ID)
        briefBody = intent.getStringExtra(EXTRA_OPEN_BRIEF)
        if (requestedConversation != null || intent.getBooleanExtra(EXTRA_OPEN_TEACH, false)) {
            app.chat.cancelPendingSharedDraft()
        }
        takeTeach(intent)
        handleProactiveAlert(intent)
        requestedSharedDraft?.let { app.sharedDrafts.discard(it.draft.image) }
        requestedSharedDraft = null
        takeDraftText(intent)
        // 界面已在后台存活时收到分享:放入当前打开的会话,而不是新建会话。
        shareInCurrent = true
        shareHandled = false
        receiveShare(intent, inCurrentConversation = true)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_SHARE_IN_CURRENT, shareInCurrent)
        outState.putBoolean(STATE_SHARE_HANDLED, shareHandled)
    }

    /** 别处（小应用的「问 Mika」）要开一个新对话并预填输入框：和分享来的文字走同一条路。 */
    private fun takeDraftText(intent: Intent) {
        val text = intent.getStringExtra(EXTRA_DRAFT_TEXT)?.takeIf { it.isNotBlank() } ?: return
        intent.removeExtra(EXTRA_DRAFT_TEXT)
        requestedSharedDraft = SharedDraftRequest(SharedDraft("", text), ++shareSerial, inCurrentConversation = false)
    }

    private fun rejectShare() {
        shareHandled = true
        setIntent(Intent(this, MainActivity::class.java))
        Toast.makeText(this, R.string.share_draft_failed, Toast.LENGTH_SHORT).show()
    }

    private fun receiveShare(intent: Intent, inCurrentConversation: Boolean) {
        if (intent.action != Intent.ACTION_SEND) return
        shareJob?.cancel()
        val type = intent.type.orEmpty()
        val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
        if (text.length > SharedDraftStore.MAX_TEXT_CHARS) {
            rejectShare()
            return
        }
        val uri = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            else @Suppress("DEPRECATION") intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        if (uri != null && !ExternalUriPolicy.allows(uri.scheme, uri.authority, packageName)) {
            rejectShare()
            return
        }
        when {
            uri != null && (intent.clipData?.itemCount ?: 0) <= 1 && !type.startsWith("image/") -> {
                shareJob = lifecycleScope.launch {
                    // 分享来的是一份技能(SKILL.md、.skill,或带 SKILL.md 的 zip):直接打开「导入技能」预览,不进对话
                    val skill = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching { com.wangzan101.mika.skills.SkillImportFlow.readUri(this@MainActivity, uri) }.getOrNull()
                            ?.takeIf { (name, bytes) -> com.wangzan101.mika.skills.SkillImportFlow.looksLikeSkill(name, bytes) }
                    }
                    if (skill != null) {
                        shareHandled = true
                        setIntent(Intent(this@MainActivity, MainActivity::class.java))
                        MemoryRuntime.of(this@MainActivity).requestOpen(MemoryOpen(
                            import = SkillImportRequest(fileName = skill.first, bytes = skill.second)))
                    } else {
                        rejectShare()
                    }
                }
            }
            type == "text/plain" -> {
                if (text.isBlank()) {
                    rejectShare()
                    return
                }
                requestedSharedDraft = SharedDraftRequest(SharedDraft("", text), ++shareSerial, inCurrentConversation)
            }
            type.startsWith("image/") -> {
                if (uri == null || (intent.clipData?.itemCount ?: 0) > 1) {
                    rejectShare()
                    return
                }
                shareJob = lifecycleScope.launch {
                    val prepared = try {
                        SharedDraftImporter(this@MainActivity, (application as MikaApp).sharedDrafts).image(text, uri, type)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    }
                    if (prepared == null) rejectShare()
                    else requestedSharedDraft = SharedDraftRequest(prepared, ++shareSerial, inCurrentConversation)
                }
            }
            else -> rejectShare()
        }
    }

    private var updateWatch: Job? = null

    override fun onStart() {
        super.onStart()
        if (BackupRestoreGate.restored.value != null) return
        // 用户先前点了「完全退出」:打开 Mika 就回来,胶囊和退出时略过的启动工作在这里补上
        com.wangzan101.mika.quit.MikaQuit.resume(this)
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { com.wangzan101.mika.calls.tasks.ScheduledDial.rearm(this@MainActivity.applicationContext) }
        }
        monitor.start()
        lifecycleScope.launch {
            val scenes = com.wangzan101.mika.automation.EnvironmentSceneStore.get(this@MainActivity)
            val enabled = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { scenes.load() && scenes.rules.value.any { it.enabled } }
            if (enabled && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) &&
                com.wangzan101.mika.automation.EnvironmentSceneMonitor.fineGranted(this@MainActivity) &&
                !com.wangzan101.mika.automation.EnvironmentSceneMonitor.monitoring.value) {
                com.wangzan101.mika.automation.EnvironmentSceneMonitor.start(this@MainActivity)
            }
        }
        // 每次打开都悄悄查一次新版本(两分钟内连着打开的只查一次),失败不吭声
        val app = application as MikaApp
        val check = app.updates.autoCheckInBackground()
        updateWatch = lifecycleScope.launch {
            check.join()
            app.automaticUpdates.watch(app.updates.state)
        }
        // 电脑连接开着、服务却不在(被系统停过、从后台没能起来):界面在前台时补起来
        (application as MikaApp).mcp.ensureRunning()
        // 远程渠道的保活服务同理:Android 12+ 后台拉不起来,回到前台一并补上
        (application as MikaApp).channels.ensureRunning()
        lifecycleScope.launch {
            val scenes = com.wangzan101.mika.automation.SceneStore.get(this@MainActivity)
            val enabled = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                scenes.load() && scenes.rules.value.any { it.enabled }
            }
            if (enabled && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) &&
                com.wangzan101.mika.automation.BluetoothSceneMonitor.permissionGranted(this@MainActivity) &&
                !com.wangzan101.mika.automation.BluetoothSceneMonitor.monitoring.value) {
                com.wangzan101.mika.automation.BluetoothSceneMonitor.start(this@MainActivity)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (BackupRestoreGate.restored.value != null) return
        foreground = true
        monitor.refresh()
        val env = com.wangzan101.mika.automation.EnvironmentSceneStore.get(this)
        if (env.load() && env.rules.value.any { it.enabled } &&
            com.wangzan101.mika.automation.EnvironmentSceneMonitor.fineGranted(this) &&
            com.wangzan101.mika.automation.EnvironmentSceneMonitor.registeredBackground.value !=
                com.wangzan101.mika.automation.EnvironmentSceneMonitor.backgroundGranted(this)) {
            com.wangzan101.mika.automation.EnvironmentSceneMonitor.start(this)
        }
    }

    override fun onStop() {
        updateWatch?.cancel()
        monitor.stop()
        foreground = false
        super.onStop()
    }

    override fun onDestroy() {
        shareJob?.cancel()
        // 恢复后不再用当前 Activity 的旧草稿状态写入或清理磁盘。
        if (BackupRestoreGate.restored.value == null) {
            // 还没绑到对话的私有副本随这次接收结束清掉;已接受的草稿由 CurrentChat 恢复,不在这里删除。
            requestedSharedDraft?.let { (application as MikaApp).sharedDrafts.discard(it.draft.image) }
            if (isFinishing) (application as MikaApp).chat.cancelPendingSharedDraft()
        }
        requestedSharedDraft = null
        super.onDestroy()
    }

    private val phone get() = PhoneServices.of(this)

    private fun perform(fix: Fix) {
        when (fix) {
            Fix.OpenAccessibility -> open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            Fix.OpenAppInfo -> open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
            Fix.AllowNotifications -> {
                val needsGrant = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                if (needsGrant) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) else openNotificationSettings()
            }
            Fix.OpenAttentionChannel -> openChannelSettings(TaskService.CHANNEL_ATTENTION)
            Fix.OpenResultChannel -> openChannelSettings(TaskService.CHANNEL_RESULT)
            Fix.OpenProgressChannel -> openChannelSettings(TaskService.CHANNEL_PROGRESS)
            Fix.OpenLiveTaskSettings -> if (Build.VERSION.SDK_INT >= 36) {
                try {
                    startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
                } catch (_: ActivityNotFoundException) {
                    openNotificationSettings()
                }
            } else openNotificationSettings()
            Fix.OpenPairingChannel -> openChannelSettings(PairingNotifier.ensureChannel(this).id)
            Fix.AddModel -> Unit // 设置页自己处理
            // 换页由 MikaRoot 处理
            Fix.OpenPhoneSetup, Fix.OpenPhoneOps, Fix.RepairPhoneHelper -> Unit
            Fix.RetryPhoneHelper -> phone.pairing.scope.launch {
                phone.sharedShell.reconnect()
                phone.shellControl.retry()
            }
            Fix.UnpairPhoneHelper -> phone.pairing.scope.launch { phone.recovery.unpair() }
            Fix.OpenAboutPhone -> openFirst(DeveloperSettings.aboutPhone())
            Fix.OpenDeveloperOptions -> openFirst(DeveloperSettings.developerOptionsPage())
            Fix.OpenUsbDebugging -> openFirst(DeveloperSettings.usbDebuggingPage())
            Fix.OpenWirelessDebugging -> openFirst(DeveloperSettings.wirelessDebuggingPage())
            Fix.OpenWifi -> openFirst(DeveloperSettings.wifiPage())
        }
    }

    private fun appNotificationSettings() =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)

    private fun openNotificationSettings() = open(appNotificationSettings())

    /** 直接打开某个通知频道的设置页;系统没有这个页面时退回应用通知总页。 */
    private fun openChannelSettings(channelId: String) {
        val channelPage = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName).putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
        firstThatStarts(listOf(channelPage, appNotificationSettings())) { intent ->
            if (intent.resolveActivity(packageManager) == null) false
            else try { startActivity(intent); true } catch (e: ActivityNotFoundException) { false }
        }
    }

    /** 依次试,第一个能打开的就用:各家设置页不一定都认同一个入口。 */
    private fun openFirst(intents: List<Intent>) {
        val hit = intents.firstOrNull { it.resolveActivity(packageManager) != null } ?: intents.last()
        open(hit)
    }

    private fun open(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "no activity for ${intent.action}", e)
        }
    }

    private fun takeTeach(intent: Intent) {
        if (!intent.getBooleanExtra(EXTRA_OPEN_TEACH, false)) return
        openTeach = true
        (application as MikaApp).teach.prefill(intent.getStringExtra(EXTRA_TEACH_GOAL))
        intent.removeExtra(EXTRA_OPEN_TEACH)
    }

    private fun handleProactiveAlert(intent: Intent) {
        val key = intent.getStringExtra(EXTRA_OPEN_PROACTIVE_ALERT_KEY) ?: return
        val appLabel = intent.getStringExtra(EXTRA_OPEN_PROACTIVE_ALERT_APP).orEmpty()
        val title = intent.getStringExtra(EXTRA_OPEN_PROACTIVE_ALERT_TITLE).orEmpty()
        val text = intent.getStringExtra(EXTRA_OPEN_PROACTIVE_ALERT_TEXT).orEmpty()
        val reason = intent.getStringExtra(EXTRA_OPEN_PROACTIVE_ALERT_REASON).orEmpty()
        val postedAtMs = intent.getLongExtra(EXTRA_OPEN_PROACTIVE_ALERT_AT, System.currentTimeMillis())
        intent.removeExtra(EXTRA_OPEN_PROACTIVE_ALERT_KEY)
        intent.removeExtra(EXTRA_OPEN_PROACTIVE_ALERT_APP)
        intent.removeExtra(EXTRA_OPEN_PROACTIVE_ALERT_TITLE)
        intent.removeExtra(EXTRA_OPEN_PROACTIVE_ALERT_TEXT)
        intent.removeExtra(EXTRA_OPEN_PROACTIVE_ALERT_REASON)
        intent.removeExtra(EXTRA_OPEN_PROACTIVE_ALERT_AT)
        lifecycleScope.launch {
            val id = (application as MikaApp).proactive.openAlertTalk(key, appLabel, title, text, reason, postedAtMs) ?: return@launch
            requestedConversation = id
        }
    }

    companion object {
        const val EXTRA_OPEN_CONVERSATION = "open_conversation"
        /** 开一个新对话，输入框里预填这段文字（不发出）。 */
        const val EXTRA_DRAFT_TEXT = "draft_text"
        const val EXTRA_OPEN_VOICE_CALL = "open_voice_call"
        const val EXTRA_OPEN_CALLS = "open_calls"
        const val EXTRA_CALL_HISTORY_ID = "call_history_id"
        const val EXTRA_OPEN_TEACH = "open_teach"
        const val EXTRA_OPEN_BRIEF = "open_brief"
        const val EXTRA_TEACH_GOAL = "teach_goal"
        const val EXTRA_OPEN_PROACTIVE_ALERT_KEY = "open_proactive_alert_key"
        const val EXTRA_OPEN_PROACTIVE_ALERT_APP = "open_proactive_alert_app"
        const val EXTRA_OPEN_PROACTIVE_ALERT_TITLE = "open_proactive_alert_title"
        const val EXTRA_OPEN_PROACTIVE_ALERT_TEXT = "open_proactive_alert_text"
        const val EXTRA_OPEN_PROACTIVE_ALERT_REASON = "open_proactive_alert_reason"
        const val EXTRA_OPEN_PROACTIVE_ALERT_AT = "open_proactive_alert_at"
        private const val STATE_SHARE_IN_CURRENT = "share_in_current"
        private const val STATE_SHARE_HANDLED = "share_handled"
        private const val TAG = "MikaMain"

        /** 主界面(聊天)此刻是否在前台可见。任务完成时据此决定要不要弹完成通知(#731)。 */
        @Volatile var foreground: Boolean = false
    }
}

/** 用系统浏览器打开外部链接(GitHub、X 等);没有浏览器时提示一句。 */
internal fun openInBrowser(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, AboutCopy.NO_BROWSER, Toast.LENGTH_SHORT).show()
    }
}

/** 依次试 [candidates],第一个 [start] 成功的就停;都不行返回 false。系统设置页各家不一定都有,靠这个退回通用页。 */
internal fun <T> firstThatStarts(candidates: List<T>, start: (T) -> Boolean): Boolean = candidates.any(start)

private data class SharedDraftRequest(val draft: SharedDraft, val serial: Long, val inCurrentConversation: Boolean = false)

/**
 * 页面切换:对话页是根,侧栏和设置等入口把页面压进 [NavStack],返回键和页面上的返回按钮都走 [NavStack.back]。
 * 各页面只通过回调进出,不知道彼此。
 */
@Composable
private fun MikaRoot(
    store: ProviderStore,
    monitor: SystemStatusMonitor,
    activityFix: (Fix) -> Unit,
    requestedConversation: String?,
    onConversationOpened: () -> Unit,
    requestedAssistant: Boolean,
    onAssistantOpened: () -> Unit,
    requestedVoiceCall: Boolean,
    onVoiceCallOpened: () -> Unit,
    requestedCalls: Boolean,
    requestedCallHistoryId: String?,
    onCallsOpened: () -> Unit,
    sharedDraft: SharedDraftRequest?,
    onSharedDraftOpened: (Boolean, SharedDraft) -> Unit,
    openTeach: Boolean,
    onTeachOpened: () -> Unit,
) {
    val context = LocalContext.current
    var focusedCallHistoryId by remember { mutableStateOf<String?>(null) }
    val personalStart = remember { FeatureFlags.get(context).personalStart() }
    val nav = rememberNavStack(if (personalStart && requestedConversation == null && !requestedAssistant) Route.Personal else Route.Chat)
    var filesFromDrawer by rememberSaveable { mutableStateOf(false) }
    var focusedPlan by rememberSaveable { mutableStateOf<String?>(null) }
    var focusedCallTask by rememberSaveable { mutableStateOf<String?>(null) }
    var filesConversation by rememberSaveable { mutableStateOf<String?>(null) }
    // 从设置页「重新配对」进来时先回到配对一步
    var setupRepair by rememberSaveable { mutableStateOf(false) }
    // 首次上手正在走哪一步;为空时不在上手流程里。配置模型页从哪儿来就回哪儿去
    var onboarding by rememberSaveable { mutableStateOf<OnboardingStep?>(null) }
    var openPhoneOps by rememberSaveable { mutableStateOf(false) }
    var openWechat by rememberSaveable { mutableStateOf(false) }
    var openWebSearch by rememberSaveable { mutableStateOf(false) }
    val onFix: (Fix) -> Unit = { fix ->
        when (fix) {
            Fix.AddModel -> nav.push(Route.Models)
            Fix.OpenPhoneSetup, Fix.RepairPhoneHelper -> {
                setupRepair = fix == Fix.RepairPhoneHelper
                nav.push(Route.PhoneSetup)
            }
            Fix.OpenPhoneOps -> {
                openPhoneOps = true
                nav.push(Route.Settings)
            }
            else -> activityFix(fix)
        }
    }
    var runId by rememberSaveable { mutableStateOf<String?>(null) }
    var reportRunId by rememberSaveable { mutableStateOf<String?>(null) }
    var playbackScreenshotId by rememberSaveable { mutableStateOf<Int?>(null) }
    var sourceRunId by rememberSaveable { mutableStateOf<String?>(null) }
    var sourceLegacyText by rememberSaveable { mutableStateOf<String?>(null) }
    val status by monitor.status.collectAsState()
    val roles by store.roles.collectAsState()
    val hasMain = roles.main != null
    val check = Prerequisites.check(status, hasMain)
    val app = context.applicationContext as MikaApp
    val personasOn = FeatureFlags.get(context).persona()
    val conversationUi by app.chat.ui.collectAsState()
    val personalWorkId = "personal-main-work"
    var personalChat by rememberSaveable { mutableStateOf(true) }
    fun showPersonalWork() {
        app.chat.openPersonalTask(personalWorkId)
        personalChat = false
        nav.show(Route.Personal)
    }
    LaunchedEffect(nav.current, personalChat) {
        if (nav.current == Route.Personal && !personalChat && app.chat.ui.value.conversationId != personalWorkId) {
            app.chat.openPersonalTask(personalWorkId)
        }
    }
    var selectedChat by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var transferredThread by rememberSaveable { mutableStateOf<String?>(null) }
    var requestedModelRole by rememberSaveable { mutableStateOf<ModelRole?>(null) }
    var transferConfirmation by remember { mutableStateOf<Turn?>(null) }
    fun transferToWork(turn: Turn) {
        app.chat.input(turn.userText)
        app.chat.quote(QuoteMessage.From.Mika, turn.outcome)
        transferredThread = app.chat.ui.value.conversationId
        if (app.chat.ui.value.conversationId != personalWorkId) selectedChat = false
    }
    fun prepareWorkTransfer(turn: Turn) {
        val work = app.chat.ui.value
        if (work.input.isBlank() && work.quote == null && work.attachments.isEmpty() && work.sharedDraft == null) {
            transferToWork(turn)
        } else transferConfirmation = turn
    }
    val models by store.configs.collectAsState()
    fun selectedModel(role: ModelRole) = models.firstOrNull { it.id == roles.resolve(role) }?.model
    fun openModeModels(role: ModelRole) {
        requestedModelRole = role
        nav.push(Route.Models)
    }
    LaunchedEffect(nav.current) { if (nav.current != Route.Models) requestedModelRole = null }
    suspend fun sendByIntent(
        question: String, inPersonal: Boolean, fromVoice: Boolean = false, call: VoiceCallRoute? = null,
    ): Boolean {
        val before = app.chat.ui.value
        val screen = nav.current
        val personalMode = personalChat
        val regularMode = selectedChat
        // Attachments, quoted work drafts and replies to an ongoing task keep their existing semantics.
        if (fromVoice && (before.composer != ComposerMode.Idle || before.attachments.isNotEmpty() ||
                before.quote != null || before.sharedDraft != null || before.importing)) {
            return app.chat.send(question, check)
        }
        if (question.isBlank()) return false
        fun onOriginalScreen(conversationId: String?): Boolean =
            nav.current == screen && personalChat == personalMode && selectedChat == regularMode &&
                app.chat.ui.value.conversationId == conversationId

        fun sendToWork(): Boolean {
            if (store.configFor(ModelRole.Main) == null) {
                if (call == null) openModeModels(ModelRole.Main)
                return false
            }
            if (call != null && !call.active) return false
            if (inPersonal) showPersonalWork()
            val work = app.chat.ui.value
            if (work.composer != ComposerMode.Idle || work.attachments.isNotEmpty() ||
                    work.quote != null || work.sharedDraft != null || work.importing ||
                    work.input.isNotBlank() && work.input != question) {
                Toast.makeText(context, R.string.mode_work_draft_pending, Toast.LENGTH_SHORT).show()
                if (!inPersonal) selectedChat = false
                return false
            }
            if (call == null && work.input.isBlank()) app.chat.input(question)
            val accepted = app.chat.send(question, check, allowMemoryCapture = call == null)
            if (!inPersonal) selectedChat = false
            if (accepted && call != null) {
                val after = app.chat.ui.value
                call.startedWork(checkNotNull(after.conversationId), after.exchanges.lastIndex)
            }
            return accepted
        }

        val skillMatch = withContext(Dispatchers.IO) {
            invokesSavedSkill(question, MemoryRuntime.of(context).skills().list())
        }
        if (!onOriginalScreen(before.conversationId)) return false

        fun submitChat(conversationId: String?): Boolean {
            val id = if (inPersonal) "personal-main" else conversationId
                ?: app.conversations.newConversation().also(app.chat::openConversation)
            if (!inPersonal && app.chat.ui.value.conversationId != id) return false
            var handedOff = false
            val handoff = {
                if (handedOff) false
                else {
                    handedOff = true
                    val sameChat = when {
                        call != null -> call.active
                        inPersonal -> onOriginalScreen(conversationId)
                        else -> nav.current == screen && personalChat == personalMode &&
                            selectedChat == true &&
                            app.chat.ui.value.conversationId == id
                    }
                    sameChat && sendToWork()
                }
            }
            val finished = call?.let { route -> { turn: Turn -> route.finishedResearch(turn) } }
            val accepted = if (inPersonal) app.researchChat.send(
                id, question, app.personal::researchHistory, app.personal::recordResearch,
                onWork = handoff, onFinished = finished, allowMemoryCapture = call == null,
            ) else app.researchChat.send(id, question, onWork = handoff, onFinished = finished, allowMemoryCapture = call == null)
            if (accepted) call?.startedResearch(id)
            return accepted
        }

        if (call != null) {
            val callTarget = com.wangzan101.mika.chat.routeVoiceCallRequest(
                question,
                skillMatch,
                chatAvailable = store.configFor(ModelRole.Chat) != null,
                searchAvailable = app.researchChat.canSearch(),
            )
            if (callTarget == ModelRole.Main) return sendToWork()
            return if (submitChat(before.conversationId)) true else sendToWork()
        }
        val knownRoute = if (skillMatch || com.wangzan101.mika.chat.isIncomingCallInstruction(question) ||
            com.wangzan101.mika.chat.isExplicitSpaceRequest(question)
        ) {
            ModelRole.Main
        } else {
            routeLiveWeather(question, app.researchChat.canSearch())
        }
        val target = knownRoute ?: if (app.researchChat.canDelegate()) ModelRole.Chat else run {
            val lastWork = withContext(Dispatchers.IO) {
                val id = if (inPersonal) personalWorkId else before.conversationId
                id?.let(app.conversations::turns)?.lastOrNull { !it.research && it.status in setOf("succeeded", "unverified") }
            }
            routeConversation(question, store, lastWork)
        }
        val current = app.chat.ui.value
        if (!onOriginalScreen(before.conversationId) ||
            (fromVoice && (current.input != before.input || current.composer != before.composer ||
                current.attachments != before.attachments || current.quote != before.quote ||
                current.sharedDraft != before.sharedDraft || current.importing))
        ) return false

        if (target == ModelRole.Main) return sendToWork()
        if (store.configFor(target) == null) {
            openModeModels(target)
            return false
        }

        val accepted = submitChat(current.conversationId)
        if (accepted) {
            if (fromVoice && app.chat.ui.value.input == question) app.chat.input("")
            if (inPersonal) personalChat = true else selectedChat = true
        }
        return accepted
    }
    val routingScope = rememberCoroutineScope()
    var voiceRouting by remember { mutableStateOf(false) }
    fun routeVoiceInput(question: String) {
        if (voiceRouting) return
        voiceRouting = true
        routingScope.launch {
            try { sendByIntent(question, inPersonal = false, fromVoice = true) }
            finally { voiceRouting = false }
        }
    }
    fun newModeConversation() {
        app.chat.newConversation()
        selectedChat = true
        transferredThread = null
    }
    transferConfirmation?.let { turn ->
        MikaDialog(
            onDismissRequest = { transferConfirmation = null },
            title = { Text(stringResource(R.string.chat_example_replace_title)) },
            text = { Text(stringResource(R.string.chat_example_replace_body)) },
            confirmButton = {
                TextButton(onClick = { transferConfirmation = null; transferToWork(turn) }) {
                    Text(stringResource(R.string.chat_example_replace_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { transferConfirmation = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
    var assistantVoiceRequest by remember { mutableIntStateOf(0) }
    // 查到的新版本:侧栏、设置首页、关于页的红点都看它
    val updateState by app.updates.state.collectAsState()
    val callHistory by app.calls.history.collectAsState()
    val callState by app.calls.state.collectAsState()
    val autoUpdate by app.automaticUpdates.enabled.collectAsState()
    val readyUpdate by app.automaticUpdates.ready.collectAsState()
    LaunchedEffect(requestedAssistant) {
        if (requestedAssistant) {
            nav.reset()
            selectedChat = false
            assistantVoiceRequest++
            onAssistantOpened()
        }
    }
    AssistantVoiceCapture(assistantVoiceRequest, app.voice) { spoken, sendRequested ->
        val ui = app.chat.ui.value
        val text = com.wangzan101.mika.voice.HoldToTalk.join(ui.input, spoken)
        app.chat.input(text)
        // Do not accidentally send an existing draft, attachment, quote or shared content.
        if (sendRequested && ui.input.isBlank() && ui.attachments.isEmpty() && ui.quote == null && ui.sharedDraft == null) {
            routeVoiceInput(text)
        }
    }
    LaunchedEffect(requestedConversation) {
        if (requestedConversation != null) {
            when (requestedConversation) {
                "personal-main" -> {
                    personalChat = true
                    nav.show(Route.Personal)
                }
                personalWorkId -> showPersonalWork()
                else -> {
                    val latestIsChat = withContext(Dispatchers.IO) {
                        app.conversations.turns(requestedConversation).lastOrNull()?.research == true
                    }
                    app.chat.openConversation(requestedConversation)
                    nav.reset()
                    selectedChat = latestIsChat || requestedConversation in app.researchChat.pending.value
                }
            }
            onConversationOpened()
        }
    }
    LaunchedEffect(requestedCalls, requestedCallHistoryId) {
        if (requestedCalls) {
            focusedCallHistoryId = requestedCallHistoryId
            nav.push(Route.Calls)
            onCallsOpened()
        }
    }
    LaunchedEffect(sharedDraft) {
        val draft = sharedDraft?.draft
        if (draft != null) {
            val accepted = app.chat.openSharedDraft(draft, inCurrentConversation = sharedDraft.inCurrentConversation)
            if (accepted) {
                nav.reset()
                selectedChat = false
            }
            onSharedDraftOpened(accepted, draft)
        }
    }
    // 消费任务或内部通知入口提交的自身操作请求。
    suspend fun openSelfFile(file: com.wangzan101.mika.self.SelfFileRequest) {
        if (!AttachFiles.openSent(context, file.conversationId, file.path)) {
            Toast.makeText(context, R.string.self_file_failed, Toast.LENGTH_SHORT).show()
        }
    }
    fun openSelfUrl(url: String, newTab: Boolean = false, show: Boolean = true) {
        nav.push(Route.Browser)
        val browser = UserBrowser.of(context)
        val error = if (newTab) browser.openInNewTab(url, select = show) else browser.open(url)
        error?.let { Toast.makeText(context, R.string.self_browser_failed, Toast.LENGTH_SHORT).show() }
    }
    fun openSelfLogin(host: String) {
        nav.push(Route.Browser)
        UserBrowser.of(context).openFavorite(com.wangzan101.mika.browser.FavoriteSite(host, loggedIn = false))
            ?.let { Toast.makeText(context, R.string.self_browser_failed, Toast.LENGTH_SHORT).show() }
    }
    val selfRequest by app.selfUi.request.collectAsState()
    LaunchedEffect(selfRequest?.id) {
        val r = selfRequest ?: return@LaunchedEffect
        when {
            r.url != null -> openSelfUrl(r.url, r.newTab, r.show)
            r.loginHost != null -> openSelfLogin(r.loginHost)
            r.file != null -> openSelfFile(r.file)
            r.screen != null -> nav.push(r.screen.route())
        }
        app.selfUi.consumed(r.id)
    }
    val release = remember { Build.VERSION.RELEASE }
    // 结果卡片上点了「看看」:打开技能分段
    val memoryRuntime = remember { MemoryRuntime.of(context) }
    val phoneSetup = remember { PhoneServices.of(context).setupPrompt }
    val openMemory by memoryRuntime.openRequest.collectAsState()
    LaunchedEffect(openMemory) { if (openMemory != null) nav.push(Route.Memory) }
    LaunchedEffect(openTeach) {
        if (openTeach) {
            nav.push(Route.Teach)
            onTeachOpened()
        }
    }
    // 第一次打开:欢迎 → 配置模型 → 手机操作;配过模型的跳过前两步,手机操作已就绪或看过引导的跳过最后一步
    val onboardingState = remember { OnboardingState(context) }
    fun onboardingInputs() = Onboarding.Inputs(
        hasMainModel = store.roles.value.main != null,
        modelSetupDone = onboardingState.modelSetupDone(),
        phoneNeeded = status.builtinShell != BuiltinShellStatus.Running && status.sdkInt >= Prerequisites.MIN_SDK,
        phoneGuideSeen = phoneSetup.guideSeen(),
    )
    fun goOnboarding(step: OnboardingStep?) {
        onboarding = step
        when (step) {
            // 上手的每一步都直接放在对话页上面一层,做完回到对话页
            OnboardingStep.Welcome -> nav.show(Route.Welcome)
            OnboardingStep.Model -> nav.show(Route.ModelSetup)
            OnboardingStep.Phone -> { setupRepair = false; nav.show(Route.PhoneSetup) }
            null -> nav.reset()
        }
    }
    LaunchedEffect(Unit) {
        if (onboarding == null && requestedConversation == null && nav.current != Route.Personal) {
            Onboarding.start(onboardingInputs())?.let(::goOnboarding)
        }
    }
    val phoneSetupNeeded by phoneSetup.needed.collectAsState()
    // 页面有自己的返回处理时(设置页里的子页、侧栏)由它们先接;这里只管退回上一页
    val back: () -> Unit = {
        if (nav.current == Route.Memory) memoryRuntime.requestOpen(null)
        nav.back()
    }
    BackHandler(enabled = nav.canGoBack, onBack = back)
    // 聊天页离开组合树时保留列表位置和输入内容，返回设置页等子页面后原样恢复。
    val screenStates = rememberSaveableStateHolder()
    LaunchedEffect(app.conversations, screenStates) {
        app.conversations.deletions.collect { id -> screenStates.removeState("research:$id") }
    }
    var showSpaceCreator by rememberSaveable { mutableStateOf(false) }
    val createMiniApp: () -> Unit = { showSpaceCreator = true }
    when (nav.current) {
        Route.PhoneSetup -> PhoneSetupScreen(status, setupRepair, onFix, onboarding = onboarding == OnboardingStep.Phone) {
            phoneSetup.markGuideSeen()
            if (onboarding == OnboardingStep.Phone) goOnboarding(null) else nav.back()
        }
        Route.Welcome -> WelcomeScreen { goOnboarding(OnboardingStep.Model) }
        Route.ModelSetup -> {
            val inOnboarding = onboarding == OnboardingStep.Model
            ModelSetupScreen(
                store, onboarding = inOnboarding,
                onBack = { if (inOnboarding) goOnboarding(OnboardingStep.Welcome) else nav.back() },
                onDone = {
                    if (inOnboarding) {
                        onboardingState.markModelSetupDone()
                        goOnboarding(Onboarding.next(OnboardingStep.Model, onboardingInputs()))
                    } else nav.back()
                },
            )
        }
        Route.Chat, Route.Personal -> screenStates.SaveableStateProvider(nav.current.name) {
            // 对话页重新看得见(回到前台、从别的页面回来):补上别处存进来的轮次,接上别处开始的任务
            LifecycleStartEffect(Unit) {
                app.chat.refresh()
                onStopOrDispose {}
            }
            ChatWithDrawer(
                vm = app.chat,
                check = check,
                reduceMotion = MikaTheme.reduceMotion,
                conversations = { ConversationStore.shared(context).list() },
                conversationChanges = ConversationStore.shared(context).changes,
                conversationTitle = { ConversationStore.shared(context).title(it) },
                search = ConversationStore.shared(context).search,
                onPlans = { nav.pushFromDrawer(Route.Plans) },
                onOpenPlan = { id -> focusedPlan = id; nav.pushFromDrawer(Route.Plans) },
                onOpenCallTask = { id -> focusedCallTask = id; nav.pushFromDrawer(Route.Calls) },
                onScenes = { nav.pushFromDrawer(Route.Scenes) },
                onMemory = { nav.pushFromDrawer(Route.Memory) },
                onKnowledgeGraph = { nav.pushFromDrawer(Route.KnowledgeGraph) },
                onOpenMiniApp = { id -> com.wangzan101.mika.miniapp.MiniAppActivity.open(context, id) },
                onCreateMiniApp = createMiniApp,
                onModels = { nav.pushFromDrawer(Route.Models) },
                accessibilityEnabled = status.accessibility == com.wangzan101.mika.settings.AccessibilityState.On,
                onPhoneSetup = { openPhoneOps = true; nav.pushFromDrawer(Route.Settings) },
                onWechat = { openWechat = true; nav.pushFromDrawer(Route.Settings) },
                onWebSearch = { openWebSearch = true; nav.pushFromDrawer(Route.Settings) },
                onSpeechModel = { nav.pushFromDrawer(Route.SpeechModel) },
                onReadoutModel = { nav.pushFromDrawer(Route.VoiceModel) },
                onSettings = { nav.pushFromDrawer(Route.Settings) },
                onCalls = { nav.pushFromDrawer(Route.Calls) },
                onScreens = { nav.pushFromDrawer(Route.Screens) },
                updateAvailable = AboutCopy.drawerDot(updateState),
                unhandledCalls = callHistory.count { !it.handled },
                callsListening = when (callState.autoAnswerStage) {
                    com.wangzan101.mika.calls.CallAutoAnswerStage.OFF,
                    com.wangzan101.mika.calls.CallAutoAnswerStage.BLOCKED,
                    com.wangzan101.mika.calls.CallAutoAnswerStage.PAUSED -> false
                    else -> true
                },
                currentVersion = com.wangzan101.mika.BuildConfig.VERSION_NAME,
                reopen = nav.reopenDrawer,
                onReopened = nav::drawerReopened,
                onPersonal = { nav.show(Route.Personal) },
                onNewSideChat = {
                    newModeConversation()
                    nav.reset()
                },
                onRegularChat = {
                    val id = app.chat.ui.value.conversationId
                    if (id == personalWorkId) showPersonalWork()
                    else {
                        selectedChat = null
                        nav.reset()
                        if (id != null) routingScope.launch {
                            val last = withContext(Dispatchers.IO) { app.conversations.turns(id).lastOrNull() }
                            if (nav.current == Route.Chat && app.chat.ui.value.conversationId == id && selectedChat == null) {
                                selectedChat = id in app.researchChat.pending.value || last?.research == true
                            }
                        }
                    }
                },
                resetKey = nav.resetSerial,
            ) { openDrawer ->
                Box(Modifier.fillMaxSize()) {
                    var saveMikaCall by remember { mutableStateOf<((List<Turn>) -> Unit)?>(null) }
                    var mikaCallPersonal by remember { mutableStateOf(false) }
                    var voiceGreeted by rememberSaveable { mutableStateOf(false) }
                    fun openMikaCall(research: Boolean, personal: Boolean = false) {
                        if (saveMikaCall != null) return
                        mikaCallPersonal = personal
                        if (personal) {
                            saveMikaCall = app.personal::recordConversationTurns
                        } else {
                            val id = app.chat.ui.value.conversationId ?: app.conversations.newConversation()
                            saveMikaCall = { turns -> app.conversations.appendVoiceCall(id, turns, false) }
                        }
                    }
                    fun closeMikaCall() {
                        saveMikaCall = null
                        voiceGreeted = false
                        onVoiceCallOpened()
                    }
                    LaunchedEffect(requestedVoiceCall) {
                        if (requestedVoiceCall) openMikaCall(research = false)
                    }
                    LaunchedEffect(Unit) {
                        app.openVoiceCall.collect { openMikaCall(research = false) }
                    }
                    saveMikaCall?.let { save ->
                        MikaVoiceCallDialog(app.calls, onConfigure = {
                            closeMikaCall()
                            nav.push(Route.CallModel)
                        }, onDismiss = { closeMikaCall() }, greet = !voiceGreeted, onGreeted = { voiceGreeted = true }, delegate = { words, progress ->
                            coroutineScope {
                                val route = VoiceCallRoute(app, this, progress)
                                try {
                                    if (sendByIntent(words, mikaCallPersonal, call = route)) route.awaitResult(words)
                                    else context.getString(R.string.mika_voice_call_request_failed)
                                } finally {
                                    if (!isActive) route.cancelStartedWork(words)
                                }
                            }
                        }, saveTranscript = { turns ->
                            try {
                                save(turns)
                            } catch (_: Exception) {
                                withContext(Dispatchers.Main.immediate) {
                                    Toast.makeText(app, R.string.mika_voice_call_transcript_failed, Toast.LENGTH_LONG).show()
                                }
                            }
                        })
                    }
                    val readyRelease = readyUpdate?.takeIf { autoUpdate && it.apkUrl == updateState.update?.apkUrl }
                    val updateBackdrop = if (readyRelease != null) rememberGlassBackdrop() else null
                    Box(Modifier.fillMaxSize().glassSource(updateBackdrop)) {
                        val inPersonal = nav.current == Route.Personal
                        var personalTask by rememberSaveable { mutableStateOf<String?>(null) }
                        val personalProfile: @Composable () -> Unit = {
                            PersonalConversationProfile(
                                app.personal, memoryRuntime, personalTask, { personalTask = it },
                                onOpenTask = { id -> app.chat.openPersonalTask(id); nav.reset() },
                            )
                        }
                        if (inPersonal && personalChat) screenStates.SaveableStateProvider("personal-chat") {
                            val pending by app.researchChat.pending.collectAsState()
                            PersonalAgentScreen(
                                runtime = app.personal,
                                voice = app.voice,
                                onSelectTask = { personalTask = it.id },
                                onPickSpeech = { nav.push(Route.SpeechModel) },
                                onVoiceCall = { openMikaCall(research = true, personal = true) },
                                modeHeader = { usage ->
                                    ConversationModeHeader(
                                        true, selectedModel(ModelRole.Chat), usage,
                                        onMode = { chat -> if (!chat) showPersonalWork() },
                                        onModel = { openModeModels(ModelRole.Chat) },
                                        onOpenDrawer = openDrawer,
                                        profile = personalProfile, conversationId = "personal-main",
                                        reasoning = { ConversationReasoning(store, ModelRole.Chat) },
                                    )
                                },
                                researchDraft = pending["personal-main"],
                                onResearchSend = { sendByIntent(it, inPersonal = true) },
                                onTransfer = { question, answer ->
                                    showPersonalWork()
                                    prepareWorkTransfer(Turn(question, answer, "succeeded"))
                                },
                            )
                        } else if (!inPersonal && (selectedChat ?: (conversationUi.exchanges.isEmpty() &&
                                conversationUi.sharedDraft == null && conversationUi.attachments.isEmpty() &&
                                conversationUi.input.isBlank()))) {
                            val id = conversationUi.conversationId
                            screenStates.SaveableStateProvider("research:$id") {
                                ResearchConversationScreen(
                                    app = app,
                                    id = id,
                                    model = selectedModel(ModelRole.Chat),
                                    onOpenDrawer = openDrawer,
                                    onNew = ::newModeConversation,
                                    onMode = { selectedChat = it },
                                    onModel = { openModeModels(ModelRole.Chat) },
                                    onSend = { sendByIntent(it, inPersonal = false) },
                                    onTransfer = ::prepareWorkTransfer,
                                    onPickSpeech = { nav.push(Route.SpeechModel) },
                                    onVoiceCall = { openMikaCall(research = true) },
                                )
                            }
                        } else ChatScreen(
                            vm = app.chat,
                            check = check,
                            modeHeader = { usage, otherRunning ->
                                ConversationModeHeader(
                                    false, selectedModel(ModelRole.Main), usage,
                                    onMode = { chat -> if (inPersonal) personalChat = chat else selectedChat = chat },
                                    onModel = { openModeModels(ModelRole.Main) },
                                    onOpenDrawer = openDrawer,
                                    onNew = if (inPersonal) null else ::newModeConversation,
                                    runningElsewhere = otherRunning,
                                    profile = if (inPersonal) personalProfile else null,
                                    title = if (inPersonal) null else conversationUi.conversationId?.let(app.conversations::title),
                                    conversationId = conversationUi.conversationId,
                                    reasoning = { ConversationReasoning(store, ModelRole.Main) },
                                )
                            },
                            transferDraft = transferredThread != null && transferredThread == conversationUi.conversationId &&
                                conversationUi.quote != null,
                            frames = app.taskState.frames,
                            webOpen = app.tasks.webScreenOpen,
                            pipInput = app.taskState.pipInput,
                            pipOperateEnabled = FeatureFlags.get(context).pipOperate(),
                            reduceMotion = MikaTheme.reduceMotion,
                            onOpenDrawer = openDrawer,
                            openSettings = { nav.push(Route.Settings) },
                            openRun = { runId = it; nav.push(Route.Run) },
                            openReport = { reportRunId = it; nav.push(Route.Report) },
                            openPlayback = { reportRunId = it; playbackScreenshotId = null; nav.push(Route.Playback) },
                            phoneSetupNeeded = phoneSetupNeeded && status.builtinShell != BuiltinShellStatus.Running,
                            openPhoneSetup = { onFix(Fix.OpenPhoneSetup) },
                            loadSource = { id ->
                                withContext(Dispatchers.IO) { evidenceSource(RunStore(context).events(id)) { ConfirmationNotifier.appLabel(context, it) } }
                            },
                            openSource = { id, legacy ->
                                sourceRunId = id
                                sourceLegacyText = legacy
                                nav.push(Route.Source)
                            },
                            voice = app.voice,
                            openSpeechModel = { nav.push(Route.SpeechModel) },
                            onVoiceCall = { openMikaCall(research = false) },
                            onOpenPersonas = if (personasOn) ({ nav.push(Route.Persona) }) else ({}),
                            onOpenTeach = { hint ->
                                app.teach.prefill(hint)
                                nav.push(Route.Teach)
                            },
                        )
                    }
                    var installUpdate by remember { mutableStateOf<ReleaseInfo?>(null) }
                    readyRelease?.let { release ->
                        UpdateReadyCapsule(
                            release,
                            onInstall = {
                                installUpdate = release
                                app.automaticUpdates.dismiss(release)
                            },
                            onTimeout = { app.automaticUpdates.dismiss(release) },
                            onDisable = { app.automaticUpdates.setEnabled(false) },
                            backdrop = updateBackdrop,
                            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 54.dp),
                        )
                    }
                    installUpdate?.let { release ->
                        UpdateSheet(release, BuildConfig.VERSION_NAME, BuildConfig.BETA,
                            onOpenUrl = { openInBrowser(context, it) }, onDismiss = { installUpdate = null })
                    }
                }
            }
        }
        Route.Settings -> screenStates.SaveableStateProvider("settings") {
            val autonomous by app.approvals.autonomous.collectAsState()
            SettingsScreen(store, status, release, onFix, onBack = back, onOpenMemory = { nav.push(Route.Memory) },
                onOpenModels = { nav.push(Route.Models) }, onOpenSpeech = { nav.push(Route.SpeechModel) },
                onOpenVoice = { nav.push(Route.VoiceModel) },
                onOpenPersonas = if (personasOn) ({ nav.push(Route.Persona) }) else null,
                autonomous = autonomous, onAutonomous = app.approvalControl::setAutonomous,
                updateVersion = updateState.update?.version, onOpenAbout = { nav.push(Route.About) },
                mcpServers = app.mcpServers,
                onOpenBrowser = { nav.push(Route.Browser) },
                onOpenFiles = {
                    filesFromDrawer = true
                    filesConversation = app.chat.ui.value.conversationId
                    nav.push(Route.Files)
                },
                onOpenMiniApps = { nav.push(Route.MiniApps) },
                openPhoneOps = openPhoneOps, onPhoneOpsOpened = { openPhoneOps = false },
                openWechat = openWechat, onWechatOpened = { openWechat = false },
                openWebSearch = openWebSearch, onWebSearchOpened = { openWebSearch = false })
        }
        Route.Persona -> if (personasOn) PersonaScreen(app.personas, onBack = back) else LaunchedEffect(Unit) { nav.back() }
        Route.Models -> {
            ModelsScreen(store, onBack = back, onOpenSpeech = { nav.push(Route.SpeechModel) },
                onOpenVoice = { nav.push(Route.VoiceModel) }, onOpenUsage = { nav.push(Route.Usage) }, initialRole = requestedModelRole)
        }
        Route.CallModel -> CallSettingsScreen(app.calls, onBack = back, standalone = true, openModelCredentials = true)
        Route.VoiceModel -> VoiceModelScreen(app, onBack = back, onCallModel = { nav.push(Route.CallModel) })
        Route.Usage -> UsageScreen(app.usage, store, onBack = back, onOpenUrl = { openInBrowser(context, it) })
        Route.SpeechModel -> SpeechModelScreen(store, onBack = back)
        Route.About -> {
            AboutScreen(
                versionName = BuildConfig.VERSION_NAME, build = BuildConfig.GIT_HASH, beta = BuildConfig.BETA,
                update = updateState,
                issueUrl = remember {
                    MikaLinks.issueUrl(
                        MikaLinks.Device(
                            Build.MANUFACTURER, Build.MODEL, Build.VERSION.RELEASE, Build.VERSION.SDK_INT,
                            BuildConfig.VERSION_NAME, BuildConfig.GIT_HASH,
                        ),
                    )
                },
                onCheck = app.updates::checkInBackground,
                autoUpdate = autoUpdate,
                onAutoUpdate = app.automaticUpdates::setEnabled,
                onOpenUrl = { openInBrowser(context, it) },
                onSaveQr = { QrImage.saveToPictures(context) },
                onOpenLicense = { nav.push(Route.License) },
                onBack = back,
                diagnostics = {
                    Diagnostics.render(DiagnosticsCollector.collect(context, status))
                },
            )
        }
        Route.License -> LicensesScreen(onBack = back)
        Route.Browser -> BrowserScreen(remember { UserBrowser.of(context) }, onBack = back)
        Route.Files -> FileLibraryScreen(app.chat, filesConversation, filesFromDrawer, onBack = back,
            onOpenSpaces = { nav.push(Route.MiniApps) }, onAdded = { id ->
            app.chat.openConversation(id)
            val opened = app.chat.ui.value.conversationId == id
            if (opened) nav.reset()
            opened
        }, onOpenSource = { id, target ->
            app.chat.openConversationAt(id, target)
            val opened = app.chat.ui.value.conversationId == id
            if (opened) nav.reset()
            opened
        })
        Route.Memory, Route.KnowledgeGraph -> {
            val openGraph = nav.current == Route.KnowledgeGraph
            val registry = remember { WebSites.registry(context) }
            val sites by registry.entries.collectAsState()
            val webSites = WebSitesState(
                sites = sites,
                onOpenLogin = { WebHandover.showLogin(context, it) },
                onLogout = { WebSites.login(context).logout(it) },
                onLogoutAll = { WebSites.logoutAll(context) },
            )
            val routeStore = remember { FileRouteStore.shared(context) }
            var routeList by remember { mutableStateOf<List<com.wangzan101.mika.core.replay.Route>?>(null) }
            // 第一次取记忆要读盘解密,放到后台线程;页面的协程跟着这一屏走
            val vmScope = rememberCoroutineScope()
            LaunchedEffect(Unit) { routeList = withContext(Dispatchers.IO) { runCatching { routeStore.all() }.getOrNull() } }
            val vm by produceState<MemoryViewModel?>(null, openGraph) {
                value = withContext(Dispatchers.IO) {
                    val bundled = GuideCatalog.loadBundled()
                    MemoryViewModel(
                        memoryRuntime.store(), memoryRuntime.settings(), memoryRuntime.skills(),
                        vmScope, memoryRuntime.file().brokenNotice,
                        wipe = { memoryRuntime.scope.launch(Dispatchers.IO) { memoryRuntime.wipeAll() } },
                        onForgotten = { id -> memoryRuntime.scope.launch(Dispatchers.IO) { memoryRuntime.stripMemory(setOf(id)) } },
                        runnableScripts = bundled.runnableScripts(),
                        appDrafts = memoryRuntime.appKnowledge(),
                        builtinSkillNames = bundled.items.map { it.name }.toSet(),
                        onSkillRetired = { app.teach.forget(it) },
                    ).also { if (openGraph) it.setViewMode(MemoryViewMode.Graph) }
                }
            }
            vm?.let { m ->
                // 从结果卡片的「看看」进来:直接看技能分段
                LaunchedEffect(m) {
                    val open = memoryRuntime.openRequest.value
                    if (open != null) m.select(if (open.draftId != null) Segment.Pending else Segment.Skills)
                }
                MemoryDataScreen(
                    m, webSites, routeList,
                    onClearRoutes = {
                        vmScope.launch { routeList = withContext(Dispatchers.IO) { routeStore.clear(); routeStore.all() } }
                    },
                    onImportRoute = { r, replace ->
                        vmScope.launch {
                            routeList = withContext(Dispatchers.IO) { if (replace) routeStore.putReplacing(r) else routeStore.put(r); routeStore.all() }
                        }
                    },
                    onBack = { memoryRuntime.requestOpen(null); back() },
                    importRequest = openMemory?.import,
                )
            }
        }
        Route.Run -> {
            val id = runId
            val vm = remember(id) { id?.let { RunTimelineViewModel(
                    RunStore(context), it, resolveMemory = app.chat::usedMemoryTexts,
                    alive = { run -> app.taskState.runs.value.any { r -> r.runId.value == run } },
                ) } }
            if (vm != null) RunTimelineScreen(vm, back) else LaunchedEffect(Unit) { nav.back() }
        }
        Route.Report, Route.Playback -> {
            val id = reportRunId
            val vm = remember(id) { id?.let { TaskReportViewModel(RunStore(context), it) } }
            if (vm == null) LaunchedEffect(Unit) { nav.back() }
            else if (nav.current == Route.Report) TaskReportScreen(vm, back,
                onReplay = { playbackScreenshotId = it; nav.push(Route.Playback) },
                onTimeline = { runId = id; nav.push(Route.Run) })
            else TaskPlaybackScreen(vm, playbackScreenshotId, back)
        }
        Route.Source -> {
            val vm = remember(sourceRunId, sourceLegacyText) {
                SourceViewModel(RunStore(context), sourceRunId, sourceLegacyText) { ConfirmationNotifier.appLabel(context, it) }
            }
            SourceScreen(vm, back)
        }
        Route.Plans -> PlansScreen(context, onBack = back, onOpenConversation = {
            app.chat.openConversation(it)
            nav.reset()
        }, onPickSpeech = { nav.push(Route.SpeechModel) }, focusPlanId = focusedPlan, onFocusPlanConsumed = { focusedPlan = null })
        Route.Scenes -> ScenesScreen(context, onBack = back, onPlans = { nav.push(Route.Plans) }, onOpenConversation = {
            app.chat.openConversation(it)
            nav.reset()
        })
        Route.Teach -> TeachScreen(
            app.teach,
            onBack = { nav.back() },
        )
        Route.Screens -> ScreensScreen(app.taskState, onBack = back, onOpenConversation = {
            app.chat.openConversation(it)
            nav.reset()
        })
        Route.Calls -> CallSettingsScreen(app.calls, onBack = back, standalone = true, initialHistoryCallId = focusedCallHistoryId, voice = app.voice, onPickSpeech = { nav.push(Route.SpeechModel) }, focusTaskId = focusedCallTask, onFocusTaskConsumed = { focusedCallTask = null })
        Route.MiniApps -> com.wangzan101.mika.miniapp.ui.MiniAppsPage(onBack = back, onNew = createMiniApp)
    }
    if (showSpaceCreator) {
        com.wangzan101.mika.miniapp.ui.SpaceCreatorSheet(
            onDismiss = { showSpaceCreator = false },
            onGenerate = { prompt ->
                showSpaceCreator = false
                if (app.chat.openSharedDraft(com.wangzan101.mika.chat.SharedDraft("", prompt), inCurrentConversation = false)) {
                    nav.reset()
                    app.chat.send(prompt, check)
                }
            },
            onOpenDraft = { prompt ->
                showSpaceCreator = false
                if (app.chat.openSharedDraft(com.wangzan101.mika.chat.SharedDraft("", prompt), inCurrentConversation = false)) {
                    nav.reset()
                }
            },
        )
    }
}

/** 自身工具能打开的 Mika 顶层页;只给这几页,不给权限/root/开发者子页。 */
private fun com.wangzan101.mika.core.self.SelfScreen.route(): Route = when (this) {
    com.wangzan101.mika.core.self.SelfScreen.Chat -> Route.Chat
    com.wangzan101.mika.core.self.SelfScreen.Settings -> Route.Settings
    com.wangzan101.mika.core.self.SelfScreen.Memory -> Route.Memory
    com.wangzan101.mika.core.self.SelfScreen.Plans -> Route.Plans
    com.wangzan101.mika.core.self.SelfScreen.Browser -> Route.Browser
    com.wangzan101.mika.core.self.SelfScreen.Models -> Route.Models
    com.wangzan101.mika.core.self.SelfScreen.Usage -> Route.Usage
    com.wangzan101.mika.core.self.SelfScreen.Screens -> Route.Screens
    com.wangzan101.mika.core.self.SelfScreen.About -> Route.About
}
