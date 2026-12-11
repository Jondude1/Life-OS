package com.jondude.lifeos.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondude.lifeos.act.Jobs
import com.jondude.lifeos.act.Phone
import com.jondude.lifeos.act.Weather
import com.jondude.lifeos.brain.Actions
import com.jondude.lifeos.brain.Brain
import com.jondude.lifeos.brain.Nexus
import com.jondude.lifeos.core.ActionRecord
import com.jondude.lifeos.core.Feed
import com.jondude.lifeos.core.FeedLine
import com.jondude.lifeos.core.Msg
import com.jondude.lifeos.core.Store
import com.jondude.lifeos.hub.CalendarRepo
import com.jondude.lifeos.hub.Tasks
import com.jondude.lifeos.voice.Speaker
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Live link state for the status pills, refreshed while the core screen is open. */
private object Links {
    val nexus = kotlinx.coroutines.flow.MutableStateFlow<Boolean?>(null)
}

private enum class Sheet { NONE, ACTIVITY }

/**
 * Core, the front door: one question, "What do you need?", and the faces Jon chose to keep. Nothing else is
 * fixed here. Life, Career, Hub and Systems are faces too, made the first time he asks for one and kept only if
 * he pins them. What can't wait (an OK for an action, the tour, focus mode) shows while it matters, then goes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AtlasScreen(ctl: AtlasControl, tick: Int) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val h = rememberHaptics()
    val actions by Store.actions.items.collectAsState()
    val thinking by Brain.thinking.collectAsState()
    val focus by Brain.focus.collectAsState()
    val listening by ctl.listener.listening.collectAsState()
    val partial by ctl.listener.partial.collectAsState()
    val level by ctl.listener.level.collectAsState()
    val speaking by Speaker.speaking.collectAsState()
    val wake by ctl.wakeListening.collectAsState()
    val feed by Feed.lines.collectAsState()
    val jobs by Jobs.running.collectAsState()
    val nexus by Links.nexus.collectAsState()
    val made by Store.made.items.collectAsState()
    val offers by Store.offers.items.collectAsState()
    var input by remember { mutableStateOf("") }
    var sheet by remember { mutableStateOf(Sheet.NONE) }
    val tablet = form() == Form.TABLET
    androidx.activity.compose.BackHandler(ctl.chatOpen) { ctl.chatOpen = false }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) { ctl.greetIfNew() }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(60_000) } }
    LaunchedEffect(tick) {
        // Nexus is found on the tailnet with nothing typed, and the house comes through it.
        Links.nexus.value = (Nexus.atlasConfigured && Nexus.ping()) || Nexus.discover()
        if (Links.nexus.value == true) com.jondude.lifeos.act.Home.refresh()
        Weather.brief(ctx)
        Tasks.refresh(ctx)
        // A need that keeps coming back in what he asks gets one quiet offer of a face. Nothing is built unasked.
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { com.jondude.lifeos.make.FaceOps.noticeNeeds() } }
        // Research keeps going on Nexus while the app is closed: pick running jobs back up, and bring in reports from other devices.
        if (Links.nexus.value == true) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { com.jondude.lifeos.act.ResearchJobs.sync(ctx) } }
    }

    val state = when {
        listening && !wake -> CoreState.LISTENING
        thinking -> CoreState.THINKING
        speaking -> CoreState.SPEAKING
        wake -> CoreState.WAKE
        else -> CoreState.IDLE
    }
    val pending = actions.filter { it.state == "pending" }.takeLast(3)

    fun submit() {
        if (input.isNotBlank() && !thinking) { val t = input; input = ""; h.tap(); ctl.need(t) } else { h.tap(); ctl.talk() }
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
        if (ctl.chatOpen) ConversationView(onBack = { ctl.chatOpen = false }, onRetry = { ctl.retry(it) },
            onActivity = { sheet = Sheet.ACTIVITY }) else Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = if (tablet) 28.dp else 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // ── The question, with the conversation, search and Systems a tap away
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Label(SimpleDateFormat("EEEE, MMMM d", Locale.US).format(Date(now)) + " · " + greeting(now), Holo.cyan, Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DoorIcon("Conversation", { ChatGlyph(Holo.text, 18.dp) }) { ctl.chatOpen = true }
                    DoorIcon("Search", { SearchGlyph(Holo.text, 17.dp) }) { ctl.searchOpen = true }
                    DoorIcon("Systems", { Glyph(TabGlyph.GEAR, Holo.text, 19.dp) }) { Nav.open("systems") }
                }
            }
            Title("What do you need?")

            // ── Only what's wrong or running; a healthy link says nothing
            val chips = buildList {
                if (nexus == false) add("Nexus offline · captures stay on the phone" to false)
                if (jobs > 0) add((if (jobs == 1) "1 job running" else "$jobs jobs running") to null)
            }
            if (chips.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                chips.forEach { (l, ok) -> StatusChip(l, ok) }
            }

            // ── The reactor: tap to talk
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.pressable(scaleTo = 0.95f) { ctl.talk() }, contentAlignment = Alignment.Center) {
                    ArcReactor(if (tablet) 150.dp else 124.dp, state, if (listening) level else 0.3f)
                }
                Spacer(Modifier.height(6.dp))
                val caption = when (state) {
                    CoreState.LISTENING -> partial.ifBlank { "Listening…" }
                    CoreState.THINKING -> "Thinking…"
                    CoreState.SPEAKING -> "Speaking · tap to stop"
                    CoreState.WAKE -> "Say “Atlas”, or tap"
                    CoreState.IDLE -> "Tap to talk"
                }
                Text(caption, color = if (state == CoreState.LISTENING && partial.isNotBlank()) Holo.text else Holo.text2,
                    fontFamily = Holo.sans, fontSize = if (state == CoreState.LISTENING && partial.isNotBlank()) 18.sp else 14.sp,
                    fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, modifier = Modifier.animateContentSize())
            }

            // ── The guided tour, when it's on
            GuideCard(ctl)

            // ── What Atlas is working on right now, and reports that landed while he was away
            AtWork(made) { com.jondude.lifeos.make.Workshop.showing.value = it }

            // ── Anything waiting on an OK
            pending.forEach { rec -> ApprovalCard(rec, onApprove = { h.confirm(); scope.launch { Actions.confirm(ctx, rec) } },
                onDecline = { Actions.decline(rec) }) }

            // ── A face offered for a need that keeps coming back, built only if he says yes
            offers.filter { it.state == "open" }.maxByOrNull { it.created }?.let { o ->
                OfferCard(o, onYes = {
                    h.confirm(); com.jondude.lifeos.make.FaceOps.answer(o, true)
                    ctl.chatOpen = true; ctl.send("Build me a face for this: ${o.need}", door = true)
                }, onNo = { com.jondude.lifeos.make.FaceOps.answer(o, false) })
            }

            // ── Focus mode (interview prep, check-in)
            AnimatedVisibility(focus.isNotBlank(), enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Panel(accent = Holo.purple) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Focus mode", color = Holo.purple, fontFamily = Holo.sans, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Body(focus.substringBefore(".") + ".", size = 15)
                        }
                        Spacer(Modifier.width(10.dp))
                        HoloButton("End", color = Holo.muted) { ctl.endFocus() }
                    }
                }
            }

            // ── The faces he pinned, and nothing he didn't
            PinnedFaces(made, if (tablet) 3 else 2)
            Spacer(Modifier.height(24.dp))
        }
        // soft fade where the content slides under the command bar
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(28.dp)
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)))))
        }

        CommandBar(input, { input = it }, thinking, listening, ::submit)
    }

    if (ctl.searchOpen) SearchSheet(ctl, onClose = { ctl.searchOpen = false }, onAsk = { q -> ctl.searchOpen = false; ctl.chatOpen = true; ctl.send(q) })

    if (sheet != Sheet.NONE) {
        ModalBottomSheet(
            onDismissRequest = { sheet = Sheet.NONE },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Color(0xFF0E1215),
            scrimColor = Color.Black.copy(alpha = 0.55f),
        ) {
            when (sheet) {
                Sheet.ACTIVITY -> ActivitySheet(feed)
                Sheet.NONE -> {}
            }
        }
    }
}

private fun greeting(now: Long): String {
    val hr = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
    return when (hr) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; in 17..23 -> "Good evening"; else -> "Up late" }
}

/** A small round button in the door's top row. */
@Composable
private fun DoorIcon(desc: String, glyph: @Composable () -> Unit, onClick: () -> Unit) {
    Box(Modifier.size(38.dp).pressable(scaleTo = 0.9f, onClick = onClick).background(Holo.glass, CircleShape)
        .border(1.dp, Holo.stroke, CircleShape).semantics { contentDescription = desc }, contentAlignment = Alignment.Center) { glyph() }
}

