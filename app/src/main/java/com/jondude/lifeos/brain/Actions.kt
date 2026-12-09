package com.jondude.lifeos.brain

import android.content.Context
import com.jondude.lifeos.core.ActionParser
import com.jondude.lifeos.core.ActionRecord
import com.jondude.lifeos.core.Energy
import com.jondude.lifeos.core.Idea
import com.jondude.lifeos.core.Logic
import com.jondude.lifeos.core.Note
import com.jondude.lifeos.core.Proposed
import com.jondude.lifeos.core.Role
import com.jondude.lifeos.core.Step
import com.jondude.lifeos.core.Store
import com.jondude.lifeos.hub.CalendarRepo
import com.jondude.lifeos.hub.Tasks
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Green / Amber / Red. Green adds to Jon's own lists right away and can be undone.
 * Amber waits for his tap before touching Google Calendar or Tasks. Red is never done; it's only logged.
 */
object Actions {
    suspend fun handle(ctx: Context, p: Proposed): ActionRecord {
        val zone = ActionParser.zone(p.type)
        val label = ActionParser.label(p)
        val payload = JSONObject(p.args.toString()).put("type", p.type).toString()
        val rec = when (zone) {
            "green" -> ActionRecord(zone = zone, label = label, state = "done", payload = payload, undoRef = runGreen(p))
            "amber" -> ActionRecord(zone = zone, label = label, state = "pending", payload = payload)
            else -> ActionRecord(zone = zone, label = label, state = "refused", payload = payload)
        }
        Store.actions.add(rec)
        return rec
    }

    private fun runGreen(p: Proposed): String {
        val a = p.args
        return when (p.type) {
            "add_idea" -> Idea(text = a.optString("text")).also { Store.ideas.add(it); VaultSync.ideas() }.let { "idea:${it.id}" }
            "add_note" -> Note(title = a.optString("title", "Note"), body = a.optString("text")).also {
                Store.notes.add(it); VaultSync.note(it)
            }.let { "note:${it.id}" }
            "log_energy" -> Energy(text = a.optString("text"), kind = if (a.optString("kind") == "drain") "drain" else "energy").also {
                Store.energy.add(it); VaultSync.compass()
            }.let { "energy:${it.id}" }
            "add_role" -> Role(title = a.optString("title"), company = a.optString("company"), notes = a.optString("notes"),
                link = a.optString("link")).also { Store.roles.add(it); VaultSync.roles() }.let { "role:${it.id}" }
            "set_step" -> Step(week = Logic.weekId(System.currentTimeMillis()), text = a.optString("text")).also {
                Store.steps.add(it); VaultSync.steps()
            }.let { "step:${it.id}" }
            else -> ""
        }
    }

    /** Jon tapped Do it on an Amber action. */
    suspend fun confirm(ctx: Context, rec: ActionRecord): ActionRecord {
        val o = JSONObject(rec.payload)
        var ref = ""
        var state = "done"
        var label = rec.label
        when (o.optString("type")) {
            "add_event" -> {
                val start = parseStart(o.optString("start"))
                val id = if (start == null) null else CalendarRepo.addEvent(ctx, o.optString("title"), start, o.optInt("minutes", 30))
                if (id == null) { state = "failed"; label += " (no calendar access or bad time)" } else ref = "event:$id"
            }
            "add_task" -> ref = Tasks.add(ctx, o.optString("title"), o.optString("due"))
        }
        val done = rec.copy(state = state, undoRef = ref, label = label)
        Store.actions.upsert(done)
        return done
    }

    fun decline(rec: ActionRecord) = Store.actions.upsert(rec.copy(state = "declined"))

    suspend fun undo(ctx: Context, rec: ActionRecord) {
        val (kind, id) = rec.undoRef.split(":", limit = 2).let { (it.getOrNull(0) ?: "") to (it.getOrNull(1) ?: "") }
        when (kind) {
            "idea" -> { Store.ideas.remove(id); VaultSync.ideas() }
            "note" -> Store.notes.remove(id)
            "energy" -> { Store.energy.remove(id); VaultSync.compass() }
            "role" -> { Store.roles.remove(id); VaultSync.roles() }
            "step" -> { Store.steps.remove(id); VaultSync.steps() }
            "event" -> id.toLongOrNull()?.let { CalendarRepo.deleteEvent(ctx, it) }
            "gtask", "task" -> Tasks.delete(ctx, rec.undoRef)
        }
        Store.actions.upsert(rec.copy(state = "undone"))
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
