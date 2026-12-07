package dev.touchorigin.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class OriginClassifierTest {

    private fun origin(flags: Int, toolType: Int, deviceId: Int, action: Action = Action.DOWN) =
        OriginClassifier.classify(TouchRecord(action, 0, toolType, deviceId, flags, 1f, 1f))

    @Test
    fun `gesture from a service that is not a tool`() {
        assertEquals(Origin.ACCESSIBILITY_SERVICE, origin(flags = 0x800, toolType = 0, deviceId = -1))
    }

    @Test
    fun `gesture from an accessibility tool`() {
        assertEquals(Origin.ACCESSIBILITY_TOOL, origin(flags = 0x1800, toolType = 0, deviceId = -1))
    }

    @Test
    fun `tool flag on an injected cancel does not make the sender a tool`() {
        val cancelled = origin(flags = 0x1820, toolType = 0, deviceId = -1, action = Action.CANCEL)
        assertEquals(Origin.ACCESSIBILITY_SERVICE, cancelled)
    }

    @Test
    fun `finger on a touchscreen`() {
        assertEquals(Origin.HARDWARE, origin(flags = 0, toolType = 1, deviceId = 4))
    }

    @Test
    fun `real finger marked by the accessibility input filter is not treated as injected`() {
        assertEquals(Origin.FLAGGED_HARDWARE, origin(flags = 0x800, toolType = 1, deviceId = 4))
        assertEquals(Origin.FLAGGED_HARDWARE, origin(flags = 0x800, toolType = 1, deviceId = -1))
    }

    @Test
    fun `software injection without the accessibility flag`() {
        assertEquals(Origin.VIRTUAL_DEVICE, origin(flags = 0, toolType = 1, deviceId = -1))
    }

    @Test
    fun `unknown tool on a physical device is undetermined`() {
        assertEquals(Origin.UNDETERMINED, origin(flags = 0, toolType = 0, deviceId = 4))
    }

    @Test
    fun `obscured flags do not affect the result`() {
        assertEquals(Origin.HARDWARE, origin(flags = 0x3, toolType = 1, deviceId = 4))
    }
}