/**
 * The faces Jon pinned, as tiles. With none pinned the door stays empty apart from one quiet line, because
 * the door shows only what he chose to keep.
 */
@Composable
internal fun PinnedFaces(made: List<com.jondude.lifeos.make.Made>, columns: Int) {
    val faces = made.filter { it.kind == com.jondude.lifeos.make.Kind.FACE }
    val pinned = com.jondude.lifeos.make.FaceOps.pinned(faces)
    if (pinned.isEmpty()) {
        Body("Ask for anything. Life, Career and Hub open when you name them, and whatever you pin stays here.",
            Holo.text3, 14, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp))
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            pinned.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { m -> FaceTile(m, Modifier.weight(1f)) { com.jondude.lifeos.make.Workshop.showing.value = m.id } }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
    if (faces.size > pinned.size) Text("All faces  ›", color = Holo.text2, fontFamily = Holo.sans, fontSize = 13.sp,
        modifier = Modifier.fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally)
            .pressable { Nav.hubView.value = "made"; Nav.open("hub") }.padding(8.dp))
}

/** One pinned face on the door: its name and what it's for. */
@Composable
private fun FaceTile(m: com.jondude.lifeos.make.Made, modifier: Modifier, onOpen: () -> Unit) {
    val need = remember(m.spec) { m.specJson.optString("need") }
    val screen = remember(m.spec) { runCatching { com.jondude.lifeos.make.Face.spec(m.specJson).screen }.getOrNull() }
    Column(
        modifier.height(104.dp).pressable(scaleTo = 0.97f, onClick = onOpen)
            .background(Brush.verticalGradient(listOf(Color(0x1AFFFFFF), Color(0x0DFFFFFF))), Holo.tile)
            .border(1.dp, Holo.stroke, Holo.tile)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            when (screen) {
                "life" -> Glyph(TabGlyph.LIFE, Holo.cyan, 16.dp)
                "career" -> Glyph(TabGlyph.COMPASS, Holo.cyan, 16.dp)
                "hub" -> Glyph(TabGlyph.CALENDAR, Holo.cyan, 16.dp)
                "systems" -> Glyph(TabGlyph.GEAR, Holo.cyan, 16.dp)
                else -> Box(Modifier.size(7.dp).background(Holo.cyan, CircleShape))
            }
            Spacer(Modifier.width(7.dp))
            Text(m.title, color = Holo.text, fontFamily = Holo.sans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(6.dp))
        Text(need.ifBlank { m.summary }, color = Holo.text2, fontFamily = Holo.sans, fontSize = 12.5.sp, lineHeight = 16.sp,
            maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

/** A speech bubble, for the conversation button. */
@Composable
private fun ChatGlyph(color: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width; val hgt = this.size.height; val s = w * 0.1f
        drawRoundRect(color, Offset(w * 0.06f, hgt * 0.1f), Size(w * 0.88f, hgt * 0.62f), CornerRadius(w * 0.2f, w * 0.2f), style = Stroke(s))
        drawLine(color, Offset(w * 0.3f, hgt * 0.72f), Offset(w * 0.22f, hgt * 0.92f), s, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.22f, hgt * 0.92f), Offset(w * 0.48f, hgt * 0.72f), s, cap = StrokeCap.Round)
    }
}

/** Atlas at work: each research job running on Nexus, live, and each report he hasn't looked at yet. */
@Composable
private fun AtWork(made: List<com.jondude.lifeos.make.Made>, open: (String) -> Unit) {
    val rows = made.filter { it.kind == com.jondude.lifeos.make.Kind.FACE }.mapNotNull { m ->
        com.jondude.lifeos.make.Research.jobOf(m.specJson)?.let { j -> Triple(m, j.optString("state"), j) }
    }.filter { (_, st, j) -> st == "working" || (st == "done" && !j.optBoolean("seen", true)) }
        .sortedByDescending { it.first.updated }.take(3)
    if (rows.isEmpty()) return
    val pulse by rememberInfiniteTransition(label = "work").animateFloat(0.35f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "work")
    Panel(accent = Holo.cyan) {
        rows.forEach { (m, st, j) ->
            Row(Modifier.fillMaxWidth().pressable { open(m.id) }, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(if (st == "working") Holo.cyan.copy(alpha = pulse) else Holo.green, CircleShape))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(m.title, color = Holo.text, fontFamily = Holo.sans, fontWeight = FontWeight.Medium, fontSize = 15.sp, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(if (st == "working") "Researching · ${j.optString("stage")} · ${j.optInt("sources")} sources read"
                        else "Report ready · ${j.optInt("sources")} sources", color = Holo.text2, fontFamily = Holo.sans, fontSize = 12.sp, maxLines = 1)
                    if (st == "working") {
                        // How far through it is, at a glance.
                        val at = com.jondude.lifeos.make.Research.stageIndex(j.optString("stage"))
                        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            com.jondude.lifeos.make.Research.STAGES.indices.forEach { i ->
                                Box(Modifier.weight(1f).height(3.dp).background(when { i < at -> Holo.cyan; i == at -> Holo.cyan.copy(alpha = pulse); else -> Holo.fill }, CircleShape))
                            }
                        }
                    }
                }
                Text("›", color = Holo.text3, fontSize = 18.sp)
            }
        }
    }
}

