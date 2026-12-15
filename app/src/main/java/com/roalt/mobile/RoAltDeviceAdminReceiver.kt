package com.roalt.mobile

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.Toast

class RoAltDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onProfileProvisioningComplete(context: Context, intent: Intent) {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val admin = ComponentName(context, RoAltDeviceAdminReceiver::class.java)

        try {
            dpm.setProfileName(admin, "RoALT Clone")
            dpm.setProfileEnabled(admin)
        } catch (_: Exception) { }

        val systemApps = listOf(
            "com.android.vending",
            "com.android.chrome",
            "com.google.android.gms"
        )
        for (pkg in systemApps) {
            try {
                dpm.enableSystemApp(admin, pkg)
            } catch (_: Exception) { }
        }

        Toast.makeText(context, "RoALT Built-In Cloner Ready!", Toast.LENGTH_LONG).show()

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(launchIntent)
    }
}
