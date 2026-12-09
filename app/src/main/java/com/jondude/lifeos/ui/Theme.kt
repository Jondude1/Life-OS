package com.jondude.lifeos.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondude.lifeos.R

/**
 * The design system. Apple's calm (true black, glass cards, a clear type scale, springy touch)
 * with Stark's light (one cyan accent, the reactor, readouts in mono where numbers live).
 */
object Holo {
    // Surfaces
    val ground = Color(0xFF000000)
    val glass = Color(0x14FFFFFF)        // card fill, white 8%
    val glassHi = Color(0x1FFFFFFF)      // raised, white 12%
    val stroke = Color(0x1AFFFFFF)       // 1px hairline on glass
    val bar = Color(0xF2101418)          // tab bar and sheets, nearly opaque
    val panel = glass
    val fill = Color(0x14FFFFFF)
    val hairline = stroke

    // Text
    val text = Color(0xFFF5F7FA)
    val text2 = Color(0x99EBF5FF)        // secondary, 60%
    val text3 = Color(0x59EBF5FF)        // tertiary, 35%
    val muted = text2

    // Colour: one Stark cyan, Apple's system colours for meaning
    val cyan = Color(0xFF3DDCFF)
    val cyanDim = Color(0xB33DDCFF)
    val cyanFaint = Color(0x293DDCFF)
    val green = Color(0xFF30D158)
    val amber = Color(0xFFFF9F0A)
    val red = Color(0xFFFF453A)
    val purple = Color(0xFFBF5AF2)
    val yellow = Color(0xFFFFD60A)

    val sans = FontFamily(
        Font(R.font.inter_regular, FontWeight.Normal),
        Font(R.font.inter_medium, FontWeight.Medium),
        Font(R.font.inter_semibold, FontWeight.SemiBold),
        Font(R.font.inter_bold, FontWeight.Bold),
    )
    val display = FontFamily(
        Font(R.font.rajdhani_regular, FontWeight.Normal),
        Font(R.font.rajdhani_semibold, FontWeight.SemiBold),
        Font(R.font.rajdhani_bold, FontWeight.Bold),
    )
    val mono = FontFamily(Font(R.font.space_mono_regular, FontWeight.Normal))

    val card = RoundedCornerShape(22.dp)
    val tile = RoundedCornerShape(20.dp)
    val field = RoundedCornerShape(14.dp)
    val capsule = RoundedCornerShape(50)
    val cut = card
    val cutSmall = capsule
}

private val scheme: ColorScheme = darkColorScheme(
    primary = Holo.cyan, onPrimary = Color.Black, secondary = Holo.cyanDim,
    background = Holo.ground, onBackground = Holo.text, surface = Color(0xFF111417), onSurface = Holo.text,
    surfaceVariant = Holo.fill, onSurfaceVariant = Holo.text2, outline = Holo.stroke, error = Holo.red,
    surfaceContainerLow = Color(0xFF111417), surfaceContainer = Color(0xFF14181C),
)

@Composable
fun LifeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = scheme,
        typography = MaterialTheme.typography.copy(
            bodyLarge = TextStyle(fontFamily = Holo.sans, fontSize = 17.sp, color = Holo.text),
            bodyMedium = TextStyle(fontFamily = Holo.sans, fontSize = 15.sp, color = Holo.text),
        ),
        content = content,
    )
}

/** A light tap you can feel. Confirm is a firmer one, for approvals. */
@Composable
fun rememberHaptics(): Haptics {
    val view = LocalView.current
    return remember(view) { Haptics(view) }
}

class Haptics(private val view: android.view.View) {
    fun tap() { view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) }
    fun confirm() {
        view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS)
    }
    fun tick() { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
}

/** Click with a soft spring-down when pressed and a light haptic, the way iOS controls feel. */
fun Modifier.pressable(enabled: Boolean = true, scaleTo: Float = 0.96f, haptic: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed && enabled) scaleTo else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium), label = "press")
    val h = rememberHaptics()
    this
        .graphicsLayer { scaleX = s; scaleY = s }
        .clickable(src, indication = null, enabled = enabled) { if (haptic) h.tap(); onClick() }
}

// ── Type scale ───────────────────────────────────────────────────────────────

/** Small caption: section headers, metadata. */
@Composable
fun Label(text: String, color: Color = Holo.text2, modifier: Modifier = Modifier) =
    Text(text.uppercase(), modifier = modifier, color = color, fontFamily = Holo.sans, fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp, letterSpacing = 0.8.sp, lineHeight = 14.sp)

@Composable
fun Body(text: String, color: Color = Holo.text, size: Int = 17, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.Normal) =
    Text(text, modifier = modifier, color = color, fontFamily = Holo.sans, fontWeight = weight, fontSize = (size - 1).sp,
        lineHeight = (size + 5).sp, letterSpacing = (-0.1).sp)

/** Large title, the way every iOS screen opens; set in the Stark display face. */
@Composable
fun Title(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier = modifier, color = Holo.text, fontFamily = Holo.display, fontWeight = FontWeight.Bold,
        fontSize = 38.sp, lineHeight = 40.sp, letterSpacing = 0.5.sp)

/** Screen header: an eyebrow line over a large title, with an optional subtitle. */
@Composable
fun ScreenHeader(eyebrow: String, title: String, subtitle: String? = null, trailing: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Label(eyebrow, Holo.cyan)
            Title(title)
            if (subtitle != null) { Spacer(Modifier.height(2.dp)); Body(subtitle, Holo.text2, 15) }
        }
        trailing?.invoke()
    }
}

// ── Surfaces ─────────────────────────────────────────────────────────────────

