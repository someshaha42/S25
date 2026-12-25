package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.model.ThemeMode

val InterFont = FontFamily(Font(R.font.inter, FontWeight.Normal))
val BebasNeueFont = FontFamily(Font(R.font.bebas_neue, FontWeight.Normal))
val PermanentMarkerFont = FontFamily(Font(R.font.permanent_marker, FontWeight.Normal))
val JetBrainsMonoFont = FontFamily(Font(R.font.jetbrains_mono, FontWeight.Normal))

// ---------------------------------------------------------------------------------------------
// UNIFIED MODERN DARK NEUMORPHIC + GLASSMORPHISM + SOFT UI DESIGN TOKENS
// Exact color language derived from user reference swatches:
//   Deep Navy Background : #10182B
//   Dark Blue Surface    : #202B40
//   Primary Blue Accent  : #4C89F5
//   Success Green        : #19A65A
//   Primary Text         : #E5EAF3
//   Secondary Text       : #94A3BC (Muted Gray-Blue)
// ---------------------------------------------------------------------------------------------
val S5NavyBg = Color(0xFF10182B)             // Deep Navy primary workspace background
val S5NavyBgMid = Color(0xFF131D34)          // Ambient mid-depth navy gradient stop
val S5NavyDeep = Color(0xFF0A1020)           // Deepest canvas backdrop / outer shadow base
val S5NavyBar = Color(0xFF162036)            // Top bars, control bar, docked navigation bars
val S5NavySurface = Color(0xFF202B40)        // Dark Blue Surface: cards, option panels, dialogs
val S5NavySurfaceTop = Color(0xFF26334D)     // Subtle top glass gradient stop on raised surfaces
val S5NavySurfaceBottom = Color(0xFF1A2438)  // Subtle bottom shade stop on raised surfaces
val S5NavyElevated = Color(0xFF2A3854)       // Elevated interactive pills, chips, active surfaces
val S5NavyRecessed = Color(0xFF141D30)       // Recessed inset wells, slider tracks, inactive pills
val S5NavyPressed = Color(0xFF314161)        // Pressed / highlighted control surface
val S5NavyDivider = Color(0xFF25324B)        // Soft hairline divider between layered sections
val S5GlassBorder = Color(0xFF364766)        // Subtle glassmorphic outer rim border
val S5GlassHighlight = Color(0x22FFFFFF)     // Specular top-edge glass sheen
val S5GlassShadow = Color(0x88060A14)        // Soft ambient drop shadow base

// Accent & semantic highlights
val S5AccentBlue = Color(0xFF4C89F5)         // Primary Blue Accent (selected, active, CTA, sliders)
val S5AccentBlueBright = Color(0xFF6BA2FF)   // Luminous top edge on neumorphic blue controls
val S5AccentBlueDeep = Color(0xFF2F66D0)     // Deep blue bottom shade on neumorphic blue controls
val S5AccentBlueSurface = Color(0xFF1D335B)  // Tinted navy fill for selected cards & chips
val S5AccentBlueGlow = Color(0x524C89F5)     // Soft outer glow halo for active elements

val S5SuccessGreen = Color(0xFF19A65A)       // Success, supported badges, checkmarks
val S5SuccessGreenSurface = Color(0xFF143628)// Subtle tinted badge fill for success states
val S5DangerRed = Color(0xFFE54858)          // Delete, destructive actions, error indicators
val S5DangerRedSurface = Color(0xFF3A1D29)   // Subtle tinted fill for destructive buttons

// Typography inks
val S5SoftWhite = Color(0xFFE5EAF3)          // Primary Text (#E5EAF3)
val S5TextSecondary = Color(0xFF94A3BC)      // Secondary Text (Muted Gray-Blue)
val S5TextMuted = Color(0xFF667591)          // Inactive / disabled controls & metadata
val S5OnAccentBlue = Color(0xFFFFFFFF)       // Crisp white ink on Primary Blue Accent surfaces
val S5OnLightControl = Color(0xFF10182B)     // Deep navy ink on bright white/light controls

// Backward-compatible semantic aliases routed exclusively to the unified Deep Navy palette
val S5DeepBlueBlack = S5NavyBg
val S5CanvasBackdrop = S5NavyDeep
val S5CharcoalBar = S5NavyBar
val S5RowSurface = S5NavyRecessed
val S5CardSurface = S5NavySurface
val S5CardElevated = S5NavyElevated
val S5CardPressed = S5NavyPressed
val S5Divider = S5NavyDivider
val S5BorderSubtle = S5GlassBorder

// Harmonized clip & semantic accents
val S5AudioClipBlue = Color(0xFF3D74C4)      // Harmonized audio clip blue
val S5AudioWaveBlue = Color(0xFF1D3E70)      // Audio waveform strokes
val S5TextClipViolet = Color(0xFF6D63B8)     // Refined indigo-violet text clip surface
val S5EffectClipAmber = Color(0xFFE6B83E)    // Warm amber accent for subtle secondary highlights
val S5SelectionWhite = Color(0xFFE5EAF3)     // Crisp selection stroke fallback
val S5ScrimOverlay = Color(0xBF070C18)       // Deep navy translucent dialog & modal scrim
val S5KeyframeRed = Color(0xFFE00000)        // Vivid red strictly for active keyframe markers

