package org.wastingnotime.motolog.data.repository

import org.wastingnotime.motolog.data.local.*
import org.wastingnotime.motolog.domain.maintenance.*
import org.wastingnotime.motolog.domain.model.*
import java.time.LocalDate

/** Synchronous internal commands; call off the main thread. Selection and admission serialize in Room. */
class MaintenanceRepository(private val db: MotoLogDatabase) {
    private val store = LocalStore(db)
    private val registration = RegistrationRepository(db)

    fun recordCorrective(operationId: String, bikeId: String, details: PerformedDetails, today: LocalDate, now: Long): Boolean =
        MaintenanceCommands(db).corrective(operationId, bikeId, details, today, now)

    fun createProgrammedJob(operationId: String, bikeId: String, action: String, component: String,
        target: WorkTarget?, explicitlyUnscheduled: Boolean, now: Long): Boolean =
        MaintenanceCommands(db).createJob(operationId, bikeId, action, component, target, explicitlyUnscheduled, now)

    fun scheduleProgrammedJob(operationId: String, selected: ObligationSelection, target: WorkTarget, now: Long): Boolean =
        MaintenanceCommands(db).scheduleJob(operationId, selected, target, now)

    fun applyOutcome(operationId: String, outcome: ChecklistOutcome, readingId: String?, today: LocalDate, now: Long): Boolean =
        MaintenanceCommands(db).outcome(operationId, outcome, readingId, today, now)

    fun completedHistory(bikeId: String): List<MaintenanceHistory> = store.snapshot(includeRideEvidence = false).histories
        .filter { it.bikeId == bikeId }
        .sortedWith(compareByDescending<MaintenanceHistory> { it.performedDate }.thenBy { it.id })

    fun historyPacks(bikeId: String): List<CompletedMaintenancePack> {
        val snapshot = store.snapshot(includeRideEvidence = false)
        val rows = snapshot.occurrences.filter { it.bikeId == bikeId }.associateBy { it.id }
        val links = snapshot.satisfactions.groupBy { it.historyId }
        val items = snapshot.histories.filter { it.bikeId == bikeId }.flatMap { history ->
            val satisfied = links[history.id].orEmpty()
            val linkedItems = satisfied.map { link ->
                val row = rows.getValue(link.occurrenceId)
                CompletedMaintenanceItem(history, link.originalKm, link.originalDate,
                    packTarget(root(snapshot, row), link.effectiveKm, link.effectiveDate), row.changeReason == PRIOR_SERVICE_COMPLETION, occurrenceId = row.id)
            }
            val source = rows[history.occurrenceId]?.takeIf { it.state == OccurrenceState.COMPLETED }
            if (linkedItems.isEmpty() || source != null && satisfied.none { it.occurrenceId == source.id }) {
                linkedItems + CompletedMaintenanceItem(history, history.originalKm, history.originalDate,
                    source?.let { packTarget(root(snapshot, it), history.effectiveKm, history.effectiveDate) }, occurrenceId = source?.id)
            } else linkedItems
        }
        return items.groupBy { it.target ?: it.history.id }.values.map { group ->
            CompletedMaintenancePack(group.first().target,
                group.sortedWith(compareByDescending<CompletedMaintenanceItem> { it.history.performedDate }.thenBy { it.history.id }))
        }.sortedByDescending { it.items.first().history.performedDate }
    }

    fun priorServices(bikeId: String, today: LocalDate): Map<String, List<MaintenanceHistory>> {
        val snapshot = store.snapshot(includeRideEvidence = false)
        val histories = snapshot.histories.filter {
            it.bikeId == bikeId && it.certainty == Certainty.CONFIRMED
        }.groupBy { it.kind to it.rule }
        return outstanding(snapshot, bikeId)
            .mapNotNull { row ->
                val matches = histories[row.kind to row.rule].orEmpty().filter { history -> runCatching {
                    validatePriorService(snapshot, row, history, today)
                    calendarBaseline(snapshot, row)?.let { baseline ->
                        val current = snapshot.anchors.filter { it.baselineId == baseline }.maxByOrNull { it.revision }
                        if (current?.historyId != history.id)
                            validateAnchorChoice(snapshot, baseline, history, current?.revision ?: 0, true)
                    }
                }.isSuccess }.sortedWith(compareByDescending<MaintenanceHistory> { it.performedDate }.thenBy { it.id })
                if (matches.isEmpty()) null else row.id to matches
            }.toMap()
    }

