package dev.rapidfire.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ScreenFitTest {

    @Test
    fun `a window already on screen stays where it is`() {
        assertEquals(500f, ScreenFit.clampCenter(500f, 150, 1560))
    }

    @Test
    fun `a window touching an edge is left alone`() {
        assertEquals(75f, ScreenFit.clampCenter(75f, 150, 1560))
        assertEquals(1485f, ScreenFit.clampCenter(1485f, 150, 1560))
    }

    @Test
    fun `a window below the bottom edge is pulled back`() {
        // Saved at 1649 on a 2340 px tall screen, then the screen dropped to 1560 px.
        assertEquals(1485f, ScreenFit.clampCenter(1649f, 150, 1560))
    }

    @Test
    fun `a window past the right or top edge is pulled back`() {
        assertEquals(645f, ScreenFit.clampCenter(900f, 150, 720))
        assertEquals(75f, ScreenFit.clampCenter(-30f, 150, 1560))
    }

    @Test
    fun `a window wider than the screen is centred`() {
        assertEquals(50f, ScreenFit.clampCenter(10f, 300, 100))
    }
}
