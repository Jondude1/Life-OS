package com.jondude.lifeos.make

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.jondude.lifeos.core.Logic
import com.jondude.lifeos.core.Store
import com.jondude.lifeos.core.newId
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import java.io.File

/** Something Atlas (or Hermes, or Jon by importing) made: a sheet, a model, a doc, a chart, a checklist or a page. */
data class Made(
    val id: String = newId(),
    val kind: String,
    val title: String,
    /** The canonical JSON for [kind] (see Specs). */
    val spec: String,
    val summary: String = "",
    val created: Long = System.currentTimeMillis(),
    val updated: Long = System.currentTimeMillis(),
    /** atlas, hermes, import */
    val source: String = "atlas",
    val version: Int = 1,
) {
    fun json(): JSONObject = JSONObject().put("id", id).put("kind", kind).put("title", title).put("spec", spec)
        .put("summary", summary).put("created", created).put("updated", updated).put("source", source).put("version", version)
    val specJson: JSONObject get() = try { JSONObject(spec) } catch (_: Exception) { JSONObject() }
    companion object {
        fun from(o: JSONObject) = Made(o.optString("id"), o.optString("kind"), o.optString("title"), o.optString("spec"),
            o.optString("summary"), o.optLong("created"), o.optLong("updated"), o.optString("source", "atlas"), o.optInt("version", 1))
    }
}

/**
 * The workshop: where things Atlas makes are kept, and how they're brought up.
 * Making or replacing something is undoable: the version before an edit is kept beside it until the next edit.
 */
object Workshop {
    /** The thing on screen right now, if any. MainActivity shows it over everything. */
    val showing = MutableStateFlow<String?>(null)
    /** Set while the app is on screen, so a new thing pops up instead of waiting behind a notification. */
    @Volatile var foreground = false
    /** Meshes Jon imported, and the previous version of each edited thing. */
    var dir: File = File(System.getProperty("java.io.tmpdir") ?: ".", "made")
        private set

    fun init(ctx: Context) { dir = File(ctx.filesDir, "made").apply { mkdirs() } }

    private val CONTROL = setOf("type", "kind", "title", "name", "replaces", "replace", "request", "id", "update")

    /** Pulls the content out of an ACTION's args, whether it's flat or wrapped in "spec"/"content"/"data". */
    fun content(args: JSONObject): JSONObject {
        for (k in listOf("spec", "content", "artifact")) args.optJSONObject(k)?.let { return it }
        val d = args.optJSONObject("data")
        if (d != null && args.length() <= 4) return d
        val o = JSONObject()
        args.keys().forEach { k -> if (k !in CONTROL) o.put(k, args.get(k)) }
        return o
    }

    /** Makes a new thing, or replaces an existing one when [replaces] names it. Throws SpecError when the content won't do. */
    fun make(kindRaw: String, title: String, args: JSONObject, source: String = "atlas", replaces: String = ""): Pair<Made, Boolean> {
        val body = content(args)
        val old = replaces.takeIf { it.isNotBlank() }?.let { find(it) }
        val kind = if (kindRaw.isBlank() && old != null) old.kind else Specs.kindOf(kindRaw, body)
        val canon = Specs.normalize(kind, body)
        val name = title.trim().ifBlank { old?.title ?: defaultTitle(kind, canon) }
        val summary = summarize(kind, canon)
        return if (old != null) {
            File(dir, "${old.id}.prev.json").writeText(old.json().toString())
            val m = old.copy(kind = kind, title = name, spec = canon.toString(), summary = summary,
                updated = System.currentTimeMillis(), version = old.version + 1)
            Store.made.upsert(m)
            m to true
        } else {
            val m = Made(kind = kind, title = name, spec = canon.toString(), summary = summary, source = source)
            Store.made.add(m)
            m to false
        }
    }

    private fun defaultTitle(kind: String, canon: JSONObject): String = when (kind) {
        Kind.DOC -> canon.optString("markdown").lineSequence().firstOrNull { it.isNotBlank() }?.trimStart('#', ' ')?.take(60) ?: "Document"
        Kind.FACE -> canon.optString("need").trim().take(48).replaceFirstChar { it.uppercase() }.ifBlank { "Face" }
        else -> Kind.noun(kind).replaceFirstChar { it.uppercase() }
    }

    fun summarize(kind: String, canon: JSONObject): String {
        val base = Specs.summary(kind, canon)
        if (kind != Kind.MODEL) return base
        return try {
            val spec = Specs.model(canon)
            val mesh = Geo.build(spec, dir)
            "$base · ${Units.short(mesh.size(0).toDouble(), spec.units)} × ${Units.short(mesh.size(1).toDouble(), spec.units)} × " +
                "${Units.short(mesh.size(2).toDouble(), spec.units)} ${spec.units}"
        } catch (_: Exception) { base }
    }