/** One offer of a face, with the reason it's being offered. Saying no keeps it from coming back for months. */
@Composable
private fun OfferCard(o: com.jondude.lifeos.make.Offer, onYes: () -> Unit, onNo: () -> Unit) {
    Panel(accent = Holo.cyan) {
        Body(o.reason, Holo.text2, 14)
        Body("Want a face for it?", Holo.text, 16, weight = FontWeight.Medium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HoloButton("Make it", filled = true, onClick = onYes)
            HoloButton("No thanks", color = Holo.muted, onClick = onNo)
        }
    }
}

@Composable
private fun ApprovalCard(rec: ActionRecord, onApprove: () -> Unit, onDecline: () -> Unit) {
    Panel(accent = Holo.amber) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).background(Holo.amber, CircleShape))
            Spacer(Modifier.width(8.dp))
            Text("Needs your OK", color = Holo.amber, fontFamily = Holo.sans, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        }
        Body(rec.label, size = 16)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HoloButton("Approve", color = Holo.amber, filled = true, onClick = onApprove)
            HoloButton("Not now", color = Holo.muted, onClick = onDecline)
        }
    }
}

@Composable
internal fun ThinkingDots() {
    val t = rememberInfiniteTransition(label = "dots")
    Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(3) { i ->
            val a by t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(600, delayMillis = i * 180, easing = FastOutSlowInEasing),
                RepeatMode.Reverse), label = "d$i")
            Box(Modifier.size(8.dp).background(Holo.cyan.copy(alpha = a), CircleShape))
        }
    }
}

