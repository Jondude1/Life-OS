package com.jondude.lifeos.hub

import android.accounts.Account
import android.content.Context
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.jondude.lifeos.brain.Http
import com.jondude.lifeos.core.LocalTask
import com.jondude.lifeos.core.Prefs
import com.jondude.lifeos.core.Store
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.tasks.await
import org.json.JSONObject

data class TaskItem(val id: String, val title: String, val due: String, val done: Boolean, val google: Boolean)

/**
 * Tasks live in Google Tasks (the list Google Calendar shows) once Jon connects it in Setup.
 * Until then they're kept on the phone, so the hub works from the first launch.
 */
object Tasks {
    private const val API = "https://tasks.googleapis.com/tasks/v1/lists/@default/tasks"
    private val SCOPE = Scope("https://www.googleapis.com/auth/tasks")

    val items = MutableStateFlow<List<TaskItem>>(emptyList())
    val status = MutableStateFlow("")

    fun authRequest(ctx: Context): AuthorizationRequest {
        val b = AuthorizationRequest.builder().setRequestedScopes(listOf(SCOPE))
        CalendarRepo.target(ctx)?.account?.takeIf { it.contains("@") }?.let { b.setAccount(Account(it, "com.google")) }
        return b.build()
    }

    /** A token without showing anything, or null if Jon has to approve first (Setup does that). */
    private suspend fun token(ctx: Context): String? = try {
        val r: AuthorizationResult = Identity.getAuthorizationClient(ctx).authorize(authRequest(ctx)).await()
        if (r.hasResolution()) null else r.accessToken
    } catch (e: Exception) {
        status.value = "Google Tasks: ${e.message?.take(80)}"
        null
    }

    private fun bearer(t: String) = mapOf("Authorization" to "Bearer $t")

    suspend fun refresh(ctx: Context) {
        val local = Store.tasks.all.filter { !it.done }.map { TaskItem(it.id, it.title, it.due, false, false) }
        if (!Prefs.googleTasks) { items.value = local; return }
        val t = token(ctx)
        if (t == null) { items.value = local; return }
        try {
            val r = Http.getJson("$API?showCompleted=false&maxResults=100", bearer(t))
            val arr = r.optJSONArray("items")
            val g = mutableListOf<TaskItem>()
            if (arr != null) for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (o.optString("title").isBlank()) continue
                g += TaskItem(o.optString("id"), o.optString("title"), o.optString("due").take(10), false, true)
            }
            items.value = g.sortedWith(compareBy({ it.due.ifBlank { "9999" } }, { it.title })) + local
            status.value = "Google Tasks connected"
        } catch (e: Exception) {
            status.value = "Google Tasks: ${e.message?.take(80)}"
            items.value = local
        }
    }

    /** Adds a task; returns an undo reference like "gtask:<id>" or "task:<id>". */
    suspend fun add(ctx: Context, title: String, due: String = ""): String {
        if (Prefs.googleTasks) {
            val t = token(ctx)
            if (t != null) try {
                val body = JSONObject().put("title", title)
                if (due.length == 10) body.put("due", "${due}T00:00:00.000Z")
                val r = Http.postJson(API, body, bearer(t))
                refresh(ctx)
                return "gtask:${r.optString("id")}"
            } catch (_: Exception) {}
        }
        val lt = LocalTask(title = title, due = due)
        Store.tasks.add(lt)
        refresh(ctx)
        return "task:${lt.id}"
    }

    suspend fun complete(ctx: Context, item: TaskItem) {
        if (item.google) {
            val t = token(ctx) ?: return
            try {
                Http.request("PUT", "$API/${item.id}",
                    JSONObject().put("id", item.id).put("title", item.title).put("status", "completed"), bearer(t))
            } catch (e: Exception) { status.value = "Couldn't complete: ${e.message?.take(60)}" }
        } else {
            Store.tasks.get(item.id)?.let { Store.tasks.upsert(it.copy(done = true)) }
        }
        refresh(ctx)
    }

    suspend fun delete(ctx: Context, ref: String) {
        when {
            ref.startsWith("gtask:") -> token(ctx)?.let { t ->
                try { Http.request("DELETE", "$API/${ref.removePrefix("gtask:")}", null, bearer(t)) } catch (_: Exception) {}
            }
            ref.startsWith("task:") -> Store.tasks.remove(ref.removePrefix("task:"))
        }
        refresh(ctx)
    }
}
