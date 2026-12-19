package dev.reelguard

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent

class GuardAdminReceiver : DeviceAdminReceiver() {
    override fun onEnabled(context: Context, intent: Intent) {
        ProtectionMonitor.check(context, adminOverride = true)
    }

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        GuardStore(context).log("Device Admin deactivation requested")
        return context.getString(R.string.admin_warning)
    }

    override fun onDisabled(context: Context, intent: Intent) {
        // This callback arrives just before the system updates isAdminActive().
        ProtectionMonitor.check(context, adminOverride = false)
    }

    companion object {
        fun component(context: Context) = ComponentName(context, GuardAdminReceiver::class.java)
        fun enabled(context: Context) = context.getSystemService(DevicePolicyManager::class.java)
            ?.isAdminActive(component(context)) == true
    }
}
