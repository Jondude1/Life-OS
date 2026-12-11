package com.jondude.lifeos.make

import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/** Where a research job on Nexus stands, as the research service reports it. */
data class ResearchJob(
    val id: String,
    val topic: String = "",
    val followUp: String = "",
    val base: String = "",
    /** working, done, failed or cancelled */
    val state: String = "working",
    val stage: String = Research.STAGES.first(),
    val sources: Int = 0,
    val blocks: Int = 0,
    val title: String = "",
    val summary: String = "",
    val error: String = "",
    val report: JSONObject? = null,
    /** The questions it set out to answer, the one it's on, and the last few pages it read. */
    val plan: List<String> = emptyList(),
    val step: Int = 0,
    val recent: List<Pair<String, String>> = emptyList(),
) {
    val working get() = state == "working"

    companion object {
        fun from(o: JSONObject) = ResearchJob(
            id = o.optString("job_id").ifBlank { o.optString("id") },
            topic = o.optString("topic"), followUp = o.optString("follow_up"), base = o.optString("base"),
            state = o.optString("state", "working").takeIf { it in Research.STATES } ?: "failed",
            stage = o.optString("stage").ifBlank { Research.STAGES.first() },
            sources = o.optInt("sources", 0), blocks = o.optInt("blocks", 0),
            title = o.optString("title"), summary = o.optString("summary"), error = o.optString("error"),
            report = o.optJSONObject("report"),
            plan = o.optJSONArray("plan")?.let { p -> (0 until p.length()).map { p.optString(it) }.filter { it.isNotBlank() } } ?: emptyList(),
            step = o.optInt("step", 0),
            recent = o.optJSONArray("recent")?.let { r -> (0 until r.length()).mapNotNull { i ->
                r.optJSONObject(i)?.let { it.optString("title") to it.optString("url") } } } ?: emptyList(),
        )
    }
}

/**
 * Research the way Jon wants it: ask, watch Atlas work, get a report made to be looked at. The job runs on Nexus
 * (so closing the app never stops it); here is the pure part: which asks are research, what the face holds while
 * the job works, and how a finished report becomes face blocks, checked like anything else Atlas makes.
 */
object Research {
    val STAGES = listOf("Planning", "Searching", "Reading", "Building the report", "Done")
    val STATES = setOf("working", "done", "failed", "cancelled")
    /** What a finished report may hold. Anything else the worker sends is dropped. */
    private val REPORT_TYPES = setOf("text", "numbers", "chart", "image", "sources")

    private val ROUTE = Regex(
        "^(?:(?:hey|ok|okay)\\s+atlas[,.]?\\s+)?(?:please\\s+|can you\\s+|could you\\s+|would you\\s+|i need you to\\s+|i want you to\\s+)?" +
            "(research|look into|dig into|find out|compare)\\s+(.+)$",
        RegexOption.IGNORE_CASE,
    )
    private val VAGUE = Regex("^(?:it|this|that|them|those|these|something|anything|stuff|more|for me)$", RegexOption.IGNORE_CASE)

