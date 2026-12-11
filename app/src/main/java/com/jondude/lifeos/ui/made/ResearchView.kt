package com.jondude.lifeos.ui.made

import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.border
import androidx.compose.foundation.text.ClickableText
import androidx.compose.runtime.key
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.cos
import kotlin.math.sin
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondude.lifeos.act.ResearchJobs
import com.jondude.lifeos.make.FaceBlock
import com.jondude.lifeos.make.Made
import com.jondude.lifeos.make.Research
import com.jondude.lifeos.ui.Body
import com.jondude.lifeos.ui.Holo
import com.jondude.lifeos.ui.HoloButton
import com.jondude.lifeos.ui.HoloField
import com.jondude.lifeos.ui.Label
import com.jondude.lifeos.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * The research job on its face. While it works you can watch it: a scanner that lights a point for every page it
 * reads, the stage, the plan it's working through, the last pages it read, and the clock, with Cancel. When it
 * stops, what happened in plain words with Retry. When the report is in, the face crossfades into the report,
 * headed by its title and how it was made.
 */
@Composable
fun ResearchBlock(m: Made, b: FaceBlock) {
    val ctx = LocalContext.current
    val a = b.args
    val state = a.optString("state", "working")
    LaunchedEffect(m.id) { ResearchJobs.attach(ctx, m.id) }
    AnimatedContent(targetState = state, transitionSpec = { fadeIn(tween(450)) togetherWith fadeOut(tween(250)) }, label = "research") { st ->
        when (st) {
            "working" -> Working(m, a)
            "done" -> Done(m, a)
            else -> Stopped(m, st, a.optString("error"))
        }
    }
}

@Composable
private fun Working(m: Made, a: JSONObject) {
    val stage = a.optString("stage"); val started = a.optLong("started"); val follow = a.optString("follow")
    val sources = a.optInt("sources"); val blocks = a.optInt("blocks")
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(started) { while (true) { now = System.currentTimeMillis(); delay(1_000) } }
    val at = Research.stageIndex(stage)
    val wide = com.jondude.lifeos.ui.wide()
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(0.35f, 1f,
        infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulse")
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(Brush.verticalGradient(listOf(Holo.cyan.copy(alpha = 0.10f), Holo.cyan.copy(alpha = 0.03f))))
            .border(1.dp, Holo.cyan.copy(alpha = 0.18f), RoundedCornerShape(24.dp)).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // The scanner and the stage, side by side on a tablet, stacked on a phone.
        val hero: @Composable () -> Unit = {
            Scanner(sources, Modifier.size(if (wide) 190.dp else 168.dp), Research.elapsed(if (started > 0) now - started else 0))
        }
        val words: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).alpha(pulse).background(Holo.cyan, CircleShape))
                    Spacer(Modifier.width(8.dp))
                    Label(if (follow.isNotBlank()) "Updating the report" else "Atlas is researching", Holo.cyan)
                }
                Text(Research.STAGES[at], color = Holo.text, fontFamily = Holo.display, fontWeight = FontWeight.Bold,
                    fontSize = 32.sp, lineHeight = 34.sp)
                if (follow.isNotBlank()) Body("“$follow”", Holo.text2, 15)
                Stepper(at, pulse)
            }
        }
        if (wide) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            hero(); Box(Modifier.weight(1f)) { words() }
        } else {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { hero() }
            words()
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Counter("Sources read", sources, Modifier.weight(1f))
            Counter("Blocks built", blocks, Modifier.weight(1f))
        }
        // The plan and the pages it read sit side by side on a tablet.
        if (wide) Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Box(Modifier.weight(1f)) { Plan(a.optJSONArray("plan"), a.optInt("step"), pulse) }
            Box(Modifier.weight(1f)) { JustRead(a.optJSONArray("recent")) }
        } else {
            Plan(a.optJSONArray("plan"), a.optInt("step"), pulse)
            JustRead(a.optJSONArray("recent"))
        }
        a.optString("error").takeIf { it.isNotBlank() }?.let { Body(it, Holo.amber, 14) }
        a.optString("nudge").takeIf { it.isNotBlank() }?.let { Body(it, Holo.text2, 14) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Body("It keeps going if you close this.", Holo.text3, 13, Modifier.weight(1f))
            HoloButton("Cancel", color = Holo.muted) { ResearchJobs.cancel(m.id) }
        }
    }
}

