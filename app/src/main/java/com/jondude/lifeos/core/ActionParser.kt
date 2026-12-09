package com.jondude.lifeos.core

import org.json.JSONObject

/** Something Atlas offered to do, parsed from an "ACTION {json}" line at the end of its reply. */
data class Proposed(val type: String, val args: JSONObject)

object ActionParser {
    fun zone(type: String, args: JSONObject = JSONObject()) = Tools.zone(type, args)

    private val START = Regex("(?m)^[ \\t]*[-*`>]*[ \\t]*ACTION:?\\s*(?=\\{)", RegexOption.IGNORE_CASE)

    /**
     * Splits a reply into the words to show and say, and the actions it carries.
     * An action's JSON may run over many lines (a spreadsheet, a model, a whole page), so each one is read
     * by matching braces rather than by line. Raw line breaks inside strings are repaired before parsing.
     */
    fun parse(reply: String): Pair<String, List<Proposed>> {
        val acts = mutableListOf<Proposed>()
        val keep = StringBuilder()
        var pos = 0
        while (true) {
            val m = START.find(reply, pos) ?: break
            val open = m.range.last + 1
            val (end, json) = scan(reply, open) ?: break
            val o = try { JSONObject(json) } catch (_: Exception) { null }
            val type = o?.optString("type")?.trim()?.lowercase().orEmpty()
            if (o == null || type.isEmpty()) {
                keep.append(reply, pos, end)
                pos = end
                continue
            }
            o.remove("type")
            acts += canonical(type, o)
            keep.append(reply, pos, m.range.first)
            // Drop a closing code fence or backticks left on the same line.
            var e = end
            while (e < reply.length && (reply[e] == '`' || reply[e] == ' ' || reply[e] == '\t')) e++
            pos = e
        }
        keep.append(reply.substring(pos))
        val text = keep.toString()
            .replace(Regex("(?m)^[ \\t]*```(json)?[ \\t]*$\\n?"), "")
            .replace(Regex("\n{3,}"), "\n\n").trim()
        return text to acts
    }

    /** make_sheet, make_model, ... all become "make" with a kind. */
    private fun canonical(type: String, o: JSONObject): Proposed {
        val t = type.replace('-', '_').replace(' ', '_')
        if (t.startsWith("make_") || t.startsWith("create_") || t.startsWith("build_")) {
            val kind = t.substringAfter('_')
            if (kind != "made" && !o.has("kind")) o.put("kind", kind)
            return Proposed("make", o)
        }
        return when (t) {
            "make", "create", "build" -> Proposed("make", o)
            "show", "show_made", "open_made", "bring_up" -> Proposed("show_made", o)
            else -> Proposed(t, o)
        }
    }

    /** From a '{' at [start], returns where the matching '}' ends and the JSON with raw newlines in strings escaped. */
    private fun scan(s: String, start: Int): Pair<Int, String>? {
        var depth = 0
        var inStr = false
        var esc = false
        val out = StringBuilder()
        var i = start
        while (i < s.length) {
            val c = s[i]
            if (inStr) {
                when {
                    esc -> { out.append(c); esc = false }
                    c == '\\' -> { out.append(c); esc = true }
                    c == '"' -> { out.append(c); inStr = false }
                    c == '\n' -> out.append("\\n")
                    c == '\r' -> {}
                    c == '\t' -> out.append("\\t")
                    else -> out.append(c)
                }
            } else {
                out.append(c)
                when (c) {
                    '"' -> inStr = true
                    '{' -> depth++
                    '}' -> { depth--; if (depth == 0) return (i + 1) to out.toString() }
                }
            }
            i++
        }
        return null
    }

    fun label(p: Proposed): String = Tools.label(p.type, p.args)
}
