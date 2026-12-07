package dev.touchorigin

import android.content.Context
import android.view.MotionEvent
import android.widget.FrameLayout
import dev.touchorigin.core.BlockPolicy
import dev.touchorigin.core.GestureService
import dev.touchorigin.core.GuardMode
import dev.touchorigin.core.Origin
import dev.touchorigin.core.OriginClassifier
import dev.touchorigin.core.TouchRecord

/**
 * Classifies every event before the protected control can receive it, and withholds the whole
 * gesture when the policy rejects its first event.
 */
class GuardedLayout(context: Context) : FrameLayout(context) {

    var mode = GuardMode.OBSERVE
    var verifyEvents = false
    var gestureServices: List<GestureService> = emptyList()
    var listener: ((TouchRecord, Origin) -> Unit)? = null
    lateinit var log: EventLog

    private val inspector = InputInspector(context)
    private var blockedDownTime = NONE

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val deliveredNs = System.nanoTime()
        val record = inspector.record(event)
        val origin = OriginClassifier.classify(record)
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            blockedDownTime = if (BlockPolicy.blocks(mode, origin, gestureServices)) event.downTime else NONE
        }
        val blocked = event.downTime == blockedDownTime
        val classifyNs = System.nanoTime() - deliveredNs

        val row = inspector.describe(event, record).toMutableMap()
        row += mapOf(
            "kind" to "window",
            "origin" to origin,
            "blocked" to blocked,
            "deliveredNs" to deliveredNs,
            "classifyNs" to classifyNs,
        )
        val action = event.actionMasked
        if (verifyEvents && (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_UP)) {
            row += inspector.verify(event)
        }
        log.add(row)
        listener?.invoke(record, origin)

        return blocked || super.dispatchTouchEvent(event)
    }

    private companion object {
        const val NONE = -1L
    }
}
