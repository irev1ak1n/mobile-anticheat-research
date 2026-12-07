package dev.rapidfire.engine

import android.view.MotionEvent

/** Gestures dispatched by an accessibility service carry no tool type; real fingers always do. */
fun MotionEvent.isInjected(pointerIndex: Int): Boolean =
    getToolType(pointerIndex) == MotionEvent.TOOL_TYPE_UNKNOWN
