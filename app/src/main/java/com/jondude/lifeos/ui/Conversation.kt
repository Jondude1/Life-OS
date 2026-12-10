package com.jondude.lifeos.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondude.lifeos.brain.Brain
import com.jondude.lifeos.core.Msg
import com.jondude.lifeos.core.Store
import com.jondude.lifeos.make.Workshop
import com.jondude.lifeos.ui.made.KindGlyph
import com.jondude.lifeos.ui.made.inline
import com.jondude.lifeos.ui.made.kindColor
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** A day heading goes before the first message of each day. */
private fun dayLabel(ts: Long): String {
    val c = Calendar.getInstance().apply { timeInMillis = ts }
    val today = Calendar.getInstance()
    val y = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    fun same(a: Calendar, b: Calendar) = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    return when {
        same(c, today) -> "Today"
        same(c, y) -> "Yesterday"
        else -> SimpleDateFormat("EEEE, MMM d", Locale.US).format(Date(ts))
    }
}

/**
 * The whole conversation, full height, with the command bar still under it. Atlas's replies render their
 * light formatting, stream in as they're written, show what they made, and can be copied or retried.
 */
@Composable
fun ConversationView(onBack: () -> Unit, onRetry: (String) -> Unit, onActivity: (() -> Unit)? = null) {
    val chat by Store.chat.items.collectAsState()
    val thinking by Brain.thinking.collectAsState()
    val live by Brain.live.collectAsState()
    val step by Brain.step.collectAsState()
    val route by Brain.route.collectAsState()
    val list = rememberLazyListState()
    val shown = chat.takeLast(200)
    LaunchedEffect(shown.size, thinking, live.length / 80) {
        val extra = if (thinking) 1 else 0
        if (shown.isNotEmpty()) list.animateScrollToItem(shown.size - 1 + extra)
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 16.dp, top = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).pressable(scaleTo = 0.9f) { onBack() }.background(Holo.glass, CircleShape)
                .border(1.dp, Holo.stroke, CircleShape), contentAlignment = Alignment.Center) {
                Text("‹", color = Holo.text, fontSize = 24.sp, fontFamily = Holo.sans)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Atlas", color = Holo.text, fontFamily = Holo.sans, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Text(when {
                    thinking && step.isNotBlank() -> "$step…"
                    thinking -> "Thinking…"
                    route.isNotBlank() && route != "offline" -> "via $route"
                    else -> "Long-press a message to copy it"
                }, color = if (thinking) Holo.cyan else Holo.text3, fontFamily = Holo.sans, fontSize = 12.sp, maxLines = 1)
            }
            // What Atlas did, step by step, and today's list with undo.
            if (onActivity != null) Text("Activity", color = Holo.text2, fontFamily = Holo.sans, fontSize = 14.sp,
                modifier = Modifier.pressable { onActivity() }.background(Holo.glass, Holo.capsule).border(1.dp, Holo.stroke, Holo.capsule)
                    .padding(horizontal = 14.dp, vertical = 8.dp))
        }
        Hairline()
        LazyColumn(Modifier.weight(1f).fillMaxWidth().clipToBounds(), state = list, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (shown.isEmpty()) item {
                Body("Nothing here yet. Ask me anything below, or tap the mic.", Holo.text2, 15, Modifier.padding(16.dp))
            }
            items(shown.size, key = { shown[it].id }) { i ->
                val m = shown[i]
                val prev = shown.getOrNull(i - 1)
                if (prev == null || dayLabel(prev.ts) != dayLabel(m.ts)) {
                    Text(dayLabel(m.ts).uppercase(), color = Holo.text3, fontFamily = Holo.sans, fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp, letterSpacing = 0.8.sp, modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
                ChatBubble(m, last = i == shown.size - 1, onRetry = { onRetry(m.id) })
            }
            if (thinking) item(key = "live") {
                Box(Modifier.animateContentSize().widthIn(max = 320.dp).background(Holo.glassHi, RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp))
                    .padding(horizontal = 14.dp, vertical = 9.dp)) {
                    if (live.isBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
                        ThinkingDots()
                        if (step.isNotBlank()) { Spacer(Modifier.width(8.dp)); Text(step, color = Holo.text2, fontFamily = Holo.sans, fontSize = 13.sp) }
                    } else Text(inline(live.trim() + " ▍"), color = Holo.text, fontFamily = Holo.sans, fontSize = 15.5.sp, lineHeight = 21.sp)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatBubble(m: Msg, last: Boolean = false, onRetry: () -> Unit = {}) {
    val mine = m.role == "jon"
    val clip = LocalClipboardManager.current
    val h = rememberHaptics()
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1400); copied = false } }
    val made by Store.made.items.collectAsState()
    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
        val shape = if (mine) RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp) else RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp)
        Box(
            Modifier.widthIn(max = 320.dp)
                .background(if (mine) Brush.verticalGradient(listOf(Color(0xFF4FE3FF), Color(0xFF22B8E8)))
                    else SolidColor(if (m.failed) Holo.red.copy(alpha = 0.10f) else Holo.glassHi), shape)
                .then(if (m.failed) Modifier.border(1.dp, Holo.red.copy(alpha = 0.35f), shape) else Modifier)
                .combinedClickable(remember { MutableInteractionSource() }, null, onClick = {}, onLongClick = {
                    clip.setText(AnnotatedString(m.text)); h.confirm(); copied = true
                })
                .padding(horizontal = 14.dp, vertical = 9.dp)
        ) {
            if (mine) Text(m.text, color = Color.Black, fontFamily = Holo.sans, fontSize = 15.5.sp, lineHeight = 21.sp)
            else MessageText(m.text)
        }
        // Things Atlas made in this turn: tap to open.
        val things = m.made.mapNotNull { id -> made.firstOrNull { it.id == id } }
        if (things.isNotEmpty()) Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            things.take(3).forEach { t ->
                Row(Modifier.pressable(scaleTo = 0.95f) { Workshop.showing.value = t.id }
                    .background(kindColor(t.kind).copy(alpha = 0.14f), Holo.capsule)
                    .border(1.dp, kindColor(t.kind).copy(alpha = 0.3f), Holo.capsule)
                    .padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    KindGlyph(t.kind, size = 14.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(t.title, color = Holo.text, fontFamily = Holo.sans, fontWeight = FontWeight.Medium, fontSize = 13.sp, maxLines = 1)
                }
            }
        }
        if (m.failed && last) Row(Modifier.padding(top = 6.dp)) {
            HoloButton("Try again", color = Holo.cyan) { onRetry() }
        }
        Row(Modifier.padding(horizontal = 8.dp, vertical = 2.dp)) {
            AnimatedVisibility(copied, enter = fadeIn(), exit = fadeOut()) {
                Text("Copied  ", color = Holo.green, fontFamily = Holo.sans, fontSize = 11.sp)
            }
            Text(SimpleDateFormat("h:mm a", Locale.US).format(Date(m.ts)), color = Holo.text3, fontFamily = Holo.sans, fontSize = 11.sp)
        }
    }
}

