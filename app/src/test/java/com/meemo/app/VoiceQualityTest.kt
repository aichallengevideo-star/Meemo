package com.meemo.app

import com.meemo.app.core.VoiceMood
import com.meemo.app.core.VoiceProsody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceQualityTest {

    @Test
    fun scoreVoice_ranksHdNeuralFemaleAboveLegacyLocal() {
        val hdIndianFemale = VoiceProsody.scoreVoice(
            name = "en-in-x-ena-network",
            localeTag = "en-IN",
            quality = 500,
            isNetwork = true
        )
        val legacyLocal = VoiceProsody.scoreVoice(
            name = "en-us-x-sfb-local",
            localeTag = "en-US",
            quality = 200,
            isNetwork = false
        )
        assertTrue("Expected HD neural score ($hdIndianFemale) > legacy local ($legacyLocal)", hdIndianFemale > legacyLocal)
    }

    @Test
    fun splitIntoExpressiveChunks_addsNaturalSentencePauses() {
        val chunks = VoiceProsody.splitIntoExpressiveChunks(
            raw = "**Hey Sanjay!** It's lovely to hear you. Ready to build?",
            sentencePauseMs = 170L,
            clausePauseMs = 85L
        )
        assertEquals(3, chunks.size)
        assertEquals("Hey Sanjay!", chunks[0].text)
        assertEquals(170L, chunks[0].pauseAfterMs)
        assertEquals(0L, chunks.last().pauseAfterMs)
    }

    @Test
    fun pcm24kMonoToWav_prependsValidRiffHeader() {
        val fakePcm = ByteArray(4800) { 1 }
        val wav = VoiceProsody.pcm24kMonoToWav(fakePcm, sampleRate = 24_000)
        assertEquals(44 + fakePcm.size, wav.size)
        assertEquals("RIFF", String(wav, 0, 4))
        assertEquals("WAVE", String(wav, 8, 4))
        // Passing an already-wrapped WAV leaves it unchanged
        val untouched = VoiceProsody.pcm24kMonoToWav(wav)
        assertEquals(wav.size, untouched.size)
    }

    @Test
    fun extractGeminiAudioBase64_parsesInlineDataPayload() {
        val sampleJson = """{"candidates":[{"content":{"parts":[{"inlineData":{"mimeType":"audio/L16;codec=pcm;rate=24000","data":"AQIDBA=="}}]}}]}"""
        val extracted = VoiceProsody.extractGeminiAudioBase64(sampleJson)
        assertNotNull(extracted)
        assertEquals("AQIDBA==", extracted)
    }

    @Test
    fun buildGeminiTtsPrompt_returnsCleanTranscriptWithoutMetaInstructions() {
        val prompt = VoiceProsody.buildGeminiTtsPrompt("**Hello Sanjay!**  How are you?", VoiceMood.SOFT_WARM)
        assertEquals("Hello Sanjay! How are you?", prompt)
    }

    @Test
    fun defaultCloudTts_isLedaPrimary() {
        val cfg = com.meemo.app.core.CloudTtsConfig()
        assertEquals(com.meemo.app.core.CloudTtsProvider.GEMINI_TTS, cfg.provider)
        assertEquals("Leda", cfg.voiceId)
    }

    @Test
    fun extractGeminiText_parsesNativeGenerateContentResponse() {
        val resp = """{"candidates":[{"content":{"parts":[{"text":"नमस्ते संजय! आज मौसम बढ़िया है।"}]}}]}"""
        assertEquals("नमस्ते संजय! आज मौसम बढ़िया है।", com.meemo.app.ai.CloudOpenAiCompatProvider.extractGeminiText(resp))
    }

    @Test
    fun scoreVoice_stronglyPrefersFemaleHindiOverMaleHindi() {
        val femaleHi = VoiceProsody.scoreVoice("hi-in-x-hia-local", "hi-IN", 400, false)
        val maleHi = VoiceProsody.scoreVoice("hi-in-x-hib-local", "hi-IN", 400, false)
        assertTrue("Expected female hi-in-x-hia ($femaleHi) > male hi-in-x-hib ($maleHi)", femaleHi > maleHi)
    }

    @Test
    fun extractGeminiAudioBase64_supportsSnakeCaseAndSampleRate() {
        val snakeJson = """{"candidates":[{"content":{"parts":[{"inline_data":{"mime_type":"audio/L16;codec=pcm;rate=16000","data":"YWJjZA=="}}]}}]}"""
        assertEquals("YWJjZA==", VoiceProsody.extractGeminiAudioBase64(snakeJson))
        assertEquals(16_000, VoiceProsody.extractSampleRateFromMime(snakeJson))
        assertEquals(24_000, VoiceProsody.extractSampleRateFromMime("""{"mimeType":"audio/pcm"}"""))
    }

    @Test
    fun sanitizeApiKey_stripsSpacesNewlinesZeroWidthAndQuotes() {
        val messy = "  \"AIzaSy\u200BAbc123\nDef456\t\"  "
        assertEquals("AIzaSyAbc123Def456", com.meemo.app.data.SecureKeyStore.sanitizeApiKey(messy))
    }
}
