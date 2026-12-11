package com.jondude.lifeos.act

import android.content.Context
import com.jondude.lifeos.brain.Http
import com.jondude.lifeos.brain.HttpError
import com.jondude.lifeos.brain.Nexus
import com.jondude.lifeos.brain.VaultSync
import com.jondude.lifeos.core.Feed
import com.jondude.lifeos.core.Msg
import com.jondude.lifeos.core.Prefs
import com.jondude.lifeos.core.Store
import com.jondude.lifeos.make.Kind
import com.jondude.lifeos.make.Made
import com.jondude.lifeos.make.Research
import com.jondude.lifeos.make.ResearchJob
import com.jondude.lifeos.make.Workshop
import com.jondude.lifeos.voice.Speaker
import com.jondude.lifeos.work.Proactive
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Research faces and the jobs behind them. The job runs in the research service on Nexus (nexus/lifeos_server.py,
 * /research); the face here shows it working (stage, sources read, blocks built, time) and then becomes the report.
 * Closing the app never stops a job: opening the face again picks it back up, and a report started on another
 * device (the tablet, the desk) shows up here too.
 */
object ResearchJobs {
    private val polling = ConcurrentHashMap<String, Job>()
    /** Faces whose job is being started right now, so nothing else mistakes them for lost. */
    private val starting: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val lock = Any()

    private val base get() = Prefs.vaultUrl

    /** Off only in the screenshot tests, so a face can be drawn mid-job without reaching for Nexus. */
    @Volatile var watching = true

    /** Opens a research face for [topic] at once and starts the job on Nexus. Returns the face and any gentle word about the hour. */
    fun start(ctx: Context, topic: String): Pair<Made, String> {
        val now = System.currentTimeMillis()
        val earlier = researchFaces().map { it.created }
        val nudge = Research.nudge(now, earlier)
        val (m, _) = Workshop.make(Kind.FACE, topic.take(60), Research.startSpec(topic, now, nudge), source = "research")
        Feed.note("RESEARCH.START", topic.take(60), "run", "opening the face")
        send(ctx.applicationContext, m.id, JSONObject().put("topic", topic))
        return m to nudge
    }

    /** A follow-up on a finished report: a new job that updates the same face in place. */
    fun followUp(ctx: Context, madeId: String, ask: String): Boolean {
        val m = Store.made.get(madeId) ?: return false
        val job = Research.jobOf(m.specJson) ?: return false
        val done = job.optString("done_job")
        if (job.optString("state") == "working" || done.isBlank() || ask.isBlank()) return false
        edit(madeId) { s -> Research.withJob(s) {
            it.put("state", "working").put("stage", Research.STAGES.first()).put("follow", ask.trim().take(300))
                .put("sources", 0).put("blocks", 0).put("error", "").put("started", System.currentTimeMillis()).put("nudge", "")
                .put("plan", org.json.JSONArray()).put("recent", org.json.JSONArray()).put("step", 0)
        } }
        send(ctx.applicationContext, madeId, JSONObject().put("follow_up", ask.trim()).put("base", done))
        return true
    }

    /** Tries a stopped job again: the same follow-up if that's what stopped, otherwise the whole topic. */
    fun retry(ctx: Context, madeId: String) {
        val m = Store.made.get(madeId) ?: return
        val job = Research.jobOf(m.specJson) ?: return
        val again = job.optString("last_follow")
        if (again.isNotBlank() && job.optString("done_job").isNotBlank()) {
            edit(madeId) { s -> Research.withJob(s) { it.put("state", "done").put("last_follow", "") } }
            followUp(ctx, madeId, again)
            return
        }
        edit(madeId) { s -> Research.withJob(s) {
            it.put("state", "working").put("stage", Research.STAGES.first()).put("sources", 0).put("blocks", 0)
                .put("error", "").put("job", "").put("started", System.currentTimeMillis())
                .put("plan", org.json.JSONArray()).put("recent", org.json.JSONArray()).put("step", 0)
        } }
        send(ctx.applicationContext, madeId, JSONObject().put("topic", job.optString("topic").ifBlank { m.title }))
    }

    /** Stops the job. The face says so in plain words; a report from before a follow-up stays as it was. */
    fun cancel(madeId: String) {
        val m = Store.made.get(madeId) ?: return
        val job = Research.jobOf(m.specJson) ?: return
        val id = job.optString("job")
        polling.remove(madeId)?.cancel()
        stopped(madeId, "cancelled", "")
        if (id.isBlank() || base.isBlank()) return
        Jobs.scope.launch {
            try { Http.postJson("$base/research/$id/cancel", JSONObject(), Nexus.headers(), 10_000) } catch (_: Exception) {
                edit(madeId) { s -> Research.withJob(s) { it.put("error", "I couldn't reach Nexus to stop it, so it may still finish there.") } }
            }
        }
    }

