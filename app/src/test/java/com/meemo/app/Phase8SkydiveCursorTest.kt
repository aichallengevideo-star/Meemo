package com.meemo.app

import com.meemo.app.agent.CursorCommand
import com.meemo.app.agent.PlannerStep
import com.meemo.app.agent.ScreenAgentSafety
import com.meemo.app.agent.ScreenCommandParser
import com.meemo.app.agent.ScreenPlannerParser
import com.meemo.app.agent.ScrollDir
import com.meemo.app.agent.UiElement
import com.meemo.app.ai.AiRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase8SkydiveCursorTest {

    private val sampleControls = listOf(
        UiElement(1, "Search", "android.widget.Button", 10, 100, 190, 180, true, false, false, false),
        UiElement(2, "Send message", "android.widget.EditText", 10, 900, 500, 980, true, true, false, false),
        UiElement(3, "Password", "android.widget.EditText", 10, 400, 500, 480, true, true, true, false),
        UiElement(4, "Like", "android.widget.ImageButton", 600, 700, 690, 790, true, false, false, false)
    )

    @Test
    fun cursorParser_handlesNumbersMoveClickScrollNavAndType() {
        assertTrue(ScreenCommandParser.parse("numbers dikhao") is CursorCommand.ShowNumbers)
        assertTrue(ScreenCommandParser.parse("hide numbers") is CursorCommand.HideNumbers)

        val c5 = ScreenCommandParser.parse("5 click karo")
        assertTrue(c5 is CursorCommand.ClickById && c5.id == 5)
        val tap12 = ScreenCommandParser.parse("tap 12")
        assertTrue(tap12 is CursorCommand.ClickById && tap12.id == 12)

        val moveLeft = ScreenCommandParser.parse("cursor left")
        assertTrue(moveLeft is CursorCommand.Move && moveLeft.dxFraction < 0f)
        val moveUp = ScreenCommandParser.parse("cursor upar")
        assertTrue(moveUp is CursorCommand.Move && moveUp.dyFraction < 0f)
        val moveCenter = ScreenCommandParser.parse("cursor center")
        assertTrue(moveCenter is CursorCommand.Move && moveCenter.toCenter)

        assertTrue(ScreenCommandParser.parse("yahan dabao") is CursorCommand.ClickAtCursor)
        assertTrue(ScreenCommandParser.parse("scroll down") == CursorCommand.Scroll(ScrollDir.DOWN))
        assertTrue(ScreenCommandParser.parse("ऊपर स्क्रॉल") == CursorCommand.Scroll(ScrollDir.UP))
        assertTrue(ScreenCommandParser.parse("back") is CursorCommand.NavBack)
        assertTrue(ScreenCommandParser.parse("home screen") is CursorCommand.NavHome)

        val typeCmd = ScreenCommandParser.parse("type Hello Sanjay")
        assertTrue(typeCmd is CursorCommand.TypeText && typeCmd.text == "Hello Sanjay")

        val labelClick = ScreenCommandParser.parse("Search par click karo")
        assertTrue(labelClick is CursorCommand.ClickByLabel && labelClick.query.equals("Search", true))

        assertNull(ScreenCommandParser.parse("What is the capital of India?"))
    }

    @Test
    fun findBestElement_matchesFuzzyAndSkipsPasswordFields() {
        val found = ScreenCommandParser.findBestElement(sampleControls, "like")
        assertNotNull(found)
        assertEquals(4, found?.id)

        val pwd = ScreenCommandParser.findBestElement(sampleControls, "password")
        assertNull("Password fields must NEVER be matched by auto-click!", pwd)
    }

    @Test
    fun safetyGuard_blocksBankingUpiAndPasswordTargets() {
        assertTrue(ScreenAgentSafety.isSensitivePackage("com.google.android.apps.nbu.paisa.user"))
        assertTrue(ScreenAgentSafety.isSensitivePackage("com.phonepe.app"))
        assertTrue(ScreenAgentSafety.isSensitivePackage("net.one97.paytm"))
        assertTrue(ScreenAgentSafety.isSensitivePackage("in.org.npci.upiapp"))
        assertFalse(ScreenAgentSafety.isSensitivePackage("com.google.android.youtube"))
        assertTrue(ScreenAgentSafety.isBlockedTarget("com.example.app", sampleControls[2]))
        assertFalse(ScreenAgentSafety.isBlockedTarget("com.example.app", sampleControls[0]))
    }

    @Test
    fun plannerParser_formatsPromptAndParsesJsonActions() {
        val prompt = ScreenPlannerParser.buildPlannerPrompt("Search for songs", sampleControls, "com.google.android.youtube")
        assertTrue(prompt.contains("[1] btn: \"Search\""))
        assertTrue(prompt.contains("[2] input: \"Send message\""))

        val click = ScreenPlannerParser.parseStep("""{"action":"CLICK","id":4}""")
        assertTrue(click is PlannerStep.ClickId && click.id == 4)

        val type = ScreenPlannerParser.parseStep("""{"action":"TYPE","id":2,"text":"Namaste"}""")
        assertTrue(type is PlannerStep.TypeIntoId && type.id == 2 && type.text == "Namaste")

        val scroll = ScreenPlannerParser.parseStep("""{"action":"SCROLL","dir":"UP"}""")
        assertTrue(scroll is PlannerStep.Scroll && scroll.direction == ScrollDir.UP)

        val done = ScreenPlannerParser.parseStep("""{"action":"DONE","reply":"हो गया!"}""")
        assertTrue(done is PlannerStep.Done && done.reply == "हो गया!")
    }

    @Test
    fun aiRouter_allowsOfflineLocalhostOllamaBypass() {
        assertTrue(AiRouter.isLocalLoopbackUrl("http://127.0.0.1:11434/v1"))
        assertTrue(AiRouter.isLocalLoopbackUrl("http://localhost:3000/v1"))
        assertTrue(AiRouter.isLocalLoopbackUrl("http://10.0.2.2:11434/v1"))
        assertFalse(AiRouter.isLocalLoopbackUrl("https://generativelanguage.googleapis.com/v1beta"))
    }
}
