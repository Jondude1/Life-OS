package com.jondude.lifeos.ui.made

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jondude.lifeos.brain.Actions
import com.jondude.lifeos.core.LifeLogic
import com.jondude.lifeos.core.LifeOps
import com.jondude.lifeos.core.Logic
import com.jondude.lifeos.core.PeopleLogic
import com.jondude.lifeos.core.Proposed
import com.jondude.lifeos.core.Store
import com.jondude.lifeos.hub.CalendarRepo
import com.jondude.lifeos.hub.Tasks
import com.jondude.lifeos.make.Face
import com.jondude.lifeos.make.FaceBlock
import com.jondude.lifeos.make.FaceOps
import com.jondude.lifeos.make.Made
import com.jondude.lifeos.make.Refine
import com.jondude.lifeos.make.Research
import com.jondude.lifeos.make.Collections
import com.jondude.lifeos.make.Specs
import com.jondude.lifeos.make.Workshop
import com.jondude.lifeos.ui.Body
import com.jondude.lifeos.ui.Check
import com.jondude.lifeos.ui.Hairline
import com.jondude.lifeos.ui.Holo
import com.jondude.lifeos.ui.HoloButton
import com.jondude.lifeos.ui.HoloField
import com.jondude.lifeos.ui.Panel
import com.jondude.lifeos.ui.Pill
import com.jondude.lifeos.ui.areaColor
import com.jondude.lifeos.ui.pressable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A face on screen: each block drawn from what it holds or, for live blocks, from Jon's data right now.
 * Ticks, figures and notes typed here are saved into the face; buttons act through Atlas's own action layer,
 * so a button can never do more than Atlas itself is allowed to.
 */
@Composable
fun FaceView(m: Made, onAsk: (String) -> Unit) {
    val spec = remember(m.spec) { try { Face.spec(m.specJson) } catch (_: Exception) { null } }
    if (spec == null) { DocView("This face couldn't be read."); return }
    // How the face has been used, read once as it opens, so nothing moves while Jon is looking at it.
    val now = remember(m.id) { System.currentTimeMillis() }
    val use = remember(m.id) { FaceOps.opened(m); FaceOps.use(m.id) }
    var tidyState by remember(m.id) { mutableStateOf("offer") }
    // A research face is a report: it doesn't get tidied or folded, it gets updated.
    val research = spec.blocks.firstOrNull()?.type == "research"
    val tidy = remember(m.id) { if (research) null else Refine.proposal(spec, use, now) }
    // In a report, a citation like [2] opens the second source.
    val cites = remember(m.spec) { if (research) Research.sourceUrls(m.specJson) else emptyList() }
    val onUse: (String) -> Unit = { key -> Store.made.get(m.id)?.let { FaceOps.touched(it, key) } }
    // On a wide tablet the face spreads into two columns; on a phone it's one tidy stack.
    val twoCol = com.jondude.lifeos.ui.wide()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = if (twoCol) 24.dp else 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // What it was made for, and whether it's kept on Core.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Body(if (spec.need.isNotBlank()) "“${spec.need}”" else "", Holo.text2, 15, Modifier.weight(1f))
            Spacer(Modifier.width(10.dp))
            Pill(if (spec.pinned) "Pinned to Core" else "Pin to Core", if (spec.pinned) Holo.cyan else Holo.text2,
                Modifier.pressable { FaceOps.pin(m, !spec.pinned) }, dot = spec.pinned)
        }
        if (tidy != null && tidyState != "gone") TidyCard(m, tidy, tidyState) { tidyState = it }
        val blockView: @Composable (Int) -> Unit = { i ->
            val b = spec.blocks[i]
            FaceBlockView(m, i, b, onAsk, faded = !research && tidyState == "offer" && Refine.faded(b, use, now), cites = cites,
                lead = research && i == 1) { onUse(b.key) }
        }
        // A report reads top to bottom: the job and the summary across the top, the sources across the bottom,
        // and what's between can spread into columns on a tablet.
        val all = spec.blocks.indices.toList()
        val lead = if (!research) emptyList() else all.take(if (spec.blocks.getOrNull(1)?.let { it.type == "text" && it.title.isBlank() } == true) 2 else 1)
        val tail = if (!research) emptyList() else all.filter { it !in lead && spec.blocks[it].type == "sources" }
        val middle = all.filter { it !in lead && it !in tail }
        lead.forEach { i -> blockView(i) }
        if (twoCol && middle.size > 1) {
            val (a, b) = split(middle.map { spec.blocks[it] }).let { (x, y) -> x.map { middle[it] } to y.map { middle[it] } }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { a.forEach { i -> blockView(i) } }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { b.forEach { i -> blockView(i) } }
            }
        } else middle.forEach { i -> blockView(i) }
        tail.forEach { i -> blockView(i) }
        // A finished report ends with the way to take it further.
        if (research && Research.jobOf(m.specJson)?.optString("state") == "done") ResearchFollowUp(m)
        Spacer(Modifier.height(28.dp))
    }
}

