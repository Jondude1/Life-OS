package com.jondude.lifeos.core

import org.json.JSONObject

/** Something Atlas offered to do, parsed from an "ACTION {json}" line at the end of its reply. */
data class Proposed(val type: String, val args: JSONObject)

object ActionParser {
    /** Acts on its own and can be undone: it only adds to Jon's own lists. */
    val GREEN = setOf("add_idea", "add_note", "log_energy", "add_role", "set_step")
    /** Asks first: it lands on his Google Calendar or task list. */
    val AMBER = setOf("add_event", "add_task")

    fun zone(type: String) = when (type) {
        in GREEN -> "green"
        in AMBER -> "amber"
        else -> "red"
    }

    private val LINE = Regex("^\\s*[-*]?\\s*ACTION:?\\s*(\\{.*\\})\\s*$", RegexOption.IGNORE_CASE)

    /** Splits a reply into the words to show and say, and the actions it carries. */
    fun parse(reply: String): Pair<String, List<Proposed>> {
        val keep = mutableListOf<String>()
        val acts = mutableListOf<Proposed>()
        for (line in reply.lines()) {
            val m = LINE.find(line)
            if (m != null) {
                try {
                    val o = JSONObject(m.groupValues[1])
                    val type = o.optString("type").trim().lowercase()
                    if (type.isNotEmpty()) {
                        o.remove("type")
                        acts += Proposed(type, o)
                        continue
                    }
                } catch (_: Exception) {}
            }
            keep += line
        }
        return keep.joinToString("\n").trim() to acts
    }

    fun label(p: Proposed): String {
        val a = p.args
        return when (p.type) {
            "add_idea" -> "Saved idea: ${a.optString("text")}"
            "add_note" -> "Saved note: ${a.optString("title")}"
            "log_energy" -> (if (a.optString("kind") == "drain") "Logged a drain: " else "Logged an energy boost: ") + a.optString("text")
            "add_role" -> "Added role: ${a.optString("title")}" + a.optString("company").let { if (it.isBlank()) "" else " at $it" }
            "set_step" -> "Set this week's step: ${a.optString("text")}"
            "add_event" -> "Add to calendar: ${a.optString("title")} at ${a.optString("start").replace('T', ' ')}"
            "add_task" -> "Add task: ${a.optString("title")}" + a.optString("due").let { if (it.isBlank()) "" else " (due $it)" }
            else -> "Asked to ${p.type.replace('_', ' ')}, which Atlas doesn't do on its own"
        }
    }
}
