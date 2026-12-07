package dev.rapidfire.engine

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.accessibilityservice.GestureDescription.StrokeDescription
import android.graphics.Path
import android.os.Handler
import android.os.SystemClock
import dev.rapidfire.diagnostics.SessionRecorder

/**
 * Chains single-tap gestures for as long as the trigger is active. Confined to the
 * thread of [handler].
 *
 * Dispatching a gesture cancels the one in flight, so each gesture waits for the previous result.
 */
class TapEngine(private val service: AccessibilityService, private val handler: Handler) {

    var onSessionEnd: (() -> Unit)? = null

    @Volatile
    var isFiring = false
        private set

    private var gesture: GestureDescription? = null

    private var x = 0f
    private var y = 0f
    private var pressMs = 1L
    private var periodMs = 2L

    private var generation = 0
    private var awaitingResult = false
    private var lastDispatchMs = 0L

    private val dispatchNext = Runnable { dispatchNextGesture() }
    private val resultTimeout = Runnable {
        SessionRecorder.timeouts++
        generation++
        awaitingResult = false
        scheduleNext(cancelled = true)
    }

    fun configure(tapX: Float, tapY: Float, pressMs: Int, periodMs: Int) {
        val newX = tapX.coerceAtLeast(0f)
        val newY = tapY.coerceAtLeast(0f)
        val newPress = pressMs.toLong().coerceAtLeast(1)
        val newPeriod = periodMs.toLong().coerceAtLeast(newPress + 1)
        val unchanged = newX == x && newY == y && newPress == this.pressMs && newPeriod == this.periodMs
        if (unchanged) return

        x = newX
        y = newY
        this.pressMs = newPress
        this.periodMs = newPeriod
        gesture = null
    }

    fun start(downNs: Long) {
        if (isFiring) return
        isFiring = true
        SessionRecorder.begin(downNs, maxTapsPerGesture = 1)
        dispatchNextGesture()
    }

    fun stop(releaseNs: Long, reason: String) {
        if (!isFiring) return
        isFiring = false
        handler.removeCallbacks(dispatchNext)
        handler.removeCallbacks(resultTimeout)
        SessionRecorder.releaseNs = releaseNs
        SessionRecorder.stopReason = reason
        awaitingResult = false
        generation++
        SessionRecorder.stopNs = System.nanoTime()
        onSessionEnd?.invoke()
    }

    private fun dispatchNextGesture() {
        if (!isFiring || awaitingResult) return
        val tap = gesture ?: createGesture().also { gesture = it }
        val callback = resultCallback(++generation)

        val dispatchNs = System.nanoTime()
        awaitingResult = true
        val accepted = service.dispatchGesture(tap, callback, handler)
        lastDispatchMs = SystemClock.uptimeMillis()
        if (!accepted) {
            awaitingResult = false
            SessionRecorder.rejectedGestures++
            handler.postAtTime(dispatchNext, lastDispatchMs + REJECTED_RETRY_MS)
            return
        }
        SessionRecorder.onDispatched(dispatchNs, 1)
        handler.removeCallbacks(resultTimeout)
        handler.postAtTime(resultTimeout, lastDispatchMs + pressMs + RESULT_TIMEOUT_MS)
    }

    private fun resultCallback(gestureGeneration: Int) = object : AccessibilityService.GestureResultCallback() {
        override fun onCompleted(gesture: GestureDescription?) = onResult(gestureGeneration, cancelled = false)
        override fun onCancelled(gesture: GestureDescription?) = onResult(gestureGeneration, cancelled = true)
    }

    private fun onResult(gestureGeneration: Int, cancelled: Boolean) {
        if (gestureGeneration != generation || !awaitingResult) return
        awaitingResult = false
        handler.removeCallbacks(resultTimeout)
        if (isFiring) SessionRecorder.onGestureResult(cancelled)
        scheduleNext(cancelled)
    }

    private fun scheduleNext(cancelled: Boolean) {
        if (!isFiring) return
        val now = SystemClock.uptimeMillis()
        if (cancelled) {
            handler.postAtTime(dispatchNext, nextSlotAfter(now + CANCELLED_RETRY_MS))
            return
        }
        val due = lastDispatchMs + periodMs
        if (due > now) handler.postAtTime(dispatchNext, due) else dispatchNextGesture()
    }

    private fun nextSlotAfter(earliestMs: Long): Long {
        val slot = lastDispatchMs + periodMs
        if (slot >= earliestMs) return slot
        val missedPeriods = (earliestMs - slot + periodMs - 1) / periodMs
        return slot + missedPeriods * periodMs
    }

    private fun createGesture(): GestureDescription =
        GestureDescription.Builder().addStroke(StrokeDescription(tapPath(), 0, pressMs)).build()

    private fun tapPath() = Path().apply { moveTo(x, y) }

    private companion object {
        const val RESULT_TIMEOUT_MS = 300L
        const val REJECTED_RETRY_MS = 4L

        /** Lifting the finger cancels pending taps just before ACTION_UP arrives; let it arrive first. */
        const val CANCELLED_RETRY_MS = 2L
    }
}
