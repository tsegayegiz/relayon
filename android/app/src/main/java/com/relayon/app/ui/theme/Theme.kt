package com.relayon.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.relayon.app.R

/**
 * Relayon pure black & white palette, with an inverted "day mode" for bright shops.
 * Tokens are semantic: [Bg] is the page, [Ink] is the main text/button colour.
 * Colour is reserved strictly for live status. Values are snapshot state, so the whole UI
 * (including Canvas drawing) updates instantly when the mode changes.
 */
object Rc {
    var day by mutableStateOf(false)

    val Bg get() = if (day) Color(0xFFFFFFFF) else Color(0xFF000000)
    val Elevated get() = if (day) Color(0xFFFAFAFA) else Color(0xFF0A0A0A)
    val Card get() = if (day) Color(0xFFF2F2F2) else Color(0xFF111111)
    val Raised get() = if (day) Color(0xFFEBEBEB) else Color(0xFF181818)
    val BorderSubtle get() = if (day) Color(0xFFE6E6E6) else Color(0xFF1F1F1F)
    val BorderStrong get() = if (day) Color(0xFFD0D0D0) else Color(0xFF2E2E2E)
    val Ink get() = if (day) Color(0xFF000000) else Color(0xFFFFFFFF)
    val TextSecondary get() = if (day) Color(0xFF525252) else Color(0xFFA3A3A3)
    val TextMuted get() = if (day) Color(0xFF8A8A8A) else Color(0xFF737373)
    val Ok get() = if (day) Color(0xFF059669) else Color(0xFF10B981)
    val Warn get() = if (day) Color(0xFFD97706) else Color(0xFFF59E0B)
    val Error get() = if (day) Color(0xFFDC2626) else Color(0xFFEF4444)
}

val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

val Mono = FontFamily(
    Font(R.font.jetbrains_mono_medium, FontWeight.Medium),
    Font(R.font.jetbrains_mono_bold, FontWeight.Bold),
)

object Type {
    val Display = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.035).em)
    val Headline = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = (-0.03).em)
    val Title = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp, letterSpacing = (-0.015).em)
    val Body = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp)
    val BodyStrong = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 22.sp)
    val Small = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 19.sp)
    val Label = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 15.sp, letterSpacing = 0.14.em)
    val Button = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, letterSpacing = (-0.01).em)
    val MonoLarge = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 30.sp, letterSpacing = (-0.03).em)
    val MonoMedium = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 17.sp, letterSpacing = (-0.02).em)
    val MonoSmall = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 18.sp)
}

@Composable
fun RelayonTheme(day: Boolean, content: @Composable () -> Unit) {
    Rc.day = day
    val scheme = if (day) {
        lightColorScheme(
            primary = Rc.Ink, onPrimary = Rc.Bg, secondary = Rc.TextSecondary, onSecondary = Rc.Bg,
            background = Rc.Bg, onBackground = Rc.Ink, surface = Rc.Elevated, onSurface = Rc.Ink,
            surfaceVariant = Rc.Card, onSurfaceVariant = Rc.TextSecondary, surfaceContainer = Rc.Elevated,
            surfaceContainerHigh = Rc.Card, surfaceContainerLow = Rc.Elevated, surfaceContainerHighest = Rc.Raised,
            outline = Rc.BorderStrong, outlineVariant = Rc.BorderSubtle, error = Rc.Error, onError = Color.White,
        )
    } else {
        darkColorScheme(
            primary = Rc.Ink, onPrimary = Rc.Bg, secondary = Rc.TextSecondary, onSecondary = Rc.Bg,
            background = Rc.Bg, onBackground = Rc.Ink, surface = Rc.Elevated, onSurface = Rc.Ink,
            surfaceVariant = Rc.Card, onSurfaceVariant = Rc.TextSecondary, surfaceContainer = Rc.Elevated,
            surfaceContainerHigh = Rc.Card, surfaceContainerLow = Rc.Elevated, surfaceContainerHighest = Rc.Raised,
            outline = Rc.BorderStrong, outlineVariant = Rc.BorderSubtle, error = Rc.Error, onError = Color.White,
        )
    }
    MaterialTheme(
        colorScheme = scheme,
        typography = Typography(bodyLarge = Type.Body, bodyMedium = Type.Small, titleLarge = Type.Title, labelLarge = Type.Button),
        content = content,
    )
}
