package com.jondude.lifeos.ui.made

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondude.lifeos.make.ChartSpec
import com.jondude.lifeos.make.Specs
import com.jondude.lifeos.ui.Body
import com.jondude.lifeos.ui.Hairline
import com.jondude.lifeos.ui.Holo
import com.jondude.lifeos.ui.Label
import com.jondude.lifeos.ui.Segmented
import com.jondude.lifeos.ui.pressable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

val SERIES_COLORS = listOf(Holo.cyan, Holo.purple, Holo.amber, Holo.green, Holo.red, Holo.yellow, Color(0xFF64D2FF), Color(0xFFFF375F))

/** 1.2k, 3.4M, 12.5 */
fun compact(v: Double): String {
    val a = abs(v)
    return when {
        a >= 1e9 -> Specs.fmt(Math.round(v / 1e8) / 10.0) + "B"
        a >= 1e6 -> Specs.fmt(Math.round(v / 1e5) / 10.0) + "M"
        a >= 1e4 -> Specs.fmt(Math.round(v / 1e2) / 10.0) + "k"
        a >= 100 -> Specs.fmt(Math.round(v).toDouble())
        else -> Specs.fmt(Math.round(v * 100) / 100.0)
    }
}

fun withUnit(v: String, unit: String): String = when {
    unit.isBlank() -> v
    unit.length == 1 && unit in "$€£¥" -> (if (v.startsWith("-")) "-$unit${v.drop(1)}" else "$unit$v")
    unit == "%" -> "$v%"
    else -> "$v $unit"
}

/** Round axis steps: 1, 2, 2.5 or 5 times a power of ten. */
fun niceTicks(lo: Double, hi: Double, count: Int = 5): List<Double> {
    if (hi <= lo) return listOf(lo)
    val raw = (hi - lo) / count
    val mag = 10.0.pow(floor(log10(raw)))
    val step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).map { it * mag }.first { it >= raw }
    val start = floor(lo / step) * step
    val end = ceil(hi / step) * step
    val out = mutableListOf<Double>()
    var v = start
    while (v <= end + step * 1e-6 && out.size < 20) { out += Math.round(v / step) * step; v += step }
    return out
}

private class Plot { var left = 0f; var right = 0f; var top = 0f; var bottom = 0f; var n = 1; var cx = 0f; var cy = 0f; var r = 0f }

