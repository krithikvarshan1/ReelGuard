package dev.reelguard

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.os.Bundle
import java.time.ZoneOffset

/** On-device integration tests using a separate preference file and a deterministic clock. */
class StrictTests : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    override fun onStart() {
        val result = Bundle()
        val testPrefs = targetContext.getSharedPreferences("strict_test_only", Context.MODE_PRIVATE)
        val sandbox = object : ContextWrapper(targetContext) {
            override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = testPrefs
        }
        val code = try {
            check(testPrefs.edit().clear().commit())
            runChecks(sandbox)
            result.putString("stream", "PASS · consent, overlays, credential, wait, approval, lock, history, touch filtering and Keystore")
            Activity.RESULT_OK
        } catch (failure: Throwable) {
            result.putString("stream", failure.stackTraceToString())
            Activity.RESULT_CANCELED
        } finally {
            testPrefs.edit().clear().commit()
        }
        finish(code, result)
    }

    private fun runChecks(context: Context) {
        var time = Moment(12 * HOUR, HOUR, 1)
        fun advance(ms: Long) { time = time.copy(wall = time.wall + ms, elapsed = time.elapsed + ms) }
        val store = GuardStore(context) { time }
        val guard = UnlockManager(store)
        store.setAccess(true, true)
        check(!store.consented && !store.overlaysEnabled)
        val key = "only for emulator tests".toCharArray()
        guard.setup(key, 48, Night(zone = ZoneOffset.UTC))
        check(guard.configured && guard.hours == 48)
        check(!store.consented && !store.overlaysEnabled)
        store.setAccess(true, false)
        check(store.consented && !store.overlaysEnabled)
        store.setAccess(true, true)
        check(GuardStore(context).overlaysEnabled)
        store.setAccess(true, false)
        check(store.consented && !store.overlaysEnabled)
        store.setAccess(true, true)
        check(!store.prefs.all.values.contains(String(key)))
        val salt = android.util.Base64.decode(store.prefs.getString("salt", null), 0)
        val tag = android.util.Base64.decode(store.prefs.getString("hash", null), 0)
        check(store.prefs.getBoolean("deviceBound", false))
        check(!Credential.derive(key, salt).contentEquals(tag))
        check(!guard.changeEdge(0))
        check(guard.submit(key, false) == Outcome.SAVED)
        store.setAccess(false, true)
        check(!store.consented && !store.overlaysEnabled)
        check(guard.state().phase == Phase.WAITING)
        check(guard.submit(key, true) == Outcome.EXPIRED)
        advance(48 * HOUR)
        val reopened = UnlockManager(GuardStore(context) { time })
        check(reopened.state().phase == Phase.READY)
        check(reopened.submit("incorrect".toCharArray(), true) == Outcome.INCORRECT)
        check(reopened.state().phase == Phase.READY)
        advance(10 * HOUR)
        check(reopened.submit(key, true) == Outcome.NIGHT)
        advance(11 * HOUR)
        check(reopened.submit(key, true) == Outcome.SAVED)
        check(guard.state() == UnlockState(Phase.PAUSED, HOUR))
        check(guard.changeEdge(12) && store.edgeDp == 12)
        advance(HOUR)
        check(!guard.changeEdge(0) && guard.state().phase == Phase.LOCKED)
        check(store.history.any { it.contains("Incorrect passphrase") })
        check(store.history.any { it.contains("Second approval") })
        repeat(105) { store.log("Event $it") }
        check(store.history.size == 100 && store.history.first().endsWith("Event 104"))

        val guardTouch = TouchGuard()
        fun rejects(action: Int, flags: Int): Boolean {
            val event = android.view.MotionEvent.obtain(0, 0, action, 1,
                arrayOf(android.view.MotionEvent.PointerProperties().apply { id = 0 }),
                arrayOf(android.view.MotionEvent.PointerCoords()), 0, 0, 1f, 1f, 0, 0, 0, flags)
            return try { guardTouch.rejects(event) } finally { event.recycle() }
        }
        check(rejects(0, android.view.MotionEvent.FLAG_WINDOW_IS_OBSCURED))
        check(rejects(1, 0))
        check(!rejects(0, 0))
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            check(rejects(0, android.view.MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED))
        }
        store.prefs.edit().putInt("failed", 5).putMoment("failure", time).commit()
        check(guard.submit(key, false) == Outcome.THROTTLED)
        advance(30_000)
        check(guard.cooldown() == 0L)
    }
}
