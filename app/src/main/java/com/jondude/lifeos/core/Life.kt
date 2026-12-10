package com.jondude.lifeos.core

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * The life-management layer most "Life OS" systems share: areas of life, goals broken into milestones,
 * daily habits with streaks, a short daily journal with mood and wins, today's top three, and a weekly review.
 * All plain data, free of Android, so the logic runs in unit tests.
 */
object Areas {
    val ALL = listOf("Career", "Work", "Health", "Home", "Family", "Money", "Learning", "Fun")
    fun normalize(s: String): String = ALL.firstOrNull { it.equals(s.trim(), ignoreCase = true) }
        ?: when (s.trim().lowercase()) {
            "job", "jobs", "job search" -> "Career"
            "fitness", "body", "sleep", "wellness" -> "Health"
            "house", "garage", "chores" -> "Home"
            "relationships", "friends", "people", "partner", "kids", "marriage" -> "Family"
            "finance", "finances", "budget" -> "Money"
            "study", "reading", "skills", "books" -> "Learning"
            "hobbies", "games", "play", "projects" -> "Fun"
            else -> if (s.isBlank()) "Career" else "Fun"
        }
}

data class Milestone(val text: String, val done: Boolean = false)

private fun strings(a: JSONArray?): List<String> = if (a == null) emptyList() else (0 until a.length()).map { a.optString(it) }

data class Goal(
    val id: String = newId(),
    val title: String,
    val area: String = "Career",
    /** year, quarter, month */
    val horizon: String = "quarter",
    val why: String = "",
    val milestones: List<Milestone> = emptyList(),
    /** active, done, paused */
    val status: String = "active",
    val due: String = "",
    val created: Long = System.currentTimeMillis(),
    val updated: Long = System.currentTimeMillis(),
) {
    val progress: Float get() = when {
        status == "done" -> 1f
        milestones.isEmpty() -> 0f
        else -> milestones.count { it.done }.toFloat() / milestones.size
    }
    val next: Milestone? get() = milestones.firstOrNull { !it.done }

    fun json(): JSONObject = JSONObject().put("id", id).put("title", title).put("area", area).put("horizon", horizon).put("why", why)
        .put("milestones", JSONArray().apply { milestones.forEach { put(JSONObject().put("text", it.text).put("done", it.done)) } })
        .put("status", status).put("due", due).put("created", created).put("updated", updated)

    companion object {
        fun from(o: JSONObject) = Goal(o.optString("id"), o.optString("title"), o.optString("area", "Career"), o.optString("horizon", "quarter"),
            o.optString("why"), o.optJSONArray("milestones")?.let { a -> (0 until a.length()).map { i ->
                val m = a.optJSONObject(i); if (m != null) Milestone(m.optString("text"), m.optBoolean("done")) else Milestone(a.optString(i)) } } ?: emptyList(),
            o.optString("status", "active"), o.optString("due"), o.optLong("created"), o.optLong("updated"))
    }
}

data class Habit(
    val id: String = newId(),
    val name: String,
    val area: String = "Health",
    /** Days it was done, as day ids (yyyy-MM-dd). */
    val days: List<String> = emptyList(),
    val archived: Boolean = false,
    val created: Long = System.currentTimeMillis(),
) {
    fun json(): JSONObject = JSONObject().put("id", id).put("name", name).put("area", area)
        .put("days", JSONArray(days)).put("archived", archived).put("created", created)
    companion object {
        fun from(o: JSONObject) = Habit(o.optString("id"), o.optString("name"), o.optString("area", "Health"),
            strings(o.optJSONArray("days")), o.optBoolean("archived"), o.optLong("created"))
    }
}

/** One day's journal: mood 1-5 (0 = not set), a few lines, and the day's wins. */
data class Journal(
    val day: String,
    val mood: Int = 0,
    val text: String = "",
    val wins: List<String> = emptyList(),
    val updated: Long = System.currentTimeMillis(),
) {
    fun json(): JSONObject = JSONObject().put("day", day).put("mood", mood).put("text", text).put("wins", JSONArray(wins)).put("updated", updated)
    companion object {
        fun from(o: JSONObject) = Journal(o.optString("day"), o.optInt("mood"), o.optString("text"), strings(o.optJSONArray("wins")), o.optLong("updated"))
    }
}