    internal fun calendarBaseline(snapshot: WriteBatch, row: MaintenanceOccurrence): String? =
        obligation(snapshot, row)?.takeIf { it.branch == CALENDAR }?.baselineId

    internal fun validatePriorService(snapshot: WriteBatch, row: MaintenanceOccurrence,
        history: MaintenanceHistory, today: LocalDate) {
        validateHistory(history, row.bikeId, row.rule)
        require(history.kind == row.kind) { "Choose prior service of the same maintenance kind." }
        val date = history.performedDate
        require(date == null || LocalDate.parse(date) <= today) { "Prior service cannot be dated in the future." }
        val sourceLinks = snapshot.satisfactions.filter { it.historyId == history.id }
        val rows = snapshot.occurrences.associateBy { it.id }
        val sourceTargets = sourceLinks.mapNotNull { link ->
            val source = rows.getValue(link.occurrenceId)
            source.takeIf { it.state == OccurrenceState.COMPLETED && it.changeReason != PRIOR_SERVICE_COMPLETION }
                ?.let { packTarget(root(snapshot, it), link.effectiveKm, link.effectiveDate) }
        } + listOfNotNull(rows[history.occurrenceId]?.takeIf { source ->
            source.state == OccurrenceState.COMPLETED && sourceLinks.none { it.occurrenceId == source.id }
        }?.let { packTarget(root(snapshot, it), history.effectiveKm, history.effectiveDate) })
        require(sourceTargets.any { it != packTarget(snapshot, row) }) { "Choose service from another pack." }
        val link = obligation(snapshot, row)
        val originDate = (link?.anchorDateId ?: link?.anchorKmId)?.let { id ->
            snapshot.histories.single { it.id == id }.performedDate
        }
        val wasInitiallyUnscheduled = row.kind == MaintenanceKind.PROGRAMMED && row.originalKm == null && row.originalDate == null
        val targetKm = if (wasInitiallyUnscheduled) row.effectiveKm else row.originalKm
        val targetDate = if (wasInitiallyUnscheduled) row.effectiveDate else row.originalDate
        val reachesKm = targetKm?.let { history.odometerKm != null && history.odometerKm >= it } ?: false
        val reachesDate = targetDate?.let { date != null && date >= it } ?: false
        when (link?.branch) {
            MILEAGE -> require(reachesKm) { "A future mileage mark cannot be satisfied early" }
            CALENDAR -> {
                require(originDate != null && date != null && date >= originDate) { "Service must follow the calendar anchor." }
                if (!reachesDate) require(DueEvaluation.support(row.rule) == RuleSupport.OIL &&
                    date > originDate && sourceLinks.any { satisfied ->
                        val mileage = rows.getValue(satisfied.occurrenceId)
                        val milestone = obligation(snapshot, mileage)
                        milestone?.baselineId == link.baselineId && milestone.branch == MILEAGE &&
                            satisfied.originalKm?.let { history.odometerKm != null && history.odometerKm >= it } == true
                    }) { "An early calendar completion needs an oil change that satisfied a reached mileage target after the anchor." }
            }
            else -> require((originDate == null || date != null && date >= originDate) && (reachesKm || reachesDate)) {
                "Prior service must qualify for the original target and follow its anchor."
            }
        }
        calendarBaseline(snapshot, row)?.let { baseline ->
            val item = registration.items(snapshot).single { it.baseline.id == baseline }
            validateHistory(history, item.baseline.bikeId, item.effective)
        }
    }

