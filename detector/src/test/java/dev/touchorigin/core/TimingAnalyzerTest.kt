package dev.touchorigin.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.random.Random

/** The inputs here are synthetic; they check the arithmetic, not detection accuracy. */
class TimingAnalyzerTest {

    private fun taps(count: Int, periodNs: (Int) -> Long, pressNs: (Int) -> Long, x: (Int) -> Float): List<Tap> {
        var time = 0L
        return List(count) { index ->
            time += periodNs(index)
            Tap(time, time + pressNs(index), x(index), 10f)
        }
    }

    private fun verdictOf(taps: List<Tap>) = TimingAnalyzer.verdict(TimingAnalyzer.features(taps))

    @Test
    fun `too few taps give no verdict`() {
        val short = taps(TimingAnalyzer.MIN_TAPS - 1, { 17_000_000 }, { 8_000_000 }, { 5f })
        assertEquals(TimingVerdict.NOT_ENOUGH_TAPS, verdictOf(short))
    }

    @Test
    fun `fixed period with a late tap between batches is machine regular`() {
        val batched = taps(200, { if (it % 20 == 0) 20_000_000 else 17_000_000 }, { 8_000_000 }, { 5f })
        assertEquals(TimingVerdict.MACHINE_REGULAR, verdictOf(batched))
    }

    @Test
    fun `varying times and positions are not regular`() {
        val random = Random(1)
        val varied = taps(
            200,
            { random.nextLong(90_000_000, 160_000_000) },
            { random.nextLong(40_000_000, 90_000_000) },
            { random.nextInt(0, 40).toFloat() },
        )
        assertEquals(TimingVerdict.NOT_REGULAR, verdictOf(varied))
    }

    @Test
    fun `empty input has zero shares`() {
        assertEquals(TimingFeatures(0, 0.0, 0.0, 0.0), TimingAnalyzer.features(emptyList()))
    }
}
