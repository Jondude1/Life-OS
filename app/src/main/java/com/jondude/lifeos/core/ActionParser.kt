package com.jondude.lifeos.core

import org.json.JSONObject

/** Something Atlas offered to do, parsed from an "ACTION {json}" line at the end of its reply. */
data class Proposed(val type: String, val args: JSONObject)

object ActionParser {
    fun zone(type: String, args: JSONObject = JSONObject()) = Tools.zone(type, args)

    private val LINE = Regex("^\\s*[-*`]*\\s*ACTION:?\\s*(\\{.*\\})\\s*`*\\s*$", RegexOption.IGNORE_CASE)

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
        return keep.joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trim() to acts
    }

    fun label(p: Proposed): String = Tools.label(p.type, p.args)
}
