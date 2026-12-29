package com.meemo.app.core

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Honest Phase 2 local responder before Phase 3 connects the hybrid Cloud/Local AI Router.
 * Answers greetings, time/date, and live hardware telemetry questions (RAM, ROM, CPU, battery)
 * in MEEMO's warm, empathetic female persona — never fakes cloud AI knowledge.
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
        val namePart = if (preferredName.isNotBlank()) ", $preferredName" else ""

        return when {
            q.isBlank() ->
                "I'm listening$namePart. Say or type anything and I'll do my best to help."

            containsAny(q, "hi", "hello", "hey", "namaste", "good morning", "good evening", "good afternoon") ->
                "Hello$namePart! It's so good to hear from you. How are you feeling today?"

            containsAny(q, "who are you", "your name", "tum kaun", "kaun ho", "about you") ->
                "I'm MEEMO, your personal AI companion. Right now my Phase 2 voice and local diagnostics are live, and my full AI brain arrives in Phase 3."

            containsAny(q, "ram", "memory") -> {
                val used = TelemetryFormatter.bytesToGb(telemetry.ramUsedBytes)
                val total = TelemetryFormatter.bytesToGb(telemetry.ramTotalBytes)
                "Right now your device is using $used GB out of $total GB RAM (${telemetry.ramPercent}%)."
            }

            containsAny(q, "rom", "storage", "space", "disk") -> {
                val used = TelemetryFormatter.bytesToGb(telemetry.romUsedBytes)
                val total = TelemetryFormatter.bytesToGb(telemetry.romTotalBytes)
                "Storage is at $used GB used out of $total GB (${telemetry.romPercent}%)."
            }

            containsAny(q, "cpu", "processor", "chip", "core") -> {
                val freqPart = telemetry.cpuFreqMhz?.let { " at ${it} MHz" }.orEmpty()
                "Your processor is ${telemetry.processorLabel} with ${telemetry.cpuCores} cores, running around ${telemetry.cpuPercent}% (${telemetry.cpuSourceLabel})$freqPart."
            }

            containsAny(q, "battery", "charge", "charging", "temp", "power") -> {
                val chargeNote = if (telemetry.batteryCharging) "and charging" else "on battery power"
                val lowWarning = if (!telemetry.batteryCharging && telemetry.batteryPercent <= 15) {
                    " You might want to plug in your charger soon$namePart."
                } else ""
                "Battery is at ${telemetry.batteryPercent}% $chargeNote (${String.format(Locale.ENGLISH, "%.1f", telemetry.batteryTempC)}°C).$lowWarning"
            }

            containsAny(q, "time", "samay", "clock", "baje") ->
                "It's ${now.format(timeFmt)} right now$namePart."

            containsAny(q, "date", "day", "today", "aaj", "tarikh") ->
                "Today is ${now.format(dateFmt)}."

            containsAny(q, "status", "system", "diagnostic", "stats", "uptime") -> {
                val ram = "${TelemetryFormatter.bytesToGb(telemetry.ramUsedBytes)}/${TelemetryFormatter.bytesToGb(telemetry.ramTotalBytes)} GB"
                val rom = "${TelemetryFormatter.bytesToGb(telemetry.romUsedBytes)}/${TelemetryFormatter.bytesToGb(telemetry.romTotalBytes)} GB"
                "All local systems look steady$namePart. RAM $ram, storage $rom, CPU ${telemetry.cpuPercent}%, battery ${telemetry.batteryPercent}%, network ${telemetry.networkLabel}, uptime ${TelemetryFormatter.formatUptime(telemetry.uptimeMs)}."
            }

            containsAny(q, "thank", "thanks", "shukriya", "dhanyawad") ->
                "Always happy to help$namePart! I'm right here whenever you need me."

            containsAny(q, "bye", "good night", "sleep") ->
                "Take care$namePart. Rest well — I'll be waiting right here when you return."

            else ->
                "I heard you$namePart: \"${userText.trim()}\". Right now I'm running in local Phase 2 mode, so I can check your RAM, ROM, CPU, battery, time, and date. Full AI conversations unlock in Phase 3!"
        }
    }

    private fun containsAny(text: String, vararg keywords: String): Boolean {
        return keywords.any { kw -> text.contains(kw) }
    }
}
