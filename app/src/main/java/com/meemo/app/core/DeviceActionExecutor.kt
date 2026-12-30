package com.meemo.app.core

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import java.net.URLEncoder
import java.util.Locale

/**
 * Pure-Kotlin parsed Jarvis action so parsing is 100% JVM unit-testable.
 */
sealed class DeviceAction {
    data class OpenApp(val appName: String, val packages: List<String>) : DeviceAction()
    data class OpenCamera(val dummy: Boolean = true) : DeviceAction()
    data class SetAlarm(val hour: Int, val minute: Int, val label: String = "MEEMO Alarm") : DeviceAction()
    data class SetTimer(val seconds: Int, val label: String = "MEEMO Timer") : DeviceAction()
    data class Flashlight(val turnOn: Boolean) : DeviceAction()
    data class VolumeAdjust(val mode: VolumeMode, val percent: Int = 50) : DeviceAction()
    data class YouTubeSearch(val query: String) : DeviceAction()
    data class WebSearch(val query: String) : DeviceAction()
    data class MapsSearch(val query: String) : DeviceAction()
    data class OpenSettings(val section: String) : DeviceAction()
    data class DialNumber(val digits: String) : DeviceAction()
}

enum class VolumeMode { UP, DOWN, MUTE, MAX, SET_PERCENT }

data class ActionExecutionResult(
    val executed: Boolean,
    val replyHindi: String,
    val badge: String = "ACTION • DONE"
)

/**
 * Parses natural Hindi / Hinglish / English task requests into safe Android intents/controls.
 * Also supports structured AI action tags (`[[ACTION:TYPE|ARG]]`).
 */
object DeviceActionParser {

    private data class AppAlias(val display: String, val keywords: List<String>, val packages: List<String>)

    private val knownApps = listOf(
        AppAlias("YouTube", listOf("youtube", "यूट्यूब"), listOf("com.google.android.youtube")),
        AppAlias("WhatsApp", listOf("whatsapp", "whats app", "व्हाट्सएप", "व्हाट्सऐप"), listOf("com.whatsapp", "com.whatsapp.w4b")),
        AppAlias("Instagram", listOf("instagram", "insta", "इंस्टाग्राम"), listOf("com.instagram.android")),
        AppAlias("Chrome", listOf("chrome", "browser", "क्रोम"), listOf("com.android.chrome")),
        AppAlias("Google Maps", listOf("maps", "map", "मैप", "मैप्स"), listOf("com.google.android.apps.maps")),
        AppAlias("Spotify", listOf("spotify", "स्पॉटिफाई"), listOf("com.spotify.music")),
        AppAlias("Calculator", listOf("calculator", "calc", "कैलकुलेटर"), listOf("com.google.android.calculator", "com.android.calculator2", "com.transsion.calculator")),
        AppAlias("Gallery", listOf("gallery", "photos", "गैलरी", "फ़ोटो"), listOf("com.google.android.apps.photos", "com.gallery20", "com.transsion.gallery", "com.android.gallery3d")),
        AppAlias("Gmail", listOf("gmail", "email", "mail", "जीमेल"), listOf("com.google.android.gm")),
        AppAlias("Telegram", listOf("telegram", "टेलीग्राम"), listOf("org.telegram.messenger")),
        AppAlias("Play Store", listOf("play store", "playstore", "प्ले स्टोर"), listOf("com.android.vending")),
        AppAlias("Clock", listOf("clock", "अलार्म ऐप", "घड़ी"), listOf("com.google.android.deskclock", "com.android.deskclock", "com.transsion.deskclock")),
        AppAlias("Messages", listOf("messages", "sms", "मैसेज"), listOf("com.google.android.apps.messaging", "com.android.mms")),
        AppAlias("Phone", listOf("dialer", "phone app", "डायलर"), listOf("com.google.android.dialer", "com.android.dialer")),
        AppAlias("Files", listOf("file manager", "files", "फ़ाइल"), listOf("com.google.android.apps.nbu.files", "com.android.filemanager", "com.transsion.filemanager"))
    )

    private val openVerbs = listOf("open", "launch", "start", "kholo", "khol", "chalao", "chala", "खोलो", "खोल", "चलाओ", "ओपन")

