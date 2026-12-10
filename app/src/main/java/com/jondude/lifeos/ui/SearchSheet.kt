package com.jondude.lifeos.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondude.lifeos.brain.Memory
import com.jondude.lifeos.brain.Nexus
import com.jondude.lifeos.core.Finder
import com.jondude.lifeos.core.Hit
import com.jondude.lifeos.hub.CalendarRepo
import com.jondude.lifeos.hub.Tasks
import com.jondude.lifeos.make.Workshop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The round magnifier button in the Core header. */
@Composable
fun SearchButton(onClick: () -> Unit) {
    Box(Modifier.size(42.dp).pressable(scaleTo = 0.9f, onClick = onClick).background(Holo.glass, CircleShape)
        .border(1.dp, Holo.stroke, CircleShape), contentAlignment = Alignment.Center) { SearchGlyph(Holo.text, 18.dp) }
}

@Composable
fun SearchGlyph(color: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val r = w * 0.34f
        drawCircle(color, r, Offset(w * 0.42f, w * 0.42f), style = Stroke(w * 0.11f))
        drawLine(color, Offset(w * 0.67f, w * 0.67f), Offset(w * 0.92f, w * 0.92f), w * 0.11f, cap = StrokeCap.Round)
    }
}

private val kindColors = mapOf(
    "Made" to Holo.cyan, "Note" to Holo.yellow, "Idea" to Holo.purple, "Remembered" to Holo.green, "Event" to Holo.amber,
    "Role" to Holo.amber, "Task" to Holo.green, "Vault" to Holo.purple,
)

