package com.jondude.lifeos.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondude.lifeos.act.Jobs
import com.jondude.lifeos.act.Phone
import com.jondude.lifeos.act.Weather
import com.jondude.lifeos.brain.Actions
import com.jondude.lifeos.brain.Brain
import com.jondude.lifeos.brain.Nexus
import com.jondude.lifeos.core.Feed
import com.jondude.lifeos.core.FeedLine
import com.jondude.lifeos.core.Store
import com.jondude.lifeos.hub.CalendarRepo
import com.jondude.lifeos.hub.Tasks
import com.jondude.lifeos.voice.Speaker
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Live link state for the header chips, refreshed while the core screen is open. */
private object Links {
    val nexus = kotlinx.coroutines.flow.MutableStateFlow<Boolean?>(null)
}

@Composable
fun AtlasScreen(ctl: AtlasControl, tick: Int) {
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
    val feed by Feed.lines.collectAsState()
    val wx by Weather.now.collectAsState()
    val tasks by Tasks.items.collectAsState()
    val jobs by Jobs.running.collectAsState()
    val nexus by Links.nexus.collectAsState()
    val ideas by Store.ideas.items.collectAsState()
    var input by remember { mutableStateOf("") }
    var panel by remember { mutableStateOf("log") } // log, feed, digest
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val list = rememberLazyListState()

    LaunchedEffect(Unit) { ctl.greetIfNew() }
    LaunchedEffect(chat.size, panel) { if (chat.isNotEmpty() && panel == "log") list.animateScrollToItem(chat.size - 1) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(15_000) } }
    LaunchedEffect(tick) {
        Links.nexus.value = if (Nexus.atlasConfigured) Nexus.ping() else false
        Weather.brief(ctx)
        Tasks.refresh(ctx)
    }

    val state = when {
        listening && !wake -> CoreState.LISTENING
        thinking -> CoreState.THINKING
        speaking -> CoreState.SPEAKING
        wake -> CoreState.WAKE
        else -> CoreState.IDLE
    }
    val nextEvent = remember(tick, now / 60_000) {
        CalendarRepo.events(ctx, now, now + 3 * 24 * 60 * 60_000L).firstOrNull { !it.allDay && it.start > now }
    }
    val step = Store.currentStep()

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        // ── Header: identity, clock, links
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Label("life os // core", Holo.muted)
                Text("ATLAS", color = Holo.cyan, fontFamily = Holo.display, fontWeight = FontWeight.Bold, fontSize = 30.sp, letterSpacing = 6.sp,
                    lineHeight = 32.sp)
                Label(when (state) {
                    CoreState.LISTENING -> "receiving audio"
                    CoreState.THINKING -> "processing"
                    CoreState.SPEAKING -> "transmitting · tap core to stop"
                    CoreState.WAKE -> "standing by for \"Atlas\""
                    CoreState.IDLE -> "all systems nominal"
                }, if (state == CoreState.IDLE) Holo.cyanDim else Holo.amber)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(SimpleDateFormat("h:mm", Locale.US).format(Date(now)), color = Holo.text, fontFamily = Holo.display,
                    fontWeight = FontWeight.SemiBold, fontSize = 30.sp, lineHeight = 32.sp)
                Label(SimpleDateFormat("EEE MMM d", Locale.US).format(Date(now)), Holo.muted)
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StatusChip("nexus " + when (nexus) { true -> "link"; false -> "offline"; null -> "…" }, nexus)
            StatusChip("brain " + route.ifBlank { "ready" }.take(16), if (route == "offline") false else true)
            StatusChip(if (wake) "voice wake" else "voice", true)
            StatusChip("pwr ${Phone.battery(ctx)}%", Phone.battery(ctx) > 20)
            if (jobs > 0) StatusChip("hermes ×$jobs", null)
        }

        // ── Reactor flanked by telemetry
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Readout("next event", nextEvent?.let { countdown(it.start - now) } ?: "clear",
                    nextEvent?.title?.take(30) ?: "nothing in 3 days")
                Readout("tasks", "${tasks.count { !it.done }} open", tasks.firstOrNull { !it.done }?.title?.take(30) ?: "")
                Readout("week step", if (step == null) "unset" else if (step.done) "done" else "active",
                    step?.text?.take(30) ?: "pick one", if (step != null && !step.done) Holo.amber else Holo.cyan)
            }
            Box(Modifier.padding(horizontal = 6.dp).clickable { ctl.talk() }, contentAlignment = Alignment.Center) {
                ArcReactor(168.dp, state, if (listening) level else 0.3f)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Readout("weather", wx.substringBefore(' ').ifBlank { "--" }, wx.substringAfter(' ', "").lowercase())
                Readout("ideas", "${ideas.count { it.status == "open" }} inbox", "")
                Readout("actions today", "${Actions.today().count { it.state == "done" }}", "tap for digest", onClick = { panel = "digest" })
            }
        }

        // ── Focus (interview prep, check-in)
        if (focus.isNotBlank()) {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp).border(1.dp, Holo.amber.copy(alpha = 0.6f)).brackets(Holo.amber)
                .padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Label("mode engaged", Holo.amber)
                    Body(focus.substringBefore(".") + ".", size = 14)
                }
                HoloButton("Stand down", color = Holo.amber) { ctl.endFocus() }
            }
        }

        // ── Authorizations
        actions.filter { it.state == "pending" }.takeLast(3).forEach { rec ->
            Column(Modifier.fillMaxWidth().padding(top = 6.dp).background(Holo.amber.copy(alpha = 0.06f)).border(1.dp, Holo.amber.copy(alpha = 0.7f))
                .brackets(Holo.amber).padding(10.dp)) {
                Label("⚠ authorization required", Holo.amber)
                Body(rec.label, size = 15)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HoloButton("Execute", color = Holo.amber) { scope.launch { Actions.confirm(ctx, rec) } }
                    HoloButton("Abort", color = Holo.muted) { Actions.decline(rec) }
                }
            }
        }

        // ── Panel switcher
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            listOf("log" to "comms", "feed" to "systems feed", "digest" to "digest").forEach { (k, n) ->
                Label((if (panel == k) "▸ " else "  ") + n, if (panel == k) Holo.cyan else Holo.muted, Modifier.clickable { panel = k })
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth().border(1.dp, Holo.hairline).brackets(Holo.cyanDim).background(Holo.panel.copy(alpha = 0.45f))) {
            when (panel) {
                "feed" -> FeedPanel(feed)
                "digest" -> Column(Modifier.padding(10.dp)) { DigestList() }
                else -> LazyColumn(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 6.dp), state = list,
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(chat.takeLast(80), key = { it.id }) { m ->
                        val mine = m.role == "jon"
                        val newest = m.id == chat.lastOrNull()?.id && !mine && System.currentTimeMillis() - m.ts < 20_000
                        Row {
                            Box(Modifier.width(2.dp).height(if (mine) 18.dp else 22.dp).background(if (mine) Holo.muted else Holo.cyan))
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Label((if (mine) "jon" else "atlas") + " · " + SimpleDateFormat("h:mm a", Locale.US).format(Date(m.ts)),
                                    if (mine) Holo.muted else Holo.cyanDim)
                                if (mine) Body(m.text, Holo.text.copy(alpha = 0.7f), 15) else Typewriter(m.text, 16, animate = newest)
                            }
                        }
                    }
                    if (listening && partial.isNotBlank() && !wake) item { Body("› $partial", Holo.green, 15) }
                    // the last few feed lines ride under the conversation so the arms and legs are always visible
                    val recent = feed.filter { System.currentTimeMillis() - it.ts < 90_000 }.takeLast(4)
                    if (recent.isNotEmpty()) item { Column { recent.forEach { FeedRow(it) } } }
                }
            }
        }

        // ── Quick commands
        Row(Modifier.fillMaxWidth().padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                "Sitrep" to "Sitrep: what's on my plate today? Check my calendar, tasks and anything the hub has.",
                "Weather" to "What's the weather doing?",
                "Tomorrow" to "Get me ready for tomorrow.",
                "Career" to "Where am I on the job search this week, and what's the next move?",
                "Check-in" to "",
                "House" to "How's the house?",
            ).forEach { (n, q) ->
                Text(n.uppercase(), color = Holo.cyan, fontFamily = Holo.mono, fontSize = 11.sp, letterSpacing = 1.sp,
                    modifier = Modifier.border(1.dp, Holo.cyan.copy(alpha = 0.35f)).clickable(enabled = !thinking) {
                        if (q.isBlank()) ctl.startCheckIn() else ctl.send(q)
                    }.padding(horizontal = 10.dp, vertical = 6.dp))
            }
        }

        // ── Command line
        Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HoloField(input, { input = it }, if (thinking) "processing…" else "Command Atlas", Modifier.weight(1f), singleLine = false)
            Box(Modifier.size(48.dp).border(1.5.dp, if (listening) Holo.green else Holo.cyan, CircleShape)
                .background((if (listening) Holo.green else Holo.cyan).copy(alpha = 0.12f), CircleShape)
                .clickable { if (input.isNotBlank() && !thinking) { val t = input; input = ""; ctl.send(t) } else ctl.talk() },
                contentAlignment = Alignment.Center) {
                Text(if (input.isNotBlank()) "▶" else "◉", color = if (listening) Holo.green else Holo.cyan, fontSize = 20.sp)
            }
        }
    }
}

