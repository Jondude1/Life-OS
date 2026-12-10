package com.jondude.lifeos.make

import org.json.JSONArray
import org.json.JSONObject

/**
 * What Atlas can make, and the forgiving readers that turn its JSON into something a viewer can show.
 * Every kind has one canonical JSON shape (what [json] writes); [Specs.normalize] accepts a lot more than
 * that, because a model writing JSON by hand gets field names and nesting a little wrong.
 */
object Kind {
    const val SHEET = "sheet"
    const val MODEL = "model"
    const val DOC = "doc"
    const val CHART = "chart"
    const val CHECKLIST = "checklist"
    const val PAGE = "page"
    const val FACE = "face"
    val ALL = listOf(SHEET, MODEL, DOC, CHART, CHECKLIST, PAGE, FACE)

    fun noun(kind: String) = when (kind) {
        SHEET -> "spreadsheet"; MODEL -> "3D model"; DOC -> "document"; CHART -> "chart"
        CHECKLIST -> "checklist"; PAGE -> "page"; FACE -> "face"; else -> "thing"
    }

    fun ext(kind: String) = when (kind) {
        SHEET, CHART -> "csv"; MODEL -> "stl"; PAGE -> "html"; else -> "md"
    }
}

class SpecError(msg: String) : Exception(msg)

data class SheetSpec(val columns: List<String>, val rows: List<List<String>>, val notes: String = "") {
    fun json(): JSONObject = JSONObject().put("columns", JSONArray(columns))
        .put("rows", JSONArray().apply { rows.forEach { put(JSONArray(it)) } }).put("notes", notes)
    fun csv() = Csv.write(columns, rows)
    fun summary() = "${rows.size} row${if (rows.size == 1) "" else "s"} · ${columns.size} column${if (columns.size == 1) "" else "s"}"
}

data class Series(val name: String, val values: List<Double?>)

data class ChartSpec(
    /** bar, line, area, pie, scatter */
    val chart: String,
    val labels: List<String>,
    val series: List<Series>,
    val unit: String = "",
    val xLabel: String = "",
    val yLabel: String = "",
    val notes: String = "",
) {
    fun json(): JSONObject = JSONObject().put("chart", chart).put("labels", JSONArray(labels))
        .put("series", JSONArray().apply {
            series.forEach { s -> put(JSONObject().put("name", s.name).put("values", JSONArray().apply { s.values.forEach { put(it ?: JSONObject.NULL) } })) }
        }).put("unit", unit).put("x_label", xLabel).put("y_label", yLabel).put("notes", notes)
    fun sheet() = SheetSpec(listOf(xLabel.ifBlank { "Label" }) + series.map { it.name },
        labels.indices.map { i -> listOf(labels[i]) + series.map { s -> s.values.getOrNull(i)?.let { Specs.fmt(it) } ?: "" } })
    fun summary() = "${chart.replaceFirstChar { it.uppercase() }} · ${labels.size} point${if (labels.size == 1) "" else "s"}" +
        if (series.size > 1) " · ${series.size} series" else ""
}

data class DocSpec(val markdown: String) {
    fun json(): JSONObject = JSONObject().put("markdown", markdown)
    fun summary(): String {
        val words = markdown.split(Regex("\\s+")).count { it.isNotBlank() }
        return "$words word${if (words == 1) "" else "s"}"
    }
}

data class CheckItem(val text: String, val done: Boolean = false, val note: String = "", val section: String = "")

data class ChecklistSpec(val items: List<CheckItem>) {
    fun json(): JSONObject = JSONObject().put("items", JSONArray().apply {
        items.forEach { put(JSONObject().put("text", it.text).put("done", it.done).put("note", it.note).put("section", it.section)) }
    })
    fun summary() = "${items.count { it.done }} of ${items.size} done"
    fun markdown(title: String) = buildString {
        append("# $title\n\n")
        var sec = ""
        items.forEach {
            if (it.section != sec) { sec = it.section; if (sec.isNotBlank()) append("\n## $sec\n\n") }
            append("- [${if (it.done) "x" else " "}] ${it.text}${if (it.note.isNotBlank()) " (${it.note})" else ""}\n")
        }
    }
}

data class PageSpec(val html: String) {
    fun json(): JSONObject = JSONObject().put("html", html)
    fun summary() = "Interactive page"
}

