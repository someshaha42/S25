package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalS5Palette

/**
 * Reusable Modern Dark Neumorphic + Glassmorphic raised surface modifier.
 * Combines subtle outer shadow, translucent dark-navy gradient fill, and specular top rim border.
 */
fun Modifier.neumorphicSurface(
    shape: Shape = RoundedCornerShape(18.dp),
    elevation: Dp = 6.dp,
    selected: Boolean = false,
    alpha: Float = 1f
): Modifier = composed {
    val palette = LocalS5Palette.current
    val fillBrush = if (selected) {
        Brush.verticalGradient(
            listOf(
                palette.accentBlueSurface.copy(alpha = 0.96f * alpha),
                Color(0xFF172848).copy(alpha = 0.96f * alpha)
            )
        )
    } else {
        Brush.verticalGradient(
            listOf(
                Color(0xFF26334D).copy(alpha = 0.92f * alpha),
                palette.cardSurface.copy(alpha = 0.92f * alpha),
                Color(0xFF192338).copy(alpha = 0.94f * alpha)
            )
        )
    }
    val rimBrush = if (selected) palette.activeBorderBrush else palette.glassBorderBrush
    val borderWidth = if (selected) 1.3.dp else 1.dp

    this
        .shadow(
            elevation = elevation,
            shape = shape,
            ambientColor = if (selected) palette.accentBlueGlow else Color(0xAA050A14),
            spotColor = if (selected) palette.accentBlueGlow else Color(0xCC040812)
        )
        .clip(shape)
        .background(fillBrush)
        .border(borderWidth, rimBrush, shape)
}

/**
 * Reusable recessed inset well (segmented bar containers, slider grooves, dark inputs).
 */
fun Modifier.neumorphicRecessed(
    shape: Shape = RoundedCornerShape(14.dp),
    showBorder: Boolean = true
): Modifier = composed {
    val palette = LocalS5Palette.current
    val base = this
        .clip(shape)
        .background(palette.recessedBrush)
    if (showBorder) {
        base.border(
            width = 1.dp,
            brush = Brush.verticalGradient(
                listOf(
                    Color.Black.copy(alpha = 0.40f),
                    palette.divider.copy(alpha = 0.65f),
                    Color.White.copy(alpha = 0.06f)
                )
            ),
            shape = shape
        )
    } else {
        base
    }
}

/**
 * Luminous Primary Blue Accent gradient surface with subtle top rim sheen & ambient blue glow.
 */
fun Modifier.neumorphicAccentSurface(
    shape: Shape = RoundedCornerShape(14.dp),
    elevation: Dp = 8.dp
): Modifier = composed {
    val palette = LocalS5Palette.current
    this
        .shadow(
            elevation = elevation,
            shape = shape,
            ambientColor = palette.accentBlueGlow,
            spotColor = palette.accentBlue.copy(alpha = 0.55f)
        )
        .clip(shape)
        .background(palette.accentBrush)
        .border(
            width = 1.dp,
            brush = Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = 0.34f),
                    palette.accentBlue.copy(alpha = 0.20f),
                    Color.Black.copy(alpha = 0.16f)
                )
            ),
            shape = shape
        )
}

/**
 * Smooth micro-interaction spring scale on press (subtle, crisp, zero wobble).
 */
fun Modifier.neumorphicPressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.96f
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "neumorphic_press_scale"
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Subtle ambient radial navy glow painted behind full screens to echo the reference depth.
 */
fun Modifier.navyAmbientBackdrop(): Modifier = composed {
    val palette = LocalS5Palette.current
    this
        .background(palette.backgroundBrush)
        .drawBehind {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        palette.accentBlue.copy(alpha = 0.10f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.08f),
                    radius = size.maxDimension * 0.58f
                ),
                radius = size.maxDimension * 0.58f,
                center = Offset(size.width * 0.5f, size.height * 0.08f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF22355B).copy(alpha = 0.22f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.85f, size.height * 0.88f),
                    radius = size.maxDimension * 0.45f
                ),
                radius = size.maxDimension * 0.45f,
                center = Offset(size.width * 0.85f, size.height * 0.88f)
            )
        }
}

