package com.wangzan101.mika.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.settings.SystemStatus
import com.wangzan101.mika.settings.notificationOverview
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.MikaCard
import com.wangzan101.mika.ui.components.PageScaffold
import com.wangzan101.mika.ui.components.RowChevron
import com.wangzan101.mika.ui.components.RowValue
import com.wangzan101.mika.ui.components.SelectChip
import com.wangzan101.mika.ui.components.TileTone
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import com.wangzan101.mika.voice.LocalSpeechModels
import com.wangzan101.mika.voice.LocalTtsModelId
import com.wangzan101.mika.voice.LocalTtsModels
import com.wangzan101.mika.voice.OfflineVoicePackManager
import com.wangzan101.mika.voice.OfflineVoicePackState
import com.wangzan101.mika.voice.OfflineVoicePackTier
import com.wangzan101.mika.voice.SpeechEngineSpec
import com.wangzan101.mika.voice.isOnWifi
import com.wangzan101.mika.voice.totalApproxSizeMb
import kotlinx.coroutines.launch

/** 统一「语音与播报」中心：把零配置离线语音包、ASR、TTS、来电与通知收敛到同一心智模型。 */
@Composable
fun VoiceHubScreen(
    status: SystemStatus,
    onBack: () -> Unit,
    onOpenSpeech: () -> Unit,
    onOpenVoice: () -> Unit,
    onOpenCalls: () -> Unit,
    onOpenNotifications: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as? MikaApp
    val packState by OfflineVoicePackManager.state.collectAsState()
    val voiceState by app?.voiceSettings?.state?.collectAsState() ?: remember { mutableStateOf(null) }
    val speechChoice by app?.speech?.choice?.collectAsState() ?: remember { mutableStateOf(null) }
    val speechReady = LocalSpeechModels.isReady(context)
    var tier by rememberSaveable { mutableStateOf(OfflineVoicePackTier.Standard) }
    val ttsReady = LocalTtsModels.isReady(context, tier.ttsModel)
    val pendingMb = totalApproxSizeMb(tier, speechReady, ttsReady)
    val onWifi = remember(context, packState) { isOnWifi(context) }
    val scope = rememberCoroutineScope()
    val sampleText = stringResource(R.string.voice_sample_text)

    val asrSummary = when {
        app == null -> ""
        speechChoice is com.wangzan101.mika.voice.SpeechChoice.LocalSenseVoice && speechReady ->
            stringResource(R.string.speech_local_sensevoice_model)
        else -> when (app.voice.spec()) {
            is SpeechEngineSpec.LocalSenseVoice -> stringResource(R.string.speech_local_sensevoice_model)
            is SpeechEngineSpec.Doubao -> stringResource(R.string.speech_doubao_provider)
            is SpeechEngineSpec.FunAsr, is SpeechEngineSpec.Bailian -> stringResource(R.string.speech_bailian_provider)
            is SpeechEngineSpec.System -> stringResource(R.string.speech_system)
            is SpeechEngineSpec.Provider -> stringResource(R.string.role_speech)
            is SpeechEngineSpec.Unavailable -> stringResource(R.string.settings_not_set)
        }
    }
    val ttsSummary = when {
        voiceState?.useLocalTts == true && LocalTtsModels.isReady(context, voiceState!!.localTtsModel) -> {
            val id = LocalTtsModels.resolveReadyModel(context, voiceState!!.localTtsModel) ?: voiceState!!.localTtsModel
            stringResource(if (id == LocalTtsModelId.KokoroV11) R.string.voice_kokoro_tts_model else R.string.voice_local_tts_model)
        }
        voiceState?.useDoubao == true -> stringResource(R.string.voice_doubao_tts)
        voiceState?.choice != null -> voiceState!!.choice!!.model
        else -> stringResource(R.string.settings_not_set)
    }
    val (baseNotifText, notifTone) = StatusCopy.notificationSummary(status.notificationOverview().summary)
    val notifText = when {
        voiceState?.readNotices == true && voiceState?.readNoticesHeadsetOnly == true && voiceState?.readNoticesVoiceReply == true ->
            stringResource(R.string.voice_hub_notif_headset_reply)
        voiceState?.readNotices == true && voiceState?.readNoticesHeadsetOnly == true ->
            stringResource(R.string.voice_hub_notif_headset)
        voiceState?.readNotices == true ->
            stringResource(R.string.voice_hub_notif_readout_on)
        else -> baseNotifText
    }

    VoiceHubContent(
        tier = tier,
        onTierChange = { tier = it },
        packState = packState,
        allReady = speechReady && ttsReady,
        pendingMb = pendingMb,
        onWifi = onWifi,
        asrSummary = asrSummary,
        ttsSummary = ttsSummary,
        notifText = notifText,
        notifTone = notifTone,
        onInstallPack = {
            if (app != null) OfflineVoicePackManager.startInstall(app, tier, previewSampleText = sampleText)
        },
        onCancelPack = { OfflineVoicePackManager.cancel() },
        onPreviewPack = {
            if (app != null) {
                scope.launch {
                    runCatching { app.speakWithLocalStream(sampleText, app.voicePlayer, preview = true) }
                }
            }
        },
        onBack = onBack,
        onOpenSpeech = onOpenSpeech,
        onOpenVoice = onOpenVoice,
        onOpenCalls = onOpenCalls,
        onOpenNotifications = onOpenNotifications,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VoiceHubContent(
    tier: OfflineVoicePackTier,
    onTierChange: (OfflineVoicePackTier) -> Unit,
    packState: OfflineVoicePackState,
    allReady: Boolean,
    pendingMb: Int,
    onWifi: Boolean,
    asrSummary: String,
    ttsSummary: String,
    notifText: String,
    notifTone: com.wangzan101.mika.ui.components.ValueTone,
    onInstallPack: () -> Unit,
    onCancelPack: () -> Unit,
    onPreviewPack: () -> Unit,
    onBack: () -> Unit,
    onOpenSpeech: () -> Unit,
    onOpenVoice: () -> Unit,
    onOpenCalls: () -> Unit,
    onOpenNotifications: () -> Unit,
) {
    val c = MikaTheme.colors
    PageScaffold(stringResource(R.string.voice_hub_title), onBack) {
        val tierName = stringResource(
            if (tier == OfflineVoicePackTier.Standard) R.string.voice_kokoro_tts_model else R.string.voice_local_tts_model,
        )
        val cardTone = if (allReady) TileTone.Ok else TileTone.Accent
        val (iconBg, iconFg) = cardTone.colors(c)
        val cardSubtitle = if (allReady) {
            stringResource(R.string.voice_pack_ready_sub, tierName)
        } else {
            stringResource(R.string.voice_pack_sub, pendingMb)
        }
        MikaCard(Modifier.padding(bottom = 12.dp).testTag("voice-hub-pack-card")) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.size(36.dp).background(iconBg, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(if (allReady) MikaIcons.Check else MikaIcons.Download, null, Modifier.size(20.dp), tint = iconFg)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(if (allReady) R.string.voice_pack_ready else R.string.voice_pack_title), style = MikaType.BodyStrong, color = c.ink)
                        Text(cardSubtitle, style = MikaType.Caption, color = c.ink3)
                    }
                }
                val downloading = packState as? OfflineVoicePackState.Downloading
                if (!allReady) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SelectChip(
                            stringResource(R.string.voice_pack_tier_standard),
                            selected = tier == OfflineVoicePackTier.Standard,
                            onClick = { if (downloading == null) onTierChange(OfflineVoicePackTier.Standard) },
                        )
                        SelectChip(
                            stringResource(R.string.voice_pack_tier_compact),
                            selected = tier == OfflineVoicePackTier.Compact,
                            onClick = { if (downloading == null) onTierChange(OfflineVoicePackTier.Compact) },
                        )
                    }
                    Text(
                        if (onWifi) stringResource(R.string.voice_pack_wifi_hint)
                        else stringResource(R.string.voice_pack_cellular_warn, pendingMb),
                        style = MikaType.Hint,
                        color = if (onWifi) c.ink3 else c.warn,
                    )
                }
                if (downloading != null) {
                    val d = downloading.detail
                    val pct = if (d.totalBytes > 0L) ((d.downloadedBytes * 100L) / d.totalBytes).toInt().coerceIn(0, 100) else 0
                    val progress = if (d.totalBytes > 0L) (d.downloadedBytes.toFloat() / d.totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
                    Text(
                        stringResource(
                            if (downloading.stage == OfflineVoicePackState.Stage.Asr) R.string.voice_pack_installing_asr
                            else R.string.voice_pack_installing_tts,
                            d.fileName,
                            pct,
                        ),
                        style = MikaType.Caption,
                        color = c.ink2,
                    )
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    MikaButton(
                        stringResource(R.string.cancel),
                        onCancelPack,
                        Modifier.fillMaxWidth(),
                        kind = ButtonKind.Tonal,
                        size = ButtonSize.Small,
                    )
                } else if (allReady) {
                    MikaButton(
                        stringResource(R.string.voice_pack_preview_play),
                        onPreviewPack,
                        Modifier.fillMaxWidth(),
                        kind = ButtonKind.Tonal,
                        size = ButtonSize.Small,
                    )
                } else {
                    if (packState is OfflineVoicePackState.Error) {
                        Text(packState.message, style = MikaType.Hint, color = c.bad)
                    }
                    MikaButton(
                        stringResource(R.string.voice_pack_install, pendingMb),
                        onInstallPack,
                        Modifier.fillMaxWidth().testTag("voice-pack-install-btn"),
                        size = ButtonSize.Small,
                    )
                }
            }
        }

        GroupLabel(stringResource(R.string.voice_hub_title))
        GroupCard {
            ListRow(
                MikaIcons.Mic,
                stringResource(R.string.voice_hub_asr_title),
                stringResource(R.string.role_speech_what),
                first = true,
                tone = TileTone.Accent,
                onClick = onOpenSpeech,
            ) {
                if (asrSummary.isNotBlank()) RowValue(asrSummary)
                RowChevron()
            }
            ListRow(
                MikaIcons.Sound,
                stringResource(R.string.voice_hub_tts_title),
                stringResource(R.string.role_voice_what),
                tone = TileTone.Accent,
                onClick = onOpenVoice,
            ) {
                if (ttsSummary.isNotBlank()) RowValue(ttsSummary)
                RowChevron()
            }
            ListRow(
                MikaIcons.Phone,
                stringResource(R.string.voice_hub_calls_title),
                stringResource(R.string.calls_entry_sub),
                tone = TileTone.Ok,
                onClick = onOpenCalls,
            ) { RowChevron() }
            ListRow(
                MikaIcons.Bell,
                stringResource(R.string.voice_hub_notif_title),
                stringResource(R.string.voice_hub_notif_sub),
                tone = TileTone.Warn,
                onClick = onOpenNotifications,
            ) {
                RowValue(notifText, notifTone)
                RowChevron()
            }
        }
    }
}