/** Atlas's text with light formatting: bold and italics, bullet and numbered lines, and paragraph gaps. */
@Composable
fun MessageText(text: String) {
    val blocks = remember(text) { text.trim().split(Regex("\n\\s*\n")) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { block ->
            val lines = block.lines()
            val isList = lines.all { it.isBlank() || Regex("^\\s*([-*•]|\\d+[.)])\\s+").containsMatchIn(it) }
            if (isList) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                lines.filter { it.isNotBlank() }.forEach { l ->
                    val num = Regex("^\\s*(\\d+)[.)]\\s+").find(l)?.groupValues?.get(1)
                    val body = l.replace(Regex("^\\s*([-*•]|\\d+[.)])\\s+"), "")
                    Row {
                        Text(if (num != null) "$num." else "•", color = Holo.cyan, fontFamily = Holo.sans, fontSize = 15.5.sp,
                            modifier = Modifier.width(if (num != null) 22.dp else 14.dp))
                        Text(inline(body), color = Holo.text, fontFamily = Holo.sans, fontSize = 15.5.sp, lineHeight = 21.sp)
                    }
                }
            } else Text(inline(block.trim().replace(Regex("^#{1,6}\\s+", RegexOption.MULTILINE), "")), color = Holo.text,
                fontFamily = Holo.sans, fontSize = 15.5.sp, lineHeight = 21.sp)
        }
    }
}
