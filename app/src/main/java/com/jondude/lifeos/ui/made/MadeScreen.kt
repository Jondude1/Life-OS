package com.jondude.lifeos.ui.made

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import com.jondude.lifeos.brain.Brain
import com.jondude.lifeos.core.Store
import com.jondude.lifeos.make.Kind
import com.jondude.lifeos.make.Made
import com.jondude.lifeos.make.Specs
import com.jondude.lifeos.make.Workshop
import com.jondude.lifeos.ui.Body
import com.jondude.lifeos.ui.Holo
import com.jondude.lifeos.ui.Pill
import com.jondude.lifeos.ui.pressable
import kotlinx.coroutines.delay

/**
 * Full-screen viewer for anything Atlas made. It follows the store, so when Atlas changes the thing
 * (from the Ask bar here or from the chat) the screen updates in place.
 */
@Composable
fun MadeScreen(id: String, onClose: () -> Unit, onAsk: (String) -> Unit, gl: Boolean = true, onTalk: (String) -> Unit = onAsk) {
    val all by Store.made.items.collectAsState()
    val m = all.firstOrNull { it.id == id }
    if (m == null) {
        LaunchedEffect(id) { delay(300); onClose() }
        return
    }
    var asking by remember { mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // On a research face, asking is a follow-up: a new job that updates this report in place.
    val research = remember(m.spec) { m.kind == Kind.FACE && com.jondude.lifeos.make.Research.isResearch(m.specJson) }
    val ask: (String) -> Unit = { q ->
        if (!(research && com.jondude.lifeos.act.ResearchJobs.followUp(ctx, m.id, q)))
            onAsk("About the ${Kind.noun(m.kind)} \"${m.title}\" you made (it's open on my screen): $q")
    }
    val screen = remember(m.spec) { if (m.kind == Kind.FACE) runCatching { com.jondude.lifeos.make.Face.spec(m.specJson).screen }.getOrNull() else null }
    Box(Modifier.fillMaxSize().background(Holo.ground)) {
        if (screen != null) {
            // One of the app's own screens, worn as a face: a slim bar to close or pin it, then the screen itself.
            val draw = com.jondude.lifeos.ui.LocalScreens.current
            val pinned = remember(m.spec) { com.jondude.lifeos.make.Face.pinned(m.specJson) }
            val tablet = com.jondude.lifeos.ui.form() == com.jondude.lifeos.ui.Form.TABLET
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlassIcon(Icons.Filled.Close, "Close") { onClose() }
                    Spacer(Modifier.weight(1f))
                    Pill(if (pinned) "Pinned to Core" else "Pin to Core", if (pinned) Holo.cyan else Holo.text2,
                        Modifier.pressable { com.jondude.lifeos.make.FaceOps.pin(m, !pinned) }, dot = pinned)
                }
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    Box(if (tablet) Modifier.fillMaxHeight().widthIn(max = 860.dp) else Modifier.fillMaxSize()) { draw(screen, onClose) }
                }
            }
        } else if (m.kind == Kind.MODEL) {
            ModelView(m, gl, header = { MadeHeader(m, onClose, overlay = true) { asking = !asking } }, askBar = {
                AnimatedVisibility(asking, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) { AskBar(m, ask) }
            })
        } else {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
                MadeHeader(m, onClose, overlay = false) { asking = !asking }
                AnimatedVisibility(asking, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) { AskBar(m, ask) }
                Box(Modifier.weight(1f)) { if (m.kind == Kind.FACE) FaceView(m) { onTalk(it) } else MadeBody(m) }
            }
        }
    }
}

@Composable
private fun MadeBody(m: Made) {
    val o = m.specJson
    val err = remember(m.spec) {
        try { Specs.normalize(m.kind, o); null } catch (e: Exception) { e.message }
    }
    if (err != null) {
        DocView("This ${Kind.noun(m.kind)} couldn't be opened ($err). Here is what was saved:\n\n```\n${o.toString(2).take(8000)}\n```")
        return
    }
    when (m.kind) {
        Kind.SHEET -> SheetView(Specs.sheet(o))
        Kind.CHART -> ChartView(Specs.chart(o), Modifier.fillMaxSize())
        Kind.CHECKLIST -> ChecklistView(m)
        Kind.PAGE -> PageView(Specs.page(o).html)
        else -> DocView(Specs.doc(o).markdown)
    }
}

