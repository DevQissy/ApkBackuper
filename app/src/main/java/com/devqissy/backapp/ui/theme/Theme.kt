package com.devqissy.backapp.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

object GlassLight {
    val Background = Color(0xFFF5F0FA)
    val BackgroundGradient = listOf(Color(0xFFF8F5FC), Color(0xFFEFE9F5), Color(0xFFF5F0FA))
    val SurfaceGlass = Color(0xFFFFFFFF).copy(alpha = 0.7f)
    val SurfaceGlassLight = Color(0xFFFFFFFF).copy(alpha = 0.4f)
    val SurfaceGlassLighter = Color(0xFFFFFFFF).copy(alpha = 0.2f)
    val PrimaryGlass = Color(0xFF518CA6).copy(alpha = 0.15f)
    val BorderGlass = Color(0xFF518CA6).copy(alpha = 0.15f)
    val BorderFocused = Color(0xFF518CA6).copy(alpha = 0.5f)
    val TextPrimary = Color(0xFF1C1B1F)
    val TextSecondary = Color(0xFF49454F)
    val TextTertiary = Color(0xFF79747E)
    val Accent = Color(0xFF518CA6)
    val SuccessColor = Color(0xFF2E7D32)
    val ErrorColor = Color(0xFFC62828)
}

object GlassDark {
    val Background = Color(0xFF0F0E13)
    val BackgroundGradient = listOf(Color(0xFF0F0E13), Color(0xFF1A1920), Color(0xFF0F0E13))
    val SurfaceGlass = Color(0xFF1C1B1F).copy(alpha = 0.6f)
    val SurfaceGlassLight = Color(0xFF1C1B1F).copy(alpha = 0.3f)
    val SurfaceGlassLighter = Color(0xFF1C1B1F).copy(alpha = 0.15f)
    val PrimaryGlass = Color(0xFFB6E6FC).copy(alpha = 0.2f)
    val BorderGlass = Color.White.copy(alpha = 0.1f)
    val BorderFocused = Color(0xFFB6E6FC).copy(alpha = 0.5f)
    val TextPrimary = Color.White.copy(alpha = 0.9f)
    val TextSecondary = Color.White.copy(alpha = 0.6f)
    val TextTertiary = Color.White.copy(alpha = 0.4f)
    val Accent = Color(0xFFB6E6FC)
    val SuccessColor = Color(0xFF81C995)
    val ErrorColor = Color(0xFFFF9B95)
}

data class GlassColors(
    val background: Color,
    val backgroundGradient: List<Color>,
    val surfaceGlass: Color,
    val surfaceGlassLight: Color,
    val surfaceGlassLighter: Color,
    val primaryGlass: Color,
    val borderGlass: Color,
    val borderFocused: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val accent: Color,
    val successColor: Color,
    val errorColor: Color
)

fun glassColors(isDark: Boolean): GlassColors {
    return if (isDark) {
        GlassColors(
            background = GlassDark.Background,
            backgroundGradient = GlassDark.BackgroundGradient,
            surfaceGlass = GlassDark.SurfaceGlass,
            surfaceGlassLight = GlassDark.SurfaceGlassLight,
            surfaceGlassLighter = GlassDark.SurfaceGlassLighter,
            primaryGlass = GlassDark.PrimaryGlass,
            borderGlass = GlassDark.BorderGlass,
            borderFocused = GlassDark.BorderFocused,
            textPrimary = GlassDark.TextPrimary,
            textSecondary = GlassDark.TextSecondary,
            textTertiary = GlassDark.TextTertiary,
            accent = GlassDark.Accent,
            successColor = GlassDark.SuccessColor,
            errorColor = GlassDark.ErrorColor
        )
    } else {
        GlassColors(
            background = GlassLight.Background,
            backgroundGradient = GlassLight.BackgroundGradient,
            surfaceGlass = GlassLight.SurfaceGlass,
            surfaceGlassLight = GlassLight.SurfaceGlassLight,
            surfaceGlassLighter = GlassLight.SurfaceGlassLighter,
            primaryGlass = GlassLight.PrimaryGlass,
            borderGlass = GlassLight.BorderGlass,
            borderFocused = GlassLight.BorderFocused,
            textPrimary = GlassLight.TextPrimary,
            textSecondary = GlassLight.TextSecondary,
            textTertiary = GlassLight.TextTertiary,
            accent = GlassLight.Accent,
            successColor = GlassLight.SuccessColor,
            errorColor = GlassLight.ErrorColor
        )
    }
}

private val LightColorScheme = lightColorScheme()
private val DarkColorScheme = darkColorScheme()

@Composable
fun AppBackuperTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = if (darkTheme) GlassDark.Background.toArgb() else GlassLight.Background.toArgb()
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography(),
        content = content
    )
}

val LocalGlassColors = staticCompositionLocalOf { glassColors(false) }