package com.jondude.lifeos.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondude.lifeos.core.Areas
import com.jondude.lifeos.core.Goal
import com.jondude.lifeos.core.Habit
import com.jondude.lifeos.core.LifeLogic
import com.jondude.lifeos.core.LifeOps
import com.jondude.lifeos.core.Logic
import com.jondude.lifeos.core.Milestone
import com.jondude.lifeos.core.Review
import com.jondude.lifeos.core.Store
import kotlin.math.cos
import kotlin.math.sin

private val VIEWS = listOf("Today", "Goals", "Habits", "Journal", "Review")
private val MOODS = listOf("Rough", "Low", "Okay", "Good", "Great")
private val MOOD_COLORS = listOf(Holo.red, Holo.amber, Holo.yellow, Holo.green, Holo.cyan)

fun areaColor(a: String): Color = when (a) {
    "Career" -> Holo.cyan; "Work" -> Holo.purple; "Health" -> Holo.green; "Home" -> Holo.amber
    "Family" -> Color(0xFFFF6482); "Money" -> Holo.yellow; "Learning" -> Color(0xFF64D2FF); else -> Color(0xFFAC8E68)
}

/** The Life screen: the parts most "Life OS" systems share, in one place, with Atlas able to work in all of them. */
@Composable
fun LifeScreen(ctl: AtlasControl, goToAtlas: () -> Unit) {
    var view by remember { mutableIntStateOf(0) }
    val requested by LifeOps.openView.collectAsState()
    LaunchedEffect(requested) {
        requested?.let { r -> VIEWS.indexOfFirst { it.equals(r, true) }.takeIf { it >= 0 }?.let { view = it }; LifeOps.openView.value = null }
    }
    val ask: (String) -> Unit = { prompt -> goToAtlas(); ctl.chatOpen = true; ctl.send(prompt) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenHeader("Life OS", "Life", "Goals, habits, a daily line and a weekly look back. Atlas sees all of it.")
        Segmented(VIEWS, view) { view = it }
        when (view) {
            0 -> TodayView(ask)
            1 -> GoalsView(ask)
            2 -> HabitsView()
            3 -> JournalView()
            else -> ReviewView(ask)
        }
        Spacer(Modifier.height(96.dp))
    }
}

@Composable
internal fun Check(on: Boolean, color: Color = Holo.green, onClick: () -> Unit) {
    val h = rememberHaptics()
    Box(
        Modifier.size(26.dp).pressable(haptic = false) { h.tick(); onClick() }
            .background(if (on) color else Color.Transparent, CircleShape)
            .border(1.5.dp, if (on) color else Holo.text3, CircleShape),
        contentAlignment = Alignment.Center,
    ) { if (on) Body("✓", Color.Black, 15, weight = FontWeight.Bold) }
}

@Composable
fun MoodPicker(mood: Int, onPick: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        MOODS.forEachIndexed { i, label ->
            val sel = mood == i + 1
            Column(
                Modifier.weight(1f).pressable { onPick(if (sel) 0 else i + 1) }
                    .background(if (sel) MOOD_COLORS[i].copy(alpha = 0.18f) else Holo.fill, Holo.field)
                    .border(1.dp, if (sel) MOOD_COLORS[i].copy(alpha = 0.6f) else Color.Transparent, Holo.field)
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(10.dp).background(MOOD_COLORS[i].copy(alpha = if (sel) 1f else 0.45f), CircleShape))
                Spacer(Modifier.height(4.dp))
                Body(label, if (sel) Holo.text else Holo.text2, 12)
            }
        }
    }
}

@Composable
private fun Dots(days: List<Boolean>, color: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        days.forEach { Box(Modifier.size(9.dp).background(if (it) color else Holo.fill, CircleShape)) }
    }
}

