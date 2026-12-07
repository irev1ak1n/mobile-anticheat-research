package dev.rapidfire.settings

import android.content.Context
import android.content.SharedPreferences

enum class FireMode { HOLD, TOGGLE }

object TriggerSettings {
    /** Lets the engine choose the number of taps per gesture. */
    const val AUTO_BATCH = 0

    private const val PREFERENCES_NAME = "rapidfire"
    private const val DEFAULT_RADIUS_DP = 40
    private const val DEFAULT_OPACITY_PERCENT = 35

    @Volatile var enabled = true
    @Volatile var fireMode = FireMode.HOLD
    @Volatile var radiusDp = DEFAULT_RADIUS_DP
    @Volatile var opacityPercent = DEFAULT_OPACITY_PERCENT
    @Volatile var useSeparateTarget = false
    @Volatile var pressMs = 1
    @Volatile var intervalMs = 0
    @Volatile var tapsPerGesture = AUTO_BATCH
    @Volatile var isLandscape = false

    val triggerPosition = SavedPosition("trig")
    val targetPosition = SavedPosition("tgt")
    val pillPosition = SavedPosition("pill")

    /** Start-to-start tap period. A tap must end before the next one starts. */
    val periodMs: Int get() = maxOf(intervalMs, pressMs + 1)

    private val positions = listOf(triggerPosition, targetPosition, pillPosition)
    private lateinit var preferences: SharedPreferences

    fun load(context: Context) {
        if (::preferences.isInitialized) return
        preferences = context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        with(preferences) {
            enabled = getBoolean("enabled", true)
            fireMode = FireMode.entries.getOrElse(getInt("mode", 0)) { FireMode.HOLD }
            radiusDp = getInt("radiusDp", DEFAULT_RADIUS_DP)
            opacityPercent = getInt("opacityPct", DEFAULT_OPACITY_PERCENT)
            useSeparateTarget = getBoolean("customTarget", false)
            pressMs = getInt("pressMs", 1).coerceAtLeast(1)
            intervalMs = getInt("intervalMs", 0).coerceAtLeast(0)
            tapsPerGesture = getInt("batch", AUTO_BATCH).coerceAtLeast(AUTO_BATCH)
            positions.forEach { it.readFrom(this) }
        }
    }

    fun save() {
        if (!::preferences.isInitialized) return
        val editor = preferences.edit()
            .putBoolean("enabled", enabled)
            .putInt("mode", fireMode.ordinal)
            .putInt("radiusDp", radiusDp)
            .putInt("opacityPct", opacityPercent)
            .putBoolean("customTarget", useSeparateTarget)
            .putInt("pressMs", pressMs)
            .putInt("intervalMs", intervalMs)
            .putInt("batch", tapsPerGesture)
        positions.forEach { it.writeTo(editor) }
        editor.apply()
    }
}
