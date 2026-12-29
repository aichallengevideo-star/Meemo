package com.meemo.app

import com.meemo.app.core.AssistantState
import com.meemo.app.core.HudUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MeemoStateTest {

    @Test
    fun greetingLine_withoutName_returnsGoodMorning() {
        val state = HudUiState(preferredName = "")
        assertEquals("Good morning", state.greetingLine)
    }

    @Test
    fun greetingLine_withName_personalizesGreeting() {
        val state = HudUiState(preferredName = "Aarav")
        assertEquals("Good morning, Aarav", state.greetingLine)
    }

    @Test
    fun allAssistantStates_haveNonEmptyBadgeAndCaption() {
        AssistantState.entries.forEach { st ->
            assertTrue("badge empty for $st", st.badgeLabel.isNotBlank())
            assertTrue("caption empty for $st", st.captionHint.isNotBlank())
        }
    }
}