data class PartSpec(
    val name: String,
    /** box, cylinder, tube, cone, sphere, torus, wedge, extrude, mesh */
    val shape: String,
    val size: List<Double>,
    val pos: List<Double>,
    val rot: List<Double>,
    val color: Int?,
    val points: List<Pair<Double, Double>> = emptyList(),
    val vertices: List<DoubleArray> = emptyList(),
    val faces: List<IntArray> = emptyList(),
) {
    fun json(): JSONObject = JSONObject().put("name", name).put("shape", shape)
        .put("size", JSONArray(size)).put("pos", JSONArray(pos)).put("rot", JSONArray(rot))
        .apply {
            if (color != null) put("color", "#%06X".format(color and 0xFFFFFF))
            if (points.isNotEmpty()) put("points", JSONArray().apply { points.forEach { put(JSONArray().put(it.first).put(it.second)) } })
            if (vertices.isNotEmpty()) put("vertices", JSONArray().apply { vertices.forEach { v -> put(JSONArray().apply { v.forEach { put(it) } }) } })
            if (faces.isNotEmpty()) put("faces", JSONArray().apply { faces.forEach { f -> put(JSONArray().apply { f.forEach { put(it) } }) } })
        }
}

data class ModelSpec(
    /** mm, cm, m, in, ft */
    val units: String,
    val parts: List<PartSpec>,
    /** A mesh Jon imported (STL or OBJ), kept as a file beside the store instead of in the JSON. */
    val meshFile: String = "",
    val notes: String = "",
) {
    fun json(): JSONObject = JSONObject().put("units", units)
        .put("parts", JSONArray().apply { parts.forEach { put(it.json()) } })
        .put("mesh_file", meshFile).put("notes", notes)
    fun summary() = if (meshFile.isNotBlank()) "Imported mesh" else "${parts.size} part${if (parts.size == 1) "" else "s"}"
}

object Specs {
    /** Words Atlas (or Hermes) might use for each kind. */
    private val ALIASES = mapOf(
        Kind.SHEET to listOf("sheet", "spreadsheet", "table", "csv", "excel", "xlsx", "grid", "comparison", "list_table"),
        Kind.MODEL to listOf("model", "3d", "3d_model", "cad", "mesh", "object", "part", "assembly", "stl"),
        Kind.DOC to listOf("doc", "document", "report", "markdown", "md", "note", "brief", "plan", "guide", "letter", "summary", "text", "itinerary"),
        Kind.CHART to listOf("chart", "graph", "plot", "bar", "line", "pie", "scatter", "area", "histogram"),
        Kind.CHECKLIST to listOf("checklist", "todo", "todos", "to_do", "packing", "packing_list", "steps", "shopping_list"),
        Kind.FACE to listOf("face", "board", "workspace", "space", "hub_board", "app_face", "view"),
        Kind.PAGE to listOf("page", "html", "web", "webpage", "app", "widget", "diagram", "svg", "interactive", "calculator", "dashboard", "timeline", "map", "quiz"),
    )

    /** Works out which kind was meant, from the word given or, failing that, from what the content looks like. */
    fun kindOf(raw: String, o: JSONObject): String {
        val k = raw.trim().lowercase().replace(' ', '_').replace('-', '_')
        ALIASES.forEach { (kind, words) -> if (k in words) return kind }
        return when {
            o.has("blocks") -> Kind.FACE
            o.has("parts") || o.has("vertices") || o.has("mesh") -> Kind.MODEL
            o.has("html") || o.has("svg") -> Kind.PAGE
            o.has("series") || (o.has("chart") && o.opt("chart") is String) -> Kind.CHART
            o.has("columns") || o.has("rows") || o.has("csv") -> Kind.SHEET
            o.has("items") || o.has("sections") -> Kind.CHECKLIST
            else -> Kind.DOC
        }
    }

    /** Turns loose JSON into the canonical shape for [kind], or throws [SpecError] saying what's missing. */
    fun normalize(kind: String, o: JSONObject): JSONObject = when (kind) {
        Kind.SHEET -> sheet(o).json()
        Kind.CHART -> chart(o).json()
        Kind.CHECKLIST -> checklist(o).json()
        Kind.PAGE -> page(o).json()
        Kind.MODEL -> model(o).json()
        Kind.FACE -> Face.spec(o).json()
        else -> doc(o).json()
    }

