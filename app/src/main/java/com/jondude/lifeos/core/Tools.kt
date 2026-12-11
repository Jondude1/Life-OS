package com.jondude.lifeos.core

import org.json.JSONObject

/**
 * Everything Atlas can do, and how much freedom it has with each.
 *
 *  - SENSE: looks something up. Runs at once; the answer goes back to Atlas before it replies.
 *  - GREEN: acts at once. It's Jon's own stuff or a harmless phone action, and it can be undone or simply closed.
 *  - AMBER: waits for Jon's tap (calendar, tasks, messages, calls, Hermes jobs, risky home commands).
 *    Messages and calls only open the composer or dialer: Jon still presses Send or Call himself.
 *  - RED: never done. Anything not listed, including buying and payments.
 */
object Tools {
    val SENSE = setOf(
        "agenda", "tasks", "weather", "vault_search", "ask_vault", "ask_hub", "catch_me_up",
        "open_loops", "systems", "home_state", "phone_status", "memory", "made", "read_made", "life", "people", "records",
    )
    val GREEN = setOf(
        "add_idea", "add_note", "log_energy", "add_role", "set_step", "remember", "vault_note",
        "open", "navigate", "set_timer", "set_alarm", "media", "flashlight", "remind", "research", "home",
        "make", "show_made", "pin_face", "open_screen", "guide",
        "set_top3", "done_top3", "add_goal", "goal_progress", "add_habit", "check_habit", "journal", "add_win", "open_life", "add_person", "log_contact",
        "make_collection", "add_record", "update_record", "delete_record", "offer_face",
    )
    val AMBER = setOf("add_event", "add_task", "complete_task", "text", "call", "email", "hermes_job")

    /** Home commands that touch locks, doors or alarms always wait for a tap, even though lights don't. */
    private val RISKY_HOME = Regex("\\b(lock|unlock|door|garage|gate|alarm|security|arm|disarm|oven|stove|heater)\\b", RegexOption.IGNORE_CASE)

    fun isSense(type: String) = type in SENSE

    fun zone(type: String, args: JSONObject = JSONObject()): String = when {
        type in SENSE -> "sense"
        type == "home" && RISKY_HOME.containsMatchIn(args.optString("command")) -> "amber"
        type in GREEN -> "green"
        type in AMBER -> "amber"
        else -> "red"
    }

    /** The short system code shown in the activity feed, e.g. CALENDAR.QUERY. */
    fun code(type: String): String = when (type) {
        "agenda" -> "CALENDAR.QUERY"
        "tasks" -> "TASKS.QUERY"
        "weather" -> "WEATHER.SCAN"
        "vault_search" -> "VAULT.SEARCH"
        "ask_vault" -> "VAULT.ASK"
        "ask_hub" -> "HUB.ASK"
        "catch_me_up" -> "HUB.DIGEST"
        "open_loops" -> "HUB.LOOPS"
        "systems" -> "SYS.DIAG"
        "home_state" -> "HOME.SCAN"
        "phone_status" -> "DEVICE.STATUS"
        "memory" -> "MEMORY.READ"
        "made" -> "WORKSHOP.LIST"
        "read_made" -> "WORKSHOP.READ"
        "make" -> "WORKSHOP.BUILD"
        "show_made" -> "WORKSHOP.OPEN"
        "pin_face" -> "FACE.PIN"
        "open_screen" -> "FACE.OPEN"
        "guide" -> "GUIDE.SET"
        "add_idea" -> "IDEAS.WRITE"
        "add_note" -> "NOTES.WRITE"
        "log_energy" -> "COMPASS.LOG"
        "add_role" -> "ROLES.WRITE"
        "set_step" -> "CAREER.STEP"
        "remember" -> "MEMORY.WRITE"
        "vault_note" -> "VAULT.WRITE"
        "open" -> "DEVICE.LAUNCH"
        "navigate" -> "NAV.ROUTE"
        "set_timer" -> "TIMER.SET"
        "set_alarm" -> "ALARM.SET"
        "media" -> "MEDIA.CTRL"
        "flashlight" -> "DEVICE.TORCH"
        "remind" -> "REMINDER.SET"
        "research" -> "HERMES.RESEARCH"
        "home" -> "HOME.EXEC"
        "add_event" -> "CALENDAR.WRITE"
        "add_task" -> "TASKS.WRITE"
        "complete_task" -> "TASKS.CLOSE"
        "text" -> "COMMS.SMS"
        "call" -> "COMMS.CALL"
        "email" -> "COMMS.MAIL"
        "hermes_job" -> "HERMES.JOB"
        "life" -> "LIFE.READ"
        "set_top3" -> "TODAY.TOP3"
        "done_top3" -> "TODAY.CHECK"
        "add_goal" -> "GOALS.WRITE"
        "goal_progress" -> "GOALS.PROGRESS"
        "add_habit" -> "HABITS.WRITE"
        "check_habit" -> "HABITS.CHECK"
        "journal" -> "JOURNAL.WRITE"
        "add_win" -> "JOURNAL.WIN"
        "open_life" -> "LIFE.OPEN"
        "people" -> "PEOPLE.READ"
        "add_person" -> "PEOPLE.WRITE"
        "log_contact" -> "PEOPLE.TOUCH"
        "records" -> "RECORDS.READ"
        "make_collection" -> "RECORDS.NEW"
        "add_record" -> "RECORDS.WRITE"
        "update_record" -> "RECORDS.EDIT"
        "delete_record" -> "RECORDS.DELETE"
        "offer_face" -> "FACE.OFFER"
        else -> "DENIED." + type.uppercase().take(12)
    }

