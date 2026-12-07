package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Obsidian Dark Palette (CodeMob Dark)
val ObsidianBackground = Color(0xFF0D1117)
val ObsidianSurface = Color(0xFF131820)
val ObsidianSurfaceVariant = Color(0xFF1A212C)
val ObsidianSurfaceElevated = Color(0xFF212936)
val ObsidianBorder = Color(0xFF2B3444)
val ObsidianOnSurface = Color(0xFFE6EDF3)
val ObsidianOnSurfaceMuted = Color(0xFF8B949E)
val ObsidianPrimary = Color(0xFF38BDF8)
val ObsidianOnPrimary = Color(0xFF041C2C)
val ObsidianPrimaryContainer = Color(0xFF0F2D42)
val ObsidianOnPrimaryContainer = Color(0xFFBBE7FF)
val ObsidianSecondary = Color(0xFF34D399)
val ObsidianOnSecondary = Color(0xFF032318)
val ObsidianSecondaryContainer = Color(0xFF0F3026)
val ObsidianOnSecondaryContainer = Color(0xFFA7F3D0)
val ObsidianTertiary = Color(0xFFC084FC)
val ObsidianOnTertiary = Color(0xFF2B0F47)
val ObsidianError = Color(0xFFF87171)
val ObsidianOnError = Color(0xFF3B090C)
val ObsidianErrorContainer = Color(0xFF43161B)
val ObsidianOnErrorContainer = Color(0xFFFECACA)

// Alabaster Light Palette (CodeMob Light)
val AlabasterBackground = Color(0xFFF8FAFC)
val AlabasterSurface = Color(0xFFFFFFFF)
val AlabasterSurfaceVariant = Color(0xFFEEF2F6)
val AlabasterSurfaceElevated = Color(0xFFE2E8F0)
val AlabasterBorder = Color(0xFFCBD5E1)
val AlabasterOnSurface = Color(0xFF0F172A)
val AlabasterOnSurfaceMuted = Color(0xFF475569)
val AlabasterPrimary = Color(0xFF0284C7)
val AlabasterOnPrimary = Color(0xFFFFFFFF)
val AlabasterPrimaryContainer = Color(0xFFE0F2FE)
val AlabasterOnPrimaryContainer = Color(0xFF0C4A6E)
val AlabasterSecondary = Color(0xFF059669)
val AlabasterOnSecondary = Color(0xFFFFFFFF)
val AlabasterSecondaryContainer = Color(0xFFD1FAE5)
val AlabasterOnSecondaryContainer = Color(0xFF064E3B)
val AlabasterTertiary = Color(0xFF7C3AED)
val AlabasterOnTertiary = Color(0xFFFFFFFF)
val AlabasterError = Color(0xFFDC2626)
val AlabasterOnError = Color(0xFFFFFFFF)
val AlabasterErrorContainer = Color(0xFFFEE2E2)
val AlabasterOnErrorContainer = Color(0xFF7F1D1D)

@Immutable
data class SyntaxColors(
    val editorBg: Color,
    val gutterBg: Color,
    val gutterText: Color,
    val activeLineBg: Color,
    val plainText: Color,
    val keyword: Color,
    val string: Color,
    val number: Color,
    val comment: Color,
    val function: Color,
    val type: Color,
    val operator: Color,
    val annotation: Color,
    val errorUnderline: Color,
    val warningUnderline: Color,
    val terminalBg: Color,
    val terminalPrompt: Color,
    val terminalStdout: Color,
    val terminalStderr: Color,
    val terminalSuccess: Color,
    val terminalInfo: Color,
    val diffAddedBg: Color,
    val diffAddedText: Color,
    val diffRemovedBg: Color,
    val diffRemovedText: Color,
    val cursorColor: Color,
    val hairline: Color
)

val DarkSyntaxColors = SyntaxColors(
    editorBg = Color(0xFF0B0F14),
    gutterBg = Color(0xFF0F141B),
    gutterText = Color(0xFF546172),
    activeLineBg = Color(0xFF141C26),
    plainText = Color(0xFFE2E8F0),
    keyword = Color(0xFFC084FC),
    string = Color(0xFF4ADE80),
    number = Color(0xFFFB923C),
    comment = Color(0xFF64748B),
    function = Color(0xFF38BDF8),
    type = Color(0xFFFACC15),
    operator = Color(0xFF94A3B8),
    annotation = Color(0xFFF472B6),
    errorUnderline = Color(0xFFF43F5E),
    warningUnderline = Color(0xFFF59E0B),
    terminalBg = Color(0xFF090C10),
    terminalPrompt = Color(0xFF38BDF8),
    terminalStdout = Color(0xFFE2E8F0),
    terminalStderr = Color(0xFFFB7185),
    terminalSuccess = Color(0xFF34D399),
    terminalInfo = Color(0xFF94A3B8),
    diffAddedBg = Color(0x2A22C55E),
    diffAddedText = Color(0xFF86EFAC),
    diffRemovedBg = Color(0x2AEF4444),
    diffRemovedText = Color(0xFFFCA5A5),
    cursorColor = Color(0xFF38BDF8),
    hairline = Color(0xFF1F2937)
)

val LightSyntaxColors = SyntaxColors(
    editorBg = Color(0xFFFFFFFF),
    gutterBg = Color(0xFFF8FAFC),
    gutterText = Color(0xFF94A3B8),
    activeLineBg = Color(0xFFF1F5F9),
    plainText = Color(0xFF0F172A),
    keyword = Color(0xFF7C3AED),
    string = Color(0xFF15803D),
    number = Color(0xFFC2410C),
    comment = Color(0xFF64748B),
    function = Color(0xFF0369A1),
    type = Color(0xFFB45309),
    operator = Color(0xFF475569),
    annotation = Color(0xFFBE185D),
    errorUnderline = Color(0xFFDC2626),
    warningUnderline = Color(0xFFD97706),
    terminalBg = Color(0xFFF1F5F9),
    terminalPrompt = Color(0xFF0284C7),
    terminalStdout = Color(0xFF0F172A),
    terminalStderr = Color(0xFFDC2626),
    terminalSuccess = Color(0xFF059669),
    terminalInfo = Color(0xFF475569),
    diffAddedBg = Color(0x2816A34A),
    diffAddedText = Color(0xFF166534),
    diffRemovedBg = Color(0x28DC2626),
    diffRemovedText = Color(0xFF991B1B),
    cursorColor = Color(0xFF0284C7),
    hairline = Color(0xFFE2E8F0)
)

val LocalSyntaxColors = staticCompositionLocalOf { DarkSyntaxColors }