// ── Today ────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TodayView(ask: (String) -> Unit) {
    val big3All by Store.big3.items.collectAsState()
    val habits by Store.habits.items.collectAsState()
    val journal by Store.journal.items.collectAsState()
    val today = Store.today()
    val big3 = big3All.firstOrNull { it.day == today } ?: com.jondude.lifeos.core.Big3(today)
    val entry = journal.firstOrNull { it.day == today } ?: com.jondude.lifeos.core.Journal(today)
    var editing by remember(big3.items) { mutableStateOf(big3.items.isEmpty()) }
    val drafts = remember(big3.items) { mutableStateMapOf<Int, String>().apply { (0 until 3).forEach { put(it, big3.items.getOrElse(it) { "" }) } } }
    var line by remember { mutableStateOf("") }

    Panel("Today's top three", accent = if (big3.items.isNotEmpty() && big3.done.count { it } == big3.items.size) Holo.green else Holo.hairline) {
        if (!editing) {
            big3.items.forEachIndexed { i, t ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Check(big3.isDone(i)) { LifeOps.toggleTop3(i) }
                    Spacer(Modifier.width(12.dp))
                    Body(t, if (big3.isDone(i)) Holo.text3 else Holo.text, 17, Modifier.weight(1f))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HoloButton("Change", color = Holo.muted) { editing = true }
                Body("${big3.done.count { it }} of ${big3.items.size} done", Holo.text3, 13, Modifier.align(Alignment.CenterVertically))
            }
        } else {
            Body("The three things that would make today a good day.", Holo.text2, 15)
            (0 until 3).forEach { i -> HoloField(drafts[i] ?: "", { drafts[i] = it }, "${i + 1}.") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HoloButton("Set", filled = true, enabled = drafts.values.any { it.isNotBlank() }) {
                    LifeOps.setTop3((0 until 3).map { drafts[it] ?: "" }); editing = false
                }
                HoloButton("Plan my day with Atlas") {
                    ask("Help me pick today's top three. Look at my calendar, tasks, goals and this week's career step, " +
                        "suggest three and set them with set_top3 once I agree.")
                }
            }
        }
    }

    val active = habits.filter { !it.archived }
    Panel("Habits today") {
        if (active.isEmpty()) Body("No habits yet. Add a couple in Habits, or tell Atlas what you want to build.", Holo.text2, 15)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            active.forEach { h ->
                val on = today in h.days
                val c = areaColor(h.area)
                Row(
                    Modifier.pressable { LifeOps.toggleHabit(h) }
                        .background(if (on) c.copy(alpha = 0.18f) else Holo.fill, Holo.capsule)
                        .border(1.dp, if (on) c.copy(alpha = 0.5f) else Holo.stroke, Holo.capsule)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Body(if (on) "✓ " else "○ ", if (on) c else Holo.text3, 14)
                    Body(h.name, if (on) Holo.text else Holo.text2, 15)
                    val s = LifeLogic.streak(h, today)
                    if (s > 1) Body("  $s", c, 13, weight = FontWeight.SemiBold)
                }
            }
        }
    }

    Panel("How's today?") {
        MoodPicker(entry.mood) { LifeOps.saveJournal(entry.copy(mood = it)) }
        if (entry.text.isNotBlank()) Body(entry.text, Holo.text2, 15)
        HoloField(line, { line = it }, "One line about today", singleLine = false)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HoloButton("Add to journal", enabled = line.isNotBlank()) { LifeOps.journalLine(line, 0); line = "" }
            HoloButton("It's a win", color = Holo.green, enabled = line.isNotBlank()) { LifeOps.addWin(line); line = "" }
        }
    }
}

// ── Goals ────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GoalsView(ask: (String) -> Unit) {
    val goals by Store.goals.items.collectAsState()
    var area by remember { mutableStateOf("All") }
    var adding by remember { mutableStateOf(false) }
    var showDone by remember { mutableStateOf(false) }
    val present = listOf("All") + Areas.ALL.filter { a -> goals.any { it.area == a } }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        present.forEach { a ->
            val sel = a == area
            val c = if (a == "All") Holo.cyan else areaColor(a)
            Box(Modifier.pressable { area = a }.background(if (sel) c.copy(alpha = 0.2f) else Holo.fill, Holo.capsule)
                .padding(horizontal = 14.dp, vertical = 7.dp)) { Body(a, if (sel) c else Holo.text2, 14) }
        }
    }
    val shown = goals.filter { area == "All" || it.area == area }
    val live = shown.filter { it.status == "active" || it.status == "paused" }.sortedBy { it.status != "active" }
    if (live.isEmpty() && !adding) Panel {
        Body("No goals here yet. A good goal says what you want and why; Atlas can break it into steps.", Holo.text2, 15)
    }
    live.forEach { GoalCard(it, ask) }
    if (adding) NewGoal { adding = false } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        HoloButton("New goal", filled = true) { adding = true }
        HoloButton("Set one with Atlas") {
            ask("Help me set a goal. Ask me what I want and why, then propose it with milestones and add it with add_goal once I agree.")
        }
    }
    val done = shown.filter { it.status == "done" || it.status == "dropped" }
    if (done.isNotEmpty()) {
        HoloButton(if (showDone) "Hide finished" else "Finished (${done.size})", color = Holo.muted) { showDone = !showDone }
        if (showDone) done.forEach { g -> Body("${if (g.status == "done") "✓" else "–"}  ${g.title}", Holo.text3, 15) }
    }
}

