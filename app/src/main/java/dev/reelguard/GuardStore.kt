package dev.reelguard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.SystemClock
import android.provider.Settings
import java.time.LocalDate

internal class GuardStore(context: Context, private val clock: (() -> Moment)? = null) {
    val prefs: SharedPreferences = context.getSharedPreferences("guard", Context.MODE_PRIVATE)
    private val boot = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    fun now() = clock?.invoke() ?: Moment(System.currentTimeMillis(), SystemClock.elapsedRealtime(), boot)

    val edgeDp get() = prefs.getInt("edge", 8).coerceIn(0, 24)

    // Old installations must see the disclosure before their first scan too.
    val consented get() = prefs.contains("hash") && prefs.getBoolean(CONSENT, false)
    val overlaysEnabled get() = consented && prefs.getBoolean(OVERLAYS, false)

    fun setAccess(agree: Boolean, overlays: Boolean) {
        val enabled = agree && prefs.contains("hash")
        prefs.edit().putBoolean(CONSENT, enabled).putBoolean(OVERLAYS, enabled && overlays).apply()
    }

    // Only internal event labels are stored. No credentials, node data or messages.
    val history get() = prefs.getString("history", "").orEmpty().lineSequence()
        .filter { it.isNotEmpty() }.toList()

    fun log(event: String) = synchronized(historyLock) {
        val entries = listOf("${System.currentTimeMillis()}|$event") + history.take(99)
        prefs.edit().putString("history", entries.joinToString("\n")).apply()
    }

    companion object {
        private val historyLock = Any()
        const val CONSENT = "accessibilityConsentV1"
        const val OVERLAYS = "touchOverlays"
    }

    val session get() = prefs.getInt("session", 0)
    val today get() = total(LocalDate.now().toEpochDay())
    private fun total(day: Long) =
        if (prefs.getLong("day", -1) == day) prefs.getInt("today", 0) else 0

    fun enter() {
        val count = restoredCount(session, prefs.moment("left"), now())
        prefs.edit().putInt("session", count).remove("left").apply()
    }

    fun leave() {
        // Repeated background notifications must never extend the previous session.
        if (!prefs.contains("left")) prefs.edit().putMoment("left", now()).apply()
    }

    fun record() {
        val day = LocalDate.now().toEpochDay()
        prefs.edit().putLong("day", day).putInt("today", total(day) + 1)
            .putInt("session", session + 1).apply()
    }
}

internal fun SharedPreferences.moment(key: String): Moment? =
    if (!contains(key)) null else Moment(
        getLong(key, 0), getLong(key + "_elapsed", 0), getInt(key + "_boot", -1)
    )

internal fun SharedPreferences.Editor.putMoment(key: String, time: Moment): SharedPreferences.Editor =
    putLong(key, time.wall).putLong(key + "_elapsed", time.elapsed).putInt(key + "_boot", time.boot)

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val store = GuardStore(context)
        if (intent.action == Intent.ACTION_BOOT_COMPLETED && !ReelGuardService.foreground) store.leave()
        if (!store.prefs.contains("hash")) return
        if (intent.action == Intent.ACTION_TIME_CHANGED || intent.action == Intent.ACTION_TIMEZONE_CHANGED) {
            store.log("System time or time zone changed")
        }
        UnlockManager(store).state()
        ProtectionMonitor.schedule(context)
        ProtectionMonitor.check(context)
    }
}