/** Today's top three. */
data class Big3(val day: String, val items: List<String> = emptyList(), val done: List<Boolean> = emptyList()) {
    fun isDone(i: Int) = done.getOrElse(i) { false }
    fun json(): JSONObject = JSONObject().put("day", day).put("items", JSONArray(items)).put("done", JSONArray(done))
    companion object {
        fun from(o: JSONObject) = Big3(o.optString("day"), strings(o.optJSONArray("items")),
            o.optJSONArray("done")?.let { a -> (0 until a.length()).map { a.optBoolean(it) } } ?: emptyList())
    }
}

/** The weekly review: how each area of life felt (1-5), wins, what drained, and next week's three focus points. */
data class Review(
    val week: String,
    val ratings: Map<String, Int> = emptyMap(),
    val wins: String = "",
    val drains: String = "",
    val focus: List<String> = emptyList(),
    val summary: String = "",
    val created: Long = System.currentTimeMillis(),
) {
    fun json(): JSONObject = JSONObject().put("week", week).put("ratings", JSONObject().apply { ratings.forEach { (k, v) -> put(k, v) } })
        .put("wins", wins).put("drains", drains).put("focus", JSONArray(focus)).put("summary", summary).put("created", created)
    companion object {
        fun from(o: JSONObject) = Review(o.optString("week"),
            o.optJSONObject("ratings")?.let { r -> r.keys().asSequence().associateWith { r.optInt(it) } } ?: emptyMap(),
            o.optString("wins"), o.optString("drains"), strings(o.optJSONArray("focus")), o.optString("summary"), o.optLong("created"))
    }
}

