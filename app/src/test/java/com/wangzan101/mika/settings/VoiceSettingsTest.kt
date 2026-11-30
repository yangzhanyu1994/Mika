package com.wangzan101.mika.settings

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import com.wangzan101.mika.settings.FeatureFlagsCapsuleTest.MemoryPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceSettingsTest {
    @Test fun settingsPageAndChatShareLiveConfiguration() {
        val prefs = MemoryPrefs()
        val context = object : ContextWrapper(null), VoiceSettings.Owner {
            override val voiceSettings = VoiceSettings(prefs)
            override fun getApplicationContext(): Context = this
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = prefs
        }
        val chat = VoiceSettings.get(context)
        val settings = VoiceSettings.get(context)
        val choice = VoiceChoice("p", "tts", TtsProtocol.OpenAiSpeech, "alloy", 1.2f)
        settings.setChoice(choice)
        settings.setAutoRead(true)
        assertSame(settings, chat)
        assertEquals(choice, chat.state.value.choice)
        assertTrue(chat.state.value.autoRead)
        settings.setEnabled(false)
        assertFalse(chat.state.value.enabled)
        assertSame(chat, VoiceSettings.get(context))
    }

    @Test fun freshDefaultsAreReadableButDoNotAutoSpeak() {
        val state = VoiceSettings(MemoryPrefs()).state.value
        assertTrue(state.enabled)
        assertNull(state.choice)
        assertFalse(state.autoRead)
        assertFalse(state.speakTool)
        assertEquals(VoiceSettingsState.DEFAULT_MAX_CHARS, state.maxCharsPerSpeak)
    }

    @Test fun choiceAndFlagsSurviveARestart() {
        val prefs = MemoryPrefs()
        val settings = VoiceSettings(prefs)
        val choice = VoiceChoice("p1", "gpt-4o-mini-tts", TtsProtocol.OpenAiSpeech, "alloy", 1.2f)
        settings.setChoice(choice)
        settings.setAutoRead(true)
        settings.setSpeakTool(true)
        settings.setMaxChars(300)
        settings.setEnabled(false)

        val restarted = VoiceSettings(prefs).state.value
        assertEquals(choice, restarted.choice)
        assertTrue(restarted.autoRead)
        assertTrue(restarted.speakTool)
        assertEquals(300, restarted.maxCharsPerSpeak)
        assertFalse(restarted.enabled)
    }

    @Test fun badJsonFallsBackToDefaults() {
        val prefs = MemoryPrefs()
        prefs.edit().putString("voice_settings", "not json").commit()
        val state = VoiceSettings(prefs).state.value
        assertNull(state.choice)
        assertFalse(state.autoRead)
        assertEquals(VoiceSettingsState.DEFAULT_MAX_CHARS, state.maxCharsPerSpeak)
    }

    @Test fun incompleteChoiceIsDropped() {
        val prefs = MemoryPrefs()
        prefs.edit().putString("voice_settings", """{"providerId":"p","model":"m","protocol":"unknown"}""").commit()
        assertNull(VoiceSettings(prefs).state.value.choice)
    }

    @Test fun maxCharsAndSpeedAreClamped() {
        val prefs = MemoryPrefs()
        val settings = VoiceSettings(prefs)
        settings.setMaxChars(0)
        assertEquals(1, settings.state.value.maxCharsPerSpeak)
        settings.setMaxChars(999_999)
        assertEquals(VoiceSettingsState.MAX_CHARS_LIMIT, settings.state.value.maxCharsPerSpeak)
        settings.setChoice(VoiceChoice("p", "m", TtsProtocol.GeminiTts, "Kore", 9f))
        assertEquals(4.0f, settings.state.value.choice!!.speed)
    }

    @Test fun capabilitiesFollowProtocol() {
        val settings = VoiceSettings(MemoryPrefs())
        assertNull(settings.capabilities())
        settings.setChoice(VoiceChoice("p", "m", TtsProtocol.OpenAiSpeech, "alloy"))
        assertTrue("mp3" in settings.capabilities()!!.formats)
        settings.setChoice(VoiceChoice("p", "m", TtsProtocol.GeminiTts, "Kore"))
        assertEquals(setOf("wav"), settings.capabilities()!!.formats)
    }

    @Test fun localTtsAndReadNoticesFlagsPersistAndMutuallyExcludeOnline() {
        val prefs = MemoryPrefs()
        val settings = VoiceSettings(prefs)
        assertFalse(settings.state.value.useLocalTts)
        assertFalse(settings.state.value.readNotices)

        settings.setUseDoubao(true)
        assertTrue(settings.state.value.useDoubao)
        settings.setUseLocalTts(true)
        assertTrue(settings.state.value.useLocalTts)
        assertFalse(settings.state.value.useDoubao)
        assertFalse(settings.state.value.hasModel(doubaoConfigured = true, localTtsReady = false))
        assertTrue(settings.state.value.hasModel(doubaoConfigured = false, localTtsReady = true))
        assertEquals(setOf("wav"), settings.capabilities()!!.formats)

        settings.setReadNotices(true)
        val reloaded = VoiceSettings(prefs).state.value
        assertTrue(reloaded.useLocalTts)
        assertTrue(reloaded.readNotices)

        settings.setChoice(VoiceChoice("p1", "tts-1", TtsProtocol.OpenAiSpeech, "alloy"))
        assertFalse(settings.state.value.useLocalTts)
    }

    @Test fun kokoroModelSpeakerAndSpeedPersistWithClamping() {
        val prefs = MemoryPrefs()
        val settings = VoiceSettings(prefs)
        assertEquals(com.wangzan101.mika.voice.LocalTtsModelId.KokoroV11, settings.state.value.localTtsModel)
        assertEquals(3, settings.state.value.localTtsSpeakerId)
        assertEquals(1.0f, settings.state.value.localTtsSpeed)

        settings.setLocalTtsModel(com.wangzan101.mika.voice.LocalTtsModelId.MeloZhEn)
        settings.setLocalTtsSpeakerId(53)
        settings.setLocalTtsSpeed(3.0f)

        val reloaded = VoiceSettings(prefs).state.value
        assertEquals(com.wangzan101.mika.voice.LocalTtsModelId.MeloZhEn, reloaded.localTtsModel)
        assertEquals(53, reloaded.localTtsSpeakerId)
        assertEquals(2.0f, reloaded.localTtsSpeed)
    }
}
