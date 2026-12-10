package com.jondude.lifeos.core

import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/** Someone worth keeping in touch with for the job search: a contact, a mentor, someone in a role Jon is curious about. */
data class Person(
    val id: String = newId(),
    val name: String,
    val role: String = "",
    val company: String = "",
    /** How Jon knows them. */
    val how: String = "",
    /** Dated lines, newest last: what was talked about. */
    val notes: String = "",
    /** When they last talked (ms), 0 if never. */
    val last: Long = 0L,
    /** Day id to follow up, blank for none. */
    val next: String = "",
    val created: Long = System.currentTimeMillis(),
) {
    fun json(): JSONObject = JSONObject().put("id", id).put("name", name).put("role", role).put("company", company).put("how", how)
        .put("notes", notes).put("last", last).put("next", next).put("created", created)
    companion object {
        fun from(o: JSONObject) = Person(o.optString("id"), o.optString("name"), o.optString("role"), o.optString("company"),
            o.optString("how"), o.optString("notes"), o.optLong("last"), o.optString("next"), o.optLong("created"))
    }
}

object PeopleLogic {
    private val fmt get() = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    fun addDays(day: String, n: Int): String {
        val c = Calendar.getInstance().apply { time = fmt.parse(day) ?: java.util.Date(); add(Calendar.DAY_OF_YEAR, n) }
        return fmt.format(c.time)
    }

    /** Follow-ups due on or before [today], oldest first. */
    fun due(people: List<Person>, today: String): List<Person> =
        people.filter { it.next.isNotBlank() && it.next <= today }.sortedBy { it.next }

    /** Due first, then upcoming follow-ups, then the rest by who was talked to longest ago. */
    fun ordered(people: List<Person>, today: String): List<Person> {
        val due = due(people, today)
        val soon = people.filter { it.next.isNotBlank() && it.next > today }.sortedBy { it.next }
        val rest = people.filter { it.next.isBlank() }.sortedBy { it.last }
        return due + soon + rest
    }

    /** Records a conversation: dates the note and sets the next follow-up (default three weeks). */
    fun logContact(p: Person, today: String, nowMs: Long, note: String, nextInDays: Int? = 21): Person {
        val line = if (note.isBlank()) "" else "$today: ${note.trim()}"
        return p.copy(last = nowMs, notes = listOf(p.notes.trim(), line).filter { it.isNotBlank() }.joinToString("\n"),
            next = nextInDays?.let { addDays(today, it) } ?: "")
    }

    fun daysSince(ms: Long, nowMs: Long): Int = if (ms <= 0) -1 else ((nowMs - ms) / (24 * 60 * 60 * 1000L)).toInt()

    fun lastLabel(p: Person, nowMs: Long): String = when (val d = daysSince(p.last, nowMs)) {
        -1 -> "not talked yet"
        0 -> "talked today"
        1 -> "talked yesterday"
        in 2..13 -> "talked $d days ago"
        in 14..59 -> "talked ${d / 7} weeks ago"
        else -> "talked ${d / 30} months ago"
    }

    fun markdown(people: List<Person>, today: String): String = buildString {
        append("# People\n\nKept by Atlas in Life OS: people worth staying in touch with for the job search.\n")
        ordered(people, today).forEach { p ->
            append("\n## ${p.name}\n")
            listOfNotNull(p.role.ifBlank { null }, p.company.ifBlank { null }).takeIf { it.isNotEmpty() }?.let { append(it.joinToString(" at ") + "\n") }
            if (p.how.isNotBlank()) append("How we know each other: ${p.how}\n")
            if (p.next.isNotBlank()) append("Follow up: ${p.next}\n")
            if (p.notes.isNotBlank()) append("\n" + p.notes.lines().joinToString("\n") { "- $it" } + "\n")
        }
    }

    fun context(people: List<Person>, today: String): String {
        if (people.isEmpty()) return ""
        val due = due(people, today)
        return "People in his job-search network: ${people.size}." +
            (if (due.isNotEmpty()) " Follow-ups due: " + due.take(5).joinToString("; ") { "${it.name}${if (it.company.isNotBlank()) " (${it.company})" else ""}, due ${it.next}" } + "." else "") + "\n"
    }
}
