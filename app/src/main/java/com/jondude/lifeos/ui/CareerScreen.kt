package com.jondude.lifeos.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.jondude.lifeos.brain.Brain
import com.jondude.lifeos.brain.VaultSync
import com.jondude.lifeos.core.Energy
import com.jondude.lifeos.core.Logic
import com.jondude.lifeos.core.Role
import com.jondude.lifeos.core.Step
import com.jondude.lifeos.core.Store
import kotlinx.coroutines.launch

/** Career coach: finding the work Jon would actually want, and getting there. */
@Composable
fun CareerScreen(ctl: AtlasControl, goToAtlas: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val compass by Store.compass.collectAsState()
    val energy by Store.energy.items.collectAsState()
    val roles by Store.roles.items.collectAsState()
    val steps by Store.steps.items.collectAsState()
    val thinking by Brain.thinking.collectAsState()
    var logText by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var stepText by remember { mutableStateOf("") }
    var newTitle by remember { mutableStateOf("") }
    var newCompany by remember { mutableStateOf("") }
    var newNotes by remember { mutableStateOf("") }
    var showAllLog by remember { mutableStateOf(false) }
    val week = Logic.weekId(System.currentTimeMillis())
    val step = steps.lastOrNull { it.week == week }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenHeader("Career coach", "Career",
            "Finding work you'd actually want, then getting there. One honest log, one picture, one small step a week.")
        if (msg.isNotBlank()) Body(msg, Holo.amber, 15)

        // ---- Finding it
        Panel("Compass · what gives you energy") {
            Body(compass.ifBlank { "No picture yet. Log what lifts you and what drains you for a few days, then ask me to find the pattern." },
                if (compass.isBlank()) Holo.muted else Holo.text, 16)
            HoloField(logText, { logText = it }, "Something from today", singleLine = false)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HoloButton("Gave energy", color = Holo.green, enabled = logText.isNotBlank()) {
                    Store.energy.add(Energy(text = logText.trim(), kind = "energy")); logText = ""; VaultSync.compass()
                }
                HoloButton("Drained me", color = Holo.red, enabled = logText.isNotBlank()) {
                    Store.energy.add(Energy(text = logText.trim(), kind = "drain")); logText = ""; VaultSync.compass()
                }
            }
            HoloButton(if (thinking) "Thinking…" else "Find the pattern", enabled = !thinking && energy.isNotEmpty()) {
                scope.launch {
                    try {
                        val pic = Brain.complete(ctx,
                            "Write the current picture of what kind of work gives me energy and what drains me, from my energy log, " +
                                "roles and anything in my vault. 4 to 6 short sentences in second person ('You come alive when…'). " +
                                "End with one sentence naming the kind of role that fits best right now and one open question to test next. " +
                                "No headings, no actions.")
                        Store.setCompass(pic); VaultSync.compass(); msg = ""
                    } catch (e: Exception) { msg = "I couldn't reach my brain: ${e.message?.take(80)}" }
                }
            }
            val sorted = energy.sortedByDescending { it.created }
            if (sorted.isNotEmpty()) {
                Label("Recent", Holo.text3)
                (if (showAllLog) sorted else sorted.take(5)).forEach { e ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Pill(if (e.kind == "drain") "Drain" else "Energy", if (e.kind == "drain") Holo.red else Holo.green)
                        Spacer(Modifier.padding(5.dp))
                        Column(Modifier.weight(1f)) {
                            Body(e.text, size = 15)
                            Body(Logic.dayId(e.created).substring(5), Holo.text3, 12)
                        }
                        Body("✕", Holo.text3, 14, Modifier.pressable { Store.energy.remove(e.id); VaultSync.compass() }.padding(8.dp))
                    }
                }
                if (sorted.size > 5) HoloButton(if (showAllLog) "Show less" else "Show all ${sorted.size}", color = Holo.muted) { showAllLog = !showAllLog }
            }
        }

        // ---- Getting there: the weekly step
        Panel("This week's step · $week", accent = if (step != null && !step.done) Holo.cyanDim else Holo.hairline) {
            if (step != null) {
                Body(step.text, if (step.done) Holo.muted else Holo.text, 18)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!step.done) HoloButton("Done", color = Holo.green) { Store.steps.upsert(step.copy(done = true)); VaultSync.steps() }
                    else HoloButton("Not done", color = Holo.muted) { Store.steps.upsert(step.copy(done = false)); VaultSync.steps() }
                    HoloButton("Change", color = Holo.muted) { Store.steps.remove(step.id); VaultSync.steps() }
                }
            } else {
                Body("One small, concrete thing this week that moves you toward work you'd want.", Holo.muted, 15)
                HoloButton(if (thinking) "Thinking…" else "Suggest one", enabled = !thinking) {
                    scope.launch {
                        try {
                            val s = Brain.complete(ctx,
                                "Suggest exactly one small, concrete career step for me this week (doable in under two hours), " +
                                    "based on my compass, roles and last steps. Reply with only the step, one sentence, no preamble.")
                            stepText = s.lines().firstOrNull { it.isNotBlank() }?.trim()?.trim('"', '-', ' ') ?: s
                            msg = ""
                        } catch (e: Exception) { msg = "I couldn't reach my brain: ${e.message?.take(80)}" }
                    }
                }
                HoloField(stepText, { stepText = it }, "This week's step", singleLine = false)
                HoloButton("Set it", filled = true, enabled = stepText.isNotBlank()) {
                    Store.steps.add(Step(week = week, text = stepText.trim())); stepText = ""; VaultSync.steps()
                }
            }
            val past = steps.filter { it.week != week }.sortedByDescending { it.week }.take(4)
            if (past.isNotEmpty()) {
                Label("Earlier weeks", Holo.text3)
                past.forEach { Body("${if (it.done) "✓" else "○"}  ${it.text}", Holo.text2, 14) }
            }
        }

        // ---- Getting there: the people
        PeoplePanel(ctl, goToAtlas)

        // ---- Getting there: roles
        Panel("Roles you're weighing") {
            if (roles.isEmpty()) Body("Add a role you're curious about, even a vague one. I'll test it against your compass.", Holo.muted, 15)
            roles.sortedBy { Role.STATUSES.indexOf(it.status) }.forEach { r ->
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Body(r.title + if (r.company.isNotBlank()) " · ${r.company}" else "", size = 18,
                        weight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                    Pill(r.status.replaceFirstChar { it.uppercase() } + "  ›", when (r.status) {
                        "offer" -> Holo.green; "passed" -> Holo.text2; "interviewing" -> Holo.amber; else -> Holo.cyan
                    }, Modifier.pressable {
                        val next = Role.STATUSES[(Role.STATUSES.indexOf(r.status) + 1) % Role.STATUSES.size]
                        Store.roles.upsert(r.copy(status = next, updated = System.currentTimeMillis())); VaultSync.roles()
                    })
                    if (r.notes.isNotBlank()) Body(r.notes, Holo.muted, 14)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HoloButton("Test fit") {
                            goToAtlas()
                            ctl.send("How well does ${r.title}${if (r.company.isNotBlank()) " at ${r.company}" else ""} fit what gives me energy? " +
                                "Be honest about what would drain me, and tell me what I'd need to find out.")
                        }
                        HoloButton("Prep with Atlas", color = Holo.amber) { goToAtlas(); ctl.startPrep(r.title, r.company) }
                        HoloButton("Remove", color = Holo.muted) { Store.roles.remove(r.id); VaultSync.roles() }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Label("Add a role", Holo.text3)
            HoloField(newTitle, { newTitle = it }, "Role")
            HoloField(newCompany, { newCompany = it }, "Company (optional)")
            HoloField(newNotes, { newNotes = it }, "Why it's on your list (optional)", singleLine = false)
            HoloButton("Add role", filled = true, enabled = newTitle.isNotBlank()) {
                Store.roles.add(Role(title = newTitle.trim(), company = newCompany.trim(), notes = newNotes.trim()))
                newTitle = ""; newCompany = ""; newNotes = ""; VaultSync.roles()
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}
