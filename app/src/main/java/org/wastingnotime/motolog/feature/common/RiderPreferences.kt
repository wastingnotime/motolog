package org.wastingnotime.motolog.feature.common

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import org.wastingnotime.motolog.domain.model.FuelMode

/** Device-local display/input preferences; arming GPS remains an explicit action. */
class RiderPreferences(context: Context) {
    private val storage = context.getSharedPreferences("rider_preferences", Context.MODE_PRIVATE)
    var appearance by mutableStateOf(storage.getString("appearance", "System") ?: "System")
        private set
    var fuelMode by mutableStateOf(runCatching {
        FuelMode.valueOf(storage.getString("fuel_mode", FuelMode.UNIT_PRICE.name)!!)
    }.getOrDefault(FuelMode.UNIT_PRICE))
        private set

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
