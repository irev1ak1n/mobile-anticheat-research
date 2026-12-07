package dev.rapidfire.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View

class TriggerView(context: Context) : View(context) {

    var isFiring = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    var isEditing = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }
    private val crosshairPaint = Paint().apply {
        strokeWidth = 2f
        color = Color.WHITE
    }

    override fun onDraw(canvas: Canvas) {
        val centerX = width / 2f
        val centerY = height / 2f
        val radius = minOf(centerX, centerY) - ringPaint.strokeWidth
        val crosshair = radius * 0.25f

        fillPaint.color = when {
            isEditing -> EDITING_COLOR
            isFiring -> FIRING_COLOR
            else -> IDLE_COLOR
        }
        ringPaint.color = if (isEditing) Color.YELLOW else Color.WHITE

        canvas.drawCircle(centerX, centerY, radius, fillPaint)
        canvas.drawCircle(centerX, centerY, radius, ringPaint)
        canvas.drawLine(centerX - crosshair, centerY, centerX + crosshair, centerY, crosshairPaint)
        canvas.drawLine(centerX, centerY - crosshair, centerX, centerY + crosshair, crosshairPaint)
    }

    private companion object {
        const val EDITING_COLOR = 0xFF2979FF.toInt()
        const val FIRING_COLOR = 0xFFFF1744.toInt()
        const val IDLE_COLOR = 0xFF9E9E9E.toInt()
    }
}
