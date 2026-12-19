@file:Suppress("DEPRECATION")

package dev.reelguard

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.Build
import android.os.Process
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import dev.reelguard.InstagramSelectors.Box
import java.util.concurrent.Executors

class ReelGuardService : AccessibilityService() {
    companion object {
        internal var foreground = false
            private set
        internal var connected = false
            private set
    }

    private val store by lazy { GuardStore(this) }
    private val unlock by lazy { UnlockManager(store) }
    private val instagram by lazy { getString(R.string.instagram_package) }
    private val overlays by lazy { OverlayManager(this, ::record) }
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { task ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            task.run()
        }, "ReelGuard-reader")
    }
    private val power by lazy { getSystemService(PowerManager::class.java) }
    private var scanning = false
    private var pendingAt = Long.MAX_VALUE
    private var eventClass = ""
    @Volatile private var generation = 0
    private var lastScan = -2000L
    private var lastScroll = -2000L
    private var lastVertical = -2000L
    private var lastEvent = -2000L
    private var homeVisible = false
    private var urgentPending = false
    private var lastAction = -2000L
    private var attempts = 0
    private var exitSent = false
    private var clearSince = -1L
    private var paused = false
    private var active = false
    private val accessChange = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == GuardStore.CONSENT || key == GuardStore.OVERLAYS) {
            refreshAccess()
        }
    }

    private fun refreshAccess() {
        active = connected && store.consented
        if (!active) {
            // Cancel queued work and invalidate any in-flight snapshot before returning.
            leave()
        } else {
            if (!store.overlaysEnabled) overlays.clear()
            schedule(urgent = true)
        }
    }

    override fun onServiceConnected() {
        connected = true
        store.prefs.registerOnSharedPreferenceChangeListener(accessChange)
        ProtectionMonitor.check(this)
        if (!foreground) store.leave()
        refreshAccess()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (!active || event.packageName?.toString() != instagram) return
        val kind = event.eventType
        if (kind == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
            eventClass = event.className?.toString().orEmpty()
        val now = SystemClock.uptimeMillis()
        lastEvent = now
        var urgent = kind == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            kind == AccessibilityEvent.TYPE_VIEW_SELECTED || kind == AccessibilityEvent.TYPE_VIEW_CLICKED
        if (kind == AccessibilityEvent.TYPE_VIEW_SCROLLED) {
            val dx = if (Build.VERSION.SDK_INT >= 28) event.scrollDeltaX else 0
            val dy = if (Build.VERSION.SDK_INT >= 28) event.scrollDeltaY else 0
            lastScroll = now
            if (ScanPolicy.vertical(dx, dy, event.maxScrollX, event.maxScrollY)) lastVertical = now
            else if (dx != 0 && now - lastVertical < ScanPolicy.SETTLE_MS) urgent = true
        }
        if (urgent) lastVertical = -2000L
        schedule(urgent)
    }

    // All scheduling state is main-thread confined. Only one reader task and one
    // pending deadline can exist, even during flings and rapid layout changes.
    private fun schedule(urgent: Boolean = false) {
        if (!active || paused) return
        val now = SystemClock.uptimeMillis()
        urgentPending = urgentPending || urgent
        val settle = ScanPolicy.defer(homeVisible, urgentPending, now, lastVertical)
        val at = if (settle) lastVertical + ScanPolicy.SETTLE_MS
            else ScanPolicy.deadline(now, lastScan, urgentPending, now - lastScroll < 250)
        if (at == pendingAt || (!settle && at > pendingAt)) return
        pendingAt = at
        if (!scanning) {
            main.removeCallbacks(inspect)
            main.postAtTime(inspect, at)
        }
    }

    private val inspect = Runnable {
        pendingAt = Long.MAX_VALUE
        urgentPending = false
        if (active && !scanning) inspectWindow()
    }

    // Only Instagram events are subscribed. While active, probe the root package
    // without walking its descendants. Stop completely on exit or screen off.
    private val watchdog = object : Runnable {
        override fun run() {
            if (!foreground || !active || scanning) return
            if (paused && unlock.state().phase != Phase.PAUSED) {
                paused = false
                schedule(urgent = true)
                return
            }
            // A fresh event from the filtered package already indicates activity.
            // Recheck quickly after the event stream stops, without polling during motion.
            val age = SystemClock.uptimeMillis() - lastEvent
            if (!paused && age < 170 && attempts == 0) {
                main.postDelayed(this, 200 - age)
                return
            }
            val token = generation
            worker.execute {
                val root = activeRoot(probe = true)
                val present = root != null
                root?.recycle()
                main.post {
                    if (token != generation || !active || scanning) return@post
                    if (!present) leave()
                    else if (attempts == 1 && !exitSent) schedule()
                    else armWatchdog()
                }
            }
        }
    }

    private fun armWatchdog() {
        main.removeCallbacks(watchdog)
        main.postDelayed(watchdog, if (paused) 900 else 200)
    }

    private fun activeRoot(probe: Boolean = false): AccessibilityNodeInfo? {
        if (!store.consented || !power.isInteractive) return null
        val root = try {
            if (probe && Build.VERSION.SDK_INT >= 33) getRootInActiveWindow(0)
            else rootInActiveWindow
        } catch (_: IllegalStateException) { null } ?: return null
        if (root.packageName?.toString() == instagram) return root
        root.recycle()
        return null
    }

    private fun inspectWindow() {
        lastScan = SystemClock.uptimeMillis()
        val scrolling = lastScan - lastScroll < 250
        val type = eventClass
        eventClass = ""
        val token = generation
        scanning = true
        main.removeCallbacks(watchdog)
        worker.execute {
            val root = activeRoot()
            val window = root?.windowId
            val isPaused = root != null && unlock.state().phase == Phase.PAUSED
            val snapshot = try {
                if (root == null || isPaused) null else readWindow(root, type, token, scrolling)
            } catch (_: IllegalStateException) {
                null // A virtual view disappeared during traversal.
            } finally { root?.recycle() }
            // Recheck the foreground after IPC, before any action or overlay.
            val current = if (window != null && token == generation) activeRoot(probe = true) else null
            val same = current != null && current.windowId == window
            current?.recycle()
            main.post {
                scanning = false
                try {
                    if (!active || token != generation || !store.consented) return@post
                    if (current == null) return@post leave()
                    if (!foreground) {
                        foreground = true
                        store.enter()
                    }
                    paused = isPaused
                    if (paused) {
                        overlays.clear()
                        pendingAt = Long.MAX_VALUE
                        attempts = 0
                        exitSent = false
                    } else if (!same) {
                        overlays.clear()
                        schedule(urgent = true)
                    } else if (snapshot != null) respond(snapshot)
                    else overlays.clear()
                    armWatchdog()
                } finally {
                    snapshot?.home?.recycle()
                    if (pendingAt != Long.MAX_VALUE && active) {
                        main.removeCallbacks(inspect)
                        main.postAtTime(inspect, pendingAt)
                    }
                }
            }
        }
    }

    private data class Snapshot(val screen: Box, val result: InstagramSelectors.Result,
                                val home: AccessibilityNodeInfo?)

    private fun readWindow(root: AccessibilityNodeInfo, type: String, token: Int, scrolling: Boolean): Snapshot? {
        val rect = Rect()
        fun bounds(node: AccessibilityNodeInfo): Box {
            node.getBoundsInScreen(rect)
            return Box(rect.left, rect.top, rect.right, rect.bottom)
        }
        val screen = bounds(root)
        if (screen.width <= 0 || screen.height <= 0) return null
        val scan = InstagramSelectors.Scan(screen, type)
        var remaining = 350
        val started = SystemClock.uptimeMillis()
        fun finished() = remaining <= 0 || token != generation || scan.decisive ||
            ScanPolicy.expired(SystemClock.uptimeMillis() - started, 350 - remaining, scrolling)
        var home: AccessibilityNodeInfo? = null
        fun visit(node: AccessibilityNodeInfo, parent: InstagramSelectors.Parent, depth: Int,
                  ancestor: AccessibilityNodeInfo?) {
            remaining--
            if (depth > 36 || node.packageName?.toString() != instagram) return
            var state = parent
            var button = ancestor
            if (node.isVisibleToUser) {
                val box = bounds(node)
                val id = node.viewIdResourceName.orEmpty().substringAfterLast('/')
                val label = if (node.isPassword || node.isEditable) "" else
                    node.contentDescription?.takeIf { it.length <= 100 }?.toString().orEmpty()
                val clazz = node.className?.toString().orEmpty()
                state = scan.visit(id, label, clazz, box, node.isClickable, node.isSelected, parent)
                if (state.button == box && node.isClickable) button = node
                if (button != null && home == null && scan.homeBounds == state.button &&
                    trustedHome(button))
                    home = AccessibilityNodeInfo.obtain(button)
            }
            // Later siblings often include navigation or the frontmost viewer.
            for (i in node.childCount - 1 downTo 0) {
                if (finished()) break
                val child = node.getChild(i) ?: continue
                try { visit(child, state, depth + 1, button) } finally { child.recycle() }
            }
        }
        try {
            visit(root, InstagramSelectors.Parent(), 0, null)
            return Snapshot(screen, scan.result(), home)
        } catch (error: RuntimeException) {
            home?.recycle()
            throw error
        }
    }

    private fun trustedHome(node: AccessibilityNodeInfo): Boolean {
        val resource = node.viewIdResourceName ?: return false
        return node.isClickable && node.isVisibleToUser && node.packageName?.toString() == instagram &&
            resource.startsWith("$instagram:id/") && InstagramSelectors.isHomeId(resource.substringAfterLast('/'))
    }

    private fun respond(snapshot: Snapshot) {
        val now = SystemClock.uptimeMillis()
        val result = snapshot.result
        homeVisible = !result.viewer && result.homeSelected && result.tab != null
        if (!result.viewer) {
            if (clearSince < 0) clearSince = now
            if (now - clearSince > 250 || now - lastAction > 900) {
                attempts = 0
                exitSent = false
            }
            if (store.overlaysEnabled) overlays.show(snapshot.screen, result, store.edgeDp, store.session)
            else overlays.clear()
            return
        }
        overlays.clear()
        if (clearSince >= 0 && now - clearSince > 250) {
            attempts = 0
            exitSent = false
        }
        clearSince = -1
        // One count per encounter. Bound retries so a stale selector cannot loop Back.
        if (!ScanPolicy.canExit(exitSent, attempts, now - lastAction)) return
        val clicked = !result.homeSelected && snapshot.home?.refresh() == true && trustedHome(snapshot.home) &&
            snapshot.home.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        exitSent = clicked || performGlobalAction(GLOBAL_ACTION_BACK)
        lastAction = now
        if (exitSent) record()
        attempts++
    }

    private fun record() {
        store.record()
        overlays.count(store.session)
    }

    private fun leave() {
        generation++
        paused = false
        homeVisible = false
        urgentPending = false
        lastVertical = -2000L
        pendingAt = Long.MAX_VALUE
        main.removeCallbacks(inspect)
        main.removeCallbacks(watchdog)
        overlays.clear()
        if (foreground) store.leave()
        foreground = false
        attempts = 0
        exitSent = false
        clearSince = -1
        eventClass = ""
    }

    override fun onInterrupt() = leave()

    private fun disconnect() {
        store.prefs.unregisterOnSharedPreferenceChangeListener(accessChange)
        active = false
        connected = false
        leave()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        disconnect()
        ProtectionMonitor.check(this)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        disconnect()
        worker.shutdown()
        super.onDestroy()
    }
}
