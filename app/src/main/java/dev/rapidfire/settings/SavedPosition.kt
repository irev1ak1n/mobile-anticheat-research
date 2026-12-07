package dev.rapidfire.settings

import android.content.SharedPreferences

/** Centre of an overlay window in screen pixels, stored separately for portrait and landscape. */
class SavedPosition(private val keyPrefix: String) {
    private val xs = floatArrayOf(UNSET, UNSET)
    private val ys = floatArrayOf(UNSET, UNSET)

    private val orientation get() = if (TriggerSettings.isLandscape) 1 else 0

    val x: Float get() = xs[orientation]
    val y: Float get() = ys[orientation]
    val isSet: Boolean get() = x >= 0f

    fun set(x: Float, y: Float) {
        val index = orientation
        xs[index] = x
        ys[index] = y
    }

    fun readFrom(preferences: SharedPreferences) {
        for (i in xs.indices) {
            xs[i] = preferences.getFloat("${keyPrefix}X$i", UNSET)
            ys[i] = preferences.getFloat("${keyPrefix}Y$i", UNSET)
        }
    }

    fun writeTo(editor: SharedPreferences.Editor) {
        for (i in xs.indices) {
            editor.putFloat("${keyPrefix}X$i", xs[i])
            editor.putFloat("${keyPrefix}Y$i", ys[i])
        }
    }

    private companion object {
        const val UNSET = -1f
    }
}
