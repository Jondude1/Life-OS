package com.jondude.lifeos.ui

import androidx.compose.foundation.background
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.jondude.lifeos.brain.Brain
import com.jondude.lifeos.brain.VaultSync
import com.jondude.lifeos.core.Idea
import com.jondude.lifeos.core.Logic
import com.jondude.lifeos.core.Note
import com.jondude.lifeos.core.Store
import com.jondude.lifeos.hub.CalendarRepo
import com.jondude.lifeos.hub.Event
import com.jondude.lifeos.hub.Tasks
import com.jondude.lifeos.work.Proactive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun HubScreen(ctl: AtlasControl, tick: Int, askCalendar: () -> Unit) {
    var sub by remember { mutableIntStateOf(0) }
    val asked by Nav.hubView.collectAsState()
    androidx.compose.runtime.LaunchedEffect(asked) {
        when (asked) { "today" -> sub = 0; "ideas" -> sub = 1; "notes" -> sub = 2; "made" -> sub = 3 }
        if (asked != null) Nav.hubView.value = null
    }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            ScreenHeader("Daily hub", "Hub")
            Spacer(Modifier.height(8.dp))
            Segmented(listOf("Today", "Ideas", "Notes", "Made"), sub, Modifier.fillMaxWidth()) { sub = it }
        }
        androidx.compose.animation.Crossfade(sub, label = "hub") { tab ->
            when (tab) {
                0 -> TodayTab(tick, askCalendar)
                1 -> IdeasTab(ctl)
                2 -> NotesTab(ctl)
                else -> com.jondude.lifeos.ui.made.MadeLibrary()
            }
        }
    }
}

private fun dayStart(offsetDays: Int): Long = Calendar.getInstance().apply {
    add(Calendar.DAY_OF_YEAR, offsetDays)
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

@Composable
private fun EventRow(e: Event) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.layout.Box(Modifier.width(3.dp).height(34.dp)
            .background(Holo.cyan, androidx.compose.foundation.shape.RoundedCornerShape(2.dp)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Body(e.title, size = 16, weight = androidx.compose.ui.text.font.FontWeight.Medium)
            Body((if (e.allDay) "All day" else SimpleDateFormat("h:mm a", Locale.US).format(Date(e.start))) +
                if (e.location.isNotBlank()) " · ${e.location}" else "", Holo.text2, 13)
        }
    }
}

