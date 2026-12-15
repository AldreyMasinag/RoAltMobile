package com.roalt.mobile

import android.content.Intent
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
            text = "RoALT Mobile — Parallel Space Edition"
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
        }
        serviceStatusText = TextView(this).apply {
            textSize = 14f
            setPadding(0, 8, 0, 24)
        }
        root.addView(title)
        root.addView(serviceStatusText)

        val enableServiceBtn = Button(this).apply {
            text = "1. Enable Accessibility Watcher (Required)"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }
        root.addView(enableServiceBtn)

        val controlsCard = MaterialCardView(this).apply {
            radius = 24f
            cardElevation = 4f
            useCompatPadding = true
        }
        val controlsLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 28, 32, 28)
        }

        val rejoinSwitch = MaterialSwitch(this).apply {
            text = "Auto-Rejoin Watcher (Disconnect / Error 277)"
            isChecked = repo.rejoinEnabled
            setOnCheckedChangeListener { _, checked -> repo.rejoinEnabled = checked }
        }

        val afkSwitch = MaterialSwitch(this).apply {
            text = "Anti-AFK Tapper (Every ${repo.antiAfkIntervalSec}s)"
            isChecked = repo.antiAfkEnabled
            setOnCheckedChangeListener { _, checked -> repo.antiAfkEnabled = checked }
        }

        val queueMacroBtn = Button(this).apply {
            text = "Queue Low-Graphics Macro on Next Launch"
            setOnClickListener {
                repo.pendingLowGraphicsMacro = true
                Toast.makeText(
                    this@MainActivity,
                    "Armed! Launch any client below and join a game.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        controlsLayout.addView(rejoinSwitch)
        controlsLayout.addView(afkSwitch)
        controlsLayout.addView(queueMacroBtn)
        controlsCard.addView(controlsLayout)
        root.addView(controlsCard)

        val slotsHeader = TextView(this).apply {
            text = "Parallel Space Client Slots (4 Clients)"
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 28, 0, 12)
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
            "Watcher Status: ACTIVE (Monitoring Roblox & Parallel Space)"
        } else {
            "Watcher Status: OFF — Tap button below to enable Accessibility Service"
        }
        renderSlots()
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
                text = "${slot.label}${if (isActive) "  [ACTIVE WATCH SLOT]" else ""}"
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
                    launchClientSlot(slot)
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

    private fun launchClientSlot(slot: ClientSlot) {
        if (slot.packageName == "com.roblox.client" && slot.placeId.isNotBlank()) {
            val deepLink = Intent(Intent.ACTION_VIEW, Uri.parse("roblox://placeId=${slot.placeId}")).apply {
                setPackage("com.roblox.client")
            }
            try {
                startActivity(deepLink)
                return
            } catch (_: Exception) { }
        }

        val intent = packageManager.getLaunchIntentForPackage(slot.packageName)
        if (intent != null) {
            startActivity(intent)
        } else {
            Toast.makeText(
                this,
                "Package '${slot.packageName}' is not installed. Tap Configure to change package.",
                Toast.LENGTH_LONG
            ).show()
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
            hint = "Package (com.lbe.parallel.intl or com.roblox.client)"
            setText(slot.packageName)
        }

        val cookieInput = EditText(this).apply {
            hint = "Optional .ROBLOSECURITY cookie (for Robux/status check)"
            setText(slot.cookie)
        }

        layout.addView(labelInput)
        layout.addView(placeInput)
        layout.addView(pkgInput)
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
