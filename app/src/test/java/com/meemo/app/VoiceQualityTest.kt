package com.meemo.app

import com.meemo.app.core.VoiceProsody
import org.junit.Assert.assertEquals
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
}