// Timeline surface tokens harmonized into Deep Navy Neumorphic theme
val S5TimelineBg = Color(0xFF0E1525)          // Deep matte navy timeline groove canvas
val S5TimelineSlot = Color(0xFF192338)        // Recessed dark navy track lane groove behind clips
val S5TimelineSlotBorder = Color(0xFF27344E)  // Subtle rim hairline on track slots
val S5TimelineRulerText = Color(0xFF7B8CA8)   // Calm muted blue-gray ruler timestamps
val S5TimelineRulerDot = Color(0xFF53637E)    // Midpoint ruler tick dot (•)
val S5TimelineTimerCurrent = Color(0xFFE5EAF3)// Primary white-blue active playhead time
val S5TimelineTimerTotal = Color(0xFF8394B0)  // Muted total duration
val S5TimelinePlayhead = Color(0xFFE5EAF3)    // Crisp solid vertical playhead needle
val S5TimelineSelection = Color(0xFF4C89F5)   // Glowing Primary Blue selection frame
val S5TimelineHandleNotch = Color(0xFF0E1525) // Dark navy grip notch inside trim handles
val S5TimelineReorderGold = Color(0xFFE6B83E) // Warm amber-gold horizontal reorder gap guide line
val S5TimelineBadgeBg = Color(0xCC0D1424)     // Semi-transparent navy glass duration badge
val S5TimelineClipBorder = Color(0x2EFFFFFF)  // Subtle glass edge hairline on unselected clips

// Semantic compatibility aliases routed exclusively through the centralized palette above
val S5Red = S5AccentBlue
val S5RedBright = S5AccentBlueBright
val S5RedDeep = S5AccentBlueDeep
val S5Green = S5SuccessGreen
val S5Teal = S5AccentBlue
val S5Purple = S5TextClipViolet
val S5TextYellowTop = S5TextClipViolet
val S5TextYellowMid = S5TextClipViolet
val S5TextYellowBottom = S5TextClipViolet
val S5AudioGreenTop = S5AudioClipBlue
val S5AudioGreenMid = S5AudioClipBlue
val S5AudioGreenBottom = S5AudioClipBlue
val S5AudioWaveGreen = S5AudioWaveBlue
val S5SelectionYellow = S5AccentBlue

data class S5Palette(
    val isDark: Boolean,
    val bgTop: Color,
    val bgBottom: Color,
    val barSurface: Color,
    val rowSurface: Color,
    val cardSurface: Color,
    val cardElevated: Color,
    val cardPressed: Color,
    val cardRecessed: Color,
    val divider: Color,
    val borderSubtle: Color,
    val glassHighlight: Color,
    val canvasBackdrop: Color,
    val canvasCheckerDark: Color,
    val canvasCheckerLight: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val onPrimaryAction: Color,
    val accentBlue: Color,
    val accentBlueBright: Color,
    val accentBlueDeep: Color,
    val accentBlueSurface: Color,
    val accentBlueGlow: Color,
    val successGreen: Color,
    val successGreenSurface: Color,
    val dangerRed: Color,
    val dangerRedSurface: Color,
    val clipBlockTop: Color,
    val clipBlockBottom: Color,
    val audioClip: Color,
    val audioWave: Color,
    val textClip: Color,
    val effectAccent: Color,
    val selectionBorder: Color,
    val playhead: Color,
    val scrim: Color,
    val toolbarSurface: Color,
    val redPrimary: Color = S5AccentBlue,
    val redHighlight: Color = S5AccentBlueBright,
    val redShadow: Color = S5AccentBlueDeep,
    val greenAccent: Color = S5SuccessGreen
) {
    /** Ambient deep-navy layered background gradient matching the reference aesthetic. */
    val backgroundBrush: Brush
        get() = Brush.verticalGradient(
            colors = listOf(Color(0xFF141E36), bgTop, Color(0xFF0C1222))
        )

    /** Soft glassmorphic raised dark-blue card surface fill. */
    val cardGlassBrush: Brush
        get() = Brush.verticalGradient(
            colors = listOf(S5NavySurfaceTop, S5NavySurface, S5NavySurfaceBottom)
        )

    /** Subtle recessed inset groove fill (wells, tracks, slider grooves). */
    val recessedBrush: Brush
        get() = Brush.verticalGradient(
            colors = listOf(Color(0xFF0F1728), S5NavyRecessed, Color(0xFF19243B))
        )

    /** Luminous Primary Blue Accent gradient for CTAs, active icons & active pills. */
    val accentBrush: Brush
        get() = Brush.verticalGradient(
            colors = listOf(accentBlueBright, accentBlue, accentBlueDeep)
        )

    /** Subtle top-edge specular border simulating dark glass lighting. */
    val glassBorderBrush: Brush
        get() = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.14f),
                borderSubtle.copy(alpha = 0.55f),
                Color.Black.copy(alpha = 0.25f)
            )
        )

    /** Active blue glowing border stroke. */
    val activeBorderBrush: Brush
        get() = Brush.verticalGradient(
            colors = listOf(
                accentBlueBright.copy(alpha = 0.90f),
                accentBlue.copy(alpha = 0.72f),
                accentBlueDeep.copy(alpha = 0.55f)
            )
        )

    val redGlossyBrush: Brush
        get() = accentBrush

    val clipBlockBrush: Brush
        get() = cardGlassBrush
}