@Composable
fun MadeHeader(m: Made, onClose: () -> Unit, overlay: Boolean, onAskToggle: () -> Unit) {
    val ctx = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    LaunchedEffect(confirmDelete) { if (confirmDelete) { delay(3000); confirmDelete = false } }
    val bg = if (overlay) Modifier.background(Brush.verticalGradient(listOf(Color(0xE6000000), Color(0x00000000))))
        else Modifier
    Row(bg.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        GlassIcon(Icons.Filled.Close, "Close") { onClose() }
        Column(Modifier.weight(1f)) {
            Text(m.title, color = Holo.text, fontFamily = Holo.sans, fontWeight = FontWeight.SemiBold, fontSize = 18.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                KindGlyph(m.kind, size = 12.dp)
                Spacer(Modifier.width(5.dp))
                val job = if (m.kind == Kind.FACE) com.jondude.lifeos.make.Research.jobOf(m.specJson) else null
                val sub = when (job?.optString("state")) {
                    null -> "${Kind.noun(m.kind).replaceFirstChar { it.uppercase() }} · ${m.summary}"
                    "working" -> "Research · working on it"
                    "done" -> "Research · ${job.optInt("sources")} sources"
                    else -> "Research · stopped"
                }
                Text(sub, color = Holo.text2,
                    fontFamily = Holo.sans, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        GlassText("✦", color = Holo.cyan) { onAskToggle() }
        GlassIcon(Icons.Filled.Share, "Share") { try { Workshop.share(ctx, m) } catch (_: Exception) {} }
        if (confirmDelete) {
            Box(Modifier.pressable { Workshop.remove(m.id); onClose() }.background(Holo.red, Holo.capsule)
                .padding(horizontal = 12.dp, vertical = 9.dp)) {
                Text("Delete", color = Color.Black, fontFamily = Holo.sans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
        } else GlassIcon(Icons.Filled.Delete, "Delete", tint = Holo.text2) { confirmDelete = true }
    }
}

/** "Ask Atlas to change this": goes to the conversation, and the change lands on this same screen. */
@Composable
private fun AskBar(m: Made, onSend: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val thinking by Brain.thinking.collectAsState()
    val hint = when (m.kind) {
        Kind.SHEET -> "Add a column, sort, filter, fix a row…"
        Kind.MODEL -> "Make it taller, add a shelf, change the wood…"
        Kind.CHART -> "Switch to a line chart, add last year…"
        Kind.CHECKLIST -> "Add items, split into sections…"
        Kind.PAGE -> "Change what the page does…"
        Kind.FACE -> if (com.jondude.lifeos.make.Research.isResearch(m.specJson)) "Ask a follow-up to update the report…" else "Add a block, drop one, change what it shows…"
        else -> "Shorten it, add a section, change the tone…"
    }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(
            Modifier.fillMaxWidth().background(Holo.bar, Holo.capsule).border(1.dp, Holo.cyan.copy(alpha = 0.35f), Holo.capsule)
                .padding(start = 16.dp, end = 5.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                text, { text = it }, Modifier.weight(1f),
                textStyle = TextStyle(color = Holo.text, fontFamily = Holo.sans, fontSize = 15.sp),
                cursorBrush = SolidColor(Holo.cyan), singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (text.isNotBlank()) { onSend(text.trim()); text = "" } }),
                decorationBox = { inner -> Box { if (text.isEmpty()) Body(hint, Holo.text3, 15); inner() } },
            )
            Box(Modifier.size(36.dp).pressable(text.isNotBlank()) { onSend(text.trim()); text = "" }
                .background(if (text.isNotBlank()) Holo.cyan else Holo.fill, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Send, "Ask Atlas", tint = if (text.isNotBlank()) Color.Black else Holo.text3, modifier = Modifier.size(18.dp))
            }
        }
        if (thinking) { Spacer(Modifier.height(6.dp)); Pill("Atlas is working on it", Holo.cyan, dot = true) }
    }
}
