package com.example.features.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.core.service.WorkspaceFocusLayout
import com.example.core.service.WorkspaceFocusService
import com.example.ui.theme.LocalS5Palette
import com.example.ui.theme.S5TimelineBg
import com.example.ui.theme.S5TimelinePlayhead

/**
 * Universal container frame connected to [WorkspaceFocusService] that wraps EVERY option panel.
 *
 * Adds a solid, rigid horizontal Minus (—) drag rail at the very top of the panel:
 * - Drag UP -> smoothly grows panel & shrinks canvas 1:1 until hard max limit.
 * - Drag DOWN -> smoothly shrinks panel & grows canvas 1:1 until hard floor.
 * - Release anywhere -> stays 100% locked there like a solid physical block (zero bounce/snap).
 * - Release all the way down at the floor -> cleanly closes the option panel.
 */
@Composable
fun WorkspacePanelFrame(
    focusService: WorkspaceFocusService,
    layout: WorkspaceFocusLayout,
    onCollapseClose: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val palette = LocalS5Palette.current
    val density = LocalDensity.current
    val latestLayout by rememberUpdatedState(layout)
    val latestOnCollapseClose by rememberUpdatedState(onCollapseClose)

    val handleBarColor = if (focusService.isActivelyResizing) {
        S5TimelinePlayhead
    } else {
        palette.textSecondary.copy(alpha = 0.65f)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(S5TimelineBg)
    ) {
        // Universal rigid Minus (—) drag rail at the top of EVERY option panel
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
                .background(palette.barSurface)
                .semantics { contentDescription = "Resize option panel" }
                .pointerInput(focusService) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val startY = down.position.y
                        var startedDrag = false
                        var prevY = startY
                        val slop = viewConfiguration.touchSlop * 0.45f
                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    if (startedDrag) change.consume()
                                    break
                                }
                                val curY = change.position.y
                                if (!startedDrag) {
                                    if (kotlin.math.abs(curY - startY) >= slop) {
                                        startedDrag = true
                                        focusService.beginPanelResize(
                                            currentPanelHeightDp = latestLayout.panelHeightDp,
                                            maxPanelHeightDp = latestLayout.maxPanelHeightDp
                                        )
                                        val deltaDp = with(density) { (curY - startY).toDp().value }
                                        focusService.dragPanelResizeBy(
                                            deltaYDp = deltaDp,
                                            maxPanelHeightDp = latestLayout.maxPanelHeightDp
                                        )
                                        prevY = curY
                                        change.consume()
                                    }
                                } else {
                                    val deltaDp = with(density) { (curY - prevY).toDp().value }
                                    if (deltaDp != 0f) {
                                        focusService.dragPanelResizeBy(
                                            deltaYDp = deltaDp,
                                            maxPanelHeightDp = latestLayout.maxPanelHeightDp
                                        )
                                        prevY = curY
                                    }
                                    change.consume()
                                }
                            }
                        } finally {
                            if (startedDrag) {
                                val shouldClose = focusService.endPanelResize()
                                if (shouldClose) {
                                    latestOnCollapseClose()
                                }
                            }
                        }
                    }
                }
                .testTag("option_panel_minus_handle"),
            contentAlignment = Alignment.Center
        ) {
            // Crisp solid Minus (—) bar
            Box(
                modifier = Modifier
                    .width(38.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(handleBarColor)
            )
        }

        // Subtle 1.dp divider separating handle rail from panel header/body
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(palette.divider)
        )

        // Actual option panel content (clipped cleanly during smooth shrink down to floor)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            content()
        }
    }
}
