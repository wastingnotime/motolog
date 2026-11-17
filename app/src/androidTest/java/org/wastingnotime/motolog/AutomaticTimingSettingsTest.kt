package org.wastingnotime.motolog

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import org.junit.*
import org.junit.Assert.assertEquals
import org.wastingnotime.motolog.domain.ride.AutomaticDetection
import org.wastingnotime.motolog.feature.common.RiderPreferences
import org.wastingnotime.motolog.feature.ride.RideScreen

class AutomaticTimingSettingsTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private fun clearTiming() {
        context.getSharedPreferences("rider_preferences", Context.MODE_PRIVATE).edit()
            .remove("auto_start_seconds").remove("auto_stop_seconds").commit()
    }
    @Before fun setup() = clearTiming()
    @After fun cleanup() = clearTiming()

    @Test fun settingsValidateBothFieldsAndPersistIndependentDurations() {
        val runtime = (context.applicationContext as MotoLogApplication).rides
        compose.setContent { RideScreen(runtime, "synthetic-settings", configurationOnly = true, back = {}) }
        val start = compose.onNodeWithText("Auto-start duration (seconds)")
        val stop = compose.onNodeWithText("Auto-stop duration (seconds)")
        val save = compose.onNodeWithText("Save tracking durations")
        start.performScrollTo().performTextReplacement("30")
        stop.performScrollTo().performTextReplacement("0")
        save.performScrollTo().assertIsNotEnabled()
        assertEquals(AutomaticDetection.Settings(), RiderPreferences(context).automaticSettings)
        stop.performScrollTo().performTextReplacement("90")
        save.performScrollTo().assertIsEnabled().performClick()
        compose.onNodeWithText("Saved: start 30 s · stop 90 s.", substring = true).performScrollTo().assertIsDisplayed()
        assertEquals(AutomaticDetection.Settings(30, 90), RiderPreferences(context).automaticSettings)
        save.assertIsNotEnabled()
    }
}