    fun summary(kind: String, o: JSONObject): String = try {
        when (kind) {
            Kind.SHEET -> sheet(o).summary()
            Kind.CHART -> chart(o).summary()
            Kind.CHECKLIST -> checklist(o).summary()
            Kind.PAGE -> page(o).summary()
            Kind.MODEL -> model(o).summary()
            Kind.FACE -> Face.spec(o).summary()
            else -> doc(o).summary()
        }
    } catch (_: Exception) { "" }

    // ---------- Readers ----------

    fun sheet(o: JSONObject): SheetSpec {
        val notes = str(o, "notes", "note", "source", "sources")
        var columns = strList(o.opt("columns") ?: o.opt("headers") ?: o.opt("header"))
        var rows: List<List<String>> = emptyList()
        val csv = o.optString("csv")
        val rawRows = o.opt("rows") ?: o.opt("data")
        when {
            rawRows is JSONArray && rawRows.length() > 0 && rawRows.opt(0) is JSONObject -> {
                val keys = LinkedHashSet<String>()
                for (i in 0 until rawRows.length()) rawRows.optJSONObject(i)?.keys()?.forEach { keys += it }
                if (columns.isEmpty()) columns = keys.toList()
                rows = (0 until rawRows.length()).map { i ->
                    val r = rawRows.optJSONObject(i) ?: JSONObject()
                    columns.map { c -> cell(r.opt(c)) }
                }
            }
            rawRows is JSONArray -> rows = (0 until rawRows.length()).map { i ->
                when (val r = rawRows.opt(i)) {
                    is JSONArray -> (0 until r.length()).map { cell(r.opt(it)) }
                    null -> emptyList()
                    else -> listOf(cell(r))
                }
            }
            csv.isNotBlank() -> {
                val all = Csv.parse(csv)
                if (columns.isEmpty() && all.isNotEmpty()) { columns = all.first(); rows = all.drop(1) } else rows = all
            }
        }
        rows = rows.filter { r -> r.any { it.isNotBlank() } }
        val width = maxOf(columns.size, rows.maxOfOrNull { it.size } ?: 0)
        if (width == 0 || rows.isEmpty()) throw SpecError("a sheet needs columns and at least one row")
        columns = columns + (columns.size until width).map { "Column ${it + 1}" }
        rows = rows.map { it + List(width - it.size) { "" } }
        return SheetSpec(columns.map { it.trim() }, rows, notes)
    }

    fun chart(o: JSONObject): ChartSpec {
        val type = (o.opt("chart") as? String ?: o.optString("chart_type", o.optString("style", "bar"))).lowercase()
            .let { t -> listOf("bar", "line", "area", "pie", "scatter").firstOrNull { t.contains(it) } ?: if (t.contains("donut")) "pie" else "bar" }
        var labels = strList(o.opt("labels") ?: o.opt("x") ?: o.opt("categories"))
        val series = mutableListOf<Series>()
        when (val s = o.opt("series") ?: o.opt("datasets")) {
            is JSONArray -> for (i in 0 until s.length()) {
                when (val e = s.opt(i)) {
                    is JSONObject -> series += Series(e.optString("name", e.optString("label", "Series ${i + 1}")),
                        numList(e.opt("values") ?: e.opt("data") ?: e.opt("y")))
                    is JSONArray -> series += Series("Series ${i + 1}", numList(e))
                    is Number -> {}
                }
            }
            is JSONObject -> s.keys().forEach { k -> series += Series(k, numList(s.opt(k))) }
        }
        if (series.isEmpty()) {
            val v = o.opt("values") ?: o.opt("y")
            if (v != null) series += Series(o.optString("series_name", o.optString("y_label", "Value")), numList(v))
        }
        // [{label: "...", value: 3}] or [{"x": .., "y": ..}]
        val data = o.optJSONArray("data") ?: o.optJSONArray("points")
        if (series.isEmpty() && data != null && data.length() > 0 && data.opt(0) is JSONObject) {
            val first = data.getJSONObject(0)
            val labelKey = listOf("label", "name", "x", "category", "date").firstOrNull { first.has(it) } ?: first.keys().next()
            val valueKeys = first.keys().asSequence().filter { it != labelKey }.toList()
            labels = (0 until data.length()).map { cell(data.getJSONObject(it).opt(labelKey)) }
            valueKeys.forEach { k -> series += Series(if (k == "value" || k == "y") o.optString("y_label", "Value") else k,
                (0 until data.length()).map { num(data.getJSONObject(it).opt(k)) }) }
        }
        val n = series.maxOfOrNull { it.values.size } ?: 0
        if (n == 0) throw SpecError("a chart needs series with values")
        if (labels.size < n) labels = labels + (labels.size until n).map { "${it + 1}" }
        return ChartSpec(type, labels.take(n), series.map { Series(it.name, it.values + List(n - it.values.size) { null }) },
            str(o, "unit", "units"), str(o, "x_label", "xLabel", "x_axis"), str(o, "y_label", "yLabel", "y_axis"), str(o, "notes", "note", "source"))
    }

