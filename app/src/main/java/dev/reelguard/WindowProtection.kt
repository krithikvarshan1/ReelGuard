package dev.reelguard

import android.os.Build
import android.view.MotionEvent
import android.view.Window
import android.view.WindowManager

internal fun Window.protect() {
    addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    if (Build.VERSION.SDK_INT >= 31) setHideOverlayWindows(true)
}

/** Reject a tainted gesture through its final UP, even if the overlay disappears. */
internal class TouchGuard {
    private var blocked = false

    fun rejects(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) blocked = false
        val flags = event.flags
        if (flags and MotionEvent.FLAG_WINDOW_IS_OBSCURED != 0 ||
            (Build.VERSION.SDK_INT >= 29 && flags and MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED != 0))
            blocked = true
        return blocked
    }
}
