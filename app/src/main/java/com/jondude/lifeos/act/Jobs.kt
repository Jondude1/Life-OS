package com.jondude.lifeos.act

import android.content.Context
import com.jondude.lifeos.brain.Nexus
import com.jondude.lifeos.core.Feed
import com.jondude.lifeos.core.Msg
import com.jondude.lifeos.core.Store
import com.jondude.lifeos.work.Proactive
import com.jondude.lifeos.brain.VaultSync
import com.jondude.lifeos.make.Kind
import com.jondude.lifeos.make.SpecError
import com.jondude.lifeos.make.Specs
import com.jondude.lifeos.make.Workshop
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Background jobs handed to Hermes on Nexus. The answer lands in the chat and as a notification. */
object Jobs {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** How many Hermes jobs are out right now, for the HUD. */
    val running = MutableStateFlow(0)

    fun research(ctx: Context, topic: String) = run(ctx, "Research", topic,
        "Research this for Jon and report back in plain spoken English, at most 150 words, with the key facts and " +
            "where they came from. Only look things up; do not change, send, buy or install anything.\n\nTopic: $topic")

    fun job(ctx: Context, task: String) = run(ctx, "Hermes job", task,
        "Jon approved this job from his Life OS app. Do it, then report back in at most 120 words what you did and what came of it. " +
            "Do not send messages, buy anything or change accounts unless the job says so in his words.\n\nJob: $task")

    /**
     * Hermes researches and builds something for the workshop: it answers with the JSON for [kind], which is
     * checked and stored like anything Atlas makes, then pops up (or arrives as a notification).
     */
    fun make(ctx: Context, kind: String, title: String, request: String, replaces: String = "") {
        if (!Nexus.atlasConfigured) {
            Store.addChat(Msg(role = "atlas", text = "I can't reach Hermes to build that: Nexus isn't set up in Systems."))
            return
        }
        val app = ctx.applicationContext
        val k = Specs.kindOf(kind, org.json.JSONObject())
        val name = title.ifBlank { Kind.noun(k) }
        val feed = Feed.start("WORKSHOP.BUILD", name, "run")
        running.value++
        scope.launch {
            val prompt = "Jon asked his Life OS app for a ${Kind.noun(k)} called \"$name\". Research what it needs: only look things up; " +
                "do not change, send, buy or install anything. Use real, current facts and never invent numbers; if something " +
                "can't be found, say so in the notes.\n\nWhat he wants: $request\n\n" +
                "Reply with ONLY one JSON object, no other words, in this format:\n${Specs.format(k)}"
            val msg = try {
                val raw = Nexus.delegate(prompt)
                val o = extractJson(raw) ?: if (k == Kind.SHEET && raw.contains(',')) org.json.JSONObject().put("csv", raw.trim().removePrefix("```csv").removeSuffix("```"))
                    else if (k == Kind.DOC && raw.isNotBlank()) org.json.JSONObject().put("markdown", raw.trim())
                    else throw SpecError("Hermes didn't send back anything I could open")
                val (m, _) = Workshop.make(k, name, o, source = "hermes", replaces = replaces)
                VaultSync.made(m)
                Feed.finish(feed, "ok", m.summary)
                if (!Workshop.present(m.id)) Proactive.notify(app, 4000 + (m.id.hashCode() and 0xfff), "Atlas made: ${m.title}",
                    "${Kind.noun(m.kind).replaceFirstChar { it.uppercase() }} · ${m.summary}. Tap to open it.", "made:${m.id}")
                "I made the ${Kind.noun(m.kind)} \"${m.title}\" (${m.summary}). It's in your Made library."
            } catch (e: Exception) {
                Feed.finish(feed, "fail", e.message?.take(40).orEmpty())
                "I couldn't build \"$name\": ${e.message?.take(120)}." +
                    if (e.message?.contains("401") == true) " ATLAS on Nexus was set up to want a hub token; it goes under Advanced in Systems." else ""
            } finally { running.value-- }
            Store.addChat(Msg(role = "atlas", text = msg))
            Nexus.log("Atlas", msg)
        }
    }

    /** The first complete JSON object in a reply, even when it's wrapped in a code fence or words. */
    fun extractJson(text: String): org.json.JSONObject? {
        var i = text.indexOf('{')
        while (i >= 0) {
            var depth = 0; var inStr = false; var esc = false
            val sb = StringBuilder()
            for (j in i until text.length) {
                val c = text[j]
                if (inStr) {
                    when {
                        esc -> { sb.append(c); esc = false }
                        c == '\\' -> { sb.append(c); esc = true }
                        c == '"' -> { sb.append(c); inStr = false }
                        c == '\n' -> sb.append("\\n")
                        c == '\r' -> {}
                        c == '\t' -> sb.append("\\t")
                        else -> sb.append(c)
                    }
                } else {
                    sb.append(c)
                    if (c == '"') inStr = true else if (c == '{') depth++ else if (c == '}') { depth--; if (depth == 0) break }
                }
            }
            try { return org.json.JSONObject(sb.toString()) } catch (_: Exception) {}
            i = text.indexOf('{', i + 1)
        }
        return null
    }

    private fun run(ctx: Context, kind: String, what: String, prompt: String) {
        if (!Nexus.atlasConfigured) {
            Store.addChat(Msg(role = "atlas", text = "I can't reach Hermes: Nexus isn't set up in Systems."))
            return
        }
        val app = ctx.applicationContext
        val feed = Feed.start(if (kind == "Research") "HERMES.RESEARCH" else "HERMES.JOB", what, "run")
        running.value++
        scope.launch {
            val text = try {
                Nexus.delegate(prompt).trim().ifBlank { "Hermes finished but didn't say anything." }.also { Feed.finish(feed, "ok", "returned") }
            } catch (e: Exception) {
                Feed.finish(feed, "fail", e.message?.take(40).orEmpty())
                "Hermes couldn't finish that (${e.message?.take(80)})." +
                    if (e.message?.contains("401") == true) " ATLAS on Nexus was set up to want a hub token; it goes under Advanced in Systems." else ""
            } finally { running.value-- }
            val msg = "$kind on \"${what.take(60)}\": $text"
            Store.addChat(Msg(role = "atlas", text = msg))
            Nexus.log("Atlas", msg)
            Proactive.notify(app, 3000 + (what.hashCode() and 0xfff), "Atlas: $kind done", text.take(300), "atlas")
        }
    }
}