/** The face offering to fit how it's used. Nothing changes until Jon says so, and the change can be undone. */
@Composable
private fun TidyCard(m: Made, t: com.jondude.lifeos.make.Tidy, state: String, set: (String) -> Unit) {
    Panel(accent = Holo.cyan) {
        if (state == "done") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Body("Tidied to fit how you use it.", Holo.text, 15, Modifier.weight(1f))
                HoloButton("Undo", color = Holo.muted) { Workshop.undo(m.id); set("gone") }
            }
        } else {
            Body("This face has drifted from how you use it.", Holo.text, 16, weight = FontWeight.Medium)
            Body("I can tidy it: ${t.sentence.replaceFirstChar { it.lowercase() }}", Holo.text2, 14)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HoloButton("Tidy it", filled = true) { Store.made.get(m.id)?.let { FaceOps.tidy(it, t) }; set("done") }
                HoloButton("Keep it as it is", color = Holo.muted) { FaceOps.keepAsIs(m); set("gone") }
            }
        }
    }
}

/** Counts a tap anywhere in a block as using it, without taking the tap away from what's under the finger. */
private fun Modifier.onTap(f: () -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val up = waitForUpOrCancellation(PointerEventPass.Initial)
        if (up != null && (up.position - down.position).getDistance() < viewConfiguration.touchSlop) f()
    }
}

/** Splits blocks into two columns of about equal height, keeping their order within each column. */
private fun split(blocks: List<FaceBlock>): Pair<List<Int>, List<Int>> {
    fun weight(b: FaceBlock) = when (b.type) {
        "text" -> 1 + b.args.optString("text").length / 160
        "checklist", "numbers", "actions" -> 1 + (b.args.optJSONArray("items")?.length() ?: 0) / 2
        "scratch" -> 3; "compass" -> 4; "custom" -> 1 + b.args.optInt("height", 220) / 100; "collection" -> 4
        "sources" -> 1 + (b.args.optJSONArray("items")?.length() ?: 0) / 2; else -> 3
    }
    val a = mutableListOf<Int>(); val b = mutableListOf<Int>()
    var wa = 0; var wb = 0
    blocks.forEachIndexed { i, blk -> if (wa <= wb) { a += i; wa += weight(blk) } else { b += i; wb += weight(blk) } }
    return a to b
}