    fun parseDirectCommand(rawText: String): DeviceAction? {
        val text = rawText.trim()
        if (text.isEmpty()) return null
        val lower = text.lowercase(Locale.ENGLISH)

        // 1. Flashlight / Torch
        val hasTorchWord = containsWord(lower, "torch", "flashlight", "flash light", "light") ||
            lower.contains("टॉर्च") || lower.contains("फ्लैशलाइट") || lower.contains("लाइट")
        if (hasTorchWord) {
            val turnOff = containsWord(lower, "off", "band", "close", "stop") || lower.contains("बंद") || lower.contains("ऑफ")
            val turnOn = containsWord(lower, "on", "jalao", "jala", "start", "chalu", "open", "kholo") || lower.contains("जलाओ") || lower.contains("चालू") || lower.contains("ऑन")
            if (turnOff && !turnOn) return DeviceAction.Flashlight(false)
            if (turnOn && !turnOff) return DeviceAction.Flashlight(true)
        }

        // 2. Volume controls
        val hasVolWord = containsWord(lower, "volume", "sound", "awaz", "awaaz") || lower.contains("वॉल्यूम") || lower.contains("आवाज़") || lower.contains("आवाज")
        if (hasVolWord) {
            Regex("(\\d{1,3})\\s*(%|percent|प्रतिशत)?").find(lower)?.let { m ->
                val pct = m.groupValues[1].toIntOrNull()
                if (pct != null && pct in 0..100 && (m.groupValues[2].isNotEmpty() || containsWord(lower, "set", "karo", "kar", "रखो", "करो"))) {
                    return DeviceAction.VolumeAdjust(VolumeMode.SET_PERCENT, pct)
                }
            }
            if (containsWord(lower, "mute", "silent", "zero", "band") || lower.contains("म्यूट") || lower.contains("बंद")) {
                return DeviceAction.VolumeAdjust(VolumeMode.MUTE, 0)
            }
            if (containsWord(lower, "full", "max", "maximum", "100") || lower.contains("फुल")) {
                return DeviceAction.VolumeAdjust(VolumeMode.MAX, 100)
            }
            if (containsWord(lower, "up", "increase", "badhao", "badha", "zyada", "jyada", "high", "tez", "louder") || lower.contains("बढ़ाओ") || lower.contains("तेज") || lower.contains("ज्यादा")) {
                return DeviceAction.VolumeAdjust(VolumeMode.UP)
            }
            if (containsWord(lower, "down", "decrease", "kam", "low", "dheeme", "quieter", "lower") || lower.contains("कम") || lower.contains("धीमा")) {
                return DeviceAction.VolumeAdjust(VolumeMode.DOWN)
            }
        }

        // 3. Set Timer
        if (containsWord(lower, "timer") || lower.contains("टाइमर")) {
            parseDurationSeconds(lower)?.let { secs ->
                if (secs > 0) return DeviceAction.SetTimer(secs)
            }
        }

        // 4. Set Alarm
        if (containsWord(lower, "alarm") || lower.contains("अलार्म")) {
            parseAlarmTime(lower)?.let { (h, m) ->
                return DeviceAction.SetAlarm(h, m)
            }
        }

        // 5. Dial number (safe ACTION_DIAL — user taps Call)
        if (containsWord(lower, "call", "dial") || lower.contains("कॉल")) {
            val digits = Regex("(\\+?\\d[\\d\\s-]{6,14}\\d)").find(text)?.groupValues?.get(1)
                ?.replace(Regex("[\\s-]"), "")
            if (!digits.isNullOrBlank()) {
                return DeviceAction.DialNumber(digits)
            }
        }

        // 6. YouTube search / play
        Regex("(?:youtube\\s+(?:par|pe|mein|me|on)|यूट्यूब\\s+पर)\\s+(.+?)\\s*(?:chalao|play|search|dhundo|lagao|चलाओ|सर्च|लगाओ|खोजो)?$", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }?.let { query ->
                return DeviceAction.YouTubeSearch(query)
            }
        Regex("(?:play|search\\s+on\\s+youtube)\\s+(.+?)\\s+(?:on\\s+youtube|youtube)$", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }?.let { query ->
                return DeviceAction.YouTubeSearch(query)
            }

        // 7. Google / Web search
        Regex("(?:google\\s+(?:par|pe|mein|me)|गूगल\\s+पर|web\\s+search|search\\s+google\\s+for)\\s+(.+?)\\s*(?:search\\s*karo|search|dhundo|batao|सर्च|खोजो)?$", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }?.let { query ->
                return DeviceAction.WebSearch(query)
            }

        // 8. Maps search
        Regex("(?:maps?\\s+(?:par|pe|mein|me)|मैप\\s+पर|मैप्स\\s+में)\\s+(.+?)\\s*(?:dikhao|search|dhundo|दिखाओ|सर्च|खोजो)?$", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }?.let { query ->
                return DeviceAction.MapsSearch(query)
            }

        // 9. Settings shortcuts
        if (containsWord(lower, "settings", "setting") || lower.contains("सेटिंग") || lower.contains("सेटिंग्स")) {
            return when {
                containsWord(lower, "wifi", "wi-fi") || lower.contains("वाईफाई") || lower.contains("वाई-फाई") -> DeviceAction.OpenSettings("wifi")
                containsWord(lower, "bluetooth") || lower.contains("ब्लूटूथ") -> DeviceAction.OpenSettings("bluetooth")
                containsWord(lower, "display", "brightness") || lower.contains("डिस्प्ले") || lower.contains("ब्राइटनेस") -> DeviceAction.OpenSettings("display")
                containsWord(lower, "battery") || lower.contains("बैटरी") -> DeviceAction.OpenSettings("battery")
                containsWord(lower, "sound") || lower.contains("साउंड") -> DeviceAction.OpenSettings("sound")
                else -> DeviceAction.OpenSettings("main")
            }
        }

        // 10. Open Camera / Known Apps
        val wantsOpen = openVerbs.any { v -> containsWord(lower, v) || (v.any { it.code > 127 } && lower.contains(v)) }
        if (wantsOpen) {
            if (containsWord(lower, "camera", "selfie") || lower.contains("कैमरा") || lower.contains("सेल्फी")) {
                return DeviceAction.OpenCamera()
            }
            for (app in knownApps) {
                val matched = app.keywords.any { kw ->
                    if (kw.any { it.code > 127 }) lower.contains(kw) else containsWord(lower, kw)
                }
                if (matched) return DeviceAction.OpenApp(app.display, app.packages)
            }
        }

        return null
    }

