package com.jondude.lifeos.core

/** One thing found by search. [open] is a made id, when the hit can be opened in the workshop. */
data class Hit(val kind: String, val title: String, val body: String, val ts: Long, val open: String? = null, val score: Int = 0)

/**
 * Universal search over everything the phone holds. Every word must appear somewhere in the item; hits in the
 * title rank first, then by how often the words appear, then by how recent the item is.
 */
object Finder {
    private val SHAPES = setOf("box", "cylinder", "sphere", "cone", "torus", "mesh", "in", "mm", "cm", "ft", "m", "bar", "line", "pie")
    fun words(q: String): List<String> = q.lowercase().split(Regex("[^\\p{L}\\p{N}$%.@'-]+")).map { it.trim('.', '\'', '-') }.filter { it.length >= 2 }

    fun score(ws: List<String>, title: String, body: String): Int {
        if (ws.isEmpty()) return 0
        val t = title.lowercase(); val b = body.lowercase()
        var s = 0
        for (w in ws) {
            val inT = t.contains(w); val inB = b.contains(w)
            if (!inT && !inB) return 0
            if (inT) s += 10
            s += Regex(Regex.escape(w)).findAll(b).count().coerceAtMost(5)
        }
        return s
    }

    fun rank(q: String, items: List<Hit>, limit: Int = 60): List<Hit> {
        val ws = words(q)
        if (ws.isEmpty()) return emptyList()
        return items.mapNotNull { h -> score(ws, h.title, h.body).takeIf { it > 0 }?.let { h.copy(score = it) } }
            .sortedWith(compareByDescending<Hit> { it.score }.thenByDescending { it.ts })
            .take(limit)
    }

    /** A short window of [body] around the first matching word, for a result's preview line. */
    fun snippet(q: String, body: String, width: Int = 140): String {
        val flat = body.replace(Regex("\\s+"), " ").trim()
        val w = words(q).firstOrNull { flat.lowercase().contains(it) } ?: return flat.take(width)
        val at = flat.lowercase().indexOf(w)
        val from = (at - width / 3).coerceAtLeast(0)
        val cut = flat.substring(from, (from + width).coerceAtMost(flat.length))
        return (if (from > 0) "…" else "") + cut + (if (from + width < flat.length) "…" else "")
    }

    /** The words inside a made thing's JSON, without its keys and punctuation, for searching and previews. */
    fun plain(spec: String): String {
        val out = mutableListOf<String>()
        fun walk(v: Any?) {
            when (v) {
                is org.json.JSONObject -> v.keys().forEach { walk(v.opt(it)) }
                is org.json.JSONArray -> for (i in 0 until v.length()) walk(v.opt(i))
                is String -> v.replace(Regex("[#*>|`]+"), " ").replace(Regex("\\s+"), " ").trim()
                    .takeIf { it.isNotEmpty() && !Regex("^[0-9A-Fa-f]{6,8}$").matches(it) && it !in SHAPES }?.let { out += it }
                is Number, is Boolean -> {}
                else -> {}
            }
        }
        return try { walk(org.json.JSONTokener(spec).nextValue()); out.joinToString(", ") } catch (_: Exception) { spec }
    }

    /** Everything on the phone, as searchable hits. */
    fun everything(extra: List<Hit> = emptyList()): List<Hit> {
        val out = mutableListOf<Hit>()
        Store.chat.all.filter { !it.failed }.forEach { out += Hit(if (it.role == "jon") "You said" else "Atlas said", it.text.take(80), it.text, it.ts) }
        Store.notes.all.forEach { out += Hit("Note", it.title, it.body + "\n" + it.summary, it.updated) }
        Store.ideas.all.forEach { out += Hit("Idea", it.text.take(80), it.text, it.created) }
        Store.facts.all.forEach { out += Hit("Remembered", it.text.take(80), it.text, it.created) }
        Store.made.all.forEach { out += Hit("Made", it.title, it.summary + "\n" + plain(it.spec.take(20_000)), it.updated, open = it.id) }
        Store.roles.all.forEach { out += Hit("Role", listOf(it.title, it.company).filter { s -> s.isNotBlank() }.joinToString(" · "),
            "${it.title} ${it.company} ${it.status}\n${it.notes}", it.updated) }
        Store.energy.all.forEach { out += Hit("Energy log", it.text.take(80), it.text + " " + it.kind, it.created) }
        Store.steps.all.forEach { out += Hit("Career step", it.text.take(80), it.text, it.created) }
        Store.tasks.all.forEach { out += Hit("Task", it.title, it.title + " " + it.due, it.created) }
        Store.people.all.forEach { out += Hit("Person", it.name, "${it.name} ${it.role} ${it.company} ${it.how}\n${it.notes}", maxOf(it.last, it.created)) }
        Store.goals.all.forEach { g -> out += Hit("Goal", g.title, g.title + " " + g.why + "\n" + g.milestones.joinToString("\n") { it.text }, g.updated) }
        Store.habits.all.forEach { out += Hit("Habit", it.name, it.name + " " + it.area, it.created) }
        Store.journal.all.forEach { j -> out += Hit("Journal", j.day, j.text + "\n" + j.wins.joinToString("\n"), j.updated) }
        Store.reviews.all.forEach { r -> out += Hit("Weekly review", r.week, listOf(r.summary, r.wins, r.drains, r.focus.joinToString("; ")).joinToString("\n"), r.created) }
        out += extra
        return out
    }
}
