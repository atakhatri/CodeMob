package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

enum class EditorColorPalette(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val previewDarkBg: Color,
    val previewDarkAccent: Color,
    val previewLightBg: Color,
    val previewLightAccent: Color
) {
    BLUE(
        id = "blue",
        displayName = "Cobalt Blue",
        subtitle = "Crisp sky & obsidian",
        previewDarkBg = Color(0xFF0D1117),
        previewDarkAccent = Color(0xFF38BDF8),
        previewLightBg = Color(0xFFF8FAFC),
        previewLightAccent = Color(0xFF0284C7)
    ),
    GREEN(
        id = "green",
        displayName = "Vibrant Green",
        subtitle = "Luminous emerald IDE",
        previewDarkBg = Color(0xFF08120D),
        previewDarkAccent = Color(0xFF22C55E),
        previewLightBg = Color(0xFFF3FBF6),
        previewLightAccent = Color(0xFF047857)
    ),
    MONO(
        id = "mono",
        displayName = "Monochrome B/W",
        subtitle = "Pure ink & paper",
        previewDarkBg = Color(0xFF0A0A0A),
        previewDarkAccent = Color(0xFFF5F5F5),
        previewLightBg = Color(0xFFFAFAFA),
        previewLightAccent = Color(0xFF111111)
    );

    companion object {
        fun fromId(id: String?): EditorColorPalette =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: BLUE
    }
}

// =========================================================================
// 1. COBALT BLUE PALETTE (Dark & Light)
// =========================================================================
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

// =========================================================================
// 2. VIBRANT GREEN PALETTE (Dark & Light — High-Contrast Tuned)
// =========================================================================
val EmeraldDarkBackground = Color(0xFF07110C)
val EmeraldDarkSurface = Color(0xFF0C1912)
val EmeraldDarkSurfaceVariant = Color(0xFF13251B)
val EmeraldDarkSurfaceElevated = Color(0xFF1A3124)
val EmeraldDarkBorder = Color(0xFF244332)
val EmeraldDarkOnSurface = Color(0xFFE5F6EC)
val EmeraldDarkOnSurfaceMuted = Color(0xFF83A894)
val EmeraldDarkPrimary = Color(0xFF22C55E)
val EmeraldDarkOnPrimary = Color(0xFF03220E)
val EmeraldDarkPrimaryContainer = Color(0xFF0D3820)
val EmeraldDarkOnPrimaryContainer = Color(0xFFBBF7D0)
val EmeraldDarkSecondary = Color(0xFF2DD4BF)
val EmeraldDarkOnSecondary = Color(0xFF042622)
val EmeraldDarkSecondaryContainer = Color(0xFF0D3430)
val EmeraldDarkOnSecondaryContainer = Color(0xFF99F6E4)
val EmeraldDarkTertiary = Color(0xFFA3E635)
val EmeraldDarkOnTertiary = Color(0xFF1B2B04)
val EmeraldDarkError = Color(0xFFF87171)
val EmeraldDarkOnError = Color(0xFF3B090C)
val EmeraldDarkErrorContainer = Color(0xFF43161B)
val EmeraldDarkOnErrorContainer = Color(0xFFFECACA)

val EmeraldLightBackground = Color(0xFFF3FBF6)
val EmeraldLightSurface = Color(0xFFFFFFFF)
val EmeraldLightSurfaceVariant = Color(0xFFE4F3EA)
val EmeraldLightSurfaceElevated = Color(0xFFD3EAD9)
val EmeraldLightBorder = Color(0xFFB5D8C1)
val EmeraldLightOnSurface = Color(0xFF0A2115)
val EmeraldLightOnSurfaceMuted = Color(0xFF3B5E4B)
val EmeraldLightPrimary = Color(0xFF047857)
val EmeraldLightOnPrimary = Color(0xFFFFFFFF)
val EmeraldLightPrimaryContainer = Color(0xFFD1FAE5)
val EmeraldLightOnPrimaryContainer = Color(0xFF064E3B)
val EmeraldLightSecondary = Color(0xFF0F766E)
val EmeraldLightOnSecondary = Color(0xFFFFFFFF)
val EmeraldLightSecondaryContainer = Color(0xFFCCFBF1)
val EmeraldLightOnSecondaryContainer = Color(0xFF134E4A)
val EmeraldLightTertiary = Color(0xFF4D7C0F)
val EmeraldLightOnTertiary = Color(0xFFFFFFFF)
val EmeraldLightError = Color(0xFFDC2626)
val EmeraldLightOnError = Color(0xFFFFFFFF)
val EmeraldLightErrorContainer = Color(0xFFFEE2E2)
val EmeraldLightOnErrorContainer = Color(0xFF7F1D1D)

