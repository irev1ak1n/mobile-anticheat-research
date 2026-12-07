package dev.rapidfire.overlay

import android.annotation.SuppressLint
import android.graphics.Rect
import android.graphics.Region
import android.view.MotionEvent
import android.view.WindowManager
import dev.rapidfire.FireService
import dev.rapidfire.diagnostics.SessionRecorder
import dev.rapidfire.engine.TapEngine
import dev.rapidfire.engine.isInjected
import dev.rapidfire.settings.FireMode
import dev.rapidfire.settings.TriggerSettings
import kotlin.math.roundToInt

/**
 * Owns the trigger window and starts or stops the [engine] from
 * touches on the trigger. Confined to the service's input thread.
 */
@SuppressLint("ClickableViewAccessibility")
class TriggerOverlay(private val service: FireService, private val engine: TapEngine) {

    private val windowManager = service.getSystemService(WindowManager::class.java)
    private val density get() = service.resources.displayMetrics.density

    private val triggerView = TriggerView(service)

    private val triggerWindow = OverlayWindow(windowManager, triggerView)

    private var heldPointerId = MotionEvent.INVALID_POINTER_ID

    /** Difference between the requested and the actual on-screen position of the trigger window. */
    private var screenOffsetX = 0
    private var screenOffsetY = 0
    private val locationOnScreen = IntArray(2)

    init {
        triggerView.setOnTouchListener { _, event -> onTriggerTouch(event) }
    }

    fun refresh() {
        if (engine.isFiring) stopFiring("settings changed")
        updateBounds()
        triggerWindow.alpha = TriggerSettings.opacityPercent / 100f

        val enabled = TriggerSettings.enabled
        if (enabled) triggerWindow.show() else triggerWindow.hide()

        updateTapPoint()
        triggerView.post(::measureScreenOffset)
    }

    fun stopFiring(reason: String) = stopFiring(System.nanoTime(), reason)

    fun remove() {
        stopFiring("overlay removed")
        triggerWindow.removeImmediately()
    }

    private fun startFiring(downNs: Long, pointerId: Int) {
        if (engine.isFiring || !TriggerSettings.enabled) return
        heldPointerId = pointerId
        engine.start(downNs)
        triggerView.isFiring = true
    }

    private fun stopFiring(releaseNs: Long, reason: String) {
        engine.stop(releaseNs, reason)
        heldPointerId = MotionEvent.INVALID_POINTER_ID
        triggerView.isFiring = false
    }

    private fun updateBounds() {
        val screen = windowManager.currentWindowMetrics.bounds
        val radius = (TriggerSettings.radiusDp * density).roundToInt().coerceAtLeast(MIN_RADIUS_PX)
        val trigger = TriggerSettings.triggerPosition

        if (!trigger.isSet) trigger.set(screen.width() * 0.8f, screen.height() * 0.7f)

        triggerWindow.setBounds(trigger.x, trigger.y, 2 * radius, 2 * radius)
    }

    private fun measureScreenOffset() {
        if (triggerView.parent == null) return
        triggerView.getLocationOnScreen(locationOnScreen)
        screenOffsetX = locationOnScreen[0] - triggerWindow.left
        screenOffsetY = locationOnScreen[1] - triggerWindow.top
        updateTapPoint()
    }

    private fun updateTapPoint() {
        val left = triggerWindow.left + screenOffsetX
        val top = triggerWindow.top + screenOffsetY
        val tapX = left + triggerWindow.width / 2
        val tapY = top + triggerWindow.height / 2
        engine.configure(tapX.toFloat(), tapY.toFloat(), TriggerSettings.pressMs, TriggerSettings.periodMs)
        updateTouchableRegion(tapX - left, tapY - top)
    }

    /**
     * Injected taps are hit-tested like real ones, so a tap point under the trigger needs a hole in
     * the trigger's touchable region to reach the app below.
     */
    private fun updateTouchableRegion(tapX: Int, tapY: Int) {
        val surfaceControl = triggerView.rootSurfaceControl ?: return
        val bounds = Rect(0, 0, triggerWindow.width, triggerWindow.height)
        if (!bounds.contains(tapX, tapY)) {
            surfaceControl.setTouchableRegion(null)
            return
        }
        val region = Region(bounds)
        region.op(Rect(tapX - 1, tapY - 1, tapX + 2, tapY + 2), Region.Op.DIFFERENCE)
        surfaceControl.setTouchableRegion(region)
    }

    private fun onTriggerTouch(event: MotionEvent): Boolean {
        val action = event.actionMasked
        val isDown = action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN
        when {
            event.isInjected(event.actionIndex) -> if (isDown) SessionRecorder.selfHits++
            TriggerSettings.fireMode == FireMode.TOGGLE -> if (isDown) toggleFiring(event)
            else -> onHoldTouch(event)
        }
        return true
    }

    private fun toggleFiring(event: MotionEvent) {
        if (engine.isFiring) {
            stopFiring(event.eventTimeNanos, "toggle tap")
        } else {
            startFiring(event.eventTimeNanos, event.getPointerId(event.actionIndex))
        }
    }

    private fun onHoldTouch(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> startFiring(event.eventTimeNanos, event.getPointerId(0))
            MotionEvent.ACTION_POINTER_UP -> if (event.getPointerId(event.actionIndex) == heldPointerId) {
                stopFiring(event.eventTimeNanos, "finger up")
            }
            MotionEvent.ACTION_UP -> stopFiring(event.eventTimeNanos, "finger up")
            MotionEvent.ACTION_CANCEL -> stopFiring(event.eventTimeNanos, "touch cancelled by system")
        }
    }

    private companion object {
        const val MIN_RADIUS_PX = 8
    }
}
