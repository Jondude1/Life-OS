package com.jondude.lifeos.act

import android.content.Context
import com.jondude.lifeos.brain.Nexus
import com.jondude.lifeos.core.Prefs
import com.jondude.lifeos.core.Proposed
import com.jondude.lifeos.core.Store
import com.jondude.lifeos.hub.CalendarRepo
import com.jondude.lifeos.hub.Tasks
import com.jondude.lifeos.make.Kind
import com.jondude.lifeos.make.Workshop
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** The look-it-up abilities. Each returns plain text that goes back to Atlas before it answers. */
object Sense {
    suspend fun run(ctx: Context, p: Proposed): String {
        val a = p.args
        return try {
            when (p.type) {
                "agenda" -> agenda(ctx, a.optInt("day_offset", 0))
                "tasks" -> {
                    Tasks.refresh(ctx)
                    val t = Tasks.items.value.filter { !it.done }
                    if (t.isEmpty()) "No open tasks." else t.take(15).joinToString("\n") { "- ${it.title}" + if (it.due.isNotBlank()) " (due ${it.due})" else "" }
                }
                "weather" -> Weather.brief(ctx)
                "vault_search" -> Nexus.search(a.optString("query"), 8).let { if (it.isEmpty()) "Nothing in the vault matched." else it.joinToString("\n") { "- " + it.take(300) } }
                "ask_vault" -> needsHub { Nexus.askVault(a.optString("question")) }
                "ask_hub" -> needsHub { Nexus.askHub(a.optString("question")) }
                "catch_me_up" -> needsHub { Nexus.catchMeUp() }
                "open_loops" -> needsHub { Nexus.openLoops().let { if (it.isEmpty()) "No open loops." else it.joinToString("\n") { "- $it" } } }
                "systems" -> systems()
                "home_state" -> Home.summary()
                "phone_status" -> Phone.status(ctx)
                "life" -> com.jondude.lifeos.core.LifeOps.describe()
                "people" -> Store.people.all.let { ps ->
                    if (ps.isEmpty()) "No people saved yet." else com.jondude.lifeos.core.PeopleLogic.markdown(ps, Store.today())
                }
                "memory" -> Store.facts.all.let { if (it.isEmpty()) "Nothing saved yet." else it.joinToString("\n") { "- ${it.text}" } }
                "made" -> Workshop.recent(20).let { r ->
                    if (r.isEmpty()) "You haven't made anything yet." else r.joinToString("\n") { "- ${Kind.noun(it.kind)} \"${it.title}\" (${it.summary})" }
                }
                "read_made" -> Workshop.find(a.optString("title").ifBlank { a.optString("id") })?.let { Workshop.describe(it) }
                    ?: "Nothing made by that name."
                "records" -> {
                    val name = a.optString("collection").ifBlank { a.optString("name") }
                    com.jondude.lifeos.make.CollectionOps.def(name)?.let { com.jondude.lifeos.make.Collections.describe(it, Store.records.all) }
                        ?: "There's no \"$name\" collection. Collections: " + Store.collections.all.joinToString(", ") { it.name }.ifBlank { "none yet" }
                }
                else -> "Unknown lookup."
            }
        } catch (e: Exception) {
            "That lookup failed: ${e.message?.take(100)}" +
                if (e.message?.contains("401") == true) " (ATLAS on Nexus was set up to want a hub token; it goes under Advanced in Systems)" else ""
        }
    }

    private suspend fun needsHub(f: suspend () -> String): String =
        if (!Nexus.atlasConfigured) "Nexus isn't set up yet." else f().ifBlank { "The hub had nothing." }

    suspend fun agenda(ctx: Context, offset: Int): String {
        if (!CalendarRepo.hasPermission(ctx)) return "Calendar access isn't allowed yet."
        val c = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, offset); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        val start = c.timeInMillis
        val ev = CalendarRepo.events(ctx, start, start + 24 * 60 * 60_000L)
        val day = SimpleDateFormat("EEEE MMM d", Locale.US).format(Date(start))
        if (ev.isEmpty()) return "$day: nothing on the calendar."
        val f = SimpleDateFormat("h:mm a", Locale.US)
        return "$day:\n" + ev.joinToString("\n") { "- " + (if (it.allDay) "all day" else f.format(Date(it.start)) + "-" + f.format(Date(it.end))) + ": " + it.title }
    }

    suspend fun systems(): String {
        val lines = Nexus.status().toMutableList()
        lines += if (!Home.configured) "Home Assistant: not connected" else if (Home.reachable()) "Home Assistant: online" else "Home Assistant: can't reach ${Prefs.haUrl}"
        lines += "Hermes jobs running: ${Jobs.running.value}"
        return lines.joinToString("\n")
    }
}
