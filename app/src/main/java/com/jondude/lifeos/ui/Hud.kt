package com.jondude.lifeos.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Corner brackets, the HUD's signature frame (used sparingly now). */
fun Modifier.brackets(color: Color = Holo.cyanDim, len: Dp = 12.dp, width: Dp = 1.5.dp): Modifier = drawBehind {
    val l = len.toPx(); val w = width.toPx()
    fun corner(x: Float, y: Float, dx: Float, dy: Float) {
        drawLine(color, Offset(x, y), Offset(x + dx * l, y), w)
        drawLine(color, Offset(x, y), Offset(x, y + dy * l), w)
    }
    corner(0f, 0f, 1f, 1f); corner(size.width, 0f, -1f, 1f)
    corner(0f, size.height, 1f, -1f); corner(size.width, size.height, -1f, -1f)
}

/** A quiet section caption with a fading rule. */
@Composable
fun SectionHeader(title: String, color: Color = Holo.text2, index: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (index != null) { Label(index, Holo.text3); Spacer(Modifier.width(6.dp)) }
        Label(title, color)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f).height(0.5.dp).background(Brush.horizontalGradient(listOf(Holo.stroke, Color.Transparent))))
    }
}

/**
 * The ground: true black, a soft cyan light above where the reactor sits, a hint of indigo,
 * and a faint dot grid that fades out as it goes down. Calm, but it is still a suit's display.
 */
@Composable
fun HudBackground(modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "bg")
    val breathe by t.animateFloat(0.85f, 1f, infiniteRepeatable(tween(6000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breathe")
    Canvas(modifier.fillMaxSize()) {
        drawRect(Holo.ground)
        val w = size.width; val h = size.height
        drawCircle(Brush.radialGradient(listOf(Holo.cyan.copy(alpha = 0.16f * breathe), Color.Transparent),
            Offset(w * 0.5f, h * 0.16f), w * 0.85f), w * 0.85f, Offset(w * 0.5f, h * 0.16f))
        drawCircle(Brush.radialGradient(listOf(Color(0xFF5E5CE6).copy(alpha = 0.10f), Color.Transparent),
            Offset(w * 1.0f, h * 0.0f), w * 0.7f), w * 0.7f, Offset(w * 1.0f, 0f))
        val step = 22.dp.toPx()
        var y = step / 2
        while (y < h * 0.55f) {
            val a = 0.07f * (1f - y / (h * 0.55f))
            var x = step / 2
            while (x < w) { drawCircle(Color.White.copy(alpha = a), 1.1f, Offset(x, y)); x += step }
            y += step
        }
    }
}

/** Atlas's state, which drives the reactor. */
enum class CoreState { IDLE, LISTENING, THINKING, SPEAKING, WAKE }

/**
 * The arc reactor: a slow tick ring, a comet ring that sweeps, segment rings, a voice ring and a glowing core.
 * Cyan at rest, green while listening, amber while thinking, bright while speaking.
 */
@Composable
fun ArcReactor(size: Dp, state: CoreState, level: Float, modifier: Modifier = Modifier) {
    val target = when (state) {
        CoreState.LISTENING -> Holo.green
        CoreState.THINKING -> Holo.amber
        else -> Holo.cyan
    }
    val color by androidx.compose.animation.animateColorAsState(target, tween(500), label = "rc")
    val t = rememberInfiniteTransition(label = "reactor")
    val speed = when (state) { CoreState.THINKING -> 1400; CoreState.SPEAKING, CoreState.LISTENING -> 3600; else -> 9000 }
    val spin by t.animateFloat(0f, 360f, infiniteRepeatable(tween(speed, easing = LinearEasing)), label = "spin")
    val slow by t.animateFloat(0f, 360f, infiniteRepeatable(tween(40000, easing = LinearEasing)), label = "slow")
    val pulse by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse")
    val wave by t.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(900, easing = LinearEasing)), label = "wave")
    val lvl by animateFloatAsState(
        when (state) { CoreState.LISTENING -> level.coerceIn(0.15f, 1f); CoreState.SPEAKING -> 0.5f + 0.35f * pulse
            CoreState.THINKING -> 0.35f; else -> 0.10f },
        spring(stiffness = Spring.StiffnessLow), label = "lvl")
    Canvas(modifier.size(size)) {
        val r = this.size.minDimension / 2f
        val c = center
        // bloom
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.28f + 0.08f * pulse), color.copy(alpha = 0.06f), Color.Transparent), c, r), r, c)
        drawCircle(color.copy(alpha = 0.14f), r * 0.985f, c, style = Stroke(1f))
        // tick ring
        rotate(slow, c) {
            for (i in 0 until 60) {
                val a = (i * 6f) * (PI / 180f).toFloat()
                val long = i % 5 == 0
                val r1 = r * 0.93f; val r2 = r * (if (long) 0.86f else 0.895f)
                drawLine(color.copy(alpha = if (long) 0.65f else 0.22f),
                    Offset(c.x + r1 * cos(a), c.y + r1 * sin(a)), Offset(c.x + r2 * cos(a), c.y + r2 * sin(a)),
                    if (long) 2f else 1f, cap = StrokeCap.Round)
            }
        }
        // comet ring: a sweep of light chasing around
        rotate(spin, c) {
            val rr = r * 0.79f
            drawArc(Brush.sweepGradient(listOf(Color.Transparent, color.copy(alpha = 0.2f), color), c), 0f, 300f, false,
                Offset(c.x - rr, c.y - rr), Size(rr * 2, rr * 2), style = Stroke(3.5f, cap = StrokeCap.Round))
        }
        ring(c, r * 0.71f, color.copy(alpha = 0.55f), -spin * 0.7f, 6, 38f, 2.5f)
        // voice ring
        val bars = 56
        for (i in 0 until bars) {
            val a = i * (2 * PI / bars).toFloat()
            val amp = (0.35f + 0.65f * ((sin(wave + i * 0.6f) + 1f) / 2f)) * lvl
            val r1 = r * 0.56f; val r2 = r1 + r * 0.10f * amp + 1.5f
            drawLine(color.copy(alpha = 0.7f), Offset(c.x + r1 * cos(a), c.y + r1 * sin(a)),
                Offset(c.x + r2 * cos(a), c.y + r2 * sin(a)), 2.4f, cap = StrokeCap.Round)
        }
        // the classic inner triangle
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
            drawPath(p, color.copy(alpha = 0.40f), style = Stroke(1.6f))
        }
        drawCircle(color.copy(alpha = 0.35f), r * 0.45f, c, style = Stroke(1f))
        // the core: a crisp white centre, a coloured rim, then a soft halo
        val core = r * (0.15f + 0.07f * lvl + 0.02f * pulse)
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.55f), color.copy(alpha = 0f)), c, core * 2.3f), core * 2.3f, c)
        drawCircle(Brush.radialGradient(0f to Color.White, 0.55f to Color.White.copy(alpha = 0.95f), 0.8f to color, 1f to color.copy(alpha = 0.0f),
            center = c, radius = core * 1.15f), core * 1.15f, c)
    }
}

