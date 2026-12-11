package com.jondude.lifeos.make

import org.json.JSONArray
import org.json.JSONObject

/**
 * A face: the small app Atlas builds around one need ("plan the trip", "prep for Thursday's interview",
 * "where do we stand?"). It is a stack of blocks. Some blocks hold what Jon types into the face (a checklist,
 * figures, a scratch pad); the live blocks are windows onto his real data (today's top three, his people,
 * the calendar), so a face is never a stale copy. Buttons on a face act through the same action layer Atlas uses.
 */
data class FaceBlock(val type: String, val title: String = "", val args: JSONObject = JSONObject(), val key: String = "") {
    fun json(): JSONObject {
        val o = JSONObject(args.toString())
        o.put("type", type)
        if (title.isNotBlank()) o.put("title", title) else o.remove("title")
        if (key.isNotBlank()) o.put("key", key)
        return o
    }
    val live: Boolean get() = type in Face.LIVE
}

data class FaceSpec(val need: String, val blocks: List<FaceBlock>, val pinned: Boolean = false, val accent: String = "") {
    fun json(): JSONObject = JSONObject().put("need", need).put("pinned", pinned).put("accent", accent)
        .put("blocks", JSONArray().apply { blocks.forEach { put(it.json()) } })

    /** The app screen this face opens (Life, Career, Hub or Systems), when it is one. */
    val screen: String? get() = blocks.singleOrNull()?.takeIf { it.type == "screen" }?.args?.optString("name")

    fun summary(): String {
        screen?.let { return "${Face.screenTitle(it)} screen" }
        val live = blocks.count { it.live }
        return "${blocks.size} block${if (blocks.size == 1) "" else "s"}" + if (live > 0) " · $live live" else ""
    }
}

object Face {
    /** Blocks that show Jon's real data as it is right now. */
    val LIVE = setOf("top3", "habits", "goals", "people", "roles", "calendar", "tasks", "compass", "ideas", "journal", "step", "made", "collection")
    /** Blocks that keep what Jon (or Atlas) puts in them, inside the face. */
    val HELD = setOf("text", "numbers", "checklist", "scratch", "actions")
    /**
     * A custom block: a small page Atlas writes for anything the other blocks can't show. It runs sandboxed, reads only
     * the data it names through a read-only bridge, and acts only through Atlas's own action zones.
     */
    const val CUSTOM = "custom"
    /**
     * Blocks of a research report: the job itself (its stage and counters while it works), the pages it read,
     * a picture and a chart. A report face is the job block first, then the report.
     */
    val REPORT = setOf("research", "sources", "image", "chart")
    val TYPES = LIVE + HELD + "screen" + CUSTOM + REPORT
    /** What a custom block may ask to read. Collections are read as "collection:<name>". */
    val READABLE = listOf("top3", "habits", "goals", "people", "roles", "calendar", "tasks", "ideas", "journal", "step", "compass")

    /**
     * The app's own screens, as faces: Life, Career, Hub and Systems. Made the first time Jon asks for one,
     * pinned only when he pins it, so the front door shows nothing he didn't choose.
     */
    val SCREENS = listOf("life", "career", "hub", "systems")
    private val SCREEN_ALIASES = mapOf(
        "life" to listOf("life", "life os", "goals and habits", "my life"),
        "career" to listOf("career", "career coach", "coach", "jobs", "job search", "compass"),
        "hub" to listOf("hub", "daily hub", "hub today", "made", "library", "my faces", "all faces", "ideas and notes"),
        "systems" to listOf("systems", "system", "settings", "setup", "preferences", "options"),
    )

    fun screenName(raw: String): String? {
        val k = raw.trim().lowercase().replace('_', ' ').replace('-', ' ')
        SCREEN_ALIASES.forEach { (n, words) -> if (k in words) return n }
        return null
    }

    fun screenTitle(name: String) = when (name) { "life" -> "Life"; "career" -> "Career"; "hub" -> "Hub"; "systems" -> "Systems"; else -> name.replaceFirstChar { it.uppercase() } }

