package org.wastingnotime.motolog.data.local

import androidx.room.*

@Dao
internal interface StoreDao {
    @Insert fun insert(row: Bike)
    @Query("SELECT * FROM Bike ORDER BY id") fun bikeRows(): List<Bike>
    @Query("UPDATE Bike SET manufactureYear = :year, manualConfirmed = 1 WHERE id = :id AND manualConfirmed = 0")
    fun confirmManual(id: String, year: Int): Int
    @Insert fun insert(row: Baseline)
    @Query("SELECT * FROM Baseline ORDER BY id") fun baselineRows(): List<Baseline>
    @Insert fun insert(row: OwnerOverride)
    @Query("SELECT * FROM OwnerOverride ORDER BY id") fun ownerOverrideRows(): List<OwnerOverride>
    @Insert fun insert(row: OdometerReading)
    @Query("SELECT * FROM OdometerReading ORDER BY id") fun odometerReadingRows(): List<OdometerReading>
    @Insert fun insert(row: MaintenanceOccurrence)
    @Query("SELECT * FROM MaintenanceOccurrence ORDER BY id") fun maintenanceOccurrenceRows(): List<MaintenanceOccurrence>
    @Insert fun insert(row: MaintenanceHistory)
    @Query("SELECT * FROM MaintenanceHistory ORDER BY id") fun maintenanceHistoryRows(): List<MaintenanceHistory>
    @Insert fun insert(row: HistoryAnnotation)
    @Query("SELECT * FROM HistoryAnnotation ORDER BY id") fun historyAnnotationRows(): List<HistoryAnnotation>
    @Insert fun insert(row: FuelEvent)
    @Query("SELECT * FROM FuelEvent ORDER BY id") fun fuelEventRows(): List<FuelEvent>
    @Insert fun insert(row: RideSession)
    @Query("SELECT * FROM RideSession ORDER BY id") fun rideSessionRows(): List<RideSession>
    @Insert fun insert(row: RideSample)
    @Query("SELECT * FROM RideSample ORDER BY id") fun rideSampleRows(): List<RideSample>
    @Insert fun insert(row: RideGap)
    @Query("SELECT * FROM RideGap ORDER BY id") fun rideGapRows(): List<RideGap>
    @Insert fun insert(row: ImportRow)
    @Query("SELECT * FROM ImportRow ORDER BY id") fun importRowRows(): List<ImportRow>
    @Insert fun insert(row: AppliedOperation)
    @Query("SELECT * FROM AppliedOperation ORDER BY id") fun appliedOperationRows(): List<AppliedOperation>
    @Query("SELECT * FROM AppliedOperation WHERE id = :id") fun operation(id: String): AppliedOperation?
    @Query("SELECT * FROM MaintenanceOccurrence WHERE id = :id") fun occurrence(id: String): MaintenanceOccurrence?
    @Query("SELECT * FROM RideSession WHERE id = :id") fun ride(id: String): RideSession?
    @Insert fun insert(row: OccurrenceRevision)
    @Query("SELECT * FROM OccurrenceRevision ORDER BY occurrenceId, revision") fun occurrenceRevisions(): List<OccurrenceRevision>
    @Query("SELECT * FROM OdometerReading WHERE id = :id") fun reading(id: String): OdometerReading?
    @Query("SELECT * FROM RideSample WHERE rideId = :rideId AND sequence < :sequence ORDER BY sequence DESC LIMIT 1")
    fun previousSample(rideId: String, sequence: Long): RideSample?
    @Query("SELECT * FROM RideSample WHERE rideId = :rideId AND sequence > :sequence ORDER BY sequence LIMIT 1")
    fun nextSample(rideId: String, sequence: Long): RideSample?
    @Query("SELECT EXISTS(SELECT 1 FROM RideSample WHERE rideId = :rideId AND observed_epochMillis > :end)")
    fun hasSampleAfter(rideId: String, end: Long): Boolean
    @Query("SELECT * FROM OdometerReading WHERE bikeId = :bikeId AND certainty = 'CONFIRMED' AND observed_epochMillis < :time ORDER BY observed_epochMillis DESC LIMIT 1")
    fun previousConfirmedReading(bikeId: String, time: Long): OdometerReading?
    @Query("SELECT * FROM OdometerReading WHERE bikeId = :bikeId AND certainty = 'CONFIRMED' AND observed_epochMillis > :time ORDER BY observed_epochMillis LIMIT 1")
    fun nextConfirmedReading(bikeId: String, time: Long): OdometerReading?
    @Query("SELECT * FROM OdometerReading WHERE bikeId = :bikeId AND certainty = 'CONFIRMED' AND observed_epochMillis = :time AND id != :id LIMIT 1")
    fun simultaneousConfirmedReading(bikeId: String, time: Long, id: String): OdometerReading?
    @Insert fun insert(row: PreventiveObligation)
    @Query("SELECT * FROM PreventiveObligation ORDER BY occurrenceId") fun obligations(): List<PreventiveObligation>
    @Insert fun insert(row: QualifyingAnchor)
    @Query("SELECT * FROM QualifyingAnchor ORDER BY id") fun anchors(): List<QualifyingAnchor>
    @Insert fun insert(row: ObligationSatisfaction)
    @Query("SELECT * FROM ObligationSatisfaction ORDER BY occurrenceId") fun satisfactions(): List<ObligationSatisfaction>
    @Update fun update(row: MaintenanceOccurrence): Int
    @Update fun update(row: RideSession): Int
    @Query("SELECT * FROM RideSession WHERE activeSlot = 1 LIMIT 1") fun activeRide(): RideSession?
    @Query("SELECT * FROM RideSample WHERE id = :id") fun sample(id: String): RideSample?
    @Query("SELECT * FROM RideSample WHERE rideId = :rideId ORDER BY sequence DESC LIMIT 1")
    fun lastSample(rideId: String): RideSample?
    @Query("SELECT * FROM RideSample WHERE rideId = :rideId ORDER BY observed_epochMillis DESC LIMIT 1")
    fun latestObservedSample(rideId: String): RideSample?
    @Query("SELECT * FROM RecordingCursor WHERE rideId = :rideId") fun cursor(rideId: String): RecordingCursor?
    @Upsert fun checkpoint(row: RecordingCursor)
    @Insert fun insert(row: QualityFix)
    @Query("SELECT * FROM RideDay WHERE bikeId = :bikeId AND date = :date") fun days(bikeId: String, date: String): List<RideDay>
    @Query("SELECT * FROM RideDay WHERE bikeId = :bikeId AND date = :date AND zone = :zone")
    fun day(bikeId: String, date: String, zone: String): RideDay?
    @Upsert fun project(row: RideDay)
    @Query("SELECT * FROM RideSession WHERE bikeId = :bikeId ORDER BY recordedAt DESC LIMIT 20")
    fun recentRides(bikeId: String): List<RideSession>
    @Query("SELECT * FROM RideGap WHERE rideId = :rideId ORDER BY started_epochMillis DESC LIMIT 20")
    fun recentGaps(rideId: String): List<RideGap>

