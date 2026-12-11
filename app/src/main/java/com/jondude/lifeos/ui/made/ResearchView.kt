package com.jondude.lifeos.ui.made

import android.content.Intent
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
 * The research job on its face: while it works, the stage it's at, the sources it has read, the blocks it has
 * built and the time it has taken, with Cancel; when it stops, what happened in plain words with Retry; when the
 * report is in, a quiet line and a place to ask a follow-up that updates the report in place.
 */
@Composable
fun ResearchBlock(m: Made, b: FaceBlock) {
    val ctx = LocalContext.current
    val a = b.args
    val state = a.optString("state", "working")
    val started = a.optLong("started")
    LaunchedEffect(m.id) { ResearchJobs.attach(ctx, m.id) }
    when (state) {
        "working" -> Working(m, a.optString("stage"), a.optInt("sources"), a.optInt("blocks"), started,
            a.optString("follow"), a.optString("error"), a.optString("nudge"))
        "done" -> Done(m, a.optInt("sources"), a.optLong("updated"), a.optString("error"), a.optString("last_follow"))
        else -> Stopped(m, state, a.optString("error"))
    }
}

@Composable
private fun Working(m: Made, stage: String, sources: Int, blocks: Int, started: Long, follow: String, note: String, nudge: String) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(started) { while (true) { now = System.currentTimeMillis(); delay(1_000) } }
    val at = Research.stageIndex(stage)
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(0.35f, 1f,
        infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulse")
    Column(
        Modifier.fillMaxWidth().background(Holo.cyan.copy(alpha = 0.07f), RoundedCornerShape(20.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(9.dp).alpha(pulse).background(Holo.cyan, CircleShape))
            Spacer(Modifier.width(10.dp))
            Text(if (follow.isNotBlank()) "Updating the report" else "Atlas is researching", color = Holo.cyan, fontFamily = Holo.sans,
                fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Text(Research.elapsed(if (started > 0) now - started else 0), color = Holo.text2, fontFamily = Holo.mono, fontSize = 13.sp)
        }
        if (follow.isNotBlank()) Body("“$follow”", Holo.text2, 15)
        // The stages as a track: done ones filled, the current one lit, the rest waiting.
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Research.STAGES.forEachIndexed { i, _ ->
                    Box(Modifier.weight(1f).height(4.dp).clip(CircleShape)
                        .background(when { i < at -> Holo.cyan; i == at -> Holo.cyan.copy(alpha = pulse); else -> Holo.fill }))
                }
            }
            Text(Research.STAGES[at].uppercase(), color = Holo.text, fontFamily = Holo.sans, fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp, letterSpacing = 0.8.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Counter("Sources read", sources, Modifier.weight(1f))
            Counter("Blocks built", blocks, Modifier.weight(1f))
        }
        if (note.isNotBlank()) Body(note, Holo.amber, 14)
        if (nudge.isNotBlank()) Body(nudge, Holo.text2, 14)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Body("It keeps going if you close this.", Holo.text3, 13, Modifier.weight(1f))
            HoloButton("Cancel", color = Holo.muted) { ResearchJobs.cancel(m.id) }
        }
    }
}

@Composable
private fun Counter(label: String, n: Int, modifier: Modifier) {
    Column(modifier.background(Holo.fill, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text("$n", color = Holo.text, fontFamily = Holo.display, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 32.sp)
        Label(label, Holo.text2)
    }
}

@Composable
private fun Stopped(m: Made, state: String, why: String) {
    val ctx = LocalContext.current
    Column(
        Modifier.fillMaxWidth().background((if (state == "cancelled") Holo.fill else Holo.amber.copy(alpha = 0.10f)), RoundedCornerShape(20.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(if (state == "cancelled") "Stopped" else "This research didn't finish", color = if (state == "cancelled") Holo.text else Holo.amber,
            fontFamily = Holo.sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        Body(Research.stoppedLine(state, why), Holo.text2, 15)
        Row { HoloButton("Retry", filled = true) { ResearchJobs.retry(ctx, m.id) } }
    }
}

@Composable
private fun Done(m: Made, sources: Int, updated: Long, note: String, lastFollow: String) {
    val ctx = LocalContext.current
    var ask by remember(m.id) { mutableStateOf("") }
    LaunchedEffect(m.id, updated) { ResearchJobs.seen(m.id) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).background(Holo.green, CircleShape))
            Spacer(Modifier.width(8.dp))
            Body("Report · $sources source${if (sources == 1) "" else "s"}" + (if (updated > 0) " · ${whenMade(updated)}" else ""), Holo.text2, 14)
        }
        if (note.isNotBlank()) {
            Body(note, Holo.amber, 14)
            if (lastFollow.isNotBlank()) Row { HoloButton("Retry the update") { ResearchJobs.retry(ctx, m.id) } }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HoloField(ask, { ask = it }, "Ask a follow-up to update it", Modifier.weight(1f))
            HoloButton("Ask", enabled = ask.isNotBlank()) { if (ResearchJobs.followUp(ctx, m.id, ask)) ask = "" }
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
