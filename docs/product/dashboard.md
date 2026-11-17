# Dashboard and parked management

The registered motorcycle opens on the offline dashboard. Large labeled Start,
Stop and Quick refuel controls are for use only while safely stopped. Recording,
GPS-gap and interrupted states use committed ride state. Dashboard Start/Stop
and Quick refuel remain in a bottom action area while statistics scroll; management
screens retain a visible recording status and Stop. Automatic tracking defaults
off. The dashboard's 48 dp Auto off/Auto armed control opens Settings, where explicit
Arm/Disarm controls explain monitoring, battery use and interruption re-arming.
Settings also saves independent start and stop durations locally; see the
allowed ranges, defaults and next-arm behavior in the ride lifecycle below.
Arming is a live action, never a persisted opt-in that silently restarts GPS.
See the [automatic lifecycle](rides.md). Motion-based lockout is absent under the
accepted V1 decision. Stop stays available independently of GPS fixes.

Normal-size text uses a compact two-column grid for the four core statistics.
Enlarged text uses a single scrolling column with no fixed text heights. Quick
actions retain 64 dp minimum targets and matching typography. Distance displays one
decimal place without changing stored precision. Unavailable values show a dash
with an explanation. Measurement details expose reading age, source and coverage;
one Check maintenance button opens the detailed maintenance screen. Red means
known work due, yellow means review needed (including missing coverage, unknown
readings, unscheduled work or postponed original due work), and green means nothing
due only when all evaluations are known and coverage is complete. A short text
status accompanies each color. The current partial manual coverage prevents a
blanket green status. Detailed counts stay on the maintenance screen. Records and
maintenance remains the entry to histories and other parked management.

Settings persist device-local appearance (Follow system by default, Light, Dark)
and preferred refuel entry (total paid and price per liter by default). Both color
schemes use explicit contrasting foregrounds, and system-bar icons follow surface
brightness. Following system respects Android's theme choice/schedule; it does not
calculate sunrise or sunset.

Quick refuel opens the preferred entry directly without a mode selector. Enter
total paid using BRL 10/20/30/40/50 buttons, then liters or unit price and the
motorcycle's owner odometer. A Full refuel form link on this screen opens arbitrary
amount entry and mode switching while preserving the draft. No extra dashboard
action is added. Numeric
fields use large text and Next/Next/Done keyboard actions; Done releases focus to
Review without reviewing or saving. Review and Save are full-width 64 dp controls,
scrollable above the keyboard. The previous owner reading is reference text only.
Quick review replaces the inputs with a compact summary and Save/Edit controls;
editing retains the entered values and requires review again. Saving returns to
the dashboard with confirmation. Observed-now is the default,
frozen at review so a retry uses the same observation and operation identity.
Optional native date/time pickers support past observations. Entered operands,
chronological validation and atomic event/reading commits retain the fuel rules.

Today's GPS distance and average use persisted local-day distance and eligible
time, including measured stops and excluding gaps. No eligible pair/time is
unavailable; a measured stopped pair can produce zero. Kilometers since refuel,
last-refuel odometer, observation time and reading age remain separate owner
odometer facts. Missing, stale, future and ambiguous fuel evidence retain explicit
unavailable explanations. GPS cannot provide a missing owner reading.

Maintenance and pending work, ride history, fuel history/owner reading, motorcycle
registration/checklist and settings are parked management routes. Navigation never
ends or resets recording. Current mileage is unknown after 24 hours: historical
as-of mileage can establish that a target was already reached, but an older
below-threshold reading cannot establish current not-due. Calendar due branches
remain independent. Maintenance shows the owner observation time and age, and
manual coverage gaps remain visible. Original checklist provenance is summarized
on rows with edition and full source metadata available under Source details.

## Local query and history boundaries

Dashboard refresh reads the selected local-day aggregates and indexed recent ride
metadata; management reads exclude ride evidence entirely. Fuel reads are scoped
to the registered bike. Registration edits, maintenance projections and commands
retain transactional validation without loading raw GPS history. Parked routes
stop dashboard polling; the small persistent recording status still refreshes.

Ride history pages twenty sessions. A selected ride reads its persisted, versioned
`RideTotal`, eligible duration, average, gap/rejected-fix counts and optional source
details. Speed events use a sequence cursor and gaps page twenty rows per selected
ride, using ride indexes. No screen materializes all historical GPS samples.
Schema 5 adds per-ride totals updated atomically with capture/daily projections.
Its one-time migration streams existing supported-version evidence, excluding
saved gaps and rejected-pair boundaries; unknown algorithms remain unavailable.
Raw evidence and operation receipts are preserved.

Connected checks use synthetic offline records for unavailable/fresh/stale/future
fuel states, deterministic GPS metrics, Start/Stop/recovery, recording-preserving
navigation, history paging, source details and migration. Normal and enlarged-text
emulator review is separate from physical phone touch, GNSS, battery and OEM
background validation; those field checks remain owner-controlled.
