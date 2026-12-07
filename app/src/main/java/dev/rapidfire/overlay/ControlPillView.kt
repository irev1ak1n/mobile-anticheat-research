package dev.rapidfire.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import dev.rapidfire.R

/** Floating control: the left half toggles the trigger, the right half toggles edit mode. */
class ControlPillView(context: Context) : View(context) {

    private var isTriggerEnabled = true
    private var isEditing = false

    private val density = resources.displayMetrics.density
    private val bounds = RectF()
    private val backgroundPaint = fillPaint(0xE0202020.toInt())
    private val enabledPaint = fillPaint(0xFF2E7D32.toInt())
    private val disabledPaint = fillPaint(0xFF616161.toInt())
    private val editingPaint = fillPaint(0xFF1565C0.toInt())
    private val textPaint = fillPaint(Color.WHITE).apply {
        textSize = 14 * density
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    fun update(isTriggerEnabled: Boolean, isEditing: Boolean) {
        this.isTriggerEnabled = isTriggerEnabled
        this.isEditing = isEditing
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val padding = 3 * density
        val middle = w / 2f

        canvas.drawPill(0f, 0f, w, h, backgroundPaint)
        canvas.drawPill(
            padding, padding, middle - padding / 2, h - padding,
            if (isTriggerEnabled) enabledPaint else disabledPaint,
        )
        if (isEditing) canvas.drawPill(middle + padding / 2, padding, w - padding, h - padding, editingPaint)

        val baseline = h / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
        val enabledLabel = if (isTriggerEnabled) R.string.pill_on else R.string.pill_off
        val editLabel = if (isEditing) R.string.pill_done else R.string.pill_edit
        canvas.drawText(resources.getString(enabledLabel), w / 4f, baseline, textPaint)
        canvas.drawText(resources.getString(editLabel), w * 3f / 4f, baseline, textPaint)
    }

    private fun Canvas.drawPill(left: Float, top: Float, right: Float, bottom: Float, paint: Paint) {
        val cornerRadius = this@ControlPillView.height / 2f
        bounds.set(left, top, right, bottom)
        drawRoundRect(bounds, cornerRadius, cornerRadius, paint)
    }

    private fun fillPaint(fillColor: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillColor }
}
