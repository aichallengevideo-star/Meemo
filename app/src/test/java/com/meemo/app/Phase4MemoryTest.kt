package com.meemo.app

import com.meemo.app.data.MemoryCategory
import com.meemo.app.data.MemoryEntry
import com.meemo.app.data.MemoryHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase4MemoryTest {

    @Test
    fun extractMemoryToSave_detectsHindiAndEnglishTriggers() {
        assertEquals("mujhe coffee pasand hai", MemoryHelper.extractMemoryToSave("yaad rakhna mujhe coffee pasand hai."))
        assertEquals("my birthday is 15 August", MemoryHelper.extractMemoryToSave("Remember that my birthday is 15 August!"))
        assertNull(MemoryHelper.extractMemoryToSave("Aaj ka weather kaisa hai?"))
    }

    @Test
    fun formatForSystemPrompt_listsSavedMemoriesCleanly() {
        val list = listOf(
            MemoryEntry(1L, "Likes Hindi conversation", MemoryCategory.PREFERENCE),
            MemoryEntry(2L, "Works on MEEMO Android app", MemoryCategory.GOAL)
        )
        val block = MemoryHelper.formatForSystemPrompt(list)
        assertTrue(block.contains("[PREF] Likes Hindi conversation"))
        assertTrue(block.contains("[GOAL] Works on MEEMO Android app"))
    }
}