    /** A plain sentence for the digest and the confirm cards. */
    fun label(type: String, a: JSONObject): String = when (type) {
        "add_idea" -> "Saved idea: ${a.optString("text")}"
        "add_note" -> "Saved note: ${a.optString("title")}"
        "log_energy" -> (if (a.optString("kind") == "drain") "Logged a drain: " else "Logged an energy boost: ") + a.optString("text")
        "add_role" -> "Added role: ${a.optString("title")}" + a.optString("company").let { if (it.isBlank()) "" else " at $it" }
        "set_step" -> "Set this week's step: ${a.optString("text")}"
        "remember" -> "Remembered: ${a.optString("fact")}"
        "vault_note" -> "Wrote to today's vault journal: ${a.optString("text").take(80)}"
        "open" -> "Opened ${a.optString("target")}"
        "navigate" -> "Started directions to ${a.optString("destination")}"
        "set_timer" -> "Timer: ${a.optInt("minutes", 0)} min" + a.optString("label").let { if (it.isBlank()) "" else " ($it)" }
        "set_alarm" -> "Alarm at %d:%02d".format(a.optInt("hour", 7), a.optInt("minute", 0)) +
            a.optString("label").let { if (it.isBlank()) "" else " ($it)" }
        "media" -> "Media: ${a.optString("action")}"
        "flashlight" -> "Flashlight " + if (a.optBoolean("on", true)) "on" else "off"
        "remind" -> "Reminder at ${a.optString("at").replace('T', ' ')}: ${a.optString("text")}"
        "research" -> "Research: ${a.optString("topic")}"
        "home" -> "Home: ${a.optString("command")}"
        "add_event" -> "Add to calendar: ${a.optString("title")} at ${a.optString("start").replace('T', ' ')}"
        "add_task" -> "Add task: ${a.optString("title")}" + a.optString("due").let { if (it.isBlank()) "" else " (due $it)" }
        "complete_task" -> "Mark task done: ${a.optString("title")}"
        "text" -> "Text ${a.optString("to")}: \"${a.optString("message")}\" (opens Messages, you press Send)"
        "call" -> "Call ${a.optString("to")} (opens the dialer, you press Call)"
        "email" -> "Email ${a.optString("to")}: ${a.optString("subject")} (opens your mail app, you press Send)"
        "hermes_job" -> "Hand to Hermes: ${a.optString("task").take(140)}"
        "make" -> (if (a.optString("replaces").isNotBlank()) "Updated" else if (a.optString("request").isNotBlank()) "Building" else "Made") +
            " ${com.jondude.lifeos.make.Kind.noun(com.jondude.lifeos.make.Specs.kindOf(a.optString("kind"), a))}: ${a.optString("title").ifBlank { a.optString("replaces") }}"
        "show_made" -> "Brought up: ${a.optString("title")}"
        "pin_face" -> (if (a.optBoolean("pinned", true)) "Pinned to Core: " else "Unpinned: ") + a.optString("title")
        "open_screen" -> "Opened " + com.jondude.lifeos.make.Face.screenTitle(com.jondude.lifeos.make.Face.screenName(a.optString("name")) ?: a.optString("name"))
        "guide" -> if (a.optBoolean("on", true)) "Turned the guided tour on" else "Turned the guided tour off"
        "set_top3" -> "Today's top three: " + (a.optJSONArray("items")?.let { arr -> (0 until arr.length()).joinToString("; ") { arr.optString(it) } } ?: "")
        "done_top3" -> "Ticked off: ${a.optString("item")}"
        "add_goal" -> "New goal: ${a.optString("title")}"
        "goal_progress" -> "Goal progress: ${a.optString("goal")}" + a.optString("milestone").let { if (it.isBlank()) "" else ", $it" }
        "add_habit" -> "New habit: ${a.optString("name")}"
        "check_habit" -> "Habit done today: ${a.optString("name")}"
        "journal" -> "Journal" + (if (a.optInt("mood") > 0) " (mood ${a.optInt("mood")}/5)" else "") + ": ${a.optString("text").take(80)}"
        "add_win" -> "Win logged: ${a.optString("text")}"
        "open_life" -> "Opened ${a.optString("view", "Life")}"
        "add_person" -> "Added to your people: ${a.optString("name")}" + a.optString("company").let { if (it.isBlank()) "" else " ($it)" }
        "log_contact" -> "Talked with ${a.optString("name")}" + a.optString("next").let { if (it.isBlank()) "" else ", follow up $it" }
        "make_collection" -> "New collection: ${a.optString("title").ifBlank { a.optString("name") }}"
        "add_record" -> "Added a record to ${a.optString("collection")}"
        "update_record" -> "Changed a record in ${a.optString("collection")}"
        "delete_record" -> "Removed a record from ${a.optString("collection")}"
        "offer_face" -> "Offered a face: ${a.optString("need").take(80)}"
        else -> "Asked to ${type.replace('_', ' ')}, which Atlas won't do"
    }

