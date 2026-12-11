# Life OS

Version one of Jon's Life OS: **Atlas**, an always-present companion with career coaching at its core, plus a **daily hub** for ideas, notes, calendar and tasks. The brain runs on Nexus, the memory is the Obsidian vault on Nexus, and the app updates itself.

## What's in version one

- **Atlas** (Atlas tab): talk or type. Tap the orb to talk; tap it again to stop Atlas speaking. After Atlas answers a spoken question it listens for your reply, so you can just keep talking. Optional wake word: say "Atlas, …" while the app is open. Set Life OS as your phone's assistant app and the assistant gesture opens Atlas listening.
- **Career coach** (Career tab):
  - *Finding it*: log what gave you energy and what drained you, then "Find the pattern" has Atlas write the picture of the work that fits you. "Test fit" holds a role up against that picture.
  - *Getting there*: track the roles you're weighing, set one small step each week (Atlas can suggest one), and "Prep with Atlas" runs a mock interview for a role.
  - Evening check-in: Atlas asks what gave you energy and what drained you, and logs it.
- **Daily hub** (Hub tab): Today (brief, Google Calendar today and tomorrow, tasks, an idea resurfaced from your inbox), Ideas inbox with resurfacing, and Notes with dictation and summaries.
- **Atlas speaks first**: a morning brief and an evening check-in as notifications (times in Setup).
- **Apple calm, Stark light** (Core tab): true black with glass cards, Inter for reading and Rajdhani for titles, spring animations and haptics. Core opens on a greeting, the arc reactor (cyan at rest, green listening, amber thinking), anything waiting on your OK, Atlas's latest word with its live steps, and swipeable glance widgets (next up, weather, tasks, this week's step, ideas, activity). The full conversation and the activity log open as sheets; a floating command bar sits at the bottom. There is no tab bar: Core is only "What do you need?" and the faces you pin.
- **Screenshots on every push**: CI renders each screen with sample data and puts the PNGs on the `screenshots` branch.
- **Atlas acts, not just talks.** It looks things up before it answers and does things for you:
  - *Looks up on its own*: calendar, tasks, weather, vault search and vault answers, the hub's reports, catch-me-up, open loops, the house, system status, the phone.
  - *Does on its own* (green, undo from the digest): ideas, notes, career log, roles, weekly step, things to remember, the vault journal, opening apps, sites and settings, directions, timers, alarms, music, flashlight, reminders, research through Hermes, and Home Assistant commands like lights.
  - *Waits for your tap* (amber): calendar events, tasks, marking tasks done, texts, calls and emails (these only open Messages, the dialer or your mail app with everything filled in; you press Send or Call), bigger Hermes jobs, and any home command that touches locks, doors or alarms.
  - *Never* (red): buying, payments, signing anything, changing accounts.
- **Self-updating**: every push to `main` builds a signed APK and a GitHub Release; the app checks for new releases and installs them.

## Jon's build

This copy is personalized for Jon. On first run the app seeds Atlas with his real career picture — roles, people, goals, habits, energy log and remembered facts — from `app/src/main/assets/jon-seed.json`, only into collections that are still empty, so it never overwrites anything he has entered himself. The Nexus vault service (see `nexus/install.sh`) is part of the setup: it is the app's memory mirror and backup on his own machine.

**Building on this repo? Read [VISION.md](VISION.md) first** — it is the standard this project is built and judged against, and [ROADMAP.md](ROADMAP.md) holds the current build sequence toward it.

## The front door and faces

Core opens to one question: **What do you need?** Type it, say it, or tap a suggestion. A quick question gets an answer and one thing to do gets done. A need with parts (plan my day, where do we stand, prep for an interview, plan a trip) gets a **face**: a small screen Atlas builds for that need.

- **Live blocks** show your real data as it is when you open the face: today's top three, habits, goals, people, roles, calendar, tasks, compass, ideas, journal, this week's step, other things Atlas made.
- **Held blocks** keep what you put in them: a checklist, figures (blank shows as *unknown*, never zero), a scratch pad, and buttons that either ask Atlas something or run one of Atlas's own actions (amber ones still wait for your tap).
- Faces are kept in Hub → Made and the vault's `Life OS/Made/`. Pin the ones you use to Core, say "bring back the trip board" to reopen one (it opens on the phone straight away), ask Atlas to change one, or delete it.
- When Nexus can't be reached, the phone builds a starter face for common needs.
- **Records** a face needs that the app doesn't keep yet (debts, payouts, parts) go in a collection Atlas makes with the face: add and edit them right on the face, figures add them up, and each collection is mirrored to `Life OS/Collections/` in the vault.
- A **custom block** is a small page Atlas writes when no other block fits (a calculator, a picker). It has no network, reads only the data it names, and acts through Atlas's own action zones, only right after you tap it.
- **Faces fit themselves to how you use them.** A block you keep passing over folds to one line, and the face offers a one-sentence tidy you can accept, undo or turn down. Nothing changes on its own.
- **Offered, never built unasked.** When a need keeps coming back on different days, Core shows one card asking if you want a face for it.

