package org.wastingnotime.motolog

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.test.core.app.ApplicationProvider
import org.junit.*
import org.junit.Assert.*
import org.wastingnotime.motolog.data.local.*
import org.wastingnotime.motolog.data.repository.*
import org.wastingnotime.motolog.feature.maintenance.MaintenanceScreen
import org.wastingnotime.motolog.domain.model.*
import java.time.LocalDate

class MaintenanceOutcomeFlowTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: MotoLogDatabase
    private lateinit var repo: MaintenanceRepository
    @Before fun setup() {
        context.deleteDatabase("outcome-flow.db"); db = MotoLogDatabase.open(context, "outcome-flow.db")
        repo = MaintenanceRepository(db)
        RegistrationRepository(db).register("bike", 2017, false, null, System.currentTimeMillis())
    }
    @After fun cleanup() { db.close(); context.deleteDatabase("outcome-flow.db") }
    private fun click(text: String) { compose.onNodeWithText(text).performScrollTo().performClick() }
    private fun enter(label: String, text: String) { compose.onNodeWithText(label).performScrollTo().performTextInput(text) }
    private fun pending() { compose.waitUntil(10_000) { compose.onAllNodesWithText("New programmed job").fetchSemanticsNodes().isNotEmpty() } }
    private fun start(restoration: StateRestorationTester? = null) {
        val readingId = LocalStore(db).snapshot().readings.singleOrNull()?.id
        if (restoration == null) compose.setContent { MaintenanceScreen(repo, "bike", readingId) {} }
        else restoration.setContent { MaintenanceScreen(repo, "bike", readingId) {} }
        pending()
    }

    @Test fun ordinaryJobCreationSupportsDateMileageBothAndExplicitlyUnscheduledThenInitialScheduling() {
        start()
        val date = LocalDate.now().plusDays(2).toString()
        (0..3).forEach { index ->
            click("New programmed job")
            enter("Action", "Replace")
            enter("Component / job", "Synthetic UI $index")
            if (index == 3) click("Leave unscheduled intentionally")
            else {
                if (index != 0) enter("Absolute km target (optional)", "24000")
                if (index != 1) enter("Due date YYYY-MM-DD (optional)", if (index == 0) "invalid-date" else date)
                if (index == 0) {
                    click("Create programmed job")
                    compose.onNodeWithText("Use a valid date in YYYY-MM-DD.").assertExists()
                    assertTrue(LocalStore(db).snapshot().occurrences.isEmpty())
                    compose.onNodeWithText("Due date YYYY-MM-DD (optional)").performScrollTo().performTextReplacement(date)
                }
            }
            click("Create programmed job"); pending()
        }
        click("Schedule Synthetic UI 3")
        compose.onNodeWithText("Initial scheduling").assertExists()
        enter("Due date YYYY-MM-DD (optional)", date)
        click("Save initial schedule"); pending()
        compose.onNodeWithText("Programmed · 24000 km / $date").assertExists()
        click("Details for Synthetic UI 3")
        compose.onNodeWithText("Initial scheduling · originally unscheduled; no performance recorded.").performScrollTo().assertIsDisplayed()
        val snapshot = LocalStore(db).snapshot()
        assertEquals(4, snapshot.occurrences.size); assertTrue(snapshot.histories.isEmpty())
        snapshot.occurrences.forEach { row ->
            when (row.rule.component) {
                "Synthetic UI 0" -> { assertNull(row.originalKm); assertEquals(date, row.originalDate) }
                "Synthetic UI 1" -> { assertEquals(24_000L, row.originalKm); assertNull(row.originalDate) }
                "Synthetic UI 2" -> { assertEquals(24_000L, row.originalKm); assertEquals(date, row.originalDate) }
                "Synthetic UI 3" -> { assertNull(row.originalDate); assertEquals(date, row.effectiveDate) }
            }
        }
    }

    @Test fun completionDraftWritesNothingAndLeavesUncheckedJobPending() {
        listOf("A", "B").forEach { repo.createProgrammedJob(it, "bike", "Replace", "Synthetic $it", null, true, System.currentTimeMillis()) }
        start()
        compose.onNodeWithText("No odometer reading available").assertExists()
        compose.onAllNodesWithText("Review pack")[0].performScrollTo().performClick()
        click("Performed: Replace Synthetic A (unscheduled)")
        assertTrue(LocalStore(db).snapshot().histories.isEmpty())
        enter("Performed work / notes", "Synthetic replacement")
        enter("Confirmed action evidence", "Confirmed synthetic replacement")
        click("Save pack outcome"); pending()
        assertEquals(1, LocalStore(db).snapshot().histories.size)
        val pending = repo.existing("bike", null, LocalDate.now()).pending.single().occurrence
        assertEquals("Synthetic B", pending.rule.component)
        assertNull(pending.effectiveKm)
        assertNull(pending.effectiveDate)
    }

    private fun preventivePack(): List<MaintenanceOccurrence> {
        val now = System.currentTimeMillis()
        RegistrationRepository(db).confirmManual("bike", 2017, now)
        LocalStore(db).write("synthetic-reading", WriteBatch(readings = listOf(OdometerReading("reading", "bike",
            20_800, Certainty.CONFIRMED, ReadingSource.OWNER, Observation(now - 1, "UTC", 0), now))), now)
        return repo.refresh("bike", "reading", LocalDate.now(), now).pending.map { it.occurrence }
            .filter { it.effectiveKm == 20_000L }
    }

    @Test fun fullPostponementMovesTheWholePackWithoutTouchingOtherPacks() {
        val pack = preventivePack()
        start()
        compose.onAllNodesWithText("Postpone pack")[0].performScrollTo().performClick()
        compose.onNodeWithText("Full postponement — no performed history").assertExists()
        enter("New absolute km target (optional)", "26000")
        enter("Postponement reason", "Synthetic full delay")
        click("Save full postponement"); pending()
        val saved = LocalStore(db).snapshot()
        assertTrue(saved.histories.isEmpty()); assertTrue(saved.satisfactions.isEmpty())
        assertEquals(2, pack.size)
        assertTrue(saved.occurrences.filter { row -> pack.any { it.id == row.id } }
            .all { it.state == OccurrenceState.POSTPONED && it.effectiveKm == 26_000L })
        assertTrue(saved.occurrences.filter { row -> pack.none { it.id == row.id } }
            .all { it.state == OccurrenceState.PENDING })
    }

    @Test fun packDraftRestoresAndPostponesOnlyTheExplicitRemainder() {
        val pack = preventivePack()
        val restoration = StateRestorationTester(compose)
        start(restoration)
        compose.onAllNodesWithText("Review pack")[0].performScrollTo().performClick()
        val oil = pack.single { it.rule.component == "Engine oil" }
        click("Performed: Replace Engine oil (20000 km)")
        enter("Performed owner odometer km (optional)", "20800")
        enter("Performed work / notes", "Synthetic replacement")
        enter("Confirmed action evidence", "Confirmed synthetic physical replacement")
        compose.onNodeWithText("1 newly performed · 1 keeps its target").assertExists()
        click("Postpone remaining items")
        compose.onNodeWithText("1 newly performed · 1 postponed").assertExists()
        enter("New absolute km target (optional)", "26000")
        enter("Postponement reason", "Synthetic remaining work")
        restoration.emulateSavedInstanceStateRestore()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("save-outcome").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Synthetic remaining work").assertExists()
        click("Save pack outcome"); pending()
        val saved = LocalStore(db).snapshot()
        assertEquals(oil.id, saved.histories.single().occurrenceId)
        assertEquals(pack.single { it.id != oil.id }.id, saved.occurrences.single { it.parentId != null }.parentId)
        assertEquals(26_000L, saved.occurrences.single { it.parentId != null }.effectiveKm)
    }

    @Test fun sameDayAnchorReplacementRequiresExplicitServiceOrder() {
        val oil = preventivePack().single { it.rule.component == "Engine oil" }
        val store = LocalStore(db)
        val now = System.currentTimeMillis()
        val today = LocalDate.now()
        val baseline = store.snapshot().obligations.single { it.occurrenceId == oil.id }.baselineId
        val earlierService = MaintenanceHistory("same-day-origin", "bike", null, oil.rule, null, null, null, null,
            today.toString(), "UTC", 20_000, Certainty.CONFIRMED, null, null, "Synthetic earlier service",
            "Synthetic earlier oil change", null, "Confirmed oil change", now)
        store.write("same-day-origin", WriteBatch(histories = listOf(earlierService)), now)
        repo.qualifyAnchor("same-day-anchor", baseline, earlierService.id, 0, false, now)
        start()

        val pack = hasAnyAncestor(hasTestTag("pending-pack-20000 km"))
        compose.onNode(hasText("Review pack") and pack).performScrollTo().performClick()
        click("Performed: Replace Engine oil (20000 km)")
        val confirmation = "I confirm the selected service happened after the previous service"
        compose.onNodeWithText(confirmation).assertDoesNotExist()
        click("Use Engine oil completion as next interval/calendar anchor")
        compose.onNodeWithTag("save-outcome").assertIsNotEnabled()
        click(confirmation)
        compose.onNodeWithTag("save-outcome").assertIsEnabled()
    }

    @Test fun fullyCoveredCalendarPackCanConfirmLinksAfterOpeningHistory() {
        val pack = preventivePack()
        val oil = pack.single { it.rule.component == "Engine oil" }
        val store = LocalStore(db)
        val now = System.currentTimeMillis()
        val today = LocalDate.now()
        val baseline = store.snapshot().obligations.single { it.occurrenceId == oil.id }.baselineId
        val origin = MaintenanceHistory("origin", "bike", null, oil.rule, null, null, null, null,
            today.minusMonths(7).toString(), "UTC", 15_000, Certainty.CONFIRMED, null, null, "Synthetic source",
            "Synthetic prior change", null, "Confirmed synthetic action", now)
        store.write("origin", WriteBatch(histories = listOf(origin)), now)
        repo.qualifyAnchor("anchor", baseline, origin.id, 0, false, now)
        repo.refresh("bike", "reading", today, now)
        val prior = PerformedDetails(today.minusMonths(2).toString(), "UTC", 20_800, "Synthetic mileage change", "Confirmed oil change")
        repo.applyOutcome("oil-mileage", ChecklistOutcome(listOf(ObligationSelection(oil.id, oil.revision)),
            listOf(PerformedAction(listOf(oil.id), prior))), "reading", today, now)
        val calendar = repo.existing("bike", "reading", today).pending.single { it.occurrence.originalDate != null }.occurrence
        start()
        val packNode = hasAnyAncestor(hasTestTag("pending-pack-${calendar.effectiveDate}"))
        compose.onNode(hasText("Review pack") and packNode).performScrollTo().performClick()
        compose.onNodeWithText("Performed:", substring = true).assertDoesNotExist()
        compose.onNodeWithText("1 covered by prior service").assertExists()
        compose.onNodeWithText("I confirm the selected service happened after the previous service").assertDoesNotExist()
        click("Mark pack already done")
        click("Open maintenance history")
        compose.onNodeWithText("Maintenance history").assertExists()
        click("Back to pack review")
        click("Confirm prior service links")
        pending()
        assertEquals(2, store.snapshot().histories.size)
        assertEquals(store.snapshot().histories.single { it.occurrenceId == oil.id }.id,
            store.snapshot().satisfactions.single { it.occurrenceId == calendar.id }.historyId)
    }
}
