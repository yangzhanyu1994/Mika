package com.wangzan101.mika.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.wangzan101.mika.R
import com.wangzan101.mika.ui.components.GeminiAuroraBackground
import com.wangzan101.mika.ui.components.geminiComposerGlow
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import java.util.Locale

internal val OrbMotion.callLabel: Int
    get() = when (this) {
        OrbMotion.Idle, OrbMotion.Listening -> R.string.mika_voice_call_speak
        OrbMotion.Speaking -> R.string.mika_voice_call_mika_speaking
        OrbMotion.Connecting -> R.string.calls_connecting
        OrbMotion.Thinking -> R.string.assistant_thinking
        OrbMotion.Searching -> R.string.assistant_searching
        OrbMotion.Observing -> R.string.mika_voice_call_observing
        OrbMotion.Working -> R.string.chat_working
        OrbMotion.Writing -> R.string.mika_voice_call_writing
        OrbMotion.Waiting -> R.string.screens_waiting
        OrbMotion.Complete -> R.string.result_completed
    }

private val CallBackground = Color(0xFF0B0D13)
private val CallInk = Color(0xFFF2F5FA)
private val CallAccent = Color(0xFF74CEFF)
private val CallBlue = Color(0xFF4285F4)
private val CallViolet = Color(0xFF9B72CB)
private val CallCyan = Color(0xFF24C1E0)

