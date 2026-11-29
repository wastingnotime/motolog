package org.wastingnotime.motolog.feature.maintenance

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import org.wastingnotime.motolog.data.local.*
import org.wastingnotime.motolog.data.repository.*
import java.time.LocalDate
import java.time.ZoneId

@Composable
internal fun MaintenanceField(label: String, value: String, busy: Boolean, change: (String) -> Unit) {
    OutlinedTextField(value, change, enabled = !busy, label = { Text(label) }, modifier = Modifier.fillMaxWidth())
}
@Composable
internal fun MaintenanceChoice(label: String, checked: Boolean, busy: Boolean = false, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked, enabled = !busy, role = Role.Checkbox, onValueChange = change)) {
        Checkbox(checked, null, enabled = !busy)
        Text(label, Modifier.padding(top = 12.dp))
    }
}
internal fun target(km: String, date: String): WorkTarget {
    require(km.isBlank() || km.matches(Regex("[0-9]{1,12}"))) { "Enter whole kilometers (up to 12 digits)." }
    return WorkTarget(km.takeIf { it.isNotBlank() }?.toLong(), date.takeIf { it.isNotBlank() }).also { it.validate() }
}

@Composable
internal fun ProgrammedForm(busy: Boolean, existing: MaintenanceOccurrence?,
    save: (String, String, WorkTarget?, Boolean) -> Unit) {
    var action by rememberSaveable { mutableStateOf("") }
    var component by rememberSaveable { mutableStateOf("") }
    var km by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable { mutableStateOf("") }
    var unscheduled by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Text(if (existing == null) "New programmed job" else "Initial scheduling", style = MaterialTheme.typography.headlineSmall)
    if (existing == null) {
        MaintenanceField("Action", action, busy) { action = it }
        MaintenanceField("Component / job", component, busy) { component = it }
        MaintenanceChoice("Leave unscheduled intentionally", unscheduled, busy) { unscheduled = it }
    } else Text("${existing.rule.action} ${existing.rule.component}\nThis adds the first target; no performed work is recorded.")
    if (!unscheduled) {
        MaintenanceField("Absolute km target (optional)", km, busy) { km = it }
        MaintenanceField("Due date YYYY-MM-DD (optional)", date, busy) { date = it }
        Text("Enter a date, kilometers, or both. Either target makes the job due.")
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    Button(enabled = !busy, onClick = {
        try {
            require(existing != null || (action.isNotBlank() && component.isNotBlank())) { "Enter the action and component." }
            save(action, component, if (unscheduled) null else target(km, date), unscheduled)
        } catch (e: IllegalArgumentException) { error = e.message }
    }) { Text(if (existing == null) "Create programmed job" else "Save initial schedule") }
}

@Composable
internal fun OutcomeForm(rows: List<MaintenanceOccurrence>, model: MaintenanceView, busy: Boolean,
    postponePack: Boolean, candidates: Map<String, List<MaintenanceHistory>>, openHistory: () -> Unit,
    save: (List<MaintenanceOccurrence>, PerformedDetails?, WorkTarget?, String, Boolean, List<String>, Boolean,
        Map<String, MaintenanceHistory>) -> Unit) {
    var priorIds by rememberSaveable {
        val defaults = rows.map { row -> candidates[row.id]?.firstOrNull()?.id.orEmpty() }
        mutableStateOf(ArrayList(if (!postponePack && defaults.all { it.isNotEmpty() }) defaults else rows.map { "" }))
    }
    var postponeRemaining by rememberSaveable { mutableStateOf(false) }
    var confirmCovered by rememberSaveable { mutableStateOf(false) }
    var performed by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var date by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var km by rememberSaveable { mutableStateOf("") }
    var work by rememberSaveable { mutableStateOf("") }
    var evidence by rememberSaveable { mutableStateOf("") }
    var cost by rememberSaveable { mutableStateOf("") }
    var location by rememberSaveable { mutableStateOf("") }
    var replacements by rememberSaveable { mutableStateOf("") }
    var targetKm by rememberSaveable { mutableStateOf("") }
    var targetDate by rememberSaveable { mutableStateOf("") }
    var reason by rememberSaveable { mutableStateOf("") }
    var dropped by rememberSaveable { mutableStateOf(false) }
    var anchors by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var error by remember { mutableStateOf<String?>(null) }
    val prior = rows.mapIndexedNotNull { index, row ->
        candidates[row.id]?.find { it.id == priorIds[index] }?.let { row.id to it }
    }.toMap()
    val priorChanged = priorIds.count { it.isNotEmpty() } != prior.size
    val done = rows.filter { !postponePack && it.id in performed && it.id !in prior }
    val remaining = rows.filter { it !in done && it.id !in prior }
    val postpone = postponePack || postponeRemaining && remaining.isNotEmpty()
    val allPreviouslyCovered = prior.size == rows.size
    val anchorRules = model.rules.filter { rule -> rule.pending.any { it.occurrence in done && it.occurrence.rule == rule.item.effective } }
    val uncertainNewAnchors = anchorRules.filter { rule ->
        rule.item.baseline.id in anchors && rule.latestAnchor?.let { previous ->
            runCatching { LocalDate.parse(date) }.isSuccess && serviceOrderNeedsConfirmation(previous.performedDate, date)
        } == true
    }
    val uncertainPriorServices = model.pending.filter { pending ->
        val service = prior[pending.occurrence.id]
        val previous = model.rules.find { it.item.baseline.id == pending.groupId }?.latestAnchor
        pending.priorServiceUpdatesAnchor && service != null && previous != null && previous.id != service.id &&
            serviceOrderNeedsConfirmation(previous.performedDate, service.performedDate)
    }
    val needsReconciliation = uncertainNewAnchors.isNotEmpty() || uncertainPriorServices.isNotEmpty()
    var reconciled by rememberSaveable(uncertainNewAnchors.map { it.latestAnchor?.id }, date,
        uncertainPriorServices.map { prior[it.occurrence.id]?.id }) { mutableStateOf(false) }
    Text(if (postponePack) "Postpone pack" else "Review pack outcome", style = MaterialTheme.typography.headlineSmall)
    Text(model.pending.first { it.occurrence.id == rows.first().id }.pack.title, style = MaterialTheme.typography.titleMedium)
    rows.forEachIndexed { index, row ->
        val description = "${row.rule.action} ${row.rule.component} (${row.originalKm?.let { "$it km" } ?: row.originalDate ?: "unscheduled"})"
        val linked = prior[row.id]
        if (postponePack || linked != null) Text(description)
        else MaintenanceChoice("Performed: $description", row.id in performed, busy) { checked ->
            performed = ArrayList(if (checked) performed + row.id else performed - row.id)
        }
        if (!postponePack) candidates[row.id].orEmpty().forEach { history ->
            val selected = linked?.id == history.id
            TextButton(enabled = !busy, onClick = {
                confirmCovered = false
                priorIds = ArrayList(priorIds).apply { set(index, if (selected) "" else history.id) }
                if (!selected) performed = ArrayList(performed - row.id)
            }) {
                Text("${if (selected) "Selected prior service" else "Use prior service"} · ${history.performedDate ?: "Date unknown"} · ${history.odometerKm ?: "unknown"} km · ${history.performedWork}")
            }
        }
    }
    if (prior.isNotEmpty()) TextButton(enabled = !busy, onClick = openHistory) { Text("Open maintenance history") }
    if (done.isNotEmpty()) {
        Text("Performed work — ${done.size} selected targets")
        Text("Multiple selected targets for the same action and source snapshot record one physical action. Notes, evidence and optional cost below apply to each performed action.")
        MaintenanceField("Performed date YYYY-MM-DD", date, busy) { date = it }
        MaintenanceField("Performed owner odometer km (optional)", km, busy) { km = it }
        MaintenanceField("Performed work / notes", work, busy) { work = it }
        MaintenanceField("Confirmed action evidence", evidence, busy) { evidence = it }
        MaintenanceField("Cost BRL per physical action (optional)", cost, busy) { cost = it }
        MaintenanceField("Location (optional)", location, busy) { location = it }
        MaintenanceField("Replacements (optional)", replacements, busy) { replacements = it }
        anchorRules.forEach { rule ->
            val id = rule.item.baseline.id
            MaintenanceChoice("Use ${rule.item.effective.component} completion as next interval/calendar anchor", id in anchors, busy) {
                anchors = ArrayList(if (it) anchors + id else anchors - id)
            }
        }
    }
    if (needsReconciliation) {
        MaintenanceChoice("I confirm the selected service happened after the previous service", reconciled, busy) { reconciled = it }
    }
    if (!postponePack && remaining.isNotEmpty()) MaintenanceChoice("Postpone remaining items", postponeRemaining, busy) { postponeRemaining = it }
    if (postpone) {
        Text(if (done.isEmpty() && prior.isEmpty()) "Full postponement — no performed history" else "Partial completion — ${remaining.size} linked outstanding targets")
        MaintenanceField("New absolute km target (optional)", targetKm, busy) { targetKm = it }
        MaintenanceField("New due date YYYY-MM-DD (optional)", targetDate, busy) { targetDate = it }
        TextButton(enabled = !busy, onClick = { targetDate = LocalDate.now().plusDays(1).toString() }) { Text("Use tomorrow (editable)") }
        model.currentKm?.takeIf { it <= 999_999_999_899L }?.let { current ->
            TextButton(enabled = !busy, onClick = { targetKm = (current + 100).toString() }) { Text("Use owner reading + 100 km (editable)") }
        }
        Text("Convenience values are not maintenance recommendations. New targets must advance previous targets and known current evidence.")
        MaintenanceField("Postponement reason", reason, busy) { reason = it }
        MaintenanceChoice("I confirm any dropped date/km threshold; only the remaining dimension will trigger this work", dropped, busy) { dropped = it }
    }
    if (allPreviouslyCovered && confirmCovered) Text("Confirm the selected prior service records above to close this pack.")
    if (priorChanged) Text("Prior service eligibility changed. Return to pending work and review the pack again.")
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    val summary = listOfNotNull(
        "${done.size} newly performed".takeIf { done.isNotEmpty() },
        "${prior.size} covered by prior service".takeIf { prior.isNotEmpty() },
        remaining.takeIf { it.isNotEmpty() }?.let {
            when {
                postpone -> "${it.size} postponed"
                it.size == 1 -> "1 keeps its target"
                else -> "${it.size} keep their targets"
            }
        }
    ).joinToString(" · ")
    Text(summary, style = MaterialTheme.typography.titleSmall)
    Button(enabled = !busy && !priorChanged && (!needsReconciliation || reconciled) &&
        (done.isNotEmpty() || prior.isNotEmpty() || postpone), modifier = Modifier.testTag("save-outcome"), onClick = {
        if (allPreviouslyCovered && !confirmCovered) { confirmCovered = true; return@Button }
        try {
            require(done.isEmpty() || (work.isNotBlank() && evidence.isNotBlank())) { "Describe the performed work and confirmed action evidence." }
            require(done.isEmpty() || km.isBlank() || km.matches(Regex("[0-9]{1,12}"))) { "Enter whole owner kilometers." }
            val details = if (done.isEmpty()) null else PerformedDetails(date, ZoneId.systemDefault().id,
                km.takeIf { it.isNotBlank() }?.toLong(), work, evidence, costBrl = cost.takeIf { it.isNotBlank() }?.let {
                    org.wastingnotime.motolog.domain.model.DecimalValues.normalize(it, 2, false) },
                location = location.takeIf { it.isNotBlank() }, replacements = replacements.takeIf { it.isNotBlank() })
            save(done, details, if (postpone) target(targetKm, targetDate) else null,
                if (postpone) reason else "", postpone && dropped, anchors, reconciled, prior)
        } catch (e: IllegalArgumentException) { error = e.message }
    }) { Text(when {
        allPreviouslyCovered && confirmCovered -> "Confirm prior service links"
        allPreviouslyCovered -> "Mark pack already done"
        postponePack -> "Save full postponement"
        else -> "Save pack outcome"
    }) }
}

@Composable
internal fun CorrectiveForm(busy: Boolean, saveError: String?, save: (PerformedDetails) -> Unit) {
    var date by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var zone by rememberSaveable { mutableStateOf(ZoneId.systemDefault().id) }
    var issue by rememberSaveable { mutableStateOf("") }
    var work by rememberSaveable { mutableStateOf("") }
    var km by rememberSaveable { mutableStateOf("") }
    var cost by rememberSaveable { mutableStateOf("") }
    var location by rememberSaveable { mutableStateOf("") }
    var replacements by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    Text("Record corrective service", style = MaterialTheme.typography.headlineSmall)
    Text("Record work actually performed. Pending checklist work stays open. Blank optional fields remain unknown; enter 0 for a known zero cost.")
    MaintenanceField("Service date YYYY-MM-DD", date, busy) { date = it }
    MaintenanceField("Service time zone", zone, busy) { zone = it }
    MaintenanceField("Issue / description", issue, busy) { issue = it }
    MaintenanceField("Work performed", work, busy) { work = it }
    MaintenanceField("Motorcycle owner odometer km (optional)", km, busy) { km = it }
    MaintenanceField("Service cost BRL (optional)", cost, busy) { cost = it }
    MaintenanceField("Service location (optional)", location, busy) { location = it }
    MaintenanceField("Service replacements (optional)", replacements, busy) { replacements = it }
    (error ?: saveError)?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("maintenance-error")) }
    Button(enabled = !busy, onClick = {
        try {
            error = null
            require(km.isBlank() || km.matches(Regex("[0-9]{1,12}"))) { "Enter nonnegative whole owner kilometers (up to 12 digits), or leave unknown." }
            save(PerformedDetails(date, zone, km.takeIf { it.isNotBlank() }?.toLong(), work, "",
                issue, cost.takeIf { it.isNotBlank() }, location.takeIf { it.isNotBlank() }, replacements.takeIf { it.isNotBlank() }))
        } catch (e: IllegalArgumentException) { error = e.message }
    }) { Text("Save corrective service") }
}