    /** Called as a research face opens: picks a running job back up, or says plainly that one was lost. */
    fun attach(ctx: Context, madeId: String) {
        val m = Store.made.get(madeId) ?: return
        val job = Research.jobOf(m.specJson) ?: return
        if (!watching || job.optString("state") != "working" || madeId in starting) return
        val id = job.optString("job")
        if (id.isBlank()) stopped(madeId, "failed", "This didn't reach Nexus before the app closed. Retry starts it again.")
        else poll(ctx.applicationContext, madeId, id)
    }

    /**
     * Keeps every research face in step with Nexus: running jobs are watched (so a finished one can tell him),
     * and reports started on another device, or kept from before a reinstall, appear in the library.
     */
    suspend fun sync(ctx: Context) {
        if (base.isBlank()) return
        val app = ctx.applicationContext
        researchFaces().forEach { attach(app, it.id) }
        if (starting.isNotEmpty()) return
        val list = try { Http.getJson("$base/research?limit=50", Nexus.headers(), 8_000).optJSONArray("jobs") } catch (_: Exception) { null } ?: return
        val jobs = (0 until list.length()).mapNotNull { list.optJSONObject(it)?.let(ResearchJob::from) }.filter { it.id.isNotBlank() }
        val gone = Prefs.researchGone.split(',').toSet()
        val superseded = jobs.filter { it.state == "done" && it.base.isNotBlank() }.map { it.base }.toSet()
        for (j in jobs.reversed()) {   // oldest first, so a follow-up lands on the face its report came from
            if (j.id in gone || j.state !in setOf("working", "done")) continue
            val faces = researchFaces()
            val mine = faces.firstOrNull { f -> Research.jobOf(f.specJson)?.let { it.optString("job") == j.id || it.optString("done_job") == j.id } == true }
            if (mine != null) continue
            val parent = j.base.takeIf { it.isNotBlank() }?.let { b -> faces.firstOrNull { Research.jobOf(it.specJson)?.optString("done_job") == b } }
            if (parent != null) {
                if (Research.jobOf(parent.specJson)?.optString("state") == "working") continue
                if (j.state == "done") fetchAndFinish(app, parent.id, j.id, quiet = true)
                continue
            }
            if (j.id in superseded || j.base.isNotBlank() && j.base in gone) continue
            val started = System.currentTimeMillis()
            val (m, _) = Workshop.make(Kind.FACE, j.title.ifBlank { j.topic }.take(60),
                Research.withJob(Research.startSpec(j.topic, started)) { it.put("job", j.id).put("stage", j.stage) }, source = "research")
            if (j.state == "done") fetchAndFinish(app, m.id, j.id, quiet = true) else poll(app, m.id, j.id)
        }
    }

    /** Marks a finished report as looked at, so Core stops pointing at it. */
    fun seen(madeId: String) {
        val j = Store.made.get(madeId)?.let { Research.jobOf(it.specJson) } ?: return
        if (j.optString("state") == "done" && !j.optBoolean("seen", true)) edit(madeId) { s -> Research.withJob(s) { it.put("seen", true) } }
    }

    /** Called when a face is deleted, so its report isn't brought back from Nexus. */
    fun forget(m: Made) {
        val job = Research.jobOf(m.specJson) ?: return
        val ids = listOf(job.optString("job"), job.optString("done_job")).filter { it.isNotBlank() }
        if (ids.isEmpty()) return
        Prefs.researchGone = (Prefs.researchGone.split(',').filter { it.isNotBlank() } + ids).distinct().takeLast(200).joinToString(",")
    }

    fun researchFaces(): List<Made> = Store.made.all.filter { it.kind == Kind.FACE && Research.isResearch(it.specJson) }

    /** Faces with a job running right now, for the line on Core. */
    fun runningFaces(all: List<Made>): List<Made> = all.filter { it.kind == Kind.FACE && Research.jobOf(it.specJson)?.optString("state") == "working" }

    // ---------- Talking to Nexus ----------

    private fun send(app: Context, madeId: String, body: JSONObject) {
        if (base.isBlank()) {
            stopped(madeId, "failed", "Nexus isn't set up yet, so there's nowhere to run the research. Systems finds it on your tailnet.")
            return
        }
        starting += madeId
        Jobs.scope.launch {
            try {
                val j = ResearchJob.from(Http.postJson("$base/research", body, Nexus.headers(), 15_000))
                edit(madeId) { s -> Research.applyProgress(s, j, System.currentTimeMillis()) }
                starting -= madeId
                poll(app, madeId, j.id)
            } catch (e: Exception) {
                starting -= madeId
                stopped(madeId, "failed", plain(e))
            }
        }
    }