private fun DrawScope.ring(c: Offset, rr: Float, color: Color, rot: Float, n: Int, sweep: Float, w: Float) {
    rotate(rot, c) {
        for (i in 0 until n) {
            drawArc(color, i * (360f / n), sweep, false, Offset(c.x - rr, c.y - rr), Size(rr * 2, rr * 2),
                style = Stroke(w, cap = StrokeCap.Round))
        }
    }
}

/** A small readout: label, value, note. Kept for the Systems screen. */
@Composable
fun Readout(label: String, value: String, note: String = "", color: Color = Holo.cyan, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Column(
        modifier
            .background(Holo.glass, Holo.tile)
            .let { if (onClick != null) it.pressable(onClick = onClick) else it }
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Label(label)
        Text(value, color = color, fontFamily = Holo.display, fontWeight = FontWeight.Bold, fontSize = 22.sp, maxLines = 1, lineHeight = 24.sp)
        if (note.isNotBlank()) Body(note, Holo.text2, 13)
    }
}

/** "● Online" */
@Composable
fun StatusChip(label: String, ok: Boolean?, modifier: Modifier = Modifier) {
    val c = when (ok) { true -> Holo.green; false -> Holo.red; null -> Holo.amber }
    Pill(label, c, modifier, dot = true)
}

/** Text that types itself out, for Atlas's newest line. */
@Composable
fun Typewriter(text: String, size: Int = 17, color: Color = Holo.text, animate: Boolean = true) {
    var shown by remember(text) { mutableIntStateOf(if (animate) 0 else text.length) }
    LaunchedEffect(text) {
        if (!animate) return@LaunchedEffect
        val stepMs = (900L / (text.length.coerceAtLeast(1))).coerceIn(4L, 16L)
        while (shown < text.length) { shown = (shown + 2).coerceAtMost(text.length); delay(stepMs) }
    }
    Body(text.take(shown), color, size)
}

