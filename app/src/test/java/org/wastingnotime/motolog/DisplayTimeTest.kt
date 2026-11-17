package org.wastingnotime.motolog

import org.junit.Test
import org.junit.Assert.*
import org.wastingnotime.motolog.feature.common.*
import java.time.Instant
import java.time.ZoneId

class DisplayTimeTest {
    @Test fun ageBucketsUseExactBoundariesAndRejectMissingOrFuture() {
        assertEquals("Owner reading unavailable", ownerReadingAgeText(null))
        assertEquals("Check observation time", ownerReadingAgeText(-1))
        val boundaries = listOf(5 to "delay 5 min", 10 to "delay 10 min", 15 to "delay 15 min", 30 to "delay 30 min", 60 to "delay 1 h +")
        var prior = "synced"
        for ((minutes, label) in boundaries) {
            val threshold = minutes * 60_000L
            assertEquals("Owner reading · $prior", ownerReadingAgeText(threshold - 1))
            assertEquals("Owner reading · $label", ownerReadingAgeText(threshold))
            assertEquals("Owner reading · $label", ownerReadingAgeText(threshold + 1))
            prior = label
        }
        assertEquals("Owner reading · delay 1 h +", ownerReadingAgeText(25 * 3_600_000L))
    }
    @Test fun localDisplayConvertsDateAndOmitsZoneIncludingDstOverlap() {
        val instant = Instant.parse("2026-11-17T01:00:00Z").toEpochMilli()
        assertEquals("Nov 16, 2026 · 10:00 PM", localTimestampText(instant, ZoneId.of("America/Sao_Paulo")))
        assertEquals("Nov 17, 2026 · 1:00 AM", localTimestampText(instant, ZoneId.of("UTC")))
        for (hour in listOf("05", "06")) {
            assertEquals("Nov 1, 2026 · 1:30 AM", localTimestampText(Instant.parse("2026-11-01T${hour}:30:00Z").toEpochMilli(), ZoneId.of("America/New_York")))
        }
    }
}