@Composable
private fun FaceBlockView(m: Made, i: Int, b: FaceBlock, onAsk: (String) -> Unit, faded: Boolean = false,
                          cites: List<String> = emptyList(), lead: Boolean = false, onUse: () -> Unit = {}) {
    val title = b.title.ifBlank { if (b.live) Face.liveName(b.type) else "" }
    // A block Jon keeps passing over folds to one quiet line; a tap opens it again.
    var open by remember(m.id, b.key) { mutableStateOf(!faded) }
    if (!open) {
        Row(Modifier.fillMaxWidth().pressable { open = true; onUse() }.background(Holo.fill, Holo.capsule).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Body(Refine.name(b), Holo.text3, 14, Modifier.weight(1f))
            Body("Unused lately ›", Holo.text3, 12)
        }
        return
    }
    val accent = when (b.type) { "actions" -> Holo.cyan; "numbers" -> Holo.green; "checklist" -> Holo.amber; else -> Holo.hairline }
    if (b.type == "research") { ResearchBlock(m, b); return }
    if (b.type == "text" && b.title.isBlank()) {
        Box(Modifier.padding(horizontal = 4.dp)) { DocInline(b.args.optString("text"), cites, if (lead) 19 else 16) }
        return
    }
    Panel(title.ifBlank { null }, modifier = Modifier.onTap(onUse), accent = if (b.type == "checklist" || b.type == "numbers") Holo.hairline else accent) {
        when (b.type) {
            "text" -> DocInline(b.args.optString("text"), cites)
            "checklist" -> ChecklistBlock(m, i, b)
            "numbers" -> NumbersBlock(m, i, b)
            "scratch" -> ScratchBlock(m, i, b)
            "actions" -> ActionsBlock(m, b, onAsk)
            "top3" -> Top3Block()
            "habits" -> HabitsBlock()
            "goals" -> GoalsBlock(b.args.optString("area"))
            "people" -> PeopleBlock(b)
            "roles" -> RolesBlock(b.args.optString("status"))
            "calendar" -> CalendarBlock(b.args.optInt("days", 3).coerceIn(1, 31), b.args.optString("query"))
            "tasks" -> TasksBlock()
            "compass" -> CompassBlock()
            "ideas" -> IdeasBlock(b.args.optString("query"))
            "journal" -> JournalBlock(b.args.optInt("days", 7).coerceIn(1, 31))
            "step" -> StepBlock()
            "made" -> MadeBlock(m, b)
            "collection" -> CollectionBlockView(b, onUse)
            "custom" -> CustomBlockView(m, i, b)
            "sources" -> SourcesBlock(b)
            "image" -> ImageBlock(b)
            "chart" -> ReportChart(b)
        }
    }
}

@Composable
private fun DocInline(text: String, cites: List<String> = emptyList(), size: Int = 16) {
    if (text.isBlank()) return
    val clean = text.replace(Regex("^#+\\s*", RegexOption.MULTILINE), "").replace("**", "")
    val bullet = Regex("^\\s*[-*•]\\s+")
    if (clean.lines().none { bullet.containsMatchIn(it) }) { Cited(clean, cites, size); return }
    // A list reads as a list: a dot and a hanging indent for each point, plain lines as they are.
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        clean.lines().filter { it.isNotBlank() }.forEach { line ->
            if (bullet.containsMatchIn(line)) Row {
                Box(Modifier.padding(top = 9.dp).size(5.dp).background(Holo.cyan, CircleShape))
                Spacer(Modifier.width(12.dp))
                Cited(line.replaceFirst(bullet, ""), cites, size)
            } else Cited(line, cites, size)
        }
    }
}

// ── Held blocks ─────────────────────────────────────────────────────────────

