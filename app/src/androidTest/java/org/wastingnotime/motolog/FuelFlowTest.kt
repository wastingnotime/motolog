package org.wastingnotime.motolog

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import org.junit.*
import org.junit.Assert.*
import org.wastingnotime.motolog.data.local.*
import org.wastingnotime.motolog.data.repository.*
import org.wastingnotime.motolog.domain.model.*
import org.wastingnotime.motolog.feature.registration.RegistrationScreen

class FuelFlowTest {
    @get:Rule val compose = createComposeRule()
    private fun click(text: String) { compose.onNodeWithText(text).performScrollTo().performClick() }
    private fun historyItem(text: String): SemanticsNodeInteraction {
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("fuel-history").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("fuel-history").performScrollToNode(hasText(text))
        return compose.onNodeWithText(text)
    }
    private fun enter(label: String, text: String) {
        val field = compose.onNodeWithText(label)
        field.performScrollTo().performTextReplacement(text)
        field.performImeAction()
        if (label.contains("odometer")) {
            field.assertIsNotFocused()
            compose.onNode(hasText("Review refuel") or hasText("Review owner reading")).assertIsFocused()
        }
    }
    private fun waitFor(text: String) {
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }
    private fun observation(@Suppress("UNUSED_PARAMETER") minutesAgo: Long) {
        compose.onNodeWithText("I observed this reading now").performScrollTo().assertExists()
        click("Change observation time")
        compose.onNodeWithText("Choose observation date").assertExists()
        compose.onNodeWithText("Choose observation time").assertExists()
        click("Change observation time")
    }

