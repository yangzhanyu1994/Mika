package com.wangzan101.mika.proactive

import android.media.AudioDeviceInfo
import com.wangzan101.mika.settings.FeatureFlagsCapsuleTest.MemoryPrefs
import com.wangzan101.mika.settings.VoiceSettings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoticeReadoutEnhancedTest {
    @Test fun detectsHeadsetAudioOutputs() {
        assertTrue(NoticeReadoutFormatter.isHeadsetOutputTypes(listOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)))
        assertTrue(NoticeReadoutFormatter.isHeadsetOutputTypes(listOf(AudioDeviceInfo.TYPE_WIRED_HEADSET)))
        assertTrue(NoticeReadoutFormatter.isHeadsetOutputTypes(listOf(AudioDeviceInfo.TYPE_BLE_HEADSET)))
        assertFalse(NoticeReadoutFormatter.isHeadsetOutputTypes(listOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)))
        assertFalse(NoticeReadoutFormatter.isHeadsetOutputTypes(emptyList()))
    }

    @Test fun persistsReadNoticeEnhancementFlags() {
        val prefs = MemoryPrefs()
        val settings = VoiceSettings(prefs)
        assertFalse(settings.state.value.readNoticesHeadsetOnly)
        assertFalse(settings.state.value.readNoticesAllowedAppsOnly)
        assertFalse(settings.state.value.readNoticesVoiceReply)

        settings.setReadNotices(true)
        settings.setReadNoticesHeadsetOnly(true)
        settings.setReadNoticesAllowedAppsOnly(true)
        settings.setReadNoticesVoiceReply(true)

        val reloaded = VoiceSettings(prefs).state.value
        assertTrue(reloaded.readNotices)
        assertTrue(reloaded.readNoticesHeadsetOnly)
        assertTrue(reloaded.readNoticesAllowedAppsOnly)
        assertTrue(reloaded.readNoticesVoiceReply)
    }
}
