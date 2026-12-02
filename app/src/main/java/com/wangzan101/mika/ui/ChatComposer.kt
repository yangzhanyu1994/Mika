package com.wangzan101.mika.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.R
import com.wangzan101.mika.core.agent.QuoteMessage
import com.wangzan101.mika.task.QueuedFollowUp
import com.wangzan101.mika.ui.components.GlassBackdrop
import com.wangzan101.mika.ui.components.GlassBar
import com.wangzan101.mika.ui.components.geminiComposerGlow
import com.wangzan101.mika.ui.components.keepsKeyboard
import com.wangzan101.mika.ui.components.pageBackground
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaSize
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import com.wangzan101.mika.voice.HoldToTalk
import com.wangzan101.mika.voice.VoiceSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** 面板高度:没见过键盘时的默认值,以及跟着键盘时的上下限。 */
private val PanelDefault = 320.dp
private val PanelMin = 280.dp
private val PanelMax = 420.dp
/** 让给键盘时最多等这么久(毫秒)。 */
private const val YIELD_MS = 700L

/** 「＋」面板:关着、开着、正让给键盘(点了输入框:键盘升起来时面板跟着矮下去,键盘到位再关)。 */
private enum class Panel { Closed, Open, Yielding }

/**
 * 玻璃胶囊输入栏:左边「＋」,右边发送(没内容时灰);任务在跑时多一个停止,输入框的灰字提示插话会交给当前任务。
 * 「＋」点开的附件面板([attachPanel])在输入栏下面、占键盘那块位置,和键盘互换:开面板收键盘,
 * 再点「＋」(这时是 ×)或点输入框就收起面板、换成键盘;返回先收面板。待发的附件在输入栏上方一排([PendingTray])。
 */
