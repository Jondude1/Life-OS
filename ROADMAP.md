# Life OS — roadmap to the vision

*The build sequence from the app as it stands to the standard in `VISION.md`.
Each phase names its pillar, its definition of done, and how done is verified.
Update this file as phases land; it is the shared state every agent builds from.*

## Where we are (2026-12-10)

Version one is a real, working app: Atlas companion (voice, wake word, assistant gesture),
career coach (energy/drain log → compass → roles → weekly step → interview prep), daily hub
(ideas with resurfacing, notes, calendar, tasks), the Life layer (top three, goals with
milestones, habits with streaks, journal, weekly review), people tracking, the workshop
(sheets, charts, docs, pages, 3D models), morning brief and evening check-in, a Nexus vault
service (port 8766, live and verified 2026-12-09), and a self-updater fed by CI releases.

The front door and the first self-building faces landed on 2026-12-10 (Phase 2 below, the current focus): Core
opens to "What do you need?", Atlas builds a face for a need with parts, faces are kept,
pinned and recalled, an opt-in guided tour walks through the app, and the layout shapes
itself to a phone or a tablet on its own.

## Phase 1 — Make it Jon's (in flight, 2026-12-09)
Pillars: all. First-run seed of Jon's real compass, energy log, roles, people, goals,
habits, ideas and remembered facts (fills empty collections only, never overwrites); the
persona taught his household, work situation, weekly rhythm and standing projects; Nexus
defaults corrected (Home Assistant lives on Nexus now; Ollama fallback points at Nexus and
a model that exists there).
**Done when:** the new release is installed on Jon's phone and his real data is what the
app opens to. **Verified by:** release published from green CI; Jon's confirmation on the
device, plus the vault mirror showing the seeded files under `Life OS/`.

## Phase 2 — The front door and the self-building face (the focus now; first release 2026-12-10)
Pillars: all (VISION "The form: the face morphs, the brain doesn't" and "The front door").
Core opens to one prompt, "What do you need?", typed or spoken. A quick question gets an
answer; one thing to do gets done; a need with parts gets a **face**: a small screen built
for that need out of blocks. Live blocks (top three, habits, goals, people, roles, calendar,
tasks, compass, ideas, journal, this week's step, made things) read Jon's real data when
the face opens, so a face is never a stale copy. Held blocks (checklist, figures, scratch
pad, action buttons) keep what is typed into them. Figures are blank until a real number is
entered and show as "unknown", never as zero (law 2). Action buttons go through Atlas's own
action layer, so the green/amber/red zones hold and every action can be undone (law 4).
Faces are a kind in the workshop: kept in Hub → Made and the vault's `Life OS/Made/`,
pinned to Core, recalled by asking ("bring back the trip board", answered on the phone with
no round trip), refined by asking, or let go. When Nexus can't be reached, the phone builds
a starter face for common needs (day, week, money, interview, trip, session, people).
Alongside: an opt-in guided tour (offered once, on or off from Core, Systems or by asking
Atlas; steps finish themselves when Jon does the thing), and phone-or-tablet detection from
the screen's smallest width (tablet: readable widths, three pinned faces across, and Atlas
told which screen it is building for).
Jon, 2026-12-10, after seeing it: the fixed tabs "should be pinned screens"; "It should be
minimalist and only make the things that need made in the moment. And it should work out of
the box, not need for hub tokens." So Core is only the question and his pinned faces; Life,
Career, Hub and Systems are faces (one screen block each) that open when named and pin like
any other; the app finds Nexus itself, the vault service lets in his own tailnet devices, and
Home Assistant connects by one sign-in held on Nexus.
**Done when:** Jon opens the app to the prompt, asks for something with parts, gets a face
he keeps using, and brings it back by asking. **Verified by:** release published from green
CI (unit tests for face reading, editing, recall, starter faces and the tour; rendered
phone and tablet screenshots on the `screenshots` branch); then Jon's use on his phone and
tablet, which no build can check.
Jon, 2026-12-10: "This is the next phase, the others are irrelevant after that phase, as
the app builds itself after this phase." So this is the last phase built by hand. Once it is
done, what follows is built by the app itself, as faces, when Jon asks for it.
**Still to do in this phase, in order:**
1. *Faces that refine themselves from use*: blocks he never touches fade or drop, the ones
   he uses move up, and Atlas offers (never forces) a change when a face drifts from use.