// =========================================================================
// 3. MONOCHROME B/W PALETTE (Dark & Light — High-Contrast Ink & Paper)
// =========================================================================
val MonoDarkBackground = Color(0xFF09090B)
val MonoDarkSurface = Color(0xFF111114)
val MonoDarkSurfaceVariant = Color(0xFF1B1B20)
val MonoDarkSurfaceElevated = Color(0xFF26262C)
val MonoDarkBorder = Color(0xFF34343C)
val MonoDarkOnSurface = Color(0xFFF4F4F5)
val MonoDarkOnSurfaceMuted = Color(0xFFA1A1AA)
val MonoDarkPrimary = Color(0xFFFAFAFA)
val MonoDarkOnPrimary = Color(0xFF09090B)
val MonoDarkPrimaryContainer = Color(0xFF27272A)
val MonoDarkOnPrimaryContainer = Color(0xFFFAFAFA)
val MonoDarkSecondary = Color(0xFFD4D4D8)
val MonoDarkOnSecondary = Color(0xFF18181B)
val MonoDarkSecondaryContainer = Color(0xFF2E2E33)
val MonoDarkOnSecondaryContainer = Color(0xFFE4E4E7)
val MonoDarkTertiary = Color(0xFFA1A1AA)
val MonoDarkOnTertiary = Color(0xFF18181B)
val MonoDarkError = Color(0xFFF87171)
val MonoDarkOnError = Color(0xFF3B090C)
val MonoDarkErrorContainer = Color(0xFF3F1519)
val MonoDarkOnErrorContainer = Color(0xFFFECACA)

val MonoLightBackground = Color(0xFFFAFAFA)
val MonoLightSurface = Color(0xFFFFFFFF)
val MonoLightSurfaceVariant = Color(0xFFECEEF0)
val MonoLightSurfaceElevated = Color(0xFFE0E2E6)
val MonoLightBorder = Color(0xFFC9CDD3)
val MonoLightOnSurface = Color(0xFF09090B)
val MonoLightOnSurfaceMuted = Color(0xFF52525B)
val MonoLightPrimary = Color(0xFF111113)
val MonoLightOnPrimary = Color(0xFFFFFFFF)
val MonoLightPrimaryContainer = Color(0xFFE4E4E7)
val MonoLightOnPrimaryContainer = Color(0xFF09090B)
val MonoLightSecondary = Color(0xFF3F3F46)
val MonoLightOnSecondary = Color(0xFFFFFFFF)
val MonoLightSecondaryContainer = Color(0xFFDDDDE2)
val MonoLightOnSecondaryContainer = Color(0xFF18181B)
val MonoLightTertiary = Color(0xFF52525B)
val MonoLightOnTertiary = Color(0xFFFFFFFF)
val MonoLightError = Color(0xFFDC2626)
val MonoLightOnError = Color(0xFFFFFFFF)
val MonoLightErrorContainer = Color(0xFFFEE2E2)
val MonoLightOnErrorContainer = Color(0xFF7F1D1D)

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

// --- Cobalt Blue Syntax ---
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

// --- Vibrant Green Syntax ---
val EmeraldDarkSyntaxColors = SyntaxColors(
    editorBg = Color(0xFF060E09),
    gutterBg = Color(0xFF0A150E),
    gutterText = Color(0xFF4E735D),
    activeLineBg = Color(0xFF0F2117),
    plainText = Color(0xFFE5F6EC),
    keyword = Color(0xFF4ADE80),
    string = Color(0xFFA3E635),
    number = Color(0xFFFBBF24),
    comment = Color(0xFF5D846D),
    function = Color(0xFF2DD4BF),
    type = Color(0xFF34D399),
    operator = Color(0xFF86B49B),
    annotation = Color(0xFF67E8F9),
    errorUnderline = Color(0xFFF43F5E),
    warningUnderline = Color(0xFFF59E0B),
    terminalBg = Color(0xFF050B07),
    terminalPrompt = Color(0xFF22C55E),
    terminalStdout = Color(0xFFDFF4E7),
    terminalStderr = Color(0xFFFB7185),
    terminalSuccess = Color(0xFF4ADE80),
    terminalInfo = Color(0xFF7CA58E),
    diffAddedBg = Color(0x3022C55E),
    diffAddedText = Color(0xFF86EFAC),
    diffRemovedBg = Color(0x2AEF4444),
    diffRemovedText = Color(0xFFFCA5A5),
    cursorColor = Color(0xFF22C55E),
    hairline = Color(0xFF1B3426)
)

