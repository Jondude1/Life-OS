package com.jondude.lifeos.make

import android.content.Context
import com.jondude.lifeos.core.LifeLogic
import com.jondude.lifeos.core.Logic
import com.jondude.lifeos.core.Store
import com.jondude.lifeos.hub.CalendarRepo
import com.jondude.lifeos.hub.Tasks
import org.json.JSONArray
import org.json.JSONObject

/**
 * What a custom block can read: a copy of the data it named in "reads", as plain JSON. It is a snapshot, so the page
 * can't change anything by editing it; changes go through actions, which keep their zones.
 */
object FaceData {
    fun read(ctx: Context, name: String, allowed: List<String>): JSONObject {
        val n = name.trim().lowercase()
        if (n !in allowed) return JSONObject().put("ok", false).put("error", "This block didn't ask to read \"$name\". It may read: ${allowed.joinToString(", ").ifBlank { "nothing" }}.")
        val data: Any = try { snapshot(ctx, n) } catch (e: Exception) { return JSONObject().put("ok", false).put("error", e.message ?: "couldn't read $name") }
        return JSONObject().put("ok", true).put("name", n).put("data", data)
    }

    private fun snapshot(ctx: Context, n: String): Any {
        val today = Store.today()
        val now = System.currentTimeMillis()
        if (n.startsWith("collection:")) {
            val d = CollectionOps.def(n.removePrefix("collection:")) ?: return JSONObject().put("fields", JSONArray()).put("records", JSONArray())
            return JSONObject().put("title", d.title).put("fields", JSONArray().apply { d.fields.forEach { put(it.json()) } })
                .put("records", JSONArray().apply { Collections.rows(d, Store.records.all).forEach { r -> put(JSONObject(r.values.toString()).put("id", r.id).put("added", Logic.dayId(r.created))) } })
        }
        return when (n) {
            "top3" -> Store.big3Today().let { b -> JSONArray().apply { b.items.forEachIndexed { i, t -> put(JSONObject().put("text", t).put("done", b.isDone(i))) } } }
            "habits" -> JSONArray().apply { Store.habits.all.filter { !it.archived }.forEach { h ->
                put(JSONObject().put("name", h.name).put("area", h.area).put("doneToday", today in h.days).put("streak", LifeLogic.streak(h))) } }
            "goals" -> JSONArray().apply { Store.goals.all.filter { it.status == "active" }.forEach { g ->
                put(JSONObject().put("title", g.title).put("area", g.area).put("horizon", g.horizon).put("progress", g.progress.toDouble())
                    .put("next", g.next?.text ?: "").put("milestones", JSONArray().apply { g.milestones.forEach { put(JSONObject().put("text", it.text).put("done", it.done)) } })) } }
            "people" -> JSONArray().apply { Store.people.all.forEach { p ->
                put(JSONObject().put("name", p.name).put("role", p.role).put("company", p.company)
                    .put("lastTalked", if (p.last > 0) Logic.dayId(p.last) else "").put("followUp", p.next)) } }
            "roles" -> JSONArray().apply { Store.roles.all.forEach { r -> put(JSONObject().put("title", r.title).put("company", r.company).put("status", r.status)) } }
            "calendar" -> JSONArray().apply { CalendarRepo.events(ctx, now - 60 * 60_000L, now + 14 * 24 * 60 * 60_000L).forEach { e ->
                put(JSONObject().put("title", e.title).put("start", e.start).put("end", e.end).put("allDay", e.allDay).put("location", e.location)) } }
            "tasks" -> JSONArray().apply { Tasks.items.value.filter { !it.done }.forEach { t -> put(JSONObject().put("title", t.title).put("due", t.due)) } }
            "ideas" -> JSONArray().apply { Store.ideas.all.filter { it.status == "open" }.sortedByDescending { it.created }.take(50).forEach { put(JSONObject().put("text", it.text).put("added", Logic.dayId(it.created))) } }
            "journal" -> JSONArray().apply { Store.journal.all.sortedByDescending { it.day }.take(31).forEach { j ->
                put(JSONObject().put("day", j.day).put("mood", j.mood).put("text", j.text).put("wins", JSONArray(j.wins))) } }
            "step" -> Store.currentStep()?.let { JSONObject().put("text", it.text).put("done", it.done) } ?: JSONObject()
            "compass" -> JSONObject().put("summary", Store.compass.value)
                .put("log", JSONArray().apply { Store.energy.all.sortedByDescending { it.created }.take(30).forEach { put(JSONObject().put("kind", it.kind).put("text", it.text)) } })
            else -> JSONObject()
        }
    }
}
