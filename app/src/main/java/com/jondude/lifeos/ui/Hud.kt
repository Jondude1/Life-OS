package com.jondude.lifeos.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Corner brackets, the HUD's signature frame. */
fun Modifier.brackets(color: Color = Holo.cyanDim, len: Dp = 12.dp, width: Dp = 1.5.dp): Modifier = drawBehind {
    val l = len.toPx(); val w = width.toPx()
    fun corner(x: Float, y: Float, dx: Float, dy: Float) {
        drawLine(color, Offset(x, y), Offset(x + dx * l, y), w)
        drawLine(color, Offset(x, y), Offset(x, y + dy * l), w)
    }
    corner(0f, 0f, 1f, 1f); corner(size.width, 0f, -1f, 1f)
    corner(0f, size.height, 1f, -1f); corner(size.width, size.height, -1f, -1f)
}

/** "01 // COMPASS ───────" */
@Composable
fun SectionHeader(title: String, color: Color = Holo.cyan, index: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).background(color, CircleShape))
        Spacer(Modifier.width(8.dp))
        if (index != null) { Label("$index //", Holo.muted); Spacer(Modifier.width(6.dp)) }
        Label(title, color)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f).height(1.dp).background(Brush.horizontalGradient(listOf(color.copy(alpha = 0.6f), Color.Transparent))))
    }
}

/** The ground everything sits on: a faint grid, a slow scan line and a vignette. */
@Composable
fun HudBackground(modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "bg")
    val scan by t.animateFloat(0f, 1f, infiniteRepeatable(tween(7000, easing = LinearEasing)), label = "scan")
    Canvas(modifier.fillMaxSize()) {
        drawRect(Holo.ground)
        val step = 28.dp.toPx()
        var x = 0f
        while (x < size.width) { drawLine(Holo.cyan.copy(alpha = 0.035f), Offset(x, 0f), Offset(x, size.height), 1f); x += step }
        var y = 0f
        while (y < size.height) { drawLine(Holo.cyan.copy(alpha = 0.035f), Offset(0f, y), Offset(size.width, y), 1f); y += step }
        // brighter dots at every fourth crossing
        x = 0f
        while (x < size.width) {
            y = 0f
            while (y < size.height) { drawCircle(Holo.cyan.copy(alpha = 0.12f), 1.4f, Offset(x, y)); y += step * 4 }
            x += step * 4
        }
        val sy = scan * size.height
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Holo.cyan.copy(alpha = 0.06f), Color.Transparent), sy - 60f, sy + 60f),
            Offset(0f, sy - 60f), Size(size.width, 120f))
        drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)), center, size.maxDimension * 0.75f))
    }
}

/** Atlas's state, which drives the reactor. */
enum class CoreState { IDLE, LISTENING, THINKING, SPEAKING, WAKE }

/**
 * The arc reactor: a tick ring, counter-rotating segment rings, a voice ring and a glowing core.
 * Cyan when idle, green while listening, amber while thinking, bright while speaking.
 */
