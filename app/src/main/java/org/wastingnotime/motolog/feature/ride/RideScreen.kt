package org.wastingnotime.motolog.feature.ride

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.*
import org.wastingnotime.motolog.data.repository.RideRepository
import org.wastingnotime.motolog.domain.model.RideState
import org.wastingnotime.motolog.domain.ride.observationAt
import org.wastingnotime.motolog.domain.ride.AutomaticDetection
import org.wastingnotime.motolog.feature.common.rememberRiderPreferences
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

@Composable
fun RideScreen(runtime: RideRuntime, bike: String, embedded: Boolean = false, configurationOnly: Boolean = false, trackingSettings: (() -> Unit)? = null, back: () -> Unit) {
    val context = LocalContext.current
    var view by remember { mutableStateOf<RideRepository.View?>(null) }
    var localError by remember { mutableStateOf<String?>(null) }
    var armed by remember { mutableStateOf(false) }
    var fine by remember { mutableStateOf(false) }
    var notifications by remember { mutableStateOf(false) }
    val error by runtime.error.collectAsState()
    val scope = rememberCoroutineScope()
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        fine = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        notifications = Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    LaunchedEffect(bike) {
        while (isActive) {
            fine = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            notifications = Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            try {
                view = withContext(Dispatchers.IO) { runtime.repository.view(bike, LocalDate.now().toString()) }
                armed = withContext(Dispatchers.IO) { runtime.repository.automatic() != null }
            }
            catch (_: Exception) { localError = "Local records unavailable. Reopen to recover committed records." }
            delay(1_000)
        }
    }
    fun start(resume: String? = null, auto: Boolean = false) {
        localError = null
        if (!fine) {
            permissions.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION) +
                if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.POST_NOTIFICATIONS) else emptyArray())
            return
        }
        // Activity-only launch: promote in the service after its final permission check.
        // A revoked permission between these checks must not leave a pending FGS-start deadline.
        try {
            context.startService(Intent(context, RideCaptureService::class.java)
                .setAction(if (auto) RideCaptureService.ARM else if (resume == null) RideCaptureService.START else RideCaptureService.RESUME)
                .putExtra("bike", bike).putExtra("operation", UUID.randomUUID().toString()).putExtra("ride", resume))
        } catch (_: RuntimeException) { localError = "Recording could not start. Keep MotoLog visible and check location permission." }
    }
    MaterialTheme {
        Surface(if (embedded) Modifier.fillMaxWidth() else Modifier.fillMaxSize()) {
            val layout = if (embedded) Modifier else Modifier.safeDrawingPadding().padding(20.dp).verticalScroll(rememberScrollState())
            Column(layout,
                verticalArrangement = Arrangement.spacedBy(if (embedded) 8.dp else 12.dp)) {
                if (!embedded) {
                    Text("Ride controls", style = MaterialTheme.typography.headlineSmall)
                    Text("Use controls only while safely stopped.")
                }
                if (!embedded || configurationOnly) {
                    Text(if (armed) "Automatic tracking: armed" else "Automatic tracking: off", style = MaterialTheme.typography.titleMedium)
                    AutomaticTimingSettings()
                    Text("Monitoring uses GPS and battery. Re-arm explicitly after interruption. Manual Stop also disarms monitoring.")
                    if (armed) OutlinedButton(onClick = {
                        context.startService(Intent(context, RideCaptureService::class.java).setAction(RideCaptureService.DISARM))
                    }, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)) { Text("Disarm automatic mode") }
                    else OutlinedButton(onClick = { start(auto = true) }, enabled = view != null && view?.active?.state != RideState.INTERRUPTED,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)) { Text("Arm automatic mode") }
                }
                val active = view?.active
                if (!configurationOnly) {
                    val stateLabel = when (active?.state) {
                        RideState.ACTIVE -> if (view?.cursor?.gap != null) "Recording · waiting for GPS" else if (active.ownership == org.wastingnotime.motolog.domain.model.RideOwnership.AUTOMATIC) "Recording automatically" else "Recording"
                        RideState.INTERRUPTED -> "Interrupted · recovery needed"
                        else -> if (view == null) "Loading ride status…" else "Not recording"
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text(stateLabel, modifier = Modifier.weight(1f).testTag("ride-state"), style = MaterialTheme.typography.titleMedium)
                        if (trackingSettings != null) TextButton(onClick = trackingSettings, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(if (armed) "Auto armed" else "Auto off")
                        }
                    }
                }
                if (!fine) Text("Precise location required to record GPS distance and speed.")
                if (!notifications) Text("Notifications unavailable. Recording status and Stop remain here.")
                if (!embedded || !fine || !notifications) TextButton(onClick = { permissions.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION) +
                    if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.POST_NOTIFICATIONS) else emptyArray()) }) { Text("Review recording permissions") }
                (localError ?: error)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (!configurationOnly) {
                    if (view == null) Text("Opening saved ride…")
                    else if (active == null) Button(onClick = { start() }, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)) { Text("Start ride", style = MaterialTheme.typography.titleLarge) }
                    else if (active.state == RideState.INTERRUPTED) {
                        Text("No distance or time is added for the interruption. Resume uses the same ride, with a new GPS baseline. End uses the last persisted usable observation (or start if none).")
                        Button(onClick = { start(active.id) }, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)) { Text("Resume same ride") }
                        OutlinedButton(onClick = { runtime.execute { runtime.repository.stop(active.id, observationAt(System.currentTimeMillis()), true) } },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)) { Text("End at last observation") }
                    } else {
                        if (active.ownership == org.wastingnotime.motolog.domain.model.RideOwnership.AUTOMATIC)
                            OutlinedButton(onClick = { start() }) { Text("Take manual ownership") }
                        Button(onClick = {
                        context.startService(Intent(context, RideCaptureService::class.java).setAction(RideCaptureService.STOP).putExtra("ride", active.id))
                    }, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)) { Text("Stop ride", style = MaterialTheme.typography.titleLarge) }
                    }
                }
                val saved = view
                if (saved != null && !embedded && !configurationOnly) {
                    Text("Today · recorded local days", style = MaterialTheme.typography.titleLarge)
                    Text("GPS distance: ${if (saved.millis == 0L) "unavailable · no eligible pairs" else String.format(Locale.US, "%.3f km", saved.meters / 1000)}", modifier = Modifier.testTag("ride-distance"))
                    Text("Average speed: ${saved.averageKmh?.let { String.format(Locale.US, "%.1f km/h", it) } ?: "unavailable · no eligible time"}", modifier = Modifier.testTag("ride-average"))
                    Text("Partial coverage · ${saved.millis / 1000} eligible seconds, including measured stops. Gaps excluded. ${saved.days.sumOf { it.gaps }} gap starts; ${saved.days.sumOf { it.rejected }} rejected fixes.")
                    saved.cursor?.gap?.let { Text("Open gap: ${saved.cursor.gapReason} · since ${java.time.Instant.ofEpochMilli(it.epochMillis)} · rejected ${saved.cursor.rejected}") }

                }
                if (!embedded) TextButton(onClick = { scope.launch { back() } }) { Text("Back to dashboard") }
            }
        }
    }
}