@Composable
private fun TodayTab(tick: Int, askCalendar: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val tasks by Tasks.items.collectAsState()
    val taskStatus by Tasks.status.collectAsState()
    val ideas by Store.ideas.items.collectAsState()
    var refresh by remember { mutableIntStateOf(0) }
    var newTask by remember { mutableStateOf("") }
    var newEvent by remember { mutableStateOf("") }
    var eventMsg by remember { mutableStateOf("") }
    val hasCal = CalendarRepo.hasPermission(ctx)
    val events = remember(tick, refresh, hasCal) { CalendarRepo.events(ctx, dayStart(0), dayStart(2)) }
    val brief = remember(tick, refresh, hasCal) { Proactive.brief(ctx) }
    LaunchedEffect(tick, refresh) { Tasks.refresh(ctx) }
    val now = System.currentTimeMillis()
    val resurfaced = remember(ideas.size, tick) { Logic.pickResurface(ideas, now) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Panel("Brief") { Body(brief, size = 16) }

        Panel("Calendar · today and tomorrow") {
            if (!hasCal) {
                Body("Allow calendar access so I can read and add to your Google Calendar.", Holo.muted, 15)
                HoloButton("Allow calendar") { askCalendar() }
            } else {
                val tomorrow = dayStart(1)
                val today = events.filter { it.start < tomorrow }
                val next = events.filter { it.start >= tomorrow }
                Label("Today", Holo.text3)
                if (today.isEmpty()) Body("Nothing.", Holo.muted, 15)
                today.forEach { EventRow(it) }
                Label("Tomorrow", Holo.text3)
                if (next.isEmpty()) Body("Nothing.", Holo.muted, 15)
                next.forEach { EventRow(it) }
                Spacer(Modifier.height(4.dp))
                HoloField(newEvent, { newEvent = it }, "Add an event or reminder")
                HoloButton("Pick a time", enabled = newEvent.isNotBlank()) {
                    val c = Calendar.getInstance()
                    DatePickerDialog(ctx, { _, y, m, d ->
                        TimePickerDialog(ctx, { _, h, min ->
                            val start = Calendar.getInstance().apply { set(y, m, d, h, min, 0) }.timeInMillis
                            val id = CalendarRepo.addEvent(ctx, newEvent.trim(), start, 30)
                            eventMsg = if (id != null) "Added to your calendar." else "I couldn't find a calendar to write to."
                            if (id != null) newEvent = ""
                            refresh++
                        }, (c.get(Calendar.HOUR_OF_DAY) + 1) % 24, 0, false).show()
                    }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
                }
                if (eventMsg.isNotBlank()) Body(eventMsg, Holo.cyanDim, 14)
            }
        }

        Panel("Tasks") {
            if (tasks.isEmpty()) Body("Nothing open.", Holo.muted, 15)
            tasks.forEach { t ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    CheckCircle(t.done) { scope.launch { Tasks.complete(ctx, t) } }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Body(t.title, size = 16)
                        if (t.due.isNotBlank()) Body("Due ${t.due}", Holo.text2, 13)
                    }
                    if (!t.google) Pill("On phone", Holo.text2)
                }
            }
            HoloField(newTask, { newTask = it }, "New task")
            HoloButton("Add task", filled = true, enabled = newTask.isNotBlank()) {
                val t = newTask.trim(); newTask = ""
                scope.launch { Tasks.add(ctx, t) }
            }
            if (taskStatus.isNotBlank()) Label(taskStatus, Holo.muted)
        }

        if (resurfaced != null) {
            Panel("From your ideas inbox", accent = Holo.cyanDim) {
                Body(resurfaced.text, size = 17)
                Label("captured ${Logic.dayId(resurfaced.created)}", Holo.muted)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HoloButton("Keep", color = Holo.green) { Store.ideas.upsert(resurfaced.copy(status = "kept", lastSurfaced = now)); VaultSync.ideas() }
                    HoloButton("Later") { Store.ideas.upsert(resurfaced.copy(lastSurfaced = now)) }
                    HoloButton("Drop", color = Holo.muted) { Store.ideas.upsert(resurfaced.copy(status = "dropped", lastSurfaced = now)); VaultSync.ideas() }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun IdeasTab(ctl: AtlasControl) {
    val ideas by Store.ideas.items.collectAsState()
    val listening by ctl.listener.listening.collectAsState()
    var text by remember { mutableStateOf("") }
    var showKept by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Panel("Capture") {
            HoloField(text, { text = it }, "An idea, any size", singleLine = false)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HoloButton("Save", filled = true, enabled = text.isNotBlank()) { Store.ideas.add(Idea(text = text.trim())); text = ""; VaultSync.ideas() }
                HoloButton(if (listening) "Listening…" else "Dictate", color = Holo.cyanDim) {
                    ctl.listener.listen { heard -> if (!heard.isNullOrBlank()) text = (text + " " + heard).trim() }
                }
            }
            Body("I'll bring older ideas back on the Today screen when they've had time to settle.", Holo.muted, 14)
        }
        val open = ideas.filter { it.status == "open" }.sortedByDescending { it.created }
        Panel("Inbox · ${open.size}") {
            if (open.isEmpty()) Body("Empty.", Holo.muted, 15)
            open.forEach { i ->
                Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    Body(i.text, size = 16)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Label(Logic.dayId(i.created), Holo.muted)
                        Spacer(Modifier.weight(1f))
                        Pill("Keep", Holo.green, Modifier.pressable { Store.ideas.upsert(i.copy(status = "kept")); VaultSync.ideas() })
                        Pill("Drop", Holo.text2, Modifier.pressable { Store.ideas.upsert(i.copy(status = "dropped")); VaultSync.ideas() })
                    }
                }
            }
        }
        val kept = ideas.filter { it.status == "kept" }.sortedByDescending { it.created }
        if (kept.isNotEmpty()) {
            HoloButton(if (showKept) "Hide kept" else "Kept ideas · ${kept.size}", color = Holo.muted) { showKept = !showKept }
            if (showKept) Panel("Kept") { kept.forEach { Body("· ${it.text}", size = 15) } }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun NotesTab(ctl: AtlasControl) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val notes by Store.notes.items.collectAsState()
    val thinking by Brain.thinking.collectAsState()
    val listening by ctl.listener.listening.collectAsState()
    var editing by remember { mutableStateOf<Note?>(null) }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val cur = editing
        if (cur == null) {
            HoloButton("New note", filled = true) { editing = Note(title = "", body = ""); title = ""; body = ""; msg = "" }
            if (notes.isEmpty()) Body("No notes yet. Dictate one after a meeting and I'll summarize it.", Holo.muted, 15)
            notes.sortedByDescending { it.updated }.forEach { n ->
                Panel(modifier = Modifier.pressable(scaleTo = 0.98f) { editing = n; title = n.title; body = n.body; msg = "" }) {
                    Body(n.title.ifBlank { "Untitled" }, size = 18, weight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                    Label(Logic.dayId(n.updated), Holo.muted)
                    Body(n.summary.ifBlank { n.body.take(140) }, Holo.muted, 14)
                }
            }
        } else {
            Panel("Note") {
                HoloField(title, { title = it }, "Title")
                HoloField(body, { body = it }, "Write or dictate", singleLine = false, minLines = 8)
                if (cur.summary.isNotBlank()) { Label("Summary"); Body(cur.summary, Holo.cyanDim, 15) }
                if (msg.isNotBlank()) Body(msg, Holo.amber, 14)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HoloButton("Save") {
                        val n = cur.copy(title = title.trim().ifBlank { "Note ${Logic.dayId(System.currentTimeMillis())}" }, body = body,
                            updated = System.currentTimeMillis())
                        Store.notes.upsert(n); VaultSync.note(n); editing = null
                    }
                    HoloButton(if (listening) "Listening…" else "Dictate", color = Holo.cyanDim) {
                        ctl.listener.listen { heard -> if (!heard.isNullOrBlank()) body = (body + if (body.isBlank()) "" else " ").plus(heard) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HoloButton(if (thinking) "Thinking…" else "Summarize", enabled = !thinking && body.isNotBlank()) {
                        scope.launch {
                            try {
                                val s = Brain.complete(ctx, "Summarize this note in 2 to 4 short sentences, then list any action items " +
                                    "as '- ' lines. No preamble.\n\nTitle: $title\n\n$body")
                                val n = cur.copy(title = title.trim().ifBlank { "Note ${Logic.dayId(System.currentTimeMillis())}" },
                                    body = body, summary = s, updated = System.currentTimeMillis())
                                Store.notes.upsert(n); VaultSync.note(n); editing = n; msg = ""
                            } catch (e: Exception) { msg = "I couldn't reach my brain: ${e.message?.take(80)}" }
                        }
                    }
                    HoloButton("Delete", color = Holo.red) { Store.notes.remove(cur.id); editing = null }
                    HoloButton("Back", color = Holo.muted) { editing = null }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}