/**
 * Signature rounded icon container matching the reference Tools / FrameScope icon language:
 * - Active: luminous Primary Blue gradient square with soft blue glow and white icon.
 * - Inactive: dark recessed navy glass square with subtle top highlight and muted icon.
 */
@Composable
fun NeumorphicIconTile(
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    iconSize: Dp = 20.dp,
    cornerRadius: Dp = 12.dp,
    isActive: Boolean = false,
    isCircle: Boolean = false,
    tintOverride: Color? = null
) {
    val palette = LocalS5Palette.current
    val shape = if (isCircle) CircleShape else RoundedCornerShape(cornerRadius)
    val iconTint by animateColorAsState(
        targetValue = tintOverride ?: if (isActive) palette.onPrimaryAction else palette.textSecondary,
        animationSpec = tween(180),
        label = "neumorphic_icon_tint"
    )
    Box(
        modifier = modifier
            .size(size)
            .then(
                if (isActive) {
                    Modifier.neumorphicAccentSurface(shape = shape, elevation = 5.dp)
                } else {
                    Modifier
                        .clip(shape)
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color(0xFF24314A),
                                    Color(0xFF192338)
                                )
                            )
                        )
                        .border(1.dp, palette.glassBorderBrush, shape)
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Compact status pill badge (e.g., "Supported", "H.264", "Exporting") matching reference pills.
 */
@Composable
fun NeumorphicStatusPill(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    isSuccess: Boolean = false,
    isAccent: Boolean = false,
    isDanger: Boolean = false
) {
    val palette = LocalS5Palette.current
    val bgColor = when {
        isSuccess -> palette.successGreenSurface
        isDanger -> palette.dangerRedSurface
        isAccent -> palette.accentBlueSurface
        else -> palette.cardElevated
    }
    val borderColor = when {
        isSuccess -> palette.successGreen.copy(alpha = 0.65f)
        isDanger -> palette.dangerRed.copy(alpha = 0.65f)
        isAccent -> palette.accentBlue.copy(alpha = 0.65f)
        else -> palette.borderSubtle
    }
    val fgColor = when {
        isSuccess -> Color(0xFF4ADE80)
        isDanger -> Color(0xFFFF8692)
        isAccent -> palette.accentBlueBright
        else -> palette.textSecondary
    }
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(bgColor)
            .border(1.dp, borderColor, CircleShape)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier.size(13.dp)
            )
        }
        Text(
            text = text,
            color = fgColor,
            fontFamily = InterFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            maxLines = 1
        )
    }
}

/**
 * Soft glowing horizontal progress track for export banners & status readouts.
 */
@Composable
fun NeumorphicProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 6.dp
) {
    val palette = LocalS5Palette.current
    val clamped = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .clip(CircleShape)
            .neumorphicRecessed(shape = CircleShape, showBorder = true)
            .padding(1.dp)
            .drawBehind {
                val fillW = (size.width * clamped).coerceAtLeast(0f)
                if (fillW > 0f) {
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            listOf(palette.accentBlueDeep, palette.accentBlue, palette.accentBlueBright)
                        ),
                        size = size.copy(width = fillW),
                        cornerRadius = CornerRadius(size.height / 2f, size.height / 2f)
                    )
                }
            }
            .size(width = 0.dp, height = height)
    )
}

/**
 * Clean clickable glass pill icon button preserving 48.dp interactive touch target.
 */
@Composable
fun NeumorphicIconCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isActive: Boolean = false,
    visualSize: Dp = 36.dp,
    iconSize: Dp = 19.dp
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(48.dp)
            .neumorphicPressScale(interactionSource)
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        NeumorphicIconTile(
            icon = icon,
            contentDescription = contentDescription,
            size = visualSize,
            iconSize = iconSize,
            isActive = isActive,
            isCircle = true
        )
    }
}