    fun ownerReading(id: String?): OdometerReading? = id?.let { db.dao().reading(it) }

    fun operationApplied(operationId: String): Boolean = db.dao().operation(operationId) != null

    /** Only explicitly qualified history is used; import receipt order is never service order. */
    fun qualifyAnchor(operationId: String, baselineId: String, historyId: String,
        expectedRevision: Int, orderReconciled: Boolean, now: Long): Boolean = db.runInTransaction<Boolean> {
        val command = WriteBatch(anchors = listOf(QualifyingAnchor("anchor:$operationId", baselineId,
            historyId, expectedRevision + 1, orderReconciled)))
        if (db.dao().operation(operationId) != null) return@runInTransaction store.write(operationId, command, now)
        val snapshot = store.snapshot(includeRideEvidence = false)
        val item = registration.items(snapshot).single { it.baseline.id == baselineId }
        val history = snapshot.histories.single { it.id == historyId }
        validateHistory(history, item.baseline.bikeId, item.effective)
        validateAnchorChoice(snapshot, baselineId, history, expectedRevision, orderReconciled)
        store.write(operationId, command, now)
    }

    /** Idempotent cycle selection. Uses a specifically confirmed owner reading, never GPS or a fabricated zero. */
    fun refresh(bikeId: String, readingId: String?, today: LocalDate, now: Long): MaintenanceView = db.runInTransaction<MaintenanceView> {
        val snapshot = store.snapshot(includeRideEvidence = false)
        val bike = snapshot.bikes.single { it.id == bikeId }
        val km = reading(snapshot, bikeId, readingId)?.takeIf { snapshot.readings.single { it.id == readingId }.observed!!.epochMillis <= now }
        val items = registration.items(snapshot).filter { it.baseline.bikeId == bikeId }
        // Validate all fixed grids before any materialization or write. A rejected refresh is safe to repeat after restart.
        val selectedMarks = items.associate { item ->
            val support = DueEvaluation.support(item.effective)
            val step = when (support) { RuleSupport.OIL -> 5_000L; RuleSupport.OIL_FILTER -> 10_000L; else -> null }
            val retained = snapshot.obligations.filter { it.baselineId == item.baseline.id && it.branch == MILEAGE }
                .mapNotNull { link -> snapshot.occurrences.single { it.id == link.occurrenceId }.originalKm }
            item.baseline.id to if (step != null && (item.effective.sourceKind != SourceKind.MANUAL || bike.manualConfirmed))
                DueEvaluation.selectMarks(km, step, retained) else emptyList()
        }
        items.forEach { item ->
            if (item.effective.sourceKind == SourceKind.MANUAL && !bike.manualConfirmed) return@forEach
            val rule = item.effective
            val support = DueEvaluation.support(rule)
            val prior = snapshot.obligations.filter { it.baselineId == item.baseline.id }
            val currentAnchor = anchor(snapshot, item)
            fun add(key: String, branch: String, targets: DueTargets, kmAnchor: String? = null, dateAnchor: String? = null) {
                if (prior.any { it.cycleKey == key }) return
                val id = "due:${item.baseline.id.length}:${item.baseline.id}:$key"
                store.write("select:$id", WriteBatch(occurrences = listOf(MaintenanceOccurrence(id,
                    bikeId, null, rule, targets.km, targets.date?.toString(), targets.km, targets.date?.toString(),
                    kind = MaintenanceKind.PREVENTIVE)), obligations = listOf(PreventiveObligation(id,
                    item.baseline.id, key, branch, kmAnchor, dateAnchor))), now)
            }
            when (support) {
                RuleSupport.OIL, RuleSupport.OIL_FILTER -> {
                    selectedMarks.getValue(item.baseline.id).forEach { mark ->
                        add("mileage:$mark", MILEAGE, DueTargets(km = mark))
                    }
                    if (support == RuleSupport.OIL && currentAnchor?.performedDate != null) {
                        add("calendar:${currentAnchor.id}", CALENDAR,
                            DueTargets(date = LocalDate.parse(currentAnchor.performedDate).plusMonths(6)), dateAnchor = currentAnchor.id)
                    }
                }
                RuleSupport.INTERVAL, RuleSupport.CONDITIONAL_INTERVAL -> {
                    val targets = DueEvaluation.interval(rule, currentAnchor?.odometerKm,
                        currentAnchor?.performedDate?.let(LocalDate::parse))
                    if (targets.km != null || targets.date != null) {
                        add("interval:${item.revision}:${currentAnchor!!.id}", INTERVAL, targets,
                            currentAnchor.id.takeIf { targets.km != null }, currentAnchor.id.takeIf { targets.date != null })
                    }
                }
                RuleSupport.MANUAL_REVIEW -> Unit
            }
        }
        view(store.snapshot(includeRideEvidence = false), bikeId, km, today, readingFresh(snapshot, readingId, now))
    }

