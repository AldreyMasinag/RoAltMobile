package com.roalt.mobile

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import kotlin.random.Random

class RoAltAccessibilityService : AccessibilityService() {

    companion object {
        var instance: RoAltAccessibilityService? = null
            private set

        private val WATCHED_PACKAGES = setOf(
            "com.roblox.client",
            "com.lbe.parallel.intl",
            "com.lbe.parallel.intl.arm64",
            "com.parallel.space.lite"
        )

        private val DISCONNECT_KEYWORDS = listOf(
            "disconnected",
            "you were kicked",
            "error code: 277",
            "error code: 279",
            "error code: 267",
            "idle for 20 minutes",
            "lost connection"
        )
    }

    private lateinit var repo: SlotRepository
    private val handler = Handler(Looper.getMainLooper())
    private var lastRejoinTimestamp = 0L
    private var macroRunning = false

    private val antiAfkRunnable = object : Runnable {
        override fun run() {
            if (::repo.isInitialized && repo.antiAfkEnabled) {
                val activePkg = rootInActiveWindow?.packageName?.toString()
                if (activePkg != null && activePkg in WATCHED_PACKAGES) {
                    performAntiAfkTap()
                }
            }
            val delayMs = if (::repo.isInitialized) repo.antiAfkIntervalSec * 1000L else 60_000L
            handler.postDelayed(this, delayMs)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        repo = SlotRepository(this)
        handler.removeCallbacks(antiAfkRunnable)
        handler.postDelayed(antiAfkRunnable, 15_000L)
        Toast.makeText(this, "RoALT Watcher Active", Toast.LENGTH_SHORT).show()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString() ?: return
        if (pkg !in WATCHED_PACKAGES) return

        if (repo.pendingLowGraphicsMacro && !macroRunning) {
            repo.pendingLowGraphicsMacro = false
            runLowGraphicsMacro()
            return
        }

        if (!repo.rejoinEnabled) return
        val now = System.currentTimeMillis()
        if (now - lastRejoinTimestamp < 8_000L) return

        if (containsDisconnectText(root)) {
            lastRejoinTimestamp = now
            attemptReconnect(root, pkg)
        }
    }

    private fun containsDisconnectText(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
        val text = node.text?.toString()?.lowercase() ?: ""
        val desc = node.contentDescription?.toString()?.lowercase() ?: ""

        if (DISCONNECT_KEYWORDS.any { text.contains(it) || desc.contains(it) }) {
            return true
        }

        for (i in 0 until node.childCount) {
            if (containsDisconnectText(node.getChild(i))) return true
        }
        return false
    }

    private fun attemptReconnect(root: AccessibilityNodeInfo, currentPkg: String) {
        val reconnectNode = findNodeByText(root, "reconnect")
        if (reconnectNode != null && clickNodeOrParent(reconnectNode)) {
            Toast.makeText(this, "RoALT: Tapped Reconnect", Toast.LENGTH_SHORT).show()
            return
        }

        val activeSlot = repo.getSlot(repo.activeSlotIndex)
        if (activeSlot.placeId.isNotBlank() && currentPkg == "com.roblox.client") {
            val deepLink = Intent(Intent.ACTION_VIEW, Uri.parse("roblox://placeId=${activeSlot.placeId}")).apply {
                setPackage("com.roblox.client")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                startActivity(deepLink)
                Toast.makeText(this, "RoALT: Rejoining Place ${activeSlot.placeId}", Toast.LENGTH_SHORT).show()
                return
            } catch (_: Exception) { }
        }

        val launchIntent = packageManager.getLaunchIntentForPackage(activeSlot.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
        if (launchIntent != null) {
            startActivity(launchIntent)
            Toast.makeText(this, "RoALT: Relaunching ${activeSlot.label}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun performAntiAfkTap() {
        val metrics = resources.displayMetrics
        val baseX = metrics.widthPixels * 0.88f
        val baseY = metrics.heightPixels * 0.78f
        val jitterX = Random.nextInt(-18, 19).toFloat()
        val jitterY = Random.nextInt(-18, 19).toFloat()
        dispatchTap(baseX + jitterX, baseY + jitterY)
    }

    fun runLowGraphicsMacro() {
        if (macroRunning) return
        macroRunning = true
        Toast.makeText(this, "RoALT: Applying Low Graphics in 2s...", Toast.LENGTH_SHORT).show()

        val metrics = resources.displayMetrics
        val w = metrics.widthPixels.toFloat()
        val h = metrics.heightPixels.toFloat()

        handler.postDelayed({
            val root = rootInActiveWindow
            val menuNode = findNodeByContentDesc(root, "roblox") ?: findNodeByContentDesc(root, "menu")
            if (menuNode == null || !clickNodeOrParent(menuNode)) {
                dispatchTap(w * 0.045f, h * 0.065f)
            }
        }, 2000L)

        handler.postDelayed({
            val root = rootInActiveWindow
            val settingsNode = findNodeByText(root, "settings")
            if (settingsNode == null || !clickNodeOrParent(settingsNode)) {
                dispatchTap(w * 0.28f, h * 0.14f)
            }
        }, 3300L)

        handler.postDelayed({
            val root = rootInActiveWindow
            val autoNode = findNodeByText(root, "automatic")
            if (autoNode != null) {
                clickNodeOrParent(autoNode)
            }
        }, 4500L)

        for (step in 0 until 9) {
            handler.postDelayed({
                val root = rootInActiveWindow
                val minusNode = findExactTextNode(root, "-")
                if (minusNode != null) {
                    clickNodeOrParent(minusNode)
                }
            }, 5500L + (step * 220L))
        }

        handler.postDelayed({
            val root = rootInActiveWindow
            val offNode = findNodeByText(root, "reduced motion")
            if (offNode != null) {
                clickNodeOrParent(offNode)
            }
            performGlobalAction(GLOBAL_ACTION_BACK)
            macroRunning = false
            Toast.makeText(this, "RoALT: Low-Graphics Macro Finished", Toast.LENGTH_SHORT).show()
        }, 8000L)
    }

    private fun dispatchTap(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 60L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
    }

    private fun findNodeByText(node: AccessibilityNodeInfo?, query: String): AccessibilityNodeInfo? {
        if (node == null) return null
        val t = node.text?.toString()?.lowercase() ?: ""
        if (t.contains(query)) return node
        for (i in 0 until node.childCount) {
            val found = findNodeByText(node.getChild(i), query)
            if (found != null) return found
        }
        return null
    }

    private fun findExactTextNode(node: AccessibilityNodeInfo?, exact: String): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.text?.toString()?.trim() == exact) return node
        for (i in 0 until node.childCount) {
            val found = findExactTextNode(node.getChild(i), exact)
            if (found != null) return found
        }
        return null
    }

    private fun findNodeByContentDesc(node: AccessibilityNodeInfo?, query: String): AccessibilityNodeInfo? {
        if (node == null) return null
        val d = node.contentDescription?.toString()?.lowercase() ?: ""
        if (d.contains(query)) return node
        for (i in 0 until node.childCount) {
            val found = findNodeByContentDesc(node.getChild(i), query)
            if (found != null) return found
        }
        return null
    }

    private fun clickNodeOrParent(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        while (current != null) {
            if (current.isClickable && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true
            }
            current = current.parent
        }
        return false
    }

    override fun onInterrupt() { }

    override fun onDestroy() {
        handler.removeCallbacks(antiAfkRunnable)
        instance = null
        super.onDestroy()
    }
}
