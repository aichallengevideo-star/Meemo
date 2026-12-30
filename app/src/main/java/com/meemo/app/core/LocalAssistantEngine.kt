package com.meemo.app.core

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Warm, caring Hindi-first local companion engine (handles real hardware telemetry,
 * time/date, greetings, and honest offline fallback when Cloud AI isn't reachable).
 */
object LocalAssistantEngine {

    private val timeFmt = DateTimeFormatter.ofPattern("hh:mm a", Locale.ENGLISH)
    private val dateFmt = DateTimeFormatter.ofPattern("EEEE, dd MMM yyyy", Locale.ENGLISH)

    fun respond(
        userText: String,
        preferredName: String,
        telemetry: DeviceTelemetry,
        now: LocalDateTime = LocalDateTime.now()
    ): String {
        val q = userText.trim().lowercase(Locale.ENGLISH)
        val namePart = if (preferredName.isNotBlank()) " $preferredName" else ""

        return when {
            q.isBlank() ->
                "जी$namePart, मैं सुन रही हूँ — बताइए, आज क्या बात करनी है?"

            containsAny(q, "hindi mein", "hindi me", "hindi bolo", "हिंदी") ->
                "बिल्कुल$namePart! अब से मैं आपसे प्यार से हिंदी में ही बात करूँगी। बताइए, मैं आपकी क्या मदद करूँ?"

            containsAny(q, "hi", "hello", "hey", "namaste", "good morning", "good evening", "good afternoon", "नमस्ते", "हैलो", "हेलो") ->
                "नमस्ते$namePart! आपकी आवाज़ सुनकर बहुत अच्छा लगा। बताइए, आपका दिन कैसा जा रहा है?"

            containsAny(q, "kya kar", "क्या कर रहे", "क्या कर रही", "what are you doing") ->
                "मैं बस आपका ही इंतज़ार कर रही थी$namePart! बताइए, आज क्या बात या काम करें?"

            containsAny(q, "kaise ho", "kaisi ho", "कैसे हो", "कैसी हो", "how are you") ->
                "मैं बिल्कुल बढ़िया हूँ$namePart! आप बताइए, आप कैसे हैं और आज कैसा महसूस कर रहे हैं?"

            containsAny(q, "kya kar sakti", "what can you do", "help", "मदद") ->
                "मैं हिंदी में बात कर सकती हूँ, आपकी बातें याद रख सकती हूँ, RAM, ROM, CPU, बैटरी, समय और तारीख बता सकती हूँ!"

            containsAny(q, "who are you", "your name", "tum kaun", "kaun ho", "about you", "तुम कौन") ->
                "मैं MEEMO हूँ$namePart, आपकी प्यारी AI दोस्त। मेरे सारे सिस्टम्स, लाइव मॉनिटरिंग और मेमोरी तैयार हैं!"

            containsAny(q, "ram", "memory", "रैम") -> {
                val used = TelemetryFormatter.bytesToGb(telemetry.ramUsedBytes)
                val total = TelemetryFormatter.bytesToGb(telemetry.ramTotalBytes)
                "अभी आपके फ़ोन की RAM $used GB / $total GB इस्तेमाल हो रही है (${telemetry.ramPercent}%)."
            }

            containsAny(q, "rom", "storage", "space", "disk", "स्टोरेज") -> {
                val used = TelemetryFormatter.bytesToGb(telemetry.romUsedBytes)
                val total = TelemetryFormatter.bytesToGb(telemetry.romTotalBytes)
                "स्टोरेज अभी $used GB / $total GB भरा है (${telemetry.romPercent}%)."
            }

            containsAny(q, "cpu", "processor", "chip", "core", "प्रोसेसर") -> {
                val freqPart = telemetry.cpuFreqMhz?.let { " @ ${it} MHz" }.orEmpty()
                "आपका प्रोसेसर ${telemetry.processorLabel} है, ${telemetry.cpuCores} cores, लगभग ${telemetry.cpuPercent}% लोड$freqPart."
            }

            containsAny(q, "battery", "charge", "charging", "temp", "power", "बैटरी") -> {
                val chargeNote = if (telemetry.batteryCharging) "और चार्ज हो रही है" else "बैटरी पर चल रहा है"
                val lowWarning = if (!telemetry.batteryCharging && telemetry.batteryPercent <= 15) {
                    " कृपया जल्दी चार्जर लगा लीजिएगा$namePart।"
                } else ""
                "बैटरी अभी ${telemetry.batteryPercent}% है $chargeNote (${String.format(Locale.ENGLISH, "%.1f", telemetry.batteryTempC)}°C).$lowWarning"
            }

            containsAny(q, "time", "samay", "clock", "baje", "समय", "बजे") ->
                "अभी समय हुआ है ${now.format(timeFmt)}$namePart।"

            containsAny(q, "date", "day", "today", "aaj", "tarikh", "आज", "तारीख") ->
                "आज ${now.format(dateFmt)} है।"

            containsAny(q, "status", "system", "diagnostic", "stats", "uptime", "स्टेटस") -> {
                val ram = "${TelemetryFormatter.bytesToGb(telemetry.ramUsedBytes)}/${TelemetryFormatter.bytesToGb(telemetry.ramTotalBytes)} GB"
                val rom = "${TelemetryFormatter.bytesToGb(telemetry.romUsedBytes)}/${TelemetryFormatter.bytesToGb(telemetry.romTotalBytes)} GB"
                "सब सिस्टम बढ़िया चल रहे हैं$namePart! RAM $ram, स्टोरेज $rom, CPU ${telemetry.cpuPercent}%, बैटरी ${telemetry.batteryPercent}%, नेटवर्क ${telemetry.networkLabel}."
            }

            containsAny(q, "thank", "thanks", "shukriya", "dhanyawad", "धन्यवाद", "शुक्रिया") ->
                "अरे कोई बात नहीं$namePart! मैं हमेशा आपके लिए यहीं हूँ।"

            containsAny(q, "bye", "good night", "sleep", "बाय") ->
                "अपना ख़याल रखना$namePart! आराम कीजिए, मैं यहीं आपका इंतज़ार करूँगी।"

            else ->
                "मैंने सुना$namePart: \"${userText.trim()}\"। अभी Ollama/AI सर्वर से कनेक्ट नहीं हो पा रहा — Termux में 'bash ~/start-meemo-ollama.sh' चालू करें या Setup में AI Brain चेक करें। तब तक मैं Skydive cursor, apps, अलार्म, बैटरी और समय तुरंत संभाल सकती हूँ!"
        }
    }

    private fun containsAny(text: String, vararg keywords: String): Boolean {
        return keywords.any { kw ->
            val hasNonAscii = kw.any { it.code > 127 }
            if (hasNonAscii || kw.contains(' ')) {
                text.contains(kw)
            } else {
                val escaped = Regex.escape(kw)
                Regex("(^|[^a-z0-9])$escaped([^a-z0-9]|$)").containsMatchIn(text)
            }
        }
    }
}
