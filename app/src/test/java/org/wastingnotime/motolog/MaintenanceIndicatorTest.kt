package org.wastingnotime.motolog

import org.junit.Assert.assertEquals
import org.junit.Test
import org.wastingnotime.motolog.domain.maintenance.*
import org.wastingnotime.motolog.feature.dashboard.*

class MaintenanceIndicatorTest {
    private fun result(status: DueStatus, manual: Boolean = false) =
        DueResult(status, BranchStatus.BELOW, BranchStatus.NOT_APPLICABLE, manual)

    @Test fun dueWinsOverIncompleteCoverage() {
        assertEquals(MaintenanceIndicator.DUE, maintenanceIndicator(listOf(result(DueStatus.DUE), result(DueStatus.UNKNOWN)), true))
    }

    @Test fun incompleteEvidenceNeverShowsGreen() {
        assertEquals(MaintenanceIndicator.REVIEW, maintenanceIndicator(null))
        assertEquals(MaintenanceIndicator.REVIEW, maintenanceIndicator(emptyList(), false))
        assertEquals(MaintenanceIndicator.REVIEW, maintenanceIndicator(listOf(result(DueStatus.NOT_DUE)), true))
        for (status in listOf(DueStatus.UNKNOWN, DueStatus.MANUAL_REVIEW, DueStatus.UNSCHEDULED)) {
            assertEquals(MaintenanceIndicator.REVIEW, maintenanceIndicator(listOf(result(status)), false))
        }
        assertEquals(MaintenanceIndicator.REVIEW, maintenanceIndicator(listOf(result(DueStatus.NOT_DUE, true)), false))
    }

    @Test fun greenRequiresKnownNotDueAndCompleteCoverage() {
        assertEquals(MaintenanceIndicator.CURRENT, maintenanceIndicator(listOf(result(DueStatus.NOT_DUE)), false))
    }
}
