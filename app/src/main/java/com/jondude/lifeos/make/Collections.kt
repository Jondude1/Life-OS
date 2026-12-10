package com.jondude.lifeos.make

import com.jondude.lifeos.core.Logic
import com.jondude.lifeos.core.newId
import org.json.JSONArray
import org.json.JSONObject

/**
 * New data a face can hold. When a face needs records the app doesn't keep yet (debts, payouts, care items,
 * parts for a build), Atlas makes a typed collection for them. Records live on the phone and are mirrored to the
 * vault as one Markdown table per collection, so a figure on a face traces back to the rows it came from (law 2)
 * instead of living in the face alone.
 */
data class Field(val name: String, val label: String, val type: String, val options: List<String> = emptyList()) {
    fun json(): JSONObject = JSONObject().put("name", name).put("label", label).put("type", type)
        .apply { if (options.isNotEmpty()) put("options", JSONArray(options)) }
    val numeric: Boolean get() = type == "number" || type == "money"
}

data class CollectionDef(
    /** A short slug that names it everywhere: "debts", "payouts". */
    val name: String,
    val title: String,
    val fields: List<Field>,
    val created: Long = System.currentTimeMillis(),
    val source: String = "atlas",
) {
    fun json(): JSONObject = JSONObject().put("name", name).put("title", title).put("created", created).put("source", source)
        .put("fields", JSONArray().apply { fields.forEach { put(it.json()) } })
    fun field(n: String): Field? = Collections.slug(n).let { s -> fields.firstOrNull { it.name == s } }
    companion object {
        fun from(o: JSONObject): CollectionDef = Collections.def(o, o.optString("source", "atlas")).copy(created = o.optLong("created", System.currentTimeMillis()))
    }
}

/** One row in a collection. Values are kept as text, already checked against the field's type. */
data class Rec(
    val id: String = newId(),
    val coll: String,
    val values: JSONObject,
    val created: Long = System.currentTimeMillis(),
    val updated: Long = System.currentTimeMillis(),
) {
    fun json(): JSONObject = JSONObject().put("id", id).put("coll", coll).put("values", values).put("created", created).put("updated", updated)
    fun value(field: String): String = values.optString(field)
    companion object {
        fun from(o: JSONObject) = Rec(o.optString("id"), o.optString("coll"), o.optJSONObject("values") ?: JSONObject(),
            o.optLong("created"), o.optLong("updated"))
    }
}

object Collections {
    val TYPES = listOf("text", "number", "money", "date", "choice", "yesno")
    private val TYPE_ALIASES = mapOf(
        "text" to listOf("text", "string", "str", "note", "notes", "name", "title", "url", "link"),
        "number" to listOf("number", "num", "int", "integer", "float", "decimal", "count", "qty", "quantity", "percent", "%"),
        "money" to listOf("money", "currency", "usd", "dollars", "$", "amount", "price", "cost", "balance"),
        "date" to listOf("date", "day", "due", "when", "deadline"),
        "choice" to listOf("choice", "select", "enum", "status", "option", "options", "category", "tag"),
        "yesno" to listOf("yesno", "bool", "boolean", "check", "checkbox", "done", "flag", "yes/no"),
    )
    const val MAX_FIELDS = 12
    const val MAX_RECORDS = 2000

    fun slug(s: String): String = s.trim().lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(40)

    fun fieldType(raw: String): String {
        val k = raw.trim().lowercase()
        TYPE_ALIASES.forEach { (t, words) -> if (k in words) return t }
        return "text"
    }

