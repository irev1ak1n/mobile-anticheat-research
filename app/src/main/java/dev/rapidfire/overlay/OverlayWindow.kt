package dev.rapidfire.overlay

import android.annotation.SuppressLint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import dev.rapidfire.ui.ScreenFit
import kotlin.math.abs
import kotlin.math.roundToInt

/** A draggable accessibility overlay window positioned by its centre, kept inside [screenBounds]. */
class OverlayWindow(
    private val windowManager: WindowManager,
    private val view: View,
    private val screenBounds: () -> Rect,
) {

    private val params = createLayoutParams()
    private var dragStartRawX = 0f
    private var dragStartRawY = 0f
    private var dragStartLeft = 0
    private var dragStartTop = 0

    val left: Int get() = params.x
    val top: Int get() = params.y
    val width: Int get() = params.width
    val height: Int get() = params.height
    val centerX: Float get() = params.x + params.width / 2f
    val centerY: Float get() = params.y + params.height / 2f

    var alpha: Float
        get() = params.alpha
        set(value) {
            params.alpha = value
        }

    var isTouchable: Boolean
        get() = params.flags and LayoutParams.FLAG_NOT_TOUCHABLE == 0
        set(value) {
            params.flags = if (value) {
                params.flags and LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            } else {
                params.flags or LayoutParams.FLAG_NOT_TOUCHABLE
            }
        }

    fun setBounds(centerX: Float, centerY: Float, width: Int, height: Int) {
        params.width = width
        params.height = height
        params.x = (centerX - width / 2f).roundToInt()
        params.y = (centerY - height / 2f).roundToInt()
    }

    fun show() {
        if (view.parent == null) windowManager.addView(view, params) else windowManager.updateViewLayout(view, params)
    }

    fun hide() {
        if (view.parent != null) windowManager.removeView(view)
    }

    fun removeImmediately() {
        if (view.parent != null) windowManager.removeViewImmediate(view)
    }

    fun beginDrag(event: MotionEvent) {
        dragStartRawX = event.rawX
        dragStartRawY = event.rawY
        dragStartLeft = params.x
        dragStartTop = params.y
    }

    fun continueDrag(event: MotionEvent) {
        val screen = screenBounds()
        val left = dragStartLeft + (event.rawX - dragStartRawX).roundToInt()
        val top = dragStartTop + (event.rawY - dragStartRawY).roundToInt()
        val centerX = ScreenFit.clampCenter(left + params.width / 2f, params.width, screen.width())
        val centerY = ScreenFit.clampCenter(top + params.height / 2f, params.height, screen.height())
        params.x = (centerX - params.width / 2f).roundToInt()
        params.y = (centerY - params.height / 2f).roundToInt()
        windowManager.updateViewLayout(view, params)
    }

    fun isDraggedBeyond(slop: Int, event: MotionEvent): Boolean =
        abs(event.rawX - dragStartRawX) > slop || abs(event.rawY - dragStartRawY) > slop

    // Positions are absolute screen coordinates, so they must not be mirrored in RTL locales.
    @SuppressLint("RtlHardcoded")
    private fun createLayoutParams() = LayoutParams(
        0,
        0,
        LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or
            LayoutParams.FLAG_NOT_TOUCH_MODAL or
            LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            LayoutParams.FLAG_SPLIT_TOUCH,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        fitInsetsTypes = 0
        windowAnimations = 0
    }
}