private fun countdown(ms: Long): String {
    val m = (ms / 60_000).coerceAtLeast(0)
    return when {
        m < 60 -> "T-${m}m"
        m < 24 * 60 -> "T-${m / 60}h ${m % 60}m"
        else -> "T-${m / (24 * 60)}d"
    }
}

@Composable
private fun FeedRow(l: FeedLine) {
    val c = when (l.status) { "ok" -> Holo.green; "fail" -> Holo.red; "wait" -> Holo.amber; "deny" -> Holo.red; else -> Holo.cyan }
    val tag = when (l.status) { "ok" -> "OK"; "fail" -> "FAIL"; "wait" -> "AUTH"; "deny" -> "DENY"; else -> "RUN" }
    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(l.ts)), color = Holo.muted, fontFamily = Holo.mono, fontSize = 9.sp)
        Spacer(Modifier.width(6.dp))
        Text("▸ ${l.code}", color = Holo.cyan, fontFamily = Holo.mono, fontSize = 10.sp)
        Spacer(Modifier.width(6.dp))
        Text((l.detail + if (l.result.isNotBlank()) " → ${l.result}" else "").lowercase(), color = Holo.text.copy(alpha = 0.65f),
            fontFamily = Holo.mono, fontSize = 10.sp, maxLines = 1, modifier = Modifier.weight(1f))
        Text(tag, color = c, fontFamily = Holo.mono, fontSize = 10.sp, modifier = Modifier.border(1.dp, c.copy(alpha = 0.5f)).padding(horizontal = 4.dp))
    }
}

