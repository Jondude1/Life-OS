package com.jondude.lifeos.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.jondude.lifeos.brain.Brain
import com.jondude.lifeos.brain.VaultSync
import com.jondude.lifeos.core.Logic
import com.jondude.lifeos.core.Msg
import com.jondude.lifeos.core.Prefs
import com.jondude.lifeos.core.Store
import com.jondude.lifeos.voice.Listener
import com.jondude.lifeos.voice.Speaker
import com.jondude.lifeos.voice.WakeWord
import com.jondude.lifeos.work.Proactive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Runs the conversation: typed or spoken turns, the wake word, and the short window to answer back. */
class AtlasControl(private val act: ComponentActivity) {
    val listener = Listener(act)
    val wakeListening = MutableStateFlow(false)
    private var resumed = false
    private var checkIn = false
    /** Whether Core shows the full conversation or the search sheet; set from shortcuts, the widget and notifications too. */
    var chatOpen by androidx.compose.runtime.mutableStateOf(false)
    var searchOpen by androidx.compose.runtime.mutableStateOf(false)
    private val retried = mutableSetOf<String>()

    /**
     * The front door: "What do you need?" A face Jon asks to bring back opens at once, on the phone.
     * Anything else goes to Atlas, told it came through the door so it can build a face when the need has parts.
     */
    fun need(text: String, fromVoice: Boolean = false) {
        val t = text.trim()
        if (t.isEmpty()) return
        com.jondude.lifeos.core.GuideState.markAsked()
        // Look-it-up work opens a Research face at once and starts the job on Nexus; he can watch it or leave it.
        com.jondude.lifeos.make.Research.route(t)?.let { topic ->
            val (m, nudge) = com.jondude.lifeos.act.ResearchJobs.start(act, topic)
            com.jondude.lifeos.make.Workshop.showing.value = m.id
            if (fromVoice || Prefs.speakReplies) Speaker.speak(nudge.ifBlank { "On it. You can watch me work, or leave it with me." })
            return
        }
        com.jondude.lifeos.make.FaceOps.recall(t)?.let { m ->
            com.jondude.lifeos.core.Feed.note("WORKSHOP.OPEN", m.title, "ok", "brought back")
            com.jondude.lifeos.make.Workshop.showing.value = m.id
            return
        }
        chatOpen = true
        send(t, fromVoice, door = true)
    }

    fun send(text: String, fromVoice: Boolean = false, door: Boolean = false) {
        val t = text.trim()
        if (t.isEmpty()) return
        if (checkIn) VaultSync.journal("- ${java.text.SimpleDateFormat("h:mm a", java.util.Locale.US).format(java.util.Date())}: $t")
        if (checkIn) com.jondude.lifeos.core.LifeOps.journalLine(t, 0)
        act.lifecycleScope.launch {
            val r = Brain.chat(act, t, door)
            if (checkIn) { checkIn = false; Brain.focus.value = "" }
            if (Prefs.speakReplies || fromVoice) {
                Speaker.speak(r.text) { act.runOnUiThread { afterReply(fromVoice) } }
            } else afterReply(fromVoice)
        }
    }

    /** Tries a turn again that failed because no brain answered. */
    fun retry(failedId: String) {
        if (Brain.thinking.value) return
        act.lifecycleScope.launch {
            val r = Brain.retry(act, failedId) ?: return@launch
            if (Prefs.speakReplies) Speaker.speak(r.text) { act.runOnUiThread { afterReply(false) } }
        }
    }

    /** Sends the last turn again on resume if it failed in the last half hour (the phone was probably off the tailnet). */
    fun retryIfRecentFailure() {
        val last = Store.chat.all.lastOrNull() ?: return
        if (last.failed && last.id !in retried && System.currentTimeMillis() - last.ts < 30 * 60_000L) { retried += last.id; retry(last.id) }
    }

    private fun afterReply(fromVoice: Boolean) {
        if (fromVoice && resumed) {
            // Conversation window: just answer, no wake word needed.
            listener.listen { heard ->
                if (!heard.isNullOrBlank()) send(heard, fromVoice = true) else resumeWake()
            }
        } else resumeWake()
    }

    /** The big orb: stop talking if Atlas is speaking, otherwise listen for one thing. */
    fun talk() {
        if (Speaker.speaking.value) { Speaker.stop(); return }
        wakeListening.value = false
        listener.listen { heard -> if (!heard.isNullOrBlank()) need(heard, fromVoice = true) else resumeWake() }
    }

    fun onResume() { resumed = true; resumeWake(); if (!Brain.thinking.value) retryIfRecentFailure() }

    fun onPause() {
        resumed = false
        wakeListening.value = false
        listener.cancel()
    }

    private fun resumeWake() {
        if (!resumed || !Prefs.wakeWord) { wakeListening.value = false; return }
        act.lifecycleScope.launch {
            delay(400)
            if (!resumed || !Prefs.wakeWord || Brain.thinking.value || Speaker.speaking.value || listener.listening.value) return@launch
            wakeListening.value = true
            listener.listen { heard ->
                val cmd = heard?.let { WakeWord.strip(it) }
                when {
                    cmd == null -> resumeWake()
                    cmd.isBlank() -> {
                        wakeListening.value = false
                        Speaker.speak("Yes?") { act.runOnUiThread { talk() } }
                    }
                    else -> { wakeListening.value = false; need(cmd, fromVoice = true) }
                }
            }
        }
    }

    /** Atlas speaks first once a day, when Jon opens the app. */
    fun greetIfNew() {
        val today = Logic.dayId(System.currentTimeMillis())
        if (Prefs.lastDay("greet") == today) return
        Prefs.markDay("greet", today)
        Store.addChat(Msg(role = "atlas", text = Proactive.brief(act)))
    }

    fun startCheckIn() {
        checkIn = true
        Brain.focus.value = "Evening check-in. Jon is telling you how today went. Log each thing that gave him energy or drained him with log_energy, " +
            "then say in one or two sentences what it suggests about the work he'd actually want. Keep it short."
        val q = "How did today go? Tell me one thing that gave you energy and one that drained you."
        Store.addChat(Msg(role = "atlas", text = q))
        if (Prefs.speakReplies) Speaker.speak(q) { act.runOnUiThread { afterReply(true) } }
    }

    /** Starts a mock interview for one role. */
    fun startPrep(roleTitle: String, company: String) {
        val what = roleTitle + if (company.isNotBlank()) " at $company" else ""
        Brain.focus.value = "Interview prep for $what. Run a realistic mock interview: ask one question at a time, " +
            "then give short, honest feedback on Jon's answer with a stronger version, then the next question. " +
            "Mix role-specific, behavioral and 'why this job' questions. Stop when he says he's done."
        send("Let's prep for my interview for $what. Start with your first question.")
    }

    fun endFocus() { Brain.focus.value = ""; checkIn = false }
}
