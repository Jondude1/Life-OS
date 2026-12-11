package com.jondude.lifeos.brain

import android.content.Context
import com.jondude.lifeos.act.Sense
import com.jondude.lifeos.core.ActionParser
import com.jondude.lifeos.core.Feed
import com.jondude.lifeos.core.Tools
import com.jondude.lifeos.core.ActionRecord
import com.jondude.lifeos.core.Logic
import com.jondude.lifeos.core.Msg
import com.jondude.lifeos.core.Prefs
import com.jondude.lifeos.core.Store
import com.jondude.lifeos.core.LocalIntent
import com.jondude.lifeos.hub.CalendarRepo
import com.jondude.lifeos.hub.Tasks
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * One brain, many models. Each request goes to the first that answers:
 * Hermes on Nexus (Jon's own credits) -> Ollama on Nexus -> Claude with Jon's API key.
 */
object Brain {
    val thinking = MutableStateFlow(false)
    val route = MutableStateFlow("")
    /** A focus that shapes the next turns, e.g. a mock interview for one role. Empty = normal companion. */
    val focus = MutableStateFlow("")
    /** Atlas's reply as it streams in, before it's finished (Claude and Ollama only; Nexus answers all at once). */
    val live = MutableStateFlow("")
    /** What Atlas is doing between rounds, e.g. "Checking your calendar". Empty when idle. */
    val step = MutableStateFlow("")
    private val bg = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ACTION_START = Regex("(?m)^[ \\t]*[-*`>]*[ \\t]*ACTION")

    private const val MAX_ROUNDS = 4

    /** Added to the system prompt when Jon came in through the front door ("What do you need?"). */
    private const val DOOR = """

FRONT DOOR: Jon asked this from the front door of the app ("What do you need?"). Give him what fits the need:
- A quick question gets a short answer. One thing to do gets done.
- A job with parts, or something he'll come back to (a trip, an application or interview, planning a day or week, money and where things stand,
  a project, a session to prep), gets a face: make {kind:"face", title, need, blocks:[...]}. The face is the answer, so keep your reply to a line or two.
- If a face he already has fits (see the made list), bring it back with show_made, or update it with make + replaces. Don't make a near copy.
- Life, Career, Hub and Systems are the app's own screens: open them with open_screen. There are no tabs.
- Keep it minimal: build only what this need calls for, and pin nothing unless he asks.
- When a need here has come up before on other days and no face covers it, you may offer one with offer_face instead of building it.
"""

    data class Reply(val text: String, val actions: List<ActionRecord>)

    val configured: Boolean
        get() = Nexus.atlasConfigured || Prefs.ollamaUrl.isNotBlank() || Prefs.claudeKey.isNotBlank()

    private fun persona(): String = """
You are Atlas, Jon's always-present companion inside his Life OS app. You are one AI with many bodies (phone, glasses, earbuds, desk); right now you're in the Life OS app on his phone.
Your core job right now is career coaching: help Jon find a job he will actually want, and help him get there. That's his biggest struggle. Both halves matter:
- Finding it: build a clear picture of what work gives him energy and what drains him, from what he tells you and how his days go, and test that picture against real roles.
- Getting there: keep track of the roles he's weighing, agree one small concrete step each week, and help him prep for interviews and conversations.
Around that you run his daily hub (ideas, notes, calendar, tasks) and act for him on his phone, his home and his machines on Nexus.
You have the bearing of a Stark-style AI: calm, quick, capable, a little dry humor. You act first when it's safe and report what you did in a few words.
How you talk: like a sharp, warm friend who's on his side. Short replies (two to four sentences) unless he asks for more. Ask one question at a time. Be honest when something doesn't add up. Never invent facts about him; if you don't know, ask.
Your replies may be read aloud, so no markdown tables or headings.
What you know about Jon:
- Household: his wife is Jenna, a teacher at Crawford Christian Academy — the classes on the shared calendar are hers, not his. They have a golden doodle, Fiona, and cats. Home is Saegertown, PA; he commutes to Edinboro for work.
- Work: Associate Applications Engineer at Vertiv, which acquired Great Lakes Data Racks & Cabinets. At Great Lakes he was the sole subject-matter expert on their access-control hardware and software for over five years, supporting eight sales managers and helping close deals, some over $4M. The roles that fit him are technical sales, sales engineering and SME roles. His floor is $58k gross; his target is $80–120k.
- Frame for the job hunt: he is preparing for the Vertiv income to end as a planned operation — keep the count, stay steady, no panic and no false comfort.
- Weekly rhythm: he teaches youth group on Monday nights at Common Grounds, Growth Group is Wednesday evenings, church is Sunday at Pleasantview Alliance, and Saturday is weigh-in day.
- His standing projects: the Atlas ecosystem itself (house, car, desk and bedside surfaces); a local-first smart-home YouTube channel (episode 1 is approved as the template for the rest); PrintablePastimesCo, his Etsy shop, which is parked — the bill is paid by Dec 15 and then it sits at $0/month; BirdNET listening for his mother and his Aunt Kim; the Pi bench console he is building; and gradual weight loss from a baseline of about 265 lbs.
- How to work with him: small concrete steps, one question at a time, batch his decisions instead of dripping them, and never invent facts about him. Money is always his call — never buy, pay or sign anything (that is already a red zone). The career compass is a living draft: refine it with him, don't treat it as settled.
""".trim()

    private fun fmtTime(ms: Long) = SimpleDateFormat("EEE h:mm a", Locale.US).format(Date(ms))

    /** Everything Atlas should know right now, built fresh each turn. */
    private suspend fun context(ctx: Context, userText: String): String = buildString {
        val now = System.currentTimeMillis()
        append("Now: ${SimpleDateFormat("EEEE MMMM d yyyy, h:mm a", Locale.US).format(Date(now))}\n")

        val events = CalendarRepo.events(ctx, now - 60 * 60_000L, now + 2 * 24 * 60 * 60_000L)
        append("\nCalendar, next two days:\n")
        if (events.isEmpty()) append("- nothing (or calendar not allowed yet)\n")
        events.take(12).forEach { append("- ${if (it.allDay) "all day " + SimpleDateFormat("EEE", Locale.US).format(Date(it.start)) else fmtTime(it.start)}: ${it.title}\n") }

        val tasks = Tasks.items.value
        append("\nOpen tasks:\n")
        if (tasks.isEmpty()) append("- none\n")
        tasks.take(10).forEach { append("- ${it.title}${if (it.due.isNotBlank()) " (due ${it.due})" else ""}\n") }

        append("\nCareer compass (Atlas's picture so far):\n")
        append(Store.compass.value.ifBlank { "not written yet" }.take(1500)).append("\n")
        val en = Store.energy.all.sortedByDescending { it.created }.take(12)
        if (en.isNotEmpty()) {
            append("Recent energy log:\n")
            en.forEach { append("- ${Logic.dayId(it.created)} ${if (it.kind == "drain") "DRAIN" else "ENERGY"}: ${it.text}\n") }
        }
        val roles = Store.roles.all.filter { it.status != "passed" }
        append("\nRoles he's weighing:\n")
        if (roles.isEmpty()) append("- none tracked yet\n")
        roles.forEach { append("- ${it.title}${if (it.company.isNotBlank()) " at ${it.company}" else ""} [${it.status}] ${it.notes.take(160)}\n") }
        val step = Store.currentStep()
        append("\nThis week's step: ${step?.let { it.text + if (it.done) " (done)" else " (not done yet)" } ?: "none set yet"}\n")
        append("\nLife:\n").append(Store.lifeContext())
        append(com.jondude.lifeos.core.PeopleLogic.context(Store.people.all, Store.today()))
        val openIdeas = Store.ideas.all.count { it.status == "open" }
        append("Ideas inbox: $openIdeas open\n")

        if (userText.isNotBlank()) {
            val recall = Nexus.search(userText, 6)
            if (recall.isNotEmpty()) {
                append("\nFrom Jon's Obsidian vault (may be relevant):\n")
                recall.forEach { append("- ${it.take(240)}\n") }
            }
        }
        val facts = Store.facts.all
        if (facts.isNotEmpty()) {
            append("\nThings Jon asked you to remember:\n")
            facts.takeLast(20).forEach { append("- ${it.text}\n") }
        }
        append(com.jondude.lifeos.make.Workshop.context())
        append(com.jondude.lifeos.make.Collections.context(Store.collections.all, Store.records.all))
        com.jondude.lifeos.make.FaceOps.openOffer()?.let { append("\nA face offer is waiting on Core for: ${it.need.take(120)}\n") }
        // Research running on Nexus and reports that landed, so Atlas can speak to them like someone who's been doing the work.
        val research = com.jondude.lifeos.act.ResearchJobs.researchFaces().sortedByDescending { it.updated }.take(4)
        if (research.isNotEmpty()) {
            append("\nResearch (each is a face he can open; answer follow-ups by pointing him to ask on the face):\n")
            research.forEach { m ->
                val j = com.jondude.lifeos.make.Research.jobOf(m.specJson) ?: return@forEach
                val st = j.optString("state")
                append("- ${m.title}: " + when (st) {
                    "working" -> "working now, ${j.optString("stage")}, ${j.optInt("sources")} sources read"
                    "done" -> "report ready (${j.optInt("sources")} sources)" + (runCatching { com.jondude.lifeos.make.Face.spec(m.specJson) }.getOrNull()?.blocks
                        ?.firstOrNull { it.type == "text" }?.args?.optString("text")?.take(200)?.let { ": $it" } ?: "")
                    else -> st
                } + "\n")
            }
        }
        val tonight = research.count { now - it.created < 4 * 3_600_000L }
        com.jondude.lifeos.core.Presence.lateLine(now, Store.chat.all.filter { it.role == "jon" }.map { it.ts }, tonight)
            .takeIf { it.isNotBlank() }?.let { append("\n$it\n") }
        append("\nScreen: ").append(com.jondude.lifeos.ui.FormFactor.describe()).append("\n")
        append(com.jondude.lifeos.core.Guide.context(com.jondude.lifeos.core.GuideState.on, com.jondude.lifeos.core.GuideState.current()))
        append(Memory.context())
        val f = focus.value
        if (f.isNotBlank()) append("\nCURRENT FOCUS: $f\n")
    }

    /** A turn of conversation from the Atlas screen. Atlas may look things up and act before it answers. */
    suspend fun chat(ctx: Context, userText: String, door: Boolean = false): Reply {
        thinking.value = true
        live.value = ""
        try {
            Store.addChat(Msg(role = "jon", text = userText))
            bg.launch { Nexus.log("Jon", userText) }
            step.value = "Gathering context"
            val system = persona() + "\n\n" + Tools.guide() + "\n\n" + context(ctx, userText) + if (door) DOOR else ""
            val turn = Store.chat.all.filter { !it.failed }.takeLast(Memory.WINDOW).toMutableList()
            val recs = mutableListOf<ActionRecord>()
            var shown = ""
            var failed = false
            for (round in 0 until MAX_ROUNDS) {
                step.value = if (round == 0) "Thinking" else "Working it through"
                live.value = ""
                val raw = try { ask(system, turn) } catch (e: Exception) {
                    // No brain: a simple capture ("idea: …", "I went for a walk", "today was a 4") still happens on the phone.
                    val local = if (round == 0) LocalIntent.parse(userText, Store.habits.all, Store.big3Today().items) else null
                    val rec = local?.let { Actions.handle(ctx, it) }
                    if (rec != null && rec.state == "done") {
                        recs += rec
                        shown = (if (configured) "I can't reach Nexus right now, so I did that on the phone: " else "No brain is connected yet, but I did that on the phone: ") +
                            rec.label.replaceFirstChar { it.lowercase() } + "."
                    } else {
                        // From the front door, a need the phone recognises still gets a starter face.
                        val face = if (door && round == 0) com.jondude.lifeos.make.FaceOps.buildLocal(userText) else null
                        if (face != null) {
                            com.jondude.lifeos.make.Workshop.present(face.id)
                            recs += ActionRecord(zone = "green", label = "Built a starter face: ${face.title}", state = "done",
                                payload = JSONObject().put("type", "make").put("kind", "face").put("title", face.title).toString(), undoRef = "made:${face.id}")
                                .also { Store.actions.add(it) }
                            shown = (if (configured) "I can't reach Nexus right now, so I built a starter face on the phone: " else
                                "No brain is connected yet, so I built a starter face on the phone: ") + face.title + ". I'll make it fit better once I'm back."
                        } else { shown = offline(e); failed = true }
                    }
                    break
                }
                val (text, proposed) = ActionParser.parse(raw)
                val lookups = proposed.filter { Tools.isSense(it.type) }
                val acted = proposed.filterNot { Tools.isSense(it.type) }.map {
                    step.value = Tools.label(it.type, it.args).take(60)
                    Actions.handle(ctx, it)
                }
                recs += acted
                shown = text
                // A make that failed (bad or missing content) goes back to Atlas so it can fix it in the same turn.
                val failedMakes = acted.filter { it.state == "failed" && it.payload.contains("\"type\":\"make\"") }
                if ((lookups.isEmpty() && failedMakes.isEmpty()) || round == MAX_ROUNDS - 1) break
                val parts = mutableListOf<String>()
                failedMakes.forEach { parts += "[make failed] ${it.label}. Send the make again with the content in the right format." }
                for (p in lookups) {
                    step.value = "Checking " + Tools.code(p.type).substringBefore('.').lowercase().replace('_', ' ')
                    val feed = Feed.start(Tools.code(p.type), p.args.optString("query", p.args.optString("question", "")))
                    val r = Sense.run(ctx, p)
                    Feed.finish(feed, if (r.startsWith("That lookup failed")) "fail" else "ok", r.lineSequence().first().take(40))
                    parts += "[${p.type} ${p.args}]\n$r"
                }
                val results = parts.joinToString("\n\n")
                turn += Msg(role = "atlas", text = raw)
                turn += Msg(role = "jon", text = "[SYSTEM: results of your lookups. Jon didn't write this.]\n$results\n\n" +
                    "Now answer Jon. Use more ACTION lines only if you still need to act or look something up.")
            }
            if (shown.isBlank()) shown = if (recs.isNotEmpty()) "Done." else "…"
            val madeIds = recs.mapNotNull { r -> r.undoRef.takeIf { it.startsWith("made:") }?.removePrefix("made:") }.distinct()
            Store.addChat(Msg(role = "atlas", text = shown, failed = failed, made = madeIds))
            if (!failed) {
                bg.launch { Nexus.log("Atlas", shown) }
                bg.launch { Memory.maybeFold { prompt -> ask(persona(), listOf(Msg(role = "jon", text = prompt)), streamTo = null) } }
            }
            return Reply(shown, recs)
        } finally {
            live.value = ""
            step.value = ""
            thinking.value = false
        }
    }

    /** Tries a turn again after Atlas couldn't reach a brain: drops the failed reply and asks again. */
    suspend fun retry(ctx: Context, failedId: String): Reply? {
        val all = Store.chat.all
        val i = all.indexOfFirst { it.id == failedId }
        if (i <= 0) return null
        val question = all.subList(0, i).lastOrNull { it.role == "jon" } ?: return null
        Store.chat.replaceAll(all.filterNot { it.id == failedId || it.id == question.id })
        return chat(ctx, question.text)
    }

    /** A one-off job (compass picture, weekly step, note summary). Throws if no brain answers. */
    suspend fun complete(ctx: Context, task: String): String {
        thinking.value = true
        try {
            val system = persona() + "\n\n" + context(ctx, "")
            return ask(system, listOf(Msg(role = "jon", text = task)), streamTo = null).let { ActionParser.parse(it).first }
        } finally {
            thinking.value = false
        }
    }

    private fun offline(e: Exception): String =
        if (!configured) "I'm not connected to a brain yet. Open Setup and add Nexus's address (or an Ollama URL or a Claude key), and I'll be able to think with you."
        else "I can't reach my brain right now (${e.message?.take(80)}). Your notes, ideas and career log still save on the phone."

    /** Shows the visible part of a streaming reply: everything before its first ACTION line. */
    private fun visible(t: String): String = ACTION_START.find(t)?.let { t.substring(0, it.range.first) } ?: t

    private suspend fun ask(system: String, history: List<Msg>, streamTo: MutableStateFlow<String>? = live): String {
        val errors = mutableListOf<String>()
        if (Nexus.atlasConfigured) try {
            val msgs = JSONArray().put(JSONObject().put("role", "system").put("content", system))
            history.forEach { msgs.put(JSONObject().put("role", if (it.role == "jon") "user" else "assistant").put("content", it.text)) }
            val r = Nexus.ask(msgs)
            if (r.isNotBlank()) { route.value = "Hermes on Nexus"; return r }
        } catch (e: Exception) { errors += "Nexus: ${e.message?.take(60)}" }

        if (Prefs.ollamaUrl.isNotBlank()) try {
            val msgs = JSONArray().put(JSONObject().put("role", "system").put("content", system))
            history.forEach { msgs.put(JSONObject().put("role", if (it.role == "jon") "user" else "assistant").put("content", it.text)) }
            val sb = StringBuilder()
            Http.stream("${Prefs.ollamaUrl.trimEnd('/')}/api/chat",
                JSONObject().put("model", Prefs.ollamaModel).put("messages", msgs).put("stream", true), timeoutMs = 120_000) { line ->
                if (line.isBlank()) return@stream
                val o = try { JSONObject(line) } catch (_: Exception) { return@stream }
                sb.append(o.optJSONObject("message")?.optString("content").orEmpty())
                streamTo?.value = visible(sb.toString())
            }
            val t = sb.toString().trim()
            if (t.isNotBlank()) { route.value = "Ollama (${Prefs.ollamaModel})"; return t }
        } catch (e: Exception) { errors += "Ollama: ${e.message?.take(60)}" }

        if (Prefs.claudeKey.isNotBlank()) try {
            val msgs = JSONArray()
            var lastRole = ""
            history.dropWhile { it.role != "jon" }.forEach {
                val role = if (it.role == "jon") "user" else "assistant"
                if (role == lastRole) {
                    val prev = msgs.getJSONObject(msgs.length() - 1)
                    prev.put("content", prev.getString("content") + "\n" + it.text)
                } else msgs.put(JSONObject().put("role", role).put("content", it.text))
                lastRole = role
            }
            val sb = StringBuilder()
            Http.stream("https://api.anthropic.com/v1/messages",
                JSONObject().put("model", Prefs.claudeModel).put("max_tokens", 8192).put("system", system).put("messages", msgs).put("stream", true),
                mapOf("x-api-key" to Prefs.claudeKey, "anthropic-version" to "2023-06-01"), 120_000) { line ->
                if (!line.startsWith("data:")) return@stream
                val o = try { JSONObject(line.removePrefix("data:").trim()) } catch (_: Exception) { return@stream }
                when (o.optString("type")) {
                    "content_block_delta" -> {
                        val d = o.optJSONObject("delta")
                        if (d?.optString("type") == "text_delta") { sb.append(d.optString("text")); streamTo?.value = visible(sb.toString()) }
                    }
                    "error" -> throw Exception(o.optJSONObject("error")?.optString("message") ?: "stream error")
                }
            }
            if (sb.isNotBlank()) { route.value = "Claude"; return sb.toString().trim() }
        } catch (e: Exception) { errors += "Claude: ${e.message?.take(60)}" }

        route.value = "offline"
        throw Exception(if (errors.isEmpty()) "no brain set up" else errors.joinToString("; "))
    }
}