@Composable
private fun FeedPanel(feed: List<FeedLine>) {
    LazyColumn(Modifier.fillMaxSize().padding(10.dp), reverseLayout = true) {
        if (feed.isEmpty()) item { Label("no activity yet · ask Atlas to do something", Holo.muted) }
        items(feed.reversed(), key = { it.id }) { FeedRow(it) }
    }
}

/** The daily "what I did for you" list, with undo for the things Atlas did on its own. */
@Composable
fun DigestList() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    Store.actions.items.collectAsState().value
    val today = Actions.today().sortedByDescending { it.ts }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionHeader("today's actions")
        if (today.isEmpty()) Body("Nothing yet today.", Holo.muted, 15)
        today.take(30).forEach { a ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(when (a.state) {
                    "done" -> Holo.green; "pending" -> Holo.amber; "undone", "declined" -> Holo.muted; else -> Holo.red
                }, CircleShape))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Body(a.label, size = 14)
                    Label("${a.zone} · ${a.state} · " + SimpleDateFormat("h:mm a", Locale.US).format(Date(a.ts)), Holo.muted)
                }
                if (a.state == "done" && a.undoRef.isNotBlank()) {
                    HoloButton("Undo", color = Holo.cyanDim) { scope.launch { Actions.undo(ctx, a) } }
                }
            }
        }
    }
}