    @Query("SELECT * FROM FuelEvent WHERE bikeId = :bike ORDER BY observed_epochMillis DESC, id DESC")
    fun fuelForBike(bike: String): List<FuelEvent>
    @Query("SELECT * FROM OdometerReading WHERE bikeId = :bike ORDER BY observed_epochMillis DESC, id DESC")
    fun readingsForBike(bike: String): List<OdometerReading>
    @Query("SELECT * FROM RideSession WHERE bikeId = :bike ORDER BY recordedAt DESC, id DESC LIMIT 20 OFFSET :offset")
    fun ridePage(bike: String, offset: Int): List<RideSession>
    @Query("SELECT * FROM RideTotal WHERE rideId = :ride") fun total(ride: String): RideTotal?
    @Upsert fun project(row: RideTotal)
    @Query("SELECT * FROM RideSample WHERE rideId = :ride AND sequence > :after AND speedEvent = 1 ORDER BY sequence LIMIT 20")
    fun speedEvents(ride: String, after: Long): List<RideSample>
    @Query("SELECT COUNT(*) FROM RideGap WHERE rideId = :ride") fun gapCount(ride: String): Long
    @Query("SELECT COUNT(*) FROM QualityFix WHERE rideId = :ride AND rejection IS NOT NULL") fun rejectedCount(ride: String): Long
    @Query("SELECT * FROM RideGap WHERE rideId = :ride ORDER BY started_epochMillis, id LIMIT 20 OFFSET :offset")
    fun gapPage(ride: String, offset: Int): List<RideGap>
    @Query("SELECT * FROM AutomaticState WHERE slot = 1") fun automatic(): AutomaticState?
    @Upsert fun checkpoint(row: AutomaticState)
    @Query("DELETE FROM AutomaticState") fun disarm()
    @Query("SELECT * FROM RideDay WHERE bikeId = :bike AND date IN (SELECT DISTINCT date FROM RideDay WHERE bikeId = :bike ORDER BY date DESC LIMIT 20 OFFSET :offset) ORDER BY date DESC, zone")
    fun dailyHistory(bike: String, offset: Int): List<RideDay>
    @Query("SELECT * FROM RideSample WHERE bikeId = :bike AND observed_epochMillis >= :lower AND observed_epochMillis < :upper AND strftime('%Y-%m-%d', observed_epochMillis / 1000 + observed_offsetSeconds, 'unixepoch') = :date AND speedEvent = 1 ORDER BY observed_epochMillis, id LIMIT 20 OFFSET :offset")
    fun dailyEvents(bike: String, date: String, lower: Long, upper: Long, offset: Int): List<RideSample>
    @Query("SELECT * FROM RideGap WHERE bikeId = :bike AND started_epochMillis >= :lower AND started_epochMillis < :upper AND strftime('%Y-%m-%d', started_epochMillis / 1000 + started_offsetSeconds, 'unixepoch') = :date ORDER BY started_epochMillis, id LIMIT 20 OFFSET :offset")
    fun dailyGaps(bike: String, date: String, lower: Long, upper: Long, offset: Int): List<RideGap>
}
