package dev.reelguard

/**
 * Use absolute deadlines so a long stream of changes cannot keep postponing a scan.
 * Clicks, tab changes and window transitions may promote a queued low priority scan.
 */
internal object ScanPolicy {
    const val SETTLE_MS = 220L

    // Give the first few navigation nodes time to arrive on a busy device.
    // Never extend the budget for a deep feed or for ordinary scrolling.
    fun expired(elapsed: Long, visited: Int, scrolling: Boolean): Boolean =
        elapsed >= 150 && (scrolling || visited >= 14 || elapsed >= 450)

    // A successful global Back is asynchronous. Repeating it during an exit
    // animation can also close the feed. Retry only a rejected dispatch.
    fun canExit(sent: Boolean, attempts: Int, sinceAction: Long) =
        !sent && attempts < 2 && sinceAction >= 420

    fun vertical(dx: Int, dy: Int, maxX: Int, maxY: Int): Boolean =
        if (dx == 0 && dy == 0) maxY > 0 && maxX <= 0
        else kotlin.math.abs(dy.toLong()) > kotlin.math.abs(dx.toLong())

    // A known list is moving. Defer expensive tree IPC until the scroll settles.
    // A new window, click or tab event always cancels this deferral.
    fun defer(home: Boolean, urgent: Boolean, now: Long, lastVertical: Long): Boolean =
        home && !urgent && now - lastVertical in 0 until SETTLE_MS

    fun deadline(now: Long, previous: Long, urgent: Boolean, scrolling: Boolean): Long {
        val interval = when {
            urgent -> 70L
            scrolling -> 550L
            else -> 300L
        }
        return maxOf(now, previous + interval)
    }
}
