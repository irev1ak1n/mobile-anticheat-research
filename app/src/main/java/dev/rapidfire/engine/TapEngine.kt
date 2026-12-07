package dev.rapidfire.engine

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.accessibilityservice.GestureDescription.StrokeDescription
import android.graphics.Path
import android.os.Handler
import android.os.Process
import android.os.SystemClock
import dev.rapidfire.diagnostics.SessionRecorder
import dev.rapidfire.settings.TriggerSettings

/**
 * Chains gestures of one or more taps for as long as the trigger is active. Confined to the
 * thread of [handler].
 *
 * Dispatching a gesture cancels the one in flight, so each gesture waits for the previous result.
 * Up to Android 15 any real touch event also cancels pending taps; automatic batching therefore
 * falls back to a single tap after a cancellation and doubles again after each success.
 */
class TapEngine(private val service: AccessibilityService, private val handler: Handler) {

    var onSessionEnd: (() -> Unit)? = null

    @Volatile
    var isFiring = false
        private set

    private val maxTapsPerGesture = GestureDescription.getMaxStrokeCount().coerceIn(1, 20)
    private val gesturesBySize = arrayOfNulls<GestureDescription>(maxTapsPerGesture + 1)
    private var abortGesture: GestureDescription? = null

    private var x = 0f
    private var y = 0f
    private var pressMs = 1L
    private var periodMs = 2L

    private var generation = 0
    private var awaitingResult = false
    private var autoBatchSize = 1
    private var lastBatchSize = 1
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
        if (unchanged && abortGesture != null) return

        x = newX
        y = newY
        this.pressMs = newPress
        this.periodMs = newPeriod
        gesturesBySize.fill(null)
        abortGesture = createAbortGesture()
    }

    fun start(downNs: Long) {
        if (isFiring) return
        isFiring = true
        SessionRecorder.begin(downNs, maxTapsPerGesture)
        dispatchNextGesture()
        raiseMainThreadPriority()
    }

    fun stop(releaseNs: Long, reason: String) {
        if (!isFiring) return
        isFiring = false
        handler.removeCallbacks(dispatchNext)
        handler.removeCallbacks(resultTimeout)
        SessionRecorder.releaseNs = releaseNs
        SessionRecorder.stopReason = reason
        if (awaitingResult) {
            abortGesture?.let { service.dispatchGesture(it, null, null) }
            SessionRecorder.pendingTapsAborted = true
            awaitingResult = false
        }
        generation++
        SessionRecorder.stopNs = System.nanoTime()
        onSessionEnd?.invoke()
    }

    private fun dispatchNextGesture() {
        if (!isFiring || awaitingResult) return
        val requestedSize = TriggerSettings.tapsPerGesture
        val size = (if (requestedSize == TriggerSettings.AUTO_BATCH) autoBatchSize else requestedSize)
            .coerceIn(1, maxTapsPerGesture)
        val gesture = gestureOf(size)
        val callback = resultCallback(++generation)

        val dispatchNs = System.nanoTime()
        awaitingResult = true
        val accepted = service.dispatchGesture(gesture, callback, handler)
        lastDispatchMs = SystemClock.uptimeMillis()
        if (!accepted) {
            awaitingResult = false
            SessionRecorder.rejectedGestures++
            handler.postAtTime(dispatchNext, lastDispatchMs + REJECTED_RETRY_MS)
            return
        }
        lastBatchSize = size
        SessionRecorder.onDispatched(dispatchNs, size)
        handler.removeCallbacks(resultTimeout)
        val gestureDurationMs = (size - 1) * periodMs + pressMs
        handler.postAtTime(resultTimeout, lastDispatchMs + gestureDurationMs + RESULT_TIMEOUT_MS)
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
        if (TriggerSettings.tapsPerGesture == TriggerSettings.AUTO_BATCH) {
            autoBatchSize = if (cancelled) 1 else minOf(maxTapsPerGesture, autoBatchSize * 2)
        }
        val now = SystemClock.uptimeMillis()
        if (cancelled) {
            handler.postAtTime(dispatchNext, nextSlotAfter(now + CANCELLED_RETRY_MS))
            return
        }
        val due = lastDispatchMs + lastBatchSize * periodMs
        if (due > now) handler.postAtTime(dispatchNext, due) else dispatchNextGesture()
    }

    private fun nextSlotAfter(earliestMs: Long): Long {
        val slot = lastDispatchMs + periodMs
        if (slot >= earliestMs) return slot
        val missedPeriods = (earliestMs - slot + periodMs - 1) / periodMs
        return slot + missedPeriods * periodMs
    }

    private fun gestureOf(size: Int): GestureDescription =
        gesturesBySize[size] ?: GestureDescription.Builder().apply {
            val path = tapPath()
            repeat(size) { addStroke(StrokeDescription(path, it * periodMs, pressMs)) }
        }.build().also { gesturesBySize[size] = it }

    /**
     * Continuing a stroke the system has never seen fails validation and drops every pending tap
     * without injecting a new one.
     */
    private fun createAbortGesture(): GestureDescription {
        val path = tapPath()
        val undispatchedStroke = StrokeDescription(path, 0, 1, true)
        return GestureDescription.Builder()
            .addStroke(undispatchedStroke.continueStroke(path, 0, 1, false))
            .build()
    }

    private fun tapPath() = Path().apply { moveTo(x, y) }

    /**
     * Gesture results pass through the main thread, whose priority the system resets whenever the
     * app's own UI leaves the foreground.
     */
    private fun raiseMainThreadPriority() {
        try {
            Process.setThreadPriority(Process.myPid(), Process.THREAD_PRIORITY_URGENT_DISPLAY)
        } catch (_: SecurityException) {
        }
    }

    private companion object {
        const val RESULT_TIMEOUT_MS = 300L
        const val REJECTED_RETRY_MS = 4L

        /** Lifting the finger cancels pending taps just before ACTION_UP arrives; let it arrive first. */
        const val CANCELLED_RETRY_MS = 2L
    }
}
