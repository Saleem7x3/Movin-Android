package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Apple Light Palette
val AppleLightBg = Color(0xFFF2F2F7)
val AppleLightCard = Color(0xFFFFFFFF)
val AppleLightInset = Color(0xFFF2F2F7)
val AppleLightSegmentTrack = Color(0xFFE5E5EA)
val AppleLightBorder = Color(0xFFE5E5EA)
val AppleLightBorderSubtle = Color(0xFFD1D1D6)
val AppleLightPrimary = Color(0xFF007AFF)
val AppleLightIndigo = Color(0xFF5856D6)
val AppleLightGreen = Color(0xFF34C759)
val AppleLightGreenText = Color(0xFF1E7E34)
val AppleLightOrange = Color(0xFFFF9500)
val AppleLightRed = Color(0xFFFF3B30)
val AppleLightTextPrimary = Color(0xFF000000)
val AppleLightTextSecondary = Color(0xFF6C6C70)
val AppleLightTextMuted = Color(0xFF8E8E93)
val AppleLightChevron = Color(0xFFC7C7CC)
val AppleLightTerminalBg = Color(0xFF232730)
val AppleLightTerminalBorder = Color(0xFF343A46)

// True OLED Dark Palette
val OledDarkBg = Color(0xFF000000)
val OledDarkCard = Color(0xFF121214)
val OledDarkInset = Color(0xFF1C1C1E)
val OledDarkSegmentActive = Color(0xFF2C2C2E)
val OledDarkBorder = Color(0xFF242428)
val OledDarkBorderSubtle = Color(0xFF2C2C2E)
val OledDarkPrimary = Color(0xFF0A84FF)
val OledDarkIndigo = Color(0xFF5E5CE6)
val OledDarkPurple = Color(0xFFBF5AF2)
val OledDarkGreen = Color(0xFF30D158)
val OledDarkOrange = Color(0xFFFF9F0A)
val OledDarkRed = Color(0xFFFF453A)
val OledDarkTextPrimary = Color(0xFFFFFFFF)
val OledDarkTextSecondary = Color(0xFFAEAEB2)
val OledDarkTextMuted = Color(0xFF8E8E93)
val OledDarkChevron = Color(0xFF636366)
val OledDarkTerminalBg = Color(0xFF0A0A0C)
val OledDarkTerminalBorder = Color(0xFF242428)
val OledDarkSwitchOff = Color(0xFF39393D)

@Immutable
data class MovinColors(
    val isDark: Boolean,
    val background: Color,
    val headerSurface: Color,
    val navSurface: Color,
    val card: Color,
    val inset: Color,
    val segmentTrack: Color,
    val segmentActive: Color,
    val border: Color,
    val borderSubtle: Color,
    val primary: Color,
    val indigo: Color,
    val ramAccent: Color,
    val success: Color,
    val successText: Color,
    val warning: Color,
    val error: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val chevron: Color,
    val switchOffTrack: Color,
    val terminalBg: Color,
    val terminalBorder: Color,
    val terminalText: Color,
    val terminalMuted: Color,
    val toastBg: Color,
    val toastBorder: Color,
)

val LightMovinColors = MovinColors(
    isDark = false,
    background = AppleLightBg,
    headerSurface = AppleLightBg.copy(alpha = 0.92f),
    navSurface = AppleLightBg.copy(alpha = 0.94f),
    card = AppleLightCard,
    inset = AppleLightInset,
    segmentTrack = AppleLightSegmentTrack,
    segmentActive = AppleLightCard,
    border = AppleLightBorder,
    borderSubtle = AppleLightBorderSubtle,
    primary = AppleLightPrimary,
    indigo = AppleLightIndigo,
    ramAccent = AppleLightPrimary,
    success = AppleLightGreen,
    successText = AppleLightGreenText,
    warning = AppleLightOrange,
    error = AppleLightRed,
    textPrimary = AppleLightTextPrimary,
    textSecondary = AppleLightTextSecondary,
    textMuted = AppleLightTextMuted,
    chevron = AppleLightChevron,
    switchOffTrack = AppleLightSegmentTrack,
    terminalBg = AppleLightTerminalBg,
    terminalBorder = AppleLightTerminalBorder,
    terminalText = Color(0xFFEEF0F6),
    terminalMuted = Color(0xFF949BA8),
    toastBg = Color(0xFF1C1C1E),
    toastBorder = Color(0xFF2C2C2E),
)

val DarkMovinColors = MovinColors(
    isDark = true,
    background = OledDarkBg,
    headerSurface = OledDarkCard.copy(alpha = 0.92f),
    navSurface = OledDarkCard.copy(alpha = 0.94f),
    card = OledDarkCard,
    inset = OledDarkInset,
    segmentTrack = OledDarkInset,
    segmentActive = OledDarkSegmentActive,
    border = OledDarkBorder,
    borderSubtle = OledDarkBorderSubtle,
    primary = OledDarkPrimary,
    indigo = OledDarkIndigo,
    ramAccent = OledDarkPurple,
    success = OledDarkGreen,
    successText = OledDarkGreen,
    warning = OledDarkOrange,
    error = OledDarkRed,
    textPrimary = OledDarkTextPrimary,
    textSecondary = OledDarkTextSecondary,
    textMuted = OledDarkTextMuted,
    chevron = OledDarkChevron,
    switchOffTrack = OledDarkSwitchOff,
    terminalBg = OledDarkTerminalBg,
    terminalBorder = OledDarkTerminalBorder,
    terminalText = Color(0xFFE5E5EA),
    terminalMuted = Color(0xFF636366),
    toastBg = OledDarkInset,
    toastBorder = OledDarkBorderSubtle,
)

val LocalMovinColors = staticCompositionLocalOf { LightMovinColors }