@Composable
private fun AutomaticTimingSettings() {
    val preferences = rememberRiderPreferences()
    val saved = preferences.automaticSettings
    var start by rememberSaveable { mutableStateOf(saved.startSeconds.toString()) }
    var stop by rememberSaveable { mutableStateOf(saved.stopSeconds.toString()) }
    val settings = runCatching { AutomaticDetection.Settings(start.toInt(), stop.toInt()) }.getOrNull()
    Text("Start after sustained movement at ≥6 km/h; stop after idle at ≤3 km/h. Durations are independent. GPS quality checks and at least four start fixes still apply.")
    OutlinedTextField(start, { start = it }, label = { Text("Auto-start duration (seconds)") },
        supportingText = { Text("1–120 seconds · default 15") }, isError = start.toIntOrNull() !in 1..120,
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
    OutlinedTextField(stop, { stop = it }, label = { Text("Auto-stop duration (seconds)") },
        supportingText = { Text("1–3600 seconds · default 300 (5 minutes)") }, isError = stop.toIntOrNull() !in 1..3600,
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
    OutlinedButton(onClick = { settings?.let(preferences::selectAutomaticSettings) },
        enabled = settings != null && settings != saved, modifier = Modifier.fillMaxWidth()) { Text("Save tracking durations") }
    Text("Saved: start ${saved.startSeconds} s · stop ${saved.stopSeconds} s. Changes apply next time you arm tracking; an armed session keeps its durations.")
}

/** Remains visible in parked management flows; Stop never depends on a fix or motion. */
@Composable
fun RideStatusBar(runtime: RideRuntime) {
    var status by remember { mutableStateOf<Pair<org.wastingnotime.motolog.data.local.RideSession?, org.wastingnotime.motolog.data.local.RecordingCursor?>>(null to null) }
    var armed by remember { mutableStateOf(false) }
    val context = LocalContext.current
    LaunchedEffect(runtime) {
        while (isActive) {
            try { armed = withContext(Dispatchers.IO) { runtime.repository.automatic() != null }; status = withContext(Dispatchers.IO) { runtime.repository.status() } } catch (_: Exception) { /* Screen shows read failure. */ }
            delay(1_000)
        }
    }
    val failure by runtime.error.collectAsState()
    failure?.let { MaterialTheme { Text(it, color = MaterialTheme.colorScheme.error,
        modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp)) } }
    val active = status.first
    if (active == null && armed) MaterialTheme {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp)) {
            Text("Automatic mode armed", Modifier.weight(1f))
            Button(onClick = { context.startService(Intent(context, RideCaptureService::class.java).setAction(RideCaptureService.DISARM)) }) { Text("Disarm") }
        }
    }
    if (active != null) MaterialTheme {
        Surface(tonalElevation = 4.dp) {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text((if (armed) "Auto armed · " else "Auto off · ") + if (failure != null) "Recording stopped · reopen to recover"
                    else if (active.state == RideState.INTERRUPTED) "Ride interrupted · open Ride controls"
                    else if (status.second?.gap != null) "Recording · GPS gap" else "Recording · GPS estimate", modifier = Modifier.weight(1f).padding(top = 12.dp))
                if (active.state == RideState.ACTIVE) Button(onClick = {
                    context.startService(Intent(context, RideCaptureService::class.java).setAction(RideCaptureService.STOP).putExtra("ride", active.id))
                }, modifier = Modifier.heightIn(min = 56.dp)) { Text("Stop ride", style = MaterialTheme.typography.titleLarge) }
            }
        }
    }
}