    fun doc(o: JSONObject): DocSpec {
        val md = str(o, "markdown", "md", "text", "body", "content", "doc", "document")
        if (md.isBlank()) throw SpecError("a document needs markdown text")
        return DocSpec(md)
    }

    fun checklist(o: JSONObject): ChecklistSpec {
        val items = mutableListOf<CheckItem>()
        fun read(arr: JSONArray?, section: String) {
            if (arr == null) return
            for (i in 0 until arr.length()) when (val e = arr.opt(i)) {
                is String -> if (e.isNotBlank()) items += CheckItem(e.trim().removePrefix("[ ]").removePrefix("[x]").trim(), e.startsWith("[x]"), section = section)
                is JSONObject -> {
                    val t = str(e, "text", "title", "item", "name", "task")
                    if (t.isNotBlank()) items += CheckItem(t, e.optBoolean("done", e.optBoolean("checked")), str(e, "note", "notes", "detail"),
                        e.optString("section", section))
                    e.optJSONArray("items")?.let { read(it, t.ifBlank { section }) }
                }
            }
        }
        read(o.optJSONArray("items") ?: o.optJSONArray("steps") ?: o.optJSONArray("tasks"), "")
        o.optJSONArray("sections")?.let { s ->
            for (i in 0 until s.length()) s.optJSONObject(i)?.let { sec -> read(sec.optJSONArray("items"), str(sec, "title", "name", "section")) }
        }
        if (items.isEmpty()) throw SpecError("a checklist needs items")
        return ChecklistSpec(items)
    }

    fun page(o: JSONObject): PageSpec {
        var html = str(o, "html", "content", "page", "body")
        val svg = o.optString("svg")
        if (html.isBlank() && svg.isNotBlank()) html = svg
        if (html.isBlank()) throw SpecError("a page needs html")
        return PageSpec(html)
    }

    fun model(o: JSONObject): ModelSpec {
        val units = str(o, "units", "unit").lowercase().let { u ->
            when {
                u.startsWith("mm") || u.startsWith("milli") -> "mm"
                u.startsWith("cm") || u.startsWith("centi") -> "cm"
                u == "m" || u.startsWith("met") -> "m"
                u.startsWith("in") || u == "\"" -> "in"
                u.startsWith("ft") || u.startsWith("feet") || u.startsWith("foot") -> "ft"
                else -> "mm"
            }
        }
        val parts = mutableListOf<PartSpec>()
        val arr = o.optJSONArray("parts") ?: o.optJSONArray("objects") ?: o.optJSONArray("components") ?: o.optJSONArray("shapes")
        if (arr != null) for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { parts += part(it, i) }
        // A single bare mesh at the top level.
        if (parts.isEmpty() && (o.has("vertices") || o.has("mesh"))) {
            val m = o.optJSONObject("mesh") ?: o
            parts += part(JSONObject(m.toString()).put("shape", "mesh").put("name", o.optString("title", "Mesh")), 0)
        }
        val meshFile = o.optString("mesh_file")
        if (parts.isEmpty() && meshFile.isBlank()) throw SpecError("a model needs parts")
        return ModelSpec(units, parts, meshFile, str(o, "notes", "note", "description"))
    }

