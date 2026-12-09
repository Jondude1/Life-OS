package com.jondude.lifeos.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondude.lifeos.R

/** Stark tech: near-black glass, cyan light, cut corners, readouts in mono. */
object Holo {
    val ground = Color(0xFF02070A)
    val panel = Color(0xCC071820)
    val fill = Color(0xFF0C2733)
    val hairline = Color(0xFF123846)
    val cyan = Color(0xFF00E5FF)
    val cyanDim = Color(0x9900E5FF)
    val cyanFaint = Color(0x3300E5FF)
    val text = Color(0xFFE8FBFF)
    val muted = Color(0xFF7C9CA6)
    val amber = Color(0xFFFFB300)
    val red = Color(0xFFFF3D57)
    val green = Color(0xFF3DFFB0)

    val display = FontFamily(
        Font(R.font.rajdhani_regular, FontWeight.Normal),
        Font(R.font.rajdhani_semibold, FontWeight.SemiBold),
        Font(R.font.rajdhani_bold, FontWeight.Bold),
    )
    val mono = FontFamily(Font(R.font.space_mono_regular, FontWeight.Normal))

    val cut = CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp)
    val cutSmall = CutCornerShape(topStart = 6.dp, bottomEnd = 6.dp)
}

private val scheme: ColorScheme = darkColorScheme(
    primary = Holo.cyan, onPrimary = Holo.ground, secondary = Holo.cyanDim,
    background = Holo.ground, onBackground = Holo.text, surface = Holo.panel, onSurface = Holo.text,
    surfaceVariant = Holo.fill, onSurfaceVariant = Holo.muted, outline = Holo.hairline, error = Holo.red,
)

@Composable
fun LifeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = scheme,
        typography = MaterialTheme.typography.copy(
            bodyLarge = TextStyle(fontFamily = Holo.display, fontSize = 18.sp, color = Holo.text),
            bodyMedium = TextStyle(fontFamily = Holo.display, fontSize = 16.sp, color = Holo.text),
        ),
        content = content,
    )
}

@Composable
fun Label(text: String, color: Color = Holo.cyanDim, modifier: Modifier = Modifier) =
    Text(text.uppercase(), modifier = modifier, color = color, fontFamily = Holo.mono, fontSize = 11.sp, letterSpacing = 1.5.sp)

@Composable
fun Body(text: String, color: Color = Holo.text, size: Int = 17, modifier: Modifier = Modifier) =
    Text(text, modifier = modifier, color = color, fontFamily = Holo.display, fontSize = size.sp, lineHeight = (size + 5).sp)

@Composable
fun Title(text: String, modifier: Modifier = Modifier) =
    Text(text.uppercase(), modifier = modifier, color = Holo.cyan, fontFamily = Holo.display, fontWeight = FontWeight.Bold,
        fontSize = 24.sp, letterSpacing = 3.sp)

@Composable
fun Panel(title: String? = null, modifier: Modifier = Modifier, accent: Color = Holo.hairline, content: @Composable ColumnScope.() -> Unit) {
    val bracket = if (accent == Holo.hairline) Holo.cyanDim else accent
    Column(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Holo.panel, Holo.panel.copy(alpha = 0.55f))), Holo.cut)
            .border(BorderStroke(1.dp, accent.copy(alpha = 0.7f)), Holo.cut)
            .brackets(bracket)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (title != null) SectionHeader(title, if (accent == Holo.hairline) Holo.cyan else accent)
        content()
    }
}

@Composable
fun HoloButton(text: String, modifier: Modifier = Modifier, color: Color = Holo.cyan, enabled: Boolean = true, onClick: () -> Unit) {
    val c = if (enabled) color else Holo.muted
    Box(
        modifier
            .border(BorderStroke(1.dp, c.copy(alpha = 0.8f)), Holo.cutSmall)
            .background(c.copy(alpha = 0.08f), Holo.cutSmall)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text.uppercase(), color = c, fontFamily = Holo.display, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, letterSpacing = 1.5.sp)
    }
}

@Composable
fun HoloField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier,
              singleLine: Boolean = true, minLines: Int = 1, secret: Boolean = false) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, fontFamily = Holo.mono, fontSize = 11.sp) },
        modifier = modifier.fillMaxWidth(),
        singleLine = singleLine,
        minLines = minLines,
        shape = Holo.cutSmall,
        textStyle = TextStyle(fontFamily = Holo.display, fontSize = 17.sp, color = Holo.text),
        visualTransformation = if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation()
            else androidx.compose.ui.text.input.VisualTransformation.None,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Holo.cyan, unfocusedBorderColor = Holo.hairline,
            focusedLabelColor = Holo.cyan, unfocusedLabelColor = Holo.muted, cursorColor = Holo.cyan,
            focusedContainerColor = Holo.fill.copy(alpha = 0.5f), unfocusedContainerColor = Holo.fill.copy(alpha = 0.3f),
        ),
    )
}

/** Atlas's presence: rotating arc rings around a core that swells with the voice level. */
@Composable
fun Orb(size: Dp, active: Boolean, level: Float, color: Color = Holo.cyan, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "orb")
    val spin by t.animateFloat(0f, 360f, infiniteRepeatable(tween(if (active) 2600 else 9000, easing = LinearEasing)), label = "spin")
    val pulse by t.animateFloat(0.85f, 1.0f, infiniteRepeatable(tween(1600), RepeatMode.Reverse), label = "pulse")
    Canvas(modifier.width(size).height(size)) {
        val r = this.size.minDimension / 2f
        val c = center
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.35f), Color.Transparent), c, r), r, c)
        drawCircle(color.copy(alpha = 0.25f), r * 0.96f, c, style = Stroke(1.5f))
        rotate(spin, c) {
            for (i in 0 until 3) {
                drawArc(color.copy(alpha = 0.9f), i * 120f, 70f, false,
                    Offset(c.x - r * 0.82f, c.y - r * 0.82f), Size(r * 1.64f, r * 1.64f), style = Stroke(4f))
            }
        }
        rotate(-spin * 1.6f, c) {
            for (i in 0 until 4) {
                drawArc(color.copy(alpha = 0.55f), i * 90f + 20f, 40f, false,
                    Offset(c.x - r * 0.62f, c.y - r * 0.62f), Size(r * 1.24f, r * 1.24f), style = Stroke(2.5f))
            }
        }
        val core = r * (0.22f + 0.18f * level) * (if (active) 1f else pulse)
        drawCircle(Brush.radialGradient(listOf(Color.White, color, color.copy(alpha = 0f)), c, core * 1.6f), core * 1.6f, c)
    }
}
