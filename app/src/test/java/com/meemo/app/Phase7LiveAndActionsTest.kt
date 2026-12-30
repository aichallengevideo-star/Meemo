package com.meemo.app

import com.meemo.app.ai.AiRouter
import com.meemo.app.ai.CloudOpenAiCompatProvider
import com.meemo.app.core.DeviceAction
import com.meemo.app.core.DeviceActionParser
import com.meemo.app.core.DeviceTelemetry
import com.meemo.app.core.LocalAssistantEngine
import com.meemo.app.core.VoiceProsody
import com.meemo.app.core.VolumeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase7LiveAndActionsTest {

    private val sampleTelemetry = DeviceTelemetry(
        ramUsedBytes = 4L * 1024L * 1024L * 1024L,
        ramTotalBytes = 8L * 1024L * 1024L * 1024L,
        romUsedBytes = 70L * 1024L * 1024L * 1024L,
        romTotalBytes = 105L * 1024L * 1024L * 1024L,
        cpuPercent = 20,
        cpuCores = 8,
        processorLabel = "MT6878",
        batteryPercent = 72,
        batteryCharging = false
    )

    @Test
    fun wordBoundary_preventsFalseLocalHijacks() {
        assertFalse(AiRouter.isInstantLocalQuery("Write a Python program"))
        assertFalse(AiRouter.isInstantLocalQuery("Where are you from?"))
        assertFalse(AiRouter.isInstantLocalQuery("Make a temporary plan"))
        assertTrue(AiRouter.isInstantLocalQuery("RAM kitna used hai?"))
        assertTrue(AiRouter.isInstantLocalQuery("battery status"))
        assertTrue(AiRouter.isInstantLocalQuery("कितना समय हुआ"))

        // "What is this?" contains "hi" inside "this" — must NOT trigger greeting reply!
        val reply = LocalAssistantEngine.respond("What is this?", "Sanjay", sampleTelemetry)
        assertFalse(reply.contains("आपकी आवाज़ सुनकर बहुत अच्छा लगा"))
    }

    @Test
    fun extractGeminiText_skipsThoughtParts() {
        val json = """{"candidates":[{"content":{"parts":[{"thought":true,"text":"internal reasoning..."},{"text":"हाँ संजय जी, मैं तैयार हूँ!"}]}}]}"""
        assertEquals("हाँ संजय जी, मैं तैयार हूँ!", CloudOpenAiCompatProvider.extractGeminiText(json))
    }

    @Test
    fun extractJsonStringField_parsesGroqWhisperText() {
        val json = """{"text":"यूट्यूब पर अरिजीत सिंह का गाना चलाओ"}"""
        assertEquals("यूट्यूब पर अरिजीत सिंह का गाना चलाओ", CloudOpenAiCompatProvider.extractJsonStringField(json, "text"))
    }

    @Test
    fun deviceActionParser_handlesHindiHinglishAndEnglishTasks() {
        val yt = DeviceActionParser.parseDirectCommand("YouTube kholo")
        assertTrue(yt is DeviceAction.OpenApp && yt.appName == "YouTube")

        val cam = DeviceActionParser.parseDirectCommand("कैमरा खोलो")
        assertTrue(cam is DeviceAction.OpenCamera)

        val torchOn = DeviceActionParser.parseDirectCommand("torch on karo")
        assertTrue(torchOn is DeviceAction.Flashlight && torchOn.turnOn)

        val torchOff = DeviceActionParser.parseDirectCommand("टॉर्च बंद करो")
        assertTrue(torchOff is DeviceAction.Flashlight && !torchOff.turnOn)

        val vol = DeviceActionParser.parseDirectCommand("volume 60% karo")
        assertTrue(vol is DeviceAction.VolumeAdjust && vol.mode == VolumeMode.SET_PERCENT && vol.percent == 60)

        val alarm = DeviceActionParser.parseDirectCommand("7:30 pm ka alarm laga do")
        assertTrue(alarm is DeviceAction.SetAlarm && alarm.hour == 19 && alarm.minute == 30)

        val timer = DeviceActionParser.parseDirectCommand("5 minute ka timer lagao")
        assertTrue(timer is DeviceAction.SetTimer && timer.seconds == 300)

        val ytSearch = DeviceActionParser.parseDirectCommand("YouTube par Arijit Singh chalao")
        assertTrue(ytSearch is DeviceAction.YouTubeSearch && ytSearch.query.contains("Arijit Singh"))

        val dial = DeviceActionParser.parseDirectCommand("call 9876543210")
        assertTrue(dial is DeviceAction.DialNumber && dial.digits == "9876543210")

        val none = DeviceActionParser.parseDirectCommand("Tell me a joke about space")
        assertNull(none)
    }

    @Test
    fun extractAiActionTag_stripsTagAndParsesAction() {
        val (clean, action) = DeviceActionParser.extractAiActionTag(
            "जी संजय, YouTube खोल रही हूँ! [[ACTION:OPEN_APP|YouTube]]"
        )
        assertEquals("जी संजय, YouTube खोल रही हूँ!", clean)
        assertNotNull(action)
        assertTrue(action is DeviceAction.OpenApp && action.appName == "YouTube")
    }

    @Test
    fun sanitizeForSpeech_removesActionTagsMarkdownAndUrls() {
        val cleaned = VoiceProsody.sanitizeForSpeech(
            "**नमस्ते Sanjay!** Check https://example.com [[ACTION:TORCH|ON]]"
        )
        assertEquals("नमस्ते Sanjay! Check", cleaned)
    }
}
