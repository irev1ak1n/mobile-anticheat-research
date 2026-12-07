package dev.touchorigin.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BlockPolicyTest {

    private val tool = GestureService("tool", isAccessibilityTool = true)
    private val other = GestureService("other", isAccessibilityTool = false)

    private fun blocked(mode: GuardMode, services: List<GestureService>) =
        Origin.entries.filter { BlockPolicy.blocks(mode, it, services) }.toSet()

    @Test
    fun `observe never blocks`() {
        assertEquals(emptySet<Origin>(), blocked(GuardMode.OBSERVE, listOf(other)))
    }

    @Test
    fun `untrusted mode blocks only non-tool injection`() {
        val expected = setOf(Origin.ACCESSIBILITY_SERVICE)
        assertEquals(expected, blocked(GuardMode.BLOCK_UNTRUSTED_ACCESSIBILITY, listOf(other)))
        assertEquals(expected, blocked(GuardMode.BLOCK_UNTRUSTED_ACCESSIBILITY, listOf(tool, other)))
        assertEquals(expected, blocked(GuardMode.BLOCK_UNTRUSTED_ACCESSIBILITY, emptyList()))
    }

    @Test
    fun `untrusted mode trusts injection when every gesture service is a tool`() {
        assertFalse(
            BlockPolicy.blocks(GuardMode.BLOCK_UNTRUSTED_ACCESSIBILITY, Origin.ACCESSIBILITY_SERVICE, listOf(tool)),
        )
    }

    @Test
    fun `strict mode blocks every synthetic origin and no hardware origin`() {
        val expected = setOf(Origin.ACCESSIBILITY_SERVICE, Origin.ACCESSIBILITY_TOOL, Origin.VIRTUAL_DEVICE)
        assertEquals(expected, blocked(GuardMode.BLOCK_ALL_SYNTHETIC, listOf(tool)))
        assertTrue(Origin.FLAGGED_HARDWARE !in expected)
    }
}
