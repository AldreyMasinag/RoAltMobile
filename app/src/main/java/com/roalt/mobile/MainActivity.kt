package com.roalt.mobile

import android.app.ActivityOptions
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Rect
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.provider.Settings
import android.text.InputType
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.card.MaterialCardView
import com.google.android.material.materialswitch.MaterialSwitch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    private lateinit var repo: SlotRepository
    private val httpClient = OkHttpClient()
    private lateinit var serviceStatusText: TextView
    private lateinit var clonerStatusText: TextView
    private lateinit var slotsContainer: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = SlotRepository(this)

        val scrollView = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 48, 36, 64)
        }
        scrollView.addView(root)

        val title = TextView(this).apply {
            text = "RoALT Mobile — Single-Tab Split Edition"
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
        }
        serviceStatusText = TextView(this).apply {
            textSize = 14f
            setPadding(0, 8, 0, 16)
        }
        root.addView(title)
        root.addView(serviceStatusText)

        val enableServiceBtn = Button(this).apply {
            text = "1. Enable Accessibility Watcher (Required)"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }
        val devOptionsBtn = Button(this).apply {
            text = "2. Enable Freeform Floating Windows (Dev Options)"
            setOnClickListener {
                try {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                } catch (_: Exception) {
                    startActivity(Intent(Settings.ACTION_SETTINGS))
                }
            }
        }
        root.addView(enableServiceBtn)
        root.addView(devOptionsBtn)

        val clonerCard = MaterialCardView(this).apply {
            radius = 24f
            cardElevation = 4f
            useCompatPadding = true
        }
        val clonerLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 24)
        }
        val clonerTitle = TextView(this).apply {
            text = "Built-In App Cloner"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
        }
        clonerStatusText = TextView(this).apply {
            textSize = 13f
            setPadding(0, 6, 0, 12)
        }
        val createWorkCloneBtn = Button(this).apply {
            text = "Open Built-In Work Profile Clone"
            setOnClickListener { handleBuiltInWorkClone() }
        }
        val assignMainWorkBtn = Button(this).apply {
            text = "Reset Slot 1 = Main Roblox & Slot 2 = Work Clone"
            setOnClickListener {
                val place1 = repo.getSlot(0).placeId
                val s1 = repo.getSlot(0).copy(packageName = "com.roblox.client", placeId = place1)
                val s2 = repo.getSlot(1).copy(packageName = SlotRepository.WORK_PROFILE_ROBLOX, placeId = place1)
                repo.saveSlot(s1)
                repo.saveSlot(s2)
                renderSlots()
                Toast.makeText(
                    this@MainActivity,
                    "Slot 1 = Main Roblox, Slot 2 = Work Profile Clone",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        val systemClonerBtn = Button(this).apply {
            text = "Open System Cloner (Infinix XClone / Dual Apps)"
            setOnClickListener { openSystemCloner() }
        }
        clonerLayout.addView(clonerTitle)
        clonerLayout.addView(clonerStatusText)
        clonerLayout.addView(createWorkCloneBtn)
        clonerLayout.addView(assignMainWorkBtn)
        clonerLayout.addView(systemClonerBtn)
        clonerCard.addView(clonerLayout)
        root.addView(clonerCard)

        val controlsCard = MaterialCardView(this).apply {
            radius = 24f
            cardElevation = 4f
            useCompatPadding = true
        }
        val controlsLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 24)
        }

        val floatingSwitch = MaterialSwitch(this).apply {
            text = "Split-Screen / Adjacent Window Mode"
            isChecked = repo.floatingModeEnabled
            setOnCheckedChangeListener { _, checked -> repo.floatingModeEnabled = checked }
        }

        val rejoinSwitch = MaterialSwitch(this).apply {
            text = "Auto-Rejoin Watcher (All Visible Windows)"
            isChecked = repo.rejoinEnabled
            setOnCheckedChangeListener { _, checked -> repo.rejoinEnabled = checked }
        }

        val afkSwitch = MaterialSwitch(this).apply {
            text = "Anti-AFK Tapper (All Windows Every ${repo.antiAfkIntervalSec}s)"
            isChecked = repo.antiAfkEnabled
            setOnCheckedChangeListener { _, checked -> repo.antiAfkEnabled = checked }
        }

        val batchLabel = TextView(this).apply {
            text = "Multi-Client Batch Launch (Locks Both into 1 Split Tab):"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 16, 0, 8)
        }
        val batchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val launch2Btn = Button(this).apply {
            text = "Launch 2"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { launchBatchClients(2) }
        }
        val launch3Btn = Button(this).apply {
            text = "Launch 3"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { launchBatchClients(3) }
        }
        val launchAllBtn = Button(this).apply {
            text = "Launch All (4)"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f)
            setOnClickListener { launchBatchClients(4) }
        }
        batchRow.addView(launch2Btn)
        batchRow.addView(launch3Btn)
        batchRow.addView(launchAllBtn)

        val queueMacroBtn = Button(this).apply {
            text = "Queue Low-Graphics Macro on Next Launch"
            setOnClickListener {
                repo.pendingLowGraphicsMacro = true
                Toast.makeText(
                    this@MainActivity,
                    "Armed! Launch a client and join a game.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        controlsLayout.addView(floatingSwitch)
        controlsLayout.addView(rejoinSwitch)
        controlsLayout.addView(afkSwitch)
        controlsLayout.addView(batchLabel)
        controlsLayout.addView(batchRow)
        controlsLayout.addView(queueMacroBtn)
        controlsCard.addView(controlsLayout)
        root.addView(controlsCard)

        val slotsHeader = TextView(this).apply {
            text = "Client Slots"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 24, 0, 12)
        }
        root.addView(slotsHeader)

        slotsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        root.addView(slotsContainer)

        setContentView(scrollView)
        renderSlots()
    }

    override fun onResume() {
        super.onResume()
        val running = RoAltAccessibilityService.instance != null
        serviceStatusText.text = if (running) {
            "Watcher Status: ACTIVE (Monitoring All Visible Windows)"
        } else {
            "Watcher Status: OFF — Tap Button 1 above to enable Accessibility Service"
        }

        val workUser = getWorkProfileHandle()
        clonerStatusText.text = if (workUser != null) {
            val launcherApps = getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
            val hasRoblox = launcherApps.getActivityList("com.roblox.client", workUser).isNotEmpty()
            if (hasRoblox) {
                "Work Profile Clone: ACTIVE & READY"
            } else {
                "Work Profile Clone: CREATED — Roblox missing inside Work Profile"
            }
        } else {
            "Work Profile Clone: NOT FOUND — Run ADB setup or use XClone"
        }
        renderSlots()
    }

    private fun getWorkProfileHandle(): UserHandle? {
        val userManager = getSystemService(Context.USER_SERVICE) as UserManager
        val me = Process.myUserHandle()
        return userManager.userProfiles.firstOrNull { it != me }
    }

    private fun handleBuiltInWorkClone() {
        val workUser = getWorkProfileHandle()
        if (workUser == null) {
            Toast.makeText(
                this,
                "Work Profile not found. Create it via ADB or use Infinix XClone below.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val launcherApps = getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
        val robloxActivities = launcherApps.getActivityList("com.roblox.client", workUser)
        if (robloxActivities.isNotEmpty()) {
            repo.workAutoPlayUntil = System.currentTimeMillis() + 20_000L
            launcherApps.startMainActivity(robloxActivities[0].componentName, workUser, null, null)
            return
        }

        val storeActivities = launcherApps.getActivityList("com.android.vending", workUser)
        if (storeActivities.isNotEmpty()) {
            launcherApps.startMainActivity(storeActivities[0].componentName, workUser, null, null)
        } else {
            Toast.makeText(
                this,
                "Open the 'Work' tab in your app drawer to launch cloned Roblox.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun openSystemCloner() {
        val systemPackages = listOf(
            "com.transsion.xclone",
            "com.samsung.android.da.daagent"
        )
        for (pkg in systemPackages) {
            val intent = packageManager.getLaunchIntentForPackage(pkg)
            if (intent != null) {
                startActivity(intent)
                return
            }
        }
        try {
            startActivity(Intent("android.settings.USER_SETTINGS"))
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
            Toast.makeText(this, "Search 'XClone' or 'Dual' in Settings", Toast.LENGTH_LONG).show()
        }
    }

    private fun launchBatchClients(count: Int) {
        val slots = repo.getAllSlots().take(count)

        // Launch Slot 2 (Work Profile / Cloner) first, then dock Slot 1's main AppActivity
        // directly into split-screen WITHOUT roblox:// trampoline so no 2nd fullscreen tab spawns.
        val ordered = if (slots.size >= 2 && slots[0].packageName == "com.roblox.client") {
            listOf(slots[1], slots[0]) + slots.drop(2)
        } else {
            slots
        }

        Toast.makeText(
            this,
            "Docking both clients into split-screen...",
            Toast.LENGTH_SHORT
        ).show()

        lifecycleScope.launch {
            ordered.forEachIndexed { stepIdx, slot ->
                repo.activeSlotIndex = slot.index
                renderSlots()
                val shouldSplit = (stepIdx > 0 && repo.floatingModeEnabled)
                // Pass useDeepLink = false during batch split so singleTask AppActivity docks cleanly
                launchClientSlot(
                    slot = slot,
                    openAdjacent = shouldSplit,
                    useDeepLink = false,
                    slotIdx = slot.index,
                    totalCount = count
                )
                delay(5000L)
            }

            RoAltAccessibilityService.instance?.wakeSplitHalves()

            // Now that Main Roblox is already docked inside the split pane, send Place ID
            // WITHOUT FLAG_ACTIVITY_LAUNCH_ADJACENT so onNewIntent joins inside the split pane
            val mainSlot = slots.firstOrNull { it.packageName == "com.roblox.client" }
            if (mainSlot != null && mainSlot.placeId.isNotBlank()) {
                delay(1500L)
                val joinIntent = Intent(Intent.ACTION_VIEW, Uri.parse("roblox://placeId=${mainSlot.placeId}")).apply {
                    setPackage("com.roblox.client")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                try {
                    startActivity(joinIntent)
                } catch (_: Exception) { }
            }
        }
    }

    private fun computeFloatingBounds(slotIndex: Int, totalCount: Int): Rect {
        val dm = resources.displayMetrics
        val w = dm.widthPixels
        val h = dm.heightPixels
        val pad = 12

        return if (totalCount <= 2) {
            if (slotIndex % 2 == 0) {
                Rect(pad, pad * 2, w - pad, (h / 2) - pad)
            } else {
                Rect(pad, (h / 2) + pad, w - pad, h - pad * 2)
            }
        } else {
            val col = slotIndex % 2
            val row = slotIndex / 2
            val left = if (col == 0) pad else (w / 2) + pad
            val right = if (col == 0) (w / 2) - pad else w - pad
            val top = if (row == 0) pad * 2 else (h / 2) + pad
            val bottom = if (row == 0) (h / 2) - pad else h - pad * 2
            Rect(left, top, right, bottom)
        }
    }

    private fun launchClientSlot(
        slot: ClientSlot,
        openAdjacent: Boolean = false,
        useDeepLink: Boolean = true,
        slotIdx: Int = slot.index,
        totalCount: Int = 2
    ) {
        if (slot.packageName == SlotRepository.WORK_PROFILE_ROBLOX) {
            val workUser = getWorkProfileHandle()
            if (workUser == null) {
                Toast.makeText(
                    this,
                    "Work Profile not found! Recreate it via ADB or pick XClone.",
                    Toast.LENGTH_LONG
                ).show()
                return
            }
            val launcherApps = getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
            val activities = launcherApps.getActivityList("com.roblox.client", workUser)
            if (activities.isEmpty()) {
                Toast.makeText(this, "Roblox is not installed inside the Work Profile.", Toast.LENGTH_LONG).show()
                return
            }
            repo.workAutoPlayUntil = System.currentTimeMillis() + 20_000L
            try {
                launcherApps.startMainActivity(activities[0].componentName, workUser, null, null)
            } catch (e: Exception) {
                Toast.makeText(this, "Failed to start Work Roblox: ${e.message}", Toast.LENGTH_LONG).show()
            }
            return
        }

        val isCloner = slot.packageName in RoAltAccessibilityService.CLONER_PACKAGES ||
            slot.packageName != "com.roblox.client"

        if (isCloner) {
            repo.parallelAutoOpenUntil = System.currentTimeMillis() + 15_000L
            repo.workAutoPlayUntil = System.currentTimeMillis() + 25_000L
        }

        val intent: Intent? = if (useDeepLink && slot.packageName == "com.roblox.client" && slot.placeId.isNotBlank()) {
            Intent(Intent.ACTION_VIEW, Uri.parse("roblox://placeId=${slot.placeId}")).apply {
                setPackage("com.roblox.client")
            }
        } else {
            packageManager.getLaunchIntentForPackage(slot.packageName)
        }

        if (intent == null) {
            Toast.makeText(
                this,
                "App '${slot.packageName}' not installed. Tap Configure -> Pick Container.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

        if (openAdjacent) {
            intent.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
            val bounds = computeFloatingBounds(slotIdx, totalCount)
            val options = ActivityOptions.makeBasic().setLaunchBounds(bounds)
            try {
                startActivity(intent, options.toBundle())
                return
            } catch (_: Exception) { }
        }

        try {
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "Failed to launch ${slot.label}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun renderSlots() {
        slotsContainer.removeAllViews()
        val activeIdx = repo.activeSlotIndex

        for (slot in repo.getAllSlots()) {
            val card = MaterialCardView(this).apply {
                radius = 24f
                cardElevation = 4f
                useCompatPadding = true
            }
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(32, 24, 32, 24)
            }

            val isActive = slot.index == activeIdx
            val header = TextView(this).apply {
                text = "${slot.label}${if (isActive) "  [LAST LAUNCHED]" else ""}"
                textSize = 16f
                setTypeface(null, Typeface.BOLD)
            }

            val containerLabel = if (slot.packageName == SlotRepository.WORK_PROFILE_ROBLOX) {
                "Built-In Work Profile Clone (Official Roblox)"
            } else {
                slot.packageName
            }

            val details = TextView(this).apply {
                text = buildString {
                    append("Account: ${slot.username}")
                    if (slot.userId > 0) append(" (ID: ${slot.userId} | Robux: ${slot.robux})")
                    append("\nContainer: $containerLabel")
                    append("\nPlace ID: ${slot.placeId.ifBlank { "Not set (opens lobby)" }}")
                }
                textSize = 13f
                setPadding(0, 8, 0, 16)
            }

            val btnRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }

            val launchBtn = Button(this).apply {
                text = "Launch"
                setOnClickListener {
                    repo.activeSlotIndex = slot.index
                    renderSlots()
                    launchClientSlot(slot, openAdjacent = false, useDeepLink = true)
                }
            }

            val editBtn = Button(this).apply {
                text = "Configure"
                setOnClickListener { showEditSlotDialog(slot) }
            }

            btnRow.addView(launchBtn)
            btnRow.addView(editBtn)

            box.addView(header)
            box.addView(details)
            box.addView(btnRow)
            card.addView(box)
            slotsContainer.addView(card)
        }
    }

    private fun showEditSlotDialog(slot: ClientSlot) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 8)
        }

        val labelInput = EditText(this).apply {
            hint = "Slot Label (e.g., Alt 1 - Farm)"
            setText(slot.label)
        }

        val placeInput = EditText(this).apply {
            hint = "Place ID (e.g., 2753915549)"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(slot.placeId)
        }

        val pkgInput = EditText(this).apply {
            hint = "Package Name"
            setText(slot.packageName)
        }

        val pickPkgBtn = Button(this).apply {
            text = "Pick Built-In Clone or Installed App"
            setOnClickListener {
                val options = mutableListOf(
                    "Official Roblox (Main)" to "com.roblox.client",
                    "Built-In Work Profile Clone" to SlotRepository.WORK_PROFILE_ROBLOX
                )
                val externalCloners = listOf(
                    "Parallel Space" to "com.lbe.parallel.intl",
                    "Parallel Space (64-bit)" to "com.lbe.parallel.intl.arm64",
                    "Parallel Space Lite" to "com.parallel.space.lite",
                    "Multi Parallel" to "com.excelliance.multiaccounts",
                    "Dual Space" to "com.ludashi.dualspace"
                )
                for (item in externalCloners) {
                    if (packageManager.getLaunchIntentForPackage(item.second) != null) {
                        options.add(item)
                    }
                }
                val names = options.map { it.first }.toTypedArray()
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Select App Container")
                    .setItems(names) { _, which ->
                        pkgInput.setText(options[which].second)
                    }
                    .show()
            }
        }

        val cookieInput = EditText(this).apply {
            hint = "Optional .ROBLOSECURITY cookie"
            setText(slot.cookie)
        }

        layout.addView(labelInput)
        layout.addView(placeInput)
        layout.addView(pkgInput)
        layout.addView(pickPkgBtn)
        layout.addView(cookieInput)

        AlertDialog.Builder(this)
            .setTitle("Configure ${slot.label}")
            .setView(layout)
            .setPositiveButton("Save & Verify") { _, _ ->
                val updated = slot.copy(
                    label = labelInput.text.toString().ifBlank { "Client #${slot.index + 1}" },
                    placeId = placeInput.text.toString().trim(),
                    packageName = pkgInput.text.toString().trim().ifBlank { "com.roblox.client" },
                    cookie = cookieInput.text.toString().trim()
                )
                repo.saveSlot(updated)
                renderSlots()

                if (updated.cookie.isNotBlank()) {
                    verifyCookieAndRefresh(updated)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun verifyCookieAndRefresh(slot: ClientSlot) {
        lifecycleScope.launch {
            val info = withContext(Dispatchers.IO) {
                try {
                    val req = Request.Builder()
                        .url("https://users.roblox.com/v1/users/authenticated")
                        .addHeader("Cookie", ".ROBLOSECURITY=${slot.cookie}")
                        .build()

                    val body = httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@withContext null
                        resp.body?.string() ?: return@withContext null
                    }
                    val json = JSONObject(body)
                    val id = json.getLong("id")
                    val name = json.getString("name")

                    val robuxReq = Request.Builder()
                        .url("https://economy.roblox.com/v1/users/$id/currency")
                        .addHeader("Cookie", ".ROBLOSECURITY=${slot.cookie}")
                        .build()

                    val robux = httpClient.newCall(robuxReq).execute().use { resp ->
                        if (resp.isSuccessful) {
                            JSONObject(resp.body?.string() ?: "{}").optInt("robux", 0)
                        } else 0
                    }
                    Triple(id, name, robux)
                } catch (_: Exception) {
                    null
                }
            }

            if (info != null) {
                repo.saveSlot(
                    slot.copy(
                        userId = info.first,
                        username = info.second,
                        robux = info.third
                    )
                )
                renderSlots()
                Toast.makeText(this@MainActivity, "Verified ${info.second}", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this@MainActivity, "Cookie invalid or expired", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
