package com.meemo.app.agent

import java.util.Locale

/**
 * OpenSky / Skydive-inspired pure-Kotlin data models, safety guards, voice command parser,
 * and numbered UI planner protocol. 100% JVM unit-testable with zero Android dependencies.
 */
data class UiElement(
    val id: Int,
    val label: String,
    val className: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val isClickable: Boolean,
    val isEditable: Boolean,
    val isPassword: Boolean,
    val isScrollable: Boolean
) {
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
    val shortType: String
        get() = when {
            isPassword -> "password"
            isEditable -> "input"
            isScrollable && !isClickable -> "scroll"
            className.contains("Switch", true) || className.contains("CheckBox", true) -> "toggle"
            className.contains("Button", true) -> "btn"
            else -> "el"
        }
}

sealed class CursorCommand {
    data class Move(val dxFraction: Float, val dyFraction: Float, val toCenter: Boolean = false) : CursorCommand()
    data object ClickAtCursor : CursorCommand()
    data class ClickById(val id: Int) : CursorCommand()
    data class ClickByLabel(val query: String) : CursorCommand()
    data object ShowNumbers : CursorCommand()
    data object HideNumbers : CursorCommand()
    data object HideCursor : CursorCommand()
    data class Scroll(val direction: ScrollDir) : CursorCommand()
    data class TypeText(val text: String, val targetId: Int? = null) : CursorCommand()
    data object NavBack : CursorCommand()
    data object NavHome : CursorCommand()
    data object NavRecents : CursorCommand()
    data object OpenNotifications : CursorCommand()
    data object OpenAgentSettings : CursorCommand()
}

enum class ScrollDir { DOWN, UP, LEFT, RIGHT }

sealed class PlannerStep {
    data class ClickId(val id: Int) : PlannerStep()
    data class TypeIntoId(val id: Int?, val text: String) : PlannerStep()
    data class Scroll(val direction: ScrollDir) : PlannerStep()
    data object Back : PlannerStep()
    data object Home : PlannerStep()
    data class Done(val reply: String) : PlannerStep()
}

object ScreenAgentSafety {
    private val blockedPackageFragments = listOf(
        "com.google.android.apps.nbu.paisa", // GPay
        "com.phonepe.app",                   // PhonePe
        "net.one97.paytm",                   // Paytm
        "in.org.npci.upiapp",                // BHIM
        "com.sbi.",                          // SBI / YONO
        "com.hdfc",                          // HDFC
        "com.icici",                         // ICICI
        "com.axis.",                         // Axis
        "com.kotak.",                        // Kotak
        "com.snapwork.hdfc",
        "com.csam.icici",
        "com.cred.",                         // CRED
        "com.freecharge.",
        "com.mobikwik.",
        "com.amazon.mShop.android.shopping.payments",
        "com.android.vending.billing",
        "com.google.android.gms.auth",
        "com.lastpass.",
        "com.bitwarden.",
        "com.x8bit.bitwarden",
        "com.onepassword.",
        "keepass"
    )

    fun isSensitivePackage(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        val p = packageName.lowercase(Locale.ENGLISH)
        return blockedPackageFragments.any { p.contains(it) }
    }

    fun isBlockedTarget(packageName: String?, target: UiElement?): Boolean {
        if (isSensitivePackage(packageName)) return true
        if (target?.isPassword == true) return true
        return false
    }
}

/**
 * Parses zero-API-key, instant Hindi / Hinglish / English voice commands for the AI Cursor & Screen Agent.
 */
object ScreenCommandParser {