    @Test fun quickAmountsAndFullFormPreserveDraftAcrossRestoration() {
        val context: Context = ApplicationProvider.getApplicationContext()
        org.wastingnotime.motolog.feature.common.RiderPreferences(context).selectFuelMode(FuelMode.UNIT_PRICE)
        val name = "quick-amounts-test.db"
        context.deleteDatabase(name)
        val db = MotoLogDatabase.open(context, name)
        try {
            val registration = RegistrationRepository(db)
            val repository = FuelRepository(db)
            registration.register("bike", null, false, null, System.currentTimeMillis())
            val restore = StateRestorationTester(compose)
            var returned = false
            restore.setContent {
                org.wastingnotime.motolog.feature.fuel.FuelScreen(repository, "bike", "refuel", quick = true, back = { returned = true })
            }
            waitFor("Full refuel form")
            compose.onNodeWithText("Total paid BRL").assertDoesNotExist()
            for (amount in listOf("10", "20", "30", "40", "50")) {
                compose.onNodeWithTag("refuel-amount-$amount").assertIsNotSelected()
            }
            val price = compose.onNodeWithText("Price per liter BRL/L")
            price.performScrollTo().performTextReplacement("6893")
            price.assertTextContains("6.893")
            price.performImeAction()
            compose.onNodeWithText("Recorded owner odometer km").assertIsFocused()
            enter("Recorded owner odometer km", "100")
            click("Review refuel")
            compose.onNodeWithText("Save refuel").assertDoesNotExist()
            for (amount in listOf("10", "20", "30", "40", "50")) {
                compose.onNodeWithTag("refuel-amount-$amount").performScrollTo().performClick().assertIsSelected()
            }
            click("Review refuel")
            compose.onNodeWithTag("fuel-review").assertTextContains("Total paid: BRL 50.00", substring = true)
            click("Edit refuel")
            compose.onNodeWithTag("refuel-amount-50").assertIsSelected()
            click("Full refuel form")
            restore.emulateSavedInstanceStateRestore()
            waitFor("Full refuel")
            compose.onNodeWithTag("refuel-amount-50").assertDoesNotExist()
            compose.onNodeWithText("Total paid BRL").assertTextContains("50")
            compose.onNodeWithText("Price per liter BRL/L").assertTextContains("6.893")
            compose.onNodeWithText("Recorded owner odometer km").assertTextContains("100")
            compose.onNodeWithText("Enter liters instead").assertExists()
            enter("Total paid BRL", "72.35")
            click("Review refuel")
            compose.onNodeWithTag("fuel-review").assertTextContains("Total paid: BRL 72.35", substring = true)
            click("Save refuel")
            compose.waitUntil(10_000) { returned }
            val entry = repository.snapshot().fuels.single()
            assertEquals("72.35", entry.totalBrl)
            assertEquals(FuelMode.UNIT_PRICE, entry.mode)
            assertEquals("6.893", entry.enteredQuantity)
            assertEquals(100L, repository.snapshot().readings.single().kilometers)
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun bothFormsReviewRestorationOdometerAndReadOnlyHistory() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val name = "fuel-flow-test.db"
        context.deleteDatabase(name)
        val db = MotoLogDatabase.open(context, name)
        try {
            val registration = RegistrationRepository(db)
            val repository = FuelRepository(db)
            registration.register("bike", null, false, null, System.currentTimeMillis())
            val restore = StateRestorationTester(compose)
            restore.setContent { RegistrationScreen(registration, fuel = repository, setup = {}) }
            waitFor("Setup and records")
            click("Setup and records")
            waitFor("Refuel and owner odometer")
            click("Refuel and owner odometer")
            waitFor("Owner odometer")
            historyItem("No odometer reading yet").assertIsDisplayed()
            historyItem("No refuel recorded.").assertIsDisplayed()
            historyItem("New refuel").performClick()
            click("Enter liters instead")
            enter("Total paid BRL", "100.001")
            // The keyboard action moves focus only; even invalid input is reviewed only by a tap.
            compose.onNodeWithTag("fuel-input-error").assertDoesNotExist()
            compose.onNodeWithText("Save refuel").assertDoesNotExist()
            enter("Liters", "20.000")
            enter("Recorded owner odometer km", "100"); observation(10)
            click("Review refuel")
            compose.onNodeWithTag("fuel-input-error").assertTextContains("Total paid must be positive", substring = true)
            compose.onNodeWithText("Save refuel").assertDoesNotExist()
            enter("Total paid BRL", "100.00")
            click("Review refuel")
            compose.onNodeWithTag("fuel-review").performScrollTo().assertTextContains("Price per liter: BRL 5.000/L", substring = true)
            restore.emulateSavedInstanceStateRestore()
            click("Save refuel")
            historyItem("Recorded odometer: 100 km").assertIsDisplayed()
            assertEquals(1, repository.snapshot().fuels.size)
            historyItem("New refuel").performClick()
            click("Enter liters instead")
            enter("Total paid BRL", "100.00"); enter("Liters", "20")
            enter("Recorded owner odometer km", "110"); observation(5)
            click("Review refuel")
            click("Enter price per liter instead")
            compose.onNodeWithText("Save refuel").assertDoesNotExist()
            enter("Price per liter BRL/L", "6000")
            click("Review refuel")
            try {
                compose.onNodeWithTag("fuel-review").performScrollTo().assertTextContains("Liters: 16.667 L", substring = true)
            } catch (failure: AssertionError) {
                throw AssertionError("Unit-price review failed. Current form:\n" +
                    compose.onRoot(useUnmergedTree = true).printToString(), failure)
            }
            // Editing any reviewed field requires review again.
            enter("Recorded owner odometer km", "111")
            compose.onNodeWithText("Save refuel").assertDoesNotExist()
            enter("Recorded owner odometer km", "110"); click("Review refuel"); click("Save refuel")
            historyItem("Recorded odometer: 110 km").assertIsDisplayed()
            compose.onAllNodesWithText("Total paid: BRL 100.00")[0].assertExists()
            listOf("Liters: 16.667 L", "Price per liter: BRL 6.000/L").forEach {
                historyItem(it).assertIsDisplayed()
            }
            historyItem("Recorded odometer: 100 km").assertIsDisplayed()
            historyItem("New refuel").assertIsDisplayed()
            compose.onNodeWithText("Update odometer").assertDoesNotExist()
            assertEquals(2, repository.snapshot().fuels.size)
            assertEquals(2, repository.snapshot().readings.size)
        } finally { db.close(); context.deleteDatabase(name) }
    }
}
