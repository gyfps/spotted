package app.spotted.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.spotted.R

/** Thermal receipt paper, the ink it's printed with, and a highlighter for what we spotted. */
object Ink {
    val Paper = Color(0xFFF2F3EE)
    val Slip = Color(0xFFFFFFFF)
    val Ink = Color(0xFF16181D)
    val Faded = Color(0xFF6B6F78)
    val Rule = Color(0xFFD9DBD3)
    val Marker = Color(0xFFFFE45C)
    val MarkerSoft = Color(0xFFFFF2A8)
    val Up = Color(0xFF11823B)
    val Down = Color(0xFFC2361F)
}

val Grotesk = FontFamily(
    Font(R.font.schibsted_400, FontWeight.Normal),
    Font(R.font.schibsted_500, FontWeight.Medium),
    Font(R.font.schibsted_700, FontWeight.Bold),
    Font(R.font.schibsted_800, FontWeight.ExtraBold),
)

val Thermal = FontFamily(
    Font(R.font.martian_400, FontWeight.Normal),
    Font(R.font.martian_600, FontWeight.SemiBold),
)

object Type {
    val Hero = TextStyle(fontFamily = Grotesk, fontWeight = FontWeight.ExtraBold, fontSize = 46.sp, lineHeight = 48.sp, letterSpacing = (-1.2).sp)
    val Title = TextStyle(fontFamily = Grotesk, fontWeight = FontWeight.ExtraBold, fontSize = 28.sp, lineHeight = 32.sp, letterSpacing = (-0.5).sp)
    val Heading = TextStyle(fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 24.sp)
    val Body = TextStyle(fontFamily = Grotesk, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 21.sp)
    val BodyStrong = Body.copy(fontWeight = FontWeight.Bold)
    val Small = TextStyle(fontFamily = Grotesk, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 17.sp)
    val Print = TextStyle(fontFamily = Thermal, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 18.sp)
    val PrintStrong = Print.copy(fontWeight = FontWeight.SemiBold)
}

@Composable
fun SpottedTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Ink.Ink, onPrimary = Ink.Paper,
            secondary = Ink.Marker, onSecondary = Ink.Ink,
            background = Ink.Paper, onBackground = Ink.Ink,
            surface = Ink.Slip, onSurface = Ink.Ink,
            surfaceVariant = Ink.Paper, onSurfaceVariant = Ink.Faded,
            surfaceContainer = Ink.Slip, surfaceContainerLow = Ink.Slip, surfaceContainerHigh = Ink.Slip,
            outline = Ink.Rule, outlineVariant = Ink.Rule, error = Ink.Down,
        ),
        typography = Typography(
            bodyLarge = Type.Body, bodyMedium = Type.Body, bodySmall = Type.Small,
            titleLarge = Type.Heading, titleMedium = Type.BodyStrong, labelLarge = Type.BodyStrong.copy(fontSize = 15.sp),
            labelMedium = Type.Small, headlineMedium = Type.Title,
        ),
        content = content,
    )
}
