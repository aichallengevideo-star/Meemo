package com.meemo.app.core

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.os.SystemClock
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Real Android device telemetry snapshot displayed in MEEMO's sci-fi left diagnostics rail.
 * All metrics come directly from Android system APIs — never fake placeholder numbers.
 */
data class DeviceTelemetry(
    val ramUsedBytes: Long = 0L,
    val ramTotalBytes: Long = 0L,
    val romUsedBytes: Long = 0L,
    val romTotalBytes: Long = 0L,
    val cpuPercent: Int = 0,
    val cpuCores: Int = Runtime.getRuntime().availableProcessors(),
    val cpuFreqMhz: Int? = null,
    val cpuSourceLabel: String = "APP",
    val processorLabel: String = Build.HARDWARE.uppercase(Locale.ENGLISH),
    val batteryPercent: Int = 0,
    val batteryCharging: Boolean = false,
    val batteryTempC: Float = 0f,
    val networkLabel: String = "OFFLINE",
    val uptimeMs: Long = 0L,
    val ramHistory: List<Float> = emptyList(),
    val cpuHistory: List<Float> = emptyList()
) {
    val ramFraction: Float
        get() = if (ramTotalBytes > 0L) (ramUsedBytes.toFloat() / ramTotalBytes.toFloat()).coerceIn(0f, 1f) else 0f

    val romFraction: Float
        get() = if (romTotalBytes > 0L) (romUsedBytes.toFloat() / romTotalBytes.toFloat()).coerceIn(0f, 1f) else 0f

    val ramPercent: Int get() = (ramFraction * 100f).roundToInt()
    val romPercent: Int get() = (romFraction * 100f).roundToInt()
}

object TelemetryFormatter {
    private const val GB = 1024.0 * 1024.0 * 1024.0

    fun bytesToGb(bytes: Long): String {
        val gb = (bytes.coerceAtLeast(0L) / GB)
        return String.format(Locale.ENGLISH, "%.1f", gb)
    }

    fun formatUptime(uptimeMs: Long): String {
        val totalMinutes = (uptimeMs.coerceAtLeast(0L) / 60_000L)
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return if (hours >= 24L) {
            val days = hours / 24L
            val remHours = hours % 24L
            "${days}d ${remHours}h"
        } else {
            "${hours}h ${minutes}m"
        }
    }

    fun shortProcessorName(raw: String): String {
        val cleaned = raw.trim().uppercase(Locale.ENGLISH)
            .removePrefix("MTK ")
            .replace("_", " ")
        return if (cleaned.length > 10) cleaned.take(10) else cleaned.ifEmpty { "ARM64" }
    }
}

/**
 * Polls real device hardware stats (RAM, ROM, CPU, Battery, Temp, Network, Uptime)
 * safely on Android 8–16 without requiring root or special permissions.
 */
class DeviceTelemetryMonitor(private val context: Context) {

    private val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    private val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val maxSamples = 20
    private val ramRing = ArrayDeque<Float>()
    private val cpuRing = ArrayDeque<Float>()

    private var prevProcCpuMs: Long = Process.getElapsedCpuTime()
    private var prevWallMs: Long = SystemClock.elapsedRealtime()
    private var prevProcStatTotal: Long = -1L
    private var prevProcStatIdle: Long = -1L

