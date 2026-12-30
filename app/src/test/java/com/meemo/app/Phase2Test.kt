package com.meemo.app

import com.meemo.app.core.DeviceTelemetry
import com.meemo.app.core.LocalAssistantEngine
import com.meemo.app.core.TelemetryFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase2Test {

    @Test
    fun bytesToGb_formatsCleanly() {
        val fourGb = 4L * 1024L * 1024L * 1024L
        assertEquals("4.0", TelemetryFormatter.bytesToGb(fourGb))
    }

    @Test
    fun formatUptime_handlesHoursAndDays() {
        assertEquals("2h 15m", TelemetryFormatter.formatUptime((2 * 60 + 15) * 60_000L))
        assertEquals("1d 3h", TelemetryFormatter.formatUptime((27 * 60) * 60_000L))
    }

    @Test
    fun localEngine_reportsRealRamAndBattery() {
        val sample = DeviceTelemetry(
            ramUsedBytes = 4L * 1024L * 1024L * 1024L,
            ramTotalBytes = 8L * 1024L * 1024L * 1024L,
            romUsedBytes = 70L * 1024L * 1024L * 1024L,
            romTotalBytes = 128L * 1024L * 1024L * 1024L,
            cpuPercent = 24,
            cpuCores = 8,
            processorLabel = "MT6855",
            batteryPercent = 12,
            batteryCharging = false,
            batteryTempC = 36.2f
        )

        val ramReply = LocalAssistantEngine.respond("RAM kitna used hai?", "Sanjay", sample)
        assertTrue(ramReply.contains("4.0 GB"))
        assertTrue(ramReply.contains("8.0 GB"))

        val batReply = LocalAssistantEngine.respond("battery status", "Sanjay", sample)
        assertTrue(batReply.contains("12%"))
        assertTrue(batReply.contains("चार्जर") || batReply.contains("charger"))
    }
}