@Composable
private fun GoalCard(g: Goal, ask: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var step by remember { mutableStateOf("") }
    val c = areaColor(g.area)
    Panel(modifier = Modifier.pressable(scaleTo = 0.99f) { open = !open }, accent = if (g.status == "active") c else Holo.hairline) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Body(g.title, Holo.text, 17, weight = FontWeight.SemiBold)
                Body("${g.area} · this ${g.horizon}${if (g.status == "paused") " · paused" else ""}", Holo.text3, 13)
            }
            Body("${(g.progress * 100).toInt()}%", c, 17, weight = FontWeight.SemiBold)
        }
        Box(Modifier.fillMaxWidth().height(5.dp).background(Holo.fill, Holo.capsule)) {
            Box(Modifier.fillMaxWidth(g.progress.coerceIn(0f, 1f)).height(5.dp).background(c, Holo.capsule))
        }
        if (!open) g.next?.let { Body("Next: ${it.text}", Holo.text2, 14) }
        if (open) {
            if (g.why.isNotBlank()) Body("Why: ${g.why}", Holo.text2, 14)
            g.milestones.forEachIndexed { i, m ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Check(m.done, c) { LifeOps.toggleMilestone(g, i) }
                    Spacer(Modifier.width(10.dp))
                    Body(m.text, if (m.done) Holo.text3 else Holo.text, 15, Modifier.weight(1f))
                    Body("✕", Holo.text3, 13, Modifier.pressable { LifeOps.saveGoal(g.copy(milestones = g.milestones.filterIndexed { k, _ -> k != i })) }.padding(6.dp))
                }
            }
            HoloField(step, { step = it }, "Add a milestone")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HoloButton("Add", enabled = step.isNotBlank()) { LifeOps.saveGoal(g.copy(milestones = g.milestones + Milestone(step.trim()))); step = "" }
                HoloButton("Break it down", color = c) {
                    ask("Break my goal \"${g.title}\" into 3 to 6 concrete milestones, smallest first. Add them with goal_progress once I agree.")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HoloButton("Done", color = Holo.green) { LifeOps.saveGoal(g.copy(status = "done")) }
                HoloButton(if (g.status == "paused") "Resume" else "Pause", color = Holo.muted) {
                    LifeOps.saveGoal(g.copy(status = if (g.status == "paused") "active" else "paused"))
                }
                HoloButton("Drop", color = Holo.red) { LifeOps.saveGoal(g.copy(status = "dropped")) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewGoal(close: () -> Unit) {
    var title by remember { mutableStateOf("") }
    var why by remember { mutableStateOf("") }
    var ms by remember { mutableStateOf("") }
    var area by remember { mutableIntStateOf(0) }
    var horizon by remember { mutableIntStateOf(1) }
    val horizons = listOf("month", "quarter", "year")
    Panel("New goal") {
        HoloField(title, { title = it }, "What do you want?")
        HoloField(why, { why = it }, "Why it matters", singleLine = false)
        Label("Area", Holo.text3)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Areas.ALL.forEachIndexed { i, a ->
                val sel = i == area
                Box(Modifier.pressable { area = i }.background(if (sel) areaColor(a).copy(alpha = 0.22f) else Holo.fill, Holo.capsule)
                    .padding(horizontal = 12.dp, vertical = 6.dp)) { Body(a, if (sel) areaColor(a) else Holo.text2, 14) }
            }
        }
        Label("By the end of this", Holo.text3)
        Segmented(listOf("Month", "Quarter", "Year"), horizon) { horizon = it }
        HoloField(ms, { ms = it }, "Milestones, one per line", singleLine = false, minLines = 3)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HoloButton("Add goal", filled = true, enabled = title.isNotBlank()) {
                LifeOps.addGoal(title, Areas.ALL[area], horizons[horizon], why, ms.lines()); close()
            }
            HoloButton("Cancel", color = Holo.muted) { close() }
        }
    }
}

