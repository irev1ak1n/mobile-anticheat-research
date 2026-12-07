package dev.touchorigin

import android.content.Context
import android.hardware.input.InputManager
import android.view.MotionEvent
import android.view.VerifiedMotionEvent
import dev.touchorigin.core.Action
import dev.touchorigin.core.OriginClassifier
import dev.touchorigin.core.TouchRecord

/** Converts framework events into the values the classifier and the log use. */
class InputInspector(context: Context) {

    private val inputManager = context.getSystemService(InputManager::class.java)

    fun record(event: MotionEvent): TouchRecord {
        val index = event.actionIndex
        return TouchRecord(
            action = when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> Action.DOWN
                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> Action.UP
                MotionEvent.ACTION_MOVE -> Action.MOVE
                MotionEvent.ACTION_CANCEL -> Action.CANCEL
                else -> Action.OTHER
            },
            eventTimeNs = event.eventTimeNanos,
            toolType = event.getToolType(index),
            deviceId = event.deviceId,
            flags = event.flags,
            x = event.getX(index),
            y = event.getY(index),
        )
    }

    fun describe(event: MotionEvent, record: TouchRecord): Map<String, Any> {
        val index = event.actionIndex
        return mapOf(
            "eventNs" to record.eventTimeNs,
            "action" to record.action,
            "pointerCount" to event.pointerCount,
            "pointerId" to event.getPointerId(index),
            "toolType" to record.toolType,
            "deviceId" to record.deviceId,
            "source" to "0x%x".format(event.source),
            "flags" to "0x%x".format(record.flags),
            "x" to record.x,
            "y" to record.y,
            "pressure" to event.getPressure(index),
            "size" to event.getSize(index),
            "touchMajor" to event.getTouchMajor(index),
            "xPrecision" to event.xPrecision,
            "yPrecision" to event.yPrecision,
        )
    }

    /** A blocking system call, so it is only made when a run asks for it. */
    fun verify(event: MotionEvent): Map<String, Any> {
        val start = System.nanoTime()
        val verified = inputManager.verifyInputEvent(event) as? VerifiedMotionEvent
        val elapsed = System.nanoTime() - start
        if (verified == null) return mapOf("verifyNs" to elapsed, "verified" to false)
        return mapOf(
            "verifyNs" to elapsed,
            "verified" to true,
            "verifiedDeviceId" to verified.deviceId,
            "verifiedAccessibility" to (verified.getFlag(OriginClassifier.FLAG_ACCESSIBILITY) == true),
        )
    }
}
