package dev.rapidfire.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View

class TargetMarkerView(context: Context) : View(context) {

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        color = Color.YELLOW
    }
    private val crosshairPaint = Paint().apply {
        strokeWidth = 2f
        color = Color.YELLOW
    }

    override fun onDraw(canvas: Canvas) {
        val centerX = width / 2f
        val centerY = height / 2f
        val radius = minOf(centerX, centerY) - ringPaint.strokeWidth
        canvas.drawCircle(centerX, centerY, radius, ringPaint)
        canvas.drawLine(centerX - radius, centerY, centerX + radius, centerY, crosshairPaint)
        canvas.drawLine(centerX, centerY - radius, centerX, centerY + radius, crosshairPaint)
    }
}