    private val PALETTE = intArrayOf(0xB8C4CE, 0x3DDCFF, 0xFF9F0A, 0x30D158, 0xBF5AF2, 0xFF453A, 0xFFD60A, 0x8E9AA6, 0x64D2FF, 0xD9C4A0)

    private fun part(p: JSONObject, i: Int): PartSpec {
        var shape = str(p, "shape", "type", "primitive", "kind").lowercase().ifBlank { if (p.has("vertices")) "mesh" else "box" }
        shape = when {
            shape.startsWith("cub") || shape.startsWith("rect") || shape.startsWith("block") || shape.startsWith("board") || shape.startsWith("plate") -> "box"
            shape.startsWith("cyl") || shape.startsWith("rod") || shape.startsWith("dowel") || shape.startsWith("disc") || shape.startsWith("disk") -> "cylinder"
            shape.startsWith("tube") || shape.startsWith("pipe") || shape.startsWith("ring") || shape.startsWith("hollow") -> "tube"
            shape.startsWith("sph") || shape.startsWith("ball") -> "sphere"
            shape.startsWith("cone") || shape.startsWith("frust") -> "cone"
            shape.startsWith("tor") || shape.startsWith("donut") -> "torus"
            shape.startsWith("wedge") || shape.startsWith("ramp") || shape.startsWith("prism") -> "wedge"
            shape.startsWith("extru") || shape.startsWith("poly") || shape.startsWith("profile") -> "extrude"
            shape.startsWith("mesh") || shape.startsWith("custom") -> "mesh"
            else -> "box"
        }
        val sizeRaw = p.opt("size") ?: p.opt("dimensions") ?: p.opt("dims")
        var size = when (sizeRaw) {
            is JSONArray -> numList(sizeRaw).map { it ?: 0.0 }
            is Number -> listOf(sizeRaw.toDouble())
            is JSONObject -> listOf("w", "width", "x", "d", "depth", "y", "h", "height", "z")
                .mapNotNull { k -> sizeRaw.opt(k)?.let { num(it) } }.take(3)
            else -> emptyList()
        }
        // Named sizes for round things: diameter / radius, height, inner diameter.
        val dia = p.optDouble("diameter", Double.NaN).let { if (it.isNaN()) p.optDouble("radius", Double.NaN) * 2 else it }
        val h = p.optDouble("height", p.optDouble("length", Double.NaN))
        if (size.isEmpty() && !dia.isNaN()) {
            val inner = p.optDouble("inner_diameter", Double.NaN).let { if (it.isNaN()) p.optDouble("inner_radius", Double.NaN) * 2 else it }
            size = when (shape) {
                "tube" -> listOf(dia, if (inner.isNaN()) dia * 0.8 else inner, if (h.isNaN()) dia else h)
                "sphere" -> listOf(dia)
                "cone" -> listOf(dia, p.optDouble("top_diameter", 0.0), if (h.isNaN()) dia else h)
                else -> listOf(dia, if (h.isNaN()) dia else h)
            }
        }
        if (size.isEmpty() && shape == "box" && p.has("width")) size = listOf(p.optDouble("width", 10.0), p.optDouble("depth", 10.0), p.optDouble("height", 10.0))
        if (size.isEmpty()) size = when (shape) { "sphere" -> listOf(10.0); "extrude" -> listOf(if (h.isNaN()) 10.0 else h); else -> listOf(10.0, 10.0, 10.0) }
        val pos = vec3(p.opt("pos") ?: p.opt("position") ?: p.opt("center") ?: p.opt("at"))
        val rot = vec3(p.opt("rot") ?: p.opt("rotation") ?: p.opt("rotate"))
        val pts = mutableListOf<Pair<Double, Double>>()
        (p.optJSONArray("points") ?: p.optJSONArray("profile") ?: p.optJSONArray("polygon"))?.let { a ->
            for (k in 0 until a.length()) {
                when (val e = a.opt(k)) {
                    is JSONArray -> pts += (e.optDouble(0, 0.0) to e.optDouble(1, 0.0))
                    is JSONObject -> pts += (e.optDouble("x", 0.0) to e.optDouble("y", 0.0))
                }
            }
        }
        val verts = mutableListOf<DoubleArray>()
        p.optJSONArray("vertices")?.let { a ->
            if (a.length() > 0 && a.opt(0) is Number) {
                for (k in 0 until a.length() / 3) verts += doubleArrayOf(a.optDouble(k * 3), a.optDouble(k * 3 + 1), a.optDouble(k * 3 + 2))
            } else for (k in 0 until a.length()) a.optJSONArray(k)?.let { v -> verts += doubleArrayOf(v.optDouble(0, 0.0), v.optDouble(1, 0.0), v.optDouble(2, 0.0)) }
        }
        val faces = mutableListOf<IntArray>()
        (p.optJSONArray("faces") ?: p.optJSONArray("triangles") ?: p.optJSONArray("indices"))?.let { a ->
            if (a.length() > 0 && a.opt(0) is Number) {
                for (k in 0 until a.length() / 3) faces += intArrayOf(a.optInt(k * 3), a.optInt(k * 3 + 1), a.optInt(k * 3 + 2))
            } else for (k in 0 until a.length()) a.optJSONArray(k)?.let { f -> faces += IntArray(f.length()) { f.optInt(it) } }
        }
        if (shape == "extrude" && pts.size < 3) shape = "box"
        if (shape == "mesh" && (verts.size < 3 || faces.isEmpty())) shape = "box"
        return PartSpec(str(p, "name", "label", "id").ifBlank { "Part ${i + 1}" }, shape, size, pos, rot,
            color(p.opt("color") ?: p.opt("colour") ?: p.opt("material")) ?: PALETTE[i % PALETTE.size], pts, verts, faces)
    }

