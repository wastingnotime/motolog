package org.wastingnotime.motolog

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.*
import org.wastingnotime.motolog.data.local.*
import org.wastingnotime.motolog.data.repository.*
import org.wastingnotime.motolog.domain.ride.*
import org.wastingnotime.motolog.feature.ride.RideHistoryScreen

class RideHistoryFlowTest {
    @get:Rule val compose = createComposeRule()
    private fun click(text: String) { compose.onNodeWithText(text).performScrollTo().performClick() }
    private fun waitFor(text: String) = compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    @Test fun historicalUnavailableMeasuredZeroCoverageAndPagedEventsAreReadable() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "ride-history-flow.db"
        context.deleteDatabase(name)
        val db = MotoLogDatabase.open(context, name)
        try {
            val repo = RideRepository(db)
            val today = java.time.LocalDate.now().minusDays(1)
            val now = today.atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            RegistrationRepository(db).register("bike", null, false, null, now)
            val emptyStart = observationAt(now - 86_400_000)
            repo.start("empty", "bike", emptyStart, "epoch"); repo.stop("empty", emptyStart)
            val stoppedStart = observationAt(now)
            repo.start("measured", "bike", stoppedStart, "epoch")
            repeat(25) { i ->
                repo.accept("$i", RideMetrics.Fix(observationAt(now + i * 1000), "epoch", i * 1000L + 1000, i * 1000L + 1000,
                    0.0, 0.0, 5.0, if (i % 2 == 0) 0.0 else 2.0, 1.0))
            }
            repo.stop("measured", observationAt(now + 25_000))
            for (daysAgo in 2L..20L) db.dao().project(RideDay("bike", today.minusDays(daysAgo).toString(), "UTC"))
            compose.setContent { RideHistoryScreen(repo, "bike") {} }
            val formatter = java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy", java.util.Locale.US)
            val date = today.format(formatter)
            waitFor(date)
            compose.onNodeWithText("Tracked duration: 24 s").assertExists()
            compose.onNode(hasText(today.minusDays(1).format(formatter)) and hasText("GPS distance: Unavailable")).assertExists()
            click(date)
            waitFor("GPS distance: 0.000 km")
            compose.onNodeWithText("Average speed: 0.0 km/h").assertExists()
            compose.onNodeWithText("Eligible duration: 24 seconds").assertExists()
            compose.onNodeWithText("Partial GPS coverage", substring = true).assertExists()
            compose.onNodeWithText(RideMetrics.VERSION, substring = true).assertDoesNotExist()
            click("Next speed events"); waitFor("First speed events")
            click("First speed events"); waitFor("Next speed events")
            click("Recording source details")
            compose.onNodeWithText("recorded local-day allocations", substring = true).performScrollTo().assertExists()
            click("Back to rides")
            waitFor(date)
            click("Older rides")
            waitFor(today.minusDays(20).format(formatter))
            compose.onNodeWithText(date).assertDoesNotExist()
            click("Newer rides")
            waitFor(date)
        } finally { db.close(); context.deleteDatabase(name) }
    }
}
