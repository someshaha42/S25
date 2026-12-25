package com.example.core.service

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.core.model.EditorMode
import com.example.core.model.OptionPanelType

/**
 * Immutable physical layout metrics produced by [WorkspaceFocusService].
 */
data class WorkspaceFocusLayout(
    val isFocusActive: Boolean,
    val focusedLayerId: String?,
    val canvasHeightDp: Float,
    val controlBarHeightDp: Float,
    val focusedStripHeightDp: Float,
    val panelHeightDp: Float,
    val minOpenPanelHeightDp: Float,
    val maxPanelHeightDp: Float,
    val collapseThresholdDp: Float
)

/**
 * Result of a single rigid 1:1 drag step on the universal panel Minus (—) handle.
 */
data class PanelResizeStep(
    val nextHeightDp: Float,
    val shouldCollapseClose: Boolean
)

/**
 * Centralized workspace layout & focus service that governs EVERY option panel uniformly.
 *
 * Connecting any option panel (current or future) to this single service automatically provides:
 * 1. Slight canvas reduction on panel open (never on bare layer tap).
 * 2. Focused single-layer timeline pinned at the top showing ONLY the selected layer.
 * 3. Fixed rigid Minus (—) drag handle at the top of the panel that resizes panel vs. canvas 1:1
 *    with zero spring/bounce/dead-zone jumping.
 * 4. Smooth full-collapse close ONLY when dragged solidly down to the floor threshold.
 */
@Stable
class WorkspaceFocusService {

    companion object {
        const val CONTROL_BAR_HEIGHT_DP = 48f
        const val FOCUSED_STRIP_HEIGHT_DP = 72f
        const val NORMAL_BOTTOM_TOOLBAR_HEIGHT_DP = 61f
        // 28dp ruler + 8dp gap + (5 * 36dp tracks) + (4 * 12dp gaps) + 8dp breathing room = 272dp
        const val NORMAL_FIVE_LAYER_VISIBLE_TIMELINE_DP = 272f
        const val NORMAL_LOWER_SECTION_HEIGHT_DP =
            CONTROL_BAR_HEIGHT_DP + NORMAL_FIVE_LAYER_VISIBLE_TIMELINE_DP + NORMAL_BOTTOM_TOOLBAR_HEIGHT_DP
        const val DEFAULT_PANEL_RATIO = 0.40f
        const val MAX_PANEL_RATIO = 0.62f
        const val MIN_CANVAS_HEIGHT_DP = 104f
        const val MIN_OPEN_PANEL_HEIGHT_DP = 84f
        const val COLLAPSE_FLOOR_HEIGHT_DP = 44f
        const val HARD_MIN_DRAG_HEIGHT_DP = 28f
        const val CLOSE_DOWN_DRAG_HALF_RATIO = 0.50f
    }

    /**
     * Exact user-positioned panel height in dp while dragging or resting inside an option session.
     * Null means "use the balanced default height for the current viewport".
     * Never snaps or springs back — stays strictly where the user released it.
     */
    var customPanelHeightDp by mutableStateOf<Float?>(null)
        private set

    var isActivelyResizing by mutableStateOf(false)
        private set

    private var wasFocusActive: Boolean = false
    private var dragStartPanelHeightDp: Float? = null
    private var lastDefaultPanelHeightDp: Float = 280f

    fun syncMode(editorMode: EditorMode, activeOptionPanel: OptionPanelType?) {
        val isNowActive = editorMode == EditorMode.OPTION_PANEL && activeOptionPanel != null
        if (!isNowActive && wasFocusActive) {
            customPanelHeightDp = null
            dragStartPanelHeightDp = null
            isActivelyResizing = false
        }
        wasFocusActive = isNowActive
    }