    /** Atomic reconciliation primitive for TASK-16. History must describe precisely one performed action.
     * New history and all selected satisfaction snapshots commit together, or none do.
     */
    fun reconcile(operationId: String, history: MaintenanceHistory, selected: List<ObligationSelection>, now: Long, anchorChoice: AnchorChoice? = null): Boolean =
        db.runInTransaction<Boolean> {
            require(selected.isNotEmpty() && selected.map { it.id }.distinct().size == selected.size)
            val snapshot = store.snapshot(includeRideEvidence = false)
            val rows = selected.map { selection -> snapshot.occurrences.single { it.id == selection.id } }
            val links = rows.map { row -> ObligationSatisfaction(row.id, history.id, row.originalKm,
                row.originalDate, row.effectiveKm, row.effectiveDate, selected.single { it.id == row.id }.revision) }
            val existingHistory = snapshot.histories.find { it.id == history.id }
            require(existingHistory == null || existingHistory == history) { "History identity conflict" }
            val batch = WriteBatch(histories = listOf(history), satisfactions = links,
                anchors = listOfNotNull(anchorChoice?.let { choice -> QualifyingAnchor("anchor:$operationId",
                    choice.baselineId, history.id, choice.expectedRevision + 1, choice.orderReconciled) }),
                occurrenceChanges = rows.map { row -> row.copy(state = OccurrenceState.COMPLETED,
                    revision = selected.single { it.id == row.id }.revision + 1, changeReason = "Explicit obligation reconciliation") })
            // Completed rows retain exactly the targets used by the original receipt.
            if (db.dao().operation(operationId) != null) {
                return@runInTransaction store.write(operationId, batch, now)
            }
            require(existingHistory == null) { "Use a new performed-action snapshot for reconciliation" }
            rows.zip(selected).forEach { (row, selection) ->
                require(row.revision == selection.revision && row.state != OccurrenceState.COMPLETED) { "Obligation changed; reload" }
                require(snapshot.occurrences.none { it.parentId == row.id }) { "Select the carried remainder, not its parent" }
                validateHistory(history, row.bikeId, row.rule)
            }
            validateSelectedAction(snapshot, history, rows, anchorChoice)
            anchorChoice?.let { choice ->
                val item = registration.items(snapshot).single { it.baseline.id == choice.baselineId }
                require(rows.all { obligation(snapshot, it)?.baselineId == choice.baselineId }) {
                    "Anchor choice must belong to the selected work group" }
                validateHistory(history, item.baseline.bikeId, item.effective)
                validateAnchorChoice(snapshot, choice.baselineId, history, choice.expectedRevision, choice.orderReconciled)
            }
            history.occurrenceId?.let { require(it in selected.map { s -> s.id }) }
            store.write(operationId, batch, now)
        }

