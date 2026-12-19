package dev.reelguard

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.view.accessibility.AccessibilityManager

internal object ProtectionMonitor {
    private const val JOB = 48
    private const val CHANNEL = "protection"
    private const val ALERT = 49

    fun schedule(context: Context) {
        val jobs = context.getSystemService(JobScheduler::class.java)
        if (jobs.getPendingJob(JOB) != null) return
        jobs.schedule(JobInfo.Builder(JOB, ComponentName(context, ProtectionCheckJob::class.java))
            .setPeriodic(15 * 60_000L).setPersisted(true).build())
    }

    fun notifications(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java)
        return manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    private fun accessibility(context: Context) =
        context.getSystemService(AccessibilityManager::class.java)
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).any {
                val service = it.resolveInfo.serviceInfo
                service.packageName == context.packageName && service.name == ReelGuardService::class.java.name
            }

    fun check(context: Context, adminOverride: Boolean? = null) {
        val store = GuardStore(context)
        val prefs = store.prefs
        if (!prefs.contains("hash")) return
        val admin = adminOverride ?: GuardAdminReceiver.enabled(context)
        val previouslyActive = prefs.getBoolean("adminActive", false)
        val access = store.consented && accessibility(context)
        val overlays = store.overlaysEnabled
        val alerts = notifications(context)
        val missing = listOfNotNull(
            "Accessibility".takeUnless { access },
            "Touch overlays".takeIf { access && !overlays }
        ).joinToString(", ")
        val previous = prefs.getString("missing", null)
        if (admin != previouslyActive) store.log(if (admin) "Device Admin enabled" else "Device Admin disabled")
        if (previous != missing) store.log(if (missing.isEmpty()) "Required permissions active" else "Missing · $missing")
        if (prefs.contains("alerts") && alerts != prefs.getBoolean("alerts", false))
            store.log(if (alerts) "Reminders allowed" else "Reminders disabled")
        prefs.edit().putBoolean("adminActive", admin).putString("missing", missing)
            .putBoolean("alerts", alerts).apply()

        val manager = context.getSystemService(NotificationManager::class.java)
        if (missing.isEmpty() || !store.consented) manager.cancel(ALERT)
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) return
        if (!alerts) return
        if (admin) manager.cancel(ALERT + 1)
        if (missing.isNotEmpty() || previouslyActive && !admin) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Protection reminders",
                NotificationManager.IMPORTANCE_DEFAULT))
            fun reminder(id: Int, text: String) {
                val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                val alert = Notification.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_status).setContentTitle("ReelGuard protection changed")
                    .setContentText(text).setContentIntent(open).setAutoCancel(true)
                    .setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE).build()
                manager.notify(id, alert)
            }
            // Respect dismissal. Remind again on a new change or the next day.
            val last = prefs.getLong("alertAt", 0)
            val now = System.currentTimeMillis()
            if (store.consented && missing.isNotEmpty() && (previous != missing || now - last >= 24 * HOUR || now < last ||
                    !prefs.getBoolean("sent", false))) {
                reminder(ALERT, "Review access · $missing")
                prefs.edit().putLong("alertAt", now).putBoolean("sent", true).apply()
            }
            if (previouslyActive && !admin) reminder(ALERT + 1, "Optional Device Admin was turned off.")
        }
    }
}

class ProtectionCheckJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        UnlockManager(GuardStore(this)).state()
        ProtectionMonitor.check(this)
        return false
    }

    override fun onStopJob(params: JobParameters) = false
}
