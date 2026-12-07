package com.wangzan101.mika.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.calls.VolcRealtimeException
import com.wangzan101.mika.core.model.ModelError
import com.wangzan101.mika.core.model.TtsRequest
import com.wangzan101.mika.i18n.tr
import com.wangzan101.mika.settings.Provider
import com.wangzan101.mika.settings.ProviderConfig
import com.wangzan101.mika.settings.ProviderPresets
import com.wangzan101.mika.settings.TtsProtocol
import com.wangzan101.mika.settings.VoiceChoice
import com.wangzan101.mika.settings.VoiceProviderPreset
import com.wangzan101.mika.ui.components.FooterNote
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.InputRow
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.MikaDialog
import com.wangzan101.mika.ui.components.MikaSwitch
import com.wangzan101.mika.ui.components.PillTone
import com.wangzan101.mika.ui.components.RadioRow
import com.wangzan101.mika.ui.components.RowChevron
import com.wangzan101.mika.ui.components.SelectChip
import com.wangzan101.mika.ui.components.StatusPill
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import com.wangzan101.mika.voice.LocalModelDownloadState
import com.wangzan101.mika.voice.LocalTtsModelId
import com.wangzan101.mika.voice.LocalTtsModelManager
import com.wangzan101.mika.voice.LocalTtsModels
import com.wangzan101.mika.voice.VoicePlayback
import com.wangzan101.mika.voice.VoicePlayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

private const val PREVIEW_TIMEOUT_MS = 20_000L

private data class VoiceSetup(val label: String, val preset: VoiceProviderPreset, val provider: Provider?)

