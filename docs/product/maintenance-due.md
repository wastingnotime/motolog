# Maintenance occurrences and due evaluation

Implementation design recorded before the due engine. Read with the [accepted
decisions](decisions.md), [registration](registration.md) and [reviewed
facts](../../references/fazer-ys250-blueflex-maintenance.md). These are internal
Android models, using synthetic examples only.

## Admission, selection and uncertainty

Only registered, applicability-confirmed manual rules or explicit Custom
intervals are evaluated. Typed support is bounded: sourced oil replacement and
separate oil filter replacement use fixed mileage; sourced replacement intervals
use qualifying completion anchors. Other milestone inspections remain manual
review. A Custom milestone edit needs its own design; text is never parsed into
a schedule.

On first evaluation with a confirmed owner reading, fixed mileage adopts the
latest reached mark (or 1,000 if below first service), plus the next future
mark. At 20,800, oil therefore starts with 20,000 and 25,000; earlier visits
remain **history unknown**, not fabricated missed work or completion. With no
reading, the known 1,000 first target is informational and unadopted: expose
unknown reached status but do not persist an obligation or a mileage frontier.
The first real used-bike reading then establishes the frontier using the rule
above, without backfilling earlier marks. Genuinely adopted or explicitly known
obligations remain durable; they are distinct from this placeholder. Once
adopted, marks are persisted. Before materialization, constant-time arithmetic
validates the number of new marks for every fixed grid. More than 1,000 marks
per grid, or a future target outside the supported odometer range, rejects the
whole refresh with visible review-required feedback before writes. Existing
obligations and the reading remain intact; restarting repeats the bounded
validation. No truncation or invented completion advances the frontier.
Subsequent evaluations enumerate every crossed mark and the next future mark
from that retained frontier. A late first reading cannot delete an already
adopted first service. A no-reading setup followed by a synthetic 61,234-km
first reading adopts oil 60,000/65,000 and filter 60,000/70,000, without
claiming the earlier services were missed. Mileage below 1,000 never produces a
zero mark; 1,000 does not repeat. Oil repeats absolute multiples of 5,000;
filter repeats multiples of 10,000. At 15,000 there is no filter replacement
target.

Each obligation has a stable identity, baseline link, revision-specific cycle
key, immutable rule/source snapshot, original/effective targets and optional
anchor history link. Template edits affect new selections prospectively. Old
pending work, including retired revisions/actions, remains visible. Related
obligations share the baseline work group but keep separate identities; the UI
groups open preventive work by effective mileage and date. Programmed work has its own
identity and optional targets; no target means open/unscheduled, never
completed. Carried remainders retain a parent link; a postponed parent with a
linked remainder is represented by that remainder, not a second copy of the same
work.

## Qualifying evidence and calendar branches

Only confirmed performed history with explicit qualifying evidence and matching
action, component and source/revision snapshot can be selected as an anchor.
Owner/import notes, inspection, purchase or ambiguous hydraulic work cannot
qualify implicitly. Anchor admission explicitly names the baseline and one
current physical completion, using an expected prior anchor revision. All
recurrence dimensions come from that single completion. Never combine a newer
completion date with an older completion odometer: a newer date-only replacement
makes the mileage branch unknown, even if the older replacement has a known
odometer. Fixed mileage grids remain independent of this recurrence anchor.

Anchor choices are append-only and ordered by explicit admission revision. A
known later completion date may supersede a known earlier one; a backdated
completion cannot silently displace a later anchor. Equal/missing dates make
physical ordering uncertain and require explicit owner reconciliation before
switching the current anchor. Import receipt time, row IDs and maximum odometer
never settle that order. Qualification itself does not satisfy old adopted
obligations; those require the explicit reconciliation below. Current recurrence
status uses only the newly chosen completion; retained obligations from a prior
anchor are separately labeled for reconciliation rather than mixed into that
current calculation. Unknown dimensions create unknown branches, never
manufacture/acquisition/zero defaults.

Simple intervals add distance/months to actual qualifying completion dimensions.
The next interval is not generated repeatedly while its same anchored obligation
is still open. Month arithmetic clamps to the last valid day; local due dates
are inclusive. Two thresholds use OR; one threshold stands alone. Missing a
required anchor or current reading makes that branch unknown. Known due wins
over unknown; below a known threshold plus an unknown branch does not mean not
due.