// ── Habits ───────────────────────────────────────────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HabitsView() {
    val habits by Store.habits.items.collectAsState()
    var name by remember { mutableStateOf("") }
    var area by remember { mutableIntStateOf(2) }
    val today = Store.today()
    val active = habits.filter { !it.archived }
    if (active.isEmpty()) Panel { Body("Small things you want to do most days. Tick them here or tell Atlas \"I went for a walk\".", Holo.text2, 15) }
    active.forEach { h -> HabitRow(h, today) }
    Panel("New habit") {
        HoloField(name, { name = it }, "e.g. Walk 20 minutes")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Areas.ALL.forEachIndexed { i, a ->
                val sel = i == area
                Box(Modifier.pressable { area = i }.background(if (sel) areaColor(a).copy(alpha = 0.22f) else Holo.fill, Holo.capsule)
                    .padding(horizontal = 12.dp, vertical = 6.dp)) { Body(a, if (sel) areaColor(a) else Holo.text2, 14) }
            }
        }
        HoloButton("Add habit", filled = true, enabled = name.isNotBlank()) { LifeOps.addHabit(name, Areas.ALL[area]); name = "" }
    }
    val archived = habits.filter { it.archived }
    if (archived.isNotEmpty()) Panel("Archived") {
        archived.forEach { h ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Body(h.name, Holo.text3, 15, Modifier.weight(1f))
                HoloButton("Bring back", color = Holo.muted) { Store.habits.upsert(h.copy(archived = false)); com.jondude.lifeos.brain.VaultSync.habits() }
            }
        }
    }
}

@Composable
private fun HabitRow(h: Habit, today: String) {
    val c = areaColor(h.area)
    var menu by remember { mutableStateOf(false) }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Check(today in h.days, c) { LifeOps.toggleHabit(h) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f).pressable(scaleTo = 0.99f, haptic = false) { menu = !menu }) {
                Body(h.name, Holo.text, 17)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dots(LifeLogic.lastDays(h, 7, today), c)
                    Spacer(Modifier.width(10.dp))
                    Body(h.area, Holo.text3, 12)
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Body("${LifeLogic.streak(h, today)}", c, 20, weight = FontWeight.SemiBold)
                Body("best ${LifeLogic.best(h)}", Holo.text3, 11)
            }
        }
        if (menu) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HoloButton("Archive", color = Holo.muted) { Store.habits.upsert(h.copy(archived = true)); com.jondude.lifeos.brain.VaultSync.habits() }
            HoloButton("Delete", color = Holo.red) { Store.habits.remove(h.id); com.jondude.lifeos.brain.VaultSync.habits() }
        }
    }
}

// ── Journal ──────────────────────────────────────────────────────────────────

@Composable
private fun JournalView() {
    val journal by Store.journal.items.collectAsState()
    val today = Store.today()
    val entry = journal.firstOrNull { it.day == today } ?: com.jondude.lifeos.core.Journal(today)
    var text by remember(entry.text) { mutableStateOf(entry.text) }
    var win by remember { mutableStateOf("") }
    Panel("Today · ${today.substring(5)}") {
        MoodPicker(entry.mood) { LifeOps.saveJournal(entry.copy(mood = it)) }
        HoloField(text, { text = it }, "What happened, what you're thinking", singleLine = false, minLines = 4)
        HoloButton("Save", filled = true, enabled = text != entry.text) { LifeOps.saveJournal(entry.copy(text = text.trim())) }
        Label("Wins", Holo.text3)
        entry.wins.forEachIndexed { i, w ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Body("★", Holo.green, 14); Spacer(Modifier.width(8.dp))
                Body(w, Holo.text, 15, Modifier.weight(1f))
                Body("✕", Holo.text3, 13, Modifier.pressable { LifeOps.saveJournal(entry.copy(wins = entry.wins.filterIndexed { k, _ -> k != i })) }.padding(6.dp))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HoloField(win, { win = it }, "Something that went right", Modifier.weight(1f))
            HoloButton("Add", color = Holo.green, enabled = win.isNotBlank()) { LifeOps.addWin(win); win = "" }
        }
    }
    val month = today.substring(0, 7)
    val monthWins = journal.filter { it.day.startsWith(month) }.sortedByDescending { it.day }.flatMap { j -> j.wins.map { j.day to it } }
    if (monthWins.isNotEmpty()) Panel("Looking back · ${monthWins.size} wins this month", accent = Holo.green) {
        monthWins.take(12).forEach { (d, w) -> Body("${d.substring(5)}  $w", Holo.text2, 14) }
    }
    val past = journal.filter { it.day != today && (it.text.isNotBlank() || it.mood > 0 || it.wins.isNotEmpty()) }.sortedByDescending { it.day }
    if (past.isNotEmpty()) Panel("Earlier") {
        past.take(14).forEachIndexed { i, j ->
            if (i > 0) Hairline()
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (j.mood > 0) Box(Modifier.size(9.dp).background(MOOD_COLORS[j.mood - 1], CircleShape)) else Spacer(Modifier.size(9.dp))
                Spacer(Modifier.width(10.dp))
                Body(j.day.substring(5) + if (j.mood > 0) " · ${MOODS[j.mood - 1]}" else "", Holo.text3, 13)
            }
            if (j.text.isNotBlank()) Body(j.text.take(280), Holo.text2, 15)
            if (j.wins.isNotEmpty()) Body("★ " + j.wins.joinToString("  ★ "), Holo.green, 13)
        }
    }
}

