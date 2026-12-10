package com.jondude.lifeos.core

import com.jondude.lifeos.brain.VaultSync
import kotlinx.coroutines.flow.MutableStateFlow

/** The shared operations on goals, habits, journal and today's top three, used by the Life tab and by Atlas alike. */
object LifeOps {
    /** Which Life view to show; set by Atlas, notifications and shortcuts. */
    val openView = MutableStateFlow<String?>(null)

    fun setTop3(items: List<String>) {
        val prev = Store.big3Today()
        val clean = items.map { it.trim() }.filter { it.isNotBlank() }.take(3)
        val done = clean.map { t -> prev.items.indexOfFirst { it.equals(t, true) }.let { i -> i >= 0 && prev.isDone(i) } }
        Store.big3.upsert(Big3(Store.today(), clean, done))
        VaultSync.day(Store.today())
    }

    fun toggleTop3(i: Int, value: Boolean? = null) {
        val b = Store.big3Today()
        if (i !in b.items.indices) return
        val done = b.items.indices.map { k -> if (k == i) value ?: !b.isDone(k) else b.isDone(k) }
        Store.big3.upsert(b.copy(done = done))
        VaultSync.day(Store.today())
    }

    fun checkTop3(item: String): Boolean {
        val b = Store.big3Today()
        val i = b.items.indexOf(LifeLogic.match(b.items, item) { it } ?: return false)
        toggleTop3(i, true); return true
    }

    fun addGoal(title: String, area: String, horizon: String, why: String, milestones: List<String>): Goal {
        val g = Goal(title = title.trim(), area = Areas.normalize(area), horizon = horizon.ifBlank { "quarter" }.lowercase()
            .let { if (it in setOf("year", "quarter", "month")) it else "quarter" }, why = why.trim(),
            milestones = milestones.map { it.trim() }.filter { it.isNotBlank() }.map { Milestone(it) })
        Store.goals.add(g); VaultSync.goals(); return g
    }

    fun saveGoal(g: Goal) { Store.goals.upsert(g.copy(updated = System.currentTimeMillis())); VaultSync.goals() }

    fun toggleMilestone(g: Goal, i: Int) {
        val ms = g.milestones.mapIndexed { k, m -> if (k == i) m.copy(done = !m.done) else m }
        val status = if (ms.isNotEmpty() && ms.all { it.done }) "done" else if (g.status == "done") "active" else g.status
        saveGoal(g.copy(milestones = ms, status = status))
    }

    fun addHabit(name: String, area: String): Habit {
        LifeLogic.match(Store.habits.all.filter { !it.archived }, name) { it.name }?.takeIf { it.name.equals(name.trim(), true) }?.let { return it }
        val h = Habit(name = name.trim(), area = Areas.normalize(area.ifBlank { "Health" }))
        Store.habits.add(h); VaultSync.habits(); return h
    }

    fun toggleHabit(h: Habit, day: String = Store.today()) {
        Store.habits.upsert(LifeLogic.toggle(h, day)); VaultSync.habits(); VaultSync.day(day)
    }

    fun checkHabit(name: String): Habit? {
        val h = LifeLogic.match(Store.habits.all.filter { !it.archived }, name) { it.name } ?: return null
        if (Store.today() !in h.days) toggleHabit(h)
        return h
    }

    fun saveJournal(j: Journal) { Store.journal.upsert(j.copy(updated = System.currentTimeMillis())); VaultSync.day(j.day) }

    fun journalLine(text: String, mood: Int) {
        val j = Store.journalToday()
        val t = text.trim()
        saveJournal(j.copy(mood = if (mood in 1..5) mood else j.mood,
            text = if (t.isBlank()) j.text else listOf(j.text.trim(), t).filter { it.isNotBlank() }.joinToString("\n")))
    }

    fun addWin(text: String) {
        val j = Store.journalToday()
        if (text.isNotBlank()) saveJournal(j.copy(wins = j.wins + text.trim()))
    }

    fun saveReview(r: Review) { Store.reviews.upsert(r); VaultSync.review(r) }

    /** The full picture for Atlas's life lookup. */
    fun describe(): String = buildString {
        val today = Store.today()
        val goals = Store.goals.all
        append("GOALS\n")
        if (goals.isEmpty()) append("- none yet\n")
        goals.sortedBy { it.status != "active" }.forEach { g ->
            append("- ${g.title} [${g.area}, ${g.horizon}, ${g.status}, ${(g.progress * 100).toInt()}%]${if (g.why.isNotBlank()) " why: ${g.why}" else ""}\n")
            g.milestones.forEach { append("    [${if (it.done) "x" else " "}] ${it.text}\n") }
        }
        append("\nHABITS\n")
        val hs = Store.habits.all.filter { !it.archived }
        if (hs.isEmpty()) append("- none yet\n")
        hs.forEach { h -> append("- ${h.name} [${h.area}] streak ${LifeLogic.streak(h, today)}, best ${LifeLogic.best(h)}, last 7: ${LifeLogic.lastDays(h, 7, today).joinToString("") { if (it) "x" else "." }}\n") }
        append("\nJOURNAL, LAST 7 DAYS\n")
        val js = Store.journal.all.sortedByDescending { it.day }.take(7)
        if (js.isEmpty()) append("- nothing yet\n")
        js.forEach { j -> append("- ${j.day}${if (j.mood > 0) " mood ${j.mood}/5" else ""}: ${j.text.replace('\n', ' ').take(240)}${if (j.wins.isNotEmpty()) " | wins: ${j.wins.joinToString("; ")}" else ""}\n") }
        val b = Store.big3Today()
        append("\nTODAY'S TOP THREE: ${if (b.items.isEmpty()) "not set" else b.items.mapIndexed { i, s -> (if (b.isDone(i)) "[x] " else "[ ] ") + s }.joinToString("; ")}\n")
        Store.lastReview()?.let { r ->
            append("\nLAST WEEKLY REVIEW (${r.week})\n")
            if (r.ratings.isNotEmpty()) append("Ratings: " + r.ratings.entries.joinToString(", ") { "${it.key} ${it.value}/5" } + "\n")
            if (r.wins.isNotBlank()) append("Wins: ${r.wins.take(400)}\n")
            if (r.drains.isNotBlank()) append("Drains: ${r.drains.take(400)}\n")
            if (r.focus.isNotEmpty()) append("Focus: ${r.focus.joinToString("; ")}\n")
        }
    }
}
