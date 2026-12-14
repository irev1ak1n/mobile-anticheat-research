package dev.rapidfire.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ScreenFitTest {

    @Test
    fun `clamp leaves a window on screen where it is`() {
        assertEquals(500f, ScreenFit.clampCenter(500f, 150, 1560))
        assertEquals(75f, ScreenFit.clampCenter(75f, 150, 1560))
        assertEquals(1485f, ScreenFit.clampCenter(1485f, 150, 1560))
    }

    @Test
    fun `clamp pulls a window back from any edge`() {
        assertEquals(1485f, ScreenFit.clampCenter(1649f, 150, 1560))
        assertEquals(645f, ScreenFit.clampCenter(900f, 150, 720))
        assertEquals(75f, ScreenFit.clampCenter(-30f, 150, 1560))
    }

    @Test
    fun `clamp centres a window wider than the screen`() {
        assertEquals(50f, ScreenFit.clampCenter(10f, 300, 100))
    }

    @Test
    fun `fit leaves a window on screen alone, even over the bars`() {
        assertEquals(500f, ScreenFit.fitCenter(500f, 150, 1560, 60, 90))
        assertEquals(1480f, ScreenFit.fitCenter(1480f, 100, 1560, 60, 90))
    }

    @Test
    fun `fit moves a window below the screen to just above the navigation bar`() {
        // Saved at 1649 on a 2340 px tall screen, then the screen dropped to 1560 px.
        assertEquals(1395f, ScreenFit.fitCenter(1649f, 150, 1560, 60, 90))
    }

    @Test
    fun `fit moves a window past the top below the status bar`() {
        assertEquals(135f, ScreenFit.fitCenter(-30f, 150, 1560, 60, 90))
    }

    @Test
    fun `fit works with the bars at the sides`() {
        assertEquals(1395f, ScreenFit.fitCenter(1700f, 150, 1560, 0, 90))
        assertEquals(645f, ScreenFit.fitCenter(900f, 150, 720, 0, 0))
    }

    @Test
    fun `fit centres a window that cannot fit between the bars`() {
        assertEquals(125f, ScreenFit.fitCenter(300f, 300, 200, 50, 0))
    }
}
