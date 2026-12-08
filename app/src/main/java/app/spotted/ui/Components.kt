package app.spotted.ui

import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.spotted.core.Company
import coil3.compose.AsyncImage

/** Receipt paper: square top, torn (zigzag) bottom edge. */
class TornEdge(private val tooth: Dp = 7.dp, private val top: Boolean = false) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val t = with(density) { tooth.toPx() }
        val n = (size.width / (t * 2)).toInt().coerceAtLeast(1)
        val w = size.width / n
        val p = Path()
        if (top) {
            p.moveTo(0f, t)
            for (i in 0 until n) { p.lineTo(i * w + w / 2, 0f); p.lineTo((i + 1) * w, t) }
        } else p.moveTo(0f, 0f).also { p.lineTo(size.width, 0f) }
        if (top) p.lineTo(size.width, size.height) else p.lineTo(size.width, size.height - t)
        if (top) p.lineTo(0f, size.height)
        else for (i in n - 1 downTo 0) { p.lineTo(i * w + w / 2, size.height); p.lineTo(i * w, size.height - t) }
        p.close()
        return Outline.Generic(p)
    }
}

/** The highlighter swipe we draw behind things we spotted. Slightly off-axis, like a real marker. */
fun Modifier.marker(color: Color = Ink.Marker, on: Boolean = true, progress: () -> Float = { 1f }): Modifier = if (!on) this else drawBehind {
    val p = progress().coerceIn(0f, 1f)
    if (p <= 0f) return@drawBehind
    val inset = size.height * 0.12f
    drawRoundRect(
        color = color,
        topLeft = Offset(-4.dp.toPx(), inset),
        size = Size((size.width + 8.dp.toPx()) * p, size.height - inset * 1.4f),
        cornerRadius = CornerRadius(3.dp.toPx()),
    )
}

/** True when the user has turned animations off. */
@Composable
fun reducedMotion(): Boolean {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    return androidx.compose.runtime.remember {
        android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

@Composable
fun Delta(p: Double?, modifier: Modifier = Modifier, style: androidx.compose.ui.text.TextStyle = Type.Small) {
    if (p == null) { Text("–", style = style, color = Ink.Faded, modifier = modifier); return }
    Text(pct(p), style = style, color = if (p >= 0) Ink.Up else Ink.Down, modifier = modifier)
}

/** Company logo from CoinGecko, on a disc of the brand's colour while it loads. */
@Composable
fun Logo(c: Company?, size: Dp = 36.dp, fallback: String = "?") {
    val color = runCatching { Color(android.graphics.Color.parseColor(c?.color ?: "#16181D")) }.getOrDefault(Ink.Ink)
    Box(Modifier.size(size).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
        Text((c?.short ?: fallback).take(1), color = Color.White, style = Type.BodyStrong.copy(fontSize = (size.value * 0.42f).sp))
        if (c?.img != null) AsyncImage(model = c.img, contentDescription = c.short, modifier = Modifier.size(size).clip(CircleShape))
    }
}

@Composable
fun InkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, busy: Boolean = false, light: Boolean = false) {
    val bg = if (light) Ink.Slip else Ink.Ink
    val fg = if (light) Ink.Ink else Ink.Paper
    Row(
        modifier
            .height(54.dp)
            .clip(RoundedCornerShape(27.dp))
            .background(if (enabled) bg else bg.copy(alpha = 0.35f))
            .then(if (light) Modifier.border(1.5.dp, Ink.Ink, RoundedCornerShape(27.dp)) else Modifier)
            .clickable(enabled = enabled && !busy, role = Role.Button, onClick = onClick)
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (busy) CircularProgressIndicator(color = fg, strokeWidth = 2.dp, modifier = Modifier.size(18.dp).padding(end = 0.dp))
        if (busy) Box(Modifier.size(10.dp))
        Text(text, color = fg, style = Type.BodyStrong.copy(fontSize = 16.sp), textAlign = TextAlign.Center)
    }
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) Ink.Ink else Ink.Slip)
            .border(1.dp, if (selected) Ink.Ink else Ink.Rule, RoundedCornerShape(18.dp))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    ) { Text(text, style = Type.Small, color = if (selected) Ink.Paper else Ink.Ink) }
}

@Composable
fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.Column(modifier) {
        Text(label, style = Type.Small, color = Ink.Faded)
        Text(value, style = Type.BodyStrong)
    }
}