val DarkS5Palette = S5Palette(
    isDark = true,
    bgTop = S5NavyBg,
    bgBottom = S5NavyDeep,
    barSurface = S5NavyBar,
    rowSurface = S5NavyRecessed,
    cardSurface = S5NavySurface,
    cardElevated = S5NavyElevated,
    cardPressed = S5NavyPressed,
    cardRecessed = S5NavyRecessed,
    divider = S5NavyDivider,
    borderSubtle = S5GlassBorder,
    glassHighlight = S5GlassHighlight,
    canvasBackdrop = S5NavyDeep,
    canvasCheckerDark = Color(0xFF121A2C),
    canvasCheckerLight = Color(0xFF1D2840),
    textPrimary = S5SoftWhite,
    textSecondary = S5TextSecondary,
    textMuted = S5TextMuted,
    onPrimaryAction = S5OnAccentBlue,
    accentBlue = S5AccentBlue,
    accentBlueBright = S5AccentBlueBright,
    accentBlueDeep = S5AccentBlueDeep,
    accentBlueSurface = S5AccentBlueSurface,
    accentBlueGlow = S5AccentBlueGlow,
    successGreen = S5SuccessGreen,
    successGreenSurface = S5SuccessGreenSurface,
    dangerRed = S5DangerRed,
    dangerRedSurface = S5DangerRedSurface,
    clipBlockTop = S5NavyElevated,
    clipBlockBottom = S5NavySurface,
    audioClip = S5AudioClipBlue,
    audioWave = S5AudioWaveBlue,
    textClip = S5TextClipViolet,
    effectAccent = S5AccentBlue,
    selectionBorder = S5AccentBlue,
    playhead = S5SoftWhite,
    scrim = S5ScrimOverlay,
    toolbarSurface = Color(0xEC162036)
)

// Keep system Light & Dark aligned to the unified Modern Dark Neumorphic Navy identity
val LightS5Palette = DarkS5Palette

val LocalS5Palette = staticCompositionLocalOf { DarkS5Palette }

private val DarkColorScheme = darkColorScheme(
    primary = S5AccentBlue,
    onPrimary = S5OnAccentBlue,
    primaryContainer = S5AccentBlueSurface,
    onPrimaryContainer = S5SoftWhite,
    secondary = S5AccentBlueBright,
    onSecondary = S5OnLightControl,
    secondaryContainer = S5NavyElevated,
    onSecondaryContainer = S5SoftWhite,
    tertiary = S5SuccessGreen,
    onTertiary = S5OnAccentBlue,
    error = S5DangerRed,
    onError = S5OnAccentBlue,
    errorContainer = S5DangerRedSurface,
    onErrorContainer = S5SoftWhite,
    background = S5NavyBg,
    onBackground = S5SoftWhite,
    surface = S5NavyBar,
    onSurface = S5SoftWhite,
    surfaceVariant = S5NavySurface,
    onSurfaceVariant = S5TextSecondary,
    surfaceContainerLowest = S5NavyDeep,
    surfaceContainerLow = S5NavyBg,
    surfaceContainer = S5NavyBar,
    surfaceContainerHigh = S5NavySurface,
    surfaceContainerHighest = S5NavyElevated,
    outline = S5GlassBorder,
    outlineVariant = S5NavyDivider
)

val S5Shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

val S5Typography = Typography(
    headlineMedium = TextStyle(
        fontFamily = InterFont,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.3).sp,
        color = S5SoftWhite
    ),
    titleLarge = TextStyle(
        fontFamily = InterFont,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 25.sp,
        letterSpacing = (-0.2).sp,
        color = S5SoftWhite
    ),
    titleMedium = TextStyle(
        fontFamily = InterFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        color = S5SoftWhite
    ),
    bodyMedium = TextStyle(
        fontFamily = InterFont,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = S5SoftWhite
    ),
    labelMedium = TextStyle(
        fontFamily = InterFont,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = S5TextSecondary
    ),
    labelSmall = TextStyle(
        fontFamily = JetBrainsMonoFont,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        color = S5TextMuted
    )
)

@Composable
fun S5EditorTheme(
    @Suppress("UNUSED_PARAMETER") themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    @Suppress("UNUSED_VARIABLE")
    val systemDark = isSystemInDarkTheme()

    CompositionLocalProvider(LocalS5Palette provides DarkS5Palette) {
        MaterialTheme(
            colorScheme = DarkColorScheme,
            typography = S5Typography,
            shapes = S5Shapes,
            content = content
        )
    }
}
