package com.jondude.lifeos.ui.made

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.jondude.lifeos.make.Clip
import com.jondude.lifeos.make.Geo
import com.jondude.lifeos.make.Made
import com.jondude.lifeos.make.Mesh
import com.jondude.lifeos.make.Specs
import com.jondude.lifeos.make.Units
import com.jondude.lifeos.make.Workshop
import com.jondude.lifeos.ui.Body
import com.jondude.lifeos.ui.Hairline
import com.jondude.lifeos.ui.Holo
import com.jondude.lifeos.ui.HoloButton
import com.jondude.lifeos.ui.Label
import com.jondude.lifeos.ui.Segmented
import com.jondude.lifeos.ui.SwitchRow
import com.jondude.lifeos.ui.pressable
import com.jondude.lifeos.ui.rememberHaptics
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

fun niceStep(raw: Float): Float {
    if (raw <= 0f) return 1f
    val mag = 10f.pow(floor(log10(raw)))
    return listOf(1f, 2f, 5f, 10f).map { it * mag }.first { it >= raw }
}

/** A point picked on the model, and whether it snapped to a corner. */
data class MPoint(val x: Float, val y: Float, val z: Float, val snapped: Boolean)

private enum class Tool { ORBIT, MEASURE, CUT }

/**
 * Model space: the model on a floor grid, which you orbit with one finger, pan and pinch with two, and
 * double-tap to reset. Measure picks two points on the surface (snapping to corners) and gives the distance;
 * Cut slices along X, Y or Z and shows the cut faces in amber. Parts can be hidden one by one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelView(m: Made, gl: Boolean, header: @Composable () -> Unit, askBar: @Composable () -> Unit) {
    val spec = remember(m.spec) { Specs.model(m.specJson) }
    val mesh = remember(m.spec) { try { Geo.build(spec, Workshop.dir) } catch (_: Exception) { Mesh(emptyList()) } }
    val scene = remember(m.spec) { ModelScene(mesh, spec.units) }
    var frame by remember { mutableIntStateOf(0) }
    fun commit() { scene.commit(); frame++ }

    var tool by remember { mutableStateOf(Tool.ORBIT) }
    val points = remember(m.spec) { mutableStateListOf<MPoint>() }
    var snap by remember { mutableStateOf(true) }
    var cutOn by remember { mutableStateOf(false) }
    var cutAxis by remember { mutableIntStateOf(2) }
    var cutAt by remember { mutableFloatStateOf(0.5f) }
    var cutFlip by remember { mutableStateOf(false) }
    var dims by remember { mutableStateOf(true) }
    var partsOpen by remember { mutableStateOf(false) }
    var hidden by remember(m.spec) { mutableStateOf(emptySet<Int>()) }
    var picked by remember(m.spec) { mutableIntStateOf(-1) }
    var viewName by remember { mutableIntStateOf(0) }
    val h = rememberHaptics()
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val ctx = LocalContext.current

    fun applyCut() {
        scene.clip = if (!cutOn) null else {
            val lo = mesh.min[cutAxis]; val hi = mesh.max[cutAxis]
            val c = lo + (hi - lo) * cutAt
            val s = if (cutFlip) -1f else 1f
            val n = FloatArray(3).also { it[cutAxis] = s }
            Clip(n[0], n[1], n[2], -s * c)
        }
        commit()
    }
    LaunchedEffect(cutOn, cutAxis, cutAt, cutFlip) { applyCut() }
    LaunchedEffect(hidden, picked) { scene.hidden = hidden; scene.highlight = picked; commit() }

    fun tap(x: Float, y: Float) {
        val r = scene.cam.ray(x, y)
        val hit = Geo.pick(mesh, hidden, r[0], r[1], r[2], r[3], r[4], r[5], scene.clip)
        if (tool == Tool.MEASURE) {
            if (hit == null) return
            var p = MPoint(hit.x, hit.y, hit.z, false)
            if (snap) {
                // Snap to the nearest corner of the triangle that was hit, if it's under the finger.
                val part = mesh.parts[hit.part].pos
                val vp = scene.cam.viewProj()
                val near = with(density) { 26.dp.toPx() }
                var best = near
                for (k in 0..2) {
                    val i = hit.tri * 9 + k * 3
                    val s = scene.cam.project(part[i], part[i + 1], part[i + 2], vp) ?: continue
                    val d = sqrt((s[0] - x) * (s[0] - x) + (s[1] - y) * (s[1] - y))
                    if (d < best) { best = d; p = MPoint(part[i], part[i + 1], part[i + 2], true) }
                }
            }
            if (points.size >= 12) repeat(2) { points.removeAt(0) }
            points += p
            h.tick()
        } else {
            picked = if (hit == null || hit.part == picked) -1 else hit.part
        }
        commit()
    }

    Box(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wPx = with(density) { maxWidth.toPx() }; val hPx = with(density) { maxHeight.toPx() }
            LaunchedEffect(wPx, hPx) { scene.cam.width = wPx; scene.cam.height = hPx; scene.cam.fit(mesh); viewName = 0; commit() }
            if (gl) AndroidView(factory = { modelSurface(it, scene).also { scene.commit() } }, modifier = Modifier.fillMaxSize())
            else SoftModel(scene, frame, Modifier.fillMaxSize())

            // Gestures and everything drawn over the model: dimensions, measurements, the axis gizmo.
            Canvas(Modifier.fillMaxSize().pointerInput(scene, tool) {
                var lastTap = 0L
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val t0 = System.currentTimeMillis()
                    var moved = false; var multi = false
                    var total = 0f
                    var prevCount = 1
                    var prevC = down.position; var prevSpan = 0f
                    while (true) {
                        val ev = awaitPointerEvent()
                        val pressed = ev.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
                        if (pressed.size >= 2) {
                            multi = true
                            val c = Offset(pressed.map { it.position.x }.average().toFloat(), pressed.map { it.position.y }.average().toFloat())
                            val span = pressed.map { (it.position - c).getDistance() }.average().toFloat()
                            if (prevCount == pressed.size && prevSpan > 0f) {
                                scene.cam.pan(c.x - prevC.x, c.y - prevC.y)
                                if (span > 0f) scene.cam.zoom(span / prevSpan)
                            }
                            prevC = c; prevSpan = span
                        } else if (!multi) {
                            val ch = pressed[0]
                            val d = ch.position - ch.previousPosition
                            total += d.getDistance()
                            if (total > viewConfiguration.touchSlop) moved = true
                            if (moved) scene.cam.orbit(d.x, d.y)
                        }
                        prevCount = pressed.size
                        ev.changes.forEach { it.consume() }
                        if (moved || multi) commit()
                    }
                    val now = System.currentTimeMillis()
                    if (!moved && !multi && now - t0 < 400) {
                        if (now - lastTap < 300 && tool != Tool.MEASURE) { scene.cam.fit(mesh); viewName = 0; commit(); lastTap = 0 }
                        else { lastTap = now; tap(down.position.x, down.position.y) }
                    }
                }
            }) {
                frame.let { }
                val vp = scene.cam.viewProj()
                if (dims && mesh.parts.isNotEmpty()) drawDims(scene, vp, measurer)
                drawMeasures(scene, vp, points, measurer)
                drawGizmo(scene)
            }
        }

        // Top: header, ask bar, readouts.
        Column(Modifier.fillMaxWidth().statusBarsPadding()) {
            header()
            askBar()
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mesh.parts.isNotEmpty()) Chip("${Units.short(mesh.size(0).toDouble(), spec.units)} × ${Units.short(mesh.size(1).toDouble(), spec.units)} × " +
                    "${Units.short(mesh.size(2).toDouble(), spec.units)} ${spec.units}", Holo.cyan)
                if (cutOn) Chip("Cut ${"XYZ"[cutAxis]}", Holo.amber)
                if (picked >= 0) mesh.parts.getOrNull(picked)?.let { Chip(it.name, Holo.text) }
            }
        }

        // Bottom: the tool panel and the toolbar.
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AnimatedVisibility(tool == Tool.MEASURE, enter = fadeIn() + slideInVertically { it / 3 }, exit = fadeOut() + slideOutVertically { it / 3 }) {
                MeasurePanel(points, spec.units, snap, { snap = it; h.tick() }) { points.clear(); commit() }
            }
            AnimatedVisibility(tool == Tool.CUT, enter = fadeIn() + slideInVertically { it / 3 }, exit = fadeOut() + slideOutVertically { it / 3 }) {
                CutPanel(mesh, spec.units, cutOn, cutAxis, cutAt, cutFlip,
                    onOn = { cutOn = it }, onAxis = { cutAxis = it; cutOn = true }, onAt = { cutAt = it; cutOn = true }, onFlip = { cutFlip = !cutFlip })
            }
            Toolbar(tool, onTool = { t -> tool = t; if (t == Tool.CUT) cutOn = true },
                onView = {
                    viewName = (viewName + 1) % 4
                    scene.cam.preset(listOf("iso", "front", "side", "top")[viewName]); commit()
                },
                viewLabel = listOf("3D", "Front", "Side", "Top")[viewName],
                dims = dims, onDims = { dims = !dims; commit() },
                onParts = { partsOpen = true })
        }
    }

    if (partsOpen) {
        ModalBottomSheet(onDismissRequest = { partsOpen = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
            containerColor = Holo.bar, contentColor = Holo.text) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Body("${mesh.parts.size} part${if (mesh.parts.size == 1) "" else "s"} · ${mesh.triCount} triangles", Holo.text2, 14, Modifier.weight(1f))
                    if (hidden.isNotEmpty()) HoloButton("Show all", color = Holo.muted) { hidden = emptySet() }
                }
                LazyColumn(Modifier.height(min(360, 64 * mesh.parts.size + 8).dp)) {
                    itemsIndexed(mesh.parts) { i, p ->
                        val ps = spec.parts.getOrNull(i)
                        Row(Modifier.fillMaxWidth().pressable(scaleTo = 0.98f) { picked = if (picked == i) -1 else i }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(14.dp).background(Color(p.color or 0xFF000000.toInt()), CircleShape))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Body(p.name, if (i == picked) Holo.cyan else Holo.text, 16, weight = FontWeight.Medium)
                                if (ps != null) Body("${ps.shape} · ${ps.size.joinToString(" × ") { Units.short(it, spec.units) }} ${spec.units}", Holo.text2, 13)
                            }
                            SwitchRowMini(i !in hidden) { on -> hidden = if (on) hidden - i else hidden + i }
                        }
                    }
                }
                HoloButton("Export STL", color = Holo.cyan, filled = true, modifier = Modifier.fillMaxWidth()) {
                    try { Workshop.share(ctx, m, hidden) } catch (_: Exception) {}
                }
            }
        }
    }
}

@Composable
private fun SwitchRowMini(on: Boolean, onChange: (Boolean) -> Unit) {
    androidx.compose.material3.Switch(on, onChange, colors = androidx.compose.material3.SwitchDefaults.colors(
        checkedThumbColor = Color.White, checkedTrackColor = Holo.green, checkedBorderColor = Color.Transparent,
        uncheckedThumbColor = Color.White, uncheckedTrackColor = Color(0x3DFFFFFF), uncheckedBorderColor = Color.Transparent))
}

@Composable
private fun Chip(text: String, color: Color) {
    Box(Modifier.background(Color(0xB3101418), Holo.capsule).border(1.dp, color.copy(alpha = 0.3f), Holo.capsule)
        .padding(horizontal = 10.dp, vertical = 5.dp)) {
        Text(text, color = color, fontFamily = Holo.mono, fontSize = 12.sp, maxLines = 1)
    }
}

@Composable
private fun Toolbar(tool: Tool, onTool: (Tool) -> Unit, onView: () -> Unit, viewLabel: String, dims: Boolean, onDims: () -> Unit, onParts: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(Holo.bar, Holo.capsule).border(1.dp, Holo.stroke, Holo.capsule).padding(5.dp),
        verticalAlignment = Alignment.CenterVertically) {
        listOf(Tool.ORBIT to "Orbit", Tool.MEASURE to "Measure", Tool.CUT to "Cut").forEach { (t, label) ->
            val on = tool == t
            val c = when (t) { Tool.MEASURE -> Holo.yellow; Tool.CUT -> Holo.amber; else -> Holo.cyan }
            Box(Modifier.weight(1f).pressable { onTool(t) }.background(if (on) c.copy(alpha = 0.2f) else Color.Transparent, Holo.capsule)
                .padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                Text(label, color = if (on) c else Holo.text2, fontFamily = Holo.sans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
        }
        Box(Modifier.width(1.dp).height(22.dp).background(Holo.stroke))
        Spacer(Modifier.width(4.dp))
        GlassText(viewLabel.take(5), size = 40.dp) { onView() }
        Spacer(Modifier.width(4.dp))
        GlassText("⟷", active = dims, color = Holo.cyan, size = 40.dp) { onDims() }
        Spacer(Modifier.width(4.dp))
        GlassText("☰", size = 40.dp) { onParts() }
    }
}

@Composable
private fun Panel(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Holo.bar, RoundedCornerShape(22.dp)).border(1.dp, Holo.stroke, RoundedCornerShape(22.dp))
        .padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

private fun dist(a: MPoint, b: MPoint) = sqrt((a.x - b.x) * (a.x - b.x) + (a.y - b.y) * (a.y - b.y) + (a.z - b.z) * (a.z - b.z)).toDouble()

@Composable
private fun MeasurePanel(points: List<MPoint>, units: String, snap: Boolean, onSnap: (Boolean) -> Unit, onClear: () -> Unit) {
    Panel {
        val pairs = points.size / 2
        if (points.size >= 2) {
            val a = points[pairs * 2 - 2]; val b = points[pairs * 2 - 1]
            Label("Distance", Holo.yellow)
            Text(Units.length(dist(a, b), units), color = Holo.text, fontFamily = Holo.display, fontWeight = FontWeight.Bold, fontSize = 28.sp)
            Body("ΔX ${Units.short(abs(b.x - a.x).toDouble(), units)}   ΔY ${Units.short(abs(b.y - a.y).toDouble(), units)}   " +
                "ΔZ ${Units.short(abs(b.z - a.z).toDouble(), units)} $units", Holo.text2, 13)
        } else {
            Label("Measure", Holo.yellow)
            Body(if (points.size == 1) "Now tap the second point." else "Tap two points on the model.", size = 16)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { SwitchRow("Snap to corners", null, snap, onSnap) }
            if (points.isNotEmpty()) { Spacer(Modifier.width(8.dp)); HoloButton("Clear", color = Holo.muted) { onClear() } }
        }
    }
}

@Composable
private fun CutPanel(mesh: Mesh, units: String, on: Boolean, axis: Int, at: Float, flip: Boolean,
                     onOn: (Boolean) -> Unit, onAxis: (Int) -> Unit, onAt: (Float) -> Unit, onFlip: () -> Unit) {
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Label("Cutaway", Holo.amber)
                val pos = mesh.min[axis] + (mesh.max[axis] - mesh.min[axis]) * at
                Body(if (on) "${"XYZ"[axis]} at ${Units.short(pos.toDouble(), units)} $units" else "Off", size = 16)
            }
            HoloButton("Flip", color = Holo.muted) { onFlip() }
            Spacer(Modifier.width(8.dp))
            HoloButton(if (on) "Off" else "On", color = Holo.amber, filled = !on) { onOn(!on) }
        }
        Segmented(listOf("X", "Y", "Z"), axis, Modifier.fillMaxWidth()) { onAxis(it) }
        Slider(at, { onAt(it) }, colors = SliderDefaults.colors(thumbColor = Holo.amber, activeTrackColor = Holo.amber,
            inactiveTrackColor = Color(0x33FFFFFF)))
    }
}

// ---------- Overlay drawing ----------

private fun DrawScope.label(measurer: TextMeasurer, text: String, at: Offset, color: Color, bg: Color = Color(0xD9000000)) {
    val tl = measurer.measure(text, TextStyle(color = color, fontSize = 11.sp, fontFamily = Holo.mono, fontWeight = FontWeight.Bold))
    val pad = 5.dp.toPx()
    val tlx = (at.x - tl.size.width / 2).coerceIn(pad, size.width - tl.size.width - pad)
    val tly = (at.y - tl.size.height / 2).coerceIn(pad, size.height - tl.size.height - pad)
    drawRoundRect(bg, Offset(tlx - pad, tly - pad / 2), Size(tl.size.width + pad * 2, tl.size.height + pad),
        androidx.compose.ui.geometry.CornerRadius(pad * 2))
    drawText(tl, topLeft = Offset(tlx, tly))
}

private fun DrawScope.drawDims(scene: ModelScene, vp: FloatArray, measurer: TextMeasurer) {
    val mn = scene.mesh.min; val mx = scene.mesh.max
    val cam = scene.cam
    // Three edges of the box from the corner nearest the viewer's lower left.
    val e = cam.eye()
    val x0 = if (e[0] > (mn[0] + mx[0]) / 2) mx[0] else mn[0]
    val y0 = if (e[1] > (mn[1] + mx[1]) / 2) mx[1] else mn[1]
    val z0 = mn[2]
    val ox = if (x0 == mn[0]) mx[0] else mn[0]; val oy = if (y0 == mn[1]) mx[1] else mn[1]
    val c = Holo.cyan.copy(alpha = 0.75f)
    val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
    fun edge(a: FloatArray, b: FloatArray, len: Float, name: String) {
        val pa = cam.project(a[0], a[1], a[2], vp) ?: return
        val pb = cam.project(b[0], b[1], b[2], vp) ?: return
        drawLine(c, Offset(pa[0], pa[1]), Offset(pb[0], pb[1]), 1.5.dp.toPx(), pathEffect = dash)
        drawCircle(c, 2.5.dp.toPx(), Offset(pa[0], pa[1])); drawCircle(c, 2.5.dp.toPx(), Offset(pb[0], pb[1]))
        label(measurer, "$name ${Units.short(len.toDouble(), scene.units)}", Offset((pa[0] + pb[0]) / 2, (pa[1] + pb[1]) / 2), Holo.cyan)
    }
    edge(floatArrayOf(x0, y0, z0), floatArrayOf(ox, y0, z0), mx[0] - mn[0], "W")
    edge(floatArrayOf(x0, y0, z0), floatArrayOf(x0, oy, z0), mx[1] - mn[1], "D")
    edge(floatArrayOf(x0, y0, z0), floatArrayOf(x0, y0, mx[2]), mx[2] - mn[2], "H")
}

private fun DrawScope.drawMeasures(scene: ModelScene, vp: FloatArray, points: List<MPoint>, measurer: TextMeasurer) {
    val cam = scene.cam
    val c = Holo.yellow
    points.forEachIndexed { i, p ->
        val s = cam.project(p.x, p.y, p.z, vp) ?: return@forEachIndexed
        val o = Offset(s[0], s[1])
        drawCircle(Color.Black, 7.dp.toPx(), o)
        drawCircle(c, 5.dp.toPx(), o, style = if (p.snapped) androidx.compose.ui.graphics.drawscope.Fill else Stroke(2.dp.toPx()))
        if (i % 2 == 1) {
            val a = points[i - 1]
            val sa = cam.project(a.x, a.y, a.z, vp) ?: return@forEachIndexed
            val oa = Offset(sa[0], sa[1])
            drawLine(Color.Black, oa, o, 4.dp.toPx(), cap = StrokeCap.Round)
            drawLine(c, oa, o, 2.dp.toPx(), cap = StrokeCap.Round)
            label(measurer, Units.length(dist(a, p), scene.units).substringBefore(" ·"), Offset((oa.x + o.x) / 2, (oa.y + o.y) / 2 - 14.dp.toPx()), c)
        }
    }
}

private fun DrawScope.drawGizmo(scene: ModelScene) {
    val v = scene.cam.view()
    val centre = Offset(36.dp.toPx(), size.height - 150.dp.toPx())
    val len = 20.dp.toPx()
    val axes = listOf(Triple(0, Holo.red, "X"), Triple(1, Holo.green, "Y"), Triple(2, Color(0xFF0A84FF), "Z"))
    // Draw the axis pointing away first so the near ones sit on top.
    axes.sortedBy { (k, _, _) -> v[k * 4 + 2] }.forEach { (k, col, _) ->
        val dx = v[k * 4] * len; val dy = -v[k * 4 + 1] * len
        drawLine(col, centre, centre + Offset(dx, dy), 2.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(col, 4.dp.toPx(), centre + Offset(dx, dy))
    }
    drawCircle(Color(0x66FFFFFF), 2.dp.toPx(), centre)
}

// ---------- Software renderer (screenshots, and a fallback) ----------

private class SoftTri(val pts: FloatArray, val nx: Float, val ny: Float, val nz: Float, val color: Int, val part: Int)

/** Paints the model with flat-shaded triangles sorted back to front. Slower than GL but needs no GPU. */
@Composable
fun SoftModel(scene: ModelScene, frame: Int, modifier: Modifier) {
    val tris = remember(scene) {
        val list = ArrayList<SoftTri>()
        scene.mesh.parts.forEachIndexed { pi, p ->
            var i = 0
            while (i < p.pos.size) {
                val a = p.pos
                val n = Geo.normal(doubleArrayOf(a[i].toDouble(), a[i + 1].toDouble(), a[i + 2].toDouble()),
                    doubleArrayOf(a[i + 3].toDouble(), a[i + 4].toDouble(), a[i + 5].toDouble()),
                    doubleArrayOf(a[i + 6].toDouble(), a[i + 7].toDouble(), a[i + 8].toDouble()))
                list += SoftTri(a.copyOfRange(i, i + 9), n[0].toFloat(), n[1].toFloat(), n[2].toFloat(), p.color, pi)
                i += 9
            }
        }
        list
    }
    Canvas(modifier.background(Color(0xFF030405))) {
        frame.let { }
        val cam = scene.cam
        val vp = cam.viewProj()
        val eye = cam.eye()
        val clip = scene.clip
        // Floor grid.
        val step = niceStep(scene.mesh.radius * 2 / 8)
        val c = scene.mesh.center; val ext = scene.mesh.radius * 1.8f; val z = scene.mesh.min[2]
        val x0 = floor((c[0] - ext) / step) * step; val x1 = ceil((c[0] + ext) / step) * step
        val y0 = floor((c[1] - ext) / step) * step; val y1 = ceil((c[1] + ext) / step) * step
        var g = x0
        while (g <= x1 + step / 2) {
            val a = cam.project(g, y0, z, vp); val b = cam.project(g, y1, z, vp)
            if (a != null && b != null) drawLine(Holo.cyan.copy(alpha = if (Math.round(g / step) % 5 == 0) 0.16f else 0.07f), Offset(a[0], a[1]), Offset(b[0], b[1]), 1f)
            g += step
        }
        g = y0
        while (g <= y1 + step / 2) {
            val a = cam.project(x0, g, z, vp); val b = cam.project(x1, g, z, vp)
            if (a != null && b != null) drawLine(Holo.cyan.copy(alpha = if (Math.round(g / step) % 5 == 0) 0.16f else 0.07f), Offset(a[0], a[1]), Offset(b[0], b[1]), 1f)
            g += step
        }
        val l1 = floatArrayOf(0.45f, -0.55f, 0.85f).let { v -> val l = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]); floatArrayOf(v[0] / l, v[1] / l, v[2] / l) }
        val drawn = ArrayList<Pair<Float, () -> Unit>>(tris.size)
        for (t in tris) {
            if (t.part in scene.hidden) continue
            val p = t.pts
            if (clip != null && clip.cuts(p[0], p[1], p[2]) && clip.cuts(p[3], p[4], p[5]) && clip.cuts(p[6], p[7], p[8])) continue
            val s0 = cam.project(p[0], p[1], p[2], vp) ?: continue
            val s1 = cam.project(p[3], p[4], p[5], vp) ?: continue
            val s2 = cam.project(p[6], p[7], p[8], vp) ?: continue
            val cx = (p[0] + p[3] + p[6]) / 3; val cy = (p[1] + p[4] + p[7]) / 3; val cz = (p[2] + p[5] + p[8]) / 3
            val front = t.nx * (eye[0] - cx) + t.ny * (eye[1] - cy) + t.nz * (eye[2] - cz) > 0
            val col: Color = if (!front && clip != null) Color(0xFFFF9F0A) else {
                val s = if (front) 1f else -1f
                val d = max(0f, (t.nx * l1[0] + t.ny * l1[1] + t.nz * l1[2]) * s) * 0.72f + 0.3f
                val glow = if (t.part == scene.highlight) 0.25f else 0f
                Color(min(1f, ((t.color shr 16) and 0xFF) / 255f * d + glow * 0.24f), min(1f, ((t.color shr 8) and 0xFF) / 255f * d + glow * 0.86f),
                    min(1f, (t.color and 0xFF) / 255f * d + glow))
            }
            val depth = (s0[2] + s1[2] + s2[2]) / 3
            drawn += depth to {
                val path = Path().apply { moveTo(s0[0], s0[1]); lineTo(s1[0], s1[1]); lineTo(s2[0], s2[1]); close() }
                drawPath(path, col)
                drawPath(path, col, style = Stroke(0.8f))
            }
        }
        drawn.sortByDescending { it.first }
        drawn.forEach { it.second() }
    }
}
