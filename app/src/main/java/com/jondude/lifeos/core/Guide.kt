package com.jondude.lifeos.core

/**
 * The guided tour: an opt-in walk through the app, one small step at a time, for as long as Jon wants it.
 * It's on or off (Systems, the front door, or by asking Atlas), it remembers where he got to, and a step
 * finishes itself when he actually does the thing, so it never asks him to do something twice.
 */
data class GuideStep(
    val id: String,
    val title: String,
    val body: String,
    /** What the Try button does: "ask:<text>" sends it through the front door, "open:<screen>", "life:<view>", "face:<need>", "checkin", "talk". */
    val tryIt: String = "",
    val tryLabel: String = "Show me",
)

/** What the guide can see, so a step counts as done when Jon has done it on his own. */
data class GuideSeen(
    val asked: Boolean = false,
    val faces: Int = 0,
    val pinnedFaces: Int = 0,
    val top3: Boolean = false,
    val habits: Int = 0,
    val goals: Int = 0,
    val people: Int = 0,
    val journalToday: Boolean = false,
    val backedUp: Boolean = false,
)

object Guide {
    val STEPS = listOf(
        GuideStep("door", "Start with what you need",
            "Core opens to one question: what do you need? Type it or tap the mic and say it however you like. Say \"Life\", \"Career\", \"Hub\" or \"settings\" and that screen opens. " +
                "Quick questions get an answer. Bigger jobs get a face built around them.",
            "ask:What can you do for me today?", "Try a question"),
        GuideStep("face", "Faces are made for the moment",
            "Ask for something with parts, like \"plan my day\" or \"prep me for an interview\", and Atlas builds a face for it: " +
                "live pieces of your real day, things to tick, notes, and buttons that act. Try one now.",
            "face:Plan my day", "Build a face"),
        GuideStep("pin", "Keep the faces you use",
            "Every face is kept in your library. Open one, Life and Career included, and tap \"Pin to Core\" to keep it on the front page. Or let it go: a face you don't keep costs nothing.",
            "face:Plan my day", "Open a face"),
        GuideStep("recall", "Bring one back by asking",
            "Say \"bring back the trip board\" or \"open the interview one\" and it comes straight back, with everything you put in it.",
            "ask:Bring back the Today one", "Bring one back"),
        GuideStep("top3", "Pick today's top three",
            "Three small things that would make today count. Tick them off on the Life screen as you go, or just tell Atlas \"done with the report\".",
            "life:today", "Open Today"),
        GuideStep("habits", "Track a habit or two",
            "Add a habit on the Life screen, then tick it when you do it, or just say \"I went for a walk\". Streaks show on the habit.",
            "life:habits", "Open Habits"),
        GuideStep("goals", "Give a goal some milestones",
            "Goals sit by life area with small milestones under each. Ask Atlas to break one down for you.",
            "life:goals", "Open Goals"),
        GuideStep("people", "Keep in touch with people",
            "In Career, add someone you want to stay in touch with. Atlas reminds you when a follow-up is due and can draft a note you send yourself.",
            "open:career", "Open Career"),
        GuideStep("checkin", "Close the day with a check-in",
            "In the evening Atlas asks how the day went. It already knows your top three and habits, so you just add the human parts.",
            "checkin", "Do a check-in"),
        GuideStep("voice", "Talk instead of typing",
            "Tap the reactor to talk, turn on the wake word in Systems to say \"Atlas\", or long-press the app icon for shortcuts.",
            "talk", "Talk now"),
        GuideStep("backup", "Your life stays yours",
            "Everything is written to your Obsidian vault as plain files, and a backup goes there every day. Systems (the cog on Core) has backup and restore.",
            "open:systems", "Open Systems"),
    )

    fun index(id: String): Int = STEPS.indexOfFirst { it.id == id }.coerceAtLeast(0)

    /** Whether Jon has already done what this step teaches. */
    fun done(step: GuideStep, s: GuideSeen): Boolean = when (step.id) {
        "door" -> s.asked
        "face" -> s.faces > 0
        "pin" -> s.pinnedFaces > 0
        "top3" -> s.top3
        "habits" -> s.habits > 0
        "goals" -> s.goals > 0
        "people" -> s.people > 0
        "checkin" -> s.journalToday
        "backup" -> s.backedUp
        else -> false
    }

    /**
     * The step to show: the first one from [from] on that isn't done yet and wasn't skipped.
     * Null when he's been through them all.
     */
    fun current(from: Int, skipped: Set<String>, s: GuideSeen): GuideStep? =
        STEPS.drop(from.coerceIn(0, STEPS.size)).firstOrNull { it.id !in skipped && !done(it, s) }

    fun progress(from: Int, skipped: Set<String>, s: GuideSeen): Pair<Int, Int> {
        val left = STEPS.drop(from.coerceIn(0, STEPS.size)).count { it.id !in skipped && !done(it, s) }
        return (STEPS.size - left) to STEPS.size
    }

    /** What Atlas knows about the guide, so "how do I…" and "turn the tutorial off" work in conversation. */
    fun context(on: Boolean, step: GuideStep?): String =
        if (!on) "\nThe guided tour is off. If Jon seems lost or asks how to use the app, offer to turn it on (guide {on:true}).\n"
        else "\nThe guided tour is on" + (step?.let { " and on the step \"${it.title}\"" } ?: ", finished") +
            ". Help him with that step if he asks; guide {on:false} turns it off.\n"
}