@Composable
fun ArcReactor(size: Dp, state: CoreState, level: Float, modifier: Modifier = Modifier) {
    val color = when (state) {
        CoreState.LISTENING -> Holo.green
        CoreState.THINKING -> Holo.amber
        else -> Holo.cyan
    }
    val t = rememberInfiniteTransition(label = "reactor")
    val speed = when (state) { CoreState.THINKING -> 1800; CoreState.SPEAKING, CoreState.LISTENING -> 4200; else -> 14000 }
    val spin by t.animateFloat(0f, 360f, infiniteRepeatable(tween(speed, easing = LinearEasing)), label = "spin")
    val slow by t.animateFloat(0f, 360f, infiniteRepeatable(tween(30000, easing = LinearEasing)), label = "slow")
    val pulse by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "pulse")
    val wave by t.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(900, easing = LinearEasing)), label = "wave")
    val lvl by animateFloatAsState(
        when (state) { CoreState.LISTENING -> level; CoreState.SPEAKING -> 0.55f + 0.35f * pulse; CoreState.THINKING -> 0.35f; else -> 0.12f },
        label = "lvl")
    Canvas(modifier.size(size)) {
        val r = this.size.minDimension / 2f
        val c = center
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.22f), Color.Transparent), c, r), r, c)
        // outer tick ring
        rotate(slow, c) {
            for (i in 0 until 72) {
                val a = (i * 5f) * (PI / 180f).toFloat()
                val long = i % 6 == 0
                val r1 = r * 0.97f; val r2 = r * (if (long) 0.88f else 0.92f)
                drawLine(color.copy(alpha = if (long) 0.8f else 0.35f),
                    Offset(c.x + r1 * cos(a), c.y + r1 * sin(a)), Offset(c.x + r2 * cos(a), c.y + r2 * sin(a)), if (long) 2.5f else 1.2f)
            }
        }
        // segmented ring
        ring(c, r * 0.80f, color.copy(alpha = 0.9f), spin, 6, 42f, 5f)
        ring(c, r * 0.70f, color.copy(alpha = 0.45f), -spin * 1.4f, 3, 90f, 2f)
        // voice ring: bars that move with the voice level
        val bars = 48
        for (i in 0 until bars) {
            val a = i * (2 * PI / bars).toFloat()
            val amp = (0.35f + 0.65f * ((sin(wave + i * 0.7f) + 1f) / 2f)) * lvl
            val r1 = r * 0.56f; val r2 = r1 + r * 0.12f * amp + 2f
            drawLine(color.copy(alpha = 0.75f), Offset(c.x + r1 * cos(a), c.y + r1 * sin(a)),
                Offset(c.x + r2 * cos(a), c.y + r2 * sin(a)), 3f, cap = StrokeCap.Round)
        }
        // inner triangle, like the classic reactor
        rotate(-slow * 2f, c) {
            val tr = r * 0.40f
            val p = Path().apply {
                for (k in 0 until 3) {
                    val a = (k * 120f - 90f) * (PI / 180f).toFloat()
                    val pt = Offset(c.x + tr * cos(a), c.y + tr * sin(a))
                    if (k == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y)
                }
                close()
            }
            drawPath(p, color.copy(alpha = 0.55f), style = Stroke(2f))
        }
        drawCircle(color.copy(alpha = 0.5f), r * 0.44f, c, style = Stroke(1.2f))
        val core = r * (0.20f + 0.10f * lvl + 0.03f * pulse)
        drawCircle(Brush.radialGradient(listOf(Color.White, color, color.copy(alpha = 0f)), c, core * 1.9f), core * 1.9f, c)
    }
}

private fun DrawScope.ring(c: Offset, rr: Float, color: Color, rot: Float, n: Int, sweep: Float, w: Float) {
    rotate(rot, c) {
        for (i in 0 until n) {
            drawArc(color, i * (360f / n), sweep, false, Offset(c.x - rr, c.y - rr), Size(rr * 2, rr * 2), style = Stroke(w, cap = StrokeCap.Butt))
        }
    }
}

/** A small telemetry block: label, big value, small note. */
@Composable
fun Readout(label: String, value: String, note: String = "", color: Color = Holo.cyan, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Column(
        modifier
            .background(Holo.panel.copy(alpha = 0.6f))
            .brackets(color.copy(alpha = 0.6f), 7.dp, 1.dp)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Text(label.uppercase(), color = Holo.muted, fontFamily = Holo.mono, fontSize = 9.sp, letterSpacing = 1.sp, maxLines = 1)
        Text(value.uppercase(), color = color, fontFamily = Holo.display, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1,
            lineHeight = 19.sp)
        if (note.isNotBlank()) Text(note, color = Holo.text.copy(alpha = 0.75f), fontFamily = Holo.display, fontSize = 12.sp, maxLines = 2,
            lineHeight = 14.sp)
    }
}

/** "● NEXUS ONLINE" */
@Composable
fun StatusChip(label: String, ok: Boolean?, modifier: Modifier = Modifier) {
    val c = when (ok) { true -> Holo.green; false -> Holo.red; null -> Holo.amber }
    Row(modifier.border(1.dp, c.copy(alpha = 0.35f)).padding(horizontal = 6.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(5.dp).background(c, CircleShape))
        Spacer(Modifier.width(5.dp))
        Text(label.uppercase(), color = c.copy(alpha = 0.9f), fontFamily = Holo.mono, fontSize = 9.sp, letterSpacing = 1.sp, maxLines = 1)
    }
}

