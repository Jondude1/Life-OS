package com.jondude.lifeos.act

import android.content.Context
import com.jondude.lifeos.brain.Nexus
import com.jondude.lifeos.core.Feed
import com.jondude.lifeos.core.Msg
import com.jondude.lifeos.core.Store
import com.jondude.lifeos.work.Proactive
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

    private fun run(ctx: Context, kind: String, what: String, prompt: String) {
        if (!Nexus.atlasConfigured) {
            Store.addChat(Msg(role = "atlas", text = "I can't reach Hermes: Nexus isn't set up in the Systems tab."))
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
                    if (e.message?.contains("401") == true) " The hub wants its token: add it in the Systems tab." else ""
            } finally { running.value-- }
            val msg = "$kind on \"${what.take(60)}\": $text"
            Store.addChat(Msg(role = "atlas", text = msg))
            Nexus.log("Atlas", msg)
            Proactive.notify(app, 3000 + (what.hashCode() and 0xfff), "Atlas: $kind done", text.take(300), "atlas")
        }
    }
}