    private val processorName: String by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val soc = Build.SOC_MODEL.orEmpty()
            if (soc.isNotBlank() && !soc.equals("unknown", ignoreCase = true)) {
                TelemetryFormatter.shortProcessorName(soc)
            } else {
                TelemetryFormatter.shortProcessorName(Build.HARDWARE)
            }
        } else {
            TelemetryFormatter.shortProcessorName(Build.HARDWARE)
        }
    }

    fun sample(): DeviceTelemetry {
        val memInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memInfo)
        val ramTotal = memInfo.totalMem.coerceAtLeast(1L)
        val ramUsed = (ramTotal - memInfo.availMem).coerceAtLeast(0L)
        val ramFrac = (ramUsed.toFloat() / ramTotal.toFloat()).coerceIn(0f, 1f)

        val (romUsed, romTotal) = readStorageBytes()
        val (cpuPct, cpuSource) = readCpuPercent()
        val cpuFreq = readCpuFreqMhz()
        val (batteryPct, charging, tempC) = readBattery()
        val network = readNetworkLabel()

        pushSample(ramRing, ramFrac)
        pushSample(cpuRing, (cpuPct / 100f).coerceIn(0f, 1f))

        return DeviceTelemetry(
            ramUsedBytes = ramUsed,
            ramTotalBytes = ramTotal,
            romUsedBytes = romUsed,
            romTotalBytes = romTotal,
            cpuPercent = cpuPct,
            cpuCores = Runtime.getRuntime().availableProcessors(),
            cpuFreqMhz = cpuFreq,
            cpuSourceLabel = cpuSource,
            processorLabel = processorName,
            batteryPercent = batteryPct,
            batteryCharging = charging,
            batteryTempC = tempC,
            networkLabel = network,
            uptimeMs = SystemClock.elapsedRealtime(),
            ramHistory = ramRing.toList(),
            cpuHistory = cpuRing.toList()
        )
    }

    private fun pushSample(deque: ArrayDeque<Float>, value: Float) {
        if (deque.size >= maxSamples) deque.removeFirst()
        deque.addLast(value.coerceIn(0f, 1f))
    }

    private fun readStorageBytes(): Pair<Long, Long> {
        return try {
            val stat = StatFs(Environment.getDataDirectory().path)
            val total = stat.totalBytes
            val avail = stat.availableBytes
            (total - avail).coerceAtLeast(0L) to total.coerceAtLeast(1L)
        } catch (_: Exception) {
            0L to 0L
        }
    }

    /**
     * Tries system `/proc/stat` first (rarely readable on modern Android due to SELinux),
     * then falls back honestly to real app-process CPU utilization normalized by core count.
     */
    private fun readCpuPercent(): Pair<Int, String> {
        try {
            val line = File("/proc/stat").bufferedReader().use { it.readLine() }
            if (line != null && line.startsWith("cpu ")) {
                val parts = line.trim().split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
                if (parts.size >= 4) {
                    val idle = parts[3] + (parts.getOrNull(4) ?: 0L)
                    val total = parts.sum()
                    val result = if (prevProcStatTotal > 0L && total > prevProcStatTotal) {
                        val diffTotal = total - prevProcStatTotal
                        val diffIdle = idle - prevProcStatIdle
                        (((diffTotal - diffIdle).toFloat() / diffTotal.toFloat()) * 100f)
                            .roundToInt().coerceIn(0, 100)
                    } else 0
                    prevProcStatTotal = total
                    prevProcStatIdle = idle
                    return result to "SYS"
                }
            }
        } catch (_: Exception) {
            // SELinux denies /proc/stat on Android 8+ — use real process CPU time fallback below.
        }

        val nowWall = SystemClock.elapsedRealtime()
        val nowCpu = Process.getElapsedCpuTime()
        val deltaWall = (nowWall - prevWallMs).coerceAtLeast(1L)
        val deltaCpu = (nowCpu - prevProcCpuMs).coerceAtLeast(0L)
        prevWallMs = nowWall
        prevProcCpuMs = nowCpu

        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val pct = ((deltaCpu.toFloat() / (deltaWall * cores).toFloat()) * 100f)
            .roundToInt().coerceIn(0, 100)
        return pct to "APP"
    }

    private fun readCpuFreqMhz(): Int? {
        return try {
            val khzText = File("/sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq")
                .takeIf { it.canRead() }
                ?.readText()
                ?.trim()
            val khz = khzText?.toLongOrNull() ?: return null
            (khz / 1000L).toInt()
        } catch (_: Exception) {
            null
        }
    }

    private fun readBattery(): Triple<Int, Boolean, Float> {
        return try {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val tempTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
            val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).roundToInt().coerceIn(0, 100) else 0
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            Triple(pct, charging, tempTenths / 10f)
        } catch (_: Exception) {
            Triple(0, false, 0f)
        }
    }

    private fun readNetworkLabel(): String {
        return try {
            val cm = connectivityManager ?: return "OFFLINE"
            val network = cm.activeNetwork ?: return "OFFLINE"
            val caps = cm.getNetworkCapabilities(network) ?: return "OFFLINE"
            when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WIFI"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "CELL"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ETH"
                else -> "ONLINE"
            }
        } catch (_: Exception) {
            "OFFLINE"
        }
    }
}
