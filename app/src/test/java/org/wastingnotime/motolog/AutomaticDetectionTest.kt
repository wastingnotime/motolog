package org.wastingnotime.motolog

import org.junit.Assert.*
import org.junit.Test
import org.wastingnotime.motolog.domain.ride.*
import java.time.ZoneId

class AutomaticDetectionTest {
    private fun fix(t: Long, speed: Double = 6.0) = RideMetrics.Fix(
        observationAt(1_800_000_000_000 + t, ZoneId.of("UTC")), "epoch", t, t,
        0.0, 0.0, 5.0, speed / 3.6, 1.0)
    @Test fun movementRequiresTimeCountAndContinuousQuality() {
        fun result(times: List<Long>, change: (RideMetrics.Fix) -> RideMetrics.Fix = { it }): AutomaticDetection.Result {
            var r = AutomaticDetection.Result(AutomaticDetection.Window())
            times.forEach { r = AutomaticDetection.reduce(r.window, change(fix(it)), false) }
            return r
        }
        assertTrue(result(listOf(0, 5_000, 10_000, 15_000)).start)
        assertFalse(result(listOf(0, 5_000, 10_000, 14_999)).start)
        assertFalse(result(listOf(0, 6_000, 12_000)).start)
        assertFalse(result(listOf(0, 5_000, 11_001, 16_001)).start)
        assertFalse(result(listOf(0, 5_000, 10_000, 15_000)) { if (it.elapsed == 5_000L) it.copy(speed = 5.9 / 3.6) else it }.start)
        assertFalse(result(listOf(0, 5_000, 10_000, 15_000)) { if (it.elapsed == 5_000L) it.copy(speedAccuracy = null) else it }.start)
        assertFalse(result(listOf(0, 5_000, 10_000, 15_000)) { if (it.elapsed == 5_000L) it.copy(longitude = 1.0) else it }.start)
        assertFalse(result(listOf(0, 5_000, 10_000, 15_000)) { if (it.elapsed == 5_000L) it.copy(clockEpoch = "other") else it }.start)
    }
    @Test fun idleIncludesMeasuredStopsAndResetsOnMovementQualityGapsAndClockChanges() {
        var w = AutomaticDetection.Window()
        for (t in 0L..299_000L step 1_000) {
            val r = AutomaticDetection.reduce(w, fix(t, 3.0), true); assertFalse(r.stop); w = r.window
        }
        assertTrue(AutomaticDetection.reduce(w, fix(300_000, 3.0), true).stop)
        listOf(fix(300_000, 3.01), fix(300_000).copy(accuracy = 26.0),
            fix(310_000, 0.0), fix(300_000, 0.0).copy(clockEpoch = "new"),
            fix(300_000, 0.0).copy(observed = observationAt(1_800_000_500_000))).forEach {
            assertFalse(AutomaticDetection.reduce(w, it, true).stop)
        }
    }

    @Test fun configurableDurationsAreIndependentAndUseExactBoundaries() {
        val settings = AutomaticDetection.Settings(startSeconds = 30, stopSeconds = 7)
        var window = AutomaticDetection.Window()
        for (t in 0L..25_000L step 5_000) {
            val result = AutomaticDetection.reduce(window, fix(t), false, settings)
            assertFalse(result.start); window = result.window
        }
        assertFalse(AutomaticDetection.reduce(window, fix(29_999), false, settings).start)
        assertTrue(AutomaticDetection.reduce(window, fix(30_000), false, settings).start)
        window = AutomaticDetection.Window()
        for (t in 0L..6_000L step 1_000) {
            val result = AutomaticDetection.reduce(window, fix(t, 0.0), true, settings)
            assertFalse(result.stop); window = result.window
        }
        assertFalse(AutomaticDetection.reduce(window, fix(6_999, 0.0), true, settings).stop)
        assertTrue(AutomaticDetection.reduce(window, fix(7_000, 0.0), true, settings).stop)
        // A short configured duration still requires four quality fixes.
        val short = AutomaticDetection.Settings(1, 1)
        assertFalse(AutomaticDetection.reduce(AutomaticDetection.Window(listOf(fix(0))), fix(5_000), false, short).start)
    }

    @Test fun timingSnapshotsRoundTripAndRejectInvalidSettings() {
        listOf(AutomaticDetection.Settings(), AutomaticDetection.Settings(1, 3600), AutomaticDetection.Settings(120, 1)).forEach {
            assertEquals(it, AutomaticDetection.settingsFromVersion(it.checkpointVersion))
        }
        assertEquals(AutomaticDetection.Settings(), AutomaticDetection.settingsFromVersion("auto-v1-start6-15s-4fix-6s-idle3-300s-10s"))
        listOf("unknown", "${AutomaticDetection.VERSION}|0|300", "${AutomaticDetection.VERSION}|15|oops").forEach {
            assertNull(AutomaticDetection.settingsFromVersion(it))
        }
        listOf(0 to 300, 121 to 300, 15 to 0, 15 to 3601).forEach { (start, stop) ->
            assertThrows(IllegalArgumentException::class.java) { AutomaticDetection.Settings(start, stop) }
        }
    }
}