    fun screenNeed(name: String) = when (name) {
        "life" -> "Goals, habits, today's top three, the journal and the weekly review"
        "career" -> "Career coach: the energy log, the compass, roles, people and this week's step"
        "hub" -> "The daily hub: calendar and tasks, ideas, notes, and everything Atlas has made"
        else -> "Systems: links to Nexus and the house, voice, the guided tour, backup and updates"
    }

    fun screenSpec(name: String): JSONObject = JSONObject().put("need", screenNeed(name))
        .put("blocks", JSONArray().put(JSONObject().put("type", "screen").put("name", name)))

    /**
     * "Open Career", "settings", "show me the hub": the name of one of the app's screens, or null.
     * Only a short command counts, so "open a career chat about pay" still goes to Atlas.
     */
    fun screenCommand(text: String): String? {
        val t = text.trim().trimEnd('.', '!', '?').lowercase()
            .replace(Regex("^(?:please\\s+)?(?:open|show(?: me)?|go to|take me to|bring up|pull up|switch to|back to)\\s+"), "")
            .replace(Regex("^(?:the|my)\\s+"), "")
            .replace(Regex("\\s+(?:screen|tab|page|face|board)$"), "").trim()
        return screenName(t)
    }

    private val TYPE_ALIASES = mapOf(
        "text" to listOf("text", "markdown", "heading", "paragraph", "intro", "info", "summary", "callout", "md", "points", "key_points", "bullets", "doc", "section"),
        "numbers" to listOf("numbers", "stats", "figures", "metrics", "count", "ledger", "kpi", "kpis", "facts", "fields"),
        "checklist" to listOf("checklist", "todo", "todos", "to_do", "steps", "plan", "list", "tasks_local", "packing"),
        "scratch" to listOf("scratch", "scratchpad", "notes", "note", "pad", "jot", "freeform", "textarea"),
        "actions" to listOf("actions", "buttons", "quick_actions", "shortcuts", "do"),
        "screen" to listOf("screen", "app_screen", "builtin", "built_in"),
        "custom" to listOf("custom", "html", "web", "widget", "embed", "mini_app", "miniapp", "page_block", "canvas", "interactive"),
        "collection" to listOf("collection", "records", "database", "db", "tracker", "record_list", "rows"),
        "top3" to listOf("top3", "top_three", "big3", "big_three", "priorities"),
        "habits" to listOf("habits", "habit"),
        "goals" to listOf("goals", "goal"),
        "people" to listOf("people", "person", "contacts", "network", "follow_ups", "followups"),
        "roles" to listOf("roles", "role", "jobs", "applications", "pipeline"),
        "calendar" to listOf("calendar", "agenda", "schedule", "events"),
        "tasks" to listOf("tasks", "google_tasks", "task_list", "open_tasks"),
        "compass" to listOf("compass", "energy", "career_compass"),
        "ideas" to listOf("ideas", "idea", "inbox"),
        "journal" to listOf("journal", "mood", "days", "wins"),
        "step" to listOf("step", "weekly_step", "career_step"),
        "made" to listOf("made", "made_things", "files", "attachments", "linked"),
        "research" to listOf("research", "research_job"),
        "sources" to listOf("sources", "source_list", "references", "citations", "links"),
        "image" to listOf("image", "picture", "photo", "img"),
        "chart" to listOf("chart", "graph", "plot"),
    )

    fun blockType(raw: String): String? {
        val k = raw.trim().lowercase().replace(' ', '_').replace('-', '_')
        TYPE_ALIASES.forEach { (t, words) -> if (k in words) return t }
        return null
    }

