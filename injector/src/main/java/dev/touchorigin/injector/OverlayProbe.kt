package dev.touchorigin.injector

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import java.io.File

/** A strip on top of other apps that records how the touches delivered to such a window are marked. */
class OverlayProbe(private val context: Context, private val type: Int) {

    private var view: View? = null

    @SuppressLint("ClickableViewAccessibility")
    fun show(y: Int, height: Int): String {
        hide()
        val log = File(context.filesDir, "overlay.csv")
        log.writeText("action,toolType,deviceId,flags,eventNs\n")
        val strip = View(context).apply {
            setBackgroundColor(0x553F51B5)
            setOnTouchListener { _, event ->
                log.appendText(
                    "${MotionEvent.actionToString(event.actionMasked)},${event.getToolType(event.actionIndex)}," +
                        "${event.deviceId},0x${Integer.toHexString(event.flags)},${event.eventTime * 1_000_000}\n",
                )
                true
            }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            height,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP
            this.y = y
        }
        context.getSystemService(WindowManager::class.java).addView(strip, params)
        view = strip
        return "shown"
    }

    fun hide(): String {
        view?.let { context.getSystemService(WindowManager::class.java).removeView(it) }
        view = null
        return "removed"
    }
}