// ── Tab bar ──────────────────────────────────────────────────────────────────

enum class TabGlyph { CORE, LIFE, COMPASS, CALENDAR, GEAR }

/** A floating glass tab bar with a pill that springs to the selected tab. */
@Composable
fun TabBar(items: List<Pair<String, TabGlyph>>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    val h = rememberHaptics()
    BoxWithConstraints(
        modifier
            .padding(horizontal = 18.dp, vertical = 8.dp)
            .fillMaxWidth()
            .height(62.dp)
            .background(Holo.bar, RoundedCornerShape(31.dp))
            .border(1.dp, Holo.stroke, RoundedCornerShape(31.dp))
            .padding(5.dp),
    ) {
        val w = maxWidth / items.size
        val x by animateDpAsState(w * selected, spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow), label = "pill")
        Box(Modifier.offset(x = x).width(w).fillMaxHeight().background(Holo.cyan.copy(alpha = 0.14f), RoundedCornerShape(26.dp)))
        Row(Modifier.fillMaxSize()) {
            items.forEachIndexed { i, (name, glyph) ->
                val on = i == selected
                val tint by androidx.compose.animation.animateColorAsState(if (on) Holo.cyan else Holo.text2, label = "tab")
                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .clickable(remember { MutableInteractionSource() }, null) { if (!on) { h.tick(); onSelect(i) } },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Glyph(glyph, tint, 22.dp)
                    Spacer(Modifier.height(2.dp))
                    Text(name, color = tint, fontFamily = Holo.sans, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 10.5.sp, maxLines = 1)
                }
            }
        }
    }
}

/** The tablet's version of the tab bar: a floating rail down the left edge. */
@Composable
fun TabRail(items: List<Pair<String, TabGlyph>>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    val h = rememberHaptics()
    Column(
        modifier
            .padding(start = 14.dp, top = 14.dp, bottom = 14.dp)
            .width(84.dp)
            .fillMaxHeight()
            .background(Holo.bar, RoundedCornerShape(30.dp))
            .border(1.dp, Holo.stroke, RoundedCornerShape(30.dp))
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        items.forEachIndexed { i, (name, glyph) ->
            val on = i == selected
            val tint by androidx.compose.animation.animateColorAsState(if (on) Holo.cyan else Holo.text2, label = "rail")
            Column(
                Modifier.fillMaxWidth().height(66.dp)
                    .background(if (on) Holo.cyan.copy(alpha = 0.14f) else Color.Transparent, RoundedCornerShape(24.dp))
                    .clickable(remember { MutableInteractionSource() }, null) { if (!on) { h.tick(); onSelect(i) } },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Glyph(glyph, tint, 24.dp)
                Spacer(Modifier.height(3.dp))
                Text(name, color = tint, fontFamily = Holo.sans, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                    fontSize = 11.sp, maxLines = 1)
            }
        }
    }
}

