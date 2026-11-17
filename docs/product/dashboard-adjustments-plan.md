# Local time, gauge age and daily ride presentation

Accepted for execution and implemented 2026-11-17. The owner confirmed that `5"`
means five minutes and observation means one daily tracking summary, including
after interruption. This document retains the design rationale and verification
scope; [dashboard behavior](dashboard.md), [ride recording](rides.md) and the
[decision log](decisions.md) describe the resulting behavior.

## 1. Store instants in UTC; display local time

Keep timestamp storage as UTC epoch milliseconds with recorded zone/offset
provenance. Format user-facing timestamps as local date/time without an explicit
UTC label, numeric offset or timezone suffix. Preserve the en-US display locale.

Viewing rule: use the device's current local timezone consistently for
timestamp presentation, including history, review and recorded-at receipt times.
For example, the synthetic instant `2026-11-17T15:00:00Z` displays as
`Nov 17, 2026 · 12:00 PM` on a device in America/Sao_Paulo.
Recorded zone/offset still governs historical day allocation. Viewing a timestamp
in another zone must not rebucket ride totals. Date-only service and target dates
remain local calendar dates; do not manufacture UTC instants for them.

Implementation surfaces:

- Centralize formatting in `feature/common/ObservationInput.kt`: the existing
  `observationText` uses the recorded zone and includes a timezone suffix.
- Replace raw `Instant` interpolation in fuel receipt history, registration
  reading/import review and the ride open-gap text. Shared formatter consumers
  include maintenance, fuel review and ride history/events/gaps.
- Continue freezing observed-now at review and preserve chronological validation,
  future-time rejection and explicit DST ambiguity handling for timestamp input.

No storage migration is expected for this presentation adjustment.

## 2. Always-visible gauge age

Remove the Measurement details / Hide measurement details control. Show a compact,
always-visible age status in the gauge area instead.

Age source: the latest confirmed owner odometer observation, which is the age
currently exposed by that toggle. Label its association clearly, for example
`Owner reading · synced`. This is a local freshness label; it does not imply
network synchronization or GPS freshness. Reading the screen or starting a ride
does not refresh the owner observation.

The owner confirmed that `5"` means five minutes. Use consecutive half-open
minute ranges, with the 15-minute row starting at 15 rather than 10 to resolve
the overlapping conditions in the original request.

| Elapsed age | Display |
| --- | --- |
| 0 to less than 5 minutes | `synced` |
| 5 to less than 10 minutes | `delay 5 min` |
| 10 to less than 15 minutes | `delay 10 min` |
| 15 to less than 30 minutes | `delay 15 min` |
| 30 to less than 60 minutes | `delay 30 min` |
| 60 minutes and above | `delay 1 h +` |

Compare elapsed milliseconds directly; do not round into the next bucket.
Refresh while the dashboard is visible using its existing polling, including
after resume, without requiring a new reading or a toggle action. Missing evidence
shows `Owner reading unavailable`; a negative age shows `Check observation time`.
Neither case may appear as synced.

These labels do not replace the existing 24-hour owner-reading validity rule.
Stale, future, missing and ambiguous evidence still prevents unsupported
kilometers-since-refuel results. Keep concise source/coverage cues and unavailable
reasons visible; full evidence remains available in parked fuel/owner-reading
and ride history screens without the dashboard details toggle.

Implementation surfaces: `feature/dashboard/MotoLogScreen.kt`, a deterministic
age-label helper, and existing `FuelProjection` age/validity results. No new
backend, freshness persistence or schema change is needed.

## 3. One ride observation for the local day

Confirmed meaning: one daily tracking summary. Every recording interval during
that local day contributes to the same summary. Stop pauses collection; the next
Start continues adding to that day's totals. Existing saved totals stay visible
after Stop, navigation and process restart. History also presents one entry per
local date, rather than exposing each Start/Stop interval as another tracking.
A summary is a calendar-day view, not a rolling 24-hour window.

### Simple controls and interruption recovery

- Ready or stopped: show Start. Starting again adds measured data to today's
  existing summary, or begins today's summary if none exists.
- Recording: show Stop. Stop preserves today's summary and ends only the current
  collection interval. The day remains available for further recording.
- Interrupted: retain a short interrupted status and use the same Start action
  to continue today's tracking. Remove both the separate Resume same ride / End
  at last observation choice and its duration explanation from the main flow.
  Choosing Start must not create a second daily history entry.
- Interruption cleanup seals the previous internal capture interval at its last
  persisted usable fix (or its start when no usable fix exists), preserving all
  committed evidence. Start establishes a fresh GPS baseline and clock epoch
  where required. Recovery/cleanup and start must be retry-safe and respect the
  single-active-capture constraint.
- If the owner leaves tracking stopped or does not restart after interruption,
  the saved daily summary remains readable. Recovery must not require recording
  again merely to make history available.
