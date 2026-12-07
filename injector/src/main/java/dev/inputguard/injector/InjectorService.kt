package dev.inputguard.injector

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Path
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.io.File

/**
 * Test fixture that produces known accessibility input with fixed timing, so the detector can be
 * checked against both declarations of `isAccessibilityTool`. Not a product.
 */
class InjectorService : AccessibilityService() {

    private var overlay: View? = null

    override fun onServiceConnected() {
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        removeOverlay()
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    fun execute(command: Intent): String = when (command.getStringExtra("cmd")) {
        "tap" -> tap(command)
        "click" -> clickTarget(command.getStringExtra("target").orEmpty())
        "overlay" -> showOverlay(command.getIntExtra("y", 0), command.getIntExtra("height", 300))
        "hide" -> "removed".also { removeOverlay() }
        else -> "unknown command"
    }

    private fun tap(command: Intent): String {
        val x = command.getIntExtra("x", 0).toFloat()
        val y = command.getIntExtra("y", 0).toFloat()
        val count = command.getIntExtra("count", 1)
        val periodMs = command.getIntExtra("period", 100).toLong()
        val pressMs = command.getIntExtra("press", 20).toLong()
        require(count >= 1 && pressMs >= 1 && periodMs > pressMs)
        dispatchBatch(Path().apply { moveTo(x, y) }, count, periodMs, pressMs)
        return "tapping"
    }

    private fun dispatchBatch(path: Path, remaining: Int, periodMs: Long, pressMs: Long) {
        val size = minOf(remaining, GestureDescription.getMaxStrokeCount())
        val gesture = GestureDescription.Builder().apply {
            repeat(size) { addStroke(GestureDescription.StrokeDescription(path, it * periodMs, pressMs)) }
        }.build()
        val next = object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                if (remaining > size) dispatchBatch(path, remaining - size, periodMs, pressMs)
            }
        }
        dispatchGesture(gesture, next, null)
    }

    /** Activates a node through the accessibility tree, without any touch event. */
    private fun clickTarget(description: String): String {
        val node = rootInActiveWindow?.let { find(it, description) } ?: return "node not visible"
        return if (node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) "clicked" else "click refused"
    }

    private fun find(node: AccessibilityNodeInfo, description: String): AccessibilityNodeInfo? {
        if (node.contentDescription?.toString() == description) return node
        for (i in 0 until node.childCount) {
            find(node.getChild(i) ?: continue, description)?.let { return it }
        }
        return null
    }

    /** An accessibility overlay that records how touches delivered to such a window are marked. */
    @SuppressLint("ClickableViewAccessibility")
    private fun showOverlay(y: Int, height: Int): String {
        removeOverlay()
        val log = File(filesDir, "overlay.csv")
        log.writeText("action,toolType,deviceId,flags\n")
        val view = View(this).apply {
            setBackgroundColor(0x553F51B5)
            setOnTouchListener { _, event ->
                log.appendText(
                    "${MotionEvent.actionToString(event.actionMasked)},${event.getToolType(event.actionIndex)}," +
                        "${event.deviceId},0x${Integer.toHexString(event.flags)}\n",
                )
                true
            }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            height,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP
            this.y = y
        }
        getSystemService(WindowManager::class.java).addView(view, params)
        overlay = view
        return "shown"
    }

    private fun removeOverlay() {
        overlay?.let { getSystemService(WindowManager::class.java).removeView(it) }
        overlay = null
    }

    companion object {
        @Volatile
        var instance: InjectorService? = null
            private set
    }
}