object LifeLogic {
    private fun day(ms: Long) = Logic.dayId(ms)
    private fun shift(dayId: String, by: Int): String {
        val c = Calendar.getInstance().apply {
            time = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dayId) ?: Date(); add(Calendar.DAY_OF_YEAR, by)
        }
        return day(c.timeInMillis)
    }

    /** Days in a row ending today (or yesterday, when today isn't ticked yet, so a streak doesn't look broken before evening). */
    fun streak(h: Habit, today: String = day(System.currentTimeMillis())): Int {
        val set = h.days.toSet()
        var d = if (today in set) today else shift(today, -1)
        var n = 0
        while (d in set) { n++; d = shift(d, -1) }
        return n
    }

    fun best(h: Habit): Int {
        val sorted = h.days.toSortedSet().toList()
        var best = 0; var run = 0; var prev: String? = null
        for (d in sorted) { run = if (prev != null && shift(prev, 1) == d) run + 1 else 1; best = maxOf(best, run); prev = d }
        return best
    }

    /** The last [n] days, oldest first, as done or not. */
    fun lastDays(h: Habit, n: Int = 7, today: String = day(System.currentTimeMillis())): List<Boolean> {
        val set = h.days.toSet()
        return (n - 1 downTo 0).map { shift(today, -it) in set }
    }

    fun toggle(h: Habit, dayId: String): Habit = h.copy(days = if (dayId in h.days) h.days - dayId else (h.days + dayId).distinct().sorted())

    /** Day ids from Monday to Sunday of the week holding [ms]. */
    fun weekDays(ms: Long): List<String> {
        val c = Calendar.getInstance(Locale.US).apply { firstDayOfWeek = Calendar.MONDAY; timeInMillis = ms }
        val dow = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7 // Monday = 0
        c.add(Calendar.DAY_OF_YEAR, -dow)
        return (0 until 7).map { day(c.timeInMillis).also { c.add(Calendar.DAY_OF_YEAR, 1) } }
    }

    /** Average rating per area across the given reviews, for the balance wheel. */
    fun balance(reviews: List<Review>): Map<String, Float> =
        Areas.ALL.associateWith { a -> reviews.mapNotNull { it.ratings[a]?.takeIf { v -> v > 0 } }.let { if (it.isEmpty()) 0f else it.average().toFloat() } }

    /** Finds a goal or habit by a loose name: exact, then starts-with, then contains. */
    fun <T> match(items: List<T>, q: String, name: (T) -> String): T? {
        val k = q.trim().lowercase()
        if (k.isEmpty()) return null
        return items.firstOrNull { name(it).lowercase() == k } ?: items.firstOrNull { name(it).lowercase().startsWith(k) }
            ?: items.firstOrNull { name(it).lowercase().contains(k) } ?: items.firstOrNull { k.contains(name(it).lowercase()) }
    }

    fun goalsMarkdown(goals: List<Goal>): String = buildString {
        append("# Goals\n\nKept by Atlas in Life OS. Each goal is broken into milestones; progress is milestones done.\n")
        Areas.ALL.forEach { area ->
            val g = goals.filter { it.area == area && it.status != "dropped" }
            if (g.isEmpty()) return@forEach
            append("\n## $area\n")
            g.sortedBy { it.status != "active" }.forEach { goal ->
                append("\n### ${goal.title}  (${goal.horizon}, ${(goal.progress * 100).toInt()}%${if (goal.status != "active") ", ${goal.status}" else ""})\n")
                if (goal.why.isNotBlank()) append("_Why: ${goal.why}_\n")
                goal.milestones.forEach { append("- [${if (it.done) "x" else " "}] ${it.text}\n") }
            }
        }
    }

    fun habitsMarkdown(habits: List<Habit>, today: String = day(System.currentTimeMillis())): String = buildString {
        append("# Habits\n\n| Habit | Area | Streak | Best | Last 7 days |\n|---|---|---|---|---|\n")
        habits.filter { !it.archived }.forEach { h ->
            append("| ${h.name} | ${h.area} | ${streak(h, today)} | ${best(h)} | ${lastDays(h, 7, today).joinToString("") { if (it) "●" else "○" }} |\n")
        }
    }

    fun journalMarkdown(j: Journal): String = buildString {
        append("# Journal ${j.day}\n\n")
        if (j.mood > 0) append("Mood: ${"●".repeat(j.mood)}${"○".repeat(5 - j.mood)} (${j.mood}/5)\n\n")
        if (j.text.isNotBlank()) append(j.text.trim()).append("\n\n")
        if (j.wins.isNotEmpty()) { append("## Wins\n\n"); j.wins.forEach { append("- $it\n") } }
    }

    fun reviewMarkdown(r: Review): String = buildString {
        append("# Weekly review ${r.week}\n\n")
        if (r.summary.isNotBlank()) append(r.summary.trim()).append("\n\n")
        if (r.ratings.isNotEmpty()) {
            append("## How each area felt\n\n")
            Areas.ALL.forEach { a -> r.ratings[a]?.takeIf { it > 0 }?.let { append("- $a: $it/5\n") } }
            append("\n")
        }
        if (r.wins.isNotBlank()) append("## Wins\n\n${r.wins.trim()}\n\n")
        if (r.drains.isNotBlank()) append("## What drained me\n\n${r.drains.trim()}\n\n")
        if (r.focus.isNotEmpty()) { append("## Next week's focus\n\n"); r.focus.forEachIndexed { i, f -> append("${i + 1}. $f\n") } }
    }

    /** The short picture Atlas gets every turn. */
    fun context(goals: List<Goal>, habits: List<Habit>, big3: Big3?, journal: Journal?, review: Review?, today: String): String = buildString {
        val active = goals.filter { it.status == "active" }
        if (big3 != null && big3.items.isNotEmpty())
            append("Today's top three: " + big3.items.mapIndexed { i, s -> (if (big3.isDone(i)) "[done] " else "") + s }.joinToString("; ") + ".\n")
        else append("No top three set for today yet.\n")
        if (active.isNotEmpty()) append("Active goals: " + active.take(8).joinToString("; ") { g ->
            "${g.title} (${g.area}, ${(g.progress * 100).toInt()}%" + (g.next?.let { ", next: ${it.text}" } ?: "") + ")" } + ".\n")
        val live = habits.filter { !it.archived }
        if (live.isNotEmpty()) append("Habits today: " + live.joinToString("; ") { h ->
            "${h.name} ${if (today in h.days) "done" else "not yet"} (streak ${streak(h, today)})" } + ".\n")
        if (journal != null && journal.mood > 0) append("Mood today: ${journal.mood}/5.\n")
        if (review != null && review.focus.isNotEmpty()) append("This week's focus from his last review: ${review.focus.joinToString("; ")}.\n")
    }
}
