package dev.rapidfire.overlay

import android.annotation.SuppressLint
import android.graphics.Rect
import android.graphics.Region
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import dev.rapidfire.FireService
import dev.rapidfire.diagnostics.SessionRecorder
import dev.rapidfire.engine.TapEngine
import dev.rapidfire.engine.isInjected
import dev.rapidfire.settings.FireMode
import dev.rapidfire.settings.TriggerSettings
import kotlin.math.roundToInt

/**
 * Owns the trigger, target marker and control pill windows and starts or stops the [engine] from
 * touches on the trigger. Confined to the service's input thread.
 */
@SuppressLint("ClickableViewAccessibility")
class TriggerOverlay(private val service: FireService, private val engine: TapEngine) {

    @Volatile
    var isEditing = false
        private set

    private val windowManager = service.getSystemService(WindowManager::class.java)
    private val touchSlop = ViewConfiguration.get(service).scaledTouchSlop
    private val density get() = service.resources.displayMetrics.density

    private val triggerView = TriggerView(service)
    private val targetView = TargetMarkerView(service)
    private val pillView = ControlPillView(service)

    private val triggerWindow = OverlayWindow(windowManager, triggerView)
    private val targetWindow = OverlayWindow(windowManager, targetView).apply { alpha = TARGET_ALPHA }
    private val pillWindow = OverlayWindow(windowManager, pillView).apply { alpha = PILL_ALPHA }

    private var heldPointerId = MotionEvent.INVALID_POINTER_ID
    private var isDraggingPill = false

    /** Difference between the requested and the actual on-screen position of the trigger window. */
    private var screenOffsetX = 0
    private var screenOffsetY = 0
    private val locationOnScreen = IntArray(2)

    init {
        triggerView.setOnTouchListener { _, event -> onTriggerTouch(event) }
        targetView.setOnTouchListener { _, event -> isEditing && onEditDrag(targetWindow, event, ::onTargetMoved) }
        pillView.setOnTouchListener { _, event -> onPillTouch(event) }
    }

    fun refresh() {
        if (engine.isFiring) stopFiring("settings changed")
        updateBounds()
        triggerWindow.alpha = TriggerSettings.opacityPercent / 100f
        targetWindow.isTouchable = isEditing

        val enabled = TriggerSettings.enabled
        triggerView.isEditing = isEditing
        if (enabled) triggerWindow.show() else triggerWindow.hide()
        if (enabled && TriggerSettings.useSeparateTarget) targetWindow.show() else targetWindow.hide()
        pillWindow.show()
        pillView.update(enabled, isEditing)

        updateTapPoint()
        triggerView.post(::measureScreenOffset)
    }

    fun setEditing(editing: Boolean) {
        if (editing) stopFiring("edit mode")
        isEditing = editing
        refresh()
        FireService.notifyStateChanged()
    }

    fun setEnabled(enabled: Boolean) {
        if (!enabled) stopFiring("disabled")
        TriggerSettings.enabled = enabled
        TriggerSettings.save()
        refresh()
        FireService.notifyStateChanged()
    }

    fun stopFiring(reason: String) = stopFiring(System.nanoTime(), reason)

    fun remove() {
        stopFiring("overlay removed")
        triggerWindow.removeImmediately()
        targetWindow.removeImmediately()
        pillWindow.removeImmediately()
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
        val target = TriggerSettings.targetPosition
        val pill = TriggerSettings.pillPosition

        if (!trigger.isSet) trigger.set(screen.width() * 0.8f, screen.height() * 0.7f)
        if (!target.isSet) target.set(trigger.x, trigger.y + radius + TARGET_GAP_DP * density)
        if (!pill.isSet) pill.set(screen.width() / 2f, PILL_TOP_DP * density)

        val targetRadius = (TARGET_RADIUS_DP * density).roundToInt()
        triggerWindow.setBounds(trigger.x, trigger.y, 2 * radius, 2 * radius)
        targetWindow.setBounds(target.x, target.y, 2 * targetRadius, 2 * targetRadius)
        pillWindow.setBounds(
            pill.x,
            pill.y,
            (PILL_WIDTH_DP * density).roundToInt(),
            (PILL_HEIGHT_DP * density).roundToInt(),
        )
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
        val tapX: Int
        val tapY: Int
        if (TriggerSettings.useSeparateTarget) {
            tapX = (TriggerSettings.targetPosition.x + screenOffsetX).roundToInt()
            tapY = (TriggerSettings.targetPosition.y + screenOffsetY).roundToInt()
        } else {
            tapX = left + triggerWindow.width / 2
            tapY = top + triggerWindow.height / 2
        }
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
        if (isEditing || !bounds.contains(tapX, tapY)) {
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
            isEditing -> onEditDrag(triggerWindow, event, ::onTriggerMoved)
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

    private fun onEditDrag(window: OverlayWindow, event: MotionEvent, onFinished: () -> Unit): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> window.beginDrag(event)
            MotionEvent.ACTION_MOVE -> window.continueDrag(event)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> onFinished()
        }
        return true
    }

    private fun onTriggerMoved() {
        TriggerSettings.triggerPosition.set(triggerWindow.centerX, triggerWindow.centerY)
        TriggerSettings.save()
        triggerView.post(::measureScreenOffset)
    }

    private fun onTargetMoved() {
        TriggerSettings.targetPosition.set(targetWindow.centerX, targetWindow.centerY)
        TriggerSettings.save()
        updateTapPoint()
    }

    private fun onPillTouch(event: MotionEvent): Boolean {
        if (event.isInjected(event.actionIndex)) return true
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (engine.isFiring) stopFiring(event.eventTimeNanos, "control pill")
                isDraggingPill = false
                pillWindow.beginDrag(event)
            }
            MotionEvent.ACTION_MOVE -> {
                if (pillWindow.isDraggedBeyond(touchSlop, event)) isDraggingPill = true
                if (isDraggingPill) pillWindow.continueDrag(event)
            }
            MotionEvent.ACTION_UP -> when {
                isDraggingPill -> {
                    TriggerSettings.pillPosition.set(pillWindow.centerX, pillWindow.centerY)
                    TriggerSettings.save()
                }
                event.x < pillView.width / 2f -> setEnabled(!TriggerSettings.enabled)
                else -> setEditing(!isEditing)
            }
        }
        return true
    }

    private companion object {
        const val MIN_RADIUS_PX = 8
        const val TARGET_RADIUS_DP = 14
        const val TARGET_GAP_DP = 16
        const val TARGET_ALPHA = 0.9f
        const val PILL_WIDTH_DP = 150
        const val PILL_HEIGHT_DP = 40
        const val PILL_TOP_DP = 48
        const val PILL_ALPHA = 0.85f
    }
}
