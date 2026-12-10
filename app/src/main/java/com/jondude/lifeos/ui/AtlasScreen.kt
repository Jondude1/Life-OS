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
 * Core: a calm home. Greeting, the reactor, anything that needs an OK, Atlas's latest word,
 * glanceable widgets, and a floating command bar. The full conversation and activity live in sheets.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AtlasScreen(ctl: AtlasControl, tick: Int) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val h = rememberHaptics()
    val chat by Store.chat.items.collectAsState()
    val actions by Store.actions.items.collectAsState()
    val thinking by Brain.thinking.collectAsState()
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
    val made by Store.made.items.collectAsState()
    var input by remember { mutableStateOf("") }
    var sheet by remember { mutableStateOf(Sheet.NONE) }
    val tablet = form() == Form.TABLET
    val twoCol = tablet && wide()
    androidx.activity.compose.BackHandler(ctl.chatOpen) { ctl.chatOpen = false }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) { ctl.greetIfNew() }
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
    val pending = actions.filter { it.state == "pending" }.takeLast(3)
    val lastAtlas = chat.lastOrNull { it.role != "jon" }
    val lastJon = chat.lastOrNull { it.role == "jon" }?.takeIf { j -> lastAtlas == null || j.ts >= lastAtlas.ts - 120_000 }
    val doneToday = Actions.today().count { it.state == "done" }

    fun submit() {
        if (input.isNotBlank() && !thinking) { val t = input; input = ""; h.tap(); ctl.need(t) } else { h.tap(); ctl.talk() }
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
        if (ctl.chatOpen) ConversationView(onBack = { ctl.chatOpen = false }, onRetry = { ctl.retry(it) }) else {
        val leftSide: @Composable ColumnScope.() -> Unit = {
            // ── Greeting
            ScreenHeader(
                eyebrow = SimpleDateFormat("EEEE, MMMM d", Locale.US).format(Date(now)) + " · " + greeting(now),
                title = "What do you need?",
                trailing = { SearchButton { ctl.searchOpen = true } },
            )
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusChip(when (nexus) { true -> "Nexus online"; false -> "Nexus offline"; null -> "Connecting" }, nexus)
                if (wake) StatusChip("Listening for “Atlas”", true)
                val batt = Phone.battery(ctx)
                if (batt in 0..100) StatusChip("Battery $batt%", batt > 20)
                if (jobs > 0) StatusChip(if (jobs == 1) "1 job running" else "$jobs jobs running", null)
            }

            // ── The reactor
            Column(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.pressable(scaleTo = 0.95f) { ctl.talk() }, contentAlignment = Alignment.Center) {
                    ArcReactor(if (tablet) 170.dp else 150.dp, state, if (listening) level else 0.3f)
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

            // ── Anything waiting on an OK
            pending.forEach { rec -> ApprovalCard(rec, onApprove = { h.confirm(); scope.launch { Actions.confirm(ctx, rec) } },
                onDecline = { Actions.decline(rec) }) }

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

            // ── Faces: pinned first, then the latest ones
            FacesPanel(made)

        }
        val rightSide: @Composable ColumnScope.() -> Unit = {
            // ── Atlas's latest word
            LatestCard(lastJon, lastAtlas, thinking, feed, onOpen = { ctl.chatOpen = true })

            // ── Today: top three and habits
            TodayCard()

            // ── What Atlas made lately
            val recentMade = made.filter { it.kind != com.jondude.lifeos.make.Kind.FACE }.sortedByDescending { it.updated }.take(3)
            if (recentMade.isNotEmpty()) {
                Panel {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Made for you", color = Holo.cyan, fontFamily = Holo.sans, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                            modifier = Modifier.weight(1f))
                        Text("${made.size} in Hub  ›", color = Holo.text2, fontFamily = Holo.sans, fontSize = 13.sp)
                    }
                    recentMade.forEachIndexed { i, m ->
                        if (i > 0) Hairline()
                        com.jondude.lifeos.ui.made.MadeRow(m) { com.jondude.lifeos.make.Workshop.showing.value = m.id }
                    }
                }
            }

            // ── At a glance
            Label("At a glance", modifier = Modifier.padding(start = 4.dp, top = 2.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Glance("Next up", Holo.cyan,
                    nextEvent?.let { countdown(it.start - now) } ?: "Clear",
                    nextEvent?.title ?: "Nothing in the next 3 days")
                Glance("Weather", Holo.yellow,
                    wx.substringBefore(' ').ifBlank { "--" },
                    wx.substringAfter(' ', "").lowercase().replaceFirstChar { it.uppercase() }.ifBlank { "Allow location for local weather" })
                Glance("Tasks", Holo.green,
                    "${tasks.count { !it.done }} open",
                    tasks.firstOrNull { !it.done }?.title ?: "All clear")
                Glance("This week", if (step != null && !step.done) Holo.amber else Holo.purple,
                    when { step == null -> "No step"; step.done -> "Done"; else -> "In progress" },
                    step?.text ?: "Pick one small career step")
                Glance("Ideas", Holo.purple, "${ideas.count { it.status == "open" }}", "in your inbox")
                Glance("Activity", Holo.cyan, "$doneToday", "done for you today") { sheet = Sheet.ACTIVITY }
            }
        }
        if (twoCol) Row(Modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                leftSide(); Spacer(Modifier.height(24.dp))
            }
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                rightSide(); Spacer(Modifier.height(24.dp))
            }
        } else Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            leftSide(); rightSide()
            Spacer(Modifier.height(24.dp))
        }
        }
        // soft fade where the content slides under the command bar
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(28.dp)
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)))))
        }

        // ── Suggestions and the command bar
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (if (ctl.chatOpen) listOf(
                "Sitrep" to "Sitrep: what's on my plate today? Check my calendar, tasks and anything the hub has.",
                "Weather" to "What's the weather doing?",
                "Tomorrow" to "Get me ready for tomorrow.",
                "Check-in" to "",
                "House" to "How's the house?",
            ) else listOf(
                "Plan my day" to "Plan my day",
                "Where do we stand?" to "Where do we stand on money?",
                "Prep for an interview" to "Prep me for an interview",
                "Who should I reach?" to "Who should I reach out to this week?",
                "Plan a trip" to "Help me plan a trip",
                "Check-in" to "",
                "House" to "How's the house?",
            )).forEach { (n, q) ->
                Text(n, color = Holo.text, fontFamily = Holo.sans, fontWeight = FontWeight.Medium, fontSize = 14.sp,
                    modifier = Modifier.pressable(enabled = !thinking) {
                        when { q.isBlank() -> { ctl.chatOpen = true; ctl.startCheckIn() }; ctl.chatOpen -> ctl.send(q); else -> ctl.need(q) } }
                        .background(Holo.glass, Holo.capsule).border(1.dp, Holo.stroke, Holo.capsule)
                        .padding(horizontal = 14.dp, vertical = 8.dp))
            }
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

