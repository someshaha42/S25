package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalS5Palette
import com.example.ui.theme.S5AccentBlue
import kotlin.math.roundToInt

/**
 * Luminous neumorphic blue accent pill button (used for primary CTAs).
 */
@Composable
fun GlossyRedPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    height: Dp = 38.dp,
    fontSize: Float = 13f
) {
    val palette = LocalS5Palette.current
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(height / 2)
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(height)
            .neumorphicPressScale(interactionSource)
            .neumorphicAccentSurface(shape = shape, elevation = 6.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = palette.onPrimaryAction,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = text,
                color = palette.onPrimaryAction,
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = fontSize.sp,
                maxLines = 1
            )
        }
    }
}

/**
 * Unified rounded icon badge for Bottom Toolbar & compact tool lists.
 * Mirrors the exact dark navy glass / glowing blue active badge style from the reference design.
 */
@Composable
fun PuffyIconBadge(
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    iconSize: Dp = 20.dp,
    isActive: Boolean = false
) {
    val palette = LocalS5Palette.current
    val shape = RoundedCornerShape((size * 0.30f).coerceAtLeast(8.dp))
    val iconTint by animateColorAsState(
        targetValue = if (isActive) palette.onPrimaryAction else palette.textSecondary,
        animationSpec = tween(180),
        label = "puffy_icon_tint"
    )
    Box(
        modifier = modifier
            .size(size)
            .then(
                if (isActive) {
                    Modifier.neumorphicAccentSurface(shape = shape, elevation = 4.dp)
                } else {
                    Modifier
                        .clip(shape)
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color(0xFF24314A).copy(alpha = 0.85f),
                                    Color(0xFF182236).copy(alpha = 0.85f)
                                )
                            )
                        )
                        .border(0.8.dp, palette.glassBorderBrush, shape)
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
 * Luminous circular neumorphic play/pause button with soft blue glow.
 */
@Composable
fun PuffyPlayButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(48.dp)
            .neumorphicPressScale(interactionSource)
            .neumorphicAccentSurface(shape = CircleShape, elevation = 8.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = palette.onPrimaryAction,
            modifier = Modifier.size(28.dp)
        )
    }
}

/**
 * Soft neumorphic graduated ruler slider with luminous blue indicator needle.
 */
@Composable
fun TickRulerSlider(
    value: Float,
    minValue: Float,
    maxValue: Float,
    labelFormatter: (Float) -> String,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    tickLabels: List<Int> = emptyList(),
    accentColor: Color = S5AccentBlue
) {
    val palette = LocalS5Palette.current
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = labelFormatter(value),
            color = palette.textPrimary,
            fontFamily = InterFont,
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp
        )
        Spacer(Modifier.height(4.dp))
        Canvas(modifier = Modifier.size(12.dp, 8.dp)) {
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(0f, 0f)
                lineTo(size.width, 0f)
                lineTo(size.width / 2f, size.height)
                close()
            }
            drawPath(path, color = accentColor)
        }
        if (tickLabels.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                tickLabels.forEach { t ->
                    Text(
                        text = t.toString(),
                        color = palette.textMuted,
                        fontFamily = JetBrainsMonoFont,
                        fontSize = 11.sp
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 8.dp)
                .neumorphicRecessed(shape = RoundedCornerShape(14.dp))
                .pointerInput(minValue, maxValue, value) {
                    detectHorizontalDragGestures { change, dragAmount ->
                        change.consume()
                        val range = maxValue - minValue
                        val deltaValue = -(dragAmount / size.width.toFloat()) * range
                        val next = (value + deltaValue).coerceIn(minValue, maxValue)
                        onValueChange(next)
                    }
                }
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val range = (maxValue - minValue).coerceAtLeast(0.001f)
                val centerX = size.width / 2f
                val step = (range / 70f).coerceAtLeast(0.1f)
                val pxPerUnit = size.width / range
                val midY = size.height / 2f

                var v = (value - range * 0.6f).coerceAtLeast(minValue)
                var tickIdx = ((v - minValue) / step).roundToInt()
                while (v <= (value + range * 0.6f).coerceAtMost(maxValue)) {
                    val x = centerX + (v - value) * pxPerUnit
                    if (x in 0f..size.width) {
                        val isMajor = tickIdx % 10 == 0
                        val halfH = if (isMajor) 16.dp.toPx() else 8.dp.toPx()
                        drawLine(
                            color = palette.textPrimary.copy(alpha = if (isMajor) 0.85f else 0.35f),
                            start = Offset(x, midY - halfH),
                            end = Offset(x, midY + halfH),
                            strokeWidth = if (isMajor) 2.2.dp.toPx() else 1.4.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                    v += step
                    tickIdx++
                }

                // Glowing blue center needle
                drawLine(
                    color = accentColor.copy(alpha = 0.28f),
                    start = Offset(centerX, 2.dp.toPx()),
                    end = Offset(centerX, size.height - 2.dp.toPx()),
                    strokeWidth = 9.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = accentColor,
                    start = Offset(centerX, 2.dp.toPx()),
                    end = Offset(centerX, size.height - 2.dp.toPx()),
                    strokeWidth = 3.5.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
    }
}