**Guided tour.** Off unless you want it: Core offers it once, and you can turn it on or off any time from Core, Systems, or by asking Atlas. It shows one small step at a time, a step clears itself once you've done the thing, and it stays on for as long as you like.

**Phone or tablet.** The app works out which it's on from the screen and builds for it, no setting needed. On a tablet screens keep to a readable width and pinned faces sit three across. Atlas is told which screen it's building a face for.

## Research

Ask Atlas to **research**, **look into**, **dig into**, **find out about** or **compare** something, by voice or by typing, and a Research face opens straight away. You can watch Atlas work: a scanner that lights a point for every page it reads, the stage (Planning, Searching, Reading, Building the report), the questions it's working through, the last few pages it read, how many sources and blocks so far, and a running clock, with Cancel. Closing the app doesn't stop it; the job runs on Nexus, and the face picks it back up when you open it again. Core shows what Atlas is working on while it works.

When it's done the face turns into the report: its title and how long it took, a short summary, key points whose citations open their source with a tap, a chart, pictures or figures where they help, and the numbered sources it read. If you're not looking at it, you get a notification and one spoken line; the report is never read out in full. Ask a follow-up on the report and the same face is updated in place. Reports live in Hub → Made with everything else Atlas makes, and in the vault under `Life OS/Research/`, so the phone and the tablet see the same ones.

The research runs in the Life OS service on Nexus (`/research` on port 8766), through Hermes, told only to look things up and never to change, send, buy, sign up for or install anything. Anything on your tailnet can use the same service, so DeskGhost can ask for and watch the same reports; the same routes also answer under `/atlas/research` for ATLAS clients. If Nexus can't be reached or Hermes fails, the face says so in plain words and offers Retry.

## The workshop

Atlas can make things and bring them up on screen: spreadsheets, charts, documents, checklists, interactive pages
and 3D models. Each one opens over the app when it's ready (or as a notification if the app is closed), and stays in
Hub → Made and in the vault under `Life OS/Made/`.

- **Sheets:** sort, search, totals and averages, tap a row for detail, flip to a chart.
- **Charts:** bar, line, area and pie, tap or drag to read values.
- **Docs and checklists:** formatted Markdown; ticks are saved.
- **Pages:** any HTML Atlas writes, sandboxed with no network access.
- **3D models:** orbit, pan and pinch; measure between two points with corner snapping; cut away along X, Y or Z;
  hide parts; show overall dimensions; export STL. Built from simple shapes Atlas describes, or an STL/OBJ you import.

Ask for a change from the ✦ button on anything open, or in the chat, and Atlas edits it in place (one step of undo).
Long builds go to Hermes on Nexus in the background.

## Reach Atlas from anywhere

- **Widget:** your next event, this week's career step, and Talk, Idea and Find buttons.
- **Share to Life OS** from any app: ask Atlas about it, save it as an idea or a note, or have Atlas make something from it.
- **App shortcuts:** long-press the icon for Talk, Idea, Find and Check-in.
- **Quick Settings tile:** Ask Atlas, which opens listening.
- **Reply from notifications:** the morning brief, the check-in and Atlas's answers all carry a Reply box.

## Conversation, memory and search

- The conversation opens full height on Core, with formatting, copy on long-press, what Atlas made in each reply, and Try again when Nexus was out of reach (it also retries on its own when you come back within half an hour).
- Replies stream in as they're written when the brain is Ollama or Claude, and the header shows what Atlas is doing (checking the calendar, making a sheet).
- Atlas keeps the last 16 messages word for word and folds older ones into short notes, kept on the phone and in the vault as `Atlas conversation notes.md`. Systems shows them and can clear them.
- The magnifier on Core searches conversations, notes, ideas, what Atlas remembers and made, roles, steps, tasks and the calendar, with the vault one tap away.

## Life

The Life tab holds the pieces most "Life OS" setups share, and Atlas can read and change all of them by voice or text.

- **Today**: your top three for the day, today's habits, a mood and a line for the journal. The same top three and habits sit on Core.
- **Goals**: goals by area of life (Career, Work, Health, Home, Family, Money, Learning, Fun), each with a why and milestones; progress is milestones done. "Break it down" asks Atlas for the steps.
- **Habits**: tick them daily, with the last seven days, the current streak and the best one.
- **Journal**: mood, a few lines and wins for each day, with "Looking back" listing this month's wins.
- **Review**: once a week, rate each area of life, note wins and drains (filled in from your journal and energy log), and pick three things to focus on. A balance wheel compares this week with the weeks before. Atlas reminds you on Sunday evening.

