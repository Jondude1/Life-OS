# Life OS — roadmap to the vision

*The build sequence from the app as it stands to the standard in `VISION.md`.
Each phase names its pillar, its definition of done, and how done is verified.
Update this file as phases land; it is the shared state every agent builds from.*

## Where we are (2026-12-09)

Version one is a real, working app: Atlas companion (voice, wake word, assistant gesture),
career coach (energy/drain log → compass → roles → weekly step → interview prep), daily hub
(ideas with resurfacing, notes, calendar, tasks), the Life layer (top three, goals with
milestones, habits with streaks, journal, weekly review), people tracking, the workshop
(sheets, charts, docs, pages, 3D models), morning brief and evening check-in, a Nexus vault
service (port 8766, live and verified 2026-12-09), and a self-updater fed by CI releases.

## Phase 1 — Make it Jon's (in flight, 2026-12-09)
Pillars: all. First-run seed of Jon's real compass, energy log, roles, people, goals,
habits, ideas and remembered facts (fills empty collections only, never overwrites); the
persona taught his household, work situation, weekly rhythm and standing projects; Nexus
defaults corrected (Home Assistant lives on Nexus now; Ollama fallback points at Nexus and
a model that exists there).
**Done when:** the new release is installed on Jon's phone and his real data is what the
app opens to. **Verified by:** release published from green CI; Jon's confirmation on the
device, plus the vault mirror showing the seeded files under `Life OS/`.

## Phase 2 — The Count, made real
Pillar: The Count. A first-class readiness ledger: income streams (job, channel, shop,
SaaS) with what each actually paid and when; debts with balances and payoff dates; runway
in months at household burn; the dated independence plan with steps ticked by evidence.
Surfaced as a page in the app, a section of the Sunday review, and `Life OS/Readiness.md`
in the vault.
**Done when:** Jon can open one page and answer "where do we stand?" without asking
anyone. **Verified by:** the page's numbers traced to source records (pay, payouts, bills)
with no hand-entered figure unmarked as such.

## Phase 3 — The Coach who notices
Pillar: The Coach. Pattern synthesis over journal + energy log + calendar: weekly, Atlas
states one observation with its evidence ("teaching days rate higher; intake days drain")
and proposes one compass edit for Jon's approval. Role-fit scoring for new postings against
the compass and pay floor, with the bad fits killed silently. A stories bank (his real
wins, structured situation/action/result) that interview prep draws on.
**Done when:** the first observation lands that Jon confirms as true and hadn't said out
loud. **Verified by:** Jon's confirmation; observations log kept in the vault.

## Phase 4 — The Quiet Day, end to end
Pillar: The Quiet Day. The morning brief assembled from the hub's open loops, the house
state, and both calendars; capture from car, desk, bedside, widget and share-sheet all
landing in one inbox with one daily triage; the evening check-in pre-filled with what the
system already knows (top three state, habits, follow-ups due) so Jon only adds the human
parts.
**Done when:** a full week runs where Jon's only inputs are answers, not data entry.
**Verified by:** the week's journal and day pages in the vault, written mostly by the
system, confirmed by Jon.

## Phase 5 — The Household layer
Pillar: The Household. Jenna's own view of the shared life (calendar, house, budget,
Fiona) with her privacy intact; care tracking to done-with-evidence (Fiona's Bravecto,
car maintenance, bills); house health (network watch, camera and service status) surfaced
in the brief only when it needs hands.
**Done when:** nothing the household depends on lives only in Jon's head or his inbox.
**Verified by:** a month of care items closed with evidence; Jenna using her view.

## Phase 6 — The Workshop board
Pillar: The Workshop. The portfolio as a board: three bases + one slot, each with state,
next step, and ship definition; research and drafts prepared between Jon's sessions;
verification reports attached to each claimed ship. Killed ideas stay visibly killed.
**Done when:** Jon can see the whole portfolio's truth on one page and the next step is
always the top item. **Verified by:** the board matching the underlying project records.

## Phase 7 — Memory that outlives its brains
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
