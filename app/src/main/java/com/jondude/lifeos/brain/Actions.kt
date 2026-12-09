package com.jondude.lifeos.brain

import android.content.Context
import com.jondude.lifeos.act.Home
import com.jondude.lifeos.act.Jobs
import com.jondude.lifeos.act.Phone
import com.jondude.lifeos.act.Reminders
import com.jondude.lifeos.core.ActionRecord
import com.jondude.lifeos.core.Energy
import com.jondude.lifeos.core.Feed
import com.jondude.lifeos.core.Idea
import com.jondude.lifeos.core.Logic
import com.jondude.lifeos.core.Note
import com.jondude.lifeos.core.Proposed
import com.jondude.lifeos.core.Role
import com.jondude.lifeos.core.Step
import com.jondude.lifeos.core.Store
import com.jondude.lifeos.core.Tools
import com.jondude.lifeos.hub.CalendarRepo
import com.jondude.lifeos.hub.Tasks
import com.jondude.lifeos.make.Kind
import com.jondude.lifeos.make.SpecError
import com.jondude.lifeos.make.Workshop
import com.jondude.lifeos.work.Proactive
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Green / Amber / Red. Green acts at once and can be undone (or is a harmless phone action).
 * Amber waits for Jon's tap. Red is never done; it's only logged.
 */
object Actions {
    /** What a green action did: the undo handle, and whether it worked. */
    private data class Outcome(val undoRef: String = "", val ok: Boolean = true, val note: String = "")

    suspend fun handle(ctx: Context, p: Proposed): ActionRecord {
        val zone = Tools.zone(p.type, p.args)
        var label = Tools.label(p.type, p.args)
        val payload = JSONObject(p.args.toString()).put("type", p.type).toString()
        val code = Tools.code(p.type)
        val detail = detail(p)
        val rec = when (zone) {
            "green" -> {
                val feed = Feed.start(code, detail)
                val out = try { runGreen(ctx, p) } catch (e: Exception) { Outcome(ok = false, note = e.message?.take(60).orEmpty()) }
                Feed.finish(feed, if (out.ok) "ok" else "fail", out.note)
                if (!out.ok) label += " (didn't work${if (out.note.isNotBlank()) ": ${out.note}" else ""})"
                ActionRecord(zone = zone, label = label, state = if (out.ok) "done" else "failed", payload = payload, undoRef = out.undoRef)
            }
            "amber" -> {
                Feed.start(code, detail, "wait")
                ActionRecord(zone = zone, label = label, state = "pending", payload = payload)
            }
            else -> {
                Feed.note(code, detail, "deny", "not allowed")
                ActionRecord(zone = zone, label = label, state = "refused", payload = payload)
            }
        }
        Store.actions.add(rec)
        return rec
    }

    private fun detail(p: Proposed): String {
        val a = p.args
        return listOf("text", "title", "fact", "target", "destination", "command", "topic", "task", "to", "action", "query", "question")
            .firstNotNullOfOrNull { k -> a.optString(k).takeIf { it.isNotBlank() } }
            ?: when (p.type) {
                "set_timer" -> "${a.optInt("minutes")} min"
                "set_alarm" -> "%d:%02d".format(a.optInt("hour"), a.optInt("minute"))
                "flashlight" -> if (a.optBoolean("on", true)) "on" else "off"
                "agenda" -> "day +${a.optInt("day_offset", 0)}"
                else -> ""
            }
    }

