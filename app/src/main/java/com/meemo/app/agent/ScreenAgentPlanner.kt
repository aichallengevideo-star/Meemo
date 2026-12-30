package com.meemo.app.agent

import com.meemo.app.ai.AiConfig
import com.meemo.app.ai.AiResult
import com.meemo.app.ai.AiRouter
import com.meemo.app.core.DeviceTelemetry
import kotlinx.coroutines.delay

/**
 * OpenSky / Skydive-inspired multi-step autonomous screen planner.
 * Runs up to [maxSteps] iterations using:
 *  - Local Ollama (`http://127.0.0.1:11434/v1` — 100% free, zero API key, works offline!)
 *  - OR any user-configured Cloud LLM
 * Safety: Hard-stops on password fields / banking / UPI apps!
 */
object ScreenAgentPlanner {

    suspend fun runGoal(
        goal: String,
        service: MeemoAccessibilityService,
        aiRouter: AiRouter,
        aiConfig: AiConfig,
        preferredName: String,
        telemetry: DeviceTelemetry,
        isNetworkAvailable: Boolean,
        maxSteps: Int = 5,
        onProgress: (String) -> Unit
    ): String {
        val cleanGoal = goal.trim()
        if (cleanGoal.isEmpty()) return "कृपया बताइए कि स्क्रीन पर क्या करना है।"

        if (!aiConfig.isCloudConfigured) {
            return "मल्टी-स्टेप प्लानिंग के लिए Ollama (http://127.0.0.1:11434/v1) या कोई free API key सेट करें। सीधे वॉइस कमांड (जैसे '5 click karo', 'scroll down', 'Search par click karo') बिना किसी key के अभी भी चलते हैं!"
        }

        val effectiveConfig = aiConfig
        for (step in 1..maxSteps) {
            val pkg = service.getCurrentPackage()
            if (ScreenAgentSafety.isSensitivePackage(pkg)) {
                return "सुरक्षा के लिए बैंकिंग/पेमेंट ऐप पर ऑटो-प्लानिंग रोक दी गई है।"
            }
            val elements = service.scanScreenElements(35)
            val prompt = ScreenPlannerParser.buildPlannerPrompt(cleanGoal, elements, pkg)
            onProgress("Skydive Step $step/$maxSteps: सोचना...")

            val result = aiRouter.route(
                userPrompt = prompt,
                history = emptyList(),
                preferredName = preferredName,
                telemetry = telemetry,
                config = effectiveConfig,
                isNetworkAvailable = isNetworkAvailable
            )
            val replyText = when (result) {
                is AiResult.Success -> result.text
                is AiResult.Fallback -> return "प्लानर रुक गया: ${result.reason}"
            }

            when (val parsed = ScreenPlannerParser.parseStep(replyText)) {
                is PlannerStep.ClickId -> {
                    val (ok, msg) = service.executeCommand(CursorCommand.ClickById(parsed.id))
                    onProgress("Step $step: $msg")
                    if (!ok) return msg
                }
                is PlannerStep.TypeIntoId -> {
                    val (ok, msg) = service.executeCommand(CursorCommand.TypeText(parsed.text, parsed.id))
                    onProgress("Step $step: $msg")
                    if (!ok) return msg
                }
                is PlannerStep.Scroll -> {
                    val (_, msg) = service.executeCommand(CursorCommand.Scroll(parsed.direction))
                    onProgress("Step $step: $msg")
                }
                is PlannerStep.Back -> {
                    service.executeCommand(CursorCommand.NavBack)
                    onProgress("Step $step: Back")
                }
                is PlannerStep.Home -> {
                    service.executeCommand(CursorCommand.NavHome)
                    return "होम स्क्रीन पर पहुँच गई हूँ!"
                }
                is PlannerStep.Done -> return parsed.reply.ifBlank { "काम पूरा हो गया!" }
            }
            delay(850L)
        }
        return "$maxSteps स्टेप्स पूरे हो गए — आगे क्या करना है बताइए?"
    }
}