    /** Reads loose JSON into a face. Throws [SpecError] when there's nothing to show. */
    fun spec(o: JSONObject): FaceSpec {
        val arr = o.optJSONArray("blocks") ?: o.optJSONArray("sections") ?: o.optJSONArray("cards") ?: o.optJSONArray("parts")
            ?: throw SpecError("a face needs \"blocks\": a list like [{\"type\":\"top3\"},{\"type\":\"checklist\",\"items\":[...]}]")
        val blocks = mutableListOf<FaceBlock>()
        for (i in 0 until arr.length()) {
            val b = when (val v = arr.opt(i)) {
                is JSONObject -> v
                is String -> if (blockType(v) != null) JSONObject().put("type", v) else JSONObject().put("type", "text").put("text", v)
                else -> continue
            }
            block(b)?.let { blocks += it }
            if (blocks.size >= 16) break
        }
        if (blocks.isEmpty()) throw SpecError("a face needs at least one block")
        // Each block gets a lasting key, so how it's used is remembered across changes to the face.
        val seen = mutableMapOf<String, Int>()
        blocks.replaceAll { b ->
            val base = b.key.ifBlank { b.type + ":" + Collections.slug(b.title.ifBlank { b.args.optString("name") }) }.take(60)
            val n = seen.merge(base, 1, Int::plus)!!
            b.copy(key = if (n == 1) base else "$base#$n")
        }
        // A screen face is the app screen itself: the whole face, nothing stacked around it.
        blocks.firstOrNull { it.type == "screen" }?.let { sc -> blocks.clear(); blocks += sc }
        val need = (o.optString("need").ifBlank { o.optString("purpose") }).trim().take(300)
        return FaceSpec(need, blocks, o.optBoolean("pinned", false), o.optString("accent"))
    }