    /**
     * Extracts an optional AI-emitted action tag `[[ACTION:TYPE|ARG]]` from an LLM reply,
     * returning `(cleanTextForDisplayAndSpeech, parsedActionOrNull)`.
     */
    fun extractAiActionTag(reply: String): Pair<String, DeviceAction?> {
        val regex = Regex("\\[\\[ACTION:([A-Z_]+)\\|([^\\]]*)\\]\\]")
        val match = regex.find(reply) ?: return reply to null
        val clean = reply.replace(regex, "").replace(Regex("\\s+"), " ").trim()
        val type = match.groupValues[1].trim()
        val arg = match.groupValues[2].trim()
        val action = when (type) {
            "OPEN_APP" -> parseDirectCommand("open $arg")
            "YOUTUBE" -> if (arg.isNotEmpty()) DeviceAction.YouTubeSearch(arg) else null
            "SEARCH" -> if (arg.isNotEmpty()) DeviceAction.WebSearch(arg) else null
            "MAPS" -> if (arg.isNotEmpty()) DeviceAction.MapsSearch(arg) else null
            "TORCH" -> DeviceAction.Flashlight(arg.equals("ON", true) || arg.equals("true", true))
            "ALARM" -> parseAlarmTime(arg)?.let { (h, m) -> DeviceAction.SetAlarm(h, m) }
            "TIMER" -> arg.toIntOrNull()?.takeIf { it > 0 }?.let { DeviceAction.SetTimer(it) }
                ?: parseDurationSeconds(arg)?.let { DeviceAction.SetTimer(it) }
            "VOLUME" -> when (arg.uppercase(Locale.ENGLISH)) {
                "UP" -> DeviceAction.VolumeAdjust(VolumeMode.UP)
                "DOWN" -> DeviceAction.VolumeAdjust(VolumeMode.DOWN)
                "MUTE" -> DeviceAction.VolumeAdjust(VolumeMode.MUTE, 0)
                "MAX" -> DeviceAction.VolumeAdjust(VolumeMode.MAX, 100)
                else -> arg.removeSuffix("%").toIntOrNull()?.takeIf { it in 0..100 }?.let {
                    DeviceAction.VolumeAdjust(VolumeMode.SET_PERCENT, it)
                }
            }
            "SETTINGS" -> DeviceAction.OpenSettings(arg.lowercase(Locale.ENGLISH))
            "DIAL" -> arg.filter { it.isDigit() || it == '+' }.takeIf { it.length >= 7 }?.let { DeviceAction.DialNumber(it) }
            else -> null
        }
        return clean to action
    }