/** A dotted rule, like the ones a receipt printer makes between sections. */
@Composable
fun DottedRule(modifier: Modifier = Modifier, color: Color = Ink.Rule) {
    Canvas(modifier.fillMaxWidth().height(1.dp)) {
        val dash = 3.dp.toPx(); val gap = 3.dp.toPx()
        var x = 0f
        while (x < size.width) { drawLine(color, Offset(x, 0f), Offset(minOf(x + dash, size.width), 0f), strokeWidth = size.height); x += dash + gap }
    }
}

/**
 * Line chart for a price or value series. [marks] are indexes to dot (the days you spent money there);
 * [base] draws a second, dashed series (what you spent).
 */
@Composable
fun LineChart(
    values: List<Double>,
    modifier: Modifier = Modifier,
    color: Color = Ink.Ink,
    marks: List<Int> = emptyList(),
    base: List<Double>? = null,
) {
    Canvas(modifier) {
        if (values.size < 2) return@Canvas
        val all = values + (base ?: emptyList())
        val lo = all.min(); val hi = all.max()
        val span = (hi - lo).takeIf { it > 0 } ?: 1.0
        val pad = 6.dp.toPx()
        fun x(i: Int) = i * (size.width / (values.size - 1))
        fun y(v: Double) = (pad + (1 - (v - lo) / span) * (size.height - pad * 2)).toFloat()
        if (base != null && base.size == values.size) {
            val bp = Path().apply { base.forEachIndexed { i, v -> if (i == 0) moveTo(x(i), y(v)) else lineTo(x(i), y(v)) } }
            drawPath(bp, Ink.Faded, style = Stroke(1.5.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6f, 6f))))
        }
        val p = Path().apply { values.forEachIndexed { i, v -> if (i == 0) moveTo(x(i), y(v)) else lineTo(x(i), y(v)) } }
        drawPath(p, color, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        for (i in marks) if (i in values.indices) {
            drawCircle(Ink.Marker, 7.dp.toPx(), Offset(x(i), y(values[i])))
            drawCircle(Ink.Ink, 3.dp.toPx(), Offset(x(i), y(values[i])))
        }
    }
}

@Composable
fun RowScope.Spacer1() = androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))

@Composable
fun Tag(text: String, modifier: Modifier = Modifier, bg: Color = Ink.Ink, fg: Color = Ink.Paper) {
    Box(modifier.clip(RoundedCornerShape(4.dp)).background(bg).padding(horizontal = 5.dp, vertical = 1.dp)) {
        Text(text, style = Type.Print.copy(fontSize = 10.sp, lineHeight = 14.sp), color = fg)
    }
}


/** Shown while a receipt is being read: a slip whose lines get highlighted, over and over. */
@Composable
fun Printing(modifier: Modifier = Modifier) {
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "printing")
    val pen by t.animateFloat(
        initialValue = 0f, targetValue = 5f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(1800, easing = androidx.compose.animation.core.LinearEasing),
        ),
        label = "pen",
    )
    val widths = listOf(0.7f, 0.5f, 0.8f, 0.45f, 0.62f)
    androidx.compose.foundation.layout.Column(
        modifier.width(150.dp).clip(TornEdge(5.dp)).background(Ink.Slip).padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 22.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        widths.forEachIndexed { i, w ->
            Box(Modifier.fillMaxWidth(w).height(8.dp)) {
                Canvas(Modifier.matchParentSize()) {
                    val p = (pen - i).coerceIn(0f, 1f)
                    if (p > 0f) drawRoundRect(Ink.Marker, Offset(-3.dp.toPx(), -3.dp.toPx()), Size((size.width + 6.dp.toPx()) * p, size.height + 6.dp.toPx()), CornerRadius(2.dp.toPx()))
                    drawRoundRect(Ink.Faded, Offset.Zero, size, CornerRadius(2.dp.toPx()))
                }
            }
        }
    }
}


/** CoinGecko attribution, linked, wherever its prices are shown (per CoinGecko's attribution guide). */
@Composable
fun CoinGeckoCredit(modifier: Modifier = Modifier, prefix: String = "Data provided by ") {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Text(
        androidx.compose.ui.text.buildAnnotatedString {
            append(prefix)
            withStyle(androidx.compose.ui.text.SpanStyle(textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)) { append("CoinGecko") }
        },
        style = Type.Small.copy(fontSize = 12.sp), color = Ink.Faded,
        modifier = modifier.clickable(role = Role.Button) {
            runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://www.coingecko.com/en/api"))) }
        }.padding(vertical = 4.dp),
    )
}
