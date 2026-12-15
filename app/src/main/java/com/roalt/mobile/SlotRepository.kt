package com.roalt.mobile

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

data class ClientSlot(
    val index: Int,
    val label: String,
    val cookie: String,
    val username: String,
    val userId: Long,
    val robux: Int,
    val placeId: String,
    val packageName: String
)

class SlotRepository(context: Context) {

    companion object {
        const val WORK_PROFILE_ROBLOX = "work_profile:com.roblox.client"
    }

    private val prefs: SharedPreferences = createSecurePrefs(context.applicationContext)

    private fun createSecurePrefs(appContext: Context): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()

            EncryptedSharedPreferences.create(
                appContext,
                "roalt_slots_vault",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Exception) {
            appContext.getSharedPreferences("roalt_slots_fallback", Context.MODE_PRIVATE)
        }
    }

    fun getSlot(index: Int): ClientSlot {
        val defaultPkg = when (index) {
            0 -> "com.roblox.client"
            1 -> WORK_PROFILE_ROBLOX
            2 -> "com.lbe.parallel.intl"
            else -> "com.excelliance.multiaccounts"
        }
        return ClientSlot(
            index = index,
            label = prefs.getString("slot_${index}_label", "Client #${index + 1}") ?: "Client #${index + 1}",
            cookie = prefs.getString("slot_${index}_cookie", "") ?: "",
            username = prefs.getString("slot_${index}_username", "Not verified") ?: "Not verified",
            userId = prefs.getLong("slot_${index}_userid", 0L),
            robux = prefs.getInt("slot_${index}_robux", 0),
            placeId = prefs.getString("slot_${index}_placeid", "") ?: "",
            packageName = prefs.getString("slot_${index}_pkg", defaultPkg) ?: defaultPkg
        )
    }

    fun getAllSlots(): List<ClientSlot> = (0 until 4).map { getSlot(it) }

    fun saveSlot(slot: ClientSlot) {
        prefs.edit()
            .putString("slot_${slot.index}_label", slot.label)
            .putString("slot_${slot.index}_cookie", slot.cookie)
            .putString("slot_${slot.index}_username", slot.username)
            .putLong("slot_${slot.index}_userid", slot.userId)
            .putInt("slot_${slot.index}_robux", slot.robux)
            .putString("slot_${slot.index}_placeid", slot.placeId)
            .putString("slot_${slot.index}_pkg", slot.packageName)
            .apply()
    }

    var activeSlotIndex: Int
        get() = prefs.getInt("active_slot_index", 0)
        set(value) = prefs.edit().putInt("active_slot_index", value.coerceIn(0, 3)).apply()

    var floatingModeEnabled: Boolean
        get() = prefs.getBoolean("floating_mode_enabled", true)
        set(value) = prefs.edit().putBoolean("floating_mode_enabled", value).apply()

    var rejoinEnabled: Boolean
        get() = prefs.getBoolean("rejoin_enabled", true)
        set(value) = prefs.edit().putBoolean("rejoin_enabled", value).apply()

    var antiAfkEnabled: Boolean
        get() = prefs.getBoolean("antiafk_enabled", true)
        set(value) = prefs.edit().putBoolean("antiafk_enabled", value).apply()

    var antiAfkIntervalSec: Int
        get() = prefs.getInt("antiafk_interval_sec", 60)
        set(value) = prefs.edit().putInt("antiafk_interval_sec", value.coerceIn(10, 600)).apply()

    var pendingLowGraphicsMacro: Boolean
        get() = prefs.getBoolean("pending_low_gfx_macro", false)
        set(value) = prefs.edit().putBoolean("pending_low_gfx_macro", value).apply()

    var parallelAutoOpenUntil: Long
        get() = prefs.getLong("parallel_auto_open_until", 0L)
        set(value) = prefs.edit().putLong("parallel_auto_open_until", value).apply()

    var workAutoPlayUntil: Long
        get() = prefs.getLong("work_auto_play_until", 0L)
        set(value) = prefs.edit().putLong("work_auto_play_until", value).apply()
}
