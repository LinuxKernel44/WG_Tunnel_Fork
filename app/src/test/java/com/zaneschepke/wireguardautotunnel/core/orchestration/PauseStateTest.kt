package com.zaneschepke.wireguardautotunnel.core.orchestration

import com.zaneschepke.wireguardautotunnel.core.orchestration.PauseCoordinator.Companion.MINUTE_MS
import com.zaneschepke.wireguardautotunnel.core.orchestration.PauseCoordinator.PauseState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PauseStateTest {

    private val now = 1_000_000L

    private fun timed(endsAtMs: Long) =
        PauseState(endsAtMs = endsAtMs, tunnelIds = listOf(1), autoTunnelWasRunning = true)

    private val indefinite = PauseState(null, listOf(1), autoTunnelWasRunning = false)

    @Test
    fun `timed pause expires once its end has passed`() {
        assertFalse(timed(now + 1).isExpired(now))
        assertTrue(timed(now).isExpired(now))
        assertTrue(timed(now - 1).isExpired(now))
    }

    @Test
    fun `indefinite pause never expires or becomes due`() {
        assertFalse(indefinite.isExpired(Long.MAX_VALUE))
        assertFalse(indefinite.isEndDue(Long.MAX_VALUE))
        assertFalse(indefinite.isWarnDue(now))
        assertNull(indefinite.warnAtMs())
    }

    @Test
    fun `extending adds to the time left`() {
        val extended = timed(now + 2 * MINUTE_MS).extended(5 * MINUTE_MS, now)
        assertEquals(now + 7 * MINUTE_MS, extended.endsAtMs)
    }

    @Test
    fun `extending an overdue pause counts from now`() {
        val extended = timed(now - 10 * MINUTE_MS).extended(5 * MINUTE_MS, now)
        assertEquals(now + 5 * MINUTE_MS, extended.endsAtMs)
    }

    @Test
    fun `extending an indefinite pause changes nothing`() {
        assertEquals(indefinite, indefinite.extended(5 * MINUTE_MS, now))
    }

    @Test
    fun `making a pause indefinite keeps tunnels and auto-tunnel flag`() {
        val result = timed(now + MINUTE_MS).indefinite()
        assertNull(result.endsAtMs)
        assertEquals(listOf(1), result.tunnelIds)
        assertTrue(result.autoTunnelWasRunning)
    }

    @Test
    fun `warning is due only in the last minute`() {
        val state = timed(now + 10 * MINUTE_MS)
        assertFalse(state.isWarnDue(now))
        assertFalse(state.isWarnDue(now + 8 * MINUTE_MS))
        assertTrue(state.isWarnDue(state.warnAtMs()!!))
        assertTrue(state.isWarnDue(now + 10 * MINUTE_MS - 1))
        assertFalse(state.isWarnDue(now + 10 * MINUTE_MS))
    }

    @Test
    fun `warning time is one minute before the end`() {
        assertEquals(now + 9 * MINUTE_MS, timed(now + 10 * MINUTE_MS).warnAtMs())
    }

    @Test
    fun `end is due within the tolerance for early alarms`() {
        val state = timed(now + 10 * MINUTE_MS)
        assertFalse(state.isEndDue(now))
        assertFalse(state.isEndDue(state.endsAtMs!! - PauseCoordinator.TOLERANCE_MS - 1))
        assertTrue(state.isEndDue(state.endsAtMs!! - PauseCoordinator.TOLERANCE_MS))
        assertTrue(state.isEndDue(state.endsAtMs!! + MINUTE_MS))
    }

    @Test
    fun `timer actions are recognised`() {
        assertTrue(PauseCoordinator.isTimerAction(PauseCoordinator.ACTION_PAUSE_WARN))
        assertTrue(PauseCoordinator.isTimerAction(PauseCoordinator.ACTION_PAUSE_END))
        assertFalse(PauseCoordinator.isTimerAction("RESUME"))
        assertFalse(PauseCoordinator.isTimerAction(null))
    }
}