    /** By id, exact title, or the newest whose title contains the words. */
    fun find(q: String): Made? {
        val s = q.trim().lowercase()
        if (s.isEmpty()) return null
        val all = Store.made.all.sortedByDescending { it.updated }
        return all.firstOrNull { it.id == q.trim() } ?: all.firstOrNull { it.title.lowercase() == s }
            ?: all.firstOrNull { it.title.lowercase().contains(s) }
            ?: all.firstOrNull { m -> s.split(' ').filter { it.length > 2 }.let { w -> w.isNotEmpty() && w.all { m.title.lowercase().contains(it) } } }
    }

    /** Undo the last make: put back the version before an edit, or remove a new thing. */
    fun undo(id: String) {
        val prev = File(dir, "$id.prev.json")
        if (prev.exists()) {
            try { Store.made.upsert(Made.from(JSONObject(prev.readText()))) } catch (_: Exception) {}
            prev.delete()
        } else remove(id)
    }

    fun remove(id: String) {
        val m = Store.made.get(id)
        m?.takeIf { it.kind == Kind.FACE && Research.isResearch(it.specJson) }?.let { com.jondude.lifeos.act.ResearchJobs.forget(it) }
        Store.made.remove(id)
        File(dir, "$id.prev.json").delete()
        m?.let { Specs.model(it.specJson).meshFile.takeIf { f -> f.isNotBlank() }?.let { f -> File(dir, f).delete() } }
        if (showing.value == id) showing.value = null
    }

    /** Saves an in-place change from a viewer (a ticked checklist item, a renamed title). */
    fun update(m: Made) = Store.made.upsert(m.copy(updated = System.currentTimeMillis(), summary = summarize(m.kind, m.specJson)))

    /** Brings it up on screen if the app is open. Returns whether it did. */
    fun present(id: String): Boolean {
        if (!foreground) return false
        showing.value = id
        return true
    }

    fun recent(n: Int = 8) = Store.made.all.sortedByDescending { it.updated }.take(n)

    /** What Atlas sees each turn, so "add a column to that sheet" or "show me the shelf again" works. */
    fun context(): String {
        val r = recent(8)
        if (r.isEmpty()) return ""
        return "\nThings you've made for Jon (newest first; use show_made to bring one up, make with replaces to change one):\n" +
            r.joinToString("\n") { "- ${Kind.noun(it.kind)} \"${it.title}\" (${it.summary}) made ${Logic.dayId(it.created)}" +
                if (it.kind == Kind.FACE) " for: ${it.specJson.optString("need").take(80)}" + (if (Face.pinned(it.specJson)) " [pinned]" else "") else "" } + "\n" +
            Store.made.all.filter { it.kind == Kind.FACE && it !in r }.takeIf { it.isNotEmpty() }?.let { older ->
                "Older faces: " + older.sortedByDescending { it.updated }.take(12).joinToString("; ") { "\"${it.title}\"" } + "\n" } .orEmpty()
    }

    /** The content of one thing in plain text, for read_made. */
    fun describe(m: Made, limit: Int = 6000): String {
        val o = m.specJson
        val body = try {
            when (m.kind) {
                Kind.SHEET -> Specs.sheet(o).csv()
                Kind.CHART -> Specs.chart(o).let { c -> "${c.chart} chart\n" + c.sheet().csv() }
                Kind.DOC -> Specs.doc(o).markdown
                Kind.CHECKLIST -> Specs.checklist(o).markdown(m.title)
                Kind.PAGE -> Specs.page(o).html
                Kind.FACE -> Face.markdown(m.title, Face.spec(o)) + "\nBlocks as JSON (for make with replaces):\n" + o.toString()
                else -> o.toString()
            }
        } catch (_: Exception) { o.toString() }
        return "${Kind.noun(m.kind)} \"${m.title}\" (${m.summary}):\n" + body.take(limit) + if (body.length > limit) "\n…(cut short)" else ""
    }

    // ---------- Files: share, export, vault ----------

    /** Writes the shareable file (CSV, STL, Markdown or HTML) to the cache and returns it. */
    fun exportFile(ctx: Context, m: Made, hidden: Set<Int> = emptySet()): File {
        val out = File(ctx.cacheDir, "made").apply { mkdirs() }
        val f = File(out, Logic.fileName(m.title) + "." + Kind.ext(m.kind))
        val o = m.specJson
        when (m.kind) {
            Kind.SHEET -> f.writeText(Specs.sheet(o).csv())
            Kind.CHART -> f.writeText(Specs.chart(o).sheet().csv())
            Kind.MODEL -> f.writeBytes(Geo.writeStl(Geo.build(Specs.model(o), dir), hidden))
            Kind.PAGE -> f.writeText(Specs.page(o).html)
            Kind.CHECKLIST -> f.writeText(Specs.checklist(o).markdown(m.title))
            Kind.FACE -> f.writeText("# ${m.title}\n\n" + Face.markdown(m.title, Face.spec(o)))
            else -> f.writeText(Specs.doc(o).markdown)
        }
        return f
    }