    private fun block(b: JSONObject): FaceBlock? {
        val rawType = b.optString("type").ifBlank { b.optString("kind") }.ifBlank { b.optString("block") }
        val type = blockType(rawType) ?: when {
            b.has("items") && b.optJSONArray("items")?.optJSONObject(0)?.has("label") == true &&
                b.optJSONArray("items")?.optJSONObject(0)?.let { it.has("ask") || it.has("do") } == true -> "actions"
            b.has("items") && b.optJSONArray("items")?.optJSONObject(0)?.has("label") == true -> "numbers"
            b.has("items") -> "checklist"
            else -> "text"
        }
        val title = b.optString("title").ifBlank { b.optString("heading") }.ifBlank { b.optString("label") }.trim().take(80)
        val key = b.optString("key").trim().take(60)
        val a = JSONObject()
        when (type) {
            "text" -> {
                // Key points arrive as a list of lines; they read as bullets.
                val points = items(b).mapNotNull { (o, s) -> (o?.optString("text")?.ifBlank { o.optString("label") } ?: s)?.trim()?.takeIf { it.isNotBlank() } }
                val t = b.optString("text").ifBlank { b.optString("markdown") }.ifBlank { b.optString("body") }.ifBlank { b.optString("content") }
                    .ifBlank { points.joinToString("\n") { "- ${it.take(400)}" } }
                if (t.isBlank() && title.isBlank()) return null
                a.put("text", t.take(4000))
            }
            "numbers" -> a.put("items", JSONArray().apply {
                items(b).forEach { (it, s) ->
                    val label = it?.optString("label")?.ifBlank { it.optString("name") } ?: s
                    if (label.isNullOrBlank()) return@forEach
                    val raw = it?.opt("value")
                    // A figure is real or it's blank: never a guess. Blank shows as "unknown" until someone fills it.
                    val value = when (raw) { null, JSONObject.NULL -> ""; is Number -> Specs.fmt(raw.toDouble()); else -> raw.toString().trim() }
                    val o = JSONObject().put("label", label.take(60)).put("value", value.take(40))
                        .put("unit", it?.optString("unit").orEmpty().take(20)).put("note", it?.optString("note").orEmpty().take(200))
                    // A figure can come from a collection's records instead of being typed: "from":"debts.balance".
                    val src = it
                    if (src != null) Collections.ref(src.optString("from").ifBlank { src.optString("source") })?.let { (c, f) ->
                        o.put("from", "$c.$f").put("op", Collections.op(src.optString("op").ifBlank { src.optString("of") })).put("value", "")
                    }
                    put(o)
                }
            })
            "checklist" -> a.put("items", JSONArray().apply {
                items(b).forEach { (it, s) ->
                    val text = it?.optString("text")?.ifBlank { it.optString("label") }?.ifBlank { it.optString("name") } ?: s
                    if (text.isNullOrBlank()) return@forEach
                    put(JSONObject().put("text", text.take(200)).put("done", it?.optBoolean("done") ?: false)
                        .put("due", it?.optString("due").orEmpty().take(10)))
                }
            })
            "custom" -> {
                val html = b.optString("html").ifBlank { b.optString("content") }.ifBlank { b.optString("body") }.ifBlank { b.optString("svg") }
                if (html.isBlank()) return null
                if (html.length > 24000) throw SpecError("a custom block's html is too long (keep it under 24,000 characters)")
                a.put("html", html)
                a.put("reads", JSONArray().apply { readsOf(b).forEach { put(it) } })
                if (b.has("height")) a.put("height", b.optInt("height", 280).coerceIn(80, 1200))
                b.optJSONObject("state")?.takeIf { it.toString().length <= 8000 }?.let { a.put("state", it) }
            }
            "collection" -> {
                val name = Collections.slug(b.optString("name").ifBlank { b.optString("collection") }.ifBlank { title })
                if (name.isBlank()) return null
                a.put("name", name)
                // The fields travel with the block so the collection can be made when the face is first opened.
                (b.optJSONArray("fields") ?: b.optJSONArray("columns"))?.let { f ->
                    runCatching { Collections.def(JSONObject().put("name", name).put("title", b.optString("collection_title").ifBlank { title }).put("fields", f)) }
                        .getOrNull()?.let { d -> a.put("fields", JSONArray().apply { d.fields.forEach { put(it.json()) } }) }
                }
                b.optString("view").lowercase().takeIf { it in setOf("list", "table") }?.let { a.put("view", it) }
                if (b.has("limit")) a.put("limit", b.optInt("limit", 8).coerceIn(1, 50))
            }
            "research" -> {
                for (k in listOf("job", "done_job", "topic", "state", "stage", "error", "follow", "last_follow", "nudge")) a.put(k, b.optString(k).take(600))
                for (k in listOf("sources", "blocks")) a.put(k, b.optInt(k, 0).coerceAtLeast(0))
                for (k in listOf("started", "updated")) a.put(k, b.optLong(k, 0L))
                if (b.has("seen")) a.put("seen", b.optBoolean("seen", true))
                // What it's doing right now: the plan it made, how far through it is, and the last pages it read.
                a.put("plan", JSONArray().apply { b.optJSONArray("plan")?.let { p -> for (i in 0 until minOf(p.length(), 6)) p.optString(i).trim().takeIf { it.isNotBlank() }?.let { put(it.take(200)) } } })
                a.put("step", b.optInt("step", 0).coerceAtLeast(0))
                a.put("recent", JSONArray().apply {
                    b.optJSONArray("recent")?.let { r -> for (i in 0 until minOf(r.length(), 5)) r.optJSONObject(i)?.let { o ->
                        webUrl(o.optString("url"))?.let { u -> put(JSONObject().put("title", o.optString("title").ifBlank { u }.take(160)).put("url", u)) } } }
                })
            }
            "sources" -> a.put("items", JSONArray().apply {
                items(b).forEach { (it, s) ->
                    val url = webUrl(it?.optString("url")?.ifBlank { it.optString("link") } ?: s) ?: return@forEach
                    put(JSONObject().put("title", (it?.optString("title")?.ifBlank { null } ?: url).take(160)).put("url", url))
                }
            })
            "image" -> {
                val url = webUrl(b.optString("url").ifBlank { b.optString("src") })?.takeIf { it.startsWith("https://") } ?: return null
                a.put("url", url).put("caption", b.optString("caption").take(200))
            }
            "chart" -> {
                val labels = b.optJSONArray("labels") ?: return null
                val values = b.optJSONArray("values") ?: b.optJSONArray("data") ?: return null
                val n = labels.length()
                if (n < 2 || n > 20 || values.length() != n) return null
                val vs = JSONArray()
                for (i in 0 until n) { val v = values.opt(i); if (v !is Number || !v.toDouble().isFinite()) return null; vs.put(v.toDouble()) }
                a.put("kind", if (b.optString("kind").ifBlank { b.optString("chart") } == "line") "line" else "bar")
                    .put("labels", JSONArray().apply { for (i in 0 until n) put(labels.optString(i).take(30)) })
                    .put("values", vs).put("unit", b.optString("unit").take(12))
            }
            "screen" -> a.put("name", screenName(b.optString("name").ifBlank { b.optString("screen") }.ifBlank { title }) ?: return null)
            "scratch" -> a.put("text", b.optString("text").take(8000)).put("hint", b.optString("hint").take(80))
            "actions" -> a.put("items", JSONArray().apply {
                items(b).forEach { (it, s) ->
                    val label = it?.optString("label")?.ifBlank { it.optString("text") } ?: s
                    if (label.isNullOrBlank()) return@forEach
                    val o = JSONObject().put("label", label.take(40))
                    val ask = it?.optString("ask")?.ifBlank { it.optString("prompt") }.orEmpty()
                    val doIt = it?.optJSONObject("do") ?: it?.optJSONObject("action")
                    when {
                        doIt != null && doIt.optString("type").isNotBlank() -> o.put("do", doIt)
                        ask.isNotBlank() -> o.put("ask", ask.take(600))
                        else -> o.put("ask", label)
                    }
                    put(o)
                }
            })
            else -> {
                // Live blocks: keep the few filters each understands.
                for (k in listOf("area", "filter", "status", "query", "days")) if (b.has(k)) a.put(k, b.get(k))
                (b.optJSONArray("names") ?: b.optJSONArray("titles"))?.let { a.put(if (type == "made") "titles" else "names", it) }
            }
        }
        if (type in setOf("numbers", "checklist", "actions", "sources") && (a.optJSONArray("items")?.length() ?: 0) == 0) {
            if (type == "checklist") a.put("items", JSONArray()) else return null
        }
        return FaceBlock(type, title, a, key)
    }