@Composable
internal fun VoiceModelScreen(app: MikaApp, onBack: () -> Unit, onCallModel: () -> Unit) {
    val settings = app.voiceSettings
    val store = app.providers
    val state by settings.state.collectAsState()
    val calls by app.calls.settings.state.collectAsState()
    val providers by store.providers.collectAsState()
    val keyRevisions by store.providerKeyRevisions.collectAsState()
    val player = remember(app) { VoicePlayer(app) }
    val playback by player.state.collectAsState()
    val scope = rememberCoroutineScope()
    val doubaoLabel = stringResource(R.string.voice_doubao_tts)
    val keyboard = LocalSoftwareKeyboardController.current
    val sample = stringResource(R.string.voice_sample_text)
    var setup by remember { mutableStateOf<VoiceSetup?>(null) }
    var apiKey by remember { mutableStateOf("") }
    var setupStatus by remember { mutableStateOf<String?>(null) }
    var testStatus by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var advanced by remember { mutableStateOf(false) }
    var custom by remember { mutableStateOf(false) }
    var requestJob by remember { mutableStateOf<Job?>(null) }
    val activeProvider = providers.firstOrNull { it.id == state.choice?.providerId }
    val presetProviders = remember(providers, keyRevisions, activeProvider) {
        VoiceProviderPreset.entries.associateWith { preset ->
            val official = providers.filter { preset.matches(it) && it.signIn == null }
            official.firstOrNull { it.id == activeProvider?.id && store.hasKey(it.id) }
                ?: official.firstOrNull { it.name == preset.storedLabel && store.hasKey(it.id) }
                ?: official.firstOrNull { store.hasKey(it.id) }
        }
    }
    val localTtsDownload by LocalTtsModelManager.state.collectAsState()
    val downloadingTtsModel by LocalTtsModelManager.activeModel.collectAsState()
    val kokoroReady = remember(localTtsDownload) { LocalTtsModels.isReady(app, LocalTtsModelId.KokoroV11) }
    val meloReady = remember(localTtsDownload) { LocalTtsModels.isReady(app, LocalTtsModelId.MeloZhEn) }
    val localTtsReady = kokoroReady || meloReady
    val activeLocalModel = remember(state.localTtsModel, kokoroReady, meloReady) {
        LocalTtsModels.resolveReadyModel(app, state.localTtsModel) ?: state.localTtsModel
    }
    var noticeAuthorized by remember { mutableStateOf(app.proactive.authorized()) }
    LifecycleStartEffect(Unit) {
        noticeAuthorized = app.proactive.authorized()
        onStopOrDispose {}
    }
    val ready = state.hasModel(calls.credentialsConfigured, localTtsReady) &&
        (state.useLocalTts || state.useDoubao || activeProvider != null)
    DisposableEffect(player) { onDispose { player.stop() } }

    fun openSetup(row: VoiceSetup) {
        if (busy) return
        player.stop()
        testStatus = null
        setupStatus = null
        apiKey = ""
        setup = row
    }

    fun closeSetup() {
        setup = null
        apiKey = ""
        setupStatus = null
    }

    fun cancelSetup() {
        requestJob?.cancel()
        closeSetup()
    }

    fun testFailure(error: Exception): String {
        val credentials = error is ModelError.Auth ||
            (error is VolcRealtimeException && error.kind == VolcRealtimeException.Kind.AUTH)
        val reason = when {
            error is TimeoutCancellationException -> tr(R.string.voice_test_timeout)
            credentials || error is ModelError.ModelNotAvailable || error is ModelError.IllegalHeader -> tr(R.string.voice_invalid_key)
            error is ModelError.Network || error is ModelError.Proxy -> tr(R.string.voice_test_network)
            error is ModelError.RateLimited || error is ModelError.QuotaExceeded -> tr(R.string.voice_test_quota)
            error is ModelError.BadResponse && error.message.orEmpty().contains("Doubao TTS code") ->
                tr(R.string.voice_doubao_tts_error, error.message.orEmpty().substringAfterLast(' '))
            else -> tr(R.string.retry)
        }
        return tr(R.string.voice_test_failed, reason)
    }

    Page(tr(R.string.role_voice), onBack) {
        GroupLabel(tr(R.string.voice_local_tts_group), Modifier.padding(top = 6.dp))
        LocalTtsSection(
            app = app,
            useLocalTts = state.useLocalTts,
            selectedModel = activeLocalModel,
            kokoroReady = kokoroReady,
            meloReady = meloReady,
            speakerId = state.localTtsSpeakerId,
            speed = state.localTtsSpeed,
            downloadingModel = downloadingTtsModel,
            downloadState = localTtsDownload,
            busy = busy,
            onPickModel = { id ->
                settings.setLocalTtsModel(id)
                settings.setUseLocalTts(true)
            },
            onPickSpeaker = settings::setLocalTtsSpeakerId,
            onPickSpeed = settings::setLocalTtsSpeed,
            onDownloadAndUse = { id ->
                LocalTtsModelManager.startDownload(app, id) {
                    settings.setLocalTtsModel(id)
                    settings.setUseLocalTts(true)
                }
            },
            onCancel = { LocalTtsModelManager.cancel() },
            onRemove = { id ->
                player.stop()
                LocalTtsModelManager.remove(app, id)
                if (settings.state.value.useLocalTts && settings.state.value.localTtsModel == id) {
                    val fallback = LocalTtsModels.resolveReadyModel(app, id)
                    if (fallback != null) settings.setLocalTtsModel(fallback)
                    else settings.setUseLocalTts(false)
                }
            },
        )

        GroupLabel(tr(R.string.voice_provider), Modifier.padding(top = 6.dp))
        GroupCard {
            VoiceProviderPreset.entries.forEachIndexed { index, preset ->
                val label = if (preset == VoiceProviderPreset.Doubao) doubaoLabel else preset.label
                val selected = !state.useDoubao && !state.useLocalTts && state.choice?.protocol == preset.protocol &&
                    activeProvider?.let(preset::matches) == true
                RadioRow(label, selected, first = index == 0, enabled = !busy,
                    onClick = { openSetup(VoiceSetup(label, preset, presetProviders[preset])) })
            }
            if (state.useDoubao) {
                ListRow(null, tr(R.string.assistant_readout_doubao), tr(R.string.voice_doubao_shared),
                    onClick = onCallModel) { RowChevron() }
            } else if (!state.useLocalTts && activeProvider != null && VoiceProviderPreset.entries.none { it.matches(activeProvider) }) {
                ListRow(null, ModelsCopy.providerName(activeProvider), state.choice?.model)
            }
        }

        val playing = playback == VoicePlayback.Playing || playback == VoicePlayback.Loading
        val testing = busy && setup == null
        MikaButton(
            tr(when {
                testing -> R.string.cancel
                playing -> R.string.terminal_stop
                else -> R.string.voice_test
            }),
            onClick = {
                when {
                    testing -> requestJob?.cancel()
                    playing -> player.stop()
                    else -> {
                        testStatus = null
                        busy = true
                        requestJob = scope.launch {
                            try {
                                var played = false
                                if (state.useLocalTts && localTtsReady) {
                                    played = app.speakWithLocalStream(sample, player, preview = true)
                                } else {
                                    withTimeout(PREVIEW_TIMEOUT_MS) {
                                        app.readReply(sample, preview = true) {
                                            player.play(it.bytes, it.mime)
                                            played = true
                                        }
                                    }
                                }
                                if (!played) testStatus = tr(R.string.calls_key_missing)
                            } catch (error: TimeoutCancellationException) {
                                testStatus = testFailure(error)
                            } catch (error: CancellationException) {
                                throw error
                            } catch (error: Exception) {
                                testStatus = testFailure(error)
                            } finally {
                                busy = false
                            }
                        }
                    }
                }
            },
            enabled = playing || testing || (ready && !busy),
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        )
        val status = when (val result = playback) {
            VoicePlayback.Playing -> tr(R.string.voice_playing)
            VoicePlayback.Loading -> tr(R.string.voice_loading)
            is VoicePlayback.Error -> tr(R.string.voice_play_failed, result.message)
            VoicePlayback.Idle -> if (testing) tr(R.string.voice_testing) else testStatus
        }
        status?.let { FooterNote(it, Modifier.padding(vertical = 6.dp)) }

        GroupCard {
            ListRow(null, tr(R.string.voice_enable), first = true,
                trailing = { MikaSwitch(state.enabled, settings::setEnabled) })
            ListRow(null, tr(R.string.voice_auto_read),
                trailing = { MikaSwitch(state.autoRead, settings::setAutoRead, enabled = state.enabled) })
            ListRow(
                null,
                tr(R.string.voice_read_notices),
                tr(if (localTtsReady) R.string.voice_read_notices_sub else R.string.voice_read_notices_need_model),
                trailing = {
                    MikaSwitch(state.readNotices, { on ->
                        settings.setReadNotices(on)
                        app.proactive.syncWatch()
                    })
                },
            )
            if (state.readNotices && !noticeAuthorized) {
                ListRow(
                    null,
                    tr(R.string.voice_read_notices_grant),
                    tr(R.string.voice_read_notices_grant_sub),
                    onClick = {
                        app.proactive.syncWatch()
                        app.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    },
                ) { RowChevron() }
            }
            if (state.readNotices) {
                ListRow(
                    null,
                    tr(R.string.voice_read_notices_headset),
                    tr(R.string.voice_read_notices_headset_sub),
                    trailing = { MikaSwitch(state.readNoticesHeadsetOnly, settings::setReadNoticesHeadsetOnly) },
                )
                ListRow(
                    null,
                    tr(R.string.voice_read_notices_allowed_only),
                    tr(R.string.voice_read_notices_allowed_only_sub),
                    trailing = { MikaSwitch(state.readNoticesAllowedAppsOnly, settings::setReadNoticesAllowedAppsOnly) },
                )
                ListRow(
                    null,
                    tr(R.string.voice_read_notices_reply),
                    tr(R.string.voice_read_notices_reply_sub),
                    trailing = { MikaSwitch(state.readNoticesVoiceReply, settings::setReadNoticesVoiceReply) },
                )
            }
        }
        FooterNote(tr(R.string.voice_hint))

        GroupCard {
            ListRow(null, tr(R.string.calls_advanced), first = true, onClick = { advanced = !advanced }) { RowChevron() }
        }
        if (advanced) {
            GroupLabel(tr(R.string.voice_task_audio))
            GroupCard {
                ListRow(null, tr(R.string.voice_speak_tool), tr(R.string.voice_speak_tool_detail), first = true,
                    trailing = { MikaSwitch(state.speakTool, settings::setSpeakTool) })
                ListRow(null, tr(R.string.voice_save_enabled), tr(R.string.voice_save_note),
                    trailing = { MikaSwitch(state.saveEnabled, settings::setSaveEnabled) })
                ListRow(null, tr(R.string.voice_ask_before_save),
                    trailing = { MikaSwitch(state.askBeforeSave, settings::setAskBeforeSave, enabled = state.saveEnabled) })
                InputRow(tr(R.string.voice_max_chars), state.maxCharsPerSpeak.toString(),
                    onChange = { it.toIntOrNull()?.let(settings::setMaxChars) }, placeholder = "2000", keyboard = KeyboardType.Number)
                FooterNote(tr(R.string.voice_char_limit_detail), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
            GroupCard {
                ListRow(null, tr(R.string.voice_custom_provider), tr(R.string.voice_custom_provider_detail),
                    first = true, onClick = { custom = !custom }) { RowChevron() }
            }
            if (custom) VoiceCustomSettings(providers, state.choice.takeUnless { state.useDoubao || state.useLocalTts }, settings::setChoice, busy)
        }
    }

    setup?.let { target ->
        val preset = target.preset
        val hasSavedKey = target.provider != null
        MikaDialog(
            onDismissRequest = ::cancelSetup,
            title = { Text(target.label) },
            text = {
                Column {
                    if (preset == VoiceProviderPreset.Doubao) FooterNote(tr(R.string.voice_doubao_tts_setup))
                    InputRow(ModelSetupCopy.API_KEY, apiKey, { if (!busy) apiKey = it }, "",
                        first = true, keyboard = KeyboardType.Password, secret = true)
                    if (hasSavedKey) FooterNote(tr(R.string.voice_key_reuse))
                    ModelKeyWebsite(preset.keyWebsite)
                    setupStatus?.let { FooterNote(it) }
                }
            },
            confirmButton = {
                TextButton(enabled = !busy && (apiKey.isNotBlank() || hasSavedKey), onClick = {
                    val replacement = apiKey.trim()
                    val maxChars = maxOf(state.maxCharsPerSpeak, sample.length)
                    keyboard?.hide()
                    busy = true
                    setupStatus = tr(R.string.voice_testing)
                    requestJob = scope.launch {
                        try {
                            val audio = withTimeout(PREVIEW_TIMEOUT_MS) {
                                withContext(Dispatchers.IO) {
                                    val key = replacement.ifEmpty { target.provider?.let { store.providerKey(it.id) }.orEmpty() }
                                    val model = store.voicePresetModel(preset, key, maxChars)
                                    model.synthesize(TtsRequest(sample.take(model.capabilities.maxChars), preset.voice.ifBlank { null }))
                                }
                            }
                            val provider = withContext(Dispatchers.IO) {
                                if (replacement.isEmpty()) checkNotNull(target.provider)
                                else store.connect(preset.storedLabel, preset.kind, preset.baseUrl, replacement, emptyList(), untested = true)
                            }
                            settings.setChoice(preset.choice(provider))
                            player.play(audio.bytes, audio.mime)
                            closeSetup()
                        } catch (error: TimeoutCancellationException) {
                            setupStatus = testFailure(error)
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            setupStatus = testFailure(error)
                        } finally {
                            busy = false
                        }
                    }
                }) { Text(tr(R.string.voice_test_use)) }
            },
            dismissButton = { TextButton(onClick = ::cancelSetup) { Text(tr(R.string.cancel)) } },
        )
    }
}

private val LOCAL_TTS_SPEEDS = listOf(0.85f, 1.0f, 1.15f, 1.25f)

private fun kokoroSpeakerName(id: Int): String = tr(
    when (id) {
        3 -> R.string.voice_kokoro_spk_1
        18 -> R.string.voice_kokoro_spk_2
        30 -> R.string.voice_kokoro_spk_3
        53 -> R.string.voice_kokoro_spk_4
        65 -> R.string.voice_kokoro_spk_5
        78 -> R.string.voice_kokoro_spk_6
        else -> R.string.voice_kokoro_spk_1
    },
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocalTtsSection(
    app: MikaApp,
    useLocalTts: Boolean,
    selectedModel: LocalTtsModelId,
    kokoroReady: Boolean,
    meloReady: Boolean,
    speakerId: Int,
    speed: Float,
    downloadingModel: LocalTtsModelId?,
    downloadState: LocalModelDownloadState,
    busy: Boolean,
    onPickModel: (LocalTtsModelId) -> Unit,
    onPickSpeaker: (Int) -> Unit,
    onPickSpeed: (Float) -> Unit,
    onDownloadAndUse: (LocalTtsModelId) -> Unit,
    onCancel: () -> Unit,
    onRemove: (LocalTtsModelId) -> Unit,
) {
    val c = MikaTheme.colors
    val downloading = downloadState as? LocalModelDownloadState.Downloading
    val error = (downloadState as? LocalModelDownloadState.Error)?.message
    val models = listOf(LocalTtsModelId.KokoroV11 to kokoroReady, LocalTtsModelId.MeloZhEn to meloReady)

    GroupCard {
        models.forEachIndexed { idx, (modelId, ready) ->
            val first = idx == 0
            val title = tr(if (modelId == LocalTtsModelId.KokoroV11) R.string.voice_kokoro_tts_model else R.string.voice_local_tts_model)
            val isDownloadingThis = downloading != null && downloadingModel == modelId
            if (ready) {
                val sizeMb = ((LocalTtsModels.installedBytes(app, modelId) + 512 * 1024) / (1024 * 1024)).toInt().coerceAtLeast(1)
                RadioRow(
                    title = title,
                    selected = useLocalTts && selectedModel == modelId,
                    first = first,
                    enabled = !busy && downloading == null,
                    subtitle = tr(R.string.voice_local_tts_ready_note, sizeMb),
                    onClick = { onPickModel(modelId) },
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusPill(tr(R.string.voice_local_tts_badge), PillTone.Ok)
                            Text(
                                tr(R.string.confirm_delete),
                                Modifier.clip(MikaShapes.Pill).clickable(enabled = !busy, onClick = { onRemove(modelId) })
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                style = MikaType.Hint, color = c.bad,
                            )
                        }
                    },
                )
            } else if (isDownloadingThis) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val mb = downloading!!.downloadedBytes / (1024.0 * 1024.0)
                    val totalMb = downloading.totalBytes / (1024.0 * 1024.0)
                    val progressText = if (downloading.totalBytes > 0L) {
                        String.format(java.util.Locale.US, "%.1f / %.1f MB", mb, totalMb)
                    } else {
                        String.format(java.util.Locale.US, "%.1f MB", mb)
                    }
                    Text("$title · " + tr(R.string.speech_local_downloading, downloading.fileName, progressText), style = MikaType.Body, color = c.ink)
                    if (downloading.totalBytes > 0L) {
                        val fraction = (downloading.downloadedBytes.toFloat() / downloading.totalBytes.toFloat()).coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier.fillMaxWidth(),
                            color = c.accent,
                            trackColor = c.accentSoft,
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = c.accent, trackColor = c.accentSoft)
                    }
                    MikaButton(tr(R.string.speech_local_cancel_download), onClick = onCancel, Modifier.fillMaxWidth())
                }
            } else {
                val note = if (modelId == LocalTtsModelId.KokoroV11) {
                    tr(R.string.voice_kokoro_tts_note, modelId.approxSizeMb)
                } else {
                    tr(R.string.voice_local_tts_note, modelId.approxSizeMb)
                }
                ListRow(
                    icon = null,
                    title = title,
                    subtitle = note,
                    first = first,
                    onClick = if (!busy && downloading == null) ({ onDownloadAndUse(modelId) }) else null,
                ) {
                    Text(tr(R.string.voice_local_tts_download), style = MikaType.Value, color = c.accent)
                }
            }
        }
    }

    if (useLocalTts && ((selectedModel == LocalTtsModelId.KokoroV11 && kokoroReady) || (selectedModel == LocalTtsModelId.MeloZhEn && meloReady))) {
        if (selectedModel == LocalTtsModelId.KokoroV11 && kokoroReady) {
            GroupLabel(tr(R.string.voice_name), Modifier.padding(top = 6.dp))
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                LocalTtsModels.KOKORO_SPEAKERS.forEach { spk ->
                    SelectChip(kokoroSpeakerName(spk.id), speakerId == spk.id, { if (!busy) onPickSpeaker(spk.id) })
                }
            }
        }
        GroupLabel(tr(R.string.voice_speed), Modifier.padding(top = 6.dp))
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            LOCAL_TTS_SPEEDS.forEach { sp ->
                val label = if (sp == 1.0f) "1.0x" else "${sp}x"
                SelectChip(label, kotlin.math.abs(speed - sp) < 0.01f, { if (!busy) onPickSpeed(sp) })
            }
        }
    }

    if (error != null) {
        FooterNote(error, Modifier.padding(top = 4.dp), color = c.bad)
    }
}