    private suspend fun runGreen(ctx: Context, p: Proposed): Outcome {
        val a = p.args
        return when (p.type) {
            "add_idea" -> Idea(text = a.optString("text")).also { Store.ideas.add(it); VaultSync.ideas() }.let { Outcome("idea:${it.id}") }
            "add_note" -> Note(title = a.optString("title", "Note"), body = a.optString("text")).also {
                Store.notes.add(it); VaultSync.note(it)
            }.let { Outcome("note:${it.id}") }
            "log_energy" -> Energy(text = a.optString("text"), kind = if (a.optString("kind") == "drain") "drain" else "energy").also {
                Store.energy.add(it); VaultSync.compass()
            }.let { Outcome("energy:${it.id}") }
            "add_role" -> Role(title = a.optString("title"), company = a.optString("company"), notes = a.optString("notes"),
                link = a.optString("link")).also { Store.roles.add(it); VaultSync.roles() }.let { Outcome("role:${it.id}") }
            "set_step" -> Step(week = Logic.weekId(System.currentTimeMillis()), text = a.optString("text")).also {
                Store.steps.add(it); VaultSync.steps()
            }.let { Outcome("step:${it.id}") }
            "remember" -> Idea(text = a.optString("fact"), status = "kept").also { Store.facts.add(it); VaultSync.memory() }
                .let { Outcome("fact:${it.id}") }
            "vault_note" -> { VaultSync.journal("- ${SimpleDateFormat("h:mm a", Locale.US).format(java.util.Date())} (Atlas): ${a.optString("text")}"); Outcome() }
            "open" -> Phone.open(ctx, a.optString("target")).let { (ok, what) -> Outcome(ok = ok, note = what) }
            "navigate" -> Outcome(ok = Phone.navigate(ctx, a.optString("destination")))
            "set_timer" -> Outcome(ok = Phone.timer(ctx, a.optInt("minutes", 5), a.optString("label")))
            "set_alarm" -> Outcome(ok = Phone.alarm(ctx, a.optInt("hour", 7), a.optInt("minute", 0), a.optString("label")))
            "media" -> Phone.media(ctx, a.optString("action")).let { Outcome(ok = it.isNotBlank(), note = it) }
            "flashlight" -> { val on = a.optBoolean("on", true); Outcome(if (on) "torch:on" else "", Phone.torch(ctx, on)) }
            "remind" -> {
                val at = parseStart(a.optString("at"))
                val id = com.jondude.lifeos.core.newId()
                if (at == null || !Reminders.set(ctx, id, a.optString("text"), at)) Outcome(ok = false, note = "bad or past time")
                else Outcome("remind:$id")
            }
            "research" -> { Jobs.research(ctx, a.optString("topic")); Outcome(note = "running on Nexus") }
            "make" -> make(ctx, a)
            "show_made" -> {
                val m = Workshop.find(a.optString("title").ifBlank { a.optString("id") })
                if (m == null) Outcome(ok = false, note = "nothing made by that name")
                else { if (!Workshop.present(m.id)) Proactive.notify(ctx, 4000 + (m.id.hashCode() and 0xfff), m.title, "Tap to open it.", "made:${m.id}"); Outcome(note = m.title) }
            }
            "home" -> Home.command(a.optString("command")).let { r ->
                Outcome(ok = !r.startsWith("Couldn't") && !r.contains("isn't connected") && !r.contains("couldn't do"), note = r.take(48))
            }
            else -> Outcome(ok = false)
        }
    }

    /** Makes (or replaces) a thing in the workshop and brings it up. With only a request, Hermes builds it in the background. */
    private fun make(ctx: Context, a: JSONObject): Outcome {
        val kind = a.optString("kind")
        val title = a.optString("title").ifBlank { a.optString("name") }
        val replaces = a.optString("replaces").ifBlank { a.optString("replace") }
        val content = Workshop.content(a)
        if (a.optString("request").isNotBlank() && content.length() == 0) {
            Jobs.make(ctx, kind, title, a.optString("request"), replaces)
            return Outcome(note = "building on Nexus")
        }
        return try {
            val (m, edited) = Workshop.make(kind, title, a, replaces = replaces)
            VaultSync.made(m)
            if (!Workshop.present(m.id)) Proactive.notify(ctx, 4000 + (m.id.hashCode() and 0xfff),
                "Atlas made: ${m.title}", "${Kind.noun(m.kind).replaceFirstChar { it.uppercase() }} · ${m.summary}. Tap to open it.", "made:${m.id}")
            Outcome("made:${m.id}", note = if (edited) "v${m.version}" else m.summary)
        } catch (e: SpecError) {
            Outcome(ok = false, note = e.message.orEmpty())
        }
    }

