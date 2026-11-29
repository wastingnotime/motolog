package org.wastingnotime.motolog.feature.maintenance

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import org.wastingnotime.motolog.data.local.*
import org.wastingnotime.motolog.domain.model.MaintenanceKind
import org.wastingnotime.motolog.data.repository.*
import org.wastingnotime.motolog.domain.maintenance.*
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Offline checklist selection, atomic outcomes and ordinary programmed work. */
@Composable
fun MaintenanceScreen(repository: MaintenanceRepository, bikeId: String, readingId: String?, initialScreen: String = "pending",
    backLabel: String = "Back to parked maintenance", back: () -> Unit) {
    var view by remember { mutableStateOf<MaintenanceView?>(null) }
    var histories by remember { mutableStateOf<List<CompletedMaintenancePack>?>(null) }
    var priorServices by remember { mutableStateOf<Map<String, List<MaintenanceHistory>>>(emptyMap()) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var screen by rememberSaveable { mutableStateOf(initialScreen) }
    var reviewingHistory by rememberSaveable { mutableStateOf(false) }
    val formState = rememberSaveableStateHolder()
    var chosen by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var expected by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var expectedAnchors by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var operationId by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    var postponing by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var ownerReading by remember { mutableStateOf<OdometerReading?>(null) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(60_000) } }
    val scope = rememberCoroutineScope()
    fun command(action: () -> Unit) {
        busy = true; error = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) { action() }
                formState.removeState(operationId)
                view = null
                histories = null
                screen = initialScreen
                chosen = arrayListOf()
                postponing = false
                operationId = UUID.randomUUID().toString()
                reload++
                notice = "Saved on this device."
            } catch (e: Exception) {
                error = if (e is IllegalArgumentException) e.message else "Could not save. Saved records are retained. Retry this same form."
            } finally { busy = false }
        }
    }
    LaunchedEffect(bikeId, readingId, reload, now / 60_000) {
        try {
            if (withContext(Dispatchers.IO) { repository.operationApplied(operationId) }) {
                formState.removeState(operationId)
                screen = initialScreen
                reviewingHistory = false
                chosen = arrayListOf()
                postponing = false
                operationId = UUID.randomUUID().toString()
                notice = "Saved action recovered on this device."
            }
            if (initialScreen == "pending") {
                val today = LocalDate.now()
                ownerReading = withContext(Dispatchers.IO) { repository.ownerReading(readingId) }
                val loaded = try {
                    withContext(Dispatchers.IO) { repository.refresh(bikeId, readingId, today, System.currentTimeMillis()) }
                } catch (review: MilestoneReviewRequired) {
                    error = review.message
                    withContext(Dispatchers.IO) { repository.existing(bikeId, readingId, today) }
                }
                priorServices = withContext(Dispatchers.IO) { repository.priorServices(bikeId, today) }
                view = loaded
            }
        } catch (_: Exception) { error = "Maintenance unavailable. Saved records are retained; return and try again." }
        try { histories = withContext(Dispatchers.IO) { repository.historyPacks(bikeId) } }
        catch (_: Exception) { error = "History unavailable. Saved records are retained; return and try again." }
    }
    fun open(next: String) {
        expected = ArrayList(view?.pending.orEmpty().filter { it.occurrence.id in chosen }
            .map { "${it.occurrence.revision}:${it.occurrence.id}" })
        expectedAnchors = ArrayList(view?.rules.orEmpty().map { "${it.anchorRevision}:${it.item.baseline.id}" })
        formState.removeState(operationId)
        operationId = UUID.randomUUID().toString(); screen = next; error = null; notice = null
    }
    fun expectedRevision(id: String, values: List<String>): Int = values.single {
        it.substringAfter(':') == id }.substringBefore(':').toInt()
    val goBack: () -> Unit = {
        if (!busy) {
            if (reviewingHistory) reviewingHistory = false
            else if (screen == initialScreen) back() else { screen = initialScreen; error = null }
        }
    }
    BackHandler(enabled = screen != initialScreen || reviewingHistory || busy, onBack = goBack)
    val scroll = rememberScrollState()
    LaunchedEffect(screen, reviewingHistory) { scroll.scrollTo(0) }
    MaterialTheme {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().padding(20.dp).verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(enabled = !busy, onClick = goBack) { Text(when {
                    reviewingHistory -> "Back to pack review"
                    screen == initialScreen -> backLabel
                    initialScreen == "history" -> "Back to maintenance history"
                    else -> "Back to pending work"
                }) }
                error?.takeIf { screen != "corrective" }?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("maintenance-error")) }
                notice?.let { Text(it) }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (reviewingHistory || screen == "history") {
                    Text("Maintenance history", style = MaterialTheme.typography.headlineSmall)
                    if (!reviewingHistory) Button(enabled = !busy, onClick = { open("corrective") }) { Text("New corrective service") }
                    histories?.let { HistoryPacks(it) } ?: Text("Opening completed history…")
                    return@Column
                }
                if (screen == "corrective") {
                    CorrectiveForm(busy, error) { details ->
                        command { repository.recordCorrective(operationId, bikeId, details, LocalDate.now(), System.currentTimeMillis()) }
                    }
                    return@Column
                }
                Text("Maintenance pending", style = MaterialTheme.typography.headlineSmall)
                Text("Owner odometer", style = MaterialTheme.typography.titleMedium)
                val reading = ownerReading
                if (reading?.kilometers == null) Text("No odometer reading available")
                else Text("${reading.kilometers} km · ${reading.observed?.let {
                    Instant.ofEpochMilli(it.epochMillis).atZone(ZoneId.of(it.zoneId)).toLocalDate().format(maintenanceDateFormat)
                } ?: "Date unknown"}")
                val saved = view
                if (saved == null && error == null) Text("Evaluating local records…")
                saved?.let { model ->
                    when (screen) {
                        "create", "schedule" -> {
                            val existing = model.pending.find { it.occurrence.id == chosen.singleOrNull() }?.occurrence
                            ProgrammedForm(busy, if (screen == "schedule") existing else null) { action, component, target, unscheduled ->
                                command {
                                    if (screen == "schedule") {
                                        val row = requireNotNull(existing)
                                        repository.scheduleProgrammedJob(operationId, ObligationSelection(row.id, expectedRevision(row.id, expected)), requireNotNull(target), System.currentTimeMillis())
                                    } else repository.createProgrammedJob(operationId, bikeId, action, component, target, unscheduled, System.currentTimeMillis())
                                }
                            }
                        }
                        "outcome" -> formState.SaveableStateProvider(operationId) {
                            val rows = chosen.mapNotNull { id -> model.pending.find { it.occurrence.id == id }?.occurrence }
                            if (rows.size != chosen.size || rows.any { "${it.revision}:${it.id}" !in expected }) Text("Selection changed. Return to pending work and review history before selecting again.")
                            else OutcomeForm(rows, model, busy, postponing, priorServices,
                                openHistory = { reviewingHistory = true }) { done, details, target, reason, dropped, anchors, reconciled, prior ->
                                val selected = rows.map { ObligationSelection(it.id, expectedRevision(it.id, expected)) }
                                val groups = done.groupBy { row -> Pair(row.rule, model.pending.single { it.occurrence.id == row.id }.groupId) }
                                // Capture intent on the UI thread. All reads and the enclosing write run off it.
                                command {
                                    val actions = groups.map { (key, actionRows) ->
                                        PerformedAction(actionRows.map { it.id }, requireNotNull(details),
                                            key.second.takeIf { it in anchors }?.let { id -> AnchorChoice(id, expectedRevision(id, expectedAnchors), reconciled) })
                                    }
                                    repository.applyOutcome(operationId, ChecklistOutcome(selected, actions, target, reason, dropped, prior.map { (id, history) ->
                                        val group = model.pending.single { it.occurrence.id == id }.groupId
                                        PriorServiceSelection(id, history.id, expectedAnchors.find { it.substringAfter(':') == group }
                                            ?.substringBefore(':')?.toInt(), reconciled)
                                    }, packScoped = true),
                                        readingId, LocalDate.now(), System.currentTimeMillis())
                                }
                            }
                        }
                        else -> {
                            Button(enabled = !busy, onClick = { open("create") }) { Text("New programmed job") }
                            MaintenancePacks(model.pending, busy, review = { work, postpone ->
                                chosen = ArrayList(work.map { it.occurrence.id })
                                postponing = postpone
                                open("outcome")
                            }, schedule = { id ->
                                chosen = arrayListOf(id); open("schedule")
                            })
                            Text(model.coverage, modifier = Modifier.testTag("due-coverage"))
                            var showRules by rememberSaveable { mutableStateOf(false) }
                            TextButton(onClick = { showRules = !showRules }) {
                                Text(if (showRules) "Hide coverage and rule details" else "Coverage and rule details")
                            }
                            if (showRules) model.rules.forEach { rule ->
                                Text("${rule.item.label} · ${rule.item.effective.action} ${rule.item.effective.component}",
                                    style = MaterialTheme.typography.titleMedium)
                                Text(label(rule.evaluation))
                                if (rule.anchorHistoryId == null) Text("Qualifying prior completion: unknown")
                                if (rule.support == RuleSupport.OIL && rule.evaluation.calendar == BranchStatus.UNKNOWN)
                                    Text("Oil calendar status unknown; mileage is evaluated independently.")
                                if (readingId == null && rule.support in listOf(RuleSupport.OIL, RuleSupport.OIL_FILTER))
                                    Text("1,000 km first target · informational, unadopted until the first confirmed owner reading.")
                                rule.item.effective.coverageNote?.let { Text(it) }
                                Text(rule.item.source, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

private val maintenanceDateFormat = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

@Composable
private fun MaintenancePacks(pending: List<PendingWork>, busy: Boolean,
    review: (List<PendingWork>, Boolean) -> Unit, schedule: (String) -> Unit) {
    if (pending.isEmpty()) Text("No pending maintenance.")
    val packs = pending.groupBy { it.pack }.entries.sortedWith(compareBy<Map.Entry<MaintenancePackTarget, List<PendingWork>>> {
        if (it.value.any { work -> work.effective.status == DueStatus.DUE }) 0 else 1
    }.thenBy { it.key.km ?: Long.MAX_VALUE }.thenBy { it.key.date ?: "" }.thenBy { it.key.job ?: "" })
    packs.forEach { (target, work) ->
        Card(Modifier.fillMaxWidth().testTag("pending-pack-${target.title}")) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (target.job == null) target.title else "Programmed · ${target.title}",
                    style = MaterialTheme.typography.titleMedium)
                val statuses = work.groupingBy { label(it.effective) }.eachCount()
                Text(if (statuses.size == 1) statuses.keys.single()
                    else statuses.entries.joinToString(" · ") { (status, count) -> "$count $status" })
                work.forEach { pendingWork ->
                    val row = pendingWork.occurrence
                    key(row.id) {
                        Text("${row.rule.action} ${row.rule.component}")
                        if (statuses.size > 1) Text(label(pendingWork.effective))
                        if (pendingWork.priorAnchorNeedsReconciliation)
                            Text("Prior completion anchor · reconciliation required")
                        var details by rememberSaveable { mutableStateOf(false) }
                        TextButton(onClick = { details = !details }) {
                            Text(if (details) "Hide details for ${row.rule.component}" else "Details for ${row.rule.component}")
                        }
                        if (details) PendingTarget(pendingWork)
                        if (row.kind == MaintenanceKind.PROGRAMMED && row.effectiveKm == null && row.effectiveDate == null)
                            TextButton(enabled = !busy, onClick = { schedule(row.id) }) { Text("Schedule ${row.rule.component}") }
                    }
                }
                Button(enabled = !busy, onClick = { review(work, false) }) { Text("Review pack") }
                TextButton(enabled = !busy, onClick = { review(work, true) }) { Text("Postpone pack") }
            }
        }
    }
}

@Composable
private fun PendingTarget(work: PendingWork) {
    val row = work.occurrence
    if (work.priorAnchorNeedsReconciliation)
        Text("Retained obligation from a prior completion anchor. Reconcile explicitly with newer work; this is not the current recurrence calculation.")
    Text("${row.rule.action} ${row.rule.component} · ${label(work.effective)}")
    Text("Original target: ${row.originalKm?.let { "$it km" } ?: "km unknown"} / ${row.originalDate ?: "date unknown"}\n" +
        "Effective target: ${row.effectiveKm?.let { "$it km" } ?: "km unknown"} / ${row.effectiveDate ?: "date unknown"}")
    if (row.changeReason?.startsWith("Initial scheduling") == true)
        Text("Initial scheduling · originally unscheduled; no performance recorded.")
    else if (row.originalKm != row.effectiveKm || row.originalDate != row.effectiveDate)
        Text("Originally: ${label(work.originally)} · postponed until the effective target; no performance recorded.")
    Text("Source: ${row.rule.sourceIdentity ?: "Owner"}; ${row.rule.locator.orEmpty()}", style = MaterialTheme.typography.bodySmall)
}

private fun label(result: DueResult): String = when (result.status) {
    DueStatus.DUE -> "Due"
    DueStatus.NOT_DUE -> "Below known targets"
    DueStatus.UNKNOWN -> "Unknown — missing evidence"
    DueStatus.MANUAL_REVIEW -> "Manual review required"
    DueStatus.UNSCHEDULED -> "Open — unscheduled"
} + if (result.manualReview && result.status == DueStatus.DUE) " · condition/event review still required" else ""

@Composable
private fun HistoryPacks(packs: List<CompletedMaintenancePack>) {
    if (packs.isEmpty()) Text("No performed work recorded.")
    packs.forEach { pack ->
        key(pack.target ?: pack.items.first().history.id) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    pack.target?.let { target ->
                        Text(if (target.job == null) target.title else "Programmed · ${target.title}",
                            style = MaterialTheme.typography.titleMedium)
                    }
                    pack.items.forEach { item ->
                        val row = item.history
                        key(row.id, item.occurrenceId) {
                            var expanded by rememberSaveable { mutableStateOf(false) }
                            Text("${row.rule.action} ${row.rule.component} · ${row.performedDate ?: "Date unknown"}")
                            if (item.priorService) Text("Covered by earlier service", style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = { expanded = !expanded }) {
                                Text(if (expanded) "Hide details for ${row.rule.component}" else "Details for ${row.rule.component}")
                            }
                            if (expanded) {
                                Text("Kind: ${row.kind} · Service zone: ${row.performedZone ?: "unknown"}")
                                Text("Issue / description: ${row.description}")
                                Text("${row.performedWork}\nOwner odometer: ${row.odometerKm ?: "unknown"} km\nEvidence: ${row.anchorEvidence ?: "unknown"}")
                                Text("Original: ${item.originalKm ?: "unknown"} km / ${item.originalDate ?: "unknown"}")
                                if (pack.target == null)
                                    Text("Effective: ${row.effectiveKm ?: "unknown"} km / ${row.effectiveDate ?: "unknown"}")
                                Text("Cost BRL: ${row.costBrl?.let { java.math.BigDecimal(it).setScale(2).toPlainString() } ?: "unknown"}")
                                Text("Location: ${row.location ?: "unknown"}")
                                Text("Replacements: ${row.replacements ?: "unknown"}")
                                Text("Source: ${row.rule.sourceKind} · ${row.rule.sourceIdentity ?: "Owner"} · ${row.rule.locator.orEmpty()} · baseline ${row.rule.baselineRevision ?: "unknown"} / override ${row.rule.overrideRevision ?: "none"}")
                            }
                        }
                    }
                }
            }
        }
    }
}
