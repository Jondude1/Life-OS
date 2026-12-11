package com.jondude.lifeos.brain

import android.content.Context
import com.jondude.lifeos.act.Home
import com.jondude.lifeos.act.Jobs
import com.jondude.lifeos.act.ResearchJobs
import com.jondude.lifeos.act.Phone
import com.jondude.lifeos.act.Reminders
import com.jondude.lifeos.core.ActionRecord
import com.jondude.lifeos.core.Energy
import com.jondude.lifeos.core.Feed
import com.jondude.lifeos.core.Idea
import com.jondude.lifeos.core.Logic
import com.jondude.lifeos.core.Big3
import com.jondude.lifeos.core.Goal
import com.jondude.lifeos.core.Milestone
import com.jondude.lifeos.core.LifeLogic
import com.jondude.lifeos.core.LifeOps
import com.jondude.lifeos.core.Person
import com.jondude.lifeos.core.PeopleLogic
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
import com.jondude.lifeos.make.CollectionOps
import com.jondude.lifeos.make.Collections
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
        return listOf("text", "title", "name", "note", "item", "goal", "fact", "target", "destination", "command", "topic", "task", "to", "action", "query", "question")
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
            "research" -> {
                // A research face opens with the job already working on Nexus; it becomes the report when it lands.
                val topic = a.optString("topic").trim()
                if (topic.isBlank()) Outcome(ok = false, note = "no topic")
                else {
                    val (m, _) = ResearchJobs.start(ctx, topic)
                    Workshop.present(m.id)
                    Outcome(note = "research face open, running on Nexus")
                }
            }
            "make" -> make(ctx, a)
            "show_made" -> {
                val m = Workshop.find(a.optString("title").ifBlank { a.optString("id") })
                if (m == null) Outcome(ok = false, note = "nothing made by that name")
                else { if (!Workshop.present(m.id)) Proactive.notify(ctx, 4000 + (m.id.hashCode() and 0xfff), m.title, "Tap to open it.", "made:${m.id}"); Outcome(note = m.title) }
            }
            "open_screen" -> {
                val name = com.jondude.lifeos.make.Face.screenName(a.optString("name").ifBlank { a.optString("screen") })
                val m = name?.let { com.jondude.lifeos.make.FaceOps.screen(it) }
                if (m == null) Outcome(ok = false, note = "no screen by that name (life, career, hub or systems)") else {
                    if (a.optBoolean("pin", false)) com.jondude.lifeos.make.FaceOps.pin(m, true)
                    if (!Workshop.present(m.id)) Proactive.notify(ctx, 4000 + (m.id.hashCode() and 0xfff), m.title, "Tap to open it.", "made:${m.id}")
                    Outcome(note = m.title)
                }
            }
            "pin_face" -> {
                val t = a.optString("title").ifBlank { a.optString("id") }
                val m = com.jondude.lifeos.make.Face.screenName(t)?.let { com.jondude.lifeos.make.FaceOps.screen(it) }
                    ?: com.jondude.lifeos.make.FaceOps.find(t)
                if (m == null || m.kind != Kind.FACE) Outcome(ok = false, note = "no face by that name") else {
                    val was = com.jondude.lifeos.make.Face.pinned(m.specJson)
                    com.jondude.lifeos.make.FaceOps.pin(m, a.optBoolean("pinned", true))
                    Outcome("pin:${m.id}:$was", note = m.title)
                }
            }
            "guide" -> {
                val was = com.jondude.lifeos.core.GuideState.on
                com.jondude.lifeos.core.GuideState.setOn(a.optBoolean("on", true))
                Outcome("guide:$was")
            }
            "set_top3" -> {
                val items = a.optJSONArray("items")?.let { arr -> (0 until arr.length()).map { arr.optString(it) } }
                    ?: listOf(a.optString("text")).filter { it.isNotBlank() }
                val before = Store.big3Today()
                LifeOps.setTop3(items)
                Outcome("top3:" + before.json().toString())
            }
            "done_top3" -> Outcome(ok = LifeOps.checkTop3(a.optString("item").ifBlank { a.optString("text") }), note = "not in today's three")
                .let { if (it.ok) it.copy(note = "") else it }
            "add_goal" -> {
                val ms = a.optJSONArray("milestones")?.let { arr -> (0 until arr.length()).map { arr.optString(it) } } ?: emptyList()
                LifeOps.addGoal(a.optString("title"), a.optString("area"), a.optString("horizon"), a.optString("why"), ms).let { Outcome("goal:${it.id}") }
            }
            "goal_progress" -> goalProgress(a)
            "add_habit" -> LifeOps.addHabit(a.optString("name"), a.optString("area")).let { Outcome("habit:${it.id}") }
            "check_habit" -> {
                val before = LifeLogic.match(Store.habits.all.filter { !it.archived }, a.optString("name")) { it.name }
                val already = before != null && Store.today() in before.days
                val h = LifeOps.checkHabit(a.optString("name"))
                if (h == null) Outcome(ok = false, note = "no habit by that name") else Outcome(if (already) "" else "habitday:${h.id}:${Store.today()}")
            }
            "journal" -> { LifeOps.journalLine(a.optString("text"), a.optInt("mood")); Outcome() }
            "add_win" -> { LifeOps.addWin(a.optString("text")); Outcome() }
            "add_person" -> {
                val name = a.optString("name").trim()
                val existing = LifeLogic.match(Store.people.all, name) { it.name }?.takeIf { it.name.equals(name, true) }
                val p = (existing ?: Person(name = name)).let { p0 ->
                    p0.copy(role = a.optString("role").ifBlank { p0.role }, company = a.optString("company").ifBlank { p0.company },
                        how = a.optString("how").ifBlank { p0.how },
                        notes = listOf(p0.notes, a.optString("notes").trim().let { if (it.isBlank()) "" else "${Store.today()}: $it" })
                            .filter { it.isNotBlank() }.joinToString("\n"),
                        next = a.optString("follow_up").ifBlank { p0.next })
                }
                Store.people.upsert(p); VaultSync.people()
                Outcome(if (existing == null) "person:${p.id}" else "personstate:" + existing.json().toString())
            }
            "log_contact" -> {
                val p = LifeLogic.match(Store.people.all, a.optString("name")) { it.name }
                if (p == null) Outcome(ok = false, note = "no one by that name; add them first") else {
                    val next = a.optString("next")
                    val today = Store.today()
                    var updated = PeopleLogic.logContact(p, today, System.currentTimeMillis(), a.optString("note"), 21)
                    if (next.matches(Regex("\\d{4}-\\d{2}-\\d{2}"))) updated = updated.copy(next = next)
                    Store.people.upsert(updated); VaultSync.people()
                    Outcome("personstate:" + p.json().toString())
                }
            }
            "open_life" -> { LifeOps.openView.value = a.optString("view", "today").lowercase(); Outcome() }
            "make_collection" -> {
                val (d, new) = CollectionOps.ensure(Collections.def(a))
                Outcome(if (new) "collection:${d.name}" else "", note = d.title)
            }
            "add_record" -> CollectionOps.add(collectionName(a), recordValues(a)).let { Outcome("record:${it.id}") }
            "update_record" -> {
                val (d, r) = findRecord(a) ?: return Outcome(ok = false, note = "no record like that")
                CollectionOps.update(r, recordValues(a)); Outcome("recordstate:" + r.json().toString(), note = d.title)
            }
            "delete_record" -> {
                val (d, r) = findRecord(a) ?: return Outcome(ok = false, note = "no record like that")
                CollectionOps.remove(r.id); Outcome("recordback:" + r.json().toString(), note = d.title)
            }
            "offer_face" -> {
                if (a.optString("need").isBlank()) Outcome(ok = false, note = "no need given")
                else com.jondude.lifeos.make.FaceOps.offer(a.optString("need"), a.optString("reason"), "atlas").let { Outcome("offer:${it.id}") }
            }
            "home" -> Home.command(a.optString("command")).let { r ->
                Outcome(ok = !r.startsWith("Couldn't") && !r.contains("isn't connected") && !r.contains("couldn't do"), note = r.take(48))
            }
            else -> Outcome(ok = false)
        }
    }

    private fun collectionName(a: JSONObject) = a.optString("collection").ifBlank { a.optString("name") }

    /** A record's values: {"values":{...}}, or the fields given straight in the action. */
    private fun recordValues(a: JSONObject): JSONObject = a.optJSONObject("values") ?: a.optJSONObject("record")
        ?: JSONObject(a.toString()).apply { listOf("type", "collection", "name", "id", "match").forEach { remove(it) } }

    private fun findRecord(a: JSONObject): Pair<com.jondude.lifeos.make.CollectionDef, com.jondude.lifeos.make.Rec>? {
        val d = CollectionOps.def(collectionName(a)) ?: return null
        val q = a.optString("id").ifBlank { a.optString("match") }
        return Collections.match(d, Store.records.all, q)?.let { d to it }
    }

    private fun goalProgress(a: JSONObject): Outcome {
        val g = LifeLogic.match(Store.goals.all, a.optString("goal").ifBlank { a.optString("title") }) { it.title }
            ?: return Outcome(ok = false, note = "no goal by that name")
        val before = "goalstate:" + g.json().toString()
        when {
            a.optString("add").isNotBlank() -> LifeOps.saveGoal(g.copy(milestones = g.milestones + Milestone(a.optString("add").trim())))
            a.optString("status").isNotBlank() -> LifeOps.saveGoal(g.copy(status = a.optString("status").lowercase()))
            a.optString("milestone").isNotBlank() -> {
                val m = LifeLogic.match(g.milestones, a.optString("milestone")) { it.text } ?: return Outcome(ok = false, note = "no milestone like that")
                val i = g.milestones.indexOf(m)
                if (m.done != a.optBoolean("done", true)) LifeOps.toggleMilestone(g, i)
            }
            else -> return Outcome(ok = false, note = "nothing to change")
        }
        return Outcome(before)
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
            if (m.kind == Kind.FACE) com.jondude.lifeos.make.FaceOps.ensureCollections(m)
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
            "top3" -> { Store.big3.upsert(Big3.from(JSONObject(id))); VaultSync.day(Store.today()) }
            "goal" -> { Store.goals.remove(id); VaultSync.goals() }
            "goalstate" -> { Store.goals.upsert(Goal.from(JSONObject(id))); VaultSync.goals() }
            "habit" -> { Store.habits.remove(id); VaultSync.habits() }
            "person" -> { Store.people.remove(id); VaultSync.people() }
            "personstate" -> { Store.people.upsert(Person.from(JSONObject(id))); VaultSync.people() }
            "pin" -> id.split(":").let { parts -> Store.made.get(parts[0])?.let { m -> com.jondude.lifeos.make.FaceOps.pin(m, parts.getOrNull(1) == "true") } }
            "guide" -> com.jondude.lifeos.core.GuideState.setOn(id == "true")
            "habitday" -> id.split(":").let { (hid, day) -> Store.habits.get(hid)?.let { h -> if (day in h.days) LifeOps.toggleHabit(h, day) } }
            "event" -> id.toLongOrNull()?.let { CalendarRepo.deleteEvent(ctx, it) }
            "gtask", "task" -> Tasks.delete(ctx, rec.undoRef)
            "collection" -> CollectionOps.dropIfEmpty(id)
            "record" -> CollectionOps.remove(id)
            "recordstate", "recordback" -> CollectionOps.put(com.jondude.lifeos.make.Rec.from(JSONObject(id)))
            "offer" -> Store.offers.remove(id)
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