/**
 * Watching it read: rings, a sweep going round, and a point of light for every page read so far, each one
 * blooming in as it lands. The clock sits in the middle.
 */
@Composable
private fun Scanner(sources: Int, modifier: Modifier, clock: String) {
    val t = rememberInfiniteTransition(label = "scan")
    val sweep by t.animateFloat(0f, 360f, infiniteRepeatable(tween(3200, easing = LinearEasing)), label = "sweep")
    val breathe by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1800), RepeatMode.Reverse), label = "breathe")
    val shown by animateIntAsState(sources.coerceIn(0, 36), tween(600), label = "shown")
    val fresh by animateFloatAsState(if (sources > 0) 1f else 0f, tween(600), label = "fresh")
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2f
            val c = center
            drawCircle(Brush.radialGradient(listOf(Holo.cyan.copy(alpha = 0.16f + 0.06f * breathe), Color.Transparent), c, r), r, c)
            listOf(0.96f, 0.72f, 0.48f).forEach { k -> drawCircle(Holo.cyan.copy(alpha = 0.16f), r * k, c, style = Stroke(1.dp.toPx())) }
            // Tick marks round the outside, like the reactor on Core.
            for (i in 0 until 48) {
                val ang = Math.toRadians(i * 7.5).toFloat()
                val r1 = r * 0.96f; val r2 = r * (if (i % 4 == 0) 0.89f else 0.925f)
                drawLine(Holo.cyan.copy(alpha = if (i % 4 == 0) 0.45f else 0.18f), Offset(c.x + r1 * cos(ang), c.y + r1 * sin(ang)),
                    Offset(c.x + r2 * cos(ang), c.y + r2 * sin(ang)), 1.5f, cap = StrokeCap.Round)
            }
            // The sweep.
            rotate(sweep, c) {
                drawArc(Brush.sweepGradient(listOf(Color.Transparent, Color.Transparent, Holo.cyan.copy(alpha = 0.35f)), c), -90f, 90f, true,
                    Offset(c.x - r * 0.9f, c.y - r * 0.9f), Size(r * 1.8f, r * 1.8f))
            }
            // One point per page read, set out on a spiral so they never pile up.
            for (n in 0 until shown) {
                val ang = Math.toRadians(n * 137.5 - 90).toFloat()
                val rr = r * (0.34f + 0.52f * ((n % 9) / 9f))
                val p = Offset(c.x + rr * cos(ang), c.y + rr * sin(ang))
                val newest = n == shown - 1
                drawCircle(Holo.cyan.copy(alpha = 0.18f), (if (newest) 9f + 5f * breathe else 6f) * fresh, p)
                drawCircle(if (newest) Color.White else Holo.cyan, (if (newest) 3.6f else 2.8f) * fresh, p)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(clock, color = Holo.text, fontFamily = Holo.display, fontWeight = FontWeight.Bold, fontSize = 26.sp)
            Label("elapsed", Holo.text3)
        }
    }
}

/** The five stages as dots on a line: done ones filled, the one it's on glowing, the rest waiting. */
@Composable
private fun Stepper(at: Int, pulse: Float) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Research.STAGES.indices.forEach { i ->
                Box(Modifier.size(if (i == at) 12.dp else 9.dp).background(
                    when { i < at -> Holo.cyan; i == at -> Holo.cyan.copy(alpha = 0.5f + 0.5f * pulse); else -> Holo.fill }, CircleShape))
                if (i < Research.STAGES.lastIndex) Box(Modifier.weight(1f).height(2.dp).background(if (i < at) Holo.cyan.copy(alpha = 0.7f) else Holo.fill))
            }
        }
        Row {
            Research.SHORT.forEachIndexed { i, s ->
                Text(s, color = if (i <= at) Holo.text2 else Holo.text3, fontFamily = Holo.sans, fontSize = 11.sp,
                    fontWeight = if (i == at) FontWeight.SemiBold else FontWeight.Normal, modifier = Modifier.weight(1f),
                    textAlign = when (i) { 0 -> TextAlign.Start; Research.SHORT.lastIndex -> TextAlign.End; else -> TextAlign.Center })
            }
        }
    }
}

