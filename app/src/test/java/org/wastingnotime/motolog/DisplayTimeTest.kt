package org.wastingnotime.motolog

import org.junit.Test
import org.junit.Assert.*
import org.wastingnotime.motolog.feature.common.*
import java.time.Instant
import java.time.ZoneId

class DisplayTimeTest {
    @Test fun readingAgeUsesElapsedTimeAndTheFuelFreshnessBoundary() {
        assertEquals("Check observation time", ownerReadingAgeText(-1))
        assertEquals("Recorded just now", ownerReadingAgeText(59_999))
        assertEquals("Recorded 1 minute ago", ownerReadingAgeText(60_000))
        assertEquals("Recorded 59 minutes ago", ownerReadingAgeText(3_599_999))
        assertEquals("Recorded 1 hour ago", ownerReadingAgeText(3_600_000))
        assertEquals("Recorded 1 day ago", ownerReadingAgeText(86_400_000))
        assertEquals("Recorded 1 day ago · stale", ownerReadingAgeText(86_400_001))
        assertEquals("Recorded 2 days ago · stale", ownerReadingAgeText(172_800_000))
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