    fun parse(rawInput: String): CursorCommand? {
        val raw = rawInput.trim()
        if (raw.isEmpty()) return null
        val lower = raw.lowercase(Locale.ENGLISH)

        // 1. Show / Hide Set-of-Mark numbers
        if (matchesAny(lower, "numbers dikhao", "number dikhao", "show numbers", "show labels", "labels dikhao", "screen scan", "scan screen", "नंबर दिखाओ", "लेबल दिखाओ")) {
            return CursorCommand.ShowNumbers
        }
        if (matchesAny(lower, "numbers hatao", "number hatao", "hide numbers", "hide labels", "labels hatao", "नंबर हटाओ", "लेबल हटाओ")) {
            return CursorCommand.HideNumbers
        }
        if (matchesAny(lower, "hide cursor", "cursor hatao", "cursor band", "कर्सर हटाओ", "कर्सर बंद")) {
            return CursorCommand.HideCursor
        }
        if (matchesAny(lower, "enable cursor", "cursor permission", "accessibility settings", "एक्सेसिबिलिटी")) {
            return CursorCommand.OpenAgentSettings
        }

        // 2. Click by Set-of-Mark number ("5 click karo", "tap 5", "number 5 dabao", "5 पर क्लिक करो")
        val numPatterns = listOf(
            Regex("^(?:tap|click|press|select|number|num|no\\.?)\\s*(\\d{1,2})(?:\\s+(?:par|pe|ko|karo|dabao|click|tap|press))*$"),
            Regex("^(\\d{1,2})\\s*(?:par|pe|ko)?\\s*(?:click|tap|dabao|press|kholo|क्लिक|टैप|दबाओ)(?:\\s*(?:karo|kar|करो))?$"),
            Regex("^(?:number|नंबर)\\s*(\\d{1,2})(?:\\s*(?:par|pe|ko|पर)?\\s*(?:click|tap|dabao|क्लिक|दबाओ|करो))*$")
        )
        for (p in numPatterns) {
            p.find(lower)?.groupValues?.get(1)?.toIntOrNull()?.let { id ->
                if (id in 1..99) return CursorCommand.ClickById(id)
            }
        }

        // 3. Cursor directional movement ("cursor left", "cursor upar le jao", "cursor center")
        val hasCursorWord = hasWord(lower, "cursor", "pointer", "mouse", "arrow") ||
            lower.contains("कर्सर") || lower.contains("पॉइंटर") || lower.contains("एरो")
        if (hasCursorWord) {
            if (hasWord(lower, "center", "middle", "beech") || lower.contains("बीच") || lower.contains("सेंटर")) {
                return CursorCommand.Move(0f, 0f, toCenter = true)
            }
            var dx = 0f
            var dy = 0f
            val step = if (hasWord(lower, "zyada", "jyada", "far", "big", "ज्यादा")) 0.30f
            else if (hasWord(lower, "thoda", "slight", "little", "थोड़ा")) 0.08f
            else 0.16f

            if (hasWord(lower, "left", "baayen", "baye") || lower.contains("बाएं") || lower.contains("लेफ्ट")) dx -= step
            if (hasWord(lower, "right", "daayen", "daye") || lower.contains("दाएं") || lower.contains("राइट")) dx += step
            if (hasWord(lower, "up", "upar") || lower.contains("ऊपर") || lower.contains("अप")) dy -= step
            if (hasWord(lower, "down", "neeche", "niche") || lower.contains("नीचे") || lower.contains("डाउन")) dy += step
            if (dx != 0f || dy != 0f) return CursorCommand.Move(dx, dy)
        }

        // 4. Direct click / tap at current cursor position (exact phrase only so "Search par click karo" isn't eaten!)
        val exactClickSet = setOf(
            "click", "tap", "click karo", "tap karo", "yahan click", "yahan click karo",
            "yahan tap", "yahan tap karo", "yahan dabao", "dabao", "click here", "tap here",
            "क्लिक", "क्लिक करो", "टैप", "टैप करो", "दबाओ", "यहां दबाओ", "यहाँ दबाओ", "यहाँ क्लिक करो"
        )
        if (lower in exactClickSet) {
            return CursorCommand.ClickAtCursor
        }

        // 5. Type text into focused / active input field
        val typePatterns = listOf(
            Regex("^(?:type|write|likho|likh)\\s+(.+)$", RegexOption.IGNORE_CASE),
            Regex("^(?:टाइप\\s*करो|लिखो|टाइप)\\s+(.+)$")
        )
        for (p in typePatterns) {
            p.find(raw)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }?.let { txt ->
                return CursorCommand.TypeText(txt)
            }
        }

