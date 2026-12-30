package com.meemo.app.agent

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * OpenSky / Skydive-style native Android Accessibility Screen Agent.
 * - Reads live screen controls into numbered [UiElement] list (no heavy screenshot needed!)
 * - Drives the glowing [MeemoCursorOverlay] arrow + click ripple
 * - Executes taps, scrolls, text typing, and Back/Home/Recents/Notifications safely
 * - Hard-blocks auto-typing/auto-clicking on password fields and banking/UPI apps!
 */
class MeemoAccessibilityService : AccessibilityService() {

    private var cursorOverlay: MeemoCursorOverlay? = null
    private var cachedElements: List<UiElement> = emptyList()
    private var activePackage: String = ""

    override fun onServiceConnected() {
        super.onServiceConnected()
        cursorOverlay = MeemoCursorOverlay(this)
        ScreenAgentBridge.attach(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString().orEmpty()
        if (pkg.isNotBlank() && pkg != packageName) {
            activePackage = pkg
            ScreenAgentBridge.updateStatus { it.copy(activePackage = pkg) }
        }
        // Refresh numbered badges quietly when screen content changes while SoM overlay is visible
        if (ScreenAgentBridge.status.value.showingNumbers &&
            (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                event?.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
        ) {
            val scanned = scanScreenElements()
            cursorOverlay?.showNumberBadges(scanned)
        }
    }

    override fun onInterrupt() {
        cursorOverlay?.hideNumberBadges()
    }

    override fun onDestroy() {
        cursorOverlay?.hideAll()
        cursorOverlay = null
        ScreenAgentBridge.detach(this)
        super.onDestroy()
    }

    fun getCurrentPackage(): String = rootInActiveWindow?.packageName?.toString() ?: activePackage

    fun scanScreenElements(maxItems: Int = 42): List<UiElement> {
        val root = rootInActiveWindow ?: return emptyList()
        val pkg = root.packageName?.toString().orEmpty()
        if (pkg.isNotBlank()) activePackage = pkg
        val collected = mutableListOf<UiElement>()
        val seenCenters = mutableSetOf<Long>()
        val rect = Rect()

        fun visit(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 24 || collected.size >= maxItems) return
            if (!node.isVisibleToUser) return
            node.getBoundsInScreen(rect)
            val width = rect.width()
            val height = rect.height()
            val textLabel = (node.text?.toString() ?: node.contentDescription?.toString() ?: "").trim()
            val interactive = node.isClickable || node.isEditable || node.isCheckable || node.isScrollable

            if (width >= 24 && height >= 24 && (interactive || textLabel.isNotEmpty())) {
                // Prefer actionable nodes or meaningful labels
                if (interactive || textLabel.length in 1..40) {
                    val qx = (rect.centerX() / 24).toLong()
                    val qy = (rect.centerY() / 24).toLong()
                    val key = (qx shl 32) xor qy
                    if (seenCenters.add(key)) {
                        collected.add(
                            UiElement(
                                id = collected.size + 1,
                                label = textLabel.ifEmpty { node.className?.toString()?.substringAfterLast('.').orEmpty() },
                                className = node.className?.toString().orEmpty(),
                                left = rect.left,
                                top = rect.top,
                                right = rect.right,
                                bottom = rect.bottom,
                                isClickable = node.isClickable || node.isCheckable,
                                isEditable = node.isEditable,
                                isPassword = node.isPassword,
                                isScrollable = node.isScrollable
                            )
                        )
                    }
                }
            }
            for (i in 0 until node.childCount) {
                visit(node.getChild(i), depth + 1)
                if (collected.size >= maxItems) break
            }
        }

        visit(root, 0)
        cachedElements = collected
        ScreenAgentBridge.updateStatus { it.copy(lastElementsCount = collected.size, activePackage = activePackage) }
        return collected
    }

    fun executeCommand(command: CursorCommand): Pair<Boolean, String> {
        val overlay = cursorOverlay ?: MeemoCursorOverlay(this).also { cursorOverlay = it }
        val pkg = getCurrentPackage()

        return when (command) {
            is CursorCommand.OpenAgentSettings -> true to "Accessibility settings खोल रही हूँ।"

            is CursorCommand.ShowNumbers -> {
                if (ScreenAgentSafety.isSensitivePackage(pkg)) {
                    false to "सुरक्षा के लिए पेमेंट/बैंकिंग ऐप पर नंबर ओवरले बंद है।"
                } else {
                    val els = scanScreenElements()
                    overlay.showNumberBadges(els)
                    true to "स्क्रीन पर ${els.size} बटन नंबर दिख रहे हैं — अब बस नंबर बोलिए, जैसे '5 click karo'!"
                }
            }

            is CursorCommand.HideNumbers -> {
                overlay.hideNumberBadges()
                true to "नंबर हटा दिए हैं।"
            }

            is CursorCommand.HideCursor -> {
                overlay.hideAll()
                true to "कर्सर छुपा दिया है।"
            }

            is CursorCommand.Move -> {
                val tx = if (command.toCenter) overlay.screenWidth * 0.5f
                else overlay.cursorX + command.dxFraction * overlay.screenWidth
                val ty = if (command.toCenter) overlay.screenHeight * 0.5f
                else overlay.cursorY + command.dyFraction * overlay.screenHeight
                overlay.glideTo(tx, ty, showRipple = false)
                true to if (command.toCenter) "कर्सर बीच में ले आई हूँ।" else "कर्सर मूव कर दिया है।"
            }

            is CursorCommand.ClickAtCursor -> {
                if (ScreenAgentSafety.isSensitivePackage(pkg)) {
                    return false to "सुरक्षा के लिए पेमेंट/बैंकिंग ऐप पर ऑटो-क्लिक बंद है।"
                }
                val x = overlay.cursorX
                val y = overlay.cursorY
                overlay.triggerClickRipple(x, y)
                val ok = dispatchTapGesture(x, y)
                ok to if (ok) "कर्सर वाली जगह पर क्लिक कर दिया!" else "क्लिक नहीं हो सका।"
            }

            is CursorCommand.ClickById -> {
                val els = cachedElements.ifEmpty { scanScreenElements() }
                val target = els.firstOrNull { it.id == command.id }
                    ?: return false to "नंबर ${command.id} स्क्रीन पर नहीं मिला।"
                clickElementSafely(overlay, pkg, target)
            }

            is CursorCommand.ClickByLabel -> {
                val els = scanScreenElements()
                val target = ScreenCommandParser.findBestElement(els, command.query)
                    ?: return false to "\"${command.query}\" नाम का बटन स्क्रीन पर नहीं मिला।"
                clickElementSafely(overlay, pkg, target)
            }

            is CursorCommand.TypeText -> {
                if (ScreenAgentSafety.isSensitivePackage(pkg)) {
                    return false to "सुरक्षा के लिए पेमेंट/बैंकिंग ऐप में ऑटो-टाइप बंद है।"
                }
                val root = rootInActiveWindow ?: return false to "स्क्रीन उपलब्ध नहीं है।"
                val targetNode = if (command.targetId != null) {
                    val el = cachedElements.firstOrNull { it.id == command.targetId }
                    if (el != null && el.isPassword) return false to "पासवर्ड फ़ील्ड में ऑटो-टाइप बंद है।"
                    findEditableNodeAt(root, el)
                } else {
                    root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: findFirstEditable(root)
                }
                if (targetNode == null) {
                    return false to "टाइप करने के लिए कोई टेक्स्ट बॉक्स नहीं मिला।"
                }
                if (targetNode.isPassword) {
                    return false to "सुरक्षा के लिए पासवर्ड बॉक्स में ऑटो-टाइप बंद है।"
                }
                val r = Rect()
                targetNode.getBoundsInScreen(r)
                overlay.glideTo(r.centerX().toFloat(), r.centerY().toFloat(), showRipple = true)
                val args = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, command.text)
                }
                val ok = targetNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                ok to if (ok) "लिख दिया: \"${command.text}\"!" else "इस बॉक्स में टाइप नहीं हो पाया।"
            }

            is CursorCommand.Scroll -> {
                val ok = performScrollGesture(overlay, command.direction)
                val dirHindi = when (command.direction) {
                    ScrollDir.DOWN -> "नीचे"
                    ScrollDir.UP -> "ऊपर"
                    ScrollDir.LEFT -> "बाएं"
                    ScrollDir.RIGHT -> "दाएं"
                }
                ok to if (ok) "$dirHindi स्क्रॉल कर दिया!" else "स्क्रॉल नहीं हो पाया।"
            }

            is CursorCommand.NavBack -> {
                val ok = performGlobalAction(GLOBAL_ACTION_BACK)
                ok to "पीछे आ गई हूँ।"
            }

            is CursorCommand.NavHome -> {
                val ok = performGlobalAction(GLOBAL_ACTION_HOME)
                ok to "होम स्क्रीन पर आ गई हूँ।"
            }

            is CursorCommand.NavRecents -> {
                val ok = performGlobalAction(GLOBAL_ACTION_RECENTS)
                ok to "रीसेंट ऐप्स खोल दिए।"
            }

            is CursorCommand.OpenNotifications -> {
                val ok = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
                ok to "नोटिफिकेशन पैनल खोल दिया।"
            }
        }
    }

    private fun clickElementSafely(
        overlay: MeemoCursorOverlay,
        pkg: String,
        target: UiElement
    ): Pair<Boolean, String> {
        if (ScreenAgentSafety.isBlockedTarget(pkg, target)) {
            return false to "सुरक्षा के लिए पासवर्ड/पेमेंट स्क्रीन पर ऑटो-क्लिक बंद है।"
        }
        overlay.glideTo(target.centerX, target.centerY, showRipple = true) {
            dispatchTapGesture(target.centerX, target.centerY)
        }
        val shortLabel = target.label.take(24).ifBlank { "#${target.id}" }
        return true to "\"$shortLabel\" पर क्लिक कर रही हूँ!"
    }

    private fun dispatchTapGesture(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 65L)
        return try {
            dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
        } catch (_: Exception) {
            false
        }
    }

    private fun performScrollGesture(overlay: MeemoCursorOverlay, direction: ScrollDir): Boolean {
        val w = overlay.screenWidth.toFloat()
        val h = overlay.screenHeight.toFloat()
        val (sx, sy, ex, ey) = when (direction) {
            ScrollDir.DOWN -> listOf(w * 0.5f, h * 0.72f, w * 0.5f, h * 0.28f)
            ScrollDir.UP -> listOf(w * 0.5f, h * 0.30f, w * 0.5f, h * 0.74f)
            ScrollDir.LEFT -> listOf(w * 0.80f, h * 0.5f, w * 0.20f, h * 0.5f)
            ScrollDir.RIGHT -> listOf(w * 0.20f, h * 0.5f, w * 0.80f, h * 0.5f)
        }
        overlay.glideTo(sx, sy, showRipple = false) {
            overlay.glideTo(ex, ey, showRipple = true)
        }
        val path = Path().apply {
            moveTo(sx, sy)
            lineTo(ex, ey)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 280L)
        return try {
            dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
        } catch (_: Exception) {
            false
        }
    }

    private fun findFirstEditable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isEditable && node.isVisibleToUser && !node.isPassword) return node
        for (i in 0 until node.childCount) {
            findFirstEditable(node.getChild(i))?.let { return it }
        }
        return null
    }

    private fun findEditableNodeAt(node: AccessibilityNodeInfo?, target: UiElement?): AccessibilityNodeInfo? {
        if (node == null || target == null) return findFirstEditable(node)
        val r = Rect()
        node.getBoundsInScreen(r)
        if (node.isEditable && r.contains(target.centerX.toInt(), target.centerY.toInt())) return node
        for (i in 0 until node.childCount) {
            findEditableNodeAt(node.getChild(i), target)?.let { return it }
        }
        return null
    }
}