@Composable
private fun ChecklistBlock(m: Made, bi: Int, b: FaceBlock) {
    val arr = b.args.optJSONArray("items")
    val n = arr?.length() ?: 0
    var adding by remember { mutableStateOf("") }
    if (n > 0) Body("${(0 until n).count { arr!!.optJSONObject(it)?.optBoolean("done") == true }} of $n done", Holo.text3, 13)
    for (ii in 0 until n) {
        val it = arr!!.optJSONObject(ii) ?: continue
        val done = it.optBoolean("done")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Check(done, Holo.amber) { FaceOps.save(m, Face.toggleItem(m.specJson, bi, ii)) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Body(it.optString("text"), if (done) Holo.text3 else Holo.text, 16)
                it.optString("due").takeIf { d -> d.isNotBlank() }?.let { d -> Body("by $d", Holo.text3, 13) }
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        HoloField(adding, { adding = it }, "Add a step", Modifier.weight(1f))
        if (adding.isNotBlank()) HoloButton("Add", color = Holo.amber) { FaceOps.save(m, Face.addItem(m.specJson, bi, adding)); adding = "" }
    }
}

@Composable
private fun NumbersBlock(m: Made, bi: Int, b: FaceBlock) {
    val arr = b.args.optJSONArray("items") ?: return
    val defs by Store.collections.items.collectAsState()
    val recs by Store.records.items.collectAsState()
    var editing by remember { mutableIntStateOf(-1) }
    var draft by remember { mutableStateOf("") }
    for (ii in 0 until arr.length()) {
        val it = arr.optJSONObject(ii) ?: continue
        val from = it.optString("from")
        // A figure from a collection is worked out from its records each time, and isn't typed over.
        val ref = Collections.ref(from)
        val def = ref?.let { r -> defs.firstOrNull { d -> d.name == r.first } }
        val v = if (ref != null) def?.let { d -> Collections.aggregate(d, recs, ref.second, it.optString("op", "sum"))?.let { n -> Collections.group(Math.round(n * 100) / 100.0) } }.orEmpty()
            else it.optString("value")
        val note = if (ref != null) {
            val n = def?.let { d -> recs.count { r -> r.coll == d.name } } ?: 0
            if (def == null) "From a collection that isn't set up yet" else "From $n record${if (n == 1) "" else "s"} in ${def.title}"
        } else it.optString("note")
        if (ii > 0) Hairline()
        if (editing == ii && ref == null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HoloField(draft, { draft = it }, it.optString("label"), Modifier.weight(1f))
                HoloButton("Save", color = Holo.green) { FaceOps.save(m, Face.setNumber(m.specJson, bi, ii, draft)); editing = -1 }
            }
        } else Row(Modifier.fillMaxWidth().pressable { if (ref == null) { editing = ii; draft = v } }, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Body(it.optString("label"), Holo.text2, 14)
                note.takeIf { n -> n.isNotBlank() }?.let { n -> Body(n, Holo.text3, 12) }
            }
            // Blank is shown as unknown, never as zero.
            if (v.isBlank()) Pill("unknown", Holo.text3)
            else Body(listOf(v, it.optString("unit")).filter { s -> s.isNotBlank() && s != "$" }.joinToString(" ").let { s ->
                if (it.optString("unit") == "$" && !v.startsWith("$")) "$$s" else s }, Holo.green, 20, weight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ScratchBlock(m: Made, bi: Int, b: FaceBlock) {
    var text by remember(m.id, bi) { mutableStateOf(b.args.optString("text")) }
    LaunchedEffect(text) {
        if (text != b.args.optString("text")) { delay(800); Store.made.get(m.id)?.let { FaceOps.save(it, Face.setScratch(it.specJson, bi, text)) } }
    }
    HoloField(text, { text = it }, b.args.optString("hint").ifBlank { "Jot it down" }, singleLine = false, minLines = 3)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActionsBlock(m: Made, b: FaceBlock, onAsk: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf("") }
    val arr = b.args.optJSONArray("items") ?: return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (ii in 0 until arr.length()) {
            val it = arr.optJSONObject(ii) ?: continue
            HoloButton(it.optString("label"), color = if (ii == 0) Holo.cyan else Holo.muted) {
                val d = it.optJSONObject("do")
                if (d != null) scope.launch {
                    val args = JSONObject(d.toString()).apply { remove("type") }
                    val rec = Actions.handle(ctx, Proposed(d.optString("type"), args))
                    result = when (rec.state) {
                        "done" -> rec.label
                        "pending" -> "${rec.label}: waiting for your OK on Core"
                        "refused" -> "Atlas isn't allowed to do that"
                        else -> rec.label
                    }
                } else onAsk("From the \"${m.title}\" face: ${it.optString("ask")}")
            }
        }
    }
    if (result.isNotBlank()) Body(result, Holo.text2, 13)
}

// ── Live blocks ─────────────────────────────────────────────────────────────

@Composable
private fun Top3Block() {
    val all by Store.big3.items.collectAsState()
    val today = Store.today()
    val b = all.firstOrNull { it.day == today }
    if (b == null || b.items.isEmpty()) { Row(verticalAlignment = Alignment.CenterVertically) {
        Body("No top three yet.", Holo.text2, 15, Modifier.weight(1f)); HoloButton("Set them") { LifeOps.openView.value = "today" } }; return }
    b.items.forEachIndexed { i, t ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Check(b.isDone(i)) { LifeOps.toggleTop3(i) }
            Spacer(Modifier.width(12.dp))
            Body(t, if (b.isDone(i)) Holo.text3 else Holo.text, 16)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HabitsBlock() {
    val habits by Store.habits.items.collectAsState()
    val today = Store.today()
    val active = habits.filter { !it.archived }
    if (active.isEmpty()) { Body("No habits yet. Add one on the Life screen.", Holo.text2, 15); return }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        active.forEach { h ->
            val on = today in h.days
            val c = areaColor(h.area)
            val streak = LifeLogic.streak(h)
            Box(Modifier.pressable { LifeOps.toggleHabit(h) }.background(if (on) c.copy(alpha = 0.18f) else Holo.fill, Holo.capsule)
                .padding(horizontal = 11.dp, vertical = 6.dp)) {
                Body((if (on) "✓ " else "") + h.name + if (streak >= 2) " · $streak" else "", if (on) c else Holo.text2, 13)
            }
        }
    }
}

@Composable
private fun GoalsBlock(area: String) {
    val goals by Store.goals.items.collectAsState()
    val list = goals.filter { it.status == "active" && (area.isBlank() || it.area.equals(area, true)) }
    if (list.isEmpty()) { Body(if (area.isBlank()) "No active goals yet." else "No active $area goals yet.", Holo.text2, 15); return }
    list.take(6).forEachIndexed { i, g ->
        if (i > 0) Hairline()
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Body(g.title, Holo.text, 16, Modifier.weight(1f), FontWeight.Medium)
                Body("${(g.progress * 100).toInt()}%", areaColor(g.area), 14)
            }
            g.next?.let { Body("Next: ${it.text}", Holo.text2, 14) }
        }
    }
}

@Composable
private fun PeopleBlock(b: FaceBlock) {
    val people by Store.people.items.collectAsState()
    val today = Store.today()
    val now = System.currentTimeMillis()
    val names = b.args.optJSONArray("names")?.let { a -> (0 until a.length()).map { a.optString(it).lowercase() } } ?: emptyList()
    var list = PeopleLogic.ordered(people, today)
    if (names.isNotEmpty()) list = list.filter { p -> names.any { p.name.lowercase().contains(it) } }
    else if (b.args.optString("filter") == "due") list = PeopleLogic.due(people, today)
    if (list.isEmpty()) { Body(if (b.args.optString("filter") == "due") "Nobody due for a follow-up." else "No people saved yet.", Holo.text2, 15); return }
    list.take(6).forEachIndexed { i, p ->
        if (i > 0) Hairline()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Body(p.name, Holo.text, 16, weight = FontWeight.Medium)
                Body(listOf(p.role, PeopleLogic.lastLabel(p, now)).filter { it.isNotBlank() }.joinToString(" · "), Holo.text2, 13)
            }
            if (p.next.isNotBlank() && p.next <= today) Pill("Follow up", Holo.amber)
        }
    }
}