// ── Review ───────────────────────────────────────────────────────────────────

@Composable
private fun ReviewView(ask: (String) -> Unit) {
    val reviews by Store.reviews.items.collectAsState()
    val now = System.currentTimeMillis()
    val week = Logic.weekId(now)
    val existing = reviews.firstOrNull { it.week == week }
    val days = LifeLogic.weekDays(now)
    val ratings = remember(existing) { mutableStateMapOf<String, Int>().apply { putAll(existing?.ratings ?: emptyMap()) } }
    var wins by remember(existing) {
        mutableStateOf(existing?.wins ?: Store.journal.all.filter { it.day in days }.flatMap { it.wins }.joinToString("\n") { "- $it" })
    }
    var drains by remember(existing) {
        mutableStateOf(existing?.drains ?: Store.energy.all.filter { it.kind == "drain" && Logic.dayId(it.created) in days }.joinToString("\n") { "- ${it.text}" })
    }
    val focus = remember(existing) { mutableStateMapOf<Int, String>().apply { (0 until 3).forEach { put(it, existing?.focus?.getOrNull(it) ?: "") } } }
    var saved by remember { mutableStateOf(false) }

    Panel("Week ${week.substringAfter("-W")} · how did each part of life feel?") {
        Areas.ALL.forEach { a ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Body(a, Holo.text, 15, Modifier.width(84.dp))
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..5).forEach { n ->
                        val on = (ratings[a] ?: 0) >= n
                        Box(Modifier.weight(1f).height(26.dp).pressable(haptic = true) { ratings[a] = if (ratings[a] == n) 0 else n }
                            .background(if (on) areaColor(a).copy(alpha = 0.25f + 0.15f * n) else Holo.fill, Holo.field))
                    }
                }
                Body("${ratings[a]?.takeIf { it > 0 } ?: "–"}", Holo.text2, 14, Modifier.padding(start = 10.dp).width(16.dp))
            }
        }
    }
    val history = (reviews.filter { it.week != week } + Review(week, ratings.toMap())).sortedBy { it.week }.takeLast(4)
    if (ratings.values.any { it > 0 } || reviews.isNotEmpty()) Panel("Life balance") {
        BalanceWheel(ratings.toMap(), LifeLogic.balance(history.dropLast(1)))
        Body("Filled shape is this week; the outline is the average of the weeks before.", Holo.text3, 12)
    }
    Panel("Looking back") {
        HoloField(wins, { wins = it }, "Wins this week", singleLine = false, minLines = 3)
        HoloField(drains, { drains = it }, "What drained you", singleLine = false, minLines = 2)
    }
    Panel("Next week's focus") {
        (0 until 3).forEach { i -> HoloField(focus[i] ?: "", { focus[i] = it }, "${i + 1}.") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HoloButton(if (saved) "Saved" else "Save review", filled = true) {
                LifeOps.saveReview(Review(week, ratings.filterValues { it > 0 }, wins.trim(), drains.trim(),
                    (0 until 3).mapNotNull { focus[it]?.trim()?.takeIf { s -> s.isNotBlank() } }, existing?.summary ?: "",
                    existing?.created ?: System.currentTimeMillis()))
                saved = true
            }
            HoloButton("Sum up my week") {
                ask("Do my weekly review with me. Look at this week's journal, wins, habits, goals, energy log and calendar, " +
                    "tell me in a few sentences how the week went, then suggest three focus points for next week.")
            }
        }
    }
    val past = reviews.filter { it.week != week }.sortedByDescending { it.week }.take(6)
    if (past.isNotEmpty()) Panel("Earlier reviews") {
        past.forEachIndexed { i, r ->
            if (i > 0) Hairline()
            Body(r.week, Holo.text3, 13)
            if (r.focus.isNotEmpty()) Body("Focus: " + r.focus.joinToString(" · "), Holo.text2, 14)
            if (r.summary.isNotBlank()) Body(r.summary.take(240), Holo.text2, 14)
        }
    }
}

