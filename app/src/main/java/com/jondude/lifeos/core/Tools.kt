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
        "open_loops", "systems", "home_state", "phone_status", "memory",
    )
    val GREEN = setOf(
        "add_idea", "add_note", "log_energy", "add_role", "set_step", "remember", "vault_note",
        "open", "navigate", "set_timer", "set_alarm", "media", "flashlight", "remind", "research", "home",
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
        "research" -> "Research job: ${a.optString("topic")}"
        "home" -> "Home: ${a.optString("command")}"
        "add_event" -> "Add to calendar: ${a.optString("title")} at ${a.optString("start").replace('T', ' ')}"
        "add_task" -> "Add task: ${a.optString("title")}" + a.optString("due").let { if (it.isBlank()) "" else " (due $it)" }
        "complete_task" -> "Mark task done: ${a.optString("title")}"
        "text" -> "Text ${a.optString("to")}: \"${a.optString("message")}\" (opens Messages, you press Send)"
        "call" -> "Call ${a.optString("to")} (opens the dialer, you press Call)"
        "email" -> "Email ${a.optString("to")}: ${a.optString("subject")} (opens your mail app, you press Send)"
        "hermes_job" -> "Hand to Hermes: ${a.optString("task").take(140)}"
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
research {topic} - Hermes researches it in the background; you'll report back when it lands
home {command} - Home Assistant in plain words ("turn off the office lights"). Locks, doors and alarms wait for his tap.

WAIT FOR JON'S TAP (put them up and say they're ready for his OK):
add_event {title, start: "YYYY-MM-DDTHH:MM", minutes}; add_task {title, due: "YYYY-MM-DD" or ""}; complete_task {title}
text {to, message}; call {to}; email {to, subject, body} - these only open the composer or dialer, Jon presses Send or Call
hermes_job {task} - hand a bigger multi-step job to Hermes on Nexus

You never buy anything, move money, sign anything or change account settings. Say so if asked.
Be proactive within these: if Jon says "I'm heading to the office", offer directions; if he mentions something that gave him energy or drained him, log it without asking; if a question needs his calendar or vault, look it up instead of guessing.
""".trim()
}