@Composable
fun ChartView(spec: ChartSpec, modifier: Modifier = Modifier) {
    val types = remember(spec) { listOf("bar", "line", "area", "pie") + if (spec.chart == "scatter") listOf("scatter") else emptyList() }
    var type by remember(spec) { mutableStateOf(spec.chart) }
    val hidden = remember(spec) { mutableStateListOf<Int>() }
    var sel by remember(spec, type) { mutableIntStateOf(-1) }
    val plot = remember { Plot() }
    val measurer = rememberTextMeasurer()
    val n = spec.labels.size
    val visible = spec.series.indices.filter { it !in hidden }

    fun indexAt(x: Float): Int {
        if (n == 0 || plot.right <= plot.left) return -1
        val slot = (plot.right - plot.left) / n
        return ((x - plot.left) / slot).toInt().coerceIn(0, n - 1)
    }
    fun sliceAt(o: Offset): Int {
        val s = visible.firstOrNull() ?: return -1
        val dx = o.x - plot.cx; val dy = o.y - plot.cy
        if (sqrt(dx * dx + dy * dy) > plot.r * 1.25f) return -1
        var ang = (atan2(dy, dx) * 180 / PI + 90 + 360) % 360
        val vals = spec.series[s].values.map { max(it ?: 0.0, 0.0) }
        val total = vals.sum().takeIf { it > 0 } ?: return -1
        var acc = 0.0
        vals.forEachIndexed { i, v -> acc += v / total * 360; if (ang <= acc) return i }
        return -1
    }

    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Segmented(types.map { it.replaceFirstChar { c -> c.uppercase() } }, types.indexOf(type).coerceAtLeast(0), Modifier.fillMaxWidth()) { type = types[it] }
        if (spec.series.size > 1) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                spec.series.forEachIndexed { i, s ->
                    val on = i !in hidden
                    Row(Modifier.pressable { if (on && visible.size > 1) hidden += i else hidden -= i }
                        .background(if (on) SERIES_COLORS[i % SERIES_COLORS.size].copy(alpha = 0.16f) else Holo.fill, Holo.capsule)
                        .padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).background(if (on) SERIES_COLORS[i % SERIES_COLORS.size] else Holo.text3, CircleShape))
                        Spacer(Modifier.width(6.dp))
                        Body(s.name, if (on) Holo.text else Holo.text3, 13)
                    }
                }
            }
        }
        // What the finger is on, or the axis names.
        Column(Modifier.height(44.dp)) {
            if (sel in 0 until n) {
                Label(spec.labels[sel])
                Body(if (type == "pie") visible.firstOrNull()?.let { s -> withUnit(compact(spec.series[s].values[sel] ?: 0.0), spec.unit) +
                    pieShare(spec, s, sel) }.orEmpty()
                    else visible.joinToString("   ") { s -> (if (visible.size > 1) spec.series[s].name + " " else "") +
                        (spec.series[s].values[sel]?.let { withUnit(compact(it), spec.unit) } ?: "—") }, size = 18, weight = FontWeight.SemiBold)
            } else {
                Label(listOf(spec.yLabel, spec.xLabel).filter { it.isNotBlank() }.joinToString(" by ").ifBlank { "Tap or drag to read values" })
                Body(if (spec.unit.isNotBlank()) "In ${spec.unit}" else "${n} points", Holo.text2, 14)
            }
        }
        Canvas(Modifier.fillMaxWidth().height(if (type == "pie") 300.dp else 320.dp)
            .pointerInput(spec, type, visible.size) {
                detectTapGestures { o -> sel = if (type == "pie") sliceAt(o) else indexAt(o.x).takeIf { it != sel } ?: -1 }
            }
            .pointerInput(spec, type, visible.size) {
                if (type != "pie") detectDragGestures(onDragStart = { sel = indexAt(it.x) }) { c, _ -> sel = indexAt(c.position.x) }
            }) {
            if (n == 0 || visible.isEmpty()) return@Canvas
            if (type == "pie") drawPie(spec, visible.first(), sel, plot)
            else drawXY(spec, type, visible, sel, plot, measurer)
        }
        if (spec.notes.isNotBlank()) Body(spec.notes, Holo.text2, 13)
        // The numbers behind it.
        Column(Modifier.fillMaxWidth().background(Holo.glass, Holo.card).padding(horizontal = 14.dp, vertical = 6.dp)) {
            spec.labels.forEachIndexed { i, l ->
                Row(Modifier.fillMaxWidth().pressable(scaleTo = 0.99f) { sel = i }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Body(l, if (i == sel) Holo.cyan else Holo.text, 15, Modifier.weight(1f))
                    Body(visible.joinToString("  ·  ") { s -> spec.series[s].values[i]?.let { withUnit(compact(it), spec.unit) } ?: "—" }, Holo.text2, 14)
                }
                if (i < n - 1) Hairline()
            }
        }
        BottomSpace()
    }
}

private fun pieShare(spec: ChartSpec, s: Int, i: Int): String {
    val total = spec.series[s].values.sumOf { max(it ?: 0.0, 0.0) }
    val v = max(spec.series[s].values[i] ?: 0.0, 0.0)
    return if (total > 0) "  (${Specs.fmt(Math.round(v / total * 1000) / 10.0)}%)" else ""
}

