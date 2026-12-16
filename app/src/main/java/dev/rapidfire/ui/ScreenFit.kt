package dev.rapidfire.ui

/**
 * Saved positions are raw pixels, so they can fall off the screen after a resolution change.
 */
object ScreenFit {

    /** Centre that keeps a window of [size] inside a screen of [limit] pixels. */
    fun clampCenter(center: Float, size: Int, limit: Int): Float {
        if (size >= limit) return limit / 2f

        val half = size / 2f
        return center.coerceIn(half, limit - half)
    }

    /**
     * Leaves a window that is fully on screen where it is. Any other window moves clear of the
     * system bars, so it does not end up on top of the navigation buttons.
     */
    fun fitCenter(center: Float, size: Int, limit: Int, startInset: Int, endInset: Int): Float {
        val half = size / 2f
        if (center - half >= 0f && center + half <= limit) return center

        val lowest = startInset + half
        val highest = limit - endInset - half
        if (lowest > highest) return (startInset + limit - endInset) / 2f

        return center.coerceIn(lowest, highest)
    }
}