@Composable
internal fun Composer(
    modifier: Modifier,
    text: String,
    onText: (String) -> Unit,
    mode: ComposerMode,
    hasHistory: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    /** 任务进行中补充消息交给谁;只影响下次发送。 */
    followUpMode: FollowUpMode = FollowUpMode.Steer,
    /** 这个对话明确排队、还没开始的下一件。 */
    queued: List<QueuedFollowUp> = emptyList(),
    onFollowUpMode: (FollowUpMode) -> Unit = {},
    onCancelQueued: (String) -> Unit = {},
    onEditQueued: (String) -> Unit = {},
    onStartQueued: () -> Unit = {},
    /** 显示中的任务状态,选择器据此说「下一步生效」还是「继续后生效」。 */
    followUpStatus: ExchangeStatus? = null,
    /** 沙箱就绪、没有任务在跑时才有「＋」;点开是这块面板。 */
    attachPanel: (@Composable () -> Unit)? = null,
    /** 附件已启用但此刻不能加(任务在跑、插话模式):「＋」还在,点了提示改切队列。 */
    attachBlocked: Boolean = false,
    /** 「＋」面板里的「教 Mika」。点了先收起面板。 */
    onTeach: (() -> Unit)? = null,
    onSavedTasks: (() -> Unit)? = null,
    attachments: List<PendingAttachment> = emptyList(),
    importing: Boolean = false,
    rejected: List<String> = emptyList(),
    overLimit: Int = 0,
    onRemove: (String) -> Unit = {},
    onDismissRejected: () -> Unit = {},
    /** 要随下一句话发出去的引用;有时输入框上方一张小条,× 去掉。 */
    quote: QuoteMessage.Quote? = null,
    onRemoveQuote: () -> Unit = {},
    editRequest: Int = 0,
    focusRequest: Int = 0,
    rotatingHintIds: List<Int> = emptyList(),
    /** 输入栏后面那层内容的画面;为 null 时输入栏不做模糊、用不透明底。 */
    backdrop: GlassBackdrop? = null,
    reduceMotion: Boolean = false,
    /** 按住说话从这里开会话;null 时输入框只能打字。 */
    voice: VoiceSource? = null,
    /** 说完的字;调用方把它接在已有的字后面,不自动发送。 */
    onVoiceText: (String) -> Unit = {},
    /** 松开在「在听」卡片里(「松开 发送」)说完的字:调用方接上已有的字直接发出。没给时没有「松开 发送」。 */
    onVoiceSend: ((String) -> Unit)? = null,
    voiceAutoSend: Boolean = false,
    /** 「还不能语音输入」里的「去选」:到设置里选转文字。 */
    onPickSpeech: () -> Unit = {},
    /** 任务在跑时说的话交给谁:卡片顶上写「插话给『…』」。 */
    steerTarget: String? = null,
    /** 按着说话时为 true:对话内容跟着虚化。 */
    onVoiceHolding: (Boolean) -> Unit = {},
    sendFromIme: Boolean = false,
    draftKey: String? = null,
    idlePlaceholder: String? = null,
    sendEnabled: Boolean = true,
    thinkVoiceMotion: Boolean = false,
    /** 输入栏上方的人格 chip;为 null 时不显示。 */
    personaBar: (@Composable () -> Unit)? = null,
    onVoiceCall: (() -> Unit)? = null,
    thinking: Boolean = false,
) {
    val c = MikaTheme.colors
    var fieldFocused by remember { mutableStateOf(false) }
    // 底部从页面底色淡出到透明,输入栏是浮在上面的玻璃
    val fade = remember(c) { Brush.verticalGradient(0f to c.bg.copy(alpha = 0f), 0.6f to c.bg.copy(alpha = if (c.isDark) 1f else 0.35f), 1f to c.bg.copy(alpha = if (c.isDark) 1f else 0.6f)) }
    val busy = mode == ComposerMode.Busy
    val context = LocalContext.current
    // 附件功能开着就保留「＋」;任务在跑、插话模式时点它只提示,不展开面板
    val showAttach = attachPanel != null || attachBlocked
    val density = LocalDensity.current
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val field = remember { FocusRequester() }
    val ime = WindowInsets.ime
    val nav = WindowInsets.navigationBars
    var panel by rememberSaveable { mutableStateOf(Panel.Closed) }
    // 「松开 发送」和发送键一样先收起附件面板
    val vh = key(draftKey) { rememberVoiceHold(voice, onVoiceText, onVoiceSend?.let { send -> { text -> panel = Panel.Closed; send(text) } }, voiceAutoSend) }
    val vState = voiceState(vh)
    val voiceHolding = vh?.holding == true
    LaunchedEffect(voiceHolding) { onVoiceHolding(voiceHolding) }
    LaunchedEffect(editRequest) {
        if (editRequest > 0) {
            panel = Panel.Closed
            field.requestFocus()
            keyboard?.show()
        }
    }
    LaunchedEffect(focusRequest) {
        if (focusRequest <= 0) return@LaunchedEffect
        delay(120)
        runCatching {
            field.requestFocus()
            keyboard?.show()
        }
    }
    val rotating = hintLines(rotatingHintIds)
    // 面板和键盘一样高:记下见过的键盘高度(在导航栏之上的那段),没见过时用默认高度
    var keyboardPx by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(ime, nav, density) {
        snapshotFlow { ime.getBottom(density) - nav.getBottom(density) }.collect { if (it > keyboardPx) keyboardPx = it }
    }
    // 输入框聚焦时长按留给系统的选字、粘贴(悬浮、分体、实体键盘也一样);没聚焦时输入框上盖一层按住说话的手势
    val voiceGesture = vh != null && (!fieldFocused || voiceHolding)
    // 键盘从弹着到收起(返回键、键盘自己的收起键):输入框跟着失焦,又能按住说话。只看键盘的变化,实体键盘(从不弹出)不受影响
    LaunchedEffect(ime, density, vh != null) {
        if (vh == null) return@LaunchedEffect
        var wasUp = false
        snapshotFlow { ime.getBottom(density) > 0 }.collect { up ->
            if (wasUp && !up && fieldFocused) focus.clearFocus()
            wasUp = up
        }
    }
    // 输入框外面的字一变(说完填进来、点了示例),光标放到末尾,接着说或接着打都在后面
    var fieldValue by remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    val shownValue = if (fieldValue.text == text) fieldValue else TextFieldValue(text, TextRange(text.length))
    val panelPx = with(density) {
        if (keyboardPx > 0) keyboardPx.coerceIn(PanelMin.roundToPx(), PanelMax.roundToPx()) else PanelDefault.roundToPx()
    }
    LaunchedEffect(attachPanel == null) { if (attachPanel == null) panel = Panel.Closed }
    BackHandler(enabled = panel == Panel.Open) { panel = Panel.Closed }
    // 让给键盘:等键盘升到差不多面板高(没有键盘弹出来时最多等一会儿)再关
    LaunchedEffect(panel, panelPx) {
        if (panel != Panel.Yielding) return@LaunchedEffect
        withTimeoutOrNull(YIELD_MS) {
            snapshotFlow { ime.getBottom(density) - nav.getBottom(density) }.first { it >= panelPx * 9 / 10 }
        }
        panel = Panel.Closed
    }
    val togglePanel: () -> Unit = {
        if (panel == Panel.Open) {
            panel = Panel.Yielding
            field.requestFocus()
            keyboard?.show()
        } else {
            focus.clearFocus()
            keyboard?.hide()
            panel = Panel.Open
        }
    }
    val submitSend = {
        panel = Panel.Closed
        focus.clearFocus()
        keyboard?.hide()
        onSend()
    }
    val turn by animateFloatAsState(if (panel == Panel.Open) 45f else 0f, if (reduceMotion) snap() else tween(200), label = "plus")
    Box(
        modifier.fillMaxWidth()
            .pageBackground(c.bg, fade)
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
            .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 6.dp),
    ) {
        Column(Modifier.fillMaxWidth()) {
            personaBar?.let { it() }
            if (busy || (mode == ComposerMode.Answer && (showAttach || attachments.isNotEmpty()))) {
                FollowUpModeBar(followUpMode, onFollowUpMode, followUpStatus)
            }
            FollowUpTray(queued, active = mode != ComposerMode.Idle, onEdit = onEditQueued, onCancel = onCancelQueued, onStartNow = onStartQueued)
            quote?.let { QuoteChip(it, onRemoveQuote, Modifier.padding(bottom = 6.dp)) }
            if (attachments.isNotEmpty()) PendingTray(attachments, onRemove, Modifier.padding(bottom = 2.dp))
            if (importing || rejected.isNotEmpty() || overLimit > 0) {
                Column(Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (importing) Text(AttachCopy.IMPORTING, style = MikaType.Caption, color = c.ink3)
                    if (rejected.isNotEmpty() || overLimit > 0) {
                        val why = listOfNotNull(
                            rejected.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.chat_attach_unavailable, it.joinToString(stringResource(R.string.list_sep))) },
                            overLimit.takeIf { it > 0 }?.let(AttachCopy::overLimit),
                        ).joinToString("\n")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(why, Modifier.weight(1f), style = MikaType.Caption, color = c.warn)
                            TextLink(stringResource(R.string.ok_got_it), onDismissRejected)
                        }
                    }
                }
            }
            if (vh != null) {
                val title = if (busy && !steerTarget.isNullOrBlank()) stringResource(R.string.voice_steer_to, steerTarget)
                else stringResource(R.string.voice_listening)
                VoiceFloat(vh, vState, title, backdrop, reduceMotion, thinkVoiceMotion)
            }
            Box(Modifier.fillMaxWidth()) {
            GlassBar(
                Modifier.fillMaxWidth().keepsKeyboard().geminiComposerGlow(
                    focused = fieldFocused,
                    voiceActive = voiceHolding || busy || thinking,
                    reduceMotion = reduceMotion,
                    isDark = c.isDark,
                    shape = MikaShapes.Composer,
                ),
                backdrop,
            ) {
                if (showAttach) {
                    val label = if (panel == Panel.Open) AttachCopy.CLOSE else AttachCopy.ADD
                    val blockedHint = stringResource(R.string.attach_blocked_running)
                    Box(
                        Modifier.size(MikaSize.IconButton).clip(CircleShape)
                            .clickable(enabled = !importing, onClickLabel = label, onClick = {
                                if (attachBlocked) {
                                    Toast.makeText(context, blockedHint, Toast.LENGTH_SHORT).show()
                                } else togglePanel()
                            }),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(MikaIcons.Plus, label, Modifier.size(MikaSize.Icon).graphicsLayer { rotationZ = turn }, tint = c.ink)
                    }
                }
                if (onSavedTasks != null) {
                    IconButton(onClick = { keyboard?.hide(); onSavedTasks() },
                        modifier = Modifier.testTag("composer-saved-tasks")) {
                        Icon(MikaIcons.Star, stringResource(R.string.recommendations_title), Modifier.size(MikaSize.Icon), tint = c.ink)
                    }
                }
                Box(Modifier.weight(1f).padding(start = if (showAttach) 2.dp else 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)) {
                    val converting = vState is HoldToTalk.State.Converting
                    if (text.isEmpty() && !converting) {
                        if (mode == ComposerMode.Idle && idlePlaceholder != null) {
                            Text(idlePlaceholder, style = MikaType.Body, color = c.ink3, maxLines = 1)
                        } else if (rotating.isNotEmpty() && mode == ComposerMode.Idle) {
                            RotatingPlaceholder(rotating, active = !fieldFocused, reduceMotion = reduceMotion, Modifier.fillMaxWidth())
                        } else if (vh != null) VoicePlaceholder(mode, followUpMode)
                        else Text(ChatCopy.placeholder(mode, hasHistory, followUpMode), style = MikaType.Body, color = c.ink3, maxLines = 1)
                    }
                    BasicTextField(
                        shownValue,
                        { v -> fieldValue = v; if (v.text != text) onText(v.text) },
                        Modifier.fillMaxWidth().testTag("composer-field").focusRequester(field)
                            .alpha(if (converting) 0f else 1f)
                            // 面板开着时点输入框:面板让给键盘
                            .onFocusChanged {
                                fieldFocused = it.isFocused
                                if (it.isFocused && panel == Panel.Open) panel = Panel.Yielding
                            },
                        textStyle = MikaType.Body.copy(color = c.ink, textDirection = TextDirection.Content),
                        cursorBrush = SolidColor(c.accent),
                        maxLines = 5,
                        keyboardOptions = if (sendFromIme) KeyboardOptions(imeAction = ImeAction.Send) else KeyboardOptions.Default,
                        keyboardActions = if (sendFromIme) KeyboardActions(onSend = {
                            if (sendEnabled && AttachTray.canSend(text, attachments, importing)) submitSend()
                        }) else KeyboardActions.Default,
                    )
                    // 服务商松开后在转:输入框里转圈,转好的字填进来
                    if (converting) {
                        if (thinkVoiceMotion) Box(Modifier.align(Alignment.CenterStart)) {
                            ResearchThinkingOrb(OrbMotion.Connecting, 20.dp, animated = !reduceMotion)
                        } else VoiceConverting(Modifier.align(Alignment.CenterStart))
                    }
                    if (voiceGesture && vh != null) {
                        Box(Modifier.matchParentSize().holdToTalk(vh) { field.requestFocus(); keyboard?.show() })
                    }
                }
                val canSend = sendEnabled && AttachTray.canSend(text, attachments, importing)
                // 键盘出来以后长按输入框留给系统的选字、粘贴(悬浮、分体、实体键盘也一样);没聚焦时输入框上盖一层按住说话的手势
                if (fieldFocused && vh != null) {
                    val hint = stringResource(R.string.voice_hold_to_talk)
                    Box(
                        Modifier.size(MikaSize.IconButton).testTag("composer-mic").holdToTalk(vh) { vh.toast = hint },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(MikaIcons.Mic, hint, Modifier.size(MikaSize.Icon), tint = c.ink)
                    }
                }
                if (onVoiceCall != null) {
                    val callLabel = stringResource(R.string.mika_voice_call)
                    Box(
                        Modifier.size(MikaSize.IconButton).clip(CircleShape).testTag("composer-voice-call")
                            .clickable(enabled = !voiceHolding && vState !is HoldToTalk.State.Converting, onClickLabel = callLabel) {
                                panel = Panel.Closed
                                focus.clearFocus()
                                keyboard?.hide()
                                onVoiceCall()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(MikaIcons.Handset, callLabel, Modifier.size(MikaSize.Icon), tint = c.ink)
                    }
                }
                // 任务在跑时停止一直在;写了字再多一个发送,发出去的话交给当前任务
                if (busy) {
                    Box(
                        Modifier.size(MikaSize.IconButton).background(c.ink, CircleShape).clip(CircleShape)
                            .clickable(onClickLabel = stringResource(R.string.chat_stop), onClick = onStop),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(MikaIcons.Stop, stringResource(R.string.chat_stop), Modifier.size(26.dp), tint = c.bg)
                    }
                }
                if (!busy || canSend) {
                    Box(
                        Modifier.size(MikaSize.IconButton)
                            .background(if (canSend) c.accent else c.greySoft, CircleShape)
                            .clip(CircleShape)
                            .clickable(enabled = canSend, onClickLabel = stringResource(R.string.chat_send)) { submitSend() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(MikaIcons.Up, stringResource(R.string.chat_send), Modifier.size(20.dp), tint = if (canSend) c.onAccent else c.ink3)
                    }
                }
            }
            if (vh != null) VoiceBarCover(vh, vState, reduceMotion, Modifier.matchParentSize())
            }
            if (vh != null) VoiceSheetHost(vh, onPickSpeech)
            if (panel != Panel.Closed && attachPanel != null) {
                // 键盘还在(刚开面板时正在收、让给键盘时正在升)的那一段从面板里扣掉:输入栏不跟着上下跳
                Box(
                    Modifier.fillMaxWidth().clipToBounds().layout { m, cons ->
                        val keyboardNow = (ime.getBottom(this) - nav.getBottom(this)).coerceAtLeast(0)
                        val shown = (panelPx - keyboardNow).coerceAtLeast(0)
                        val p = m.measure(Constraints.fixed(cons.maxWidth, panelPx))
                        layout(cons.maxWidth, shown) { p.place(0, 0) }
                    },
                ) {
                    Column(Modifier.fillMaxSize().padding(top = 4.dp)) {
                        if (onTeach != null && panel == Panel.Open) {
                            Text(
                                stringResource(R.string.teach_menu),
                                Modifier.fillMaxWidth().clickable { panel = Panel.Closed; onTeach() }
                                    .padding(horizontal = 16.dp, vertical = 10.dp).testTag("teach-mika"),
                                color = c.accent, style = MikaType.Body,
                            )
                        }
                        Box(Modifier.weight(1f)) { attachPanel() }
                    }
                }
            }
        }
    }
}
