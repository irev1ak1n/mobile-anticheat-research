package dev.rapidfire.diagnostics

import android.os.Build
import dev.rapidfire.settings.TriggerSettings
import java.util.Locale

object DiagnosticsReport {

    fun create(): String {
        if (SessionRecorder.triggerDownNs == 0L) {
            return "No session yet. Put the trigger (or its target) over the pad, hold it for a few seconds, release."
        }
        return buildString {
            appendConfiguration()
            appendActivation()
            appendTaps()
            appendEngine()
            if (SessionRecorder.releaseNs != 0L) appendRelease()
            appendManualTouches()
        }
    }

    private fun StringBuilder.appendConfiguration() {
        val tapsPerGesture = TriggerSettings.tapsPerGesture
        val batch = if (tapsPerGesture == TriggerSettings.AUTO_BATCH) "auto" else "$tapsPerGesture"
        val tapPoint = if (TriggerSettings.useSeparateTarget) "separate target" else "under trigger"
        appendLine(
            "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}",
        )
        appendLine(
            "Press ${TriggerSettings.pressMs} ms, period ${TriggerSettings.periodMs} ms, " +
                "batch $batch (max ${SessionRecorder.maxTapsPerGesture}), tap point $tapPoint",
        )
        appendLine("Input thread priority raised: ${SessionRecorder.inputThreadPriorityRaised}")
        appendLine()
    }

    private fun StringBuilder.appendActivation() {
        val downNs = SessionRecorder.triggerDownNs
        val firstTapNs = SessionRecorder.deliveredNs[0]
        val firstDispatchNs = SessionRecorder.firstDispatchNs
        val hasTaps = SessionRecorder.receivedTaps > 0
        val hasDispatches = SessionRecorder.dispatchedGestures > 0

        appendLine("ACTIVATION")
        if (hasTaps) {
            appendLine("Finger down -> first tap delivered: ${millis(firstTapNs - downNs)}")
        } else {
            appendLine("No injected tap reached the pad (is the tap point over it?)")
        }
        appendLine("  finger down -> overlay handled it: ${millis(SessionRecorder.triggerHandledNs - downNs)}")
        if (hasDispatches) appendLine("  finger down -> gesture dispatched: ${millis(firstDispatchNs - downNs)}")
        if (hasTaps && hasDispatches) {
            appendLine("  dispatched -> delivered to pad: ${millis(firstTapNs - firstDispatchNs)}")
        }
        appendLine()
    }

    private fun StringBuilder.appendTaps() {
        val received = SessionRecorder.receivedTaps
        appendLine("TAPS (received on pad)")
        appendLine(
            "Received: $received (completed DOWN+UP: ${SessionRecorder.completedTaps}, " +
                "cut short by CANCEL: ${SessionRecorder.cancelledTaps})",
        )
        val samples = minOf(received, SessionRecorder.MAX_SAMPLES)
        if (samples > 1) {
            appendIntervals(samples)
            appendDeliveryLag(samples)
            if (received > SessionRecorder.MAX_SAMPLES) {
                appendLine("(distribution over the first ${SessionRecorder.MAX_SAMPLES} taps)")
            }
        }
        appendLine()
    }

    private fun StringBuilder.appendIntervals(samples: Int) {
        val deliveredNs = SessionRecorder.deliveredNs
        val intervals = LongArray(samples - 1) { deliveredNs[it + 1] - deliveredNs[it] }.apply { sort() }
        appendLine(
            "Interval ms: mean ${number(intervals.sum() / intervals.size)}, " +
                "median ${number(intervals[intervals.size / 2])}, " +
                "min ${number(intervals.first())}, " +
                "p95 ${number(intervals[intervals.size * 95 / 100])}, " +
                "max ${number(intervals.last())}",
        )
        val spanNs = deliveredNs[samples - 1] - deliveredNs[0]
        if (spanNs > 0) {
            appendLine(String.format(Locale.US, "Achieved rate: %.1f taps/s", (samples - 1) * 1e9 / spanNs))
        }
    }

    private fun StringBuilder.appendDeliveryLag(samples: Int) {
        val lags = LongArray(samples) { SessionRecorder.deliveredNs[it] - SessionRecorder.scheduledNs[it] }
        lags.sort()
        appendLine("Delivery lag vs system schedule: median ${millis(lags[samples / 2])}, max ${millis(lags.last())}")
    }

    private fun StringBuilder.appendEngine() {
        appendLine("ENGINE")
        appendLine(
            "Gestures: ${SessionRecorder.dispatchedGestures} carrying ${SessionRecorder.dispatchedTaps} taps; " +
                "results ${SessionRecorder.gestureResults} (cancelled ${SessionRecorder.cancelledGestures}), " +
                "rejected ${SessionRecorder.rejectedGestures}, timeouts ${SessionRecorder.timeouts}",
        )
        if (SessionRecorder.selfHits > 0) {
            appendLine("WARNING: ${SessionRecorder.selfHits} taps hit the overlay itself")
        }
        appendLine()
    }

    private fun StringBuilder.appendRelease() {
        val releaseNs = SessionRecorder.releaseNs
        appendLine("RELEASE")
        appendLine("Detected via: ${SessionRecorder.stopReason}")
        appendLine("Hold duration: ${millis(releaseNs - SessionRecorder.triggerDownNs)}")
        if (SessionRecorder.stopNs != 0L) {
            val suffix = if (SessionRecorder.pendingTapsAborted) " (pending taps aborted)" else ""
            appendLine("Release -> engine stopped: ${millis(SessionRecorder.stopNs - releaseNs)}$suffix")
        }
        val lateTaps = SessionRecorder.tapsAfterRelease
        val lastTap = if (lateTaps > 0) " (last at +${millis(SessionRecorder.lastDeliveredNs - releaseNs)})" else ""
        appendLine("Taps delivered after release: $lateTaps$lastTap")
    }

    private fun StringBuilder.appendManualTouches() {
        val heldAtStart = SessionRecorder.fingersOnPadAtStart
        val new = SessionRecorder.manualTouches
        val cancelled = SessionRecorder.cancelledManualTouches
        if (heldAtStart == 0 && new == 0 && cancelled == 0) return
        appendLine()
        appendLine("YOUR OWN TOUCHES ON THE PAD WHILE FIRING")
        appendLine("Already held at start: $heldAtStart, new: $new, cancelled by the system: $cancelled")
    }

    private fun number(ns: Long) = String.format(Locale.US, "%.2f", ns / 1e6)

    private fun millis(ns: Long) = "${number(ns)} ms"
}
