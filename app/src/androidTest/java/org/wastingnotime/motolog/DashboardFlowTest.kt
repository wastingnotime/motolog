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
        val clockOffset = java.util.concurrent.atomic.AtomicLong()
        compose.setContent { MotoLogScreen(registration, maintenance, fuel, app.rides,
            clock = { System.currentTimeMillis() + clockOffset.get() }) }
        waitText("Quick refuel")
        compose.onNodeWithText("Needs review").assertIsDisplayed()
        compose.onNodeWithText("Parked maintenance").assertIsDisplayed()
        compose.onNodeWithTag("dashboard-reading").assertDoesNotExist()
        compose.onNodeWithTag("dashboard-last-odometer").performScrollTo().assertTextEquals("—")
        compose.onNodeWithText("Last refuel odometer").assertExists()
        compose.onNodeWithText("Measurement details").assertDoesNotExist()
        compose.onNodeWithText("Start ride").assertIsDisplayed().assertHeightIsAtLeast(64.dp)
        compose.onNodeWithText("Quick refuel").assertIsDisplayed().assertHeightIsAtLeast(64.dp)
        compose.onNodeWithText("Arm automatic mode").assertDoesNotExist()
        compose.onNodeWithTag("dashboard-distance").performScrollTo().assertTextEquals("—")
        compose.onAllNodesWithText("No GPS data yet").assertCountEquals(2)
        compose.onNodeWithText("GPS estimates · partial coverage").assertDoesNotExist()
        compose.onNodeWithTag("dashboard-pending").assertDoesNotExist()
        click("Check maintenance")
        waitText("Maintenance pending")
        click("Back to dashboard")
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
        compose.onNodeWithTag("dashboard-reading").performScrollTo().assertTextEquals("Recorded just now")
        click("Update odometer")
        waitText("Review owner reading")
        enter("Recorded owner odometer km", "1010")
        compose.onNodeWithText("Recorded owner odometer km").performImeAction()
        click("Review owner reading")
        click("Save owner reading")
        waitText("Quick refuel")
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasTestTag("dashboard-fuel") and hasText("10 km")).fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(1, fuel.snapshot().fuels.size)
        assertEquals(2, fuel.snapshot().readings.size)
        compose.onNodeWithTag("dashboard-last-odometer").performScrollTo().assertTextEquals("1010 km")
        compose.onNodeWithTag("dashboard-last-refuel").performScrollTo().assertTextEquals("1000 km")
        val observation = fuel.snapshot().readings.maxBy { it.observed!!.epochMillis }.observed!!
        val date = java.time.Instant.ofEpochMilli(observation.epochMillis).atZone(java.time.ZoneId.of(observation.zoneId))
            .toLocalDate().format(java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy", java.util.Locale.US))
        compose.onNodeWithText(date).assertExists()
        clockOffset.set(25 * 3_600_000L)
        compose.waitUntil(15_000) {
            compose.onAllNodes(hasTestTag("dashboard-fuel") and hasText("—")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("dashboard-last-odometer").assertTextEquals("1010 km")
        compose.onNodeWithTag("dashboard-reading").assertTextEquals("Recorded 1 day ago · stale")
        compose.onNodeWithText(date).assertExists()
        clockOffset.set(0)
        click("Parked maintenance")
        click("Maintenance history")
        waitText("New corrective service")
        compose.onNodeWithText("Maintenance history").assertIsDisplayed()
        compose.onNodeWithText("New programmed job").assertDoesNotExist()
        click("Back to parked maintenance")
        click("Maintenance pending")
        waitText("New programmed job")
        compose.onNodeWithText("Maintenance pending").assertIsDisplayed()
        compose.onNodeWithText("New corrective service").assertDoesNotExist()
        click("Back to parked maintenance")
        click("Motorcycle and checklist")
        waitText("Checklist")
        compose.onNodeWithText("Setup and records").assertDoesNotExist()
        click("Back to parked maintenance")
        click("Fuel history")
        waitText("1010 km")
        compose.onNodeWithText("Fuel history").assertIsDisplayed()
        click("Back to parked maintenance")
        click("Fuel history")
        waitText("1010 km")
        instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        waitText("Motorcycle and checklist")
        click("Back to dashboard")
        click("Settings")
        waitText("Appearance")
        compose.onNodeWithText("Setup and records").assertIsDisplayed()
        click("Setup and records")
        compose.onNodeWithText("Local setup entry").assertExists()
        compose.onNodeWithText("Motorcycle and checklist").assertDoesNotExist()
        click("Refuel and owner odometer")
        waitText("Back to setup and records")
        instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        waitText("Local setup entry")
        click("Manual ride recording")
        waitText("Back to setup and records")
        click("Back to setup and records")
        click("Back to Settings")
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
        click("Parked maintenance")
        compose.onNodeWithText("Stop ride").assertIsDisplayed()
        click("Ride history")
        waitText("Parked management · read only")
        assertEquals(active, rides.status().first!!.id)
        click("Back to parked maintenance")
        click("Ride history")
        waitText("Back to parked maintenance")
        instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        waitText("Motorcycle and checklist")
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