/** The pill-shaped command bar: type, or tap the round button to talk. */
@Composable
private fun CommandBar(value: String, onChange: (String) -> Unit, thinking: Boolean, listening: Boolean, onGo: () -> Unit) {
    Row(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 6.dp).fillMaxWidth()
            .background(Holo.bar, RoundedCornerShape(28.dp))
            .border(1.dp, Holo.stroke, RoundedCornerShape(28.dp))
            .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            value = value, onValueChange = onChange, modifier = Modifier.weight(1f).padding(vertical = 8.dp),
            textStyle = TextStyle(fontFamily = Holo.sans, fontSize = 16.sp, color = Holo.text, lineHeight = 22.sp),
            cursorBrush = SolidColor(Holo.cyan), maxLines = 4,
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) Text(if (thinking) "Thinking…" else "What do you need?", color = Holo.text3,
                        fontFamily = Holo.sans, fontSize = 16.sp)
                    inner()
                }
            },
        )
        Spacer(Modifier.width(8.dp))
        val c = if (listening) Holo.green else Holo.cyan
        Box(Modifier.size(42.dp).pressable(scaleTo = 0.88f, haptic = false, onClick = onGo).background(c, CircleShape),
            contentAlignment = Alignment.Center) {
            if (value.isNotBlank()) SendGlyph(Color.Black, 18.dp) else MicGlyph(Color.Black, 20.dp)
        }
    }
}

