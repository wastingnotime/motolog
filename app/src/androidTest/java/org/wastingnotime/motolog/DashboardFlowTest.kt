package org.wastingnotime.motolog

import android.Manifest
import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.*
import org.junit.Assert.*
import org.wastingnotime.motolog.data.repository.*
import org.wastingnotime.motolog.domain.model.*
import org.wastingnotime.motolog.domain.ride.*
import org.wastingnotime.motolog.feature.dashboard.MotoLogScreen
import org.wastingnotime.motolog.feature.ride.RideCaptureService
import java.time.LocalDate

class DashboardFlowTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private fun waitText(text: String) = compose.waitUntil(15_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    private fun click(text: String) {
        val node = compose.onNodeWithText(text)
        try { node.assertIsDisplayed() } catch (_: AssertionError) { node.performScrollTo() }
        node.performClick()
    }
    private fun enter(label: String, value: String) { compose.onNodeWithText(label).performScrollTo().performTextReplacement(value) }
    private fun shot(name: String) {
        compose.waitForIdle()
        instrumentation.waitForIdleSync()
        @Suppress("DEPRECATION")
        val directory = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
        val output = java.io.File(directory, "$name-${context.resources.configuration.fontScale}-${System.currentTimeMillis()}.png")
        // UiAutomation takes executable arguments, not a shell-quoted script.
        require(output.path.none { it.isWhitespace() })
        instrumentation.uiAutomation.executeShellCommand("screencap -p ${output.path}").use {
            java.io.FileInputStream(it.fileDescriptor).readBytes()
        }
        instrumentation.uiAutomation.executeShellCommand("ls ${output.path}").use {
            val result = java.io.FileInputStream(it.fileDescriptor).readBytes().toString(Charsets.UTF_8)
            check(result.contains(output.name)) { "Screenshot was not saved" }
        }
    }
    @Test fun dashboardPreferencesQuickRefuelAndRecordingNavigation() {
        val app = context.applicationContext as MotoLogApplication
        context.getSharedPreferences("rider_preferences", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        val db = app.database
        val registration = RegistrationRepository(db)
        val fuel = FuelRepository(db)
        val maintenance = MaintenanceRepository(db)
        val rides = app.rides.repository
        for (permission in listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.POST_NOTIFICATIONS)) {
            instrumentation.uiAutomation.executeShellCommand("pm grant ${context.packageName} $permission").close()
        }
        val bike = "synthetic-dashboard"
        registration.register(bike, null, false, null, System.currentTimeMillis())
        compose.setContent { MotoLogScreen(registration, maintenance, fuel, app.rides) }
        waitText("Quick refuel")
        compose.onNodeWithTag("dashboard-reading").performScrollTo().assertTextEquals("Owner reading unavailable")
        compose.onNodeWithText("Measurement details").assertDoesNotExist()
        compose.onNodeWithText("Start ride").assertIsDisplayed().assertHeightIsAtLeast(64.dp)
        compose.onNodeWithText("Quick refuel").assertIsDisplayed().assertHeightIsAtLeast(64.dp)
        compose.onNodeWithText("Arm automatic mode").assertDoesNotExist()
        compose.onNodeWithTag("dashboard-distance").performScrollTo().assertTextEquals("—")
        compose.onNodeWithText("Needs review").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("dashboard-pending").assertDoesNotExist()
        click("Check maintenance")
        waitText("Maintenance due and pending")
        click("Back to checklist")
        waitText("Start ride")
        compose.onNodeWithTag("dashboard-distance").performScrollTo()
        shot("ux-dashboard-light")
        click("Quick refuel")
        compose.onNodeWithText("Enter liters instead").assertDoesNotExist()
        compose.onNodeWithText("Total paid BRL").assertDoesNotExist()
        shot("ux-refuel-presets")
        compose.onNodeWithTag("refuel-amount-50").performScrollTo().performClick()
        enter("Price per liter BRL/L", "5000")
        enter("Recorded owner odometer km", "1000")
        compose.onNodeWithText("Recorded owner odometer km").performImeAction()
        click("Review refuel")
        compose.onNodeWithTag("fuel-review").performScrollTo().assertTextContains("Liters: 10.000 L", substring = true)
        shot("ux-refuel-review")
        click("Save refuel")
        waitText("Start ride")
        assertEquals(org.wastingnotime.motolog.domain.model.FuelMode.UNIT_PRICE, fuel.snapshot().fuels.single().mode)
        compose.onNodeWithTag("dashboard-fuel").performScrollTo().assertTextEquals("0 km")
        compose.onNodeWithTag("dashboard-reading").performScrollTo().assertTextEquals("Owner reading · synced")
        click("Settings")
        waitText("Appearance")
        click("Dark")
        click("Total paid + liters")
        val stored = org.wastingnotime.motolog.feature.common.RiderPreferences(context)
        assertEquals("Dark", stored.appearance)
        assertEquals(org.wastingnotime.motolog.domain.model.FuelMode.LITERS, stored.fuelMode)
        click("Back to dashboard")
        shot("ux-dashboard-dark")
        click("Quick refuel")
        compose.onNodeWithText("Liters").performScrollTo().assertExists()
        compose.onNodeWithText("Price per liter BRL/L").assertDoesNotExist()
        click("Back to dashboard")
        click("Auto off")
        waitText("Automatic tracking: off")
        click("Arm automatic mode")
        waitText("Automatic tracking: armed")
        click("Disarm automatic mode")
        waitText("Automatic tracking: off")
        click("Back to dashboard")
        click("Start ride")
        waitText("Stop ride")
        val active = rides.status().first!!.id
        click("Records and maintenance")
        compose.onNodeWithText("Stop ride").assertIsDisplayed()
        click("Ride history")
        waitText("Parked management · read only")
        assertEquals(active, rides.status().first!!.id)
        click("Back to dashboard")
        waitText("Stop ride")
        compose.onNodeWithText("Stop ride").assertIsDisplayed().assertHeightIsAtLeast(64.dp)
        click("Quick refuel")
        compose.onNodeWithText("Stop ride").assertIsDisplayed()
        assertEquals(active, rides.status().first!!.id)
        compose.onNodeWithText("Stop ride").performClick()
        compose.waitUntil(10_000) { rides.status().first == null }
        click("Back to dashboard")
        click("Settings")
        waitText("Appearance")
        click("✓ Dark")
        click("Follow system")
        click("Total paid + price per liter")
        click("Back to dashboard")
    }
}
