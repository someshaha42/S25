package com.example.features.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.zIndex
import com.example.core.service.WorkspaceFocusLayout
import com.example.core.service.WorkspaceFocusService
import com.example.ui.theme.LocalS5Palette
import com.example.ui.theme.S5TimelineBg
import com.example.ui.theme.S5TimelinePlayhead

/**
 * Universal zero-chrome container connected to [WorkspaceFocusService] wrapping EVERY option panel.
 *
 * ZERO wasted header space: option panel content fills 100% from the very top edge,
 * and the crisp Minus (—) bar sits FLUSH right on the top border (transparent overlay grab zone).
 * - Drag UP -> smoothly grows panel & shrinks canvas 1:1 until hard max limit.
 * - Drag DOWN -> smoothly shrinks panel & grows canvas 1:1 until hard floor.
 * - Release anywhere -> stays strictly locked there like a solid physical block (zero bounce/snap).
 * - Release all the way down at the floor -> cleanly closes & commits the option panel.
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
        palette.textSecondary.copy(alpha = 0.78f)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(S5TimelineBg)
    ) {
        // Option panel content fills 100% height starting directly from top edge (NO wasted tab space!)
        Box(modifier = Modifier.fillMaxSize()) {
            content()
        }

        // Flush hairline + Minus (—) bar resting directly on the top edge (transparent overlay)
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(16.dp)
                .zIndex(15f)
                .semantics { contentDescription = "Resize option panel" }
                .pointerInput(focusService) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val startY = down.position.y
                        var startedDrag = false
                        var prevY = startY
                        val slop = viewConfiguration.touchSlop * 0.7f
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
            contentAlignment = Alignment.TopCenter
        ) {
            // Subtle 0.5.dp top edge rule touching the panel directly
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(palette.divider)
            )
            // Solid Minus (—) bar sitting flush right against the top edge (zero extra space!)
            Box(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .width(38.dp)
                    .height(3.5.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(handleBarColor)
            )
        }
    }
}