    // ---------- Small helpers ----------

    private val NAMED = mapOf(
        "white" to 0xF2F2F2, "black" to 0x2A2A2E, "gray" to 0x9AA4AE, "grey" to 0x9AA4AE, "silver" to 0xC7CED6, "steel" to 0xA9B4BE,
        "aluminum" to 0xC9D1D8, "aluminium" to 0xC9D1D8, "red" to 0xFF453A, "orange" to 0xFF9F0A, "yellow" to 0xFFD60A,
        "green" to 0x30D158, "blue" to 0x0A84FF, "cyan" to 0x3DDCFF, "purple" to 0xBF5AF2, "pink" to 0xFF375F,
        "brown" to 0x8B5E3C, "wood" to 0xC8A06A, "oak" to 0xC8A06A, "pine" to 0xE3C38F, "walnut" to 0x6B4A2F, "plywood" to 0xD9B98A,
        "glass" to 0x9FE7F5, "brass" to 0xC9A54B, "copper" to 0xC46F3E, "gold" to 0xD4AF37, "concrete" to 0xA7A49C, "plastic" to 0xE8E8E8,
    )

    fun color(v: Any?): Int? = when (v) {
        is String -> {
            val s = v.trim().lowercase()
            val hex = s.removePrefix("#").removePrefix("0x")
            when {
                hex.length == 6 && hex.all { it in "0123456789abcdef" } -> hex.toInt(16)
                hex.length == 3 && hex.all { it in "0123456789abcdef" } -> hex.map { "$it$it" }.joinToString("").toInt(16)
                else -> NAMED.entries.firstOrNull { s.contains(it.key) }?.value
            }
        }
        is JSONArray -> if (v.length() >= 3) {
            val c = (0 until 3).map { v.optDouble(it, 0.0) }
            val scale = if (c.all { it <= 1.0 }) 255.0 else 1.0
            c.fold(0) { acc, x -> (acc shl 8) or (x * scale).toInt().coerceIn(0, 255) }
        } else null
        else -> null
    }

    private fun vec3(v: Any?): List<Double> = when (v) {
        is JSONArray -> (0 until 3).map { v.optDouble(it, 0.0).let { d -> if (d.isNaN()) 0.0 else d } }
        is JSONObject -> listOf(v.optDouble("x", 0.0), v.optDouble("y", 0.0), v.optDouble("z", 0.0))
        else -> listOf(0.0, 0.0, 0.0)
    }

    private fun str(o: JSONObject, vararg keys: String): String {
        for (k in keys) when (val v = o.opt(k)) {
            is String -> if (v.isNotBlank()) return v
            is JSONArray -> if (v.length() > 0) return (0 until v.length()).joinToString("\n") { v.optString(it) }
        }
        return ""
    }

