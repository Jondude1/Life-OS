package com.jondude.lifeos.core

import org.json.JSONObject

/**
 * What Atlas can still do with no brain: simple, clearly worded captures that the phone can understand by itself,
 * so they aren't lost when Nexus is out of reach. Anything less clear waits for the brain.
 */
object LocalIntent {
    private val STOP = setOf("the", "and", "for", "with", "minutes", "minute", "mins", "min", "pages", "page", "day", "daily", "a", "an", "my", "of", "to", "no", "after")

    private fun words(s: String) = s.lowercase().split(Regex("[^a-z0-9']+")).filter { it.isNotBlank() }

    private fun stem(w: String) = w.removeSuffix("ing").removeSuffix("ed").removeSuffix("s").take(5)

    /** Returns the action the text asks for, or null when it isn't a simple capture. */
    fun parse(text: String, habits: List<Habit> = emptyList(), top3: List<String> = emptyList()): Proposed? {
        val t = text.trim().trimEnd('.', '!')
        val lower = t.lowercase()
        fun rest(prefix: Regex) = prefix.find(t)?.let { t.substring(it.range.last + 1).trim().trimStart(':', ',', '-', ' ') }

        rest(Regex("^(?i)(new idea|idea|save an idea|add an idea)\\b[:,]?"))?.takeIf { it.length > 2 }?.let {
            return Proposed("add_idea", JSONObject().put("text", it))
        }
        rest(Regex("^(?i)(take a note|note to self|make a note|note)\\b[:,]?"))?.takeIf { it.length > 2 }?.let {
            val title = it.split(Regex("[.\\n]")).first().take(60)
            return Proposed("add_note", JSONObject().put("title", title).put("text", it))
        }
        rest(Regex("^(?i)remember( that)?\\b[:,]?"))?.takeIf { it.length > 2 }?.let {
            return Proposed("remember", JSONObject().put("fact", it))
        }
        rest(Regex("^(?i)(a win|win|small win)\\b[:,]"))?.takeIf { it.length > 2 }?.let {
            return Proposed("add_win", JSONObject().put("text", it))
        }
        rest(Regex("^(?i)(journal|dear diary)\\b[:,]?"))?.takeIf { it.length > 2 }?.let {
            return Proposed("journal", JSONObject().put("text", it))
        }
        Regex("^(?:log )?(?:today|my day|mood)(?: was| is|:)?(?: a| an)? ([1-5])(?:\\s*(?:/|out of)\\s*5)?$").find(lower)?.let {
            return Proposed("journal", JSONObject().put("mood", it.groupValues[1].toInt()))
        }
        Regex("^(?i)(?:gave me energy|energy)[:,]\\s*(.+)").find(t)?.let {
            return Proposed("log_energy", JSONObject().put("text", it.groupValues[1]).put("kind", "energy"))
        }
        Regex("^(?i)(?:drained me|drain)[:,]\\s*(.+)").find(t)?.let {
            return Proposed("log_energy", JSONObject().put("text", it.groupValues[1]).put("kind", "drain"))
        }
        // "I went for a walk", "did my reading", "done: book the car service"
        val doneLike = Regex("^(i |i've |ive |just |did |done |finished |went |checked off |tick off )").containsMatchIn(lower)
        if (doneLike) {
            val said = words(lower).map(::stem).toSet()
            top3.firstOrNull { item ->
                val w = words(item).filter { it.length >= 3 && it !in STOP }.map(::stem)
                w.isNotEmpty() && w.count { it in said } * 2 >= w.size && w.count { it in said } >= minOf(2, w.size)
            }?.let { return Proposed("done_top3", JSONObject().put("item", it)) }
            habits.filter { !it.archived }.firstOrNull { h ->
                val w = words(h.name).filter { it.length >= 3 && it !in STOP && it.any(Char::isLetter) }.map(::stem)
                w.isNotEmpty() && w.any { it in said }
            }?.let { return Proposed("check_habit", JSONObject().put("name", it.name)) }
        }
        return null
    }
}
