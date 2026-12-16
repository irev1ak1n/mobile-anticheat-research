package dev.touchorigin.core

enum class Origin {
    /** No marker of synthetic input. */
    HARDWARE,

    /**
     * Carries the accessibility flag but has a real tool type. Android's accessibility input filter
     * has marked real touches this way on some versions, so this is not evidence of injection.
     */
    FLAGGED_HARDWARE,

    /** Injected by an accessibility service that did not identify itself as an accessibility tool. */
    ACCESSIBILITY_SERVICE,

    /** Injected by a service that declares itself an accessibility tool (Android 16 and later). */
    ACCESSIBILITY_TOOL,

    /** Virtual input device without the accessibility flag, for example `adb shell input`. */
    VIRTUAL_DEVICE,

    /** Unknown tool type and no other marker. */
    UNDETERMINED,
}

object OriginClassifier {
    /** `MotionEvent.FLAG_IS_ACCESSIBILITY_EVENT`, hidden from the public SDK. */
    const val FLAG_ACCESSIBILITY = 0x800

    /** `MotionEvent.FLAG_INJECTED_FROM_ACCESSIBILITY_TOOL`, hidden from the public SDK. */
    const val FLAG_ACCESSIBILITY_TOOL = 0x1000

    const val TOOL_TYPE_UNKNOWN = 0
    private const val VIRTUAL_DEVICE_ID = -1

    fun classify(record: TouchRecord): Origin {
        val flagged = record.flags and FLAG_ACCESSIBILITY != 0
        val unknownTool = record.toolType == TOOL_TYPE_UNKNOWN
        return when {
            flagged && unknownTool -> if (isFromTool(record)) Origin.ACCESSIBILITY_TOOL else Origin.ACCESSIBILITY_SERVICE
            flagged -> Origin.FLAGGED_HARDWARE
            record.deviceId == VIRTUAL_DEVICE_ID -> Origin.VIRTUAL_DEVICE
            unknownTool -> Origin.UNDETERMINED
            else -> Origin.HARDWARE
        }
    }

    /** Android's injector can set the tool flag on its own CANCEL events, whichever service sent the gesture. */
    private fun isFromTool(record: TouchRecord) =
        record.action != Action.CANCEL && record.flags and FLAG_ACCESSIBILITY_TOOL != 0
}
