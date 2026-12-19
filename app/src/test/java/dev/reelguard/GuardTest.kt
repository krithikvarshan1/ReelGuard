package dev.reelguard

import dev.reelguard.InstagramSelectors.Box
import dev.reelguard.InstagramSelectors.Parent
import dev.reelguard.InstagramSelectors.Scan
import org.junit.Assert.*
import org.junit.Test

class GuardTest {
    @Test fun slowNavigationHasABoundedGracePeriodOutsideScrolls() {
        assertFalse(ScanPolicy.expired(149, 45, true))
        assertTrue(ScanPolicy.expired(150, 3, true))
        assertFalse(ScanPolicy.expired(449, 13, false))
        assertTrue(ScanPolicy.expired(150, 14, false))
        assertTrue(ScanPolicy.expired(450, 1, false))
    }

    @Test fun neverSendBackTwiceDuringASlowViewerExit() {
        assertFalse(ScanPolicy.canExit(true, 1, 1800))
        assertFalse(ScanPolicy.canExit(false, 1, 419))
        assertTrue(ScanPolicy.canExit(false, 1, 420))
        assertFalse(ScanPolicy.canExit(false, 2, 2000))
        assertTrue(ScanPolicy.canExit(false, 0, 800))
    }

    private val start = Moment(1000, 100, 1)
    private fun after(ms: Long) = start.copy(elapsed = start.elapsed + ms)
    private val screen = Box(0, 0, 1080, 2400)
    private val bottom = Box(210, 2150, 420, 2300)
    private val home = Box(0, 2150, 210, 2300)

    @Test fun failuresBackOffAcrossProcessAndClockChanges() {
        assertEquals(0L, retryDelay(4, start, start))
        assertEquals(30_000L, retryDelay(5, start, start.copy(wall = 99 * HOUR)))
        assertEquals(1L, retryDelay(6, start, after(59_999)))
        assertEquals(0L, retryDelay(6, start, after(60_000)))
        assertEquals(899_900L, retryDelay(20, start, start.copy(boot = 2)))
    }

    @Test fun verticalFeedDefersWorkUntilSettledUnlessNavigationArrives() {
        assertTrue(ScanPolicy.vertical(0, -35, 0, 120))
        assertTrue(ScanPolicy.vertical(0, 0, 0, 120))
        assertFalse(ScanPolicy.vertical(120, -2, 120, 50))
        assertTrue(ScanPolicy.defer(true, false, 10_219, 10_000))
        assertFalse(ScanPolicy.defer(true, false, 10_220, 10_000))
        assertFalse(ScanPolicy.defer(true, true, 10_010, 10_000))
        assertFalse(ScanPolicy.defer(false, false, 10_010, 10_000))
    }

    @Test fun eventStormKeepsOneBoundedScanDeadline() {
        assertEquals(1100L, ScanPolicy.deadline(1100L, 1000L, urgent = true, scrolling = true))
        assertEquals(1300L, ScanPolicy.deadline(1100L, 1000L, urgent = false, scrolling = false))
        assertEquals(1550L, ScanPolicy.deadline(1100L, 1000L, urgent = false, scrolling = true))
        assertEquals(1070L, ScanPolicy.deadline(1001L, 1000L, urgent = true, scrolling = false))
        var last = -1000L
        var count = 0
        for (time in 0L until 10_000L step 10L) {
            if (ScanPolicy.deadline(time, last, false, true) <= time) {
                count++
                last = time
            }
        }
        assertEquals(19, count)
    }

    @Test fun countsResetOnlyBeyondFiveMinutes() {
        assertEquals(7, restoredCount(7, null, after(HOUR)))
        assertEquals(7, restoredCount(7, start, after(300000)))
        assertEquals(0, restoredCount(7, start, after(300001)))
    }

    private val night = Night(zone = java.time.ZoneOffset.UTC)
    private val noon = Moment(12 * HOUR, 100, 1)
    private val request = Ticket(noon)
    private fun later(delta: Long) = Moment(noon.wall + delta, noon.elapsed + delta, 1)
    private fun at(delta: Long, ticket: Ticket? = request) = evaluate(ticket, later(delta), 48, night)
    private val ready = UnlockState(Phase.READY)

    @Test fun waitingNeverPausesWithoutApproval() {
        assertEquals(Phase.LOCKED, at(1, null).state.phase)
        assertEquals(UnlockState(Phase.WAITING, 1), at(48 * HOUR - 1).state)
        assertEquals(ready, at(48 * HOUR).state)
        assertEquals(ready, at(100 * HOUR).state)
        assertNull(approve(at(HOUR).state, later(HOUR), night))
        assertNull(approve(UnlockState(Phase.LOCKED), noon, night))
    }

    @Test fun approvedWindowIsHalfOpen() {
        val ticket = approve(at(48 * HOUR).state, later(48 * HOUR), night)!!
        assertEquals(UnlockState(Phase.PAUSED, HOUR), at(48 * HOUR, ticket).state)
        assertEquals(UnlockState(Phase.PAUSED, 1), at(49 * HOUR - 1, ticket).state)
        assertNull(at(49 * HOUR, ticket).ticket)
        assertNull(at(50 * HOUR, ticket).ticket)
    }