/** A glass card. The title sits inside as a small coloured header, like a widget. */
@Composable
fun Panel(title: String? = null, modifier: Modifier = Modifier, accent: Color = Holo.hairline, content: @Composable ColumnScope.() -> Unit) {
    val tinted = accent != Holo.hairline
    Column(
        modifier
            .fillMaxWidth()
            .background(
                if (tinted) Brush.verticalGradient(listOf(accent.copy(alpha = 0.12f), accent.copy(alpha = 0.04f)))
                else Brush.verticalGradient(listOf(Color(0x17FFFFFF), Color(0x0DFFFFFF))),
                Holo.card,
            )
            .border(BorderStroke(1.dp, if (tinted) accent.copy(alpha = 0.30f) else Holo.stroke), Holo.card)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (title != null) {
            Text(title, color = if (tinted) accent else Holo.cyan, fontFamily = Holo.sans, fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp, letterSpacing = 0.2.sp)
        }
        content()
    }
}

/** A row divider inside a card. */
@Composable
fun Hairline(modifier: Modifier = Modifier) =
    Box(modifier.fillMaxWidth().height(0.5.dp).background(Holo.stroke))

// ── Controls ─────────────────────────────────────────────────────────────────

/**
 * Capsule button. Tinted by default (colour at 16% with coloured text); [filled] for the one main action.
 * Muted buttons are plain glass.
 */
@Composable
fun HoloButton(text: String, modifier: Modifier = Modifier, color: Color = Holo.cyan, enabled: Boolean = true,
               filled: Boolean = false, onClick: () -> Unit) {
    val plain = color == Holo.muted
    val bg = when {
        !enabled -> Holo.fill
        filled -> color
        plain -> Holo.glassHi
        else -> color.copy(alpha = 0.16f)
    }
    val fg = when {
        !enabled -> Holo.text3
        filled -> Color.Black
        plain -> Holo.text
        else -> color
    }
    Box(
        modifier
            .heightIn(min = 38.dp)
            .pressable(enabled) { onClick() }
            .background(bg, Holo.capsule)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = fg, fontFamily = Holo.sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1)
    }
}

/** A filled text field with the hint inside, Apple style. */
@Composable
fun HoloField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier,
              singleLine: Boolean = true, minLines: Int = 1, secret: Boolean = false) {
    var focused by remember { mutableStateOf(false) }
    val edge by animateColorAsState(if (focused) Holo.cyan.copy(alpha = 0.55f) else Color.Transparent, label = "edge")
    BasicTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier
            .fillMaxWidth()
            .background(Holo.fill, Holo.field)
            .border(1.dp, edge, Holo.field)
            .onFocusChanged { focused = it.isFocused },
        singleLine = singleLine,
        minLines = minLines,
        textStyle = TextStyle(fontFamily = Holo.sans, fontSize = 16.sp, color = Holo.text, lineHeight = 22.sp),
        cursorBrush = SolidColor(Holo.cyan),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        decorationBox = { inner ->
            Box(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                if (value.isEmpty()) Text(label, color = Holo.text3, fontFamily = Holo.sans, fontSize = 16.sp, lineHeight = 22.sp)
                inner()
            }
        },
    )
}

/** A settings row with an iOS-style switch. */
@Composable
fun SwitchRow(title: String, subtitle: String? = null, checked: Boolean, onChange: (Boolean) -> Unit) {
    val h = rememberHaptics()
    Row(Modifier.fillMaxWidth().clickable(remember { MutableInteractionSource() }, null) { h.tick(); onChange(!checked) }
        .padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Body(title, size = 16)
            if (subtitle != null) Body(subtitle, Holo.text2, 13)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = { h.tick(); onChange(it) },
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White, checkedTrackColor = Holo.green, checkedBorderColor = Color.Transparent,
                uncheckedThumbColor = Color.White, uncheckedTrackColor = Color(0x3DFFFFFF), uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

/** iOS segmented control: a glass track with the selected segment raised. */
@Composable
fun Segmented(items: List<String>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    val h = rememberHaptics()
    Row(modifier.background(Holo.fill, RoundedCornerShape(12.dp)).padding(3.dp)) {
        items.forEachIndexed { i, s ->
            val on = i == selected
            val bg by animateColorAsState(if (on) Color(0x3DFFFFFF) else Color.Transparent, label = "seg")
            Box(
                Modifier.weight(1f).background(bg, RoundedCornerShape(9.dp))
                    .clickable(remember { MutableInteractionSource() }, null) { if (!on) { h.tick(); onSelect(i) } }
                    .padding(vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(s, color = if (on) Holo.text else Holo.text2, fontFamily = Holo.sans,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, fontSize = 14.sp)
            }
        }
    }
}

/** A small coloured capsule: a status, a tag. */
@Composable
fun Pill(text: String, color: Color = Holo.cyan, modifier: Modifier = Modifier, dot: Boolean = false) {
    Row(modifier.background(color.copy(alpha = 0.16f), Holo.capsule).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (dot) { Box(Modifier.size(6.dp).background(color, CircleShape)); Spacer(Modifier.width(6.dp)) }
        Text(text, color = color, fontFamily = Holo.sans, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 1)
    }
}

/** A round check, for tasks. */
@Composable
fun CheckCircle(done: Boolean, color: Color = Holo.cyan, onClick: () -> Unit) {
    val h = rememberHaptics()
    Box(
        Modifier.size(26.dp).pressable(scaleTo = 0.85f, haptic = false) { h.confirm(); onClick() }
            .border(1.8.dp, if (done) color else Holo.text3, CircleShape)
            .background(if (done) color else Color.Transparent, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (done) Text("✓", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}