val EmeraldLightSyntaxColors = SyntaxColors(
    editorBg = Color(0xFFFFFFFF),
    gutterBg = Color(0xFFF2FAF5),
    gutterText = Color(0xFF6E947E),
    activeLineBg = Color(0xFFE7F5EC),
    plainText = Color(0xFF0A2115),
    keyword = Color(0xFF047857),
    string = Color(0xFF3F6212),
    number = Color(0xFFB45309),
    comment = Color(0xFF5A7A68),
    function = Color(0xFF0F766E),
    type = Color(0xFF0369A1),
    operator = Color(0xFF355946),
    annotation = Color(0xFF6D28D9),
    errorUnderline = Color(0xFFDC2626),
    warningUnderline = Color(0xFFD97706),
    terminalBg = Color(0xFFEBF7EF),
    terminalPrompt = Color(0xFF047857),
    terminalStdout = Color(0xFF0A2115),
    terminalStderr = Color(0xFFDC2626),
    terminalSuccess = Color(0xFF15803D),
    terminalInfo = Color(0xFF3B5E4B),
    diffAddedBg = Color(0x2816A34A),
    diffAddedText = Color(0xFF166534),
    diffRemovedBg = Color(0x28DC2626),
    diffRemovedText = Color(0xFF991B1B),
    cursorColor = Color(0xFF047857),
    hairline = Color(0xFFC9E2D2)
)

// --- Monochrome B/W Syntax ---
val MonoDarkSyntaxColors = SyntaxColors(
    editorBg = Color(0xFF08080A),
    gutterBg = Color(0xFF0E0E11),
    gutterText = Color(0xFF63636B),
    activeLineBg = Color(0xFF16161B),
    plainText = Color(0xFFE4E4E7),
    keyword = Color(0xFFFFFFFF),
    string = Color(0xFFD4D4D8),
    number = Color(0xFFFAFAFA),
    comment = Color(0xFF71717A),
    function = Color(0xFFF4F4F5),
    type = Color(0xFFC4C4CC),
    operator = Color(0xFFA1A1AA),
    annotation = Color(0xFFD4D4D8),
    errorUnderline = Color(0xFFF87171),
    warningUnderline = Color(0xFFFBBF24),
    terminalBg = Color(0xFF050507),
    terminalPrompt = Color(0xFFFFFFFF),
    terminalStdout = Color(0xFFE4E4E7),
    terminalStderr = Color(0xFFF87171),
    terminalSuccess = Color(0xFFD4D4D8),
    terminalInfo = Color(0xFF8E8E98),
    diffAddedBg = Color(0x28FFFFFF),
    diffAddedText = Color(0xFFF4F4F5),
    diffRemovedBg = Color(0x2AEF4444),
    diffRemovedText = Color(0xFFFCA5A5),
    cursorColor = Color(0xFFFFFFFF),
    hairline = Color(0xFF27272D)
)

val MonoLightSyntaxColors = SyntaxColors(
    editorBg = Color(0xFFFFFFFF),
    gutterBg = Color(0xFFF5F5F7),
    gutterText = Color(0xFF8A8A94),
    activeLineBg = Color(0xFFEEEEF1),
    plainText = Color(0xFF18181B),
    keyword = Color(0xFF000000),
    string = Color(0xFF3F3F46),
    number = Color(0xFF27272A),
    comment = Color(0xFF71717A),
    function = Color(0xFF09090B),
    type = Color(0xFF3F3F46),
    operator = Color(0xFF52525B),
    annotation = Color(0xFF27272A),
    errorUnderline = Color(0xFFDC2626),
    warningUnderline = Color(0xFFD97706),
    terminalBg = Color(0xFFF1F1F4),
    terminalPrompt = Color(0xFF09090B),
    terminalStdout = Color(0xFF18181B),
    terminalStderr = Color(0xFFDC2626),
    terminalSuccess = Color(0xFF18181B),
    terminalInfo = Color(0xFF52525B),
    diffAddedBg = Color(0x1E000000),
    diffAddedText = Color(0xFF09090B),
    diffRemovedBg = Color(0x24DC2626),
    diffRemovedText = Color(0xFF991B1B),
    cursorColor = Color(0xFF09090B),
    hairline = Color(0xFFDCDCE2)
)

val LocalSyntaxColors = staticCompositionLocalOf { DarkSyntaxColors }