    private fun parseDurationSeconds(lower: String): Int? {
        var total = 0
        Regex("(\\d+)\\s*(?:hour|hours|hr|hrs|ghanta|ghante|घंटा|घंटे)").find(lower)?.groupValues?.get(1)?.toIntOrNull()?.let {
            total += it * 3600
        }
        Regex("(\\d+)\\s*(?:minute|minutes|min|mins|minat|मिनट)").find(lower)?.groupValues?.get(1)?.toIntOrNull()?.let {
            total += it * 60
        }
        Regex("(\\d+)\\s*(?:second|seconds|sec|secs|सेकंड|सेकण्ड)").find(lower)?.groupValues?.get(1)?.toIntOrNull()?.let {
            total += it
        }
        return total.takeIf { it > 0 }
    }

    private fun parseAlarmTime(lower: String): Pair<Int, Int>? {
        val m = Regex("(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm|a\\.m\\.|p\\.m\\.|baje|बजे|सुबह|शाम|रात)?").find(lower) ?: return null
        var hour = m.groupValues[1].toIntOrNull() ?: return null
        val minute = m.groupValues[2].toIntOrNull() ?: 0
        val mod = m.groupValues[3]
        if (hour !in 0..23 || minute !in 0..59) return null

        val isPm = mod.startsWith("p") || lower.contains("shaam") || lower.contains("sham") ||
            lower.contains("raat") || lower.contains("शाम") || lower.contains("रात") || lower.contains("दोपहर")
        val isAm = mod.startsWith("a") || lower.contains("subah") || lower.contains("सुबह")
        if (isPm && hour in 1..11) hour += 12
        if (isAm && hour == 12) hour = 0
        return hour to minute
    }

    private fun containsWord(text: String, vararg words: String): Boolean {
        return words.any { w ->
            val escaped = Regex.escape(w)
            Regex("(^|[^a-z0-9])$escaped([^a-z0-9]|$)").containsMatchIn(text)
        }
    }
}

/**
 * Executes safe Android tasks requested by the user.
 */
object DeviceActionExecutor {