    /**
     * "Research family Wi-Fi bird cameras for my aunt" -> "family Wi-Fi bird cameras for my aunt". Only look-it-up
     * asks with a real topic count; a plain question ("what time is it?") or "look into it" still goes to Atlas.
     */
    fun route(text: String): String? {
        val t = text.trim().trimEnd('.', '!', '?').trim()
        val m = ROUTE.find(t) ?: return null
        val verb = m.groupValues[1].lowercase()
        var topic = m.groupValues[2].trim()
            .replace(Regex("^(?:about|on|up on|up)\\s+", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+for me$", RegexOption.IGNORE_CASE), "").trim()
        // "Find out" needs something to find: "find out about X", "find out whether…", "find out which…".
        if (verb == "find out" && m.groupValues[2].trim().split(' ').size < 2) return null
        if (VAGUE.matches(topic) || topic.length < 3) return null
        if (verb == "compare") topic = "compare $topic"
        return topic.take(300).replaceFirstChar { it.uppercase() }
    }

    /** The job block a research face opens with: the topic, the stage, the counters. */
    fun jobBlock(topic: String, job: String = "", state: String = "working", stage: String = STAGES.first(), sources: Int = 0,
                 blocks: Int = 0, started: Long = 0L, error: String = "", follow: String = "", doneJob: String = "", nudge: String = ""): JSONObject =
        JSONObject().put("type", "research").put("topic", topic).put("job", job).put("state", state).put("stage", stage)
            .put("sources", sources).put("blocks", blocks).put("started", started).put("updated", started)
            .put("error", error).put("follow", follow).put("done_job", doneJob).put("nudge", nudge)

    /** A research face before anything has come back: the topic at the top and the work already starting. */
    fun startSpec(topic: String, started: Long, nudge: String = ""): JSONObject = JSONObject().put("need", topic)
        .put("blocks", JSONArray().put(jobBlock(topic, started = started, nudge = nudge)))

    /** The job block of a face, if it's a research face. */
    fun jobOf(spec: JSONObject): JSONObject? {
        val arr = spec.optJSONArray("blocks") ?: return null
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.takeIf { it.optString("type") == "research" }?.let { return it }
        return null
    }

    fun isResearch(spec: JSONObject) = jobOf(spec) != null

    /** The report's sources in order, so a citation [n] can open the nth. */
    fun sourceUrls(spec: JSONObject): List<String> {
        val arr = spec.optJSONArray("blocks") ?: return emptyList()
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.takeIf { it.optString("type") == "sources" }?.let { b ->
            val items = b.optJSONArray("items") ?: return emptyList()
            return (0 until items.length()).map { Face.webUrl(items.optJSONObject(it)?.optString("url")).orEmpty() }
        }
        return emptyList()
    }

    /** How long the job took, from its block: "4:12". Blank if it can't tell. */
    fun took(job: JSONObject): String {
        val started = job.optLong("started"); val updated = job.optLong("updated")
        return if (started > 0 && updated > started) elapsed(updated - started) else ""
    }

    /** The short stage names the stepper shows under its dots. */
    val SHORT = listOf("Plan", "Search", "Read", "Build", "Done")

    /** The face with its job block changed by [f]; the report under it stays as it is. */
    fun withJob(spec: JSONObject, f: (JSONObject) -> Unit): JSONObject {
        val o = JSONObject(spec.toString())
        jobOf(o)?.let(f)
        return o
    }

    /** Copies what the service says about the job onto the face's job block (a report is put in separately). */
    fun applyProgress(spec: JSONObject, j: ResearchJob, now: Long): JSONObject = withJob(spec) { b ->
        b.put("job", j.id).put("state", if (j.state == "done") "working" else j.state).put("stage", if (j.state == "done") STAGES[3] else j.stage)
            .put("sources", j.sources).put("blocks", j.blocks).put("error", j.error).put("updated", now)
            .put("plan", JSONArray().apply { j.plan.take(6).forEach { put(it) } }).put("step", j.step)
            .put("recent", JSONArray().apply { j.recent.takeLast(5).forEach { (t, u) -> put(JSONObject().put("title", t).put("url", u)) } })
    }

    /**
     * A finished job's report as face blocks, checked like anything the workshop makes. A report that doesn't hold
     * up falls back to one text block with the plain-language summary, so a bad answer reads as text, never a crash.
     */
    fun reportBlocks(j: ResearchJob): List<JSONObject> {
        val r = j.report
        val good = try {
            if (r == null) emptyList() else Face.spec(JSONObject().put("blocks", r.optJSONArray("blocks") ?: JSONArray()))
                .blocks.filter { it.type in REPORT_TYPES }
        } catch (_: Exception) { emptyList() }
        val summary = (r?.optString("summary") ?: "").ifBlank { j.summary }.trim()
        if (good.none { it.type != "sources" }) {
            val text = summary.ifBlank { "The report came back without anything I could show. Ask again and I'll run it once more." }
            return listOf(JSONObject().put("type", "text").put("text", text)) + good.filter { it.type == "sources" }.map { it.json() }
        }
        val lead = if (summary.isNotBlank() && good.first().let { it.type != "text" || it.args.optString("text") != summary })
            listOf(JSONObject().put("type", "text").put("text", summary)) else emptyList()
        return lead + good.map { b -> b.json().also { it.remove("key") } }
    }

    /** The face once the report is in: the job block (now done) and the report under it. */
    fun reportSpec(spec: JSONObject, j: ResearchJob, now: Long): JSONObject {
        val job = jobOf(spec) ?: jobBlock(j.topic)
        job.put("job", j.id).put("done_job", j.id).put("state", "done").put("stage", STAGES.last())
            .put("sources", sourcesIn(j)).put("blocks", j.blocks).put("error", "").put("follow", "").put("last_follow", "")
            .put("updated", now).put("nudge", "").put("seen", false).put("recent", JSONArray()).put("step", 0)
        return JSONObject(spec.toString()).put("blocks", JSONArray().put(job).apply { reportBlocks(j).forEach { put(it) } })
    }

    private fun sourcesIn(j: ResearchJob): Int {
        val arr = j.report?.optJSONArray("blocks") ?: return j.sources
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.takeIf { it.optString("type") == "sources" }?.let { b ->
            val items = b.optJSONArray("items") ?: return 0
            return (0 until items.length()).count { Face.webUrl(items.optJSONObject(it)?.optString("url")) != null }
        }
        return j.sources
    }

    /** How long it has been working, as a clock: 0:42, 3:05, 1:02:10. */
    fun elapsed(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }

    /** Where the job is among the stages, 0 to 4, for the stage track. */
    fun stageIndex(stage: String) = STAGES.indexOfFirst { it.equals(stage, ignoreCase = true) }.coerceAtLeast(0)

    /** What a stopped job says, in plain words, with what to do about it. */
    fun stoppedLine(state: String, error: String): String = when (state) {
        "cancelled" -> "You stopped this before it finished. Nothing was saved from it."
        else -> error.ifBlank { "The research stopped before it finished." }
    }

    /** The one line Atlas says when a report lands while Jon is elsewhere. Never the report itself. */
    fun readyLine(title: String, summary: String): String {
        val first = summary.trim().split(Regex("(?<=[.!?])\\s+")).firstOrNull().orEmpty().trim().take(180)
        val name = title.ifBlank { "your research" }
        return if (first.isNotBlank()) "Your report on $name is ready. The short version: $first" else "Your report on $name is ready."
    }

    /**
     * Atlas noticing the hour, the way a person beside him would: late at night, with research already started this
     * evening, one gentle line. It never stops anything; the job runs either way and the report waits for him.
     */
    fun nudge(now: Long, earlierStarts: List<Long>): String {
        val c = Calendar.getInstance().apply { timeInMillis = now }
        val h = c.get(Calendar.HOUR_OF_DAY)
        if (h in 5..22) return ""
        val tonight = earlierStarts.count { now - it in 0..(4 * 3_600_000L) }
        if (tonight < 1) return ""
        val clock = String.format(java.util.Locale.US, "%d:%02d %s", (h + 11) % 12 + 1, c.get(Calendar.MINUTE), if (h < 12) "AM" else "PM")
        val nth = when (tonight + 1) { 2 -> "second"; 3 -> "third"; 4 -> "fourth"; else -> "${tonight + 1}th" }
        return "It's $clock and this is your $nth report tonight. I'll keep working; it'll be here in the morning if you'd rather rest."
    }
}
