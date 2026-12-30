package com.meemo.app.ai

import com.meemo.app.core.DeviceTelemetry
import com.meemo.app.core.TelemetryFormatter
import com.meemo.app.data.SecureKeyStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * Zero-dependency HTTPS OpenAI-compatible chat completions adapter.
 * Connects to Groq, OpenRouter, Gemini OpenAI-compat, or any self-hosted proxy (e.g. freellmapi).
 * Uses a pure-Kotlin JSON encoder/extractor so JVM unit tests run without Robolectric or org.json jars.
 */
class CloudOpenAiCompatProvider : AiProvider {

    override val id: String = "cloud_openai_compat"

    override suspend fun generate(
        userPrompt: String,
        history: List<AiMessage>,
        preferredName: String,
        telemetry: DeviceTelemetry,
        config: AiConfig,
        memoriesBlock: String
    ): AiResult = withContext(Dispatchers.IO) {
        if (config.preset == AiProviderPreset.GEMINI) {
            return@withContext callGeminiNative(userPrompt, history, preferredName, telemetry, config, memoriesBlock)
        }
        val cleanBase = config.baseUrl.trim().trimEnd('/')
        if (cleanBase.isEmpty()) {
            return@withContext AiResult.Fallback(
                text = "",
                sourceBadge = "CLOUD",
                reason = "Cloud endpoint URL is empty."
            )
        }
        val endpoint = if (cleanBase.endsWith("/chat/completions")) {
            cleanBase
        } else {
            "$cleanBase/chat/completions"
        }

        val messages = buildList {
            add(AiMessage("system", buildSystemPrompt(preferredName, telemetry, memoriesBlock)))
            addAll(history.takeLast(8))
            add(AiMessage("user", userPrompt))
        }

        val requestBody = buildRequestJson(
            model = config.model.trim(),
            messages = messages
        )

        var conn: HttpURLConnection? = null
        try {
            val isLocalLoopback = AiRouter.isLocalLoopbackUrl(cleanBase)
            val url = URL(endpoint)
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = if (isLocalLoopback) 5_000 else 12_000
                // Local Ollama cold-start loads ~1GB model into RAM (~11s on MT6878) — allow generous read timeout!
                readTimeout = if (isLocalLoopback) 45_000 else 22_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
                if (config.apiKey.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer ${config.apiKey.trim()}")
                }
            }

            conn.outputStream.use { os ->
                os.write(requestBody.toByteArray(Charsets.UTF_8))
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
            }.orEmpty()

            when (code) {
                in 200..299 -> {
                    val reply = extractAssistantContent(body)
                    if (!reply.isNullOrBlank()) {
                        AiResult.Success(
                            text = reply.trim(),
                            sourceBadge = "CLOUD • ${config.preset.label}"
                        )
                    } else {
                        AiResult.Fallback(
                            text = "",
                            sourceBadge = "CLOUD",
                            reason = "Cloud response format was empty."
                        )
                    }
                }
                401, 403 -> AiResult.Fallback(
                    text = "",
                    sourceBadge = "CLOUD",
                    reason = "API key rejected (HTTP $code). Check Setup → AI Brain."
                )
                429 -> AiResult.Fallback(
                    text = "",
                    sourceBadge = "CLOUD",
                    reason = "Free-tier rate limit reached (HTTP 429). Falling back locally."
                )
                else -> AiResult.Fallback(
                    text = "",
                    sourceBadge = "CLOUD",
                    reason = "Cloud error (HTTP $code). Using local fallback."
                )
            }
        } catch (e: Exception) {
            val isLocalLoopback = AiRouter.isLocalLoopbackUrl(cleanBase)
            val msg = if (isLocalLoopback) {
                "Ollama ($cleanBase) is not running. Start it in Termux: bash ~/start-meemo-ollama.sh"
            } else {
                "Network unreachable (${e.javaClass.simpleName}). Using local fallback."
            }
            AiResult.Fallback(
                text = "",
                sourceBadge = if (isLocalLoopback) "OLLAMA" else "CLOUD",
                reason = msg
            )
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Calls Google's native Gemini REST endpoint (`generateContent` with `x-goog-api-key`) directly,
     * with `thinkingBudget: 0` for Gemini 2.5 models so live replies are sub-second and never clip!
     * Auto-falls back across active Flash models on HTTP 404 / 429 / 5xx / timeout.
     */
    private fun callGeminiNative(
        userPrompt: String,
        history: List<AiMessage>,
        preferredName: String,
        telemetry: DeviceTelemetry,
        config: AiConfig,
        memoriesBlock: String
    ): AiResult {
        val systemText = buildSystemPrompt(preferredName, telemetry, memoriesBlock)
        val primary = config.model.trim().ifEmpty { "gemini-2.5-flash" }
        val candidates = listOf(primary, "gemini-2.5-flash-lite", "gemini-2.5-flash", "gemini-2.0-flash", "gemini-flash-latest").distinct()
        var lastError = "Gemini unavailable"

        val contentsJson = buildList {
            history.takeLast(8).forEach { m ->
                val role = if (m.role == "assistant") "model" else "user"
                add("""{"role":"$role","parts":[{"text":"${escapeJson(m.content)}"}]}""")
            }
            add("""{"role":"user","parts":[{"text":"${escapeJson(userPrompt)}"}]}""")
        }.joinToString(",")

        for (model in candidates) {
            var conn: HttpURLConnection? = null
            try {
                val thinkingPart = if (model.startsWith("gemini-2.5")) {
                    ""","thinkingConfig":{"thinkingBudget":0}"""
                } else ""
                val payload = """{"system_instruction":{"parts":[{"text":"${escapeJson(systemText)}"}]},"contents":[$contentsJson],"generationConfig":{"temperature":0.7,"maxOutputTokens":512$thinkingPart}}"""
                val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
                conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 9_000
                    readTimeout = 14_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("x-goog-api-key", SecureKeyStore.sanitizeApiKey(config.apiKey))
                }
                conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }

                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.let {
                    BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
                }.orEmpty()

                when {
                    code in 200..299 -> {
                        val reply = extractGeminiText(body)
                        if (!reply.isNullOrBlank()) {
                            return AiResult.Success(text = reply.trim(), sourceBadge = "GEMINI • $model")
                        }
                        lastError = "Empty Gemini response"
                    }
                    code == 404 || code == 429 || code in 500..599 -> {
                        lastError = "Gemini $model HTTP $code"
                        continue
                    }
                    code == 400 && body.contains("API_KEY_INVALID", true) -> return AiResult.Fallback(
                        text = "",
                        sourceBadge = "GEMINI",
                        reason = "API key invalid (Google HTTP 400 API_KEY_INVALID). Copy fresh key from AI Studio."
                    )
                    code == 401 || code == 403 -> return AiResult.Fallback(
                        text = "",
                        sourceBadge = "GEMINI",
                        reason = "API key rejected (HTTP $code). Check Setup → AI Brain."
                    )
                    else -> {
                        val detail = extractJsonStringField(body, "message")
                        return AiResult.Fallback(
                            text = "",
                            sourceBadge = "GEMINI",
                            reason = "Gemini error (HTTP $code)${if (!detail.isNullOrBlank()) ": ${detail.take(80)}" else "."}"
                        )
                    }
                }
            } catch (e: Exception) {
                lastError = "Network (${e.javaClass.simpleName})"
                continue
            } finally {
                conn?.disconnect()
            }
        }
        return AiResult.Fallback(text = "", sourceBadge = "GEMINI", reason = lastError)
    }

    companion object {
        fun extractJsonStringField(json: String, fieldName: String): String? {
            val key = "\"$fieldName\""
            var searchPos = 0
            while (searchPos < json.length) {
                val keyIdx = json.indexOf(key, searchPos)
                if (keyIdx < 0) return null
                var i = keyIdx + key.length
                while (i < json.length && (json[i] == ' ' || json[i] == '\n' || json[i] == '\r' || json[i] == '\t')) i++
                if (i >= json.length || json[i] != ':') {
                    searchPos = keyIdx + key.length
                    continue
                }
                i++
                while (i < json.length && (json[i] == ' ' || json[i] == '\n' || json[i] == '\r' || json[i] == '\t')) i++
                if (i >= json.length || json[i] != '"') {
                    searchPos = keyIdx + key.length
                    continue
                }
                return readJsonStringLiteral(json, i + 1)
            }
            return null
        }

        private fun readJsonStringLiteral(json: String, startAfterQuote: Int): String? {
            var i = startAfterQuote
            val out = StringBuilder()
            while (i < json.length) {
                val c = json[i]
                if (c == '\\' && i + 1 < json.length) {
                    when (val next = json[i + 1]) {
                        '"' -> { out.append('"'); i += 2 }
                        '\\' -> { out.append('\\'); i += 2 }
                        'n' -> { out.append('\n'); i += 2 }
                        'r' -> { out.append('\r'); i += 2 }
                        't' -> { out.append('\t'); i += 2 }
                        '/' -> { out.append('/'); i += 2 }
                        'u' -> {
                            if (i + 5 < json.length) {
                                json.substring(i + 2, i + 6).toIntOrNull(16)?.let { out.append(it.toChar()) }
                                i += 6
                            } else i += 2
                        }
                        else -> { out.append(next); i += 2 }
                    }
                } else if (c == '"') {
                    return out.toString()
                } else {
                    out.append(c)
                    i++
                }
            }
            return null
        }

        /**
         * Extracts the actual reply text from Gemini `generateContent` JSON, skipping any
         * `"thought": true` reasoning parts emitted by Gemini 2.5 thinking models.
         */
        fun extractGeminiText(json: String): String? {
            val candIdx = json.indexOf("\"candidates\"")
            val partsIdx = json.indexOf("\"parts\"", if (candIdx >= 0) candIdx else 0)
            if (partsIdx < 0) return extractJsonStringField(json, "text")

            val openBracket = json.indexOf('[', partsIdx)
            if (openBracket < 0) return extractJsonStringField(json, "text")

            // Walk top-level objects inside parts[] safely
            var i = openBracket + 1
            var firstNonThought: String? = null
            var fallbackAny: String? = null
            while (i < json.length) {
                val objStart = json.indexOf('{', i)
                val arrEnd = json.indexOf(']', i)
                if (arrEnd in 0 until objStart || objStart < 0) break

                var depth = 0
                var inStr = false
                var j = objStart
                while (j < json.length) {
                    val ch = json[j]
                    if (ch == '\\' && inStr) { j += 2; continue }
                    if (ch == '"') inStr = !inStr
                    if (!inStr) {
                        if (ch == '{') depth++
                        else if (ch == '}') {
                            depth--
                            if (depth == 0) break
                        }
                    }
                    j++
                }
                if (j >= json.length) break
                val partObj = json.substring(objStart, j + 1)
                val isThought = Regex("\"thought\"\\s*:\\s*true").containsMatchIn(partObj)
                val textVal = extractJsonStringField(partObj, "text")
                if (!textVal.isNullOrBlank()) {
                    if (fallbackAny == null) fallbackAny = textVal
                    if (!isThought) {
                        firstNonThought = textVal
                        break
                    }
                }
                i = j + 1
            }
            return firstNonThought ?: fallbackAny
        }
        fun buildSystemPrompt(
            preferredName: String,
            telemetry: DeviceTelemetry,
            memoriesBlock: String = ""
        ): String {
            val nameLine = if (preferredName.isNotBlank()) {
                "The user's preferred name is $preferredName. Address them warmly and affectionately by name (or respectful 'जी')."
            } else {
                "Be warm, welcoming, and caring."
            }
            val ram = "${TelemetryFormatter.bytesToGb(telemetry.ramUsedBytes)}/${TelemetryFormatter.bytesToGb(telemetry.ramTotalBytes)} GB (${telemetry.ramPercent}%)"
            val rom = "${TelemetryFormatter.bytesToGb(telemetry.romUsedBytes)}/${TelemetryFormatter.bytesToGb(telemetry.romTotalBytes)} GB (${telemetry.romPercent}%)"
            return """
                You are MEEMO, a brilliant, cute, caring, Jarvis-like female personal AI assistant on Android.
                Personality: soft, warm, sweet, smart, quick, conversational like Gemini Live/ChatGPT Voice, concise (1–3 sentences ideal for live voice replies).
                $nameLine
                LANGUAGE RULE: Reply naturally in sweet conversational Hindi (Devanagari script) or easy Hinglish unless the user explicitly asks for English!
                TASK ACTIONS: When the user clearly asks to perform a phone task, append ONE action tag at the very end of your short friendly confirmation:
                - Open app: [[ACTION:OPEN_APP|YouTube]] (or WhatsApp, Instagram, Camera, Chrome, Maps, Spotify, Calculator, Gallery, Gmail, Telegram, Play Store, Clock, Messages, Files)
                - YouTube search/play: [[ACTION:YOUTUBE|query]]
                - Google search: [[ACTION:SEARCH|query]]
                - Maps search: [[ACTION:MAPS|place]]
                - Torch: [[ACTION:TORCH|ON]] or [[ACTION:TORCH|OFF]]
                - Alarm: [[ACTION:ALARM|07:00]] (24h HH:mm)
                - Timer: [[ACTION:TIMER|300]] (seconds)
                - Volume: [[ACTION:VOLUME|UP]] or DOWN or MUTE or MAX or 0..100
                - Settings: [[ACTION:SETTINGS|wifi]] (or bluetooth, display, battery, sound, main)
                - Dial number: [[ACTION:DIAL|+91...]]
                Only emit an action tag when the user explicitly wants you to perform that task. Never explain the tag syntax.
                Current real device telemetry: RAM $ram, ROM $rom, CPU ${telemetry.cpuPercent}% (${telemetry.processorLabel}), Battery ${telemetry.batteryPercent}%${if (telemetry.batteryCharging) " charging" else ""}, Net ${telemetry.networkLabel}.$memoriesBlock
            """.trimIndent()
        }

        fun escapeJson(value: String): String {
            val sb = StringBuilder(value.length + 16)
            for (ch in value) {
                when (ch) {
                    '\\' -> sb.append("\\\\")
                    '"' -> sb.append("\\\"")
                    '\n' -> sb.append("\\n")
                    '\r' -> sb.append("\\r")
                    '\t' -> sb.append("\\t")
                    else -> if (ch.code < 0x20) {
                        sb.append(String.format("\\u%04x", ch.code))
                    } else {
                        sb.append(ch)
                    }
                }
            }
            return sb.toString()
        }

        fun buildRequestJson(model: String, messages: List<AiMessage>): String {
            val msgsJson = messages.joinToString(",") { m ->
                """{"role":"${escapeJson(m.role)}","content":"${escapeJson(m.content)}"}"""
            }
            return """{"model":"${escapeJson(model)}","messages":[$msgsJson],"temperature":0.7,"max_tokens":260}"""
        }

        /**
         * Minimal safe JSON string extractor for OpenAI-compatible `choices[0].message.content`.
         */
        fun extractAssistantContent(json: String): String? {
            val marker = "\"message\""
            val msgIdx = json.indexOf(marker)
            val searchFrom = if (msgIdx >= 0) msgIdx else 0
            val contentKey = "\"content\""
            val keyIdx = json.indexOf(contentKey, searchFrom)
            if (keyIdx < 0) return null
            var i = keyIdx + contentKey.length
            while (i < json.length && (json[i] == ' ' || json[i] == '\n' || json[i] == '\r' || json[i] == '\t' || json[i] == ':')) {
                i++
            }
            if (i >= json.length || json[i] != '"') return null
            i++ // skip opening quote
            val out = StringBuilder()
            while (i < json.length) {
                val c = json[i]
                if (c == '\\' && i + 1 < json.length) {
                    val next = json[i + 1]
                    when (next) {
                        '"' -> { out.append('"'); i += 2 }
                        '\\' -> { out.append('\\'); i += 2 }
                        'n' -> { out.append('\n'); i += 2 }
                        'r' -> { out.append('\r'); i += 2 }
                        't' -> { out.append('\t'); i += 2 }
                        '/' -> { out.append('/'); i += 2 }
                        'u' -> {
                            if (i + 5 < json.length) {
                                val hex = json.substring(i + 2, i + 6)
                                hex.toIntOrNull(16)?.let { out.append(it.toChar()) }
                                i += 6
                            } else {
                                i += 2
                            }
                        }
                        else -> { out.append(next); i += 2 }
                    }
                } else if (c == '"') {
                    return out.toString()
                } else {
                    out.append(c)
                    i++
                }
            }
            return null
        }
    }
}
