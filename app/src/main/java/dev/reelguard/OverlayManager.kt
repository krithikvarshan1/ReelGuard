package dev.reelguard

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import dev.reelguard.InstagramSelectors.Box
import kotlin.math.abs
import kotlin.math.roundToInt

internal class OverlayManager(
    private val context: Context,
    private val onAttempt: () -> Unit
) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()
    private val windows = mutableMapOf<View, Box>()
    private val tab = View(context).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) onAttempt()
            true
        }
    }
    private var lastCount = -1
    private var fromRight = true
    private val edge = View(context).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        var startX = 0f
        var startY = 0f
        var counted = false
        setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.rawX
                    startY = event.rawY
                    counted = false
                }
                MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                    val travel = (event.rawX - startX) * (if (fromRight) -1 else 1)
                    if (!counted && travel > dp(24) && travel > abs(event.rawY - startY) * 1.35) {
                        counted = true
                        onAttempt()
                    }
                }
            }
            // Android chooses the receiving window at DOWN, before the direction is known.
            true
        }
    }
    private val pill = TextView(context).apply {
        textSize = 13f
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        setPadding(dp(14), dp(6), dp(14), dp(6))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        background = GradientDrawable().apply {
            setColor(Color.rgb(18, 65, 56))
            cornerRadius = dp(28).toFloat()
        }
    }

    fun count(value: Int) {
        if (value == lastCount) return
        lastCount = value
        val display = context.getString(R.string.counter, value)
        if (pill.text != display) pill.text = display
    }

    fun show(screen: Box, result: InstagramSelectors.Result, width: Int, value: Int) {
        if (!Settings.canDrawOverlays(context)) return clear()
        count(value)
        pill.measure(0, 0)
        val left = screen.centerX - pill.measuredWidth / 2
        val top = maxOf(screen.top + dp(6), dp(44))
        place(pill, Box(left, top, left + pill.measuredWidth, top + pill.measuredHeight))
        val target = result.tab?.takeIf {
            it.left >= screen.left && it.right <= screen.right && it.top >= screen.top &&
                it.bottom <= screen.bottom && it.width <= screen.width / 3 &&
                it.height <= screen.height / 6
        }
        place(tab, target)
        if (target == null || result.home == null || !result.homeSelected || width == 0) {
            place(edge, null)
            return
        }
        fromRight = target.centerX > result.home.centerX
        val x = if (fromRight) screen.right - dp(width) else screen.left
        place(edge, Box(x, screen.top + screen.height / 4, x + dp(width),
            screen.top + screen.height * 3 / 4))
    }

    @Suppress("RtlHardcoded")
    private fun place(view: View, box: Box?) {
        if (windows[view] == box) return
        if (box == null) {
            windows.remove(view)
            runCatching { wm.removeViewImmediate(view) }
            return
        }
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        val params = WindowManager.LayoutParams(box.width, box.height,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, flags, PixelFormat.TRANSLUCENT)
        // Accessibility bounds use physical left, even in RTL layouts.
        params.gravity = Gravity.TOP or Gravity.LEFT
        params.x = box.left
        params.y = box.top
        if (view === pill) {
            params.flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            params.alpha = .78f
        }
        try {
            if (windows.containsKey(view)) wm.updateViewLayout(view, params) else wm.addView(view, params)
            windows[view] = box
        } catch (_: WindowManager.BadTokenException) {
            clear()
        } catch (_: SecurityException) {
            clear() // permission can be revoked between check and add
        }
    }

    fun clear() {
        if (windows.isNotEmpty()) windows.keys.toList().forEach { place(it, null) }
    }
}