/** A radar of how each area of life felt: this week filled, earlier weeks as an outline. */
@Composable
fun BalanceWheel(now: Map<String, Int>, before: Map<String, Float>) {
    val tm = rememberTextMeasurer()
    Canvas(Modifier.fillMaxWidth().aspectRatio(1.15f)) {
        val n = Areas.ALL.size
        val cx = size.width / 2; val cy = size.height / 2
        val r = minOf(cx, cy) * 0.72f
        fun pt(i: Int, v: Float): Offset {
            val ang = -Math.PI / 2 + 2 * Math.PI * i / n
            return Offset(cx + (r * v * cos(ang)).toFloat(), cy + (r * v * sin(ang)).toFloat())
        }
        for (ring in 1..5) {
            val p = Path()
            (0 until n).forEach { i -> val o = pt(i, ring / 5f); if (i == 0) p.moveTo(o.x, o.y) else p.lineTo(o.x, o.y) }
            p.close(); drawPath(p, Holo.stroke, style = Stroke(1.dp.toPx()))
        }
        (0 until n).forEach { i -> drawLine(Holo.stroke, Offset(cx, cy), pt(i, 1f), 1.dp.toPx()) }
        if (before.values.any { it > 0 }) {
            val p = Path()
            Areas.ALL.forEachIndexed { i, a -> val o = pt(i, (before[a] ?: 0f) / 5f); if (i == 0) p.moveTo(o.x, o.y) else p.lineTo(o.x, o.y) }
            p.close(); drawPath(p, Holo.text3, style = Stroke(1.5.dp.toPx()))
        }
        val p = Path()
        Areas.ALL.forEachIndexed { i, a -> val o = pt(i, (now[a] ?: 0) / 5f); if (i == 0) p.moveTo(o.x, o.y) else p.lineTo(o.x, o.y) }
        p.close()
        drawPath(p, Holo.cyan.copy(alpha = 0.22f)); drawPath(p, Holo.cyan, style = Stroke(2.dp.toPx()))
        Areas.ALL.forEachIndexed { i, a ->
            val o = pt(i, 1.2f)
            val layout = tm.measure(a, TextStyle(color = areaColor(a), fontSize = 12.sp, fontFamily = Holo.sans))
            drawText(layout, topLeft = Offset(o.x - layout.size.width / 2f, o.y - layout.size.height / 2f))
            val v = pt(i, (now[a] ?: 0) / 5f)
            if ((now[a] ?: 0) > 0) drawCircle(areaColor(a), 3.5.dp.toPx(), v)
        }
    }
}

/** Today on the Core screen: the top three to tick and today's habits, with a way into the Life tab. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TodayCard() {
    val big3All by Store.big3.items.collectAsState()
    val habits by Store.habits.items.collectAsState()
    val today = Store.today()
    val big3 = big3All.firstOrNull { it.day == today }
    val active = habits.filter { !it.archived }
    val open = { LifeOps.openView.value = "today" }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Body("Today", Holo.cyan, 13, Modifier.weight(1f), FontWeight.SemiBold)
            Body("Life  ›", Holo.text2, 13, Modifier.pressable { open() })
        }
        if (big3 == null || big3.items.isEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Body("No top three yet.", Holo.text2, 15, Modifier.weight(1f))
                HoloButton("Set them") { open() }
            }
        } else big3.items.forEachIndexed { i, t ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Check(big3.isDone(i)) { LifeOps.toggleTop3(i) }
                Spacer(Modifier.width(12.dp))
                Body(t, if (big3.isDone(i)) Holo.text3 else Holo.text, 16, Modifier.weight(1f))
            }
        }
        if (active.isNotEmpty()) {
            Hairline()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                active.forEach { h ->
                    val on = today in h.days
                    val c = areaColor(h.area)
                    Box(Modifier.pressable { LifeOps.toggleHabit(h) }
                        .background(if (on) c.copy(alpha = 0.18f) else Holo.fill, Holo.capsule)
                        .padding(horizontal = 11.dp, vertical = 6.dp)) {
                        Body((if (on) "✓ " else "") + h.name, if (on) c else Holo.text2, 13)
                    }
                }
            }
        }
    }
}