@Composable
private fun RolesBlock(status: String) {
    val roles by Store.roles.items.collectAsState()
    val list = roles.filter { if (status.isBlank()) it.status != "passed" else it.status.equals(status, true) }
    if (list.isEmpty()) { Body("No roles tracked${if (status.isNotBlank()) " at $status" else ""}.", Holo.text2, 15); return }
    list.take(6).forEachIndexed { i, r ->
        if (i > 0) Hairline()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Body(r.title + if (r.company.isNotBlank()) " · ${r.company}" else "", Holo.text, 16, Modifier.weight(1f))
            Pill(r.status.replaceFirstChar { it.uppercase() }, if (r.status == "interviewing" || r.status == "offer") Holo.amber else Holo.cyan)
        }
    }
}

@Composable
private fun CalendarBlock(days: Int, query: String) {
    val ctx = LocalContext.current
    val now = remember { System.currentTimeMillis() }
    val events = remember(days, query) {
        CalendarRepo.events(ctx, now - 60 * 60_000L, now + days * 24 * 60 * 60_000L)
            .filter { query.isBlank() || it.title.contains(query, true) }
    }
    if (events.isEmpty()) { Body(if (days == 1) "Nothing on the calendar today." else "Nothing in the next $days days.", Holo.text2, 15); return }
    val dayFmt = SimpleDateFormat("EEE MMM d", Locale.US)
    val timeFmt = SimpleDateFormat("h:mm a", Locale.US)
    events.take(10).forEach { e ->
        Row {
            Body(if (e.allDay) dayFmt.format(Date(e.start)) else (if (days > 1) dayFmt.format(Date(e.start)) + " " else "") + timeFmt.format(Date(e.start)),
                Holo.cyan, 14, Modifier.width(if (days > 1) 140.dp else 76.dp))
            Body(e.title, Holo.text, 15, Modifier.weight(1f))
        }
    }
}

