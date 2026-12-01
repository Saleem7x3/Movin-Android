package com.example.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.example.ui.state.AppThemeMode

private val MovinLightColorScheme = lightColorScheme(
    primary = AppleLightPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD8E9FF),
    onPrimaryContainer = Color(0xFF001C3B),
    secondary = AppleLightIndigo,
    onSecondary = Color.White,
    tertiary = AppleLightOrange,
    onTertiary = Color.White,
    background = AppleLightBg,
    onBackground = AppleLightTextPrimary,
    surface = AppleLightCard,
    onSurface = AppleLightTextPrimary,
    surfaceVariant = AppleLightInset,
    onSurfaceVariant = AppleLightTextSecondary,
    outline = AppleLightBorder,
    outlineVariant = AppleLightBorderSubtle,
    error = AppleLightRed,
    onError = Color.White,
)

private val MovinDarkColorScheme = darkColorScheme(
    primary = OledDarkPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF00325A),
    onPrimaryContainer = Color(0xFFD6E3FF),
    secondary = OledDarkIndigo,
    onSecondary = Color.White,
    tertiary = OledDarkOrange,
    onTertiary = Color.White,
    background = OledDarkBg,
    onBackground = OledDarkTextPrimary,
    surface = OledDarkCard,
    onSurface = OledDarkTextPrimary,
    surfaceVariant = OledDarkInset,
    onSurfaceVariant = OledDarkTextMuted,
    outline = OledDarkBorder,
    outlineVariant = OledDarkBorderSubtle,
    error = OledDarkRed,
    onError = Color.White,
)

object MovinTheme {
    val colors: MovinColors
        @Composable
        get() = LocalMovinColors.current
}

@Composable
fun MovinAppTheme(
    themeMode: AppThemeMode,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        AppThemeMode.SYSTEM -> systemDark
        AppThemeMode.APPLE_LIGHT -> false
        AppThemeMode.OLED_DARK -> true
    }

    val movinColors = if (useDark) DarkMovinColors else LightMovinColors
    val colorScheme = if (useDark) MovinDarkColorScheme else MovinLightColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !useDark
                controller.isAppearanceLightNavigationBars = !useDark
            }
        }
    }

    CompositionLocalProvider(LocalMovinColors provides movinColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MovinTypography,
            content = content,
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
