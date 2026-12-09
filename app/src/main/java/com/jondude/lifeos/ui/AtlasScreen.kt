package com.jondude.lifeos.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.jondude.lifeos.brain.Actions
import com.jondude.lifeos.brain.Brain
import com.jondude.lifeos.core.Store
import com.jondude.lifeos.voice.Speaker
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AtlasScreen(ctl: AtlasControl) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val chat by Store.chat.items.collectAsState()
    val actions by Store.actions.items.collectAsState()
    val thinking by Brain.thinking.collectAsState()
    val route by Brain.route.collectAsState()
    val focus by Brain.focus.collectAsState()
    val listening by ctl.listener.listening.collectAsState()
    val partial by ctl.listener.partial.collectAsState()
    val level by ctl.listener.level.collectAsState()
    val speaking by Speaker.speaking.collectAsState()
    val wake by ctl.wakeListening.collectAsState()
    var input by remember { mutableStateOf("") }
    var showDigest by remember { mutableStateOf(false) }
    val list = rememberLazyListState()

    LaunchedEffect(Unit) { ctl.greetIfNew() }
    LaunchedEffect(chat.size) { if (chat.isNotEmpty()) list.animateScrollToItem(chat.size - 1) }

    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Title("Atlas")
                Label(when {
                    listening && !wake -> "listening"
                    thinking -> "thinking"
                    speaking -> "speaking · tap orb to stop"
                    wake -> "say \"Atlas…\""
                    route.isNotBlank() -> "brain: $route"
                    else -> "online"
                })
            }
            Orb(84.dp, active = listening || thinking || speaking, level = if (listening) level else 0.3f,
                modifier = Modifier.clickable { ctl.talk() })
        }

        if (focus.isNotBlank()) {
            Panel(accent = Holo.amber) {
                Label("Focus", Holo.amber)
                Body(focus.substringBefore(".") + ".", size = 15)
                HoloButton("End", color = Holo.amber) { ctl.endFocus() }
            }
        }

        val pending = actions.filter { it.state == "pending" }
        pending.forEach { rec ->
            Panel(accent = Holo.amber) {
                Label("Amber · needs your OK", Holo.amber)
                Body(rec.label, size = 16)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HoloButton("Do it", color = Holo.amber) { scope.launch { Actions.confirm(ctx, rec) } }
                    HoloButton("Not now", color = Holo.muted) { Actions.decline(rec) }
                }
            }
        }

        LazyColumn(Modifier.weight(1f), state = list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(chat, key = { it.id }) { m ->
                val mine = m.role == "jon"
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                    Column(
                        Modifier
                            .fillMaxWidth(0.86f)
                            .background(if (mine) Holo.fill else Holo.panel, Holo.cutSmall)
                            .border(1.dp, if (mine) Holo.hairline else Holo.cyanFaint, Holo.cutSmall)
                            .padding(10.dp)
                    ) {
                        Label((if (mine) "Jon" else "Atlas") + " · " + SimpleDateFormat("h:mm a", Locale.US).format(Date(m.ts)),
                            if (mine) Holo.muted else Holo.cyanDim)
                        Body(m.text, size = 17)
                    }
                }
            }
            if (listening && partial.isNotBlank() && !wake) item { Body("“$partial”", Holo.cyanDim, 16) }
        }

        if (showDigest) DigestPanel { showDigest = false }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HoloField(input, { input = it }, "Talk to Atlas", Modifier.weight(1f), singleLine = false)
            HoloButton("Send", enabled = input.isNotBlank() && !thinking) {
                val t = input; input = ""; ctl.send(t)
            }
        }
        Row(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HoloButton(if (listening && !wake) "Listening…" else "Talk") { ctl.talk() }
            HoloButton(if (showDigest) "Hide digest" else "What I did today", color = Holo.cyanDim) { showDigest = !showDigest }
        }
    }
}

/** The daily "what I did for you" list, with undo for the things Atlas did on its own. */
@Composable
fun DigestPanel(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    Store.actions.items.collectAsState().value
    val today = Actions.today().sortedByDescending { it.ts }
    Panel("What I did today") {
        if (today.isEmpty()) Body("Nothing yet today.", Holo.muted, 15)
        today.take(12).forEach { a ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(8.dp).padding(end = 0.dp).background(
                    when (a.zone) { "green" -> Holo.green; "amber" -> Holo.amber; else -> Holo.red }, Holo.cutSmall)) { Spacer(Modifier.padding(5.dp)) }
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Body(a.label, size = 15)
                    Label(a.state, Holo.muted)
                }
                if (a.state == "done" && a.undoRef.isNotBlank()) {
                    HoloButton("Undo", color = Holo.cyanDim) { scope.launch { Actions.undo(ctx, a) } }
                }
            }
        }
        HoloButton("Close", color = Holo.muted) { onClose() }
    }
}