    fun execute(context: Context, action: DeviceAction, preferredName: String): ActionExecutionResult {
        val namePart = if (preferredName.isNotBlank()) " $preferredName" else ""
        return try {
            when (action) {
                is DeviceAction.OpenApp -> {
                    val pm = context.packageManager
                    val launchIntent = action.packages.firstNotNullOfOrNull { pkg ->
                        pm.getLaunchIntentForPackage(pkg)
                    }
                    if (launchIntent != null) {
                        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(launchIntent)
                        ActionExecutionResult(true, "जी$namePart, ${action.appName} खोल रही हूँ!", "ACTION • APP")
                    } else {
                        ActionExecutionResult(false, "${action.appName} आपके फ़ोन में नहीं मिला$namePart।", "ACTION • MISSING")
                    }
                }
                is DeviceAction.OpenCamera -> {
                    val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                    ActionExecutionResult(true, "जी$namePart, कैमरा खोल दिया है!", "ACTION • CAMERA")
                }
                is DeviceAction.SetAlarm -> {
                    val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                        putExtra(AlarmClock.EXTRA_HOUR, action.hour)
                        putExtra(AlarmClock.EXTRA_MINUTES, action.minute)
                        putExtra(AlarmClock.EXTRA_MESSAGE, action.label)
                        putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                    val hhmm = String.format(Locale.ENGLISH, "%02d:%02d", action.hour, action.minute)
                    ActionExecutionResult(true, "जी$namePart, $hhmm का अलार्म सेट कर दिया है!", "ACTION • ALARM")
                }
                is DeviceAction.SetTimer -> {
                    val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                        putExtra(AlarmClock.EXTRA_LENGTH, action.seconds)
                        putExtra(AlarmClock.EXTRA_MESSAGE, action.label)
                        putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                    val label = if (action.seconds >= 60 && action.seconds % 60 == 0) {
                        "${action.seconds / 60} मिनट"
                    } else {
                        "${action.seconds} सेकंड"
                    }
                    ActionExecutionResult(true, "जी$namePart, $label का टाइमर चालू कर दिया है!", "ACTION • TIMER")
                }
                is DeviceAction.Flashlight -> {
                    val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                        ?: return ActionExecutionResult(false, "इस फ़ोन में टॉर्च कंट्रोल नहीं मिला।", "ACTION • TORCH")
                    val camId = cm.cameraIdList.firstOrNull { id ->
                        val chars = cm.getCameraCharacteristics(id)
                        chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                            chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                    } ?: cm.cameraIdList.firstOrNull()
                    if (camId != null) {
                        cm.setTorchMode(camId, action.turnOn)
                        val msg = if (action.turnOn) "टॉर्च चालू कर दी है$namePart!" else "टॉर्च बंद कर दी है$namePart!"
                        ActionExecutionResult(true, msg, "ACTION • TORCH")
                    } else {
                        ActionExecutionResult(false, "फ़्लैशलाइट उपलब्ध नहीं है।", "ACTION • TORCH")
                    }
                }
                is DeviceAction.VolumeAdjust -> {
                    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                        ?: return ActionExecutionResult(false, "वॉल्यूम कंट्रोल उपलब्ध नहीं है।", "ACTION • VOL")
                    val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                    when (action.mode) {
                        VolumeMode.UP -> {
                            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                            ActionExecutionResult(true, "आवाज़ थोड़ी बढ़ा दी है$namePart!", "ACTION • VOL+")
                        }
                        VolumeMode.DOWN -> {
                            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                            ActionExecutionResult(true, "आवाज़ थोड़ी कम कर दी है$namePart!", "ACTION • VOL-")
                        }
                        VolumeMode.MUTE -> {
                            am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, AudioManager.FLAG_SHOW_UI)
                            ActionExecutionResult(true, "मीडिया वॉल्यूम म्यूट कर दिया है$namePart।", "ACTION • MUTE")
                        }
                        VolumeMode.MAX -> {
                            am.setStreamVolume(AudioManager.STREAM_MUSIC, max, AudioManager.FLAG_SHOW_UI)
                            ActionExecutionResult(true, "मीडिया वॉल्यूम फुल कर दिया है$namePart!", "ACTION • VOL MAX")
                        }
                        VolumeMode.SET_PERCENT -> {
                            val target = (max * action.percent / 100f).toInt().coerceIn(0, max)
                            am.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
                            ActionExecutionResult(true, "वॉल्यूम ${action.percent}% कर दिया है$namePart!", "ACTION • VOL")
                        }
                    }
                }
                is DeviceAction.YouTubeSearch -> {
                    val encoded = URLEncoder.encode(action.query, "UTF-8")
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$encoded")).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                    ActionExecutionResult(true, "YouTube पर \"${action.query}\" खोज रही हूँ$namePart!", "ACTION • YOUTUBE")
                }
                is DeviceAction.WebSearch -> {
                    val encoded = URLEncoder.encode(action.query, "UTF-8")
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encoded")).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                    ActionExecutionResult(true, "Google पर \"${action.query}\" सर्च कर रही हूँ$namePart!", "ACTION • SEARCH")
                }
                is DeviceAction.MapsSearch -> {
                    val encoded = URLEncoder.encode(action.query, "UTF-8")
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$encoded")).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                    ActionExecutionResult(true, "Maps पर \"${action.query}\" दिखा रही हूँ$namePart!", "ACTION • MAPS")
                }
                is DeviceAction.OpenSettings -> {
                    val settingsAction = when (action.section) {
                        "wifi" -> Settings.ACTION_WIFI_SETTINGS
                        "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
                        "display" -> Settings.ACTION_DISPLAY_SETTINGS
                        "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
                        "sound" -> Settings.ACTION_SOUND_SETTINGS
                        else -> Settings.ACTION_SETTINGS
                    }
                    val intent = Intent(settingsAction).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                    ActionExecutionResult(true, "जी$namePart, सेटिंग्स खोल रही हूँ!", "ACTION • SETTINGS")
                }
                is DeviceAction.DialNumber -> {
                    val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${action.digits}")).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                    ActionExecutionResult(true, "जी$namePart, ${action.digits} डायलर में लगा दिया है — कॉल बटन दबा दीजिएगा।", "ACTION • DIAL")
                }
            }
        } catch (e: Exception) {
            ActionExecutionResult(false, "यह काम करने में थोड़ी दिक्कत आई: ${e.message ?: "ऐप उपलब्ध नहीं है"}।", "ACTION • ERR")
        }
    }
}