    /** Jon tapped Do it on an Amber action. */
    suspend fun confirm(ctx: Context, rec: ActionRecord): ActionRecord {
        val o = JSONObject(rec.payload)
        val type = o.optString("type")
        val feed = Feed.start(Tools.code(type), "authorized")
        var ref = ""
        var state = "done"
        var label = rec.label
        when (type) {
            "add_event" -> {
                val start = parseStart(o.optString("start"))
                val id = if (start == null) null else CalendarRepo.addEvent(ctx, o.optString("title"), start, o.optInt("minutes", 30))
                if (id == null) { state = "failed"; label += " (no calendar access or bad time)" } else ref = "event:$id"
            }
            "add_task" -> ref = Tasks.add(ctx, o.optString("title"), o.optString("due"))
            "complete_task" -> {
                Tasks.refresh(ctx)
                val q = o.optString("title").lowercase()
                val hit = Tasks.items.value.firstOrNull { !it.done && it.title.lowercase() == q }
                    ?: Tasks.items.value.firstOrNull { !it.done && it.title.lowercase().contains(q) }
                if (hit == null) { state = "failed"; label += " (no open task matched)" } else Tasks.complete(ctx, hit)
            }
            "text" -> label = Phone.composeText(ctx, o.optString("to"), o.optString("message"))
            "call" -> label = Phone.dial(ctx, o.optString("to"))
            "email" -> label = Phone.composeEmail(ctx, o.optString("to"), o.optString("subject"), o.optString("body"))
            "hermes_job" -> Jobs.job(ctx, o.optString("task"))
            "home" -> label = "Home: " + Home.command(o.optString("command"))
        }
        if (label.startsWith("I couldn't") || label.startsWith("Couldn't")) state = "failed"
        Feed.finish(feed, if (state == "done") "ok" else "fail")
        val done = rec.copy(state = state, undoRef = ref, label = label)
        Store.actions.upsert(done)
        return done
    }

    fun decline(rec: ActionRecord) {
        Store.actions.upsert(rec.copy(state = "declined"))
        Feed.note(Tools.code(JSONObject(rec.payload).optString("type")), "declined", "deny")
    }

    suspend fun undo(ctx: Context, rec: ActionRecord) {
        val (kind, id) = rec.undoRef.split(":", limit = 2).let { (it.getOrNull(0) ?: "") to (it.getOrNull(1) ?: "") }
        when (kind) {
            "idea" -> { Store.ideas.remove(id); VaultSync.ideas() }
            "note" -> Store.notes.remove(id)
            "energy" -> { Store.energy.remove(id); VaultSync.compass() }
            "role" -> { Store.roles.remove(id); VaultSync.roles() }
            "step" -> { Store.steps.remove(id); VaultSync.steps() }
            "fact" -> { Store.facts.remove(id); VaultSync.memory() }
            "remind" -> Reminders.cancel(ctx, id)
            "torch" -> Phone.torch(ctx, false)
            "made" -> Workshop.undo(id)
            "event" -> id.toLongOrNull()?.let { CalendarRepo.deleteEvent(ctx, it) }
            "gtask", "task" -> Tasks.delete(ctx, rec.undoRef)
        }
        Store.actions.upsert(rec.copy(state = "undone"))
        Feed.note("SYS.UNDO", rec.label, "ok")
    }

    fun parseStart(s: String): Long? {
        for (f in listOf("yyyy-MM-dd'T'HH:mm", "yyyy-MM-dd HH:mm", "yyyy-MM-dd'T'HH:mm:ss")) {
            try { return SimpleDateFormat(f, Locale.US).parse(s.trim())?.time } catch (_: Exception) {}
        }
        return null
    }

    fun today(): List<ActionRecord> {
        val day = Logic.dayId(System.currentTimeMillis())
        return Store.actions.all.filter { Logic.dayId(it.ts) == day }
    }
}