Oil has a separate six-calendar-month branch, anchored only by explicitly
qualified oil completion dates. An unknown calendar origin remains unknown while
mileage continues to evaluate. The time obligation and mileage obligations are
linked to the same oil work group internally and shown under their respective targets. Filter has no calendar branch. Completion may
explicitly satisfy both branches with the same performed action when mileage
wins first, including the old calendar reminder before its deadline. This requires
explicitly selecting that calendar obligation and the corresponding reached oil
mileage obligation, a performed date at/after the calendar branch's anchor service,
and an atomic choice of this same physical completion as the new calendar anchor.
It never implicitly satisfies a future mileage target or shifts its grid. An
early/time-only oil change can anchor the next calendar branch without
completing a future mileage mark.

## Reconciliation and TASK-16 handoff

A completion explicitly selects obligation IDs and expected occurrence
revisions. One matching performed-action snapshot can satisfy multiple reached
obligations of the same rule/action, including a postponed older mark and a
later mark or calendar branch. Preserve a separate immutable satisfaction link
and value snapshot for every selected obligation. A transaction validates all
selections before changing any; a stable operation ID makes retries exact no-
ops. A completion command may include an explicit anchor choice with the
expected anchor revision and order reconciliation; that choice commits in the
same transaction as performed history and all selected satisfaction snapshots.
Import/setup history can be qualified separately. An already satisfied
obligation cannot be completed again. Oil cannot satisfy filter, fluid cannot
satisfy hydraulic parts, and partial work changes only the selected action
obligations. Historical setup completion with no selected obligations proves no
earlier mileage visits.

For example, oil's 20,000 obligation performed at 20,800 leaves 25,000 next.
Separately confirmed filter work for 20,000 at 20,800 leaves 30,000 next. If an
older 15,000 oil obligation is still open, it remains alongside 20,000 until the
owner explicitly reconciles both. No evaluation, template edit or later
completion silently closes older work. An unselected older calendar obligation
likewise stays open; it is explicitly reconciled with later work rather than
superseded.

Postponement changes effective targets only, with revision audit/reason.
Original reached status remains visible independently from effective status. A
postponed 20,000 target at 26,000 coexists with the 25,000 obligation; a shared
work group prevents representing them as two required physical services.
Whole-checklist commands and target-advancement validation are implemented as
described below. Partial remainders retain their original snapshot and parent chain.

## Quantified condition branches and coverage

For source-verified brake hoses (48 months), air-filter replacement (nominal
40,000 km), and complete chain care (500 km), evaluate the numeric branch from
qualifying anchors. At/after the numeric target it is actionable even though
condition/event observations remain manual review. Below it, retain manual-
review/unknown condition status. Missing numeric anchors stay unknown. Never
infer rain/washing, damage, dust/humidity or a shorter interval. Custom
condition rules are unsupported pending a separate design. Keep coverage
notes/source locators and review status even when numeric work is due or
completed. This does not expand the verified inventory or claim whole-bike
currency. Unsupported rules always appear in the projection.

## Persistence and verification

Append-only obligation/anchor/satisfaction metadata accompanies existing
occurrence and history rows. New tables migrate without rewriting previous rows
or operation receipts. Selection, reconciliation and their metadata commit in
Room transactions; re-evaluation after restart cannot duplicate cycles.
Deterministic unit tests cover numeric/date boundaries and selection; connected
tests cover registration admission, reopen, retries, edits, overlap, explicit
partial reconciliation, provenance failure, rollback, migration and separate-
process restart. Regressions include an older complete anchor followed by a
newer date-only replacement, and no-reading registration followed by the first
real used-bike reading without fabricated historical obligations. The large-jump
regression checks prompt rejection, unchanged storage and safe rejection again
after restart. No physical-owner validation is claimed by emulator checks.

## Atomic checklist outcomes and programmed jobs