- Reopening never silently restarts GPS or re-arms automatic mode. Start still
  requires the existing foreground permission prerequisites. Automatic mode
  remains explicitly armed; automatic start/stop intervals feed the same daily
  summary. Manual Stop continues to disarm it.

For example: Start in the morning, Stop, Start in the afternoon, interruption,
then Start again still produces one entry for that date with all measured
distance and eligible time. Unrecorded intervals add no distance or time.

### Internal evidence and daily history

Implementation: retain internal session IDs, cursors and raw GPS
evidence as capture intervals. Present the daily summary as the tracking identity
throughout controls and history. Reusing an ended cursor is unnecessary and could
bridge an unrecorded interval. Internal interval IDs must not produce multiple
user-facing entries for the same day.

`RideRepository.View` already sums persisted `RideDay` projections across
sessions; retain that foundation. Daily history needs indexed pagination over
distinct recorded dates for the bike, summing zone rows for each date using the
existing daily-allocation rules. Daily details show distance, weighted average,
eligible time and day-scoped gaps/events across contributing capture intervals.
Do not reuse a whole-session total for a day when that session crossed midnight.
Queries must stay bounded; never load every historical GPS sample to group it
in the UI. Existing evidence must appear in daily history without deletion or
loss of provenance. Add a migration only if new supporting indexes or projections
are needed after query design; preserve existing rows and receipts.

At local midnight, new eligible segments contribute to the new day. An active
capture interval continues across midnight, contributing to both daily summaries.
After an overnight interruption, Start adds to the new day; the prior day's
summary remains historical. Retain recorded-zone allocation, DST and
clock-change rules. Average speed remains total valid distance divided by total
eligible measured time across all sessions, including measured stops and
excluding gaps and time between Stop and Start. No GPS pairs means unavailable,
not an invented zero.

Remove the observation/eligible-duration explanatory disclaimer from the main
ride tracking area. Keep short recording, waiting-for-GPS, interruption and
unavailable states. Detailed eligible duration and coverage evidence remain in
parked ride details. Automatic start/stop duration settings are independent of
this display change.

Implementation surfaces: `feature/ride/RideScreen.kt` and its embedded dashboard
placement in `feature/dashboard/MotoLogScreen.kt`, daily history/detail routes in
`feature/ride/RideHistoryScreen.kt`, and recovery/read queries in `RideRepository`
and `StoreDao`. Review supporting indexes/projections in `RecordingRows` and
`MotoLogDatabase` if required. The main dashboard already
displays the daily distance/average, while the embedded ride area currently shows
controls. Avoid introducing duplicate daily statistics. Preserve `RideDay` and
`RideMetrics` allocation semantics while replacing the session-oriented public UI.

## Delivery and acceptance

Implementation includes the shared date
formatter and gauge age display, then daily history queries/details and the
simplified recovery controls. Reconcile dashboard/ride documentation with the
resulting behavior. This is more than a ride-copy change: daily history and
interruption cleanup require repository/query changes and focused verification.

Verification should cover:

- Timestamp presentation in UTC and America/Sao_Paulo device zones, including a
  date boundary, a device-zone change and a DST overlap. Stored instants and
  historical allocation stay identical; date-only records stay on their dates.
- Every age threshold just below, at and above 5/10/15/30/60 minutes, plus missing,
  future and over-24-hour readings. Dashboard resume updates the label and the
  toggle is absent. GPS capture cannot refresh owner-reading age.
- Multiple synthetic same-day intervals produce exactly one daily history entry
  and one daily distance/weighted average. Intervening stopped recording time
  contributes nothing. Verify manual and automatic Stop/Start, interruption and
  Start, cleanup without restarting, repeated Start/recovery requests, denied
  permission, and process loss during recovery without duplicate evidence/totals.
- Verify restart on the same day and on a later day, midnight crossing, recorded
  zone changes, DST and an empty new day. A cross-midnight interval contributes
  only its allocated portion to each daily detail. Existing stored sessions group
  correctly; daily history/events/gaps stay paged with indexed bounded queries.
  Main controls omit End at last observation and the duration disclaimer;
  detailed evidence remains accessible.
- Build, lint and JVM checks, then focused DashboardFlowTest, RideScreenTest,
  RideHistoryFlowTest and affected fuel/registration flows on an available test
  device. Normal/enlarged text and light/dark review cover the always-visible age.
  Physical-device checks remain separate from emulator results.

## Confirmed direction and implementation defaults

Confirmed by owner: `synced` covers less than five minutes; one observation means
one daily tracking summary. Interruption and subsequent recording must not split
the day into multiple user-facing trackings.

Implemented defaults: gauge age refers to the owner reading;
timestamp presentation uses the current device zone; capture intervals remain
internal, with one history entry per recorded local date and a single Start path
after interruption. Existing age details refer to owner evidence, while stored
historical daily buckets retain their recorded zones.