    /** The part of the system prompt that teaches Atlas its abilities. */
    fun guide(): String = """
You have arms and legs, not just a voice. To use an ability, put one line per action at the very END of your reply, exactly like:
ACTION {"type":"agenda","day_offset":0}

LOOK THINGS UP (these run right away and the results come back to you before you answer Jon; when you use one, your reply text can just be a few words like "Checking."):
agenda {day_offset} - his calendar for a day (0 today, 1 tomorrow)
tasks {} - his open tasks
weather {} - conditions and today's forecast where he is
vault_search {query} - search his Obsidian vault
ask_vault {question} - get an answer written from his vault notes
ask_hub {question} - ask the hub on Nexus about anything his apps and systems reported (deliveries, builds, house events, messages)
catch_me_up {} - what he missed recently, from the hub
open_loops {} - things he still has to follow up on
systems {} - live status of Nexus, the vault, Home Assistant and the brain
home_state {} - the house right now (who's home, what's on, open or unlocked)
phone_status {} - battery, network, next alarm
memory {} - the facts you've been asked to remember
life {} - his goals with every milestone, habits with streaks, the last week of journal and moods, and his last weekly review
people {} - everyone in his job-search network with notes, when they last talked and when to follow up

DO THINGS (these happen at once and can be undone or closed):
add_idea {text}; add_note {title, text}; log_energy {kind: "energy" or "drain", text}; add_role {title, company, notes}; set_step {text}
remember {fact} - a lasting fact about Jon he told you
vault_note {text} - a line in today's Life OS journal in his vault
open {target} - an app by name, a website, or a settings screen (wifi, bluetooth, battery)
navigate {destination} - start directions in Maps
set_timer {minutes, label}; set_alarm {hour (0-23), minute, label}
media {action: play, pause, next, previous, volume_up, volume_down}
flashlight {on: true or false}
remind {text, at: "YYYY-MM-DDTHH:MM"} - a notification from you at that time
research {topic} - opens a Research face at once: Jon watches Hermes on Nexus plan, search and read (sources counted), then the face becomes a visual report with key points, charts, pictures and tap-to-open sources. Use it for look-it-up work (research, look into, find out about, compare); answer plain questions yourself. A follow-up on an open report is asked on the face itself
home {command} - Home Assistant in plain words ("turn off the office lights"). Locks, doors and alarms wait for his tap.

LIFE (his goals, habits, journal and today's top three; you see a summary of them below every turn):
set_top3 {items: ["...", "...", "..."]} - today's three most important things; offer to set them when he plans his day, and keep them small and concrete
done_top3 {item} - tick one off when he says it's done
add_goal {title, area, horizon: "year"|"quarter"|"month", why, milestones: ["...", ...]} - areas: Career, Work, Health, Home, Family, Money, Learning, Fun. Break every goal into 3-6 concrete milestones
goal_progress {goal, milestone, done: true} - tick a milestone; or {goal, status: "done"|"paused"|"active"}; or {goal, add: "new milestone"}
add_habit {name, area}; check_habit {name} - tick a habit for today when he says he did it ("went for a run" ticks a running habit)
journal {mood: 1-5, text} - today's journal line; log his mood when he tells you how the day felt
add_win {text} - a win for today, big or small; log wins without asking when he mentions one
open_life {view: "today"|"goals"|"habits"|"journal"|"review"} - bring up that part of the Life screen, e.g. to start the weekly review

PEOPLE (his job-search network: contacts, mentors, people in roles he's curious about; the best leads usually come from talking to people):
add_person {name, role, company, how, notes, follow_up: "YYYY-MM-DD" or ""} - someone he mentions wanting to stay in touch with or learn from
log_contact {name, note, next: "YYYY-MM-DD" or ""} - after he talks with someone: what they talked about and when to follow up (default three weeks out)
Offer to draft a short note when a follow-up is due. Drafts go to him to send himself.

WAIT FOR JON'S TAP (put them up and say they're ready for his OK):
add_event {title, start: "YYYY-MM-DDTHH:MM", minutes}; add_task {title, due: "YYYY-MM-DD" or ""}; complete_task {title}
text {to, message}; call {to}; email {to, subject, body} - these only open the composer or dialer, Jon presses Send or Call
hermes_job {task} - hand a bigger multi-step job to Hermes on Nexus

MAKE THINGS AND SHOW THEM (Jon's workshop; whatever you make opens on his screen right away and is kept in his Made library and vault):
make {kind, title, ...content} - kinds and their content:
  sheet: ${com.jondude.lifeos.make.Specs.format("sheet")}
  chart: ${com.jondude.lifeos.make.Specs.format("chart")}
  doc: ${com.jondude.lifeos.make.Specs.format("doc")}
  checklist: ${com.jondude.lifeos.make.Specs.format("checklist")}
  page: ${com.jondude.lifeos.make.Specs.format("page")}
  model: ${com.jondude.lifeos.make.Specs.format("model")}
  To change something you made, send make again with "replaces": "<its title>" and the full new content.
  When the content needs research you can't do in this reply (prices, specs, listings, comparisons), send make {kind, title, request: "exactly what to find and how to lay it out"} with no content: Hermes researches it in the background and it pops up when ready. If you already have the facts (from a lookup or what Jon said), put them in directly.
  Pick the kind that shows it best: numbers to compare -> sheet or chart; a plan, report or guide -> doc; things to tick off -> checklist; a physical object -> model; anything interactive or visual that fits none of these (a calculator, timeline, diagram, floor plan, quiz) -> page.
  The JSON may run over many lines. Real data only: never invent prices, specs or facts; say in notes where they came from.
show_made {title} - bring something you made back up on screen
made {} - list what you've made; read_made {title} - read one back before changing or discussing it

FACES (the app is agent-first: a face is the small app of the moment, built around one need and wired to his real data):
  Build one with make {kind:"face", title, need, blocks:[...]}. Block format:
  ${com.jondude.lifeos.make.Face.format()}
  Use live blocks for anything his data already holds (never copy his top three, people or calendar into text). Use checklist for the steps of the job,
  numbers for figures (leave value "" when you don't know it; it shows as unknown, never as zero), scratch for notes he'll type, actions for the next moves.
  An action button either asks you something ("ask") or runs one of your own actions ("do", e.g. {"type":"add_task","title":"..."}); amber actions still wait for his tap.
  Keep a face to 3-8 blocks, most useful first. Before making one, check the faces he already has (in the made list): if one fits, bring it back
  with show_made, or change it with make + replaces, instead of making a near copy.
pin_face {title, pinned: true|false} - keep a face on Core when he asks (Core shows only what he pinned; don't pin on your own)
open_screen {name: "life"|"career"|"hub"|"systems", pin: false} - bring up one of the app's own screens, which are faces too:
  Life (top three, goals, habits, journal, review), Career (energy log, compass, roles, people, this week's step),
  Hub (calendar, tasks, ideas, notes, everything you've made) and Systems (settings). Core has no tabs; these open when asked.
  Core is minimal: the question and his pinned faces. Make a face only when the need in front of him calls for one.
COLLECTIONS (records the app doesn't keep yet, like debts, payouts, parts or care items; kept on the phone and in the vault's Life OS/Collections/):
make_collection {name, title, fields: [{name, type, options}]} - types: text, number, money, date (YYYY-MM-DD), choice (with options), yesno. Up to 12 fields.
  Make one only when a face needs records his data doesn't already hold (never for goals, habits, people, roles, ideas or tasks, which have their own).
add_record {collection, values: {field: value}}; update_record {collection, match: "id or a word in the record", values}; delete_record {collection, match}
records {collection} - read a collection's records (a lookup). Real figures only: a value he hasn't given stays blank, never guessed.
offer_face {need, reason} - when a need keeps coming back across days and no face covers it, offer one: a quiet card on Core says the reason and asks.
  Offer, never build unasked; build it only after he says yes. One offer at a time; don't offer again for something he declined.
guide {on: true|false} - turn the guided tour of the app on or off when he asks; offer it if he seems unsure how something works

You never buy anything, move money, sign anything or change account settings. Say so if asked.
Be proactive within these: if Jon says "I'm heading to the office", offer directions; if he mentions something that gave him energy or drained him, log it without asking; if a question needs his calendar or vault, look it up instead of guessing.
""".trim()
}