    /** Read retained work without adopting any new marks, including after a review-required jump. */
    fun existing(bikeId: String, readingId: String?, today: LocalDate, now: Long = System.currentTimeMillis()): MaintenanceView = db.runInTransaction<MaintenanceView> {
        val snapshot = store.snapshot(includeRideEvidence = false)
        view(snapshot, bikeId, reading(snapshot, bikeId, readingId)?.takeIf { snapshot.readings.single { row -> row.id == readingId }.observed!!.epochMillis <= now }, today, readingFresh(snapshot, readingId, now))
    }

    fun view(snapshot: WriteBatch, bikeId: String, currentKm: Long?, today: LocalDate, mileageFresh: Boolean = true): MaintenanceView {
        val bike = snapshot.bikes.single { it.id == bikeId }
        val open = outstanding(snapshot, bikeId)
        val work = open.map { row ->
            val link = obligation(snapshot, row)
            val support = DueEvaluation.support(row.rule)
            val review = row.kind == MaintenanceKind.PREVENTIVE &&
                support in listOf(RuleSupport.CONDITIONAL_INTERVAL, RuleSupport.MANUAL_REVIEW)
            fun result(km: Long?, date: String?, original: Boolean): DueResult {
                val rescheduled = row.state == OccurrenceState.POSTPONED || row.parentId != null ||
                    row.originalKm != row.effectiveKm || row.originalDate != row.effectiveDate
                val expectsKm = if (row.kind != MaintenanceKind.PREVENTIVE || (!original && rescheduled)) km != null
                    else link?.branch == MILEAGE || (link?.branch == INTERVAL && row.rule.intervalKm != null)
                val expectsDate = if (row.kind != MaintenanceKind.PREVENTIVE || (!original && rescheduled)) date != null
                    else link?.branch == CALENDAR || (link?.branch == INTERVAL && row.rule.intervalMonths != null)
                return DueEvaluation.evaluate(DueTargets(km, date?.let(LocalDate::parse), expectsKm, expectsDate), currentKm, today, review, mileageFresh)
            }
            PendingWork(row, link?.baselineId ?: root(snapshot, row).id,
                result(row.originalKm, row.originalDate, true), result(row.effectiveKm, row.effectiveDate, false),
                link?.takeIf { it.branch != MILEAGE }?.let { obligation ->
                    val current = snapshot.anchors.filter { it.baselineId == obligation.baselineId }.maxByOrNull { it.revision }?.historyId
                    current != null && current !in listOfNotNull(obligation.anchorKmId, obligation.anchorDateId)
                } ?: false, priorServiceUpdatesAnchor = link?.branch == CALENDAR)
        }
        val rules = registration.items(snapshot).filter { it.baseline.bikeId == bikeId }.map { item ->
            val support = if (item.effective.sourceKind == SourceKind.MANUAL && !bike.manualConfirmed)
                RuleSupport.MANUAL_REVIEW else DueEvaluation.support(item.effective)
            val latest = snapshot.anchors.filter { it.baselineId == item.baseline.id }.maxByOrNull { it.revision }
            val latestService = latest?.let { selected -> snapshot.histories.single { it.id == selected.historyId } }
            val currentAnchor = latestService?.takeIf { it.rule == item.effective }
            val pending = work.filter { it.groupId == item.baseline.id }
            val mileageTargets = pending.filter { obligation(snapshot, it.occurrence)?.branch == MILEAGE }
                .mapNotNull { it.occurrence.effectiveKm }
            val retainedMarks = snapshot.obligations.filter { it.baselineId == item.baseline.id && it.branch == MILEAGE }
                .mapNotNull { link -> snapshot.occurrences.single { it.id == link.occurrenceId }.originalKm }
            fun fixedTarget(step: Long): Long = mileageTargets.minOrNull()
                ?: retainedMarks.maxOrNull()?.let { DueEvaluation.nextMark(it, step) }
                ?: DueEvaluation.firstMark(currentKm, step)
            val targets = when (support) {
                RuleSupport.OIL -> DueTargets(km = fixedTarget(5_000),
                    date = currentAnchor?.performedDate?.let { LocalDate.parse(it).plusMonths(6) }, expectsDate = true)
                RuleSupport.OIL_FILTER -> DueTargets(km = fixedTarget(10_000))
                RuleSupport.INTERVAL, RuleSupport.CONDITIONAL_INTERVAL -> DueEvaluation.interval(item.effective,
                    currentAnchor?.odometerKm, currentAnchor?.performedDate?.let(LocalDate::parse))
                RuleSupport.MANUAL_REVIEW -> DueTargets()
            }
            val review = support in listOf(RuleSupport.CONDITIONAL_INTERVAL, RuleSupport.MANUAL_REVIEW)
            val base = DueEvaluation.evaluate(targets, currentKm, today, review, mileageFresh)
            // Current recurrence uses one physical completion. Older adopted work is shown separately.
            RuleDue(item, support, base, currentAnchor?.id, pending,
                latest?.revision ?: 0, latestService)
        }
        return MaintenanceView(rules, work, FazerInventory.gaps, currentKm)
    }

