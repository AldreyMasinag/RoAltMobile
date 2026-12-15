package com.roalt.mobile

import android.app.ActivityOptions
import android.content.Intent
import android.graphics.Rect
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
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
            text = "RoALT Mobile — Multi-Window Edition"
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
        }
        serviceStatusText = TextView(this).apply {
            textSize = 14f
            setPadding(0, 8, 0, 20)
        }
        root.addView(title)
        root.addView(serviceStatusText)

        // Setup Buttons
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

        // Automation & Floating Controls Card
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
            text = "Force Open in Floating / Grid Windows"
            isChecked = repo.floatingModeEnabled
            setOnCheckedChangeListener { _, checked -> repo.floatingModeEnabled = checked }
        }

        val rejoinSwitch = MaterialSwitch(this).apply {
            text = "Auto-Rejoin Watcher (All Floating Windows)"
            isChecked = repo.rejoinEnabled
            setOnCheckedChangeListener { _, checked -> repo.rejoinEnabled = checked }
        }

        val afkSwitch = MaterialSwitch(this).apply {
            text = "Anti-AFK Tapper (All Windows Every ${repo.antiAfkIntervalSec}s)"
            isChecked = repo.antiAfkEnabled
            setOnCheckedChangeListener { _, checked -> repo.antiAfkEnabled = checked }
        }

        // Batch Launch Row: 2, 3, or All 4
        val batchLabel = TextView(this).apply {
            text = "Multi-Client Batch Launch:"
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

        // 4 Client Slots Section
        val slotsHeader = TextView(this).apply {
            text = "Client Slots (Tap Configure to Pick Installed Cloner)"
            textSize = 17f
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
            "Watcher Status: ACTIVE (Auto-Opening Roblox & Watching All Windows)"
        } else {
            "Watcher Status: OFF — Tap Button 1 above to enable Accessibility Service"
        }
        renderSlots()
    }

    private fun launchBatchClients(count: Int) {
        val slots = repo.getAllSlots().take(count)
        Toast.makeText(this, "Launching $count clients in floating grid...", Toast.LENGTH_SHORT).show()

        lifecycleScope.launch {
            for (slot in slots) {
                repo.activeSlotIndex = slot.index
                renderSlots()
                launchClientSlot(slot, count)
                // Give Parallel Space 3.5 seconds to open and auto-click Roblox before launching next
                delay(3500L)
            }
        }
    }

    private fun computeFloatingBounds(slotIndex: Int, totalCount: Int): Rect {
        val dm = resources.displayMetrics
        val w = dm.widthPixels
        val h = dm.heightPixels
        val pad = 16

        return if (totalCount <= 2) {
            // Side-by-side floating halves
            if (slotIndex % 2 == 0) {
                Rect(pad, pad * 3, (w / 2) - pad, h - pad * 3)
            } else {
                Rect((w / 2) + pad, pad * 3, w - pad, h - pad * 3)
            }
        } else {
            // 2x2 Quadrant Floating Grid for 3 or 4 clients
            val col = slotIndex % 2
            val row = slotIndex / 2
            val left = if (col == 0) pad else (w / 2) + pad
            val right = if (col == 0) (w / 2) - pad else w - pad
            val top = if (row == 0) pad * 2 else (h / 2) + pad
            val bottom = if (row == 0) (h / 2) - pad else h - pad * 2
            Rect(left, top, right, bottom)
        }
    }

    private fun launchClientSlot(slot: ClientSlot, totalCount: Int = 2) {
        val isCloner = slot.packageName in RoAltAccessibilityService.CLONER_PACKAGES ||
            slot.packageName != "com.roblox.client"

        if (isCloner) {
            // Tell Accessibility Service to watch Parallel Space and tap "Roblox" automatically
            repo.parallelAutoOpenUntil = System.currentTimeMillis() + 15_000L
        }

        val intent: Intent? = if (slot.packageName == "com.roblox.client" && slot.placeId.isNotBlank()) {
            Intent(Intent.ACTION_VIEW, Uri.parse("roblox://placeId=${slot.placeId}")).apply {
                setPackage("com.roblox.client")
            }
        } else {
            packageManager.getLaunchIntentForPackage(slot.packageName)
        }

        if (intent == null) {
            Toast.makeText(
                this,
                "App '${slot.packageName}' not installed. Tap Configure -> Pick Installed App.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        if (repo.floatingModeEnabled) {
            intent.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
            val bounds = computeFloatingBounds(slot.index, totalCount)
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

            val details = TextView(this).apply {
                text = buildString {
                    append("Account: ${slot.username}")
                    if (slot.userId > 0) append(" (ID: ${slot.userId} | Robux: ${slot.robux})")
                    append("\nContainer: ${slot.packageName}")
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
                    launchClientSlot(slot, 2)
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
            hint = "Package Name (e.g., com.lbe.parallel.intl)"
            setText(slot.packageName)
        }

        val pickPkgBtn = Button(this).apply {
            text = "Pick Installed Roblox / Cloner App"
            setOnClickListener {
                val candidates = listOf(
                    "Official Roblox" to "com.roblox.client",
                    "Parallel Space" to "com.lbe.parallel.intl",
                    "Parallel Space (64-bit)" to "com.lbe.parallel.intl.arm64",
                    "Parallel Space Lite" to "com.parallel.space.lite",
                    "Multi Parallel" to "com.excelliance.multiaccounts",
                    "Dual Space" to "com.ludashi.dualspace",
                    "Clone App" to "com.cloneapp.parallelspace.dualspace"
                )
                val installed = candidates.filter { (_, pkg) ->
                    packageManager.getLaunchIntentForPackage(pkg) != null
                }
                if (installed.isEmpty()) {
                    Toast.makeText(this@MainActivity, "No Roblox or Parallel Space packages detected", Toast.LENGTH_SHORT).show()
                } else {
                    val names = installed.map { "${it.first} (${it.second})" }.toTypedArray()
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("Select App Container")
                        .setItems(names) { _, which ->
                            pkgInput.setText(installed[which].second)
                        }
                        .show()
                }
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
                    packageName = pkgInput.text.toString().trim().ifBlank { "com.lbe.parallel.intl" },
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