@Composable
private fun TasksBlock() {
    val tasks by Tasks.items.collectAsState()
    val open = tasks.filter { !it.done }
    if (open.isEmpty()) { Body("No open tasks.", Holo.text2, 15); return }
    open.take(8).forEach { t ->
        Row {
            Body("•", Holo.green, 16, Modifier.width(16.dp))
            Body(t.title + if (t.due.isNotBlank()) " (due ${t.due})" else "", Holo.text, 15)
        }
    }
}

@Composable
private fun CompassBlock() {
    val compass by Store.compass.collectAsState()
    val energy by Store.energy.items.collectAsState()
    if (compass.isBlank() && energy.isEmpty()) { Body("No compass yet. Tell Atlas what gives you energy and what drains you.", Holo.text2, 15); return }
    if (compass.isNotBlank()) Body(compass.take(700) + if (compass.length > 700) "…" else "", Holo.text, 15)
    energy.sortedByDescending { it.created }.take(4).forEach { e ->
        Body((if (e.kind == "drain") "▼ " else "▲ ") + e.text, if (e.kind == "drain") Holo.red else Holo.green, 14)
    }
}

@Composable
private fun IdeasBlock(query: String) {
    val ideas by Store.ideas.items.collectAsState()
    val list = ideas.filter { it.status == "open" && (query.isBlank() || it.text.contains(query, true)) }.sortedByDescending { it.created }
    if (list.isEmpty()) { Body("No open ideas${if (query.isNotBlank()) " about $query" else ""}.", Holo.text2, 15); return }
    list.take(6).forEach { Body("• " + it.text, Holo.text, 15) }
}

@Composable
private fun JournalBlock(days: Int) {
    val journal by Store.journal.items.collectAsState()
    val recent = journal.sortedByDescending { it.day }.take(days).filter { it.text.isNotBlank() || it.mood > 0 || it.wins.isNotEmpty() }
    if (recent.isEmpty()) { Body("Nothing in the journal yet.", Holo.text2, 15); return }
    recent.forEach { j ->
        Column {
            Body(j.day + if (j.mood > 0) " · mood ${j.mood}/5" else "", Holo.cyan, 13)
            if (j.text.isNotBlank()) Body(j.text.take(240), Holo.text, 15)
            j.wins.forEach { Body("★ $it", Holo.yellow, 14) }
        }
    }
}

@Composable
private fun StepBlock() {
    val steps by Store.steps.items.collectAsState()
    val s = steps.lastOrNull { it.week == Logic.weekId(System.currentTimeMillis()) }
    Body(s?.let { it.text + if (it.done) " (done)" else "" } ?: "No step this week yet. Ask Atlas for one small step.", if (s == null) Holo.text2 else Holo.text, 16)
}

@Composable
private fun MadeBlock(self: Made, b: FaceBlock) {
    val made by Store.made.items.collectAsState()
    val titles = b.args.optJSONArray("titles")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList()
    val list = if (titles.isEmpty()) made.filter { it.id != self.id }.sortedByDescending { it.updated }.take(4)
        else titles.mapNotNull { t -> Workshop.find(t) }.filter { it.id != self.id }.distinctBy { it.id }
    if (list.isEmpty()) { Body("Nothing linked yet.", Holo.text2, 15); return }
    list.forEachIndexed { i, m ->
        if (i > 0) Hairline()
        MadeRow(m) { Workshop.showing.value = m.id }
    }
}

/** A face's row in a list: its name, what it's for, and the pin. */
@Composable
fun FaceChip(m: Made, onOpen: () -> Unit) {
    Row(Modifier.pressable { onOpen() }.background(Holo.glass, com.jondude.lifeos.ui.Holo.card)
        .padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(30.dp).background(Holo.cyan.copy(alpha = 0.14f), CircleShape), contentAlignment = Alignment.Center) {
            KindGlyph(m.kind, Holo.cyan, 16.dp)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Body(m.title, Holo.text, 15, weight = FontWeight.Medium)
            Body(m.specJson.optString("need").ifBlank { m.summary }.take(60), Holo.text3, 12)
        }
        if (Face.pinned(m.specJson)) Body("●", Holo.cyan.copy(alpha = 0.7f), 10)
    }
}

internal val faceAccent: Color get() = Holo.cyan