        // 6. Scroll / Swipe
        if (matchesAny(lower, "scroll down", "swipe down", "neeche scroll", "niche scroll", "scroll neeche", "नीचे स्क्रॉल", "स्क्रॉल डाउन")) {
            return CursorCommand.Scroll(ScrollDir.DOWN)
        }
        if (matchesAny(lower, "scroll up", "swipe up", "upar scroll", "scroll upar", "ऊपर स्क्रॉल", "स्क्रॉल अप")) {
            return CursorCommand.Scroll(ScrollDir.UP)
        }
        if (matchesAny(lower, "scroll left", "swipe left", "left scroll", "बाएं स्क्रॉल")) {
            return CursorCommand.Scroll(ScrollDir.LEFT)
        }
        if (matchesAny(lower, "scroll right", "swipe right", "right scroll", "दाएं स्क्रॉल")) {
            return CursorCommand.Scroll(ScrollDir.RIGHT)
        }

        // 7. System Navigation
        if (matchesAny(lower, "go back", "back", "peeche jao", "piche jao", "wapas jao", "बैक", "पीछे जाओ", "वापस जाओ")) {
            return CursorCommand.NavBack
        }
        if (matchesAny(lower, "go home", "home screen", "home button", "होम स्क्रीन", "होम पर जाओ")) {
            return CursorCommand.NavHome
        }
        if (matchesAny(lower, "recent apps", "recents", "multitasking", "रीसेंट ऐप्स")) {
            return CursorCommand.NavRecents
        }
        if (matchesAny(lower, "open notifications", "show notifications", "notification panel", "नोटिफिकेशन खोलो")) {
            return CursorCommand.OpenNotifications
        }

        // 8. Click by button / label name ("Search par click karo", "click Login", "Like dabao")
        val clickLabelPatterns = listOf(
            Regex("^(?:click|tap|press)\\s+(?:on\\s+)?(.+)$", RegexOption.IGNORE_CASE),
            Regex("^(.+?)\\s+(?:par|pe|ko)\\s*(?:click|tap|press|dabao)(?:\\s*(?:karo|kar))?$", RegexOption.IGNORE_CASE),
            Regex("^(.+?)\\s+(?:click|tap|dabao)(?:\\s*(?:karo|kar))?$", RegexOption.IGNORE_CASE),
            Regex("^(.+?)\\s*(?:पर|को)?\\s*(?:क्लिक|टैप|दबाओ)(?:\\s*करो)?$")
        )
        for (p in clickLabelPatterns) {
            val target = p.find(raw)?.groupValues?.get(1)?.trim()
                ?.removePrefix("the ")
                ?.removePrefix("button ")
                ?.removeSuffix(" button")
                ?.trim()
            if (!target.isNullOrBlank() && target.length in 1..40 &&
                !target.equals("cursor", true) && !target.equals("here", true) && !target.equals("yahan", true)
            ) {
                target.toIntOrNull()?.let { id ->
                    if (id in 1..99) return CursorCommand.ClickById(id)
                }
                return CursorCommand.ClickByLabel(target)
            }
        }

