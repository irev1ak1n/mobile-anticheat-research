package dev.rapidfire.diagnostics

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class SessionSummaryTest {

    @AfterEach
    fun clear() = SessionRecorder.reset()

    @Test
    fun `no interval before two taps arrived`() {
        SessionRecorder.begin(downNs = 1_000, maxTapsPerGesture = 1)
        assertNull(SessionSummary.meanIntervalMs())

        SessionRecorder.onTapReceived(deliveredNs = 5_000_000, scheduledNs = 4_000_000)
        assertNull(SessionSummary.meanIntervalMs())
    }

    @Test
    fun `mean interval is the span divided by the gaps`() {
        SessionRecorder.begin(downNs = 1_000, maxTapsPerGesture = 1)
        listOf(10_000_000L, 12_000_000L, 18_000_000L).forEach { SessionRecorder.onTapReceived(it, it) }

        assertEquals(4.0, SessionSummary.meanIntervalMs()!!, 1e-9)
    }

    @Test
    fun `event count adds down, completed and cancelled taps`() {
        SessionRecorder.begin(downNs = 1_000, maxTapsPerGesture = 1)
        repeat(3) { SessionRecorder.onTapReceived(it * 1_000_000L, it * 1_000_000L) }
        SessionRecorder.completedTaps = 2
        SessionRecorder.cancelledTaps = 1

        assertEquals(6, SessionSummary.eventCount())
    }

    @Test
    fun `duration runs to now until released, then stops`() {
        assertEquals(0L, SessionSummary.durationNs(nowNs = 9_000_000_000))

        SessionRecorder.begin(downNs = 2_000_000_000, maxTapsPerGesture = 1)
        assertEquals(1_500_000_000L, SessionSummary.durationNs(nowNs = 3_500_000_000))

        SessionRecorder.releaseNs = 4_000_000_000
        assertEquals(2_000_000_000L, SessionSummary.durationNs(nowNs = 9_000_000_000))
    }

    @Test
    fun `duration is shown in seconds with three decimals`() {
        assertEquals("00.000 s", SessionSummary.formatDuration(0))
        assertEquals("01.250 s", SessionSummary.formatDuration(1_250_000_000))
        assertEquals("12.346 s", SessionSummary.formatDuration(12_345_600_000))
    }
}
