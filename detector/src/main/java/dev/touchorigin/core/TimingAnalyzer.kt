package dev.touchorigin.core

import kotlin.math.roundToLong

data class Tap(val downNs: Long, val upNs: Long, val x: Float, val y: Float)

data class TimingFeatures(
    val taps: Int,
    /** Share of start-to-start intervals equal to the most common one, in whole milliseconds. */
    val intervalModeShare: Double,
    val pressModeShare: Double,
    val positionModeShare: Double,
)

enum class TimingVerdict { NOT_ENOUGH_TAPS, MACHINE_REGULAR, NOT_REGULAR }

/**
 * A secondary signal. The thresholds were chosen before the experiments and have not been
 * validated against human players.
 */
object TimingAnalyzer {
    const val MIN_TAPS = 20
    const val MIN_INTERVAL_MODE_SHARE = 0.8
    const val MIN_PRESS_MODE_SHARE = 0.9
    const val MIN_POSITION_MODE_SHARE = 0.9

    fun features(taps: List<Tap>) = TimingFeatures(
        taps = taps.size,
        intervalModeShare = modeShare(taps.zipWithNext { a, b -> millis(b.downNs - a.downNs) }),
        pressModeShare = modeShare(taps.map { millis(it.upNs - it.downNs) }),
        positionModeShare = modeShare(taps.map { it.x to it.y }),
    )

    fun verdict(features: TimingFeatures): TimingVerdict = when {
        features.taps < MIN_TAPS -> TimingVerdict.NOT_ENOUGH_TAPS
        features.intervalModeShare >= MIN_INTERVAL_MODE_SHARE &&
            features.pressModeShare >= MIN_PRESS_MODE_SHARE &&
            features.positionModeShare >= MIN_POSITION_MODE_SHARE -> TimingVerdict.MACHINE_REGULAR
        else -> TimingVerdict.NOT_REGULAR
    }

    private fun millis(ns: Long) = (ns / 1e6).roundToLong()

    private fun <T> modeShare(values: List<T>): Double =
        if (values.isEmpty()) 0.0 else values.groupingBy { it }.eachCount().values.max().toDouble() / values.size
}