    /** What a custom block asked to read, kept to the things it's allowed to. */
    private fun readsOf(b: JSONObject): List<String> {
        val raw = b.optJSONArray("reads") ?: b.optJSONArray("data") ?: b.optJSONArray("uses") ?: return emptyList()
        return (0 until raw.length()).mapNotNull { i ->
            val r = raw.optString(i).trim().lowercase()
            when {
                r.startsWith("collection:") -> Collections.slug(r.removePrefix("collection:")).takeIf { it.isNotBlank() }?.let { "collection:$it" }
                else -> (blockType(r) ?: r).takeIf { it in READABLE }
            }
        }.distinct()
    }

    /** A plain name for a block that has no title. */
    fun blockName(type: String) = when (type) {
        "checklist" -> "Checklist"; "numbers" -> "Figures"; "scratch" -> "Notes"; "actions" -> "Buttons"; "text" -> "Text"
        "custom" -> "Custom block"; "collection" -> "Records"; "research" -> "Research"; "sources" -> "Sources"
        "image" -> "Picture"; "chart" -> "Chart"; else -> liveName(type)
    }

    /** An http(s) link, or null: a source or a picture never opens anything else. */
    fun webUrl(raw: String?): String? {
        val u = raw?.trim().orEmpty()
        if (u.isEmpty() || u.any { it.isWhitespace() }) return null
        val m = Regex("^(https?)://([^/?#]+)", RegexOption.IGNORE_CASE).find(u) ?: return null
        return if (m.groupValues[2].isNotBlank() && !m.groupValues[2].contains('@')) u.take(600) else null
    }

    private fun items(b: JSONObject): List<Pair<JSONObject?, String?>> {
        val arr = b.optJSONArray("items") ?: b.optJSONArray("rows") ?: b.optJSONArray("buttons") ?: return emptyList()
        return (0 until minOf(arr.length(), 40)).map { i ->
            when (val v = arr.opt(i)) { is JSONObject -> v to null; else -> null to v?.toString() }
        }
    }

