package dev.touchorigin

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.widget.Button

/**
 * The protected control. It records what reaches it after both the app's filter and Android's own
 * view filtering, and whether an activation came with a touch or from an accessibility action.
 */
@SuppressLint("ViewConstructor")
class TargetView(context: Context, private val log: EventLog) : Button(context) {

    private var touchReleased = false
    var activations = 0

    init {
        id = ID
        setText(R.string.target_label)
        contentDescription = DESCRIPTION
        setOnClickListener {
            activations++
            log.add(mapOf("kind" to "click", "deliveredNs" to System.nanoTime(), "touchBacked" to touchReleased))
            touchReleased = false
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP) touchReleased = true
        if (event.actionMasked == MotionEvent.ACTION_DOWN) touchReleased = false
        log.add(
            mapOf(
                "kind" to "control",
                "deliveredNs" to System.nanoTime(),
                "eventNs" to event.eventTimeNanos,
                "action" to MotionEvent.actionToString(event.actionMasked),
                "deviceId" to event.deviceId,
                "flags" to "0x%x".format(event.flags),
                "toolType" to event.getToolType(event.actionIndex),
            ),
        )
        return super.onTouchEvent(event)
    }

    companion object {
        const val ID = 0x00FACADE
        const val DESCRIPTION = "touchorigin-target"
    }
}
