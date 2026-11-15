package org.wastingnotime.motolog.feature.dashboard

import org.wastingnotime.motolog.data.repository.MaintenanceView
import org.wastingnotime.motolog.domain.maintenance.DueResult
import org.wastingnotime.motolog.domain.maintenance.DueStatus

internal enum class MaintenanceIndicator(val label: String) {
    DUE("Work due"), REVIEW("Needs review"), CURRENT("Nothing due")
}

internal fun maintenanceIndicator(view: MaintenanceView?): MaintenanceIndicator =
    maintenanceIndicator(
        view?.let { it.rules.map { rule -> rule.evaluation } + it.pending.map { work -> work.effective } }.orEmpty(),
        needsReview = view == null || view.rules.isEmpty() || view.coverage.isNotBlank() ||
            view.pending.any { it.priorAnchorNeedsReconciliation || it.originally.status == DueStatus.DUE }
    )

/** Known due work takes precedence; incomplete evidence can never establish green. */
internal fun maintenanceIndicator(results: List<DueResult>, needsReview: Boolean): MaintenanceIndicator = when {
    results.any { it.status == DueStatus.DUE } -> MaintenanceIndicator.DUE
    needsReview || results.isEmpty() || results.any { it.status != DueStatus.NOT_DUE || it.manualReview } -> MaintenanceIndicator.REVIEW
    else -> MaintenanceIndicator.CURRENT
}