    fun computeLayout(
        workspaceHeightDp: Float,
        editorMode: EditorMode,
        activeOptionPanel: OptionPanelType?,
        selectedLayerId: String?,
        normalCanvasFraction: Float
    ): WorkspaceFocusLayout {
        val safeWorkspace = workspaceHeightDp.coerceAtLeast(320f)
        val isFocusActive = editorMode == EditorMode.OPTION_PANEL && activeOptionPanel != null

        if (!isFocusActive) {
            // Fixed balanced split: always show 5 full layer rows cleanly above the compact bottom toolbar.
            val canvasDp = (safeWorkspace - NORMAL_LOWER_SECTION_HEIGHT_DP)
                .coerceIn(safeWorkspace * 0.34f, safeWorkspace * 0.72f)
            return WorkspaceFocusLayout(
                isFocusActive = false,
                focusedLayerId = null,
                canvasHeightDp = canvasDp,
                controlBarHeightDp = CONTROL_BAR_HEIGHT_DP,
                focusedStripHeightDp = 0f,
                panelHeightDp = 0f,
                minOpenPanelHeightDp = MIN_OPEN_PANEL_HEIGHT_DP,
                maxPanelHeightDp = safeWorkspace * MAX_PANEL_RATIO,
                collapseThresholdDp = COLLAPSE_FLOOR_HEIGHT_DP
            )
        }

        val availableForCanvasAndPanel = (
            safeWorkspace - CONTROL_BAR_HEIGHT_DP - FOCUSED_STRIP_HEIGHT_DP
            ).coerceAtLeast(MIN_CANVAS_HEIGHT_DP + MIN_OPEN_PANEL_HEIGHT_DP)

        val maxPanelDp = minOf(
            safeWorkspace * MAX_PANEL_RATIO,
            availableForCanvasAndPanel - MIN_CANVAS_HEIGHT_DP
        ).coerceAtLeast(MIN_OPEN_PANEL_HEIGHT_DP)

        val defaultPanelDp = (safeWorkspace * DEFAULT_PANEL_RATIO)
            .coerceIn(MIN_OPEN_PANEL_HEIGHT_DP.coerceAtMost(maxPanelDp), maxPanelDp)
        lastDefaultPanelHeightDp = defaultPanelDp

        val activePanelDp = (customPanelHeightDp ?: defaultPanelDp)
            .coerceIn(HARD_MIN_DRAG_HEIGHT_DP, maxPanelDp)

        val canvasDp = (availableForCanvasAndPanel - activePanelDp)
            .coerceAtLeast(MIN_CANVAS_HEIGHT_DP)

        return WorkspaceFocusLayout(
            isFocusActive = true,
            focusedLayerId = selectedLayerId,
            canvasHeightDp = canvasDp,
            controlBarHeightDp = CONTROL_BAR_HEIGHT_DP,
            focusedStripHeightDp = FOCUSED_STRIP_HEIGHT_DP,
            panelHeightDp = activePanelDp,
            minOpenPanelHeightDp = MIN_OPEN_PANEL_HEIGHT_DP.coerceAtMost(maxPanelDp),
            maxPanelHeightDp = maxPanelDp,
            collapseThresholdDp = maxOf(COLLAPSE_FLOOR_HEIGHT_DP, defaultPanelDp * CLOSE_DOWN_DRAG_HALF_RATIO)
        )
    }

    fun beginPanelResize(currentPanelHeightDp: Float, maxPanelHeightDp: Float) {
        val clamped = currentPanelHeightDp.coerceIn(HARD_MIN_DRAG_HEIGHT_DP, maxPanelHeightDp)
        isActivelyResizing = true
        dragStartPanelHeightDp = clamped
        customPanelHeightDp = clamped
    }

    /**
     * Rigid 1:1 linear height step.
     * Dragging UP (`deltaYDp < 0`) increases panel height (and shrinks canvas).
     * Dragging DOWN (`deltaYDp > 0`) decreases panel height (and grows canvas).
     */
    fun dragPanelResizeBy(deltaYDp: Float, maxPanelHeightDp: Float): PanelResizeStep {
        val current = customPanelHeightDp ?: return PanelResizeStep(MIN_OPEN_PANEL_HEIGHT_DP, false)
        val next = (current - deltaYDp).coerceIn(HARD_MIN_DRAG_HEIGHT_DP, maxPanelHeightDp)
        customPanelHeightDp = next
        return PanelResizeStep(
            nextHeightDp = next,
            shouldCollapseClose = false
        )
    }

    /**
     * Ends a rigid resize gesture:
     * - If dragged down by at least HALF (50% of start height or 50% of default panel height)
     *   or pushed down to the floor -> closes the option panel cleanly.
     * - Small accidental pulls stay strictly open where released (never closes on a light touch).
     */
    fun endPanelResize(): Boolean {
        isActivelyResizing = false
        val finalHeight = customPanelHeightDp ?: return false
        val startHeight = dragStartPanelHeightDp ?: lastDefaultPanelHeightDp
        dragStartPanelHeightDp = null

        val draggedDownHalf = finalHeight <= startHeight * CLOSE_DOWN_DRAG_HALF_RATIO
        val belowHalfDefault = finalHeight <= lastDefaultPanelHeightDp * CLOSE_DOWN_DRAG_HALF_RATIO
        val atFloor = finalHeight <= COLLAPSE_FLOOR_HEIGHT_DP

        if (draggedDownHalf || belowHalfDefault || atFloor) {
            customPanelHeightDp = null
            return true
        }
        return false
    }

    fun resetCustomHeight() {
        customPanelHeightDp = null
        dragStartPanelHeightDp = null
        isActivelyResizing = false
    }
}