@Composable
private fun MicGlyph(color: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width; val hgt = this.size.height
        val bw = w * 0.36f; val bh = hgt * 0.55f
        drawRoundRect(color, Offset((w - bw) / 2, hgt * 0.04f), Size(bw, bh), CornerRadius(bw / 2, bw / 2))
        val aw = w * 0.62f
        drawArc(color, 0f, 180f, false, Offset((w - aw) / 2, hgt * 0.22f), Size(aw, hgt * 0.52f),
            style = Stroke(w * 0.09f, cap = StrokeCap.Round))
        drawLine(color, Offset(w / 2, hgt * 0.74f), Offset(w / 2, hgt * 0.94f), w * 0.09f, cap = StrokeCap.Round)
    }
}

@Composable
private fun SendGlyph(color: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width; val hgt = this.size.height
        val s = w * 0.11f
        drawLine(color, Offset(w / 2, hgt * 0.9f), Offset(w / 2, hgt * 0.12f), s, cap = StrokeCap.Round)
        drawLine(color, Offset(w / 2, hgt * 0.1f), Offset(w * 0.16f, hgt * 0.44f), s, cap = StrokeCap.Round)
        drawLine(color, Offset(w / 2, hgt * 0.1f), Offset(w * 0.84f, hgt * 0.44f), s, cap = StrokeCap.Round)
    }
}

// ── Sheets ───────────────────────────────────────────────────────────────────

@Composable
private fun ActivitySheet(feed: List<FeedLine>) {
    var tab by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxWidth().fillMaxHeight(0.8f).padding(horizontal = 20.dp)) {
        Text("Activity", color = Holo.text, fontFamily = Holo.sans, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Spacer(Modifier.height(10.dp))
        Segmented(listOf("Live", "Today"), tab, Modifier.fillMaxWidth()) { tab = it }
        Spacer(Modifier.height(12.dp))
        if (tab == 0) {
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (feed.isEmpty()) item { Body("Nothing yet. Ask Atlas to do something and you'll see each step here.", Holo.text2, 15) }
                items(feed.reversed(), key = { it.id }) { ActivityRow(it, showTime = true) }
            }
        } else {
            Column(Modifier.verticalScroll(rememberScrollState())) { DigestList() }
        }
    }
}

private fun pretty(code: String): String =
    code.split('.', '_').joinToString(" ") { it.lowercase().replaceFirstChar { c -> c.uppercase() } }

/** One step Atlas took: a status dot, what it was, and how it went. */
@Composable
private fun ActivityRow(l: FeedLine, showTime: Boolean = false) {
    val (c, tag) = when (l.status) {
        "ok" -> Holo.green to "Done"; "fail" -> Holo.red to "Failed"; "wait" -> Holo.amber to "Needs OK"
        "deny" -> Holo.red to "Not allowed"; else -> Holo.cyan to "Working"
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).background(c, CircleShape))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(pretty(l.code), color = Holo.text, fontFamily = Holo.sans, fontWeight = FontWeight.Medium, fontSize = 14.sp, maxLines = 1)
            val sub = listOf(l.detail, l.result).filter { it.isNotBlank() }.joinToString(" · ")
            if (sub.isNotBlank()) Text(sub, color = Holo.text2, fontFamily = Holo.sans, fontSize = 12.5.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(tag, color = c, fontFamily = Holo.sans, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            if (showTime) Text(SimpleDateFormat("h:mm a", Locale.US).format(Date(l.ts)), color = Holo.text3, fontFamily = Holo.sans, fontSize = 11.sp)
        }
    }
}

/** The daily "what I did for you" list, with undo for the things Atlas did on its own. */
@Composable
fun DigestList() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    Store.actions.items.collectAsState().value
    val today = Actions.today().sortedByDescending { it.ts }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (today.isEmpty()) Body("Nothing yet today.", Holo.text2, 15)
        today.take(40).forEach { a ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(when (a.state) {
                    "done" -> Holo.green; "pending" -> Holo.amber; "undone", "declined" -> Holo.text3; else -> Holo.red
                }, CircleShape))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Body(a.label, size = 15)
                    Text("${a.state.replaceFirstChar { it.uppercase() }} · " + SimpleDateFormat("h:mm a", Locale.US).format(Date(a.ts)),
                        color = Holo.text3, fontFamily = Holo.sans, fontSize = 12.sp)
                }
                if (a.state == "done" && a.undoRef.isNotBlank()) {
                    HoloButton("Undo", color = Holo.muted) { scope.launch { Actions.undo(ctx, a) } }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}
