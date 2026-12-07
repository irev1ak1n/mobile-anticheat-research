package dev.touchorigin.core

enum class Action { DOWN, UP, MOVE, CANCEL, OTHER }

/** The parts of one pointer's MotionEvent that classification depends on. */
data class TouchRecord(
    val action: Action,
    val eventTimeNs: Long,
    val toolType: Int,
    val deviceId: Int,
    val flags: Int,
    val x: Float,
    val y: Float,
)