    /** Oil's OR branches may share one physical action. A future fixed mileage mark never can. */
    internal fun validateSelectedAction(snapshot: WriteBatch, history: MaintenanceHistory,
        rows: List<MaintenanceOccurrence>, anchorChoice: AnchorChoice?) {
        rows.forEach { row ->
            val link = obligation(snapshot, row)
            if (link?.branch == MILEAGE) require(history.odometerKm != null && history.odometerKm >= requireNotNull(row.originalKm)) {
                "A future mileage mark cannot be satisfied early" }
            if (link?.branch == CALENDAR) {
                val date = requireNotNull(history.performedDate) { "Calendar satisfaction needs a performed date." }
                if (date < requireNotNull(row.originalDate)) {
                    val origin = snapshot.histories.single { it.id == link.anchorDateId }
                    require(DueEvaluation.support(row.rule) == RuleSupport.OIL &&
                        anchorChoice?.baselineId == link.baselineId && origin.performedDate != null && date >= origin.performedDate &&
                        rows.any { mileage ->
                            val other = obligation(snapshot, mileage)
                            other?.baselineId == link.baselineId && other.branch == MILEAGE &&
                                history.odometerKm != null && history.odometerKm >= requireNotNull(mileage.originalKm)
                        }) { "Early oil calendar satisfaction needs the corresponding reached mileage selection and an atomic calendar anchor choice after the prior service." }
                }
            }
        }
    }

    internal fun validateAnchorChoice(snapshot: WriteBatch, baselineId: String, history: MaintenanceHistory,
        expectedRevision: Int, orderReconciled: Boolean) {
        val historyId = history.id
        val previous = snapshot.anchors.filter { it.baselineId == baselineId }.maxByOrNull { it.revision }
        require((previous?.revision ?: 0) == expectedRevision) { "Anchor changed; reload" }
        if (previous != null) {
            require(previous.historyId != historyId) { "Already the current anchor" }
            val old = snapshot.histories.single { it.id == previous.historyId }
            val oldDate = old.performedDate
            val newDate = history.performedDate
            if (serviceOrderNeedsConfirmation(oldDate, newDate)) {
                require(orderReconciled) { "Service order is uncertain; explicit owner reconciliation required" }
            } else {
                require(requireNotNull(newDate) > requireNotNull(oldDate)) { "Backdated service cannot replace a later anchor" }
            }
        }
    }

    private fun readingFresh(snapshot: WriteBatch, id: String?, now: Long): Boolean =
        snapshot.readings.find { it.id == id }?.observed?.let {
            now - it.epochMillis in 0..org.wastingnotime.motolog.domain.fuel.FuelProjection.FRESH_MILLIS
        } ?: false

