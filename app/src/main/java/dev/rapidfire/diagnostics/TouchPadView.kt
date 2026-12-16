package dev.rapidfire.diagnostics

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import dev.rapidfire.R
import dev.rapidfire.engine.isInjected
import dev.rapidfire.ui.Fonts
import dev.rapidfire.ui.Palette
import dev.rapidfire.ui.dpf

/** Records when injected taps actually arrive in an app window. */
class TouchPadView(context: Context) : View(context) {

    private val density = resources.displayMetrics.density

    private val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Palette.light
        style = Paint.Style.STROKE
        strokeWidth = context.dpf(1f)
    }
    private val bracketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Palette.light
        style = Paint.Style.STROKE
        strokeWidth = context.dpf(2f)
    }
    private val plusPaint = textPaint(size = 26f, color = Palette.text)
    private val hintPaint = textPaint(size = 11f, color = Palette.soft).apply { letterSpacing = 0.14f }
    private val countPaint = textPaint(size = 11f, color = Palette.muted)

    init {
        setBackgroundColor(Palette.background)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawRect(0.5f, 0.5f, w - 0.5f, h - 0.5f, framePaint)
        drawBrackets(canvas, w, h)

        val centre = w / 2f
        canvas.drawText("+", centre, h / 2f - 14 * density, plusPaint)
        canvas.drawText(resources.getString(R.string.pad_hint).uppercase(), centre, h / 2f + 8 * density, hintPaint)
        canvas.drawText(
            resources.getString(R.string.pad_received_taps, SessionRecorder.receivedTaps),
            centre,
            h / 2f + 30 * density,
            countPaint,
        )
    }

    private fun drawBrackets(canvas: Canvas, w: Float, h: Float) {
        val inset = 8 * density
        val arm = 14 * density
        val left = inset
        val top = inset
        val right = w - inset
        val bottom = h - inset
        canvas.drawLines(floatArrayOf(left, top, left + arm, top, left, top, left, top + arm), bracketPaint)
        canvas.drawLines(floatArrayOf(right, bottom, right - arm, bottom, right, bottom, right, bottom - arm), bracketPaint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val deliveredNs = System.nanoTime()
        val injected = event.isInjected(event.actionIndex)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN ->
                if (injected) SessionRecorder.onTapReceived(deliveredNs, event.eventTimeNanos) else onFingerDown()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP ->
                if (injected) SessionRecorder.completedTaps++ else onFingerUp()
            MotionEvent.ACTION_CANCEL -> onCancel(event)
        }
        return true
    }

    private fun onFingerDown() {
        SessionRecorder.fingersOnPad++
        if (SessionRecorder.isSessionActive) SessionRecorder.manualTouches++
    }

    private fun onFingerUp() {
        if (SessionRecorder.fingersOnPad > 0) SessionRecorder.fingersOnPad--
    }

    private fun onCancel(event: MotionEvent) {
        val fingers = (0 until event.pointerCount).count { !event.isInjected(it) }
        if (fingers == 0) {
            SessionRecorder.cancelledTaps++
            return
        }
        if (SessionRecorder.isSessionActive) SessionRecorder.cancelledManualTouches += fingers
        SessionRecorder.fingersOnPad = 0
    }

    private fun textPaint(size: Float, color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, size, resources.displayMetrics)
        textAlign = Paint.Align.CENTER
        typeface = Fonts.mono
    }
}
