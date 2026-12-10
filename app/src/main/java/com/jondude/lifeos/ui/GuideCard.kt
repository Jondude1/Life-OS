package com.jondude.lifeos.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jondude.lifeos.core.Guide
import com.jondude.lifeos.core.GuideState
import com.jondude.lifeos.core.GuideStep
import com.jondude.lifeos.core.LifeOps
import com.jondude.lifeos.core.Store
import com.jondude.lifeos.make.FaceOps
import com.jondude.lifeos.make.Workshop

/**
 * The guided tour on Core. Off unless Jon turns it on (it offers itself once on a fresh install). While it's on,
 * it shows one step at a time; a step clears itself when he does the thing, and it stays on until he turns it off.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GuideCard(ctl: AtlasControl) {
    // Redraw when the guide changes or when what Jon has done changes.
    GuideState.version.collectAsState().value
    Store.made.items.collectAsState().value
    Store.big3.items.collectAsState().value
    Store.habits.items.collectAsState().value
    Store.goals.items.collectAsState().value
    Store.people.items.collectAsState().value
    Store.journal.items.collectAsState().value
    Store.chat.items.collectAsState().value

    if (!GuideState.on) {
        if (GuideState.offered) return
        Panel(accent = Holo.cyan) {
            Body("New here? I can show you around, one small step at a time.", size = 16)
            Body("You can stop the tour any time, and turn it back on in Systems or by asking me.", Holo.text2, 14)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HoloButton("Start the tour", filled = true) { GuideState.setOn(true) }
                HoloButton("No thanks", color = Holo.muted) { GuideState.dismissOffer() }
            }
        }
        return
    }

    val seen = GuideState.seen()
    val step = Guide.current(GuideState.from, GuideState.skipped, seen)
    val (done, total) = Guide.progress(GuideState.from, GuideState.skipped, seen)
    Panel(modifier = Modifier.animateContentSize(), accent = Holo.cyan) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Body("Guided tour", Holo.cyan, 13, Modifier.weight(1f), FontWeight.SemiBold)
            Body(if (step == null) "All $total done" else "${done + 1} of $total", Holo.text2, 13)
        }
        Box(Modifier.fillMaxWidth().height(3.dp).background(Holo.fill, Holo.capsule)) {
            Box(Modifier.fillMaxWidth((done.toFloat() / total).coerceIn(0.02f, 1f)).height(3.dp).background(Holo.cyan, Holo.capsule))
        }
        if (step == null) {
            Body("That's the whole tour. Ask me how to do anything, any time.", size = 16)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HoloButton("Start over", color = Holo.muted) { GuideState.restart() }
                HoloButton("Turn off the tour", color = Holo.muted) { GuideState.setOn(false) }
            }
        } else {
            Body(step.title, size = 17, weight = FontWeight.SemiBold)
            Body(step.body, Holo.text2, 15)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (step.tryIt.isNotBlank()) HoloButton(step.tryLabel, filled = true) { tryStep(ctl, step) }
                HoloButton("Next", color = Holo.muted) { GuideState.skip(step.id) }
                HoloButton("Turn off", color = Holo.muted) { GuideState.setOn(false) }
            }
        }
    }
}

private fun tryStep(ctl: AtlasControl, step: GuideStep) {
    val t = step.tryIt
    when {
        t.startsWith("ask:") -> ctl.need(t.removePrefix("ask:"))
        t.startsWith("face:") -> {
            val need = t.removePrefix("face:")
            val m = FaceOps.find(need)?.takeIf { it.kind == com.jondude.lifeos.make.Kind.FACE } ?: FaceOps.buildLocal(need)
            if (m != null) Workshop.showing.value = m.id
        }
        t.startsWith("tab:") -> Nav.tab.value = t.removePrefix("tab:").toIntOrNull() ?: 0
        t.startsWith("life:") -> LifeOps.openView.value = t.removePrefix("life:")
        t == "checkin" -> { ctl.chatOpen = true; ctl.startCheckIn() }
        t == "talk" -> ctl.talk()
    }
    // Steps the app can't see being done move on once tried.
    if (step.id in setOf("recall", "voice", "door")) GuideState.skip(step.id)
}

/** The switch in Systems. */
@Composable
fun GuidePanel() {
    GuideState.version.collectAsState().value
    Panel("Guided tour") {
        SwitchRow("Show the tour on Core", "One small step at a time, for as long as you want it", GuideState.on) { GuideState.setOn(it) }
        if (GuideState.on) HoloButton("Start over from the beginning", color = Holo.muted) { GuideState.restart() }
        Body("You can also say \"turn on the tour\" or \"turn off the tour\" to Atlas.", Holo.muted, 13)
    }
}