/**
 * Find anything: one box that searches the conversation, notes, ideas, what Atlas remembers and made, roles,
 * steps, tasks and the calendar on the phone, with the vault on Nexus one tap away, and Atlas a tap beyond that.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchSheet(ctl: AtlasControl, onClose: () -> Unit, onAsk: (String) -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF0E1215),
        scrimColor = Color.Black.copy(alpha = 0.55f),
    ) { SearchPanel(onClose, onAsk) }
}

@Composable
fun SearchPanel(onClose: () -> Unit, onAsk: (String) -> Unit, initial: String = "") {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val h = rememberHaptics()
    var q by remember { mutableStateOf(initial) }
    var hits by remember { mutableStateOf<List<Hit>>(emptyList()) }
    var vault by remember { mutableStateOf<List<String>?>(null) }
    var vaultBusy by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<Hit?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(250); runCatching { focus.requestFocus() } }
    LaunchedEffect(q) {
        vault = null
        delay(120)
        hits = withContext(Dispatchers.Default) {
            if (Finder.words(q).isEmpty()) emptyList() else {
                val now = System.currentTimeMillis()
                val day = 24 * 60 * 60_000L
                val extra = mutableListOf<Hit>()
                runCatching { CalendarRepo.events(ctx, now - 60 * day, now + 120 * day) }.getOrDefault(emptyList()).forEach {
                    extra += Hit("Event", it.title, it.title + " " + it.location + " " + it.calendar, it.start)
                }
                Tasks.items.value.forEach { extra += Hit("Task", it.title, it.title + " " + it.due, 0L) }
                Memory.notes.value.takeIf { it.isNotBlank() }?.let {
                    extra += Hit("Remembered", "Atlas's notes on past conversations", it, System.currentTimeMillis())
                }
                Finder.rank(q, Finder.everything(extra))
            }
        }
    }
    Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f)) {
        Row(Modifier.padding(horizontal = 16.dp).fillMaxWidth().background(Holo.bar, RoundedCornerShape(24.dp))
            .border(1.dp, Holo.stroke, RoundedCornerShape(24.dp)).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            SearchGlyph(Holo.text2, 16.dp)
            Spacer(Modifier.width(10.dp))
            BasicTextField(q, { q = it }, Modifier.weight(1f).focusRequester(focus),
                textStyle = TextStyle(fontFamily = Holo.sans, fontSize = 17.sp, color = Holo.text), singleLine = true,
                cursorBrush = SolidColor(Holo.cyan),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { if (q.isNotBlank()) { h.tap(); onAsk("Find everything you can about: $q") } }),
                decorationBox = { inner -> Box { if (q.isEmpty()) Text("Search everything", color = Holo.text3, fontFamily = Holo.sans, fontSize = 17.sp); inner() } })
            if (q.isNotEmpty()) Text("Clear", color = Holo.cyan, fontFamily = Holo.sans, fontSize = 14.sp,
                modifier = Modifier.pressable { q = "" }.padding(start = 8.dp))
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (q.isBlank()) {
                item { Body("Search your conversations with Atlas, notes, ideas, what Atlas remembers and made, roles, tasks and calendar.",
                    Holo.text2, 15) }
                return@LazyColumn
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HoloButton("Ask Atlas", color = Holo.cyan) { h.tap(); onAsk("Find everything you can about: $q") }
                    HoloButton(if (vaultBusy) "Searching vault…" else "Search the vault", color = Holo.purple) {
                        if (!vaultBusy) { vaultBusy = true; scope.launch { vault = Nexus.search(q, 8); vaultBusy = false } }
                    }
                }
            }
            vault?.let { v ->
                item { Label(if (v.isEmpty()) "Nothing in the vault, or Nexus is out of reach" else "In the vault", Holo.purple,
                    Modifier.padding(top = 6.dp)) }
                items(v) { line -> ResultRow(Hit("Vault", line.lineSequence().first().take(80), line, 0L), q, open?.body == line) {
                    open = if (open?.body == line) null else Hit("Vault", "", line, 0L) } }
            }
            item { Label(when (hits.size) { 0 -> "Nothing on the phone matches"; 1 -> "1 match on the phone"; else -> "${hits.size} matches on the phone" },
                modifier = Modifier.padding(top = 6.dp)) }
            items(hits, key = { it.kind + it.ts + it.title + it.open }) { hit ->
                ResultRow(hit, q, open == hit) {
                    h.tap()
                    if (hit.open != null) { Workshop.showing.value = hit.open; onClose() } else open = if (open == hit) null else hit
                }
            }
        }
    }
}

@Composable
private fun ResultRow(hit: Hit, q: String, expanded: Boolean, onClick: () -> Unit) {
    val c = kindColors[hit.kind] ?: Holo.text2
    Column(Modifier.fillMaxWidth().pressable(scaleTo = 0.98f, onClick = onClick).animateContentSize()
        .background(Holo.glass, Holo.tile).border(1.dp, Holo.stroke, Holo.tile).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).background(c, CircleShape))
            Spacer(Modifier.width(6.dp))
            Text(hit.kind.uppercase(), color = c, fontFamily = Holo.sans, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, letterSpacing = 0.6.sp,
                modifier = Modifier.weight(1f))
            if (hit.ts > 0) Text(SimpleDateFormat("MMM d", Locale.US).format(Date(hit.ts)), color = Holo.text3, fontFamily = Holo.sans, fontSize = 11.sp)
        }
        Spacer(Modifier.height(4.dp))
        if (hit.kind != "You said" && hit.kind != "Atlas said" && hit.kind != "Vault")
            Text(hit.title, color = Holo.text, fontFamily = Holo.sans, fontWeight = FontWeight.Medium, fontSize = 15.sp, maxLines = 2,
                overflow = TextOverflow.Ellipsis)
        val body = if (expanded) hit.body.take(4000) else Finder.snippet(q, hit.body)
        if (body.isNotBlank() && (expanded || body != hit.title)) Text(com.jondude.lifeos.ui.made.inline(body, Holo.text2), fontFamily = Holo.sans,
            fontSize = 13.5.sp, lineHeight = 19.sp, maxLines = if (expanded) 200 else 3, overflow = TextOverflow.Ellipsis)
        if (hit.open != null) Text("Open  ›", color = Holo.cyan, fontFamily = Holo.sans, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
    }
}
