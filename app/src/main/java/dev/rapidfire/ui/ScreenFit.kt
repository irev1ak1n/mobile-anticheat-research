package dev.rapidfire.ui

object ScreenFit {

    /**
     * Centre that keeps a window of [size] inside a screen of [limit] pixels. Saved positions are
     * raw pixels, so they can fall off the screen after a resolution change.
     */
    fun clampCenter(center: Float, size: Int, limit: Int): Float {
        if (size >= limit) return limit / 2f

        val half = size / 2f
        return center.coerceIn(half, limit - half)
    }
}