private fun countdown(ms: Long): String {
    val m = (ms / 60_000).coerceAtLeast(0)
    return when {
        m < 60 -> "${m}m"
        m < 24 * 60 -> "${m / 60}h ${m % 60}m"
        else -> "${m / (24 * 60)}d"
    }
}

/** The faces Jon keeps: pinned ones first, then the latest, with the rest a tap away in Hub. */
@Composable
private fun FacesPanel(made: List<com.jondude.lifeos.make.Made>) {
    val faces = made.filter { it.kind == com.jondude.lifeos.make.Kind.FACE }
    if (faces.isEmpty()) return
    val pinned = com.jondude.lifeos.make.FaceOps.pinned(faces)
    val recent = faces.filter { it !in pinned }.sortedByDescending { it.updated }.take(if (pinned.size >= 3) 1 else 3 - pinned.size.coerceAtMost(2))
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Your faces", color = Holo.cyan, fontFamily = Holo.sans, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                modifier = Modifier.weight(1f))
            Text("${faces.size} in Hub  ›", color = Holo.text2, fontFamily = Holo.sans, fontSize = 13.sp,
                modifier = Modifier.pressable { Nav.tab.value = 3 })
        }
        (pinned + recent).forEach { m -> com.jondude.lifeos.ui.made.FaceChip(m) { com.jondude.lifeos.make.Workshop.showing.value = m.id } }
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
private fun LatestCard(lastJon: Msg?, lastAtlas: Msg?, thinking: Boolean, feed: List<FeedLine>, onOpen: () -> Unit) {
    val recent = feed.filter { System.currentTimeMillis() - it.ts < 90_000 }.takeLast(3)
    Panel(modifier = Modifier.pressable(scaleTo = 0.98f, onClick = onOpen).animateContentSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Atlas", color = Holo.cyan, fontFamily = Holo.sans, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                modifier = Modifier.weight(1f))
            Text("Conversation  ›", color = Holo.text2, fontFamily = Holo.sans, fontSize = 13.sp)
        }
        if (lastJon != null) {
            Text("“${lastJon.text}”", color = Holo.text2, fontFamily = Holo.sans, fontSize = 14.sp, maxLines = 2,
                overflow = TextOverflow.Ellipsis, lineHeight = 19.sp)
        }
        when {
            thinking -> ThinkingDots()
            lastAtlas != null -> {
                val fresh = System.currentTimeMillis() - lastAtlas.ts < 20_000
                Typewriter(lastAtlas.text.let { if (it.length > 420) it.take(420).trimEnd() + "…" else it }, 17, animate = fresh)
            }
            else -> Body("Ask me anything, or tap the core to talk.", Holo.text2, 16)
        }
        if (recent.isNotEmpty()) {
            Hairline()
            recent.forEach { ActivityRow(it) }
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

/** One glanceable widget: a coloured label, a big value, a short caption. */
@Composable
private fun Glance(label: String, color: Color, value: String, caption: String, onClick: (() -> Unit)? = null) {
    Column(
        Modifier.width(152.dp).height(124.dp)
            .let { if (onClick != null) it.pressable(onClick = onClick) else it }
            .background(Brush.verticalGradient(listOf(Color(0x1AFFFFFF), Color(0x0DFFFFFF))), Holo.tile)
            .border(1.dp, Holo.stroke, Holo.tile)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).background(color, CircleShape))
            Spacer(Modifier.width(6.dp))
            Text(label.uppercase(), color = color, fontFamily = Holo.sans, fontWeight = FontWeight.SemiBold, fontSize = 11.sp,
                letterSpacing = 0.6.sp)
        }
        Spacer(Modifier.weight(1f))
        Text(value, color = Holo.text, fontFamily = Holo.display, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 30.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(caption, color = Holo.text2, fontFamily = Holo.sans, fontSize = 12.5.sp, lineHeight = 16.sp, maxLines = 2,
            overflow = TextOverflow.Ellipsis)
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