    /** Reads a loose definition: {name, title, fields:[{name, type, options}] or ["Lender", "Balance:money"]}. Throws [SpecError]. */
    fun def(o: JSONObject, source: String = "atlas"): CollectionDef {
        val title = o.optString("title").ifBlank { o.optString("label") }.ifBlank { o.optString("name") }.ifBlank { o.optString("collection") }.trim().take(60)
        val name = slug(o.optString("name").ifBlank { o.optString("collection") }.ifBlank { title })
        if (name.isBlank()) throw SpecError("a collection needs a name, like \"debts\"")
        val arr = o.optJSONArray("fields") ?: o.optJSONArray("columns") ?: throw SpecError("the \"$name\" collection needs fields, like [{\"name\":\"Lender\"},{\"name\":\"Balance\",\"type\":\"money\"}]")
        val fields = mutableListOf<Field>()
        for (i in 0 until arr.length()) {
            val f = when (val v = arr.opt(i)) {
                is JSONObject -> v
                is String -> v.split(':', limit = 2).let { p -> JSONObject().put("name", p[0]).put("type", p.getOrNull(1) ?: "text") }
                else -> continue
            }
            val label = f.optString("label").ifBlank { f.optString("name") }.ifBlank { f.optString("title") }.trim().take(40)
            val n = slug(f.optString("name").ifBlank { label })
            if (n.isBlank() || fields.any { it.name == n }) continue
            val opts = f.optJSONArray("options")?.let { a -> (0 until minOf(a.length(), 20)).map { a.optString(it).trim().take(40) }.filter { it.isNotBlank() } } ?: emptyList()
            val type = fieldType(f.optString("type").ifBlank { if (opts.isNotEmpty()) "choice" else "text" }).let { if (it == "choice" && opts.isEmpty()) "text" else it }
            fields += Field(n, label.ifBlank { n }, type, if (type == "choice") opts else emptyList())
            if (fields.size >= MAX_FIELDS) break
        }
        if (fields.isEmpty()) throw SpecError("the \"$name\" collection needs at least one field")
        return CollectionDef(name, title.ifBlank { name.replace('_', ' ').replaceFirstChar { it.uppercase() } }, fields, source = source)
    }

    /**
     * Checks one record's values against the collection's fields. Unknown keys are dropped; numbers keep only the
     * number ("$1,200" -> "1200"); a blank stays blank, never zero. Throws [SpecError] naming the field that's wrong.
     */
    fun values(def: CollectionDef, raw: JSONObject, base: JSONObject = JSONObject()): JSONObject {
        val out = JSONObject(base.toString())
        raw.keys().forEach { k ->
            val f = def.field(k) ?: def.fields.firstOrNull { it.label.equals(k.trim(), true) } ?: return@forEach
            out.put(f.name, value(f, raw.opt(k)))
        }
        return out
    }