The owner reviews one pending pack at a time and checks newly performed items or
selects qualifying prior service. Unchecked items keep their targets unless the
owner chooses to postpone the remainder. **Postpone pack** reschedules all
outstanding items in the pack. Targets for one physical action with the same source
snapshot can be selected together; different actions get separate immutable
history rows. The review summarizes performed, covered, postponed, and unchanged
items before saving. Service order needs explicit confirmation when the selected
anchor replacement and the previous anchor have equal or missing dates.
`ChecklistOutcome` commits all histories, satisfaction snapshots,
optional `AnchorChoice` admissions, occurrence changes, revision audits and
remainders in one Room transaction under one stable operation ID. Its receipt
fingerprints the full command before inspecting mutable rows. Exact retries
(including after later changes or restart) skip preparation; changed intent under
the same ID conflicts. No per-item save can leave half a checklist committed.
The receipt time and evaluation day do not change owner intent on retry.

Full completion closes only selected outstanding occurrences. Full postponement
updates every selected occurrence's effective targets and writes no history.
Partial completion with explicit postponement records performed actions and links
to prior service, then creates exactly one child
for each remaining selected occurrence. Each parent retains its pre-carry target
and audit; the child retains the original target, immutable rule/source snapshot,
kind and parent link with the newly chosen effective target. Only the leaf is
shown as outstanding. Repeated partial actions extend that chain, and completion
of another revision never silently closes an older remainder. Later template
edits affect prospective work; outstanding and completed snapshots stay intact.

A new postponement requires an absolute date, whole-km target, or both, plus a
reason. Each supplied dimension must advance its prior effective target and be
future relative to today/the selected confirmed owner reading. Without a reading,
no current mileage or convenience km value is invented. Dropping a threshold
requires explicit confirmation that only the retained dimension will trigger
work. Tomorrow and owner reading + 100 km are editable convenience values, not
maintenance recommendations. Original/effective due status remains separate.

Ordinary **New programmed job** entry collects an action/component and date,
kilometers, both, or an explicit **Leave unscheduled intentionally** choice.
All are Custom owner work and stay visible until explicitly performed. Imported
unscheduled jobs use the same **Initial scheduling** flow; it adds the first
effective target without manufacturing history or claiming a postponement.
The original absent targets remain absent, with the scheduling reason and revision
audit retained. Later changes use normal postponement. No setup-history entry is
needed for ordinary jobs. Initial scheduling may intentionally set an already
reached target; postponement must advance it. No maintenance command reads or
changes rides, permissions or tracking availability.

Prior-service reuse links an existing confirmed service record from another pack
to a matching outstanding action and rule snapshot. A fixed mileage mark requires
the recorded service odometer to reach the original target. A matching oil change
that satisfied a reached mileage mark after the calendar anchor can cover the
calendar reminder. Anchor revisions and service order are checked at save time,
and the next calendar reminder uses the actual oil-change date. A fully covered
pack can be confirmed from the linked records. **Open maintenance history**
shows the service records, and **Back to pack review** returns to the selection.
Reuse creates no additional performed-service record.

**Maintenance history** groups completed preventive work by the
effective target at completion across visits, ordered by the latest actual
service date in each pack. Each item shows its action and service date, with
**Details** available on demand. Item details show the actual date, original target,
owner odometer, evidence and source/revision snapshot, including when earlier
service covered the item. Programmed jobs each have their own pack. Corrective
service is entered here, and its records and older entries without a known pack
appear individually. **Back to maintenance history** returns from corrective service.
Connected tests exercise whole-checklist all/none/some outcomes, late-write
rollback, retry after subsequent actions, concurrent requests, carried work across
edits, ordinary UI scheduling and process-separated restart. The oil OR regression
covers a June reminder cleared by the explicitly selected mileage-due replacement
in March, with the next calendar target in September and the future mileage grid
unchanged. Emulator checks do not establish physical-owner field acceptance.

The dashboard and maintenance flow apply the 24-hour owner-reading rule. Exactly
24 hours is fresh. Older below-target mileage branches are unknown for current
status; previously reached mileage remains due and calendar branches still apply.
Future observations cannot establish reached mileage. The displayed observation
time and age distinguish historical evidence from current mileage, without GPS
substitution. Management reads and ordinary commands exclude raw ride history.