    @Test fun bedtimeTruncatesPauseAndBlocksConfirmation() {
        val lastMinute = 58 * HOUR - 60_000
        val ticket = approve(ready, later(lastMinute), night)!!
        assertEquals(60_000L, ticket.pauseLength)
        assertNull(at(58 * HOUR, ticket).ticket)
        assertNull(approve(ready, later(58 * HOUR), night))
        assertNull(approve(ready, later(69 * HOUR - 1), night))
        assertNotNull(approve(ready, later(69 * HOUR), night))
    }

    @Test fun customSameDayLock() {
        val schedule = Night(600, 840, java.time.ZoneOffset.UTC)
        assertEquals(0L, schedule.available(12 * HOUR))
        assertEquals(HOUR, schedule.available(14 * HOUR))
        assertEquals(1L, schedule.available(10 * HOUR - 1))
    }

    @Test fun setupZoneHandlesDaylightSavingChange() {
        val schedule = Night(zone = java.time.ZoneId.of("America/New_York"))
        fun available(time: String) = schedule.available(java.time.Instant.parse(time).toEpochMilli())
        assertEquals(0L, available("2026-03-08T12:59:59Z"))
        assertEquals(HOUR, available("2026-03-08T13:00:00Z"))
    }

    @Test fun replacementAndLongerDelays() {
        assertEquals(48 * HOUR, at(20 * HOUR, Ticket(later(20 * HOUR))).state.remaining)
        assertEquals(24 * HOUR, evaluate(request, later(48 * HOUR), 72, night).state.remaining)
    }

    @Test fun suspiciousClockChangeClosesRequest() {
        for (shift in listOf(48 * HOUR, -HOUR)) {
            val changed = noon.copy(wall = noon.wall + shift)
            assertNull(evaluate(request, changed, 48, night).ticket)
            assertNull(evaluate(approve(ready, noon, night), changed, 48, night).ticket)
        }
        assertEquals(48 * HOUR, evaluate(request, noon.copy(wall = noon.wall + 30_000), 48, night).state.remaining)
    }

    @Test fun rebootCreditsOnlyCheckpointAndNewUptime() {
        val saved = at(8 * HOUR).ticket!!
        val reboot = Moment(1000 * HOUR, HOUR, 2)
        val restored = evaluate(saved, reboot, 48, night)
        assertEquals(39 * HOUR, restored.state.remaining)
        assertEquals(39 * HOUR, evaluate(restored.ticket, reboot, 48, night).state.remaining)
        assertNull(evaluate(approve(ready, noon, night), reboot, 48, night).ticket)
        assertEquals(0, restoredCount(3, start, reboot))
    }

    @Test fun credentialNeedsSameSaltAndPassphrase() {
        val secret = "a test passphrase".toCharArray()
        val salt = ByteArray(24)
        val digest = Credential.derive(secret, salt)
        assertArrayEquals(digest, Credential.derive(secret, salt))
        assertFalse(digest.contentEquals(Credential.derive("wrong pass".toCharArray(), salt)))
        assertFalse(digest.contentEquals(Credential.derive(secret, ByteArray(24) { 1 })))
    }

    @Test fun homeWithUnselectedReelsIsSafe() {
        val scan = Scan(screen)
        scan.visit("feed_tab", "", "", home, true, true, Parent())
        scan.visit("clips_tab", "", "", bottom, true, false, Parent())
        assertTrue(scan.result().homeSelected)
        assertEquals(bottom, scan.result().tab)
        assertFalse(scan.result().viewer)
    }

    @Test fun selectedParentAndTranslatedChild() {
        val scan = Scan(screen)
        val parent = scan.visit("", "", "", bottom, true, true, Parent(nav = true))
        scan.visit("", "रील्स, 2 of 5", "", Box(270, 2180, 320, 2260), false, false, parent)
        assertTrue(scan.result().viewer)
    }

    @Test fun inlineVideoStoryOrCaptionAloneAreSafe() {
        val scan = Scan(screen)
        scan.visit("clips_viewer_container", "Reels", "", Box(0, 250, 1080, 1100), true, false, Parent())
        scan.visit("reel_viewer", "", "", screen, true, false, Parent())
        scan.visit("", "Reels", "", bottom, true, false, Parent())
        assertFalse(scan.result().viewer)
        assertNull(scan.result().tab)
    }

    @Test fun fullScreenViewerWithoutTabs() {
        val scan = Scan(screen)
        scan.visit("clips_viewer_view_pager", "", "", screen, false, false, Parent())
        assertTrue(scan.result().viewer)
        assertTrue(Scan(screen, "test.ClipsViewerActivity").result().viewer)
    }

    @Test fun idLessHeadingNeedsActionRail() {
        val scan = Scan(screen)
        scan.visit("", "Reels", "", Box(0, 0, 280, 170), false, false, Parent())
        listOf("Like", "Comment", "Share").forEachIndexed { i, name ->
            assertFalse(scan.result().viewer)
            val y = 900 + i * 150
            scan.visit("", name, "", Box(950, y, 1050, y + 100), true, false, Parent())
        }
        assertTrue(scan.result().viewer)
    }
}