    fun format(): String = """{"need":"what Jon asked for, in his words","blocks":[
  {"type":"text","title":"","text":"a line or two of framing; markdown is fine"},
  {"type":"checklist","title":"Steps","items":[{"text":"...","done":false,"due":"YYYY-MM-DD or empty"}]},
  {"type":"numbers","title":"Where it stands","items":[{"label":"Runway","value":"","unit":"months","note":"where the figure came from"}]},
  {"type":"scratch","title":"Notes","hint":"what to jot here"},
  {"type":"actions","title":"","items":[{"label":"Draft the follow-up","ask":"what to ask you when tapped"},{"label":"Add to tasks","do":{"type":"add_task","title":"..."}}]},
  live blocks (they show his real data as it is when he opens the face; add filters where useful):
  {"type":"top3"} {"type":"habits"} {"type":"goals","area":"Career"} {"type":"people","filter":"due|all","names":["..."]}
  {"type":"roles","status":"interviewing"} {"type":"calendar","days":7,"query":"word in the event title"} {"type":"tasks"}
  {"type":"compass"} {"type":"ideas","query":"..."} {"type":"journal","days":7} {"type":"step"} {"type":"made","titles":["..."]}
  {"type":"collection","title":"Debts","name":"debts","fields":[{"name":"Lender"},{"name":"Balance","type":"money"},{"name":"Due","type":"date"}],"view":"list","limit":8}
    - records he adds and edits right on the face; the collection is made with the face. A numbers item can add them up:
    {"label":"Total owed","from":"debts.balance","op":"sum|count|avg|min|max|latest","unit":"$"}
  {"type":"custom","title":"...","html":"<a small self-contained page>","reads":["top3","habits","collection:debts"],"height":260}
    - only when no other block fits (a calculator, timer, picker, small chart). No network. Inside it: await lifeos.read("habits") returns
      {ok,data}; lifeos.state() / lifeos.save(obj) keep its own state in the face; await lifeos.act({type:"add_record",collection:"debts",values:{...}})
      runs one of your green actions, only right after he taps (amber ones still wait for his OK). It may read only what "reads" lists.
]}"""

    // ---------- Changes made from the face itself ----------

    private fun edit(spec: JSONObject, bi: Int, f: (JSONObject) -> Unit): JSONObject {
        val o = JSONObject(spec.toString())
        val b = o.optJSONArray("blocks")?.optJSONObject(bi) ?: return o
        f(b)
        return o
    }

    fun toggleItem(spec: JSONObject, bi: Int, ii: Int): JSONObject = edit(spec, bi) { b ->
        b.optJSONArray("items")?.optJSONObject(ii)?.let { it.put("done", !it.optBoolean("done")) }
    }

    fun addItem(spec: JSONObject, bi: Int, text: String): JSONObject = edit(spec, bi) { b ->
        if (text.isBlank()) return@edit
        val arr = b.optJSONArray("items") ?: JSONArray().also { b.put("items", it) }
        arr.put(JSONObject().put("text", text.trim().take(200)).put("done", false).put("due", ""))
    }

    fun setScratch(spec: JSONObject, bi: Int, text: String): JSONObject = edit(spec, bi) { it.put("text", text.take(8000)) }

    fun setNumber(spec: JSONObject, bi: Int, ii: Int, value: String): JSONObject = edit(spec, bi) { b ->
        b.optJSONArray("items")?.optJSONObject(ii)?.put("value", value.trim().take(40))
    }

    /** What a custom block keeps inside the face (its lifeos.save). */
    fun setState(spec: JSONObject, bi: Int, state: JSONObject): JSONObject = edit(spec, bi) { if (it.optString("type") == CUSTOM) it.put("state", state) }

    fun setPinned(spec: JSONObject, pinned: Boolean): JSONObject = JSONObject(spec.toString()).put("pinned", pinned)

    fun pinned(spec: JSONObject): Boolean = spec.optBoolean("pinned", false)

    // ---------- The vault copy ----------

