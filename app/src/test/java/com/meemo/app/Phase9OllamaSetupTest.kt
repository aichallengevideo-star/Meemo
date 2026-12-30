package com.meemo.app

import com.meemo.app.ai.OllamaHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase9OllamaSetupTest {

    @Test
    fun recommendedModelForRamGb_selectsSafeModelSize() {
        assertEquals("qwen2.5:0.5b", OllamaHelper.recommendedModelForRamGb(4.0).tag)
        assertEquals("qwen2.5:1.5b", OllamaHelper.recommendedModelForRamGb(7.3).tag)
        assertEquals("qwen2.5:3b", OllamaHelper.recommendedModelForRamGb(12.0).tag)
    }

    @Test
    fun parseInstalledModelsJson_extractsAllModelTags() {
        val sample = """{"models":[{"name":"qwen2.5:1.5b","size":986000000},{"name":"qwen2.5:0.5b","size":398000000}]}"""
        val tags = OllamaHelper.parseInstalledModelsJson(sample)
        assertEquals(listOf("qwen2.5:1.5b", "qwen2.5:0.5b"), tags)
    }

    @Test
    fun parsePullProgressLine_calculatesFractionAndSuccess() {
        val (st1, frac1, done1) = OllamaHelper.parsePullProgressLine(
            """{"status":"pulling 1234","total":1000,"completed":250}"""
        )
        assertEquals("pulling 1234", st1)
        assertNotNull(frac1)
        assertEquals(0.25f, frac1!!, 0.001f)
        assertTrue(!done1)

        val (st2, _, done2) = OllamaHelper.parsePullProgressLine("""{"status":"success"}""")
        assertEquals("success", st2)
        assertTrue(done2)
    }

    @Test
    fun buildTermuxSetupCommand_containsModelAndServe() {
        val cmd = OllamaHelper.buildTermuxSetupCommand("qwen2.5:1.5b")
        assertTrue(cmd.contains("ollama"))
        assertTrue(cmd.contains("ollama serve"))
        assertTrue(cmd.contains("ollama pull qwen2.5:1.5b"))
    }
}
