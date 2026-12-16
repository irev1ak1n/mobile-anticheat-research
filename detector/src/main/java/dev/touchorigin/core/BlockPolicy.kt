package dev.touchorigin.core

enum class GuardMode { OBSERVE, BLOCK_UNTRUSTED_ACCESSIBILITY, BLOCK_ALL_SYNTHETIC }

/** An enabled accessibility service that is allowed to perform gestures. */
data class GestureService(val id: String, val isAccessibilityTool: Boolean)

object BlockPolicy {
    /**
     * Android 14 and 15 do not mark which injected events come from an accessibility tool. There, an
     * injected touch is trusted only if every enabled gesture service declares itself a tool.
     */
    fun blocks(mode: GuardMode, origin: Origin, gestureServices: List<GestureService>): Boolean = when (mode) {
        GuardMode.OBSERVE -> false
        GuardMode.BLOCK_UNTRUSTED_ACCESSIBILITY ->
            origin == Origin.ACCESSIBILITY_SERVICE && !onlyTools(gestureServices)
        GuardMode.BLOCK_ALL_SYNTHETIC -> origin == Origin.ACCESSIBILITY_SERVICE ||
            origin == Origin.ACCESSIBILITY_TOOL ||
            origin == Origin.VIRTUAL_DEVICE
    }

    private fun onlyTools(services: List<GestureService>) =
        services.isNotEmpty() && services.all { it.isAccessibilityTool }
}
