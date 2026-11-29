package org.wastingnotime.motolog.feature.ride

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.wastingnotime.motolog.data.local.*
import org.wastingnotime.motolog.data.repository.RideRepository
import org.wastingnotime.motolog.feature.common.observationText
import java.util.Locale

@Composable
fun RideHistoryScreen(repository: RideRepository, bike: String, back: () -> Unit) {
    var offset by rememberSaveable { mutableIntStateOf(0) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var eventOffset by rememberSaveable(selected) { mutableIntStateOf(0) }
    var gapOffset by rememberSaveable(selected) { mutableIntStateOf(0) }
    var rows by remember { mutableStateOf<List<RideRepository.DailySummary>?>(null) }
    var detail by remember { mutableStateOf<RideRepository.DailySummary?>(null) }
    var events by remember { mutableStateOf<List<RideSample>>(emptyList()) }
    var gaps by remember { mutableStateOf<List<RideGap>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var sourceDetails by remember(selected) { mutableStateOf(false) }
    BackHandler { if (selected != null) selected = null else back() }
    LaunchedEffect(offset, selected, eventOffset, gapOffset) {
        error = null; detail = null
        try {
            withContext(Dispatchers.IO) {
                val id = selected
                if (id == null) rows = repository.dailyHistory(bike, offset)
                else { detail = repository.dailySummary(bike, id); events = repository.dailyEvents(bike, id, eventOffset); gaps = repository.dailyGaps(bike, id, gapOffset) }
            }
        } catch (_: Exception) { error = "Ride history unavailable. Saved records are retained; return and try again." }
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = { if (selected != null) selected = null else back() }) { Text(if (selected == null) "Back to parked maintenance" else "Back to rides") }
        Text(if (selected == null) "Ride history" else "Daily tracking", style = MaterialTheme.typography.headlineMedium)
        Text("Parked management · read only")
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (selected == null) {
            val page = rows
            if (page == null && error == null) Text("Opening ride history…")
            if (page?.isEmpty() == true) Text("No rides on this page.")
            page.orEmpty().forEach { day ->
                Card(onClick = { selected = day.date }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(java.time.LocalDate.parse(day.date).format(dayFormat), style = MaterialTheme.typography.titleMedium)
                        Text("GPS distance: ${if (day.millis > 0) String.format(Locale.US, "%.3f km", day.meters / 1000) else "Unavailable"}")
                        Text("Average speed: ${day.averageKmh?.let { String.format(Locale.US, "%.1f km/h", it) } ?: "Unavailable"}")
                        Text("Tracked duration: ${if (day.millis > 0) durationText(day.millis) else "Unavailable"}")
                    }
                }
            }
            if (offset > 0) TextButton(onClick = { rows = null; offset = (offset - 20).coerceAtLeast(0) }) { Text("Newer rides") }
            if (page?.size == 20) TextButton(onClick = { rows = null; offset += 20 }) { Text("Older rides") }
        } else detail?.let { saved ->
            Text(saved.date, style = MaterialTheme.typography.titleLarge)
            Text("GPS distance: ${if (saved.millis > 0) String.format(Locale.US, "%.3f km", saved.meters / 1000) else "unavailable · no eligible pairs"}")
            Text("Average speed: ${saved.averageKmh?.let { String.format(Locale.US, "%.1f km/h", it) } ?: "unavailable · no eligible time"}")
            Text("Eligible duration: ${if (saved.millis > 0) "${saved.millis / 1000} seconds" else "unavailable"}")
            Text("Partial GPS coverage · measured stops included; gaps excluded. ${saved.gaps} gap starts; ${saved.rejected} rejected fixes.")
            Text("Speed-change events", style = MaterialTheme.typography.titleLarge)
            Text("Native GPS speed · first usable speed and changes of at least 5 km/h")
            if (events.isEmpty()) Text("No events on this page.")
            events.forEach { Text("${observationText(it.observed)} · ${String.format(Locale.US, "%.1f km/h", it.speedMps * 3.6)}") }
            if (events.size == 20) TextButton(onClick = { eventOffset += 20 }) { Text("Next speed events") }
            if (eventOffset > 0) TextButton(onClick = { eventOffset = 0 }) { Text("First speed events") }
            Text("Coverage gap starts", style = MaterialTheme.typography.titleLarge)
            if (gaps.isEmpty()) Text("No saved gaps on this page.")
            gaps.forEach { Text("${it.reason.lowercase().replace('_', ' ')} · ${observationText(it.started)} → ${it.ended?.let(::observationText) ?: "open"} · ${it.rejectedCount} rejected fixes") }
            if (gaps.size == 20) TextButton(onClick = { gapOffset += 20 }) { Text("Next gaps") }
            if (gapOffset > 0) TextButton(onClick = { gapOffset = 0 }) { Text("First gaps") }
            TextButton(onClick = { sourceDetails = !sourceDetails }) { Text("Recording source details") }
            if (sourceDetails) Text("GPS evidence · recorded local-day allocations across all recording intervals. Gap details are grouped by their recorded start day.")
        }
    }
}

private val dayFormat = java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

private fun durationText(millis: Long): String {
    val seconds = millis / 1000
    return buildList {
        if (seconds >= 3600) add("${seconds / 3600} h")
        if (seconds >= 60) add("${seconds / 60 % 60} min")
        if (seconds < 60 || seconds % 60 != 0L) add("${seconds % 60} s")
    }.joinToString(" ")
}