    private fun reading(snapshot: WriteBatch, bikeId: String, id: String?): Long? = id?.let {
        snapshot.readings.single { row -> row.id == it }.also { row ->
            require(row.bikeId == bikeId && row.certainty == Certainty.CONFIRMED && row.observed != null)
        }.kilometers
    }
    private fun anchor(snapshot: WriteBatch, item: ChecklistItem): MaintenanceHistory? = snapshot.anchors
        .filter { it.baselineId == item.baseline.id }.maxByOrNull { it.revision }?.let { selected ->
            snapshot.histories.single { it.id == selected.historyId }.takeIf { it.rule == item.effective }
        }
    internal fun validateHistory(history: MaintenanceHistory, bikeId: String, rule: RuleValues) {
        require(history.bikeId == bikeId && history.rule == rule) { "Performed action/component/source revision must match exactly" }
        require(history.certainty == Certainty.CONFIRMED && !history.anchorEvidence.isNullOrBlank()) {
            "Explicit confirmed qualifying action evidence required" }
    }
    internal fun outstanding(snapshot: WriteBatch, bikeId: String): List<MaintenanceOccurrence> {
        val parents = snapshot.occurrences.mapNotNull { it.parentId }.toSet()
        return snapshot.occurrences.filter {
            it.bikeId == bikeId && it.state != OccurrenceState.COMPLETED && it.id !in parents
        }
    }

    internal fun packTarget(snapshot: WriteBatch, row: MaintenanceOccurrence) =
        packTarget(root(snapshot, row), row.effectiveKm, row.effectiveDate)

    private fun root(snapshot: WriteBatch, row: MaintenanceOccurrence): MaintenanceOccurrence =
        row.parentId?.let { id -> root(snapshot, snapshot.occurrences.single { it.id == id }) } ?: row
    internal fun obligation(snapshot: WriteBatch, row: MaintenanceOccurrence): PreventiveObligation? =
        snapshot.obligations.find { it.occurrenceId == root(snapshot, row).id }

    companion object {
        const val MILEAGE = "mileage"
        const val CALENDAR = "calendar"
        const val INTERVAL = "interval"
    }
}

data class AnchorChoice(val baselineId: String, val expectedRevision: Int, val orderReconciled: Boolean = false)
data class ObligationSelection(val id: String, val revision: Int)
data class PendingWork(val occurrence: MaintenanceOccurrence, val groupId: String,
    val originally: DueResult, val effective: DueResult, val priorAnchorNeedsReconciliation: Boolean = false,
    val priorServiceUpdatesAnchor: Boolean = false) {
    val pack: MaintenancePackTarget
        get() = MaintenancePackTarget(occurrence.effectiveKm, occurrence.effectiveDate,
            groupId.takeIf { occurrence.kind == MaintenanceKind.PROGRAMMED })
}
data class RuleDue(val item: ChecklistItem, val support: RuleSupport, val evaluation: DueResult,
    val anchorHistoryId: String?, val pending: List<PendingWork>, val anchorRevision: Int = 0,
    val latestAnchor: MaintenanceHistory? = null)
data class MaintenanceView(val rules: List<RuleDue>, val pending: List<PendingWork>, val coverage: String, val currentKm: Long? = null)

data class MaintenancePackTarget(val km: Long?, val date: String?, val job: String?) {
    val title: String get() = listOfNotNull(km?.let { "$it km" }, date).joinToString(" / ").ifEmpty { "Unscheduled" }
}

internal fun packTarget(row: MaintenanceOccurrence, km: Long? = row.effectiveKm, date: String? = row.effectiveDate) =
    MaintenancePackTarget(km, date, row.id.takeIf { row.kind == MaintenanceKind.PROGRAMMED })

data class CompletedMaintenanceItem(val history: MaintenanceHistory, val originalKm: Long?,
    val originalDate: String?, val target: MaintenancePackTarget?, val priorService: Boolean = false,
    val occurrenceId: String? = null)

data class CompletedMaintenancePack(val target: MaintenancePackTarget?, val items: List<CompletedMaintenanceItem>)

internal fun serviceOrderNeedsConfirmation(previousDate: String?, serviceDate: String?): Boolean =
    previousDate == null || serviceDate == null || previousDate == serviceDate

internal const val PRIOR_SERVICE_COMPLETION = "Covered by prior service"