2. *A custom block*: for anything the fixed blocks can't show, Atlas writes a sandboxed
   page block inside the face, reading his data through a read-only bridge and acting only
   through the same action zones. This is what lets the app build what it doesn't have yet.
3. *New data the faces can hold*: a face that needs a record the app doesn't keep yet (a
   debt, a payout, a care item) gets a typed collection made for it, mirrored to the vault,
   so the figures trace to records (law 2) instead of living in one face.
4. *Faces Atlas proposes*: when a need keeps coming back, Atlas offers a face for it and
   Jon says yes or no; nothing is built unasked.

## After Phase 2: what the app builds for itself

These were planned as hand-built phases. Per Jon (2026-12-10) they are no longer phases:
once the front door and self-building faces are done, each one is a need Jon brings to the
front door, and the app builds it as a face (with the custom block and new collections
from Phase 2 where it needs them). The descriptions stay as the bar each face is held to:
its "done when" and "verified by" lines still apply.

### The Count, made real
Pillar: The Count. A first-class readiness ledger: income streams (job, channel, shop,
SaaS) with what each actually paid and when; debts with balances and payoff dates; runway
in months at household burn; the dated independence plan with steps ticked by evidence.
Surfaced as a page in the app, a section of the Sunday review, and `Life OS/Readiness.md`
in the vault.
**Done when:** Jon can open one page and answer "where do we stand?" without asking
anyone. **Verified by:** the page's numbers traced to source records (pay, payouts, bills)
with no hand-entered figure unmarked as such.

### The Coach who notices
Pillar: The Coach. Pattern synthesis over journal + energy log + calendar: weekly, Atlas
states one observation with its evidence ("teaching days rate higher; intake days drain")
and proposes one compass edit for Jon's approval. Role-fit scoring for new postings against
the compass and pay floor, with the bad fits killed silently. A stories bank (his real
wins, structured situation/action/result) that interview prep draws on.
**Done when:** the first observation lands that Jon confirms as true and hadn't said out
loud. **Verified by:** Jon's confirmation; observations log kept in the vault.

### The Quiet Day, end to end
Pillar: The Quiet Day. The morning brief assembled from the hub's open loops, the house
state, and both calendars; capture from car, desk, bedside, widget and share-sheet all
landing in one inbox with one daily triage; the evening check-in pre-filled with what the
system already knows (top three state, habits, follow-ups due) so Jon only adds the human
parts.
**Done when:** a full week runs where Jon's only inputs are answers, not data entry.
**Verified by:** the week's journal and day pages in the vault, written mostly by the
system, confirmed by Jon.

### The Household layer
Pillar: The Household. Jenna's own view of the shared life (calendar, house, budget,
Fiona) with her privacy intact; care tracking to done-with-evidence (Fiona's Bravecto,
car maintenance, bills); house health (network watch, camera and service status) surfaced
in the brief only when it needs hands.
**Done when:** nothing the household depends on lives only in Jon's head or his inbox.
**Verified by:** a month of care items closed with evidence; Jenna using her view.

### The Workshop board
Pillar: The Workshop. The portfolio as a board: three bases + one slot, each with state,
next step, and ship definition; research and drafts prepared between Jon's sessions;
verification reports attached to each claimed ship. Killed ideas stay visibly killed.
**Done when:** Jon can see the whole portfolio's truth on one page and the next step is
always the top item. **Verified by:** the board matching the underlying project records.

### Memory that outlives its brains
Pillar: Memory + founding law 1. Scheduled integrity checks and restore drills (rebuild
the app's world from the vault on a clean device, timed and logged); the brain-swap drill
(a full day on the local model, gaps written up as defects); an annual export of the
household record in a form meant to be kept.
**Done when:** both drills have passed once and are on a recurring schedule with their
results in the vault. **Verified by:** the drill logs themselves.

## Standing rules for every phase

- Money is Jon's tap (VISION law 4). No phase adds spending.
- Each phase ships in small releases through the existing CI + self-updater; no big-bang
  rewrites.
- A phase is not done on a green build. It is done at its verification line, with the
  evidence named.
