package com.jondude.lifeos.core

import org.json.JSONObject
import java.util.UUID

fun newId(): String = UUID.randomUUID().toString().take(12)

data class Idea(
    val id: String = newId(),
    val text: String,
    val created: Long = System.currentTimeMillis(),
    val lastSurfaced: Long = 0L,
    /** open, kept, dropped */
    val status: String = "open",
) {
    fun json() = JSONObject().put("id", id).put("text", text).put("created", created)
        .put("lastSurfaced", lastSurfaced).put("status", status)
    companion object {
        fun from(o: JSONObject) = Idea(o.optString("id"), o.optString("text"), o.optLong("created"),
            o.optLong("lastSurfaced"), o.optString("status", "open"))
    }
}

data class Note(
    val id: String = newId(),
    val title: String,
    val body: String,
    val summary: String = "",
    val updated: Long = System.currentTimeMillis(),
) {
    fun json() = JSONObject().put("id", id).put("title", title).put("body", body)
        .put("summary", summary).put("updated", updated)
    companion object {
        fun from(o: JSONObject) = Note(o.optString("id"), o.optString("title"), o.optString("body"),
            o.optString("summary"), o.optLong("updated"))
    }
}

/** One line in the career compass: something that gave Jon energy or drained him. */
data class Energy(
    val id: String = newId(),
    val text: String,
    /** energy or drain */
    val kind: String,
    val created: Long = System.currentTimeMillis(),
) {
    fun json() = JSONObject().put("id", id).put("text", text).put("kind", kind).put("created", created)
    companion object {
        fun from(o: JSONObject) = Energy(o.optString("id"), o.optString("text"), o.optString("kind", "energy"), o.optLong("created"))
    }
}

data class Role(
    val id: String = newId(),
    val title: String,
    val company: String = "",
    /** exploring, applied, interviewing, offer, passed */
    val status: String = "exploring",
    val notes: String = "",
    val link: String = "",
    val updated: Long = System.currentTimeMillis(),
) {
    fun json() = JSONObject().put("id", id).put("title", title).put("company", company)
        .put("status", status).put("notes", notes).put("link", link).put("updated", updated)
    companion object {
        val STATUSES = listOf("exploring", "applied", "interviewing", "offer", "passed")
        fun from(o: JSONObject) = Role(o.optString("id"), o.optString("title"), o.optString("company"),
            o.optString("status", "exploring"), o.optString("notes"), o.optString("link"), o.optLong("updated"))
    }
}

/** The one small career step for a week. */
data class Step(
    val id: String = newId(),
    val week: String,
    val text: String,
    val done: Boolean = false,
    val created: Long = System.currentTimeMillis(),
) {
    fun json() = JSONObject().put("id", id).put("week", week).put("text", text).put("done", done).put("created", created)
    companion object {
        fun from(o: JSONObject) = Step(o.optString("id"), o.optString("week"), o.optString("text"),
            o.optBoolean("done"), o.optLong("created"))
    }
}

data class Msg(
    val id: String = newId(),
    /** jon or atlas */
    val role: String,
    val text: String,
    val ts: Long = System.currentTimeMillis(),
    /** True when Atlas couldn't reach a brain for this turn, so the app can offer to try again. */
    val failed: Boolean = false,
    /** Ids of things Atlas made in this turn, shown as chips under the reply. */
    val made: List<String> = emptyList(),
) {
    fun json() = JSONObject().put("id", id).put("role", role).put("text", text).put("ts", ts).apply {
        if (failed) put("failed", true)
        if (made.isNotEmpty()) put("made", org.json.JSONArray(made))
    }
    companion object {
        fun from(o: JSONObject) = Msg(o.optString("id"), o.optString("role"), o.optString("text"), o.optLong("ts"),
            o.optBoolean("failed"), o.optJSONArray("made")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList())
    }
}

/** Tasks kept on the phone when Google Tasks isn't connected. */
data class LocalTask(
    val id: String = newId(),
    val title: String,
    val due: String = "",
    val done: Boolean = false,
    val created: Long = System.currentTimeMillis(),
) {
    fun json() = JSONObject().put("id", id).put("title", title).put("due", due).put("done", done).put("created", created)
    companion object {
        fun from(o: JSONObject) = LocalTask(o.optString("id"), o.optString("title"), o.optString("due"),
            o.optBoolean("done"), o.optLong("created"))
    }
}

/** Every action Atlas took or proposed, for undo and the daily digest. */
data class ActionRecord(
    val id: String = newId(),
    val ts: Long = System.currentTimeMillis(),
    /** green, amber, red */
    val zone: String,
    val label: String,
    /** done, pending, declined, refused, undone */
    val state: String,
    val payload: String = "",
    /** what to remove on undo, e.g. "idea:<id>" */
    val undoRef: String = "",
) {
    fun json() = JSONObject().put("id", id).put("ts", ts).put("zone", zone).put("label", label)
        .put("state", state).put("payload", payload).put("undoRef", undoRef)
    companion object {
        fun from(o: JSONObject) = ActionRecord(o.optString("id"), o.optLong("ts"), o.optString("zone"),
            o.optString("label"), o.optString("state"), o.optString("payload"), o.optString("undoRef"))
    }
}