@Composable
fun Glyph(g: TabGlyph, tint: Color, size: Dp) {
    when (g) {
        TabGlyph.CALENDAR -> Icon(Icons.Filled.DateRange, null, Modifier.size(size), tint = tint)
        TabGlyph.GEAR -> Icon(Icons.Filled.Settings, null, Modifier.size(size), tint = tint)
        TabGlyph.CORE -> Canvas(Modifier.size(size)) {
            val r = this.size.minDimension / 2f
            drawCircle(tint, r * 0.88f, center, style = Stroke(r * 0.16f))
            for (k in 0 until 3) {
                drawArc(tint, k * 120f + 20f, 80f, false, Offset(center.x - r * 0.55f, center.y - r * 0.55f),
                    Size(r * 1.1f, r * 1.1f), style = Stroke(r * 0.14f, cap = StrokeCap.Round))
            }
            drawCircle(tint, r * 0.24f, center)
        }
        TabGlyph.LIFE -> Canvas(Modifier.size(size)) {
            // A life wheel: the areas of life as spokes, with a filled balance shape.
            val r = this.size.minDimension / 2f
            val c = center
            drawCircle(tint, r * 0.88f, c, style = Stroke(r * 0.16f))
            val vals = listOf(0.62f, 0.4f, 0.7f, 0.5f, 0.66f, 0.36f)
            val shape = Path()
            vals.forEachIndexed { i, v ->
                val a = Math.toRadians(-90.0 + 60.0 * i)
                val x = c.x + (r * v * kotlin.math.cos(a)).toFloat(); val y = c.y + (r * v * kotlin.math.sin(a)).toFloat()
                if (i == 0) shape.moveTo(x, y) else shape.lineTo(x, y)
            }
            shape.close()
            drawPath(shape, tint.copy(alpha = 0.45f))
            drawPath(shape, tint, style = Stroke(r * 0.12f, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        }
        TabGlyph.COMPASS -> Canvas(Modifier.size(size)) {
            val r = this.size.minDimension / 2f
            val c = center
            drawCircle(tint, r * 0.88f, c, style = Stroke(r * 0.16f))
            rotate(40f, c) {
                val up = Path().apply { moveTo(c.x, c.y - r * 0.58f); lineTo(c.x + r * 0.2f, c.y); lineTo(c.x - r * 0.2f, c.y); close() }
                val dn = Path().apply { moveTo(c.x, c.y + r * 0.58f); lineTo(c.x + r * 0.2f, c.y); lineTo(c.x - r * 0.2f, c.y); close() }
                drawPath(up, tint)
                drawPath(dn, tint.copy(alpha = 0.45f))
            }
        }
    }
}

// ── Boot ─────────────────────────────────────────────────────────────────────

/** One check in the boot sequence. */
data class BootCheck(val name: String, val run: suspend () -> Boolean?)

/**
 * The start-up sequence: the reactor lights, then real system checks come online one by one.
 * Tap anywhere to skip. Runs once per app launch.
 */
@Composable
fun BootSequence(version: String, checks: List<BootCheck>, onDone: () -> Unit) {
    val lines = remember { mutableStateListOf<Pair<String, Boolean?>>() }
    var progress by remember { mutableStateOf(0f) }
    val shownProgress by animateFloatAsState(progress, tween(350), label = "boot")
    val intro = remember { Animatable(0f) }
    val h = rememberHaptics()
    LaunchedEffect(Unit) {
        intro.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
        checks.forEachIndexed { i, c ->
            lines += c.name to null
            val r = try { kotlinx.coroutines.withTimeoutOrNull(2500) { c.run() } } catch (e: Exception) { false }
            lines[lines.size - 1] = c.name to (r ?: false)
            progress = (i + 1f) / checks.size
            delay(110)
        }
        delay(450)
        h.confirm()
        onDone()
    }
    Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) { onDone() }) {
        HudBackground()
        Column(Modifier.fillMaxSize().padding(horizontal = 40.dp), verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.graphicsLayer {
                val s = 0.7f + 0.3f * intro.value
                scaleX = s; scaleY = s; alpha = intro.value
            }) {
                ArcReactor(190.dp, if (progress < 1f) CoreState.THINKING else CoreState.IDLE, 0.3f)
            }
            Spacer(Modifier.height(26.dp))
            Text("ATLAS", color = Holo.text.copy(alpha = intro.value), fontFamily = Holo.display, fontWeight = FontWeight.Bold,
                fontSize = 40.sp, letterSpacing = 12.sp)
            Text("Life OS $version", color = Holo.text3, fontFamily = Holo.sans, fontSize = 13.sp)
            Spacer(Modifier.height(28.dp))
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                lines.forEach { (n, ok) ->
                    AnimatedVisibility(remember { androidx.compose.animation.core.MutableTransitionState(false).apply { targetState = true } },
                        enter = fadeIn() + slideInVertically { it / 2 }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(n.lowercase().replaceFirstChar { it.uppercase() }, color = Holo.text2, fontFamily = Holo.sans,
                                fontSize = 14.sp, modifier = Modifier.weight(1f))
                            Text(when (ok) { null -> "…"; true -> "Online"; false -> "Standby" },
                                color = when (ok) { null -> Holo.amber; true -> Holo.green; false -> Holo.text3 },
                                fontFamily = Holo.sans, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(22.dp))
            Box(Modifier.fillMaxWidth().height(4.dp).background(Holo.fill, CircleShape)) {
                Box(Modifier.fillMaxWidth(shownProgress).height(4.dp).background(
                    Brush.horizontalGradient(listOf(Holo.cyan.copy(alpha = 0.5f), Holo.cyan)), CircleShape))
            }
            Spacer(Modifier.height(10.dp))
            Text("Tap to skip", color = Holo.text3, fontFamily = Holo.sans, fontSize = 12.sp)
        }
    }
}
