package dev.reelguard

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.abs

internal const val HOUR = 3_600_000L
internal const val INACTIVITY = 300_000L

internal data class Moment(val wall: Long, val elapsed: Long, val boot: Int) {
    // Wall time survives reboot. On the same boot, changing the clock cannot skip the wait.
    fun since(start: Moment): Long =
        if (boot >= 0 && boot == start.boot) elapsed - start.elapsed else wall - start.wall
}

internal enum class Phase { LOCKED, WAITING, READY, PAUSED }
internal data class UnlockState(val phase: Phase, val remaining: Long = 0)

internal data class Night(val start: Int = 22 * 60, val end: Int = 9 * 60,
                          val zone: ZoneId = ZoneId.systemDefault()) {
    init { require(start in 0..1439 && end in 0..1439 && start != end) }
    override fun toString() = "${time(start)}–${time(end)} · ${zone.id}"
    private fun time(minutes: Int) = LocalTime.of(minutes / 60, minutes % 60)

    // Pin the setup zone. Switching the system time zone must not move bedtime.
    fun available(wall: Long): Long {
        val local = Instant.ofEpochMilli(wall).atZone(zone)
        val minute = local.hour * 60 + local.minute
        val sleeping = if (start > end) minute >= start || minute < end else minute in start until end
        if (sleeping) return 0
        val date = if (minute < start) local.toLocalDate() else local.toLocalDate().plusDays(1)
        val bedtime = date.atTime(time(start)).atZone(zone).withLaterOffsetAtOverlap()
        return (bedtime.toInstant().toEpochMilli() - wall).coerceIn(0, HOUR)
    }
}

internal data class Ticket(
    val anchor: Moment,
    val credit: Long = 0,
    val checkpoint: Long = 0,
    val pauseLength: Long = 0
)

internal data class Evaluation(val ticket: Ticket?, val state: UnlockState, val event: String? = null)

internal fun evaluate(ticket: Ticket?, now: Moment, hours: Int, night: Night): Evaluation {
    fun locked(reason: String? = null) = Evaluation(null, UnlockState(Phase.LOCKED), reason)
    if (ticket == null) return locked()
    val anchor = ticket.anchor
    val reboot = anchor.boot != now.boot
    if (now.boot < 0 || (!reboot && now.elapsed < anchor.elapsed))
        return locked("Unverifiable clock · request closed")
    if (reboot && ticket.pauseLength > 0) return locked("Restart · pause ended")
    val elapsed = now.elapsed - anchor.elapsed
    if (!reboot && abs(now.wall - anchor.wall - elapsed) > 120_000L)
        return locked("Clock changed · request closed")
    if (ticket.pauseLength > 0) {
        val left = minOf(ticket.pauseLength - elapsed, night.available(now.wall))
        return if (left <= 0) locked("Pause ended · protection resumed")
        else Evaluation(ticket, UnlockState(Phase.PAUSED, left))
    }
    // Credit only verified uptime. Powered-off time and unobserved time before a
    // reboot cannot be distinguished from a user moving the wall clock forward.
    val target = hours * HOUR
    val progress = minOf(target, if (reboot) ticket.checkpoint + now.elapsed else ticket.credit + elapsed)
    val saved = when {
        reboot -> Ticket(now, progress, progress)
        progress == target || progress - ticket.checkpoint >= 60_000 -> ticket.copy(checkpoint = progress)
        else -> ticket
    }
    val state = if (progress >= target) UnlockState(Phase.READY)
        else UnlockState(Phase.WAITING, target - progress)
    return Evaluation(saved, state, when {
        reboot -> "Wait restored from verified uptime"
        progress == target && ticket.checkpoint < target -> "Wait complete · approval required"
        else -> null
    })
}

internal fun approve(state: UnlockState, now: Moment, night: Night): Ticket? {
    val length = night.available(now.wall)
    if (state.phase != Phase.READY || length == 0L) return null
    return Ticket(now, pauseLength = length)
}

internal fun restoredCount(count: Int, left: Moment?, now: Moment): Int =
    if (left != null && now.since(left) > INACTIVITY) 0 else count

// Five misses start a 30s delay. Subsequent misses double it up to 15 minutes.
// A restart cannot count an untrusted wall-clock jump toward the cooldown.
internal fun retryDelay(failures: Int, last: Moment?, now: Moment): Long {
    if (failures < 5 || last == null) return 0
    val duration = minOf(900_000L, 30_000L shl (failures - 5).coerceAtMost(5))
    val age = if (last.boot == now.boot) now.elapsed - last.elapsed else now.elapsed
    return (duration - age.coerceAtLeast(0)).coerceAtLeast(0)
}