@Composable
private fun VoiceCustomSettings(
    providers: List<Provider>, choice: VoiceChoice?, select: (VoiceChoice) -> Unit, busy: Boolean,
) {
    val provider = providers.firstOrNull { it.id == choice?.providerId }
    if (providers.isEmpty()) FooterNote(tr(R.string.voice_no_providers))
    else GroupCard {
        providers.forEachIndexed { index, candidate ->
            RadioRow(ModelsCopy.providerName(candidate), candidate.id == choice?.providerId, first = index == 0, enabled = !busy,
                onClick = {
                    if (candidate.id != choice?.providerId) {
                        val preset = VoiceProviderPreset.entries.firstOrNull { it.matches(candidate) }
                        select(preset?.choice(candidate) ?: VoiceChoice(
                            candidate.id, "", if (candidate.kind == ProviderConfig.Kind.Gemini) TtsProtocol.GeminiTts else TtsProtocol.OpenAiSpeech,
                        ))
                    }
                })
        }
    }
    if (choice == null || provider == null) return
    val modelBest = ProviderPresets.isModelBest(provider.baseUrl)
    val fixedProtocol = choice.protocol == TtsProtocol.DeepSeekTts || choice.protocol == TtsProtocol.DoubaoTts
    GroupCard {
        if (!fixedProtocol) {
            InputRow(tr(R.string.voice_model_name), choice.model, onChange = { if (!busy) select(choice.copy(model = it)) },
                placeholder = "", first = true)
        }
        InputRow(tr(R.string.voice_name), choice.voice, onChange = { if (!busy) select(choice.copy(voice = it)) },
            placeholder = "", first = fixedProtocol)
        if (!modelBest && choice.protocol == TtsProtocol.OpenAiSpeech) {
            var speed by remember(provider.id) { mutableStateOf(choice.speed.toString()) }
            InputRow(tr(R.string.voice_speed), speed, onChange = {
                if (!busy) {
                    speed = it
                    it.toFloatOrNull()?.let { value -> select(choice.copy(speed = value)) }
                }
            }, placeholder = "1.0", keyboard = KeyboardType.Decimal)
        }
        if (!modelBest && !fixedProtocol) {
            RadioRow(tr(R.string.voice_protocol_openai), choice.protocol == TtsProtocol.OpenAiSpeech, enabled = !busy,
                onClick = { select(choice.copy(protocol = TtsProtocol.OpenAiSpeech)) })
            RadioRow(tr(R.string.voice_protocol_gemini), choice.protocol == TtsProtocol.GeminiTts, enabled = !busy,
                onClick = { select(choice.copy(protocol = TtsProtocol.GeminiTts)) })
            RadioRow(tr(R.string.voice_protocol_chat_completions_audio), choice.protocol == TtsProtocol.ChatCompletionsAudio, enabled = !busy,
                onClick = { select(choice.copy(protocol = TtsProtocol.ChatCompletionsAudio)) })
        }
    }
}