    fun mime(kind: String) = when (kind) {
        Kind.SHEET, Kind.CHART -> "text/csv"
        Kind.MODEL -> "model/stl"
        Kind.PAGE -> "text/html"
        else -> "text/markdown"
    }

    /** Opens the share sheet with the exported file. Jon picks where it goes. */
    fun share(ctx: Context, m: Made, hidden: Set<Int> = emptySet()) {
        val f = exportFile(ctx, m, hidden)
        val uri: Uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".updates", f)
        val send = Intent(Intent.ACTION_SEND).setType(mime(m.kind)).putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, m.title).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(send, m.title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Brings in a file Jon picked: STL or OBJ become models, CSV becomes a sheet, Markdown or text a doc, HTML a page. */
    fun importFile(ctx: Context, uri: Uri, displayName: String): Made {
        val name = displayName.ifBlank { uri.lastPathSegment ?: "Imported" }
        val ext = name.substringAfterLast('.', "").lowercase()
        val title = name.substringBeforeLast('.').ifBlank { "Imported" }
        val input = ctx.contentResolver.openInputStream(uri) ?: throw SpecError("couldn't open that file")
        return when (ext) {
            "stl", "obj" -> {
                val id = newId()
                val file = File(dir, "$id.$ext")
                input.use { i -> file.outputStream().use { o -> i.copyTo(o) } }
                try { file.inputStream().use { Geo.readMesh(it, name, title) } } catch (e: Exception) { file.delete(); throw e }
                val canon = JSONObject().put("units", "mm").put("parts", org.json.JSONArray()).put("mesh_file", file.name).put("notes", "Imported from $name")
                Made(id = id, kind = Kind.MODEL, title = title, spec = canon.toString(), summary = summarize(Kind.MODEL, canon), source = "import")
                    .also { Store.made.add(it) }
            }
            else -> {
                val text = input.use { String(it.readBytes()) }
                val (kind, body) = when (ext) {
                    "csv", "tsv" -> Kind.SHEET to JSONObject().put("csv", text)
                    "html", "htm", "svg" -> Kind.PAGE to JSONObject().put("html", text)
                    else -> Kind.DOC to JSONObject().put("markdown", text)
                }
                make(kind, title, body, source = "import").first
            }
        }
    }

    /** The vault copy, under "Life OS/Made/": readable Markdown, plus the JSON so it can be rebuilt. */
    fun vaultMarkdown(m: Made): String = buildString {
        val o = m.specJson
        append("# ${m.title}\n\n")
        append("${Kind.noun(m.kind).replaceFirstChar { it.uppercase() }} made by ${when (m.source) { "import" -> "an import"; "phone" -> "the phone (a starter, made offline)"; else -> m.source.replaceFirstChar { it.uppercase() } }} " +
            "in Life OS on ${Logic.dayId(m.created)}. ${m.summary}\n\n")
        try {
            when (m.kind) {
                Kind.SHEET -> { val s = Specs.sheet(o); append(table(s.columns, s.rows)); if (s.notes.isNotBlank()) append("\n${s.notes}\n") }
                Kind.CHART -> { val c = Specs.chart(o); append(table(c.sheet().columns, c.sheet().rows)) }
                Kind.CHECKLIST -> append(Specs.checklist(o).markdown(m.title).substringAfter("\n\n"))
                Kind.DOC -> append(Specs.doc(o).markdown)
                Kind.FACE -> append(Face.markdown(m.title, Face.spec(o)))
                Kind.PAGE -> append("The page itself is saved beside this note as \"${Logic.fileName(m.title)}.html\".\n")
                Kind.MODEL -> {
                    val spec = Specs.model(o)
                    if (spec.notes.isNotBlank()) append(spec.notes).append("\n\n")
                    if (spec.parts.isNotEmpty()) append(table(listOf("Part", "Shape", "Size (${spec.units})", "Centre"),
                        spec.parts.map { p -> listOf(p.name, p.shape, p.size.joinToString(" × ") { Specs.fmt(it) }, p.pos.joinToString(", ") { Specs.fmt(it) }) }))
                }
            }
        } catch (_: Exception) {}
        if (m.kind == Kind.MODEL || m.kind == Kind.CHART || m.kind == Kind.FACE) append("\n```json\n${o.toString(2)}\n```\n")
    }

    private fun table(cols: List<String>, rows: List<List<String>>): String = buildString {
        fun esc(s: String) = s.replace("|", "\\|").replace("\n", " ")
        append("| ").append(cols.joinToString(" | ") { esc(it) }).append(" |\n")
        append("|").append(cols.joinToString("|") { " --- " }).append("|\n")
        rows.forEach { r -> append("| ").append(r.joinToString(" | ") { esc(it) }).append(" |\n") }
    }
}
