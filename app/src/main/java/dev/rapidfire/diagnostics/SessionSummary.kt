package dev.rapidfire.diagnostics

import java.util.Locale

/** The few headline numbers of the last session, as shown on the diagnostics screen. */
object SessionSummary {

    /** Mean time between injected taps reaching the pad, or null with fewer than two taps. */
    fun meanIntervalMs(): Double? {
        val samples = minOf(SessionRecorder.receivedTaps, SessionRecorder.MAX_SAMPLES)
        if (samples < 2) return null
        val spanNs = SessionRecorder.deliveredNs[samples - 1] - SessionRecorder.deliveredNs[0]
        return spanNs / (samples - 1) / NS_PER_MS
    }

    /** Every injected touch event the pad saw: taps down, taps completed and taps cancelled. */
    fun eventCount(): Int = SessionRecorder.receivedTaps + SessionRecorder.completedTaps + SessionRecorder.cancelledTaps

    /** Hold time of the last session; still counting while the finger is down. */
    fun durationNs(nowNs: Long): Long {
        val start = SessionRecorder.triggerDownNs
        if (start == 0L) return 0L
        val end = SessionRecorder.releaseNs.takeIf { it != 0L } ?: nowNs
        return (end - start).coerceAtLeast(0L)
    }

    fun formatDuration(ns: Long): String = String.format(Locale.US, "%06.3f s", ns / NS_PER_S)

    private const val NS_PER_MS = 1e6
    private const val NS_PER_S = 1e9
}
