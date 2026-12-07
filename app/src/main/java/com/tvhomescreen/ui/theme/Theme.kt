package com.tvhomescreen.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Typography
import androidx.tv.material3.darkColorScheme
import com.tvhomescreen.data.Accent
import com.tvhomescreen.data.Wallpaper

val Background = Color(0xFF0B0B0F)
val Surface1 = Color(0xFF17171D)
val Surface2 = Color(0xFF22222A)
val TextPrimary = Color(0xFFF4F4F7)
val TextSecondary = Color(0xFFB4B4C0)
val TextTertiary = Color(0xFF7D7D8C)

val LocalAccent = staticCompositionLocalOf { Color.White }

/** Color for things drawn on top of the accent (e.g. a selected pill). */
fun Color.onAccent(): Color = if (red * 0.299f + green * 0.587f + blue * 0.114f > 0.6f) Color.Black else Color.White

fun Accent.color(): Color = Color(argb)

fun Wallpaper.brush(): Brush = when (this) {
    Wallpaper.MIDNIGHT -> Brush.linearGradient(listOf(Color(0xFF1A2340), Color(0xFF0D1020), Color(0xFF07070B)))
    Wallpaper.AURORA -> Brush.linearGradient(listOf(Color(0xFF0E4A45), Color(0xFF1A1C4E), Color(0xFF3B1240)))
    Wallpaper.SUNSET -> Brush.linearGradient(listOf(Color(0xFF6B2D3C), Color(0xFF3B1D2E), Color(0xFF140C18)))
    Wallpaper.OCEAN -> Brush.linearGradient(listOf(Color(0xFF0B4A6F), Color(0xFF0A2540), Color(0xFF040E1A)))
    Wallpaper.GRAPHITE -> Brush.linearGradient(listOf(Color(0xFF34343A), Color(0xFF1C1C20), Color(0xFF0E0E10)))
    Wallpaper.BLACK -> Brush.linearGradient(listOf(Color.Black, Color.Black))
}

private val LauncherTypography = Typography(
    displayMedium = TextStyle(fontSize = 44.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    displaySmall = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp),
)

@Composable
fun LauncherTheme(accent: Accent, content: @Composable () -> Unit) {
    val accentColor = accent.color()
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = accentColor,
            onPrimary = accentColor.onAccent(),
            background = Background,
            surface = Surface1,
            onSurface = TextPrimary,
            onSurfaceVariant = TextSecondary,
            surfaceVariant = Surface2,
            inverseSurface = Color.White,
            inverseOnSurface = Color.Black,
        ),
        typography = LauncherTypography,
    ) {
        CompositionLocalProvider(
            LocalAccent provides accentColor,
            LocalContentColor provides TextPrimary,
            content = content,
        )
    }
}
