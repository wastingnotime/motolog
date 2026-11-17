package org.wastingnotime.motolog.feature.common

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import org.wastingnotime.motolog.domain.model.FuelMode
import org.wastingnotime.motolog.domain.ride.AutomaticDetection

/** Device-local display/input preferences; arming GPS remains an explicit action. */
class RiderPreferences(context: Context) {
    private val storage = context.getSharedPreferences("rider_preferences", Context.MODE_PRIVATE)
    var appearance by mutableStateOf(storage.getString("appearance", "System") ?: "System")
        private set
    var fuelMode by mutableStateOf(runCatching {
        FuelMode.valueOf(storage.getString("fuel_mode", FuelMode.UNIT_PRICE.name)!!)
    }.getOrDefault(FuelMode.UNIT_PRICE))
        private set
    var automaticSettings by mutableStateOf(runCatching {
        AutomaticDetection.Settings(storage.getInt("auto_start_seconds", 15), storage.getInt("auto_stop_seconds", 300))
    }.getOrDefault(AutomaticDetection.Settings()))
        private set

    fun selectAutomaticSettings(value: AutomaticDetection.Settings) {
        storage.edit().putInt("auto_start_seconds", value.startSeconds).putInt("auto_stop_seconds", value.stopSeconds).apply()
        automaticSettings = value
    }

    fun selectAppearance(value: String) {
        appearance = value
        storage.edit().putString("appearance", value).apply()
    }
    fun selectFuelMode(value: FuelMode) {
        fuelMode = value
        storage.edit().putString("fuel_mode", value.name).apply()
    }
}

@Composable
fun rememberRiderPreferences(): RiderPreferences {
    val context = LocalContext.current.applicationContext
    return remember(context) { RiderPreferences(context) }
}
