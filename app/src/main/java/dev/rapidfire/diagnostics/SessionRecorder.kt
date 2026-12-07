package dev.rapidfire.diagnostics

/**
 * Timings of the last firing session. Written without allocation by the engine (input thread) and
 * the test pad (main thread). All timestamps are CLOCK_MONOTONIC nanoseconds, like MotionEvent's.
 */
object SessionRecorder {
    /** Number of taps kept for the interval and lag statistics; the counters are not limited. */
    const val MAX_SAMPLES = 16384

    @Volatile var inputThreadPriorityRaised = false

    @Volatile var triggerDownNs = 0L
        private set
    @Volatile var triggerHandledNs = 0L
        private set
    @Volatile var releaseNs = 0L
    @Volatile var stopNs = 0L
    @Volatile var stopReason = ""
    @Volatile var pendingTapsAborted = false

    @Volatile var maxTapsPerGesture = 0
        private set
    @Volatile var firstDispatchNs = 0L
        private set
    @Volatile var dispatchedGestures = 0
        private set
    @Volatile var dispatchedTaps = 0
        private set
    @Volatile var gestureResults = 0
        private set
    @Volatile var cancelledGestures = 0
        private set
    @Volatile var rejectedGestures = 0
    @Volatile var timeouts = 0

    /** Injected taps that hit the trigger overlay instead of the app below it. */
    @Volatile var selfHits = 0

    val deliveredNs = LongArray(MAX_SAMPLES)
    val scheduledNs = LongArray(MAX_SAMPLES)
    @Volatile var receivedTaps = 0
        private set
    @Volatile var lastDeliveredNs = 0L
        private set
    @Volatile var tapsAfterRelease = 0
        private set
    @Volatile var completedTaps = 0
    @Volatile var cancelledTaps = 0

    @Volatile var fingersOnPad = 0
    @Volatile var fingersOnPadAtStart = 0
        private set
    @Volatile var manualTouches = 0
    @Volatile var cancelledManualTouches = 0

    val isSessionActive: Boolean get() = triggerDownNs != 0L && releaseNs == 0L

    fun begin(downNs: Long, maxTapsPerGesture: Int) {
        reset()
        triggerDownNs = downNs
        triggerHandledNs = System.nanoTime()
        this.maxTapsPerGesture = maxTapsPerGesture
        fingersOnPadAtStart = fingersOnPad
    }

    fun reset() {
        triggerDownNs = 0L
        triggerHandledNs = 0L
        releaseNs = 0L
        stopNs = 0L
        stopReason = ""
        pendingTapsAborted = false
        firstDispatchNs = 0L
        dispatchedGestures = 0
        dispatchedTaps = 0
        gestureResults = 0
        cancelledGestures = 0
        rejectedGestures = 0
        timeouts = 0
        selfHits = 0
        receivedTaps = 0
        lastDeliveredNs = 0L
        tapsAfterRelease = 0
        completedTaps = 0
        cancelledTaps = 0
        fingersOnPadAtStart = 0
        manualTouches = 0
        cancelledManualTouches = 0
    }

    fun onDispatched(dispatchNs: Long, taps: Int) {
        if (dispatchedGestures == 0) firstDispatchNs = dispatchNs
        dispatchedGestures++
        dispatchedTaps += taps
    }

    fun onGestureResult(cancelled: Boolean) {
        gestureResults++
        if (cancelled) cancelledGestures++
    }

    fun onTapReceived(deliveredNs: Long, scheduledNs: Long) {
        val index = receivedTaps
        if (index < MAX_SAMPLES) {
            this.deliveredNs[index] = deliveredNs
            this.scheduledNs[index] = scheduledNs
        }
        receivedTaps = index + 1
        lastDeliveredNs = deliveredNs
        val release = releaseNs
        if (release != 0L && deliveredNs > release) tapsAfterRelease++
    }
}
