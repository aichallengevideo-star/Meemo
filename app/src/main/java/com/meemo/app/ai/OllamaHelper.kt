package com.meemo.app.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

data class OllamaStatus(
    val isRunning: Boolean,
    val installedModels: List<String> = emptyList(),
    val errorMessage: String? = null
)

data class OllamaModelOption(
    val tag: String,
    val label: String,
    val sizeLabel: String,
    val hint: String
)

/**
 * Pure-Kotlin helper + live HTTP client for local Ollama (`http://127.0.0.1:11434`).
 * - Detects running Ollama server & installed models via `/api/tags`.
 * - Streams real model download progress via `/api/pull`.
 * - Picks the safest recommended model for the user's real device RAM!
 */
object OllamaHelper {

    const val DEFAULT_BASE_URL = "http://127.0.0.1:11434"
    const val DEFAULT_OPENAI_URL = "http://127.0.0.1:11434/v1"

    val curatedModels = listOf(
        OllamaModelOption(
            tag = "qwen2.5:0.5b",
            label = "Qwen 2.5 • 0.5B",
            sizeLabel = "~398 MB",
            hint = "Ultra-fast & light (best for 4–6 GB RAM)."
        ),
        OllamaModelOption(
            tag = "qwen2.5:1.5b",
            label = "Qwen 2.5 • 1.5B",
            sizeLabel = "~986 MB",
            hint = "Best Hindi/Hinglish & Skydive planning (7–8 GB RAM)."
        ),
        OllamaModelOption(
            tag = "llama3.2:1b",
            label = "Llama 3.2 • 1B",
            sizeLabel = "~1.3 GB",
            hint = "Strong English replies (7–8 GB RAM)."
        ),
        OllamaModelOption(
            tag = "qwen2.5:3b",
            label = "Qwen 2.5 • 3B",
            sizeLabel = "~1.9 GB",
            hint = "Smartest local Hindi (10–12+ GB RAM)."
        )
    )

    fun recommendedModelForRamGb(totalRamGb: Double): OllamaModelOption {
        return when {
            totalRamGb < 5.5 -> curatedModels[0] // qwen2.5:0.5b
            totalRamGb < 9.5 -> curatedModels[1] // qwen2.5:1.5b
            else -> curatedModels[3]             // qwen2.5:3b
        }
    }

    fun buildTermuxSetupCommand(modelTag: String): String {
        return "apt-get update && apt-get install -y ollama && (ollama serve &) && sleep 3 && ollama pull $modelTag"
    }

    fun parseInstalledModelsJson(json: String): List<String> {
        val out = mutableListOf<String>()
        val pattern = Regex("\"name\"\\s*:\\s*\"([^\"]+)\"")
        for (m in pattern.findAll(json)) {
            val tag = m.groupValues[1].trim()
            if (tag.isNotEmpty() && tag !in out) out.add(tag)
        }
        return out
    }

    fun parsePullProgressLine(line: String): Triple<String, Float?, Boolean> {
        val status = Regex("\"status\"\\s*:\\s*\"([^\"]+)\"").find(line)?.groupValues?.get(1).orEmpty()
        val completed = Regex("\"completed\"\\s*:\\s*(\\d+)").find(line)?.groupValues?.get(1)?.toDoubleOrNull()
        val total = Regex("\"total\"\\s*:\\s*(\\d+)").find(line)?.groupValues?.get(1)?.toDoubleOrNull()
        val frac = if (completed != null && total != null && total > 0.0) {
            (completed / total).toFloat().coerceIn(0f, 1f)
        } else null
        val done = status.equals("success", ignoreCase = true)
        return Triple(status.ifBlank { "Working..." }, frac, done)
    }

    suspend fun checkStatus(baseUrl: String = DEFAULT_BASE_URL): OllamaStatus = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val root = baseUrl.trim().trimEnd('/').removeSuffix("/v1")
            conn = (URL("$root/api/tags").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 2_200
                readTimeout = 2_500
            }
            val code = conn.responseCode
            if (code in 200..299) {
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                OllamaStatus(isRunning = true, installedModels = parseInstalledModelsJson(body))
            } else {
                OllamaStatus(isRunning = false, errorMessage = "Ollama HTTP $code")
            }
        } catch (e: Exception) {
            OllamaStatus(isRunning = false, errorMessage = e.javaClass.simpleName)
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun pullModel(
        modelTag: String,
        baseUrl: String = DEFAULT_BASE_URL,
        onProgress: (status: String, fraction: Float?) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val root = baseUrl.trim().trimEnd('/').removeSuffix("/v1")
            val payload = """{"name":"${CloudOpenAiCompatProvider.escapeJson(modelTag)}","stream":true}"""
            conn = (URL("$root/api/pull").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 6_000
                readTimeout = 120_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code !in 200..299) {
                val errBody = conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                return@withContext Result.failure(RuntimeException("Pull HTTP $code: ${errBody.take(80)}"))
            }
            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                var lastStatus = "Downloading..."
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) continue
                    if (line.contains("\"error\"")) {
                        val err = CloudOpenAiCompatProvider.extractJsonStringField(line, "error") ?: line.take(80)
                        return@withContext Result.failure(RuntimeException(err))
                    }
                    val (status, frac, done) = parsePullProgressLine(line)
                    lastStatus = status
                    onProgress(status, frac)
                    if (done) return@withContext Result.success(modelTag)
                }
                Result.success(if (lastStatus.isNotBlank()) modelTag else modelTag)
            }
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }
}