@Composable
private fun Counter(label: String, n: Int, modifier: Modifier) {
    val shown by animateIntAsState(n, tween(500), label = "count")
    Column(modifier.background(Holo.fill, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 12.dp)) {
        Text("$shown", color = Holo.text, fontFamily = Holo.display, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 36.sp)
        Label(label, Holo.text2)
    }
}

/** The questions it set out to answer: ticked once answered, the current one lit. */
@Composable
private fun Plan(plan: JSONArray?, step: Int, pulse: Float) {
    if (plan == null || plan.length() == 0) return
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Label("Working through", Holo.text3)
        for (i in 0 until plan.length()) {
            val q = plan.optString(i)
            Row(verticalAlignment = Alignment.Top) {
                Box(Modifier.padding(top = 3.dp).size(16.dp), contentAlignment = Alignment.Center) {
                    when {
                        i < step -> Text("✓", color = Holo.green, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        i == step -> Box(Modifier.size(8.dp).alpha(pulse).background(Holo.cyan, CircleShape))
                        else -> Box(Modifier.size(7.dp).border(1.dp, Holo.text3, CircleShape))
                    }
                }
                Spacer(Modifier.width(10.dp))
                Text(q, color = if (i <= step) Holo.text else Holo.text3, fontFamily = Holo.sans, fontSize = 15.sp, lineHeight = 20.sp)
            }
        }
    }
}

