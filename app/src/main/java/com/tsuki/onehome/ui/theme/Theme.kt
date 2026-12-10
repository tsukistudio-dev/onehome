package com.tsuki.onehome.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tsuki.onehome.core.ThemeMode

/**
 * One UI-ish design tokens. Colours, radii and type scale follow Samsung's
 * proportions; the typeface is the system sans (SamsungOne is proprietary and
 * is not redistributed here).
 */
object OneUi {
    val Blue = Color(0xFF4C9CFF)
    val BlueDark = Color(0xFF0072DE)
    val Red = Color(0xFFFF453A)
    val Green = Color(0xFF30D158)
    val Amber = Color(0xFFFF9F0A)

    val DarkBackground = Color(0xFF000000)
    val DarkSurface = Color(0xFF141416)
    val DarkSurfaceContainer = Color(0xFF1D1D20)
    val DarkSurfaceHigh = Color(0xFF26262A)
    val DarkOutline = Color(0xFF3A3A3E)
    val DarkText = Color(0xFFF4F4F6)
    val DarkTextDim = Color(0xFF9B9BA1)

    val LightBackground = Color(0xFFF3F3F5)
    val LightSurface = Color(0xFFFFFFFF)
    val LightSurfaceContainer = Color(0xFFF7F7F9)
    val LightSurfaceHigh = Color(0xFFEDEDF0)
    val LightOutline = Color(0xFFD9D9DE)
    val LightText = Color(0xFF0F0F12)
    val LightTextDim = Color(0xFF6C6C72)

    val cardShape = RoundedCornerShape(26.dp)
    val rowShape = RoundedCornerShape(18.dp)
    val chipShape = RoundedCornerShape(50)
}

private fun oneUiTypography(): Typography {
    val base = Typography()
    return Typography(
        displaySmall = base.displaySmall.copy(
            fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold,
            fontSize = 34.sp, letterSpacing = (-0.6).sp
        ),
        headlineMedium = base.headlineMedium.copy(
            fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold,
            fontSize = 28.sp, letterSpacing = (-0.4).sp
        ),
        headlineSmall = base.headlineSmall.copy(
            fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold,
            fontSize = 22.sp, letterSpacing = (-0.2).sp
        ),
        titleLarge = base.titleLarge.copy(
            fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold,
            fontSize = 19.sp
        ),
        titleMedium = TextStyle(
            fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium,
            fontSize = 16.sp, letterSpacing = 0.sp
        ),
        bodyLarge = TextStyle(
            fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal,
            fontSize = 15.sp, lineHeight = 21.sp
        ),
        bodyMedium = TextStyle(
            fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal,
            fontSize = 14.sp, lineHeight = 19.sp
        ),
        bodySmall = TextStyle(
            fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal,
            fontSize = 12.5.sp, lineHeight = 17.sp
        ),
        labelLarge = TextStyle(
            fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium,
            fontSize = 14.sp
        ),
        labelMedium = TextStyle(
            fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium,
            fontSize = 12.sp
        )
    )
}

private val oneUiShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(34.dp)
)

@Composable
fun OneHomeTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val scheme = if (dark) {
        darkColorScheme(
            primary = OneUi.Blue,
            onPrimary = Color.Black,
            secondary = OneUi.Blue,
            background = OneUi.DarkBackground,
            onBackground = OneUi.DarkText,
            surface = OneUi.DarkSurface,
            onSurface = OneUi.DarkText,
            surfaceVariant = OneUi.DarkSurfaceContainer,
            onSurfaceVariant = OneUi.DarkTextDim,
            surfaceContainer = OneUi.DarkSurfaceContainer,
            surfaceContainerHigh = OneUi.DarkSurfaceHigh,
            outline = OneUi.DarkOutline,
            error = OneUi.Red
        )
    } else {
        lightColorScheme(
            primary = OneUi.BlueDark,
            onPrimary = Color.White,
            secondary = OneUi.BlueDark,
            background = OneUi.LightBackground,
            onBackground = OneUi.LightText,
            surface = OneUi.LightSurface,
            onSurface = OneUi.LightText,
            surfaceVariant = OneUi.LightSurfaceContainer,
            onSurfaceVariant = OneUi.LightTextDim,
            surfaceContainer = OneUi.LightSurfaceContainer,
            surfaceContainerHigh = OneUi.LightSurfaceHigh,
            outline = OneUi.LightOutline,
            error = OneUi.Red
        )
    }
    // MaterialTheme does not set LocalContentColor; without this every Text that
    // relies on the theme default draws black, which is invisible on the dark
    // background. Surface would do it, but the launcher paints its own background.
    CompositionLocalProvider(LocalContentColor provides scheme.onSurface) {
        MaterialTheme(colorScheme = scheme, typography = oneUiTypography(), shapes = oneUiShapes, content = content)
    }
}