@Composable
internal fun MikaVoiceCallOverlay(
    active: Boolean,
    connected: Boolean,
    seconds: Long,
    motion: OrbMotion,
    connector: String?,
    needsTaskView: Boolean,
    input: Float,
    output: Float,
    message: Int,
    action: Int,
    showCancel: Boolean,
    lines: List<String> = emptyList(),
    onType: (String) -> Unit = {},
    onAction: () -> Unit,
    onDismiss: () -> Unit,
    speakerOn: Boolean = true,
    onSpeaker: () -> Unit = {},
) {
    val readable = MikaType.Body.copy(textAlign = TextAlign.Center)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val view = LocalView.current
        val window = (view.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.let {
                WindowCompat.getInsetsController(it, view).apply {
                    isAppearanceLightStatusBars = false
                    isAppearanceLightNavigationBars = false
                }
            }
        }
        val reduceMotion = MikaTheme.reduceMotion
        val level = maxOf(input, output).coerceIn(0f, 1f)
        val audioIntensity = when (motion) {
            OrbMotion.Speaking -> 1.18f + level * 0.55f
            OrbMotion.Listening -> 0.96f + level * 0.45f
            OrbMotion.Thinking, OrbMotion.Searching, OrbMotion.Working, OrbMotion.Observing, OrbMotion.Writing -> 1.08f
            else -> 0.72f
        }
        val fontScale = LocalDensity.current.fontScale
        val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val navigation = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        Box(
            Modifier.fillMaxSize().background(CallBackground),
            contentAlignment = Alignment.Center,
        ) {
            if (active) {
                GeminiAuroraBackground(
                    Modifier.matchParentSize(),
                    isDark = true,
                    reduceMotion = reduceMotion,
                    intensity = audioIntensity,
                    verticalBias = 0.45f,
                )
                BoxWithConstraints(Modifier.widthIn(max = 480.dp).fillMaxSize()) {
                    val headerDp = status.value + CallLayout.headerDropDp(fontScale) + 56f + if (connected) 78f else 0f
                    val buttonDp = 96f
                    val lift = CallLayout.hangupLiftDp(maxHeight.value, navigation.value, headerDp, buttonDp)
                    val used = (headerDp + buttonDp + navigation.value + lift).dp
                    val diameter = minOf(maxWidth * 0.72f, (maxHeight - used).coerceAtLeast(96.dp), 320.dp)
                    Column(
                        Modifier.fillMaxSize().padding(horizontal = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(top = status + CallLayout.headerDropDp(fontScale).dp).heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.size(38.dp).clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.07f))
                                    .testTag("mika-call-collapse"),
                            ) {
                                Icon(MikaIcons.Chevron, stringResource(R.string.mika_voice_call_collapse), Modifier.rotate(90f), tint = CallInk)
                            }
                            Text(
                                stringResource(R.string.app_name),
                                Modifier.weight(1f),
                                color = CallInk, style = MikaType.Title, textAlign = TextAlign.Center, maxLines = 1,
                            )
                            IconButton(
                                onClick = onSpeaker,
                                modifier = Modifier.size(38.dp).clip(CircleShape)
                                    .background(if (speakerOn) CallCyan.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.07f))
                                    .border(0.75.dp, if (speakerOn) CallCyan.copy(alpha = 0.36f) else Color.Transparent, CircleShape)
                                    .testTag("mika-call-speaker"),
                            ) {
                                Icon(
                                    if (speakerOn) MikaIcons.Sound else MikaIcons.Phone,
                                    stringResource(if (speakerOn) R.string.mika_voice_call_speaker_on else R.string.mika_voice_call_speaker_off),
                                    tint = if (speakerOn) CallAccent else CallInk,
                                )
                            }
                        }
                        if (connected) {
                            Row(
                                Modifier.padding(top = 10.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.06f))
                                    .border(0.75.dp, Color.White.copy(alpha = 0.10f), CircleShape)
                                    .padding(horizontal = 12.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                Box(Modifier.size(7.dp).background(Color(0xFF58D698), CircleShape))
                                Text(stringResource(R.string.mika_voice_call_connected), color = CallInk.copy(alpha = 0.92f), style = MikaType.Caption)
                            }
                            Text(
                                String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60),
                                Modifier.padding(top = 6.dp).testTag("mika-call-timer"),
                                color = CallInk,
                                style = readable.copy(fontFamily = FontFamily.Monospace, fontSize = 26.sp, fontWeight = FontWeight.Medium),
                            )
                        }
                        Column(
                            Modifier.weight(1f).verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            VoiceOrbStage(diameter, motion, input, output, reduceMotion)
                            Text(
                                text = if (connector != null) stringResource(R.string.progress_calling_mcp, connector)
                                else stringResource(message),
                                modifier = Modifier.padding(top = 6.dp).testTag("mika-call-state"),
                                color = CallInk,
                                style = readable.copy(fontWeight = FontWeight.Medium),
                            )
                            if (needsTaskView) {
                                TextButton(onClick = onDismiss) {
                                    Text(stringResource(R.string.mika_voice_call_open_task), color = CallAccent)
                                }
                            }
                            val recentLines = lines.takeLast(2)
                            if (recentLines.isNotEmpty()) {
                                Column(
                                    Modifier.padding(top = 10.dp)
                                        .widthIn(max = 320.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(Color.White.copy(alpha = 0.055f))
                                        .border(0.75.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(16.dp))
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    recentLines.forEachIndexed { idx, line ->
                                        val isLatest = idx == recentLines.lastIndex
                                        Text(
                                            line,
                                            Modifier.testTag("mika-call-work"),
                                            color = CallInk.copy(alpha = if (isLatest) 0.90f else 0.52f),
                                            style = MikaType.Caption.copy(textAlign = TextAlign.Center),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                            if (connected) CallComposer(onType, reduceMotion)
                        }
                        Column(
                            Modifier.padding(bottom = navigation + lift.dp)
                                .clip(CircleShape).clickable(role = Role.Button, onClick = onAction)
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                                .testTag("mika-call-hangup"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                Modifier.size(64.dp).drawBehind {
                                    drawCircle(
                                        Brush.radialGradient(listOf(Color(0x55FF5F5A), Color.Transparent)),
                                        radius = size.minDimension * 0.62f,
                                    )
                                },
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(Modifier.size(58.dp).background(Color(0xFFFF5F5A), CircleShape), contentAlignment = Alignment.Center) {
                                    Icon(MikaIcons.Handset, null, Modifier.size(27.dp).rotate(135f), tint = Color.White)
                                }
                            }
                            Text(stringResource(action), Modifier.padding(top = 4.dp), color = CallInk.copy(alpha = 0.9f), style = readable)
                        }
                    }
                }
            } else {
                Column(
                    Modifier.widthIn(max = 430.dp).verticalScroll(rememberScrollState())
                        .padding(start = 24.dp, end = 24.dp, top = status + 24.dp, bottom = navigation + 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(stringResource(R.string.mika_voice_call), color = CallInk, style = MikaType.Title)
                    Text(stringResource(message), Modifier.padding(top = 14.dp), color = CallInk, style = readable)
                    Row(Modifier.padding(top = 17.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (showCancel) TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), color = CallAccent) }
                        TextButton(onClick = onAction) { Text(stringResource(action), color = CallAccent) }
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceOrbStage(
    diameter: Dp,
    motion: OrbMotion,
    input: Float,
    output: Float,
    reduceMotion: Boolean,
) {
    val level = maxOf(input, output).coerceIn(0f, 1f)
    val smoothLevel by animateFloatAsState(
        targetValue = level,
        animationSpec = if (reduceMotion) snap() else tween(140),
        label = "orb-level",
    )
    val pulse = if (reduceMotion) 0f else {
        rememberInfiniteTransition(label = "orb-ripple").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
            label = "ripple-phase",
        ).value
    }
    val glowColor = when (motion) {
        OrbMotion.Speaking -> CallCyan
        OrbMotion.Listening -> CallBlue
        OrbMotion.Thinking, OrbMotion.Searching, OrbMotion.Working -> CallViolet
        else -> CallAccent
    }
    Box(
        Modifier.size(diameter + 28.dp).drawBehind {
            val maxR = size.minDimension * 0.5f
            val coreAlpha = (0.18f + smoothLevel * 0.24f).coerceAtMost(0.45f)
            drawCircle(
                Brush.radialGradient(
                    listOf(
                        glowColor.copy(alpha = coreAlpha),
                        CallBlue.copy(alpha = coreAlpha * 0.55f),
                        Color.Transparent,
                    ),
                ),
                radius = maxR * (0.84f + smoothLevel * 0.14f),
            )
            if (!reduceMotion && (motion == OrbMotion.Speaking || motion == OrbMotion.Listening || motion == OrbMotion.Working)) {
                val r1 = maxR * (0.76f + pulse * 0.22f)
                val a1 = (1f - pulse) * (0.16f + smoothLevel * 0.22f)
                drawCircle(glowColor.copy(alpha = a1), radius = r1, style = Stroke(width = 1.4.dp.toPx()))
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        MikaCallOrb(diameter, motion, input, output)
    }
}

@Composable
private fun CallComposer(onType: (String) -> Unit, reduceMotion: Boolean) {
    var text by remember { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    fun send() {
        val words = text.trim()
        if (words.isEmpty()) return
        text = ""
        focus.clearFocus()
        onType(words)
    }
    val hasText = text.isNotBlank()
    Row(
        Modifier.fillMaxWidth()
            .imePadding()
            .padding(top = 12.dp)
            .clip(CircleShape)
            .background(Color(0xFF151821).copy(alpha = 0.90f))
            .geminiComposerGlow(focused = focused, voiceActive = false, reduceMotion = reduceMotion, isDark = true, shape = CircleShape)
            .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BasicTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.weight(1f).onFocusChanged { focused = it.isFocused }.testTag("mika-call-input"),
            textStyle = MikaType.Body.copy(color = CallInk),
            cursorBrush = SolidColor(CallAccent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { send() }),
            singleLine = true,
            decorationBox = { inner ->
                Box(Modifier.padding(vertical = 4.dp)) {
                    if (text.isEmpty()) Text(stringResource(R.string.mika_voice_call_type_hint), color = CallInk.copy(alpha = 0.52f), style = MikaType.Body)
                    inner()
                }
            },
        )
        Box(
            Modifier.size(32.dp)
                .clip(CircleShape)
                .background(
                    if (hasText) Brush.linearGradient(listOf(CallBlue, CallViolet))
                    else SolidColor(Color.White.copy(alpha = 0.08f)),
                )
                .clickable(enabled = hasText, role = Role.Button, onClick = ::send),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                MikaIcons.Up,
                stringResource(R.string.chat_send),
                Modifier.size(17.dp),
                tint = if (hasText) Color.White else CallInk.copy(alpha = 0.45f),
            )
        }
    }
}
