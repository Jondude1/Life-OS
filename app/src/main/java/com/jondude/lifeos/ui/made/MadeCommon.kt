package com.jondude.lifeos.ui.made

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jondude.lifeos.make.Kind
import com.jondude.lifeos.make.Made
import com.jondude.lifeos.ui.Body
import com.jondude.lifeos.ui.Holo
import com.jondude.lifeos.ui.pressable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun kindColor(kind: String): Color = when (kind) {
    Kind.SHEET -> Holo.green
    Kind.MODEL -> Holo.cyan
    Kind.CHART -> Holo.purple
    Kind.CHECKLIST -> Holo.amber
    Kind.PAGE -> Holo.yellow
    Kind.FACE -> Holo.cyan
    else -> Color(0xFFB8C4CE)
}

/** A small drawn mark for each kind: a grid, a cube, bars, a tick, brackets, lines. */
@Composable
fun KindGlyph(kind: String, color: Color = kindColor(kind), size: Dp = 18.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width; val h = this.size.height
        val s = Stroke(width = w * 0.09f, cap = StrokeCap.Round)
        when (kind) {
            Kind.SHEET -> {
                drawRoundRect(color, Offset(w * .1f, h * .14f), Size(w * .8f, h * .72f), CornerRadius(w * .12f), style = s)
                drawLine(color, Offset(w * .1f, h * .4f), Offset(w * .9f, h * .4f), s.width)
                drawLine(color, Offset(w * .1f, h * .62f), Offset(w * .9f, h * .62f), s.width)
                drawLine(color, Offset(w * .42f, h * .14f), Offset(w * .42f, h * .86f), s.width)
            }
            Kind.MODEL -> {
                val p = Path().apply {
                    moveTo(w * .5f, h * .08f); lineTo(w * .9f, h * .3f); lineTo(w * .9f, h * .72f); lineTo(w * .5f, h * .94f)
                    lineTo(w * .1f, h * .72f); lineTo(w * .1f, h * .3f); close()
                }
                drawPath(p, color, style = s)
                drawLine(color, Offset(w * .1f, h * .3f), Offset(w * .5f, h * .52f), s.width)
                drawLine(color, Offset(w * .9f, h * .3f), Offset(w * .5f, h * .52f), s.width)
                drawLine(color, Offset(w * .5f, h * .52f), Offset(w * .5f, h * .94f), s.width)
            }
            Kind.CHART -> {
                listOf(.25f to .55f, .5f to .3f, .75f to .45f).forEach { (x, top) ->
                    drawLine(color, Offset(w * x, h * .86f), Offset(w * x, h * top), w * .14f, StrokeCap.Round)
                }
            }
            Kind.CHECKLIST -> {
                drawRoundRect(color, Offset(w * .12f, h * .12f), Size(w * .76f, h * .76f), CornerRadius(w * .2f), style = s)
                val p = Path().apply { moveTo(w * .3f, h * .52f); lineTo(w * .45f, h * .66f); lineTo(w * .72f, h * .36f) }
                drawPath(p, color, style = s)
            }
            Kind.FACE -> {
                drawRoundRect(color, Offset(w * .12f, h * .12f), Size(w * .34f, h * .34f), CornerRadius(w * .1f), style = s)
                drawRoundRect(color, Offset(w * .54f, h * .12f), Size(w * .34f, h * .34f), CornerRadius(w * .1f), style = s)
                drawRoundRect(color, Offset(w * .12f, h * .54f), Size(w * .76f, h * .34f), CornerRadius(w * .1f), style = s)
            }
            Kind.PAGE -> {
                val l = Path().apply { moveTo(w * .36f, h * .26f); lineTo(w * .12f, h * .5f); lineTo(w * .36f, h * .74f) }
                val r = Path().apply { moveTo(w * .64f, h * .26f); lineTo(w * .88f, h * .5f); lineTo(w * .64f, h * .74f) }
                drawPath(l, color, style = s); drawPath(r, color, style = s)
                drawLine(color, Offset(w * .56f, h * .2f), Offset(w * .44f, h * .8f), s.width)
            }
            else -> {
                listOf(.24f to .86f, .44f to .86f, .64f to .86f, .84f to .56f).forEach { (y, x) ->
                    drawLine(color, Offset(w * .14f, h * y), Offset(w * x, h * y), s.width)
                }
            }
        }
    }
}

/** A round glass button with an icon. */
@Composable
fun GlassIcon(icon: ImageVector, desc: String, tint: Color = Holo.text, size: Dp = 40.dp, onClick: () -> Unit) {
    Box(
        Modifier.size(size).pressable(scaleTo = 0.9f) { onClick() }
            .background(Color(0x99141A20), CircleShape).border(1.dp, Holo.stroke, CircleShape),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc, tint = tint, modifier = Modifier.size(size * 0.5f)) }
}

/** A round glass button with a text mark (for tools that have no stock icon). */
@Composable
fun GlassText(text: String, active: Boolean = false, color: Color = Holo.cyan, size: Dp = 40.dp, onClick: () -> Unit) {
    Box(
        Modifier.size(size).pressable(scaleTo = 0.9f) { onClick() }
            .background(if (active) color.copy(alpha = 0.22f) else Color(0x99141A20), CircleShape)
            .border(1.dp, if (active) color.copy(alpha = 0.6f) else Holo.stroke, CircleShape),
        contentAlignment = Alignment.Center,
    ) { Body(text, if (active) color else Holo.text, 14, weight = FontWeight.SemiBold) }
}

fun whenMade(ms: Long): String {
    val now = System.currentTimeMillis()
    val mins = (now - ms) / 60_000
    return when {
        mins < 1 -> "just now"
        mins < 60 -> "${mins}m ago"
        mins < 24 * 60 -> "${mins / 60}h ago"
        mins < 6 * 24 * 60 -> SimpleDateFormat("EEE", Locale.US).format(Date(ms))
        else -> SimpleDateFormat("MMM d", Locale.US).format(Date(ms))
    }
}

/** One row in the Made library or on Core: the kind's mark, the title, what it is and when. */
@Composable
fun MadeRow(m: Made, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    Row(modifier.fillMaxWidth().pressable(scaleTo = 0.98f) { onOpen() }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).background(kindColor(m.kind).copy(alpha = 0.14f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center) { KindGlyph(m.kind, size = 20.dp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Body(m.title, size = 16, weight = FontWeight.Medium)
            Body("${Kind.noun(m.kind).replaceFirstChar { it.uppercase() }} · ${m.summary}", Holo.text2, 13)
        }
        Body(whenMade(m.updated), Holo.text3, 12)
    }
}

/** Fills the bottom of a scrolling viewer so the last row clears the home indicator. */
@Composable
fun BottomSpace() = Spacer(Modifier.fillMaxWidth().padding(bottom = 96.dp))
