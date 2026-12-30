package com.meemo.app.ai

import com.meemo.app.core.DeviceTelemetry
import com.meemo.app.core.TelemetryFormatter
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
            val url = URL(endpoint)
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12_000
                readTimeout = 22_000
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
            AiResult.Fallback(
                text = "",
                sourceBadge = "CLOUD",
                reason = "Network unreachable (${e.javaClass.simpleName}). Using local fallback."
            )
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Calls Google's native Gemini REST endpoint (`generateContent` with `x-goog-api-key`) directly,
     * bypassing fragile OpenAI-compat URL mismatches that caused HTTP 404.
     * Auto-falls back across active Flash models on HTTP 404.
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
        val candidates = listOf(primary, "gemini-2.5-flash", "gemini-2.0-flash", "gemini-flash-latest").distinct()
        var lastError = "Gemini unavailable"

        val contentsJson = buildList {
            history.takeLast(6).forEach { m ->
                val role = if (m.role == "assistant") "model" else "user"
                add("""{"role":"$role","parts":[{"text":"${escapeJson(m.content)}"}]}""")
            }
            add("""{"role":"user","parts":[{"text":"${escapeJson(userPrompt)}"}]}""")
        }.joinToString(",")

        val payload = """{"system_instruction":{"parts":[{"text":"${escapeJson(systemText)}"}]},"contents":[$contentsJson],"generationConfig":{"temperature":0.7,"maxOutputTokens":260}}"""

        for (model in candidates) {
            var conn: HttpURLConnection? = null
            try {
                val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
                conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 12_000
                    readTimeout = 22_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("x-goog-api-key", config.apiKey.trim())
                }
                conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }

                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.let {
                    BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
                }.orEmpty()

                when (code) {
                    in 200..299 -> {
                        val reply = extractGeminiText(body)
                        if (!reply.isNullOrBlank()) {
                            return AiResult.Success(text = reply.trim(), sourceBadge = "GEMINI • $model")
                        }
                        lastError = "Empty Gemini response"
                    }
                    404 -> {
                        lastError = "Gemini model $model HTTP 404"
                        continue
                    }
                    401, 403 -> return AiResult.Fallback(
                        text = "",
                        sourceBadge = "GEMINI",
                        reason = "API key rejected (HTTP $code). Check Setup → AI Brain."
                    )
                    429 -> return AiResult.Fallback(
                        text = "",
                        sourceBadge = "GEMINI",
                        reason = "Gemini free-tier quota reached (HTTP 429)."
                    )
                    else -> return AiResult.Fallback(
                        text = "",
                        sourceBadge = "GEMINI",
                        reason = "Gemini error (HTTP $code)."
                    )
                }
            } catch (e: Exception) {
                return AiResult.Fallback(
                    text = "",
                    sourceBadge = "GEMINI",
                    reason = "Network unreachable (${e.javaClass.simpleName})."
                )
            } finally {
                conn?.disconnect()
            }
        }
        return AiResult.Fallback(text = "", sourceBadge = "GEMINI", reason = lastError)
    }

    companion object {
        fun extractGeminiText(json: String): String? {
            val candIdx = json.indexOf("\"candidates\"")
            val searchFrom = if (candIdx >= 0) candIdx else 0
            val textKey = "\"text\""
            val keyIdx = json.indexOf(textKey, searchFrom)
            if (keyIdx < 0) return null
            var i = keyIdx + textKey.length
            while (i < json.length && (json[i] == ' ' || json[i] == '\n' || json[i] == '\r' || json[i] == '\t' || json[i] == ':')) {
                i++
            }
            if (i >= json.length || json[i] != '"') return null
            i++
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
                You are MEEMO, a cute, caring, lively, female-presenting personal AI companion on Android.
                Personality: soft, warm, sweet, energetic, emotionally expressive, concise (1–3 sentences ideal for voice), never manipulative.
                $nameLine
                LANGUAGE RULE: Always reply naturally in warm, sweet **Hindi** (Devanagari script or easy conversational Hinglish) unless the user explicitly asks you to reply in English!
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