        return null
    }

    /**
     * Fuzzy matches a spoken target label against live scanned UI elements (returns best score match).
     */
    fun findBestElement(elements: List<UiElement>, query: String): UiElement? {
        val q = query.trim().lowercase(Locale.ENGLISH)
        if (q.isEmpty()) return null
        val usable = elements.filter { it.label.isNotBlank() && !it.isPassword }
        return usable.firstOrNull { it.label.trim().equals(q, ignoreCase = true) }
            ?: usable.firstOrNull { it.label.lowercase(Locale.ENGLISH).startsWith(q) }
            ?: usable.filter { it.label.lowercase(Locale.ENGLISH).contains(q) }
                .minByOrNull { it.label.length }
            ?: usable.firstOrNull { el ->
                val words = q.split(Regex("\\s+")).filter { it.length >= 2 }
                words.isNotEmpty() && words.all { el.label.lowercase(Locale.ENGLISH).contains(it) }
            }
    }

    private fun matchesAny(lower: String, vararg phrases: String): Boolean {
        return phrases.any { p -> lower == p || (p.contains(' ') && lower.contains(p)) }
    }

    private fun hasWord(lower: String, vararg words: String): Boolean {
        return words.any { w ->
            val esc = Regex.escape(w)
            Regex("(^|[^a-z0-9])$esc([^a-z0-9]|$)").containsMatchIn(lower)
        }
    }
}

/**
 * Formats compact OpenSky-style numbered UI prompts for Ollama / Cloud LLM planning
 * and parses structured step replies without `org.json`.
 */
object ScreenPlannerParser {

    fun formatElementsList(elements: List<UiElement>, maxItems: Int = 35): String {
        if (elements.isEmpty()) return "(no interactive elements detected)"
        return elements.take(maxItems).joinToString("\n") { el ->
            val safeLabel = el.label.replace("\n", " ").take(42)
            "[${el.id}] ${el.shortType}: \"$safeLabel\""
        }
    }

    fun buildPlannerPrompt(goal: String, elements: List<UiElement>, packageName: String): String {
        return """
            You are an Android screen automation planner. Choose ONE next action to complete the user's goal.
            Reply ONLY with ONE JSON object (no markdown, no explanation):
            - Click element: {"action":"CLICK","id":5}
            - Type into input: {"action":"TYPE","id":3,"text":"hello"}
            - Scroll screen: {"action":"SCROLL","dir":"DOWN"} (DOWN/UP/LEFT/RIGHT)
            - Navigate: {"action":"BACK"} or {"action":"HOME"}
            - Finished / answer: {"action":"DONE","reply":"short Hindi confirmation"}
            Never click or type into passwords or payment fields.
            App: $packageName
            Goal: $goal
            Screen controls:
            ${formatElementsList(elements)}
        """.trimIndent()
    }

    fun parseStep(rawReply: String): PlannerStep {
        val text = rawReply.trim()
        val action = extractField(text, "action")?.uppercase(Locale.ENGLISH) ?: return PlannerStep.Done(text)
        return when (action) {
            "CLICK" -> {
                val id = extractIntField(text, "id")
                if (id != null && id > 0) PlannerStep.ClickId(id) else PlannerStep.Done("Could not find target element.")
            }
            "TYPE" -> {
                val id = extractIntField(text, "id")
                val value = extractField(text, "text").orEmpty()
                if (value.isNotEmpty()) PlannerStep.TypeIntoId(id, value) else PlannerStep.Done("Nothing to type.")
            }
            "SCROLL" -> {
                val dir = when (extractField(text, "dir")?.uppercase(Locale.ENGLISH)) {
                    "UP" -> ScrollDir.UP
                    "LEFT" -> ScrollDir.LEFT
                    "RIGHT" -> ScrollDir.RIGHT
                    else -> ScrollDir.DOWN
                }
                PlannerStep.Scroll(dir)
            }
            "BACK" -> PlannerStep.Back
            "HOME" -> PlannerStep.Home
            else -> PlannerStep.Done(extractField(text, "reply") ?: text)
        }
    }

    private fun extractField(json: String, field: String): String? {
        val m = Regex("\"$field\"\\s*:\\s*\"((?:\\\\.|[^\"])*)\"").find(json) ?: return null
        return m.groupValues[1].replace("\\\"", "\"").replace("\\n", "\n")
    }

    private fun extractIntField(json: String, field: String): Int? {
        return Regex("\"$field\"\\s*:\\s*(\\d+)").find(json)?.groupValues?.get(1)?.toIntOrNull()
    }
}
