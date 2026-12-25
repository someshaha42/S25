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
        const val DEFAULT_PANEL_RATIO = 0.40f
        const val MAX_PANEL_RATIO = 0.62f
        const val MIN_CANVAS_HEIGHT_DP = 104f
        const val MIN_OPEN_PANEL_HEIGHT_DP = 84f
        const val COLLAPSE_FLOOR_HEIGHT_DP = 44f
        const val HARD_MIN_DRAG_HEIGHT_DP = 28f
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

    /**
     * Tracks whether the service currently has an active focus session so closing a panel
     * cleanly resets the override height for the next panel open.
     */
    private var wasFocusActive: Boolean = false

    fun syncMode(editorMode: EditorMode, activeOptionPanel: OptionPanelType?) {
        val isNowActive = editorMode == EditorMode.OPTION_PANEL && activeOptionPanel != null
        if (!isNowActive && wasFocusActive) {
            customPanelHeightDp = null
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
            val canvasDp = (safeWorkspace * normalCanvasFraction.coerceIn(0.28f, 0.78f))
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
            collapseThresholdDp = COLLAPSE_FLOOR_HEIGHT_DP
        )
    }

    fun beginPanelResize(currentPanelHeightDp: Float, maxPanelHeightDp: Float) {
        isActivelyResizing = true
        customPanelHeightDp = currentPanelHeightDp.coerceIn(HARD_MIN_DRAG_HEIGHT_DP, maxPanelHeightDp)
    }

    /**
     * Rigid 1:1 linear height step.
     * Dragging UP (`deltaYDp < 0`) increases panel height (and shrinks canvas).
     * Dragging DOWN (`deltaYDp > 0`) decreases panel height (and grows canvas).
     * Never snaps closed mid-drag; only signals collapse when cleanly pushed down to the floor.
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
     * Ends a rigid resize gesture. The panel stays strictly frozen where the user released it.
     * Only collapses closed if the user pulled the Minus bar solidly down into the floor zone.
     */
    fun endPanelResize(): Boolean {
        isActivelyResizing = false
        val finalHeight = customPanelHeightDp ?: return false
        if (finalHeight <= COLLAPSE_FLOOR_HEIGHT_DP) {
            customPanelHeightDp = null
            return true
        }
        // Solid block behavior: stay locked at exact released height (no snap/bounce).
        return false
    }

    fun resetCustomHeight() {
        customPanelHeightDp = null
        isActivelyResizing = false
    }
}