    fun markdown(title: String, f: FaceSpec): String = buildString {
        if (f.need.isNotBlank()) append("> ${f.need}\n\n")
        f.blocks.forEach { b ->
            val head = b.title.ifBlank { if (b.live) liveName(b.type) else "" }.takeIf { b.type != "screen" }.orEmpty()
            if (head.isNotBlank()) append("## $head\n\n")
            when (b.type) {
                "text" -> append(b.args.optString("text")).append("\n\n")
                "checklist" -> { b.args.optJSONArray("items")?.let { arr -> for (i in 0 until arr.length()) arr.optJSONObject(i)?.let {
                    append("- [${if (it.optBoolean("done")) "x" else " "}] ${it.optString("text")}${it.optString("due").let { d -> if (d.isNotBlank()) " (by $d)" else "" }}\n") } }; append("\n") }
                "numbers" -> { b.args.optJSONArray("items")?.let { arr -> for (i in 0 until arr.length()) arr.optJSONObject(i)?.let {
                    val v = if (it.optString("from").isNotBlank()) "from ${it.optString("op", "sum")} of ${it.optString("from")}" else it.optString("value").ifBlank { "unknown" }
                    append("- ${it.optString("label")}: $v${it.optString("unit").let { u -> if (u.isNotBlank() && v != "unknown" && it.optString("from").isBlank()) " $u" else "" }}" +
                        it.optString("note").let { n -> if (n.isNotBlank()) " — $n" else "" } + "\n") } }; append("\n") }
                "scratch" -> append(b.args.optString("text").ifBlank { "_Empty._" }).append("\n\n")
                "actions" -> { b.args.optJSONArray("items")?.let { arr -> append((0 until arr.length()).joinToString(" · ") { arr.optJSONObject(it).optString("label") }) }; append("\n\n") }
                "custom" -> append("_A custom block (an interactive page inside this face)._\n\n")
                "research" -> append("_Research on \"${b.args.optString("topic")}\": ${b.args.optString("state")}${b.args.optString("error").let { e -> if (e.isNotBlank()) " ($e)" else "" }}._\n\n")
                "sources" -> { b.args.optJSONArray("items")?.let { arr -> for (i in 0 until arr.length()) arr.optJSONObject(i)?.let {
                    append("${i + 1}. [${it.optString("title")}](${it.optString("url")})\n") } }; append("\n") }
                "image" -> append("![${b.args.optString("caption")}](${b.args.optString("url")})\n\n")
                "chart" -> { val l = b.args.optJSONArray("labels"); val v = b.args.optJSONArray("values")
                    if (l != null && v != null) for (i in 0 until l.length()) append("- ${l.optString(i)}: ${Specs.fmt(v.optDouble(i))}${b.args.optString("unit").let { u -> if (u.isNotBlank()) " $u" else "" }}\n")
                    append("\n") }
                "collection" -> append("_Live: shows the records in Life OS/Collections/${b.args.optString("name")}._\n\n")
                "screen" -> append("_Opens the ${screenTitle(b.args.optString("name"))} screen in Life OS._\n\n")
                else -> append("_Live: shows ${liveName(b.type).lowercase()} from Life OS when opened._\n\n")
            }
        }
    }

    fun liveName(type: String) = when (type) {
        "top3" -> "Today's top three"; "habits" -> "Habits"; "goals" -> "Goals"; "people" -> "People"; "roles" -> "Roles"
        "calendar" -> "Calendar"; "tasks" -> "Tasks"; "compass" -> "Career compass"; "ideas" -> "Ideas"
        "journal" -> "Journal"; "step" -> "This week's step"; "made" -> "Made things"; "collection" -> "Records"; else -> type.replaceFirstChar { it.uppercase() }
    }

    // ---------- The front door, on the phone ----------

    private val RECALL = Regex("^(?:please\\s+)?(?:bring back|bring up|pull up|reopen|re-open|go back to|open|show(?: me)?|get)\\s+(?:up\\s+)?(?:the|my)\\s+(.+?)$",
        RegexOption.IGNORE_CASE)

