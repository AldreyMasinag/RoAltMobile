package com.roalt.mobile

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Path
import android.graphics.Rect
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast
import kotlin.random.Random

class RoAltAccessibilityService : AccessibilityService() {

    companion object {
        var instance: RoAltAccessibilityService? = null
            private set

        val CLONER_PACKAGES = setOf(
            "com.lbe.parallel.intl",
            "com.lbe.parallel.intl.arm64",
            "com.parallel.space.lite",
            "com.excelliance.multiaccounts",
            "com.ludashi.dualspace",
            "com.cloneapp.parallelspace.dualspace",
            "com.polar.apps.dual.multi.accounts"
        )

        private val WATCHED_PACKAGES = CLONER_PACKAGES + "com.roblox.client"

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
    private var lastParallelTapTimestamp = 0L
    private var lastAutoPlayTimestamp = 0L
    private var macroRunning = false

    private val antiAfkRunnable = object : Runnable {
        override fun run() {
            if (::repo.isInitialized && repo.antiAfkEnabled) {
                performAntiAfkAcrossVisibleWindows()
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
        if (!::repo.isInitialized) return
        val visibleWindows = getWatchedWindows()
        if (visibleWindows.isEmpty()) return

        val now = System.currentTimeMillis()

        // 1. Auto-click Roblox icon inside Parallel Space / Cloner after launch
        if (now < repo.parallelAutoOpenUntil && now - lastParallelTapTimestamp > 1_200L) {
            for ((pkg, root) in visibleWindows) {
                if (pkg in CLONER_PACKAGES) {
                    val robloxNode = findRobloxLauncherNode(root)
                    if (robloxNode != null) {
                        lastParallelTapTimestamp = now
                        val clicked = clickNodeOrParent(robloxNode)
                        if (!clicked) {
                            val r = Rect()
                            robloxNode.getBoundsInScreen(r)
                            if (!r.isEmpty) {
                                dispatchTap(r.exactCenterX(), r.exactCenterY())
                            }
                        }
                        repo.parallelAutoOpenUntil = 0L
                        Toast.makeText(this, "RoALT: Opening Roblox inside Cloner", Toast.LENGTH_SHORT).show()
                        return
                    }
                }
            }
        }

        // 2. Auto-click green "Play" button if visible on a Roblox experience page
        if (now < repo.workAutoPlayUntil && now - lastAutoPlayTimestamp > 2_000L) {
            for ((pkg, root) in visibleWindows) {
                if (pkg == "com.roblox.client") {
                    val playNode = findExactTextNode(root, "Play")
                    if (playNode != null && clickNodeOrParent(playNode)) {
                        lastAutoPlayTimestamp = now
                        repo.workAutoPlayUntil = 0L
                        Toast.makeText(this, "RoALT: Tapped Play", Toast.LENGTH_SHORT).show()
                        return
                    }
                }
            }
        }

        // 3. Trigger queued Low-Graphics Macro on active window
        if (repo.pendingLowGraphicsMacro && !macroRunning) {
            repo.pendingLowGraphicsMacro = false
            runLowGraphicsMacro()
            return
        }

        // 4. Auto-Rejoin Watcher across ALL visible windows
        if (!repo.rejoinEnabled || now - lastRejoinTimestamp < 8_000L) return

        for ((pkg, root) in visibleWindows) {
            if (containsDisconnectText(root)) {
                lastRejoinTimestamp = now
                attemptReconnect(root, pkg)
                break
            }
        }
    }

    private fun getWatchedWindows(): List<Pair<String, AccessibilityNodeInfo>> {
        val list = mutableListOf<Pair<String, AccessibilityNodeInfo>>()
        val winList: List<AccessibilityWindowInfo> = try {
            windows ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }

        for (w in winList) {
            val root = w.root ?: continue
            val pkg = root.packageName?.toString() ?: continue
            if (pkg in WATCHED_PACKAGES) {
                list.add(pkg to root)
            }
        }

        if (list.isEmpty()) {
            val activeRoot = rootInActiveWindow
            val pkg = activeRoot?.packageName?.toString()
            if (activeRoot != null && pkg != null && pkg in WATCHED_PACKAGES) {
                list.add(pkg to activeRoot)
            }
        }
        return list
    }

    private fun findRobloxLauncherNode(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        val t = node.text?.toString()?.trim()?.lowercase() ?: ""
        val d = node.contentDescription?.toString()?.trim()?.lowercase() ?: ""
        if ((t == "roblox" || d == "roblox" || (t.contains("roblox") && !t.contains("roalt")))) {
            return node
        }
        for (i in 0 until node.childCount) {
            val found = findRobloxLauncherNode(node.getChild(i))
            if (found != null) return found
        }
        return null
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

        val slot1 = repo.getSlot(0)
        if (slot1.placeId.isNotBlank() && currentPkg == "com.roblox.client") {
            val deepLink = Intent(Intent.ACTION_VIEW, Uri.parse("roblox://placeId=${slot1.placeId}")).apply {
                setPackage("com.roblox.client")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                startActivity(deepLink)
                Toast.makeText(this, "RoALT: Rejoining Place ${slot1.placeId}", Toast.LENGTH_SHORT).show()
                return
            } catch (_: Exception) { }
        }

        val userManager = getSystemService(Context.USER_SERVICE) as UserManager
        val workUser = userManager.userProfiles.firstOrNull { it != Process.myUserHandle() }
        if (workUser != null) {
            val launcherApps = getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
            val activities = launcherApps.getActivityList("com.roblox.client", workUser)
            if (activities.isNotEmpty()) {
                launcherApps.startMainActivity(activities[0].componentName, workUser, null, null)
            }
        }
    }

    private fun performAntiAfkAcrossVisibleWindows() {
        val winList: List<AccessibilityWindowInfo> = try {
            windows ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }

        val rects = mutableListOf<Rect>()
        for (w in winList) {
            val pkg = w.root?.packageName?.toString() ?: continue
            if (pkg in WATCHED_PACKAGES) {
                val r = Rect()
                w.getBoundsInScreen(r)
                if (r.width() > 80 && r.height() > 80) {
                    rects.add(r)
                }
            }
        }

        if (rects.isEmpty()) {
            val activePkg = rootInActiveWindow?.packageName?.toString()
            if (activePkg != null && activePkg in WATCHED_PACKAGES) {
                val metrics = resources.displayMetrics
                rects.add(Rect(0, 0, metrics.widthPixels, metrics.heightPixels))
            }
        }

        rects.forEachIndexed { idx, rect ->
            handler.postDelayed({
                val tapX = rect.left + (rect.width() * 0.88f) + Random.nextInt(-10, 11)
                val tapY = rect.top + (rect.height() * 0.78f) + Random.nextInt(-10, 11)
                dispatchTap(tapX, tapY)
            }, idx * 300L)
        }
    }

    fun wakeSplitHalves() {
        val dm = resources.displayMetrics
        val w = dm.widthPixels.toFloat()
        val h = dm.heightPixels.toFloat()
        handler.postDelayed({ dispatchTap(w * 0.5f, h * 0.25f) }, 500L)
        handler.postDelayed({ dispatchTap(w * 0.5f, h * 0.75f) }, 1100L)
    }

    fun runLowGraphicsMacro() {
        if (macroRunning) return
        macroRunning = true
        Toast.makeText(this, "RoALT: Applying Low Graphics in 2s...", Toast.LENGTH_SHORT).show()

        val bounds = Rect(0, 0, resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels)
        val activeWin = try {
            windows?.firstOrNull { it.isFocused }
        } catch (_: Exception) {
            null
        }
        activeWin?.getBoundsInScreen(bounds)

        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()

        handler.postDelayed({
            val root = rootInActiveWindow
            val menuNode = findNodeByContentDesc(root, "roblox") ?: findNodeByContentDesc(root, "menu")
            if (menuNode == null || !clickNodeOrParent(menuNode)) {
                dispatchTap(bounds.left + w * 0.045f, bounds.top + h * 0.065f)
            }
        }, 2000L)

        handler.postDelayed({
            val root = rootInActiveWindow
            val settingsNode = findNodeByText(root, "settings")
            if (settingsNode == null || !clickNodeOrParent(settingsNode)) {
                dispatchTap(bounds.left + w * 0.28f, bounds.top + h * 0.14f)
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
        if (node.text?.toString()?.trim().equals(exact, ignoreCase = true)) return node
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