Say things like "my top three today are…", "I went for a walk", "add a goal to run a 5k", "tick off refresh the portfolio" or "log today as a 4". Each change shows in Activity with Undo.

## People, backup and working offline

- **People** (Career tab): the people behind the job search, like old coworkers, mentors and people in roles you're curious about. Each has notes, when you last talked and a follow-up date. Atlas mentions follow-ups in the morning brief and the evening check-in, adds people when you mention them, logs a talk when you tell it about one, and drafts a note for you to send yourself. Saved to `Life OS/Career/People.md`.
- **Backup** (Systems): once a day a copy of everything on the phone goes to the vault's hidden `Life OS/.backup/` folder, with a weekly copy kept for two months. You can also save a backup file anywhere, and restore from the vault or a file on a new phone or after a reinstall. Settings and tokens aren't included.
- **Offline**: when Nexus is out of reach, simple things still happen on the phone and show up in Activity with Undo: "idea: …", "note to self: …", "remember that …", "win: …", "drain: …", "today was a 4", "I went for a walk" (ticks a habit) and "I booked the car service" (ticks a top-three item).
- **Evening check-in** now says what's still open from today's top three, which habits aren't ticked and who's due a follow-up, and your answer goes into today's journal.

## Setup

1. **Install**: open the latest release's APK on your phone. After this the app updates itself.
2. **Brain (Nexus)**: nothing to type. The app finds Nexus on the tailnet by itself, and no hub token is needed unless ATLAS on Nexus was set up to want one (then it goes under Advanced in Systems). Atlas thinks through the ATLAS server's `/atlas/ask-claude` (Hermes on Nexus, port 8765), the same one DeskGhost and HomeGhost use. Optional fallbacks under Advanced in Systems: an Ollama URL, and a Claude API key.
3. **Memory (Obsidian vault)**: on Nexus, run the vault service from this repo:
   ```
   git clone https://github.com/Jondude1/Life-OS.git ~/Life-OS
   LIFEOS_VAULT=/path/to/your/vault bash ~/Life-OS/nexus/install.sh
   ```
   It listens on port 8766, lets in your own devices on the tailnet (the same Tailscale login as Nexus) with no token, writes only inside the vault's `Life OS/` folder, and searches the whole vault so Atlas can recall things. Then tap "Test the link" and "Sync vault now" in Systems. Every chat line also lands in the vault's `Atlas/Daily/` notes through the ATLAS server.
4. **Calendar**: allow calendar access. Life OS reads and writes the Google Calendar already synced on the phone; no extra sign-in.
5. **Home Assistant** (optional): in Systems, tap "Connect Home Assistant" and sign in once the usual way. The sign-in is kept on Nexus (`~/.config/lifeos/home-assistant.json`, readable only by you) and the phone reaches the house through the vault service. A long-lived token under Advanced still works if you prefer it.
6. **Google Tasks** (optional; tasks stay on the phone until this is done): in Google Cloud Console, in any project, enable the **Google Tasks API**, set up the OAuth consent screen (External, add yourself as a test user), then create an **OAuth client ID → Android** with package `com.jondude.lifeos` and SHA-1 `B7:82:92:D7:22:20:B0:D0:A2:1C:E1:A1:CC:35:39:C2:1E:E3:4F:F1`. Then tap "Connect Google Tasks" in Setup.

## Vault layout

```
Life OS/
  Career/Compass.md        what gives you energy, what drains you, Atlas's picture
  Career/Roles.md          roles you're weighing, by status
  Career/Weekly steps.md   one small step a week
  Career/People.md         your job-search network and follow-ups
  Ideas.md                 ideas inbox
  Notes/<title>.md         notes with summaries
  Journal/<date>.md        evening check-ins and Atlas's journal lines
  Atlas memory.md          things you asked Atlas to remember
  Goals.md                 goals by area with milestones
  Habits.md                habits with streaks
  Days/<date>.md           top three, habits done, mood, journal and wins
  Reviews/<week>.md        weekly reviews
  Research/<title>.md      research reports, with their sources
  .backup/                 daily and weekly copies of the phone's data (hidden in Obsidian)
```

## Build

GitHub Actions (`.github/workflows/build.yml`) runs the unit tests, builds the release APK signed with the permanent key in `keystore/`, and publishes `LifeOS-v1.0.<run>.apk` as the latest release. The repo has to stay public for the in-app updater to see releases.

Fonts: Rajdhani and Space Mono, both under the SIL Open Font License 1.1 (see FONT-LICENSE.txt).
