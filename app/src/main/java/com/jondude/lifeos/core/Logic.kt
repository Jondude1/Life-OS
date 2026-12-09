package com.jondude.lifeos.core

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Pure helpers, kept free of Android so they run in unit tests. */
object Logic {
    private const val DAY = 24 * 60 * 60 * 1000L

    fun dayId(ms: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(ms))

    /** ISO-style week id such as "2026-W50"; weeks start on Monday. */
    fun weekId(ms: Long): String {
        val c = Calendar.getInstance(Locale.US).apply {
            firstDayOfWeek = Calendar.MONDAY
            minimalDaysInFirstWeek = 4
            timeInMillis = ms
        }
        val week = c.get(Calendar.WEEK_OF_YEAR)
        var year = c.get(Calendar.YEAR)
        val month = c.get(Calendar.MONTH)
        if (week >= 52 && month == Calendar.JANUARY) year -= 1
        if (week == 1 && month == Calendar.DECEMBER) year += 1
        return "%d-W%02d".format(year, week)
    }

    /**
     * Which idea to bring back today: an open idea at least two days old, the one that has gone
     * longest without being shown (never-shown first, oldest first). Null when nothing qualifies.
     */
    fun pickResurface(ideas: List<Idea>, now: Long): Idea? =
        ideas.filter { it.status == "open" && now - it.created >= 2 * DAY && now - it.lastSurfaced >= 3 * DAY }
            .minWithOrNull(compareBy<Idea>({ it.lastSurfaced }, { it.created }))

    /** "v1.0.12" -> 12. The release tag's trailing number is the build's versionCode. */
    fun tagNumber(tag: String): Int = Regex("(\\d+)\\s*$").find(tag.trim())?.groupValues?.get(1)?.toIntOrNull() ?: -1

    fun isNewer(tag: String, versionCode: Int): Boolean = tagNumber(tag) > versionCode

    /** A safe file name for a note in the vault. */
    fun fileName(title: String): String =
        title.replace(Regex("[\\\\/:*?\"<>|#^\\[\\]]"), " ").replace(Regex("\\s+"), " ").trim().take(80).ifBlank { "Untitled" }

    fun compassMarkdown(picture: String, entries: List<Energy>): String = buildString {
        append("# Career compass\n\n")
        append("What kind of work gives Jon energy and what drains him. Kept by Atlas in Life OS.\n\n")
        append("## The picture so far\n\n")
        append(picture.ifBlank { "_Not written yet. Log a few days, then ask Atlas to find the pattern._" })
        append("\n\n## Gives energy\n\n")
        entries.filter { it.kind == "energy" }.sortedByDescending { it.created }
            .forEach { append("- ${dayId(it.created)}: ${it.text}\n") }
        append("\n## Drains\n\n")
        entries.filter { it.kind == "drain" }.sortedByDescending { it.created }
            .forEach { append("- ${dayId(it.created)}: ${it.text}\n") }
    }

    fun rolesMarkdown(roles: List<Role>): String = buildString {
        append("# Roles I'm weighing\n\n")
        Role.STATUSES.forEach { st ->
            val group = roles.filter { it.status == st }
            if (group.isNotEmpty()) {
                append("## ${st.replaceFirstChar { it.uppercase() }}\n\n")
                group.forEach { r ->
                    append("- **${r.title}**")
                    if (r.company.isNotBlank()) append(" at ${r.company}")
                    if (r.link.isNotBlank()) append(" ([link](${r.link}))")
                    if (r.notes.isNotBlank()) append(": ${r.notes.replace("\n", " ")}")
                    append("\n")
                }
                append("\n")
            }
        }
    }

    fun stepsMarkdown(steps: List<Step>): String = buildString {
        append("# One small step a week\n\n")
        steps.sortedByDescending { it.week }.forEach {
            append("- [${if (it.done) "x" else " "}] ${it.week}: ${it.text}\n")
        }
    }

    fun ideasMarkdown(ideas: List<Idea>): String = buildString {
        append("# Ideas inbox\n\n")
        listOf("open" to "Open", "kept" to "Kept", "dropped" to "Dropped").forEach { (k, label) ->
            val g = ideas.filter { it.status == k }.sortedByDescending { it.created }
            if (g.isNotEmpty()) {
                append("## $label\n\n")
                g.forEach { append("- ${dayId(it.created)}: ${it.text.replace("\n", " ")}\n") }
                append("\n")
            }
        }
    }

    fun noteMarkdown(n: Note): String = buildString {
        append("# ${n.title}\n\n")
        append("_Updated ${dayId(n.updated)} in Life OS_\n\n")
        if (n.summary.isNotBlank()) append("> [!summary]\n> ${n.summary.replace("\n", "\n> ")}\n\n")
        append(n.body)
        append("\n")
    }
}