private fun DrawScope.drawXY(spec: ChartSpec, type: String, visible: List<Int>, sel: Int, plot: Plot,
                             measurer: androidx.compose.ui.text.TextMeasurer) {
    val n = spec.labels.size
    val vals = visible.flatMap { spec.series[it].values.filterNotNull() }
    if (vals.isEmpty()) return
    var lo = vals.min(); var hi = vals.max()
    if (type == "bar" || type == "area") { lo = min(lo, 0.0); hi = max(hi, 0.0) }
    if (hi == lo) { hi += 1; lo -= if (type == "bar") 0.0 else 1.0 }
    val ticks = niceTicks(lo, hi)
    lo = ticks.first(); hi = ticks.last()
    val labelStyle = TextStyle(color = Holo.text3, fontSize = 11.sp, fontFamily = Holo.sans)
    val tickW = ticks.maxOf { measurer.measure(withUnit(compact(it), spec.unit), labelStyle).size.width }
    plot.left = tickW + 10.dp.toPx(); plot.right = size.width - 4.dp.toPx()
    plot.top = 6.dp.toPx(); plot.bottom = size.height - 24.dp.toPx(); plot.n = n
    val h = plot.bottom - plot.top
    fun y(v: Double) = (plot.bottom - (v - lo) / (hi - lo) * h).toFloat()
    val slot = (plot.right - plot.left) / n
    fun x(i: Int) = plot.left + slot * (i + 0.5f)

    ticks.forEach { t ->
        val yy = y(t)
        drawLine(if (t == 0.0) Color(0x40FFFFFF) else Color(0x14FFFFFF), Offset(plot.left, yy), Offset(plot.right, yy), 1.dp.toPx(),
            pathEffect = if (t == 0.0) null else PathEffect.dashPathEffect(floatArrayOf(4f, 6f)))
        val tl = measurer.measure(withUnit(compact(t), spec.unit), labelStyle)
        drawText(tl, topLeft = Offset(plot.left - tl.size.width - 6.dp.toPx(), yy - tl.size.height / 2))
    }
    val stride = max(1, ceil(n / 6.0).toInt())
    for (i in 0 until n step stride) {
        val text = spec.labels[i].let { if (it.length > 10) it.take(9) + "…" else it }
        val tl = measurer.measure(text, labelStyle)
        drawText(tl, topLeft = Offset((x(i) - tl.size.width / 2).coerceIn(0f, size.width - tl.size.width), plot.bottom + 6.dp.toPx()))
    }
    if (sel in 0 until n) {
        drawRect(Color(0x10FFFFFF), Offset(plot.left + slot * sel, plot.top), Size(slot, h))
    }
    val base = y(0.0.coerceIn(lo, hi))
    when (type) {
        "bar" -> {
            val group = slot * 0.72f
            val bw = group / visible.size
            visible.forEachIndexed { k, s ->
                val c = SERIES_COLORS[s % SERIES_COLORS.size]
                spec.series[s].values.forEachIndexed { i, v ->
                    if (v == null) return@forEachIndexed
                    val left = x(i) - group / 2 + bw * k + bw * 0.08f
                    val top = min(y(v), base); val bottom = max(y(v), base)
                    drawRoundRect(if (sel == -1 || sel == i) c else c.copy(alpha = 0.35f), Offset(left, top),
                        Size(bw * 0.84f, max(bottom - top, 1.5f)), CornerRadius(min(bw * 0.25f, 6.dp.toPx())))
                }
            }
        }
        "scatter" -> visible.forEach { s ->
            val c = SERIES_COLORS[s % SERIES_COLORS.size]
            spec.series[s].values.forEachIndexed { i, v -> if (v != null) drawCircle(c, if (i == sel) 7.dp.toPx() else 4.5.dp.toPx(), Offset(x(i), y(v))) }
        }
        else -> visible.forEach { s ->
            val c = SERIES_COLORS[s % SERIES_COLORS.size]
            val pts = spec.series[s].values.mapIndexedNotNull { i, v -> v?.let { Offset(x(i), y(it)) } }
            if (pts.isEmpty()) return@forEach
            val line = Path().apply {
                moveTo(pts[0].x, pts[0].y)
                for (k in 1 until pts.size) {
                    val p0 = pts[k - 1]; val p1 = pts[k]; val mx = (p0.x + p1.x) / 2
                    cubicTo(mx, p0.y, mx, p1.y, p1.x, p1.y)
                }
            }
            if (type == "area" || visible.size == 1) {
                val fill = Path().apply { addPath(line); lineTo(pts.last().x, base); lineTo(pts.first().x, base); close() }
                drawPath(fill, Brush.verticalGradient(listOf(c.copy(alpha = if (type == "area") 0.35f else 0.16f), c.copy(alpha = 0f)), plot.top, base))
            }
            drawPath(line, c, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            if (pts.size <= 24) pts.forEach { drawCircle(Holo.ground, 3.5.dp.toPx(), it); drawCircle(c, 3.5.dp.toPx(), it, style = Stroke(2.dp.toPx())) }
            if (sel in spec.series[s].values.indices) spec.series[s].values[sel]?.let { v ->
                drawCircle(c, 6.dp.toPx(), Offset(x(sel), y(v))); drawCircle(Holo.ground, 2.5.dp.toPx(), Offset(x(sel), y(v)))
            }
        }
    }
}

private fun DrawScope.drawPie(spec: ChartSpec, s: Int, sel: Int, plot: Plot) {
    val vals = spec.series[s].values.map { max(it ?: 0.0, 0.0) }
    val total = vals.sum()
    if (total <= 0) return
    val r = min(size.width, size.height) / 2 * 0.78f
    plot.cx = size.width / 2; plot.cy = size.height / 2; plot.r = r
    val thick = r * 0.38f
    var start = -90f
    vals.forEachIndexed { i, v ->
        val sweep = (v / total * 360).toFloat()
        val c = SERIES_COLORS[i % SERIES_COLORS.size]
        val grow = if (i == sel) thick * 0.18f else 0f
        val rr = r - thick / 2 + grow / 2
        drawArc(if (sel == -1 || sel == i) c else c.copy(alpha = 0.35f), start + 0.8f, max(sweep - 1.6f, 0.1f), false,
            Offset(plot.cx - rr, plot.cy - rr), Size(rr * 2, rr * 2), style = Stroke(thick + grow))
        start += sweep
    }
}