    /**
     * "Bring back the one from the interview prep" -> "interview prep". Only phrasings that clearly point at
     * something already made count, so "open the garage" still goes to Atlas.
     */
    fun recallQuery(text: String): String? {
        val t = text.trim().trimEnd('.', '!', '?')
        val m = RECALL.find(t) ?: return null
        var q = m.groupValues[1].trim()
        val pointsAtFace = Regex("\\b(one|face|board|workspace|screen|page|thing)\\b", RegexOption.IGNORE_CASE).containsMatchIn(q)
        q = q.replace(Regex("^(?:one|face|board|workspace|screen|thing)\\s+(?:from|for|about|on)\\s+(?:the\\s+|my\\s+)?", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+(?:one|face|board|workspace|screen|page|thing)$", RegexOption.IGNORE_CASE), "").trim()
        val onlyTheWord = Regex("^(?:one|face|board|workspace|screen|page|thing)$", RegexOption.IGNORE_CASE).matches(q)
        return if (pointsAtFace && !onlyTheWord && q.length >= 3) q else null
    }

    /** A starter face for a common need, built on the phone. Atlas makes better ones; this is for when it can't be reached. */
    fun template(need: String): Pair<String, JSONObject>? {
        val t = need.lowercase()
        fun has(vararg w: String) = w.any { Regex("\\b${Regex.escape(it)}").containsMatchIn(t) }
        fun b(type: String, title: String = "", vararg kv: Pair<String, Any>) =
            JSONObject().put("type", type).also { o -> if (title.isNotBlank()) o.put("title", title); kv.forEach { (k, v) -> o.put(k, v) } }
        fun list(vararg items: String) = JSONArray().apply { items.forEach { put(JSONObject().put("text", it)) } }
        fun asks(vararg items: Pair<String, String>) = JSONArray().apply { items.forEach { (l, a) -> put(JSONObject().put("label", l).put("ask", a)) } }
        val (title, blocks) = when {
            has("where do we stand", "money", "budget", "debt", "runway", "finances", "savings", "the count", "income") -> "The Count" to listOf(
                b("text", "", "text" to "Figures stay blank until they come from a real record."),
                b("numbers", "Where we stand", "items" to JSONArray().apply {
                    listOf("Income this month" to "$", "Debt left" to "$", "Runway" to "months", "Saved this month" to "$").forEach { (l, u) ->
                        put(JSONObject().put("label", l).put("value", "").put("unit", u)) } }),
                b("goals", "", "area" to "Money"),
                b("scratch", "Notes", "hint" to "Where each figure came from"),
                b("actions", "", "items" to asks("Build the ledger with me" to "Help me fill in where we stand: income, debts and runway. Ask me for each figure one at a time; don't guess any.")))
            has("interview", "application", "apply", "applying", "job", "offer", "recruiter") -> "Application workspace" to listOf(
                b("roles"),
                b("checklist", "Before the conversation", "items" to list("Read up on the company and the role", "Pick three stories that fit the role",
                    "Write the questions to ask them", "Know your number: floor and target", "Send a thank-you note after")),
                b("compass"),
                b("people", "", "filter" to "all"),
                b("scratch", "Notes", "hint" to "What they said, names, next steps"),
                b("actions", "", "items" to asks("Practice with me" to "Run a short mock interview with me for the role I'm preparing for. One question at a time.",
                    "Draft a thank-you" to "Draft a short thank-you note for my last interview for me to send myself.")))
            has("trip", "travel", "vacation", "flight", "hotel", "packing", "pack for") -> "Trip board" to listOf(
                b("calendar", "Coming up", "days" to 14),
                b("checklist", "Before we go", "items" to list("Confirm where we're staying", "Plan the drive or flights", "Arrange care for the pets", "Pack")),
                b("scratch", "Plans", "hint" to "Dates, addresses, ideas"),
                b("actions", "", "items" to asks("Make a packing list" to "Make me a packing list for this trip as a checklist.")))
            has("session", "d&d", "dnd", "campaign", "dungeon") -> "Session board" to listOf(
                b("calendar", "Next sessions", "days" to 14, "query" to "session"),
                b("checklist", "Prep", "items" to list("Recap last session", "What the players want next", "One new location", "One new character", "Loot and rewards")),
                b("scratch", "Notes", "hint" to "Ideas for the table"))
            has("reach out", "follow up", "follow-up", "network", "people", "contacts", "who should i") -> "People to reach" to listOf(
                b("people", "", "filter" to "due"),
                b("people", "Everyone", "filter" to "all"),
                b("actions", "", "items" to asks("Who should I reach?" to "Look at my people, roles and compass and suggest who I should reach out to this week and why.")))
            has("week", "review", "sunday") -> "This week" to listOf(
                b("goals"), b("habits"), b("journal", "", "days" to 7), b("step"),
                b("actions", "", "items" to asks("Start my review" to "Let's do my weekly review, one question at a time.")))
            has("day", "today", "morning", "plan my", "focus", "tomorrow") -> "Today" to listOf(
                b("top3"), b("calendar", "", "days" to 1), b("tasks"), b("habits"),
                b("actions", "", "items" to asks("Plan my day" to "Help me plan today: propose my top three from what's open, then set them when I agree.")))
            else -> return null
        }
        return title to JSONObject().put("need", need.trim()).put("blocks", JSONArray().apply { blocks.forEach { put(it) } })
    }
}