/** Text that types itself out, for Atlas's newest line. */
@Composable
fun Typewriter(text: String, size: Int = 17, color: Color = Holo.text, animate: Boolean = true) {
    var shown by remember(text) { mutableIntStateOf(if (animate) 0 else text.length) }
    LaunchedEffect(text) {
        if (!animate) return@LaunchedEffect
        val stepMs = (900L / (text.length.coerceAtLeast(1))).coerceIn(4L, 18L)
        while (shown < text.length) { shown = (shown + 2).coerceAtMost(text.length); delay(stepMs) }
    }
    Body(text.take(shown) + if (shown < text.length) "▌" else "", color, size)
}

/** The bottom navigation: numbered HUD tabs. */
@Composable
fun HudNav(items: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(58.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Holo.panel)))
            .drawBehind { drawLine(Holo.cyan.copy(alpha = 0.35f), Offset(0f, 0f), Offset(size.width, 0f), 1.5f) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { i, s ->
            val on = i == selected
            Box(Modifier.weight(1f).fillMaxSize().clickable { onSelect(i) }, contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("0${i + 1}", color = if (on) Holo.cyan else Holo.muted.copy(alpha = 0.6f), fontFamily = Holo.mono, fontSize = 9.sp)
                    Text(s.uppercase(), color = if (on) Holo.cyan else Holo.muted, fontFamily = Holo.display, fontWeight = FontWeight.Bold,
                        fontSize = 14.sp, letterSpacing = 2.sp)
                    Spacer(Modifier.height(3.dp))
                    Box(Modifier.width(if (on) 34.dp else 0.dp).height(2.dp).background(Holo.cyan))
                }
            }
        }
    }
}

/** One check in the boot sequence. */
data class BootCheck(val name: String, val run: suspend () -> Boolean?)

/**
 * The start-up sequence: real system checks, typed out like a suit booting.
 * Tap to skip. Runs once per app launch.
 */
@Composable
fun BootSequence(version: String, checks: List<BootCheck>, onDone: () -> Unit) {
    val lines = remember { mutableStateListOf<Pair<String, Boolean?>>() }
    var progress by remember { mutableStateOf(0f) }
    var title by remember { mutableIntStateOf(0) }
    val head = "LIFE OS  //  ATLAS"
    LaunchedEffect(Unit) {
        while (title < head.length) { title++; delay(28) }
        checks.forEachIndexed { i, c ->
            lines += c.name to null
            val r = try { kotlinx.coroutines.withTimeoutOrNull(2500) { c.run() } } catch (e: Exception) { false }
            lines[lines.size - 1] = c.name to (r ?: false)
            progress = (i + 1f) / checks.size
            delay(120)
        }
        delay(500)
        onDone()
    }
    Box(Modifier.fillMaxSize().clickable { onDone() }) {
        HudBackground()
        Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            ArcReactor(170.dp, if (progress < 1f) CoreState.THINKING else CoreState.IDLE, 0.3f)
            Spacer(Modifier.height(22.dp))
            Text(head.take(title), color = Holo.cyan, fontFamily = Holo.display, fontWeight = FontWeight.Bold, fontSize = 26.sp, letterSpacing = 4.sp)
            Label("build $version · initializing", Holo.muted)
            Spacer(Modifier.height(18.dp))
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                lines.forEach { (n, ok) ->
                    Row {
                        Text("▸ $n", color = Holo.text.copy(alpha = 0.85f), fontFamily = Holo.mono, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Text(when (ok) { null -> "…"; true -> "ONLINE"; false -> "STANDBY" },
                            color = when (ok) { null -> Holo.amber; true -> Holo.green; false -> Holo.muted }, fontFamily = Holo.mono, fontSize = 12.sp)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth().height(3.dp).background(Holo.hairline)) {
                Box(Modifier.fillMaxWidth(progress).height(3.dp).background(Holo.cyan))
            }
            Spacer(Modifier.height(8.dp))
            Label("tap to skip", Holo.muted.copy(alpha = 0.6f))
        }
    }
}
