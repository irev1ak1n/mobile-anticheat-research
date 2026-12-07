package dev.rapidfire.diagnostics

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import dev.rapidfire.R
import dev.rapidfire.engine.isInjected

/** Records when injected taps actually arrive in an app window. */
class TouchPadView(context: Context) : View(context) {

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 16 * resources.displayMetrics.density
        textAlign = Paint.Align.CENTER
    }

    init {
        setBackgroundColor(0xFF263238.toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val receivedTaps = resources.getString(R.string.pad_received_taps, SessionRecorder.receivedTaps)
        canvas.drawText(resources.getString(R.string.pad_hint), width / 2f, height / 2f - 12, textPaint)
        canvas.drawText(receivedTaps, width / 2f, height / 2f + 36, textPaint)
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
}
