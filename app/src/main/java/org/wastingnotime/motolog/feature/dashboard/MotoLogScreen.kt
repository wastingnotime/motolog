package org.wastingnotime.motolog.feature.dashboard

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.isSystemInDarkTheme
import org.wastingnotime.motolog.feature.common.rememberRiderPreferences
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.luminance
import androidx.core.view.WindowCompat
import android.app.Activity
import android.content.ContextWrapper
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import org.wastingnotime.motolog.data.repository.*
import org.wastingnotime.motolog.domain.fuel.*
import org.wastingnotime.motolog.domain.model.FuelMode
import org.wastingnotime.motolog.domain.maintenance.*
import org.wastingnotime.motolog.feature.common.ownerReadingAgeText
import org.wastingnotime.motolog.feature.fuel.FuelScreen
import org.wastingnotime.motolog.feature.maintenance.MaintenanceScreen
import org.wastingnotime.motolog.feature.registration.RegistrationScreen
import org.wastingnotime.motolog.feature.ride.*
import java.time.LocalDate
import java.util.Locale

@Composable
fun MotoLogScreen(registration: RegistrationRepository, maintenance: MaintenanceRepository,
    fuel: FuelRepository, runtime: RideRuntime, clock: () -> Long = System::currentTimeMillis) {
    val preferences = rememberRiderPreferences()
    val snackbars = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var route by rememberSaveable { mutableStateOf("dashboard") }
    var saved by remember { mutableStateOf<WriteBatch?>(null) }
    var ride by remember { mutableStateOf<RideRepository.View?>(null) }
    var due by remember { mutableStateOf<MaintenanceView?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(route) {
        while (isActive) {
            try {
                val loaded = withContext(Dispatchers.IO) { fuel.snapshot() }
                saved = loaded; now = clock(); error = null
                loaded.bikes.singleOrNull()?.let { bike ->
                    val reading = loaded.readings.filter { it.certainty == org.wastingnotime.motolog.domain.model.Certainty.CONFIRMED }.maxByOrNull { it.observed!!.epochMillis }
                    ride = withContext(Dispatchers.IO) { runtime.repository.view(bike.id, LocalDate.now().toString()) }
                    due = withContext(Dispatchers.IO) {
                        try { maintenance.refresh(bike.id, reading?.id, LocalDate.now(), now) }
                        catch (_: MilestoneReviewRequired) { maintenance.existing(bike.id, reading?.id, LocalDate.now(), now) }
                    }
                }
            } catch (_: Exception) { due = null; error = "Local records unavailable. Saved records are retained. Reopen to try again." }
            if (route != "dashboard") break
            delay(5_000)
        }
    }
    val bike = saved?.bikes?.singleOrNull()
    val reading = saved?.readings?.filter { it.certainty == org.wastingnotime.motolog.domain.model.Certainty.CONFIRMED }?.maxByOrNull { it.observed!!.epochMillis }
    var maintenanceParent by rememberSaveable { mutableStateOf("dashboard") }
    val parent = when (route) {
        "maintenance" -> maintenanceParent
        "fuel", "rides", "maintenance-history", "registration" -> "records"
        else -> "dashboard"
    }
    val backToParent = { route = parent }
    val backLabel = if (parent == "records") "Back to parked maintenance" else "Back to dashboard"
    val home = { route = "dashboard" }
    val dark = when (preferences.appearance) { "Light" -> false; "Dark" -> true; else -> isSystemInDarkTheme() }
    val colors = if (dark) darkColorScheme(
        primary = Color(0xFF8DD8C0), onPrimary = Color(0xFF00382B),
        secondaryContainer = Color(0xFF293E4C), onSecondaryContainer = Color(0xFFF0F4F6),
        primaryContainer = Color(0xFF244C41), onPrimaryContainer = Color(0xFFD4F8E9),
        surface = Color(0xFF10181E), background = Color(0xFF10181E),
        onSurface = Color(0xFFF0F4F6), onSurfaceVariant = Color(0xFFCED8DF),
        surfaceContainerHighest = Color(0xFF26343F)
    ) else lightColorScheme(primary = Color(0xFF155E63), onPrimary = Color.White,
        secondaryContainer = Color(0xFFDCE8EE), onSecondaryContainer = Color(0xFF152D39),
        primaryContainer = Color(0xFFD7EEEA), onPrimaryContainer = Color(0xFF102F30),
        surfaceContainerHighest = Color(0xFFE3ECE8), onSurfaceVariant = Color(0xFF394B48), background = Color(0xFFF6F8F6), surface = Color(0xFFF6F8F6))
    MaterialTheme(colorScheme = colors) {
        val view = LocalView.current
        val lightSurface = MaterialTheme.colorScheme.surface.luminance() > 0.5f
        SideEffect {
            val activity = generateSequence(view.context) { (it as? ContextWrapper)?.baseContext }
                .filterIsInstance<Activity>().firstOrNull()
            activity?.let {
                WindowCompat.getInsetsController(it.window, view).apply {
                    isAppearanceLightStatusBars = lightSurface
                    isAppearanceLightNavigationBars = lightSurface
                }
            }
        }
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                if (route != "dashboard") RideStatusBar(runtime)
                SnackbarHost(snackbars, modifier = if (snackbars.currentSnackbarData != null) Modifier.statusBarsPadding() else Modifier)
                Box(Modifier.weight(1f)) {
                    BackHandler(enabled = route != "dashboard", onBack = backToParent)
                    when {
                        route == "registration" || saved != null && bike == null -> RegistrationScreen(registration, back = backToParent.takeIf { route != "dashboard" }, backLabel = backLabel)
                        route == "quick-refuel" && bike != null -> FuelScreen(fuel, bike.id, "refuel", true, onSaved = { home(); scope.launch { snackbars.showSnackbar("Refuel saved") } }, back = home)
                        route == "update-odometer" && bike != null -> FuelScreen(fuel, bike.id, "reading",
                            onSaved = { home(); scope.launch { snackbars.showSnackbar("Odometer saved") } }, back = home)
                        route == "fuel" && bike != null -> FuelScreen(fuel, bike.id, backLabel = backLabel, back = backToParent)
                        route == "maintenance" && bike != null -> MaintenanceScreen(maintenance, bike.id, reading?.id,
                            backLabel = backLabel, back = backToParent)
                        route == "maintenance-history" && bike != null -> MaintenanceScreen(maintenance, bike.id, null,
                            initialScreen = "history", backLabel = backLabel, back = backToParent)
                        route == "rides" && bike != null -> RideHistoryScreen(runtime.repository, bike.id, backToParent)
                        route == "settings" -> RegistrationScreen(registration, fuel = fuel, rides = runtime, back = home, setup = {
                            Text("Appearance", style = MaterialTheme.typography.titleLarge)
                            listOf("System", "Light", "Dark").forEach { choice ->
                                OutlinedButton(onClick = { preferences.selectAppearance(choice) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                    Text((if (preferences.appearance == choice) "✓ " else "") + if (choice == "System") "Follow system" else choice)
                                }
                            }
                            Text("Default refuel entry", style = MaterialTheme.typography.titleLarge)
                            FuelMode.entries.forEach { mode ->
                                OutlinedButton(onClick = { preferences.selectFuelMode(mode) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                    Text((if (preferences.fuelMode == mode) "✓ " else "") + if (mode == FuelMode.UNIT_PRICE) "Total paid + price per liter" else "Total paid + liters")
                                }
                            }
                            bike?.let { RideScreen(runtime, it.id, embedded = true, configurationOnly = true, back = home) }
                            Text("Display: English (US) · km · liters · km/h · BRL")
                            Text("Records are stored on this device and work offline.")
                        })
                        route == "records" -> Column(Modifier.fillMaxSize().safeDrawingPadding().padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            TextButton(onClick = home) { Text("Back to dashboard") }
                            Text("Parked maintenance", style = MaterialTheme.typography.headlineSmall)
                            listOf("maintenance" to "Maintenance pending", "maintenance-history" to "Maintenance history", "rides" to "Ride history", "fuel" to "Fuel history", "registration" to "Motorcycle and checklist").forEach { (destination, label) ->
                                OutlinedButton(onClick = { maintenanceParent = "records"; route = destination }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(label) }
                            }
                        }
                        else -> Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Text("MotoLog · Your Fazer", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                                TextButton(onClick = { route = "settings" }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Settings") }
                            }
                            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                                if (saved == null) Text("Opening local records…")
                                bike?.let {
                                    val status = FuelProjection.evaluate(it.id, saved!!.fuels, saved!!.readings, now)
                                    MaintenanceButton(maintenanceIndicator(due), dark) { maintenanceParent = "dashboard"; route = "maintenance" }
                                    OutlinedButton(onClick = { route = "records" }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Parked maintenance") }
                                    DashboardMetrics(listOf(
                                        DashboardMetric("GPS distance today", ride?.takeIf { it.millis > 0 }?.let { String.format(Locale.US, "%.1f km", it.meters / 1000) }
                                            ?: "Unavailable · No GPS data yet", "dashboard-distance"),
                                        DashboardMetric("Average speed today", ride?.averageKmh?.let { String.format(Locale.US, "%.1f km/h", it) }
                                            ?: "Unavailable · No GPS data yet", "dashboard-average"),
                                        DashboardMetric("Kilometers since refuel", status.kilometersSince?.let { km -> "$km km" }
                                            ?: "Unavailable · ${fuelUnavailableLabel(status.unavailable!!)}", "dashboard-fuel"),
                                        DashboardMetric("Last refuel odometer", status.refuelReading?.kilometers?.let { km -> "$km km" }
                                            ?: "Unavailable", "dashboard-last-refuel"),
                                        DashboardMetric("Last odometer", status.current?.kilometers?.let { km -> "$km km" }
                                            ?: "Unavailable", "dashboard-last-odometer",
                                            status.current?.observed?.let { observed ->
                                                java.time.Instant.ofEpochMilli(observed.epochMillis)
                                                    .atZone(java.time.ZoneId.of(observed.zoneId)).toLocalDate()
                                                    .format(java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US))
                                            }, readingAge = status.currentAgeMillis?.let(::ownerReadingAgeText),
                                            update = { route = "update-odometer" })
                                    ))
                                    Spacer(Modifier.height(24.dp))
                                }
                            }
                            bike?.let {
                                Surface(tonalElevation = 3.dp) {
                                    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        RideScreen(runtime, it.id, embedded = true, trackingSettings = { route = "settings" }, back = home)
                                        FilledTonalButton(onClick = { route = "quick-refuel" }, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)) { Text("Quick refuel", style = MaterialTheme.typography.titleLarge) }
                                        Text("Use controls only while safely stopped.", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class DashboardMetric(val label: String, val value: String, val tag: String,
    val observedDate: String? = null, val readingAge: String? = null, val update: (() -> Unit)? = null)

@Composable
private fun DashboardMetrics(metrics: List<DashboardMetric>) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 340.dp && fontScale < 1.5f) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                metrics.chunked(2).forEach { pair ->
                    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { Metric(it, Modifier.weight(1f).fillMaxHeight()) }
                    }
                }
            }
        } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            metrics.forEach { Metric(it, Modifier.fillMaxWidth()) }
        }
    }
}

@Composable
private fun Metric(metric: DashboardMetric, modifier: Modifier) {
    Card(modifier.heightIn(min = 88.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(metric.label, style = MaterialTheme.typography.labelLarge)
            val value = buildAnnotatedString {
                if (metric.value.startsWith("Unavailable")) append("—")
                else {
                    append(metric.value.substringBeforeLast(" "))
                    withStyle(SpanStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium)) {
                        append(" " + metric.value.substringAfterLast(" "))
                    }
                }
            }
            Text(value,
                style = MaterialTheme.typography.headlineLarge.copy(fontSize = 36.sp, fontWeight = FontWeight.Bold),
                modifier = Modifier.testTag(metric.tag))
            if (metric.value.startsWith("Unavailable")) Text(metric.value.removePrefix("Unavailable · "), style = MaterialTheme.typography.bodyMedium)
            metric.observedDate?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            metric.readingAge?.let {
                Text(it, modifier = Modifier.testTag("dashboard-reading"), style = MaterialTheme.typography.bodyMedium)
            }
            metric.update?.let { TextButton(onClick = it) { Text("Update odometer") } }
        }
    }
}

private fun fuelUnavailableLabel(reason: FuelUnavailable): String = when (reason) {
    FuelUnavailable.NO_REFUEL -> "No refuel recorded"
    FuelUnavailable.NO_CURRENT, FuelUnavailable.STALE, FuelUnavailable.BEFORE_REFUEL -> "Update owner odometer"
    FuelUnavailable.FUTURE -> "Check observation time"
    FuelUnavailable.REFUEL_READING -> "Refuel reading unavailable"
    FuelUnavailable.AMBIGUOUS_REFUEL, FuelUnavailable.INVALID_SEQUENCE -> "Readings need review"
}

@Composable
private fun MaintenanceButton(status: MaintenanceIndicator, dark: Boolean, open: () -> Unit) {
    val background = when (status) {
        MaintenanceIndicator.DUE -> if (dark) Color(0xFF642B2B) else Color(0xFFFBE0DD)
        MaintenanceIndicator.REVIEW -> if (dark) Color(0xFF53430F) else Color(0xFFFFEDB3)
        MaintenanceIndicator.CURRENT -> if (dark) Color(0xFF244C41) else Color(0xFFD7EEEA)
    }
    val foreground = when (status) {
        MaintenanceIndicator.DUE -> if (dark) Color(0xFFFFDAD6) else Color(0xFF751C19)
        MaintenanceIndicator.REVIEW -> if (dark) Color(0xFFFFE69B) else Color(0xFF514000)
        MaintenanceIndicator.CURRENT -> if (dark) Color(0xFFD4F8E9) else Color(0xFF102F30)
    }
    Button(onClick = open, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("dashboard-maintenance"),
        colors = ButtonDefaults.buttonColors(containerColor = background, contentColor = foreground)) {
        Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
            Text("Check maintenance", style = MaterialTheme.typography.labelLarge)
            Text(status.label, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