    fun value(f: Field, v: Any?): String {
        val s = when (v) { null, JSONObject.NULL -> ""; is Number -> Specs.fmt(v.toDouble()); else -> v.toString().trim() }
        if (s.isBlank()) return ""
        return when (f.type) {
            "number", "money" -> {
                val n = s.replace(Regex("[,$€£\\s]"), "").removeSuffix("%").toDoubleOrNull()
                    ?: throw SpecError("${f.label} should be a number, not \"$s\"")
                Specs.fmt(n)
            }
            "date" -> {
                if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(s)) throw SpecError("${f.label} should be a date like 2026-12-31")
                s
            }
            "choice" -> f.options.firstOrNull { it.equals(s, true) } ?: throw SpecError("${f.label} should be one of: ${f.options.joinToString(", ")}")
            "yesno" -> when (s.lowercase()) { "true", "yes", "y", "1", "done", "x" -> "yes"; "false", "no", "n", "0", "" -> "no"
                else -> throw SpecError("${f.label} should be yes or no") }
            else -> s.take(500)
        }
    }

    /**
     * A figure worked out from records: "debts.balance" with op sum (the default for money and numbers),
     * count, avg, min, max or latest. Null when there are no records to work it out from, so a face shows "unknown", never 0.
     */
    fun aggregate(def: CollectionDef, recs: List<Rec>, field: String, op: String): Double? {
        val mine = recs.filter { it.coll == def.name }
        if (op == "count") return mine.size.toDouble()
        val f = def.field(field) ?: return null
        if (op == "latest") return mine.maxByOrNull { it.created }?.value(f.name)?.toDoubleOrNull()
        val nums = mine.mapNotNull { it.value(f.name).toDoubleOrNull() }
        if (nums.isEmpty()) return null
        return when (op) { "avg" -> nums.average(); "min" -> nums.min(); "max" -> nums.max(); else -> nums.sum() }
    }

    /** "debts.balance" -> ("debts", "balance"). */
    fun ref(s: String): Pair<String, String>? {
        val p = s.trim().split('.', limit = 2)
        if (p.size != 2 || p[0].isBlank() || p[1].isBlank()) return null
        return slug(p[0]) to slug(p[1])
    }

    val OPS = setOf("sum", "count", "avg", "min", "max", "latest")
    fun op(raw: String) = raw.trim().lowercase().let { o -> when (o) { "total", "" -> "sum"; "average", "mean" -> "avg"; "last", "newest" -> "latest"; else -> if (o in OPS) o else "sum" } }

    /** How a value is shown: money gets a dollar sign, yes/no stays as it is. */
    fun show(f: Field, v: String): String = when {
        v.isBlank() -> ""
        f.type == "money" -> v.toDoubleOrNull()?.let { "$" + group(Math.round(it * 100) / 100.0) } ?: v
        f.type == "number" -> v.toDoubleOrNull()?.let { group(it) } ?: v
        else -> v
    }

    /** 3220 -> "3,220" and 1200.5 -> "1,200.5", for reading; stored values stay plain. */
    fun group(d: Double): String {
        val plain = Specs.fmt(d)
        if (kotlin.math.abs(d) < 1000) return plain
        val (whole, frac) = plain.split('.', limit = 2).let { it[0] to it.getOrNull(1) }
        val sign = if (whole.startsWith("-")) "-" else ""
        val digits = whole.removePrefix("-").reversed().chunked(3).joinToString(",").reversed()
        return sign + digits + (frac?.let { ".$it" } ?: "")
    }

    fun rows(def: CollectionDef, recs: List<Rec>): List<Rec> = recs.filter { it.coll == def.name }.sortedByDescending { it.created }

    /** The vault copy: a table anyone can read in Obsidian, and the definition so it can be rebuilt. */
    fun markdown(def: CollectionDef, recs: List<Rec>): String = buildString {
        val mine = rows(def, recs)
        append("# ${def.title}\n\n")
        append("A collection in Life OS, made ${Logic.dayId(def.created)}. ${mine.size} record${if (mine.size == 1) "" else "s"}.\n\n")
        fun esc(s: String) = s.replace("|", "\\|").replace("\n", " ")
        append("| ").append(def.fields.joinToString(" | ") { esc(it.label) }).append(" | Added |\n")
        append("|").append(def.fields.joinToString("|") { " --- " }).append("| --- |\n")
        mine.forEach { r -> append("| ").append(def.fields.joinToString(" | ") { esc(show(it, r.value(it.name))) }).append(" | ${Logic.dayId(r.created)} |\n") }
        val totals = def.fields.filter { it.numeric }.mapNotNull { f -> aggregate(def, mine, f.name, "sum")?.let { "${f.label}: ${show(f, Specs.fmt(it))}" } }
        if (totals.isNotEmpty()) append("\nTotals: ${totals.joinToString(" · ")}\n")
        append("\n```json\n${def.json().toString(2)}\n```\n")
    }

    /** What Atlas sees of the collections, each turn. */
    fun context(defs: List<CollectionDef>, recs: List<Rec>): String {
        if (defs.isEmpty()) return ""
        return "\nCollections (records you made for his faces; read one with records {collection}):\n" + defs.joinToString("\n") { d ->
            "- ${d.name} \"${d.title}\": ${recs.count { it.coll == d.name }} records; fields " +
                d.fields.joinToString(", ") { f -> f.name + ":" + f.type + if (f.options.isNotEmpty()) "(${f.options.joinToString("|")})" else "" }
        } + "\n"
    }

    /** All of one collection, as text, for Atlas to read. */
    fun describe(def: CollectionDef, recs: List<Rec>, limit: Int = 60): String {
        val mine = rows(def, recs)
        if (mine.isEmpty()) return "${def.title} has no records yet."
        return "${def.title} (${mine.size} records, newest first):\n" + mine.take(limit).joinToString("\n") { r ->
            "- [${r.id}] " + def.fields.joinToString("; ") { f -> "${f.label}: ${show(f, r.value(f.name)).ifBlank { "unknown" }}" }
        } + if (mine.size > limit) "\n…and ${mine.size - limit} older" else ""
    }

    /** Finds a record by id, or by a word that appears in its values. */
    fun match(def: CollectionDef, recs: List<Rec>, q: String): Rec? {
        val mine = rows(def, recs)
        val s = q.trim().lowercase()
        if (s.isEmpty()) return null
        return mine.firstOrNull { it.id == q.trim() } ?: mine.firstOrNull { r -> def.fields.any { r.value(it.name).lowercase() == s } }
            ?: mine.firstOrNull { r -> def.fields.any { r.value(it.name).lowercase().contains(s) } }
    }
}