    private fun poll(app: Context, madeId: String, jobId: String) {
        if (polling[madeId]?.isActive == true) return
        val loop = Jobs.scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            Jobs.running.value++
            var misses = 0
            try {
                while (isActive) {
                    try {
                        val j = ResearchJob.from(Http.getJson("$base/research/$jobId", Nexus.headers(), 10_000))
                        misses = 0
                        when (j.state) {
                            "working" -> edit(madeId) { s -> Research.applyProgress(s, j, System.currentTimeMillis()) }
                            "done" -> { finish(app, madeId, j, quiet = false); break }
                            else -> { stopped(madeId, j.state, Research.stoppedLine(j.state, j.error)); break }
                        }
                    } catch (e: HttpError) {
                        if (e.code == 404) { stopped(madeId, "failed", "Nexus doesn't have this job any more (the research service may have been reinstalled). Retry starts it again."); break }
                        misses++
                    } catch (_: Exception) { misses++ }
                    if (misses == 3) edit(madeId) { s -> Research.withJob(s) { it.put("error", "Can't reach Nexus right now. The job keeps running there; I'll pick it back up.") } }
                    val showing = Workshop.foreground && Workshop.showing.value == madeId
                    delay(if (showing) 2_000L else if (Workshop.foreground) 6_000L else 20_000L)
                }
            } finally {
                Jobs.running.value--
                polling.remove(madeId)
            }
        }
        polling.putIfAbsent(madeId, loop)?.let { loop.cancel(); return }
        loop.start()
    }

    private suspend fun fetchAndFinish(app: Context, madeId: String, jobId: String, quiet: Boolean) {
        try {
            val j = ResearchJob.from(Http.getJson("$base/research/$jobId", Nexus.headers(), 10_000))
            if (j.state == "done") finish(app, madeId, j, quiet)
        } catch (_: Exception) {}
    }

    private fun finish(app: Context, madeId: String, j: ResearchJob, quiet: Boolean) {
        val m = Store.made.get(madeId) ?: return
        val spec = Research.reportSpec(m.specJson, j, System.currentTimeMillis())
        val title = j.report?.optString("title").orEmpty().ifBlank { j.title }.ifBlank { m.title }.take(60)
        val summary = j.report?.optString("summary").orEmpty().ifBlank { j.summary }
        val (nm, _) = try { Workshop.make(Kind.FACE, title, spec, source = "research", replaces = madeId) } catch (_: Exception) {
            stopped(madeId, "failed", "The report came back in a shape I couldn't open. Retry runs it again."); return
        }
        VaultSync.made(nm)
        Feed.note("RESEARCH.DONE", title, "ok", "${Research.jobOf(nm.specJson)?.optInt("sources") ?: 0} sources")
        if (quiet) { seen(madeId); return }
        val line = Research.readyLine(title, summary)
        Store.addChat(Msg(role = "atlas", text = line))
        val looking = Workshop.foreground && Workshop.showing.value == madeId
        if (looking) seen(madeId)
        if (!looking) {
            Proactive.notify(app, 5000 + (madeId.hashCode() and 0xfff), "Report ready: $title", "$line Tap to open it.", "made:$madeId")
            if (Workshop.foreground && Prefs.speakReplies) Speaker.speak(line)
        }
    }

    /** Ends the job on the face. A follow-up that stops leaves the report from before in place, and says so. */
    private fun stopped(madeId: String, state: String, why: String) = edit(madeId) { s -> Research.withJob(s) { b ->
        val follow = b.optString("follow")
        if (follow.isNotBlank() && b.optString("done_job").isNotBlank()) {
            b.put("state", "done").put("job", b.optString("done_job")).put("stage", Research.STAGES.last()).put("follow", "")
                .put("last_follow", if (state == "cancelled") "" else follow)
                .put("error", if (state == "cancelled") "You stopped the update, so this is the report from before."
                    else "The update on \"$follow\" didn't finish: ${why.replaceFirstChar { it.lowercase() }}")
        } else b.put("state", state).put("error", if (state == "cancelled") Research.stoppedLine(state, "") else why)
    } }

    private fun edit(madeId: String, f: (JSONObject) -> JSONObject) = synchronized(lock) {
        val m = Store.made.get(madeId) ?: return@synchronized
        Store.made.upsert(m.copy(spec = f(m.specJson).toString()))
    }

    /** What went wrong reaching Nexus, in words Jon can act on. */
    fun plain(e: Exception): String = when {
        e is HttpError && e.code == 404 -> "The service on Nexus is older than this app and doesn't do research yet. Update it on Nexus (git pull, then nexus/install.sh), then Retry."
        e is HttpError && e.code == 403 -> "Nexus didn't recognise this device. It lets in your own devices on your tailnet."
        e is HttpError && e.code in 400..499 -> Regex("\"detail\"\\s*:\\s*\"([^\"]+)\"").find(e.message.orEmpty())?.groupValues?.get(1) ?: "Nexus turned that down (${e.code})."
        e is HttpError -> "The research service on Nexus had a problem (${e.code}). Retry runs it again."
        else -> "I couldn't reach Nexus to start the research. Check you're on your tailnet, then Retry."
    }
}