    private fun strList(v: Any?): List<String> = when (v) {
        is JSONArray -> (0 until v.length()).map { cell(v.opt(it)) }
        is String -> if (v.isBlank()) emptyList() else v.split(',').map { it.trim() }
        else -> emptyList()
    }

    fun num(v: Any?): Double? = when (v) {
        is Number -> v.toDouble().takeIf { !it.isNaN() && !it.isInfinite() }
        is String -> parseNumber(v)
        else -> null
    }

    private fun numList(v: Any?): List<Double?> = when (v) {
        is JSONArray -> (0 until v.length()).map { num(v.opt(it)) }
        is Number -> listOf(v.toDouble())
        else -> emptyList()
    }

    private val NUMBER = Regex("^[-+]?[$€£¥]?\\s*[-+]?(\\d{1,3}(,\\d{3})+|\\d+)?(\\.\\d+)?\\s*(%|k|K|m|M)?$")

    /** "$1,299.00", "12%", "4.5", "-3" -> numbers. Text with words in it stays text. */
    fun parseNumber(s: String): Double? {
        val t = s.trim()
        if (t.isEmpty() || !NUMBER.matches(t) || t.none { it.isDigit() }) return null
        val neg = t.startsWith("-") || t.contains("$-") || t.contains("-$")
        var core = t.replace(Regex("[^0-9.]"), "")
        if (core.isEmpty() || core == ".") return null
        if (core.count { it == '.' } > 1) core = core.substring(0, core.lastIndexOf('.')).replace(".", "") + core.substring(core.lastIndexOf('.'))
        var d = core.toDoubleOrNull() ?: return null
        when (t.last()) { 'k', 'K' -> d *= 1_000; 'm', 'M' -> d *= 1_000_000 }
        return if (neg) -d else d
    }

    fun cell(v: Any?): String = when (v) {
        null, JSONObject.NULL -> ""
        is Double -> fmt(v)
        is Float -> fmt(v.toDouble())
        is Number -> v.toString()
        is Boolean -> if (v) "Yes" else "No"
        is JSONArray -> (0 until v.length()).joinToString(", ") { cell(v.opt(it)) }
        is JSONObject -> v.toString()
        else -> v.toString().trim()
    }

    fun fmt(d: Double): String =
        if (d == Math.floor(d) && kotlin.math.abs(d) < 1e15) d.toLong().toString()
        else "%.4f".format(java.util.Locale.US, d).trimEnd('0').trimEnd('.')

    /** The format each kind wants, for Atlas's guide and for Hermes when it builds one in the background. */
    fun format(kind: String): String = when (kind) {
        Kind.SHEET -> """{"columns":["Name","Price","Link"],"rows":[["...", 129.99, "..."]],"notes":"where the data came from"}"""
        Kind.CHART -> """{"chart":"bar|line|area|pie|scatter","labels":["Jan","Feb"],"series":[{"name":"Spend","values":[120,95]}],"unit":"$","x_label":"Month","y_label":"Spend"}"""
        Kind.DOC -> """{"markdown":"# Heading\n\nText, lists, | tables |, **bold**"}"""
        Kind.CHECKLIST -> """{"items":[{"text":"Passport","section":"Documents","done":false,"note":""}]}"""
        Kind.PAGE -> """{"html":"<!doctype html>... one self-contained page: inline CSS, JS and SVG only, no external files or network"}"""
        Kind.MODEL -> """{"units":"mm","parts":[{"name":"Top","shape":"box","size":[600,300,18],"pos":[0,0,891],"rot":[0,0,0],"color":"#C8A06A"}]}
Model rules: Z is up. pos is the CENTRE of each part. rot is degrees about X, Y, Z. Shapes and size:
box [width x, depth y, height z]; cylinder [diameter, height] (axis along Z); tube [outer d, inner d, height]; cone [bottom d, top d, height];
sphere [diameter]; torus [ring diameter, thickness]; wedge [x, y, z] (slopes down toward +x);
extrude: "points":[[x,y],...] outline around pos plus "size":[height]; mesh: "vertices":[[x,y,z],...],"faces":[[0,1,2],...].
Build real objects from many parts at true size; use real colours or material names (oak, steel, glass)."""
        Kind.FACE -> Face.format()
        else -> "{}"
    }
}