/** The last few pages it read, newest first, each one sliding in as it lands. */
@Composable
private fun JustRead(recent: JSONArray?) {
    if (recent == null || recent.length() == 0) return
    val items = (recent.length() - 1 downTo 0).mapNotNull { recent.optJSONObject(it) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Label("Just read", Holo.text3)
        items.forEachIndexed { i, s ->
            key(s.optString("url")) {
                var shown by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { shown = true }
                AnimatedVisibility(shown, enter = fadeIn(tween(400)) + expandVertically(tween(400))) {
                    Row(Modifier.fillMaxWidth().alpha(if (i == 0) 1f else 0.75f).background(Holo.fill, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(host(s.optString("url")).take(1).uppercase(), color = Holo.cyan, fontFamily = Holo.display,
                            fontWeight = FontWeight.Bold, fontSize = 15.sp,
                            modifier = Modifier.size(26.dp).background(Holo.cyan.copy(alpha = 0.12f), CircleShape).padding(top = 2.dp),
                            textAlign = TextAlign.Center)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.optString("title"), color = Holo.text, fontFamily = Holo.sans, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(host(s.optString("url")), color = Holo.text3, fontFamily = Holo.sans, fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Stopped(m: Made, state: String, why: String) {
    val ctx = LocalContext.current
    Column(
        Modifier.fillMaxWidth().background((if (state == "cancelled") Holo.fill else Holo.amber.copy(alpha = 0.10f)), RoundedCornerShape(24.dp)).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(if (state == "cancelled") "Stopped" else "This research didn't finish", color = if (state == "cancelled") Holo.text else Holo.amber,
            fontFamily = Holo.display, fontWeight = FontWeight.Bold, fontSize = 22.sp)
        Body(Research.stoppedLine(state, why), Holo.text2, 15)
        Row { HoloButton("Retry", filled = true) { ResearchJobs.retry(ctx, m.id) } }
    }
}

/** The head of a finished report: what it is, its title, and how it was made. */
@Composable
private fun Done(m: Made, a: JSONObject) {
    val ctx = LocalContext.current
    val sources = a.optInt("sources"); val updated = a.optLong("updated")
    LaunchedEffect(m.id, updated) { ResearchJobs.seen(m.id) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).background(Holo.green, CircleShape))
            Spacer(Modifier.width(8.dp))
            Label("Research report", Holo.green)
        }
        Text(m.title, color = Holo.text, fontFamily = Holo.display, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 35.sp)
        val took = Research.took(a)
        Body(listOfNotNull("$sources source${if (sources == 1) "" else "s"}", took.takeIf { it.isNotBlank() }?.let { "took $it" },
            updated.takeIf { it > 0 }?.let { whenMade(it) }).joinToString("  ·  "), Holo.text3, 13)
        val note = a.optString("error")
        if (note.isNotBlank()) {
            Body(note, Holo.amber, 14)
            if (a.optString("last_follow").isNotBlank()) Row { HoloButton("Retry the update") { ResearchJobs.retry(ctx, m.id) } }
        }
    }
}

/** The end of a finished report: ask something more and the same report is updated in place. */
@Composable
fun ResearchFollowUp(m: Made) {
    val ctx = LocalContext.current
    var ask by remember(m.id) { mutableStateOf("") }
    Column(
        Modifier.fillMaxWidth().background(Holo.fill, RoundedCornerShape(20.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Label("Take it further", Holo.text3)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HoloField(ask, { ask = it }, "Ask a follow-up and I'll update this report", Modifier.weight(1f))
            HoloButton("Ask", enabled = ask.isNotBlank(), filled = true) { if (ResearchJobs.followUp(ctx, m.id, ask)) ask = "" }
        }
    }
}

/**
 * Report text with its citations: each [n] is set small in cyan, and a tap on it opens that source. Without
 * citations it's ordinary body text.
 */
@Composable
fun Cited(text: String, cites: List<String>, size: Int = 16) {
    val marks = Regex("\\[(\\d{1,2})]")
    if (cites.isEmpty() || !marks.containsMatchIn(text)) { Body(text, Holo.text, size); return }
    val ctx = LocalContext.current
    val styled = remember(text, cites) {
        buildAnnotatedString {
            var last = 0
            marks.findAll(text).forEach { mt ->
                append(text.substring(last, mt.range.first).trimEnd())
                val n = mt.groupValues[1].toInt()
                val url = cites.getOrNull(n - 1).orEmpty()
                if (url.isNotBlank()) pushStringAnnotation("cite", url)
                withStyle(SpanStyle(color = Holo.cyan, fontSize = (size - 5).sp, fontWeight = FontWeight.SemiBold, baselineShift = BaselineShift.Superscript)) {
                    append(" $n")
                }
                if (url.isNotBlank()) pop()
                last = mt.range.last + 1
            }
            append(text.substring(last))
        }
    }
    ClickableText(styled, style = TextStyle(color = Holo.text, fontFamily = Holo.sans, fontSize = (size - 1).sp, lineHeight = (size + 5).sp,
        letterSpacing = (-0.1).sp)) { off ->
        styled.getStringAnnotations("cite", off, off).firstOrNull()?.let { a ->
            try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(a.item)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
        }
    }
}

/** The pages the report came from, each one tap to open. */
@Composable
fun SourcesBlock(b: FaceBlock) {
    val ctx = LocalContext.current
    val items = b.args.optJSONArray("items") ?: return
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for (i in 0 until items.length()) {
            val s = items.optJSONObject(i) ?: continue
            val url = s.optString("url")
            Row(Modifier.fillMaxWidth().pressable {
                try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
            }.padding(vertical = 7.dp), verticalAlignment = Alignment.Top) {
                Text("${i + 1}", color = Holo.cyan, fontFamily = Holo.mono, fontSize = 13.sp, modifier = Modifier.width(26.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.optString("title"), color = Holo.text, fontFamily = Holo.sans, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(host(url), color = Holo.text3, fontFamily = Holo.sans, fontSize = 12.sp, maxLines = 1)
                }
                Text("↗", color = Holo.text3, fontSize = 15.sp)
            }
        }
    }
}

private fun host(url: String) = Regex("^https?://(?:www\\.)?([^/?#]+)", RegexOption.IGNORE_CASE).find(url)?.groupValues?.get(1) ?: url

/**
 * A chart from the report, sized for reading inside a report: a bar per label with its value for a comparison,
 * or a line with its first and last points for a trend. The full chart view is for charts opened on their own.
 */
@Composable
fun ReportChart(b: FaceBlock) {
    val l = b.args.optJSONArray("labels") ?: return
    val v = b.args.optJSONArray("values") ?: return
    val n = minOf(l.length(), v.length())
    if (n < 2) return
    val labels = (0 until n).map { l.optString(it) }
    val values = (0 until n).map { v.optDouble(it).takeIf { d -> d.isFinite() } ?: 0.0 }
    val unit = b.args.optString("unit")
    if (b.args.optString("kind") == "line") {
        val lo = values.min(); val hi = values.max(); val span = (hi - lo).takeIf { it > 0 } ?: 1.0
        Canvas(Modifier.fillMaxWidth().height(120.dp)) {
            val step = size.width / (n - 1)
            val path = Path()
            values.forEachIndexed { i, d ->
                val x = i * step; val y = size.height - ((d - lo) / span * (size.height - 12f)).toFloat() - 6f
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, Holo.cyan, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
        }
        Row(Modifier.fillMaxWidth()) {
            Body("${labels.first()}: ${withUnit(compact(values.first()), unit)}", Holo.text2, 13)
            Spacer(Modifier.weight(1f))
            Body("${labels.last()}: ${withUnit(compact(values.last()), unit)}", Holo.text, 13, weight = FontWeight.SemiBold)
        }
        return
    }
    val top = values.maxOf { kotlin.math.abs(it) }.takeIf { it > 0 } ?: 1.0
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        labels.forEachIndexed { i, label ->
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, color = Holo.text2, fontFamily = Holo.sans, fontSize = 14.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(withUnit(compact(values[i]), unit), color = Holo.text, fontFamily = Holo.sans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
                Spacer(Modifier.height(5.dp))
                Box(Modifier.fillMaxWidth().height(8.dp).background(Holo.fill, RoundedCornerShape(4.dp))) {
                    Box(Modifier.fillMaxWidth((kotlin.math.abs(values[i]) / top).toFloat().coerceIn(0.02f, 1f)).height(8.dp)
                        .background(if (i == values.indexOf(values.maxOrNull())) Holo.cyan else Holo.cyan.copy(alpha = 0.55f), RoundedCornerShape(4.dp)))
                }
            }
        }
    }
}

/** A picture from a source page. It loads over the network; if it can't, the caption and the link stay. */
@Composable
fun ImageBlock(b: FaceBlock) {
    val ctx = LocalContext.current
    val url = b.args.optString("url")
    val bmp by produceState<Bitmap?>(null, url) { value = withContext(Dispatchers.IO) { loadPicture(url) } }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val pic = bmp
        if (pic != null) {
            Image(pic.asImageBitmap(), b.args.optString("caption").ifBlank { "Picture from a source" },
                Modifier.fillMaxWidth().heightIn(max = 320.dp).clip(RoundedCornerShape(14.dp)), contentScale = ContentScale.Fit)
        }
        Row(Modifier.pressable {
            try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
        }, verticalAlignment = Alignment.CenterVertically) {
            Body(b.args.optString("caption").ifBlank { "Open the picture" }, Holo.text2, 14, Modifier.weight(1f))
            Text(" ↗", color = Holo.text3, fontSize = 14.sp)
        }
    }
}

private fun loadPicture(url: String): Bitmap? = try {
    val c = URL(url).openConnection() as HttpURLConnection
    c.connectTimeout = 8_000; c.readTimeout = 12_000; c.instanceFollowRedirects = true
    try {
        if (c.responseCode !in 200..299 || c.contentLength > 6_000_000) null
        else {
            val bytes = c.inputStream.use { s -> s.readNBytesCompat(6_000_000) }
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
            var sample = 1
            while (o.outWidth / sample > 1600 || o.outHeight / sample > 1600) sample *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    } finally { c.disconnect() }
} catch (_: Exception) { null }

private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(16_384)
    while (out.size() < max) { val n = read(buf); if (n < 0) break; out.write(buf, 0, n) }
    return out.toByteArray()
}
